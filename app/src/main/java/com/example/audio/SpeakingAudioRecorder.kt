package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import com.example.data.AudioFeaturesInput
import com.example.diagnostics.ErrorOriginContext
import com.example.diagnostics.MeebaDiagnosticException
import com.example.diagnostics.MeebaErrorReporter
import com.example.diagnostics.TypedAudioException
import java.io.File
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val TAG = "SpeakingAudioRecorder"
private const val RECORDINGS_DIR = "meeba_recordings"
private const val MAX_DURATION_MS = 180_000 // 3 minutes gentle upper cap
private const val MIN_VALID_AUDIO_BYTES = 1_024L // Reject empty or broken MP4 headers
private const val STALE_RECORDING_MAX_AGE_MS = 24L * 60L * 60L * 1000L

/**
 * Pure, unit-testable audio metrics calculator operating on sampled MediaRecorder
 * amplitude frames (0..32767) and actual recording duration.
 */
object SpeakingAudioMetrics {
    private const val SILENCE_AMPLITUDE_THRESHOLD = 900
    private const val MIN_PAUSE_FRAMES = 4 // ~400ms at 100ms sampling
    private const val FRAME_MS = 100

    fun compute(
        durationMs: Long,
        amplitudeSamples: List<Int>,
        wordCount: Int? = null
    ): AudioFeaturesInput {
        val durationSec = (durationMs / 1000.0).roundToInt().coerceAtLeast(1)
        if (amplitudeSamples.isEmpty()) {
            return AudioFeaturesInput(
                available = true,
                durationSeconds = durationSec,
                wordCount = wordCount,
                clarityNote = "Not provided"
            )
        }

        val maxAmp = amplitudeSamples.maxOrNull() ?: 0
        val rms = sqrt(amplitudeSamples.map { it.toDouble() * it.toDouble() }.average())
        val activeThreshold = (SILENCE_AMPLITUDE_THRESHOLD).coerceAtMost((maxAmp * 0.18).toInt().coerceAtLeast(250))

        var pauseCount = 0
        var totalPauseMs = 0
        var currentRun = 0
        for (amp in amplitudeSamples) {
            if (amp < activeThreshold) {
                currentRun++
            } else {
                if (currentRun >= MIN_PAUSE_FRAMES) {
                    pauseCount++
                    totalPauseMs += currentRun * FRAME_MS
                }
                currentRun = 0
            }
        }
        if (currentRun >= MIN_PAUSE_FRAMES && currentRun < amplitudeSamples.size) {
            pauseCount++
            totalPauseMs += currentRun * FRAME_MS
        }

        val avgPauseMs = if (pauseCount > 0) totalPauseMs / pauseCount else 0

        val clarityNote = when {
            maxAmp < 1400 || rms < 500.0 -> "Soft volume (do not penalise)"
            rms > 16000.0 -> "Some background noise"
            else -> "Clear recording"
        }

        return AudioFeaturesInput(
            available = true,
            durationSeconds = durationSec,
            wordCount = wordCount,
            pauseCount = pauseCount,
            avgPauseMs = if (pauseCount > 0) avgPauseMs else null,
            clarityNote = clarityNote
        )
    }

    /**
     * Normalises raw MediaRecorder amplitude (0..32767) into 0f..1f for live waveform bars.
     */
    fun normalizeAmplitude(rawAmplitude: Int): Float {
        if (rawAmplitude <= 0) return 0.06f
        val scaled = sqrt(rawAmplitude.toFloat() / 22000f)
        return scaled.coerceIn(0.06f, 1.0f)
    }
}

/**
 * Real Android-native MediaRecorder wrapper storing audio strictly inside app-private cache
 * (`context.cacheDir/meeba_recordings/`). Never requests broad storage permissions, never
 * runs in the background, handles AudioFocus interruptions (e.g., phone calls), and never
 * uploads audio blobs into Firestore.
 */
