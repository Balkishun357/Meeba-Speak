package com.example.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import com.example.avatar.LivePlaybackObserver
import com.example.avatar.PlaybackAudioMonitor
import com.example.diagnostics.TypedAudioException
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.sqrt

private const val TAG = "LiveAudioDuplex"

/**
 * Shared real-time bidirectional PCM audio controller for Meeba Speak Live AI conversations.
 *
 * Audio contract (Firebase AI Logic Live API):
 * - Capture (Mic -> Gemini): 16,000 Hz, 16-bit signed PCM, mono, little-endian.
 * - Playback (Gemini -> Speaker): 24,000 Hz, 16-bit signed PCM, mono, little-endian.
 *
 * Lifecycle & safety guarantees:
 * - Never runs in a background service or outside an active foreground screen.
 * - Supports instant barge-in / interruption buffer flush via [interruptPlayback].
 * - Immediately tears down capture & playback on [stopAll] (ON_STOP, consent revocation, safety pause).
 */
interface LiveAudioDuplexTransport {
    val isCapturing: Boolean
    val isMuted: Boolean

    fun startCapture(
        onAudioChunk: suspend (ByteArray) -> Unit,
        onMicLevel: (Float) -> Unit,
        onError: (String) -> Unit
    ): Result<Unit>

    fun startCaptureWithTypedFailure(
        onAudioChunk: suspend (ByteArray) -> Unit,
        onMicLevel: (Float) -> Unit,
        onError: (String) -> Unit,
        onTypedFailure: (TypedAudioException) -> Unit
    ): Result<Unit> = startCapture(onAudioChunk, onMicLevel, onError)

    fun setMuted(muted: Boolean)
    fun enqueuePlaybackPcm(pcm24kBytes: ByteArray)
    fun interruptPlayback()
    fun stopAll()
}

class LiveAudioDuplexController : LiveAudioDuplexTransport, PlaybackAudioMonitor {

    companion object {
        const val INPUT_SAMPLE_RATE_HZ = 16_000
        const val OUTPUT_SAMPLE_RATE_HZ = 24_000
        const val CHUNK_SAMPLES = 640 // 40ms @ 16kHz -> 1280 bytes/chunk
        const val CHUNK_BYTES = CHUNK_SAMPLES * 2
        const val INPUT_MIME_TYPE = "audio/pcm;rate=16000"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val capturing = AtomicBoolean(false)
    private val muted = AtomicBoolean(false)
    private val playbackActive = AtomicBoolean(false)

    @Volatile private var audioRecord: AudioRecord? = null
    @Volatile private var echoCanceler: AcousticEchoCanceler? = null
    @Volatile private var noiseSuppressor: NoiseSuppressor? = null
    @Volatile private var audioTrack: AudioTrack? = null
    @Volatile private var activeErrorCallback: ((String) -> Unit)? = null
    @Volatile private var activeTypedFailureCallback: ((TypedAudioException) -> Unit)? = null
    @Volatile private var playbackObserver: LivePlaybackObserver? = null
    private val writtenFramesSinceReset = AtomicLong(0L)

    private var captureJob: Job? = null
    private var playbackJob: Job? = null
    private var playbackChannel: Channel<ByteArray>? = null

    override val isCapturing: Boolean
        get() = capturing.get()

    override val isMuted: Boolean
        get() = muted.get()

    override fun startCapture(
        onAudioChunk: suspend (ByteArray) -> Unit,
        onMicLevel: (Float) -> Unit,
        onError: (String) -> Unit
    ): Result<Unit> = startCaptureWithTypedFailure(
        onAudioChunk = onAudioChunk,
        onMicLevel = onMicLevel,
        onError = onError,
        onTypedFailure = { typed -> onError(typed.message ?: "Microphone capture failed.") }
    )

    @SuppressLint("MissingPermission")
    override fun startCaptureWithTypedFailure(
        onAudioChunk: suspend (ByteArray) -> Unit,
        onMicLevel: (Float) -> Unit,
        onError: (String) -> Unit,
        onTypedFailure: (TypedAudioException) -> Unit
    ): Result<Unit> {
        if (capturing.get()) return Result.success(Unit)

        return runCatching {
            val minRecordBytes = AudioRecord.getMinBufferSize(
                INPUT_SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(CHUNK_BYTES * 4)

            val recorder = createRecorderWithAecFallback(minRecordBytes * 2)
                ?: throw TypedAudioException(
                    isPlayback = false,
                    errorCode = "AUDIO_RECORD_INIT_FAILED",
                    message = "Microphone hardware could not be initialized for live audio."
                )

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                val initState = recorder.state
                runCatching { recorder.release() }
                throw TypedAudioException(
                    isPlayback = false,
                    errorCode = "AUDIO_RECORD_NOT_INITIALIZED",
                    nativeCode = initState,
                    message = "Microphone could not start in PCM 16kHz mode."
                )
            }

            attachAudioEffects(recorder.audioSessionId)
            activeErrorCallback = onError
            activeTypedFailureCallback = onTypedFailure
            ensurePlaybackStarted(onError, onTypedFailure)

            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                val recState = recorder.recordingState
                releaseEffects()
                runCatching { recorder.release() }
                throw TypedAudioException(
                    isPlayback = false,
                    errorCode = "AUDIO_RECORD_BUSY",
                    nativeCode = recState,
                    message = "Microphone is busy or blocked by another app."
                )
            }

            audioRecord = recorder
            capturing.set(true)
            muted.set(false)

            captureJob = scope.launch {
                val buffer = ByteArray(CHUNK_BYTES)
                try {
                    while (isActive && capturing.get()) {
                        val read = recorder.read(buffer, 0, buffer.size)
                        if (read > 0) {
                            if (!muted.get()) {
                                val rms = computeNormalizedRms(buffer, read)
                                onMicLevel(rms)
                                onAudioChunk(buffer.copyOf(read))
                            } else {
                                onMicLevel(0f)
                            }
                        } else if (read < 0) {
                            Log.w(TAG, "AudioRecord read returned $read")
                            if (capturing.get()) {
                                onTypedFailure(
                                    TypedAudioException(
                                        isPlayback = false,
                                        errorCode = "AUDIO_RECORD_READ_ERROR",
                                        nativeCode = read,
                                        message = "Microphone stream was interrupted (code=$read)."
                                    )
                                )
                            }
                            break
                        }
                    }
                } catch (e: Exception) {
                    if (capturing.get()) {
                        Log.e(TAG, "Live audio capture loop error", e)
                        onTypedFailure(
                            TypedAudioException(
                                isPlayback = false,
                                errorCode = "AUDIO_RECORD_LOOP_EXCEPTION",
                                message = "Microphone capture stopped unexpectedly.",
                                cause = e
                            )
                        )
                    }
                } finally {
                    onMicLevel(0f)
                }
            }
        }.onFailure { err ->
            Log.e(TAG, "Failed to start live audio capture", err)
            stopCaptureInternal()
        }
    }

    override fun setMuted(muted: Boolean) {
        this.muted.set(muted)
    }

    override fun enqueuePlaybackPcm(pcm24kBytes: ByteArray) {
        if (pcm24kBytes.isEmpty()) return
        ensurePlaybackStarted(activeErrorCallback, activeTypedFailureCallback)
        if (!playbackActive.get()) return
        playbackChannel?.trySend(pcm24kBytes)
    }

    override fun interruptPlayback() {
        // Drain queued chunks first so stale AI speech does not play after barge-in.
        val ch = playbackChannel
        if (ch != null) {
            while (ch.tryReceive().isSuccess) {
                // discard
            }
        }
        val track = audioTrack
        runCatching {
            if (track != null) {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                }
                track.flush()
                if (playbackActive.get()) {
                    track.play()
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "AudioTrack flush error during interruption", err)
        }
        writtenFramesSinceReset.set(0L)
        playbackObserver?.onPlaybackInterrupted()
    }

    override fun setPlaybackObserver(observer: LivePlaybackObserver?) {
        playbackObserver = observer
    }

    override fun currentPlaybackHeadFrame(): Long {
        val track = audioTrack ?: return 0L
        if (!playbackActive.get()) return 0L
        return runCatching { track.playbackHeadPosition.toLong() and 0xFFFFFFFFL }.getOrDefault(0L)
    }

    override fun currentWrittenFrames(): Long = writtenFramesSinceReset.get()

    override fun isPlaybackCurrentlyActive(): Boolean {
        val track = audioTrack ?: return false
        return playbackActive.get() && runCatching {
            track.playState == AudioTrack.PLAYSTATE_PLAYING
        }.getOrDefault(false)
    }

    override fun stopAll() {
        stopCaptureInternal()
        stopPlaybackInternal()
    }