class SpeakingAudioRecorder(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null
    private var isPaused: Boolean = false
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var legacyFocusListener: AudioManager.OnAudioFocusChangeListener? = null

    val activeFile: File? get() = currentFile

    fun startRecording(
        onInterrupted: (reason: String) -> Unit = {},
        onMaxDurationReached: () -> Unit = {}
    ): Result<File> = runCatching {
        stopAndRelease()
        val focusGranted = requestAudioFocus(onInterrupted)
        if (!focusGranted) {
            throw TypedAudioException(
                isPlayback = false,
                errorCode = "AUDIO_FOCUS_BUSY",
                message = "Microphone is currently busy with another call or app."
            )
        }

        val dir = File(context.cacheDir, RECORDINGS_DIR).apply { mkdirs() }
        val file = File(dir, "studio_${System.currentTimeMillis()}.m4a")
        currentFile = file

        val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

        mediaRecorder.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioSamplingRate(16_000)
            setAudioEncodingBitRate(64_000)
            setMaxDuration(MAX_DURATION_MS)
            setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) {
                    onMaxDurationReached()
                }
            }
            setOnErrorListener { _, what, extra ->
                val typedErr = TypedAudioException(
                    isPlayback = false,
                    errorCode = "MEDIA_RECORDER_RUNTIME_ERROR",
                    nativeCode = what,
                    message = "MediaRecorder error what=$what extra=$extra"
                )
                MeebaErrorReporter.report(
                    typedErr,
                    ErrorOriginContext("SpeakingAudioRecorder", "recordAudio", sessionPhase = "RECORDING")
                )
                onInterrupted("Recording stopped right now. Please tap Start Recording to try again.")
            }
            setOutputFile(file.absolutePath)
            prepare()
            start()
        }
        recorder = mediaRecorder
        isPaused = false
        file
    }.let { res ->
        res.fold(
            onSuccess = { Result.success(it) },
            onFailure = { err ->
                stopAndRelease()
                deleteCurrentFile()
                val typed = if (err is TypedAudioException) err else TypedAudioException(
                    isPlayback = false,
                    errorCode = "AUDIO_RECORD_START_FAILED",
                    message = err.message ?: "Failed to start recording",
                    cause = err
                )
                val diag = MeebaErrorReporter.report(
                    typed,
                    ErrorOriginContext("SpeakingAudioRecorder", "startRecording", sessionPhase = "INIT")
                )
                Log.e(TAG, "Failed to start audio recording: ${diag.code}", err)
                Result.failure(MeebaDiagnosticException(diag, typed))
            }
        )
    }

    private fun requestAudioFocus(onInterrupted: (String) -> Unit): Boolean {
        val am = audioManager ?: return true
        val listener = AudioManager.OnAudioFocusChangeListener { change ->
            if (change == AudioManager.AUDIOFOCUS_LOSS ||
                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ||
                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
            ) {
                onInterrupted("Recording paused because another app or phone call needed audio.")
            }
        }
        legacyFocusListener = listener
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener(listener)
                .build()
            focusRequest = req
            am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(
                listener,
                AudioManager.STREAM_VOICE_CALL,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { runCatching { am.abandonAudioFocusRequest(it) } }
            focusRequest = null
        } else {
            @Suppress("DEPRECATION")
            legacyFocusListener?.let { runCatching { am.abandonAudioFocus(it) } }
        }
        legacyFocusListener = null
    }

    fun pauseRecording(): Boolean {
        val r = recorder ?: return false
        if (isPaused) return true
        return runCatching {
            r.pause()
            isPaused = true
            true
        }.getOrDefault(false)
    }

    fun resumeRecording(): Boolean {
        val r = recorder ?: return false
        if (!isPaused) return true
        return runCatching {
            r.resume()
            isPaused = false
            true
        }.getOrDefault(false)
    }

    fun sampleMaxAmplitude(): Int {
        val r = recorder ?: return 0
        if (isPaused) return 0
        return runCatching { r.maxAmplitude }.getOrDefault(0)
    }

    fun stopRecording(): File? {
        val file = currentFile
        val r = recorder
        recorder = null
        isPaused = false
        var stopSucceeded = false
        if (r != null) {
            stopSucceeded = runCatching {
                r.stop()
                true
            }.onFailure {
                Log.w(TAG, "stop() threw (recording too short or interrupted?): ${it.javaClass.simpleName}")
            }.getOrDefault(false)
            runCatching { r.release() }
        }
        abandonAudioFocus()

        if (!stopSucceeded || file == null || !isPlayableAudioFile(file)) {
            deleteCurrentFile()
            return null
        }
        return file
    }

    fun stopAndRelease() {
        val r = recorder
        recorder = null
        isPaused = false
        if (r != null) {
            runCatching { r.stop() }
            runCatching { r.release() }
        }
        abandonAudioFocus()
    }

    fun deleteCurrentFile() {
        runCatching { currentFile?.delete() }
        currentFile = null
    }

    companion object {
        fun isPlayableAudioFile(file: File): Boolean {
            if (!file.exists() || file.length() < MIN_VALID_AUDIO_BYTES) return false
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(file.absolutePath)
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                durationMs >= 400L
            } catch (_: Exception) {
                false
            } finally {
                runCatching { retriever.release() }
            }
        }

        fun clearAllLocalRecordings(context: Context) {
            runCatching {
                val dir = File(context.cacheDir, RECORDINGS_DIR)
                if (dir.exists()) {
                    dir.listFiles()?.forEach { it.delete() }
                }
            }
        }

        fun purgeStaleRecordings(context: Context, nowMs: Long = System.currentTimeMillis()) {
            runCatching {
                val dir = File(context.cacheDir, RECORDINGS_DIR)
                if (dir.exists()) {
                    dir.listFiles()?.forEach { f ->
                        if (nowMs - f.lastModified() > STALE_RECORDING_MAX_AGE_MS) {
                            f.delete()
                        }
                    }
                }
            }
        }
    }
}