    @SuppressLint("MissingPermission")
    private fun createRecorderWithAecFallback(bufferBytes: Int): AudioRecord? {
        val sources = listOf(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC
        )
        for (source in sources) {
            val candidate = runCatching {
                AudioRecord(
                    source,
                    INPUT_SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes
                )
            }.getOrNull()
            if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                return candidate
            }
            runCatching { candidate?.release() }
        }
        return null
    }

    private fun attachAudioEffects(audioSessionId: Int) {
        releaseEffects()
        runCatching {
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(audioSessionId)?.apply { enabled = true }
            }
        }.onFailure { Log.w(TAG, "AcousticEchoCanceler unavailable: ${it.message}") }
        runCatching {
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(audioSessionId)?.apply { enabled = true }
            }
        }.onFailure { Log.w(TAG, "NoiseSuppressor unavailable: ${it.message}") }
    }

    private fun releaseEffects() {
        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
    }

    private fun ensurePlaybackStarted(
        onPlaybackError: ((String) -> Unit)? = activeErrorCallback,
        onTypedPlaybackError: ((TypedAudioException) -> Unit)? = activeTypedFailureCallback
    ) {
        fun reportPlaybackFailure(errorCode: String, nativeCode: Int? = null, message: String, cause: Throwable? = null) {
            val typed = TypedAudioException(
                isPlayback = true,
                errorCode = errorCode,
                nativeCode = nativeCode,
                message = message,
                cause = cause
            )
            if (onTypedPlaybackError != null) {
                onTypedPlaybackError.invoke(typed)
            } else {
                onPlaybackError?.invoke(message)
            }
        }

        if (playbackActive.get() && audioTrack != null) return
        val minTrackBytes = AudioTrack.getMinBufferSize(
            OUTPUT_SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4800)

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(OUTPUT_SAMPLE_RATE_HZ)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minTrackBytes * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrElse { err ->
            Log.e(TAG, "AudioTrack creation failed: ${err.javaClass.simpleName}")
            reportPlaybackFailure(
                errorCode = "AUDIO_TRACK_CREATE_FAILED",
                message = "Speaker playback could not start in 24kHz PCM mode.",
                cause = err
            )
            return
        }

        if (track.state != AudioTrack.STATE_INITIALIZED) {
            val state = track.state
            runCatching { track.release() }
            Log.e(TAG, "AudioTrack failed to initialize (state=$state)")
            reportPlaybackFailure(
                errorCode = "AUDIO_TRACK_NOT_INITIALIZED",
                nativeCode = state,
                message = "Speaker playback could not start in 24kHz PCM mode."
            )
            return
        }

        val ch = Channel<ByteArray>(capacity = 256)
        audioTrack = track
        playbackChannel = ch
        playbackActive.set(true)

        val playResult = runCatching { track.play() }
        if (playResult.isFailure) {
            val playErr = playResult.exceptionOrNull()
            Log.e(TAG, "AudioTrack play() failed: ${playErr?.javaClass?.simpleName}")
            stopPlaybackInternal()
            reportPlaybackFailure(
                errorCode = "AUDIO_TRACK_PLAY_FAILED",
                message = "Speaker playback could not start in 24kHz PCM mode.",
                cause = playErr
            )
            return
        }

        playbackJob = scope.launch {
            try {
                for (chunk in ch) {
                    if (!playbackActive.get() || !isActive) break
                    var offset = 0
                    while (offset < chunk.size && playbackActive.get() && isActive) {
                        val written = track.write(chunk, offset, chunk.size - offset, AudioTrack.WRITE_BLOCKING)
                        if (written < 0) {
                            Log.w(TAG, "AudioTrack write error code=$written")
                            if (playbackActive.get()) {
                                reportPlaybackFailure(
                                    errorCode = "AUDIO_TRACK_WRITE_ERROR",
                                    nativeCode = written,
                                    message = "Speaker playback was interrupted (code=$written)."
                                )
                            }
                            return@launch
                        }
                        if (written == 0) break
                        val startFrame = writtenFramesSinceReset.getAndAdd((written / 2).toLong())
                        playbackObserver?.onOutputPcmWritten(chunk, offset, written, startFrame)
                        offset += written
                    }
                }
            } catch (e: Exception) {
                if (playbackActive.get()) {
                    Log.w(TAG, "AudioTrack write loop ended", e)
                    reportPlaybackFailure(
                        errorCode = "AUDIO_TRACK_LOOP_EXCEPTION",
                        message = "Speaker playback was interrupted.",
                        cause = e
                    )
                }
            }
        }
    }

    private fun stopCaptureInternal() {
        capturing.set(false)
        muted.set(false)
        activeErrorCallback = null
        activeTypedFailureCallback = null
        captureJob?.cancel()
        captureJob = null

        val recorder = audioRecord
        audioRecord = null
        releaseEffects()
        if (recorder != null) {
            runCatching {
                if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    recorder.stop()
                }
            }
            runCatching { recorder.release() }
        }
    }

    private fun stopPlaybackInternal() {
        playbackActive.set(false)
        playbackChannel?.close()
        playbackChannel = null
        playbackJob?.cancel()
        playbackJob = null

        writtenFramesSinceReset.set(0L)
        playbackObserver?.onPlaybackStopped()
        val track = audioTrack
        audioTrack = null
        if (track != null) {
            runCatching {
                track.pause()
                track.flush()
                track.stop()
            }
            runCatching { track.release() }
        }
    }

    private fun computeNormalizedRms(bytes: ByteArray, length: Int): Float {
        if (length < 2) return 0f
        var sumSq = 0.0
        var count = 0
        var i = 0
        while (i + 1 < length) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt()
            val sample = ((hi shl 8) or lo).toShort().toDouble()
            sumSq += sample * sample
            count++
            i += 2
        }
        if (count == 0) return 0f
        val rms = sqrt(sumSq / count)
        return abs((rms / 12_000.0).toFloat()).coerceIn(0f, 1f)
    }
}