/**
 * Lightweight local playback controller backed by Android MediaPlayer.
 */
class SpeakingAudioPlayer {
    private var player: MediaPlayer? = null

    fun play(
        file: File,
        onCompletion: () -> Unit,
        onError: (String) -> Unit
    ): Result<Int> {
        var runtimeErrorReported = false
        return runCatching {
            stop()
            if (!file.exists() || file.length() < MIN_VALID_AUDIO_BYTES) {
                throw TypedAudioException(
                    isPlayback = true,
                    errorCode = "AUDIO_FILE_UNREADABLE",
                    message = "Recording file is missing or unreadable."
                )
            }
            val mp = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    stop()
                    onCompletion()
                }
                setOnErrorListener { _, what, extra ->
                    runtimeErrorReported = true
                    val typed = TypedAudioException(
                        isPlayback = true,
                        errorCode = "MEDIA_PLAYER_RUNTIME_ERROR",
                        nativeCode = what,
                        message = "MediaPlayer error what=$what extra=$extra"
                    )
                    val diag = MeebaErrorReporter.report(
                        typed,
                        ErrorOriginContext("SpeakingAudioPlayer", "play", sessionPhase = "PLAYING")
                    )
                    stop()
                    onError(diag.childMessage)
                    true
                }
                prepare()
                start()
            }
            player = mp
            mp.duration.coerceAtLeast(0)
        }.onFailure { err ->
            stop()
            if (!runtimeErrorReported) {
                val typed = if (err is TypedAudioException) err else TypedAudioException(
                    isPlayback = true,
                    errorCode = "MEDIA_PLAYER_START_FAILED",
                    message = err.message ?: "Playback could not start.",
                    cause = err
                )
                val diag = MeebaErrorReporter.report(
                    typed,
                    ErrorOriginContext("SpeakingAudioPlayer", "play", sessionPhase = "INIT")
                )
                onError(diag.childMessage)
            }
        }
    }

    fun currentPositionMs(): Int = runCatching { player?.currentPosition ?: 0 }.getOrDefault(0)
    fun durationMs(): Int = runCatching { player?.duration ?: 0 }.getOrDefault(0)
    fun isPlaying(): Boolean = runCatching { player?.isPlaying == true }.getOrDefault(false)

    fun stop() {
        val p = player ?: return
        player = null
        runCatching {
            if (p.isPlaying) p.stop()
            p.release()
        }
    }
}
