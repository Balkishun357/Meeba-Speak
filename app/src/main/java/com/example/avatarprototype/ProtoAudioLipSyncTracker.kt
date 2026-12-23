package com.example.avatarprototype

import com.example.avatar.LivePlaybackObserver
import com.example.avatar.PlaybackAudioMonitor
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Read-only playback-synchronized acoustic feature tracker for the independent AI Coach prototype.
 *
 * Design guarantees:
 * - Never opens a microphone or plays audio.
 * - Attaches read-only to [PlaybackAudioMonitor] (`LiveAudioDuplexController`).
 * - Aligns extracted 20 ms feature windows directly to `AudioTrack.playbackHeadPosition`
 *   so mouth movement tracks audible speaker output rather than network arrival bursts.
 * - Immediately wipes buffered windows and latches interrupted state on interruption/stop.
 * - Language-agnostic (English, Hindi, Hinglish) acoustic energy & spectral band estimation
 *   — explicitly NOT phoneme-perfect viseme alignment.
 */
class ProtoAudioLipSyncTracker(
    private val sampleRateHz: Int = ProtoAvatarAssetSpec.SAMPLE_RATE_HZ
) : LivePlaybackObserver {

    companion object {
        const val WINDOW_SAMPLES = 480 // 20 ms @ 24 kHz
        private const val MAX_WINDOWS = 160 // ~3.2 s ring buffer
        private const val VOICED_RMS_THRESHOLD = 0.015f
    }

    private val lock = ReentrantLock()
    private val ring = ArrayDeque<ProtoAudioFeatures>(MAX_WINDOWS)
    private var monitor: PlaybackAudioMonitor? = null
    @Volatile
    private var interrupted = false
    @Volatile
    private var lastWrittenFrame = 0L

    val isObserverConnected: Boolean
        get() = lock.withLock { monitor != null }

    fun attach(playbackMonitor: PlaybackAudioMonitor?) {
        lock.withLock {
            if (monitor === playbackMonitor) return
            monitor?.setPlaybackObserver(null)
            monitor = playbackMonitor
            playbackMonitor?.setPlaybackObserver(this)
            ring.clear()
            interrupted = false
            lastWrittenFrame = 0L
        }
        ProtoAvatarLogger.info(
            "audio",
            "Playback observer attached=${playbackMonitor != null}"
        )
    }

    fun detach() {
        lock.withLock {
            monitor?.setPlaybackObserver(null)
            monitor = null
            ring.clear()
            interrupted = false
            lastWrittenFrame = 0L
        }
        ProtoAvatarLogger.info("audio", "Playback observer detached")
    }

    override fun onOutputPcmWritten(
        pcm24kBytes: ByteArray,
        byteOffset: Int,
        byteLength: Int,
        startFrameIndex: Long
    ) {
        if (byteLength < 2) return
        val safeStart = byteOffset.coerceAtLeast(0)
        val safeEnd = (safeStart + byteLength).coerceAtMost(pcm24kBytes.size)
        val totalSamples = (safeEnd - safeStart) / 2
        if (totalSamples <= 0) return

        val extracted = ArrayList<ProtoAudioFeatures>((totalSamples / WINDOW_SAMPLES) + 1)
        var offsetSample = 0
        while (offsetSample < totalSamples) {
            val count = minOf(WINDOW_SAMPLES, totalSamples - offsetSample)
            if (count >= 64) {
                extracted.add(
                    extractFeatures(
                        bytes = pcm24kBytes,
                        byteStart = safeStart + offsetSample * 2,
                        sampleCount = count,
                        startFrameIndex = startFrameIndex + offsetSample
                    )
                )
            }
            offsetSample += count
        }

        lock.withLock {
            if (startFrameIndex < lastWrittenFrame) {
                // Playback head reset for a new utterance turn.
                ring.clear()
            }
            interrupted = false
            for (feat in extracted) {
                if (ring.size >= MAX_WINDOWS) ring.removeFirst()
                ring.addLast(feat)
            }
            lastWrittenFrame = startFrameIndex + totalSamples
        }
    }

    override fun onPlaybackInterrupted() {
        lock.withLock {
            ring.clear()
            interrupted = true
            lastWrittenFrame = 0L
        }
        ProtoAvatarLogger.info("audio", "Playback interrupted — mouth buffer cleared")
    }

    override fun onPlaybackStopped() {
        lock.withLock {
            ring.clear()
            interrupted = false
            lastWrittenFrame = 0L
        }
    }

    data class SampleSnapshot(
        val features: ProtoAudioFeatures,
        val isTrackPlaying: Boolean,
        val wasInterrupted: Boolean,
        val playbackHeadFrame: Long,
        val bufferedMs: Long,
        val observerConnected: Boolean
    )

    fun sampleAtCurrentPlaybackHead(): SampleSnapshot {
        return lock.withLock {
            val mon = monitor
            val active = mon?.isPlaybackCurrentlyActive() == true
            val headFrame = mon?.currentPlaybackHeadFrame() ?: 0L
            val writtenFrames = mon?.currentWrittenFrames() ?: lastWrittenFrame

            if (interrupted) {
                return@withLock SampleSnapshot(
                    features = ProtoAudioFeatures.SILENCE,
                    isTrackPlaying = false,
                    wasInterrupted = true,
                    playbackHeadFrame = headFrame,
                    bufferedMs = 0L,
                    observerConnected = mon != null
                )
            }

            if (!active || ring.isEmpty()) {
                return@withLock SampleSnapshot(
                    features = ProtoAudioFeatures.SILENCE,
                    isTrackPlaying = active,
                    wasInterrupted = false,
                    playbackHeadFrame = headFrame,
                    bufferedMs = 0L,
                    observerConnected = mon != null
                )
            }

            // Discard stale windows strictly behind playbackHeadFrame
            while (ring.size > 1 && ring.first().startFrameIndex + WINDOW_SAMPLES < headFrame) {
                ring.removeFirst()
            }

            val current = ring.firstOrNull { f ->
                headFrame >= f.startFrameIndex - (WINDOW_SAMPLES / 2) &&
                    headFrame <= f.startFrameIndex + WINDOW_SAMPLES * 2
            } ?: if (headFrame <= ring.first().startFrameIndex + WINDOW_SAMPLES * 3) {
                ring.first()
            } else {
                ProtoAudioFeatures.SILENCE
            }

            val remainingFrames = (writtenFrames - headFrame).coerceAtLeast(0L)
            val bufferedMs = (remainingFrames * 1000L) / sampleRateHz
            SampleSnapshot(
                features = current,
                isTrackPlaying = true,
                wasInterrupted = false,
                playbackHeadFrame = headFrame,
                bufferedMs = bufferedMs,
                observerConnected = true
            )
        }
    }

    private fun extractFeatures(
        bytes: ByteArray,
        byteStart: Int,
        sampleCount: Int,
        startFrameIndex: Long
    ): ProtoAudioFeatures {
        var sumSq = 0.0
        var zeroCrossings = 0
        var prevSample = 0f

        // Simple 1-pole low/high spectral split (fast, allocation-free, great for vowel vs sibilant cueing)
        var lpState = 0f
        var lowSq = 0.0
        var midSq = 0.0
        var highSq = 0.0
        var prevLp = 0f

        for (i in 0 until sampleCount) {
            val idx = byteStart + i * 2
            val lo = bytes[idx].toInt() and 0xFF
            val hi = bytes[idx + 1].toInt()
            val pcm16 = (hi shl 8) or lo
            val sample = pcm16 / 32768f

            sumSq += (sample * sample).toDouble()
            if (i > 0 && ((prevSample >= 0f && sample < 0f) || (prevSample < 0f && sample >= 0f))) {
                zeroCrossings++
            }
            prevSample = sample

            // ~550 Hz low-pass @ 24 kHz
            lpState += 0.135f * (sample - lpState)
            val highPass = sample - lpState
            // ~2.4 kHz approximate mid/high split via difference
            val bandMid = lpState - prevLp
            prevLp = lpState

            lowSq += (lpState * lpState).toDouble()
            midSq += (bandMid * bandMid).toDouble() * 6.0
            highSq += (highPass * highPass).toDouble()
        }

        val rms = sqrt(sumSq / sampleCount).toFloat().coerceIn(0f, 1f)
        val zcr = (zeroCrossings.toFloat() / sampleCount.coerceAtLeast(1)).coerceIn(0f, 1f)
        val totalBand = (lowSq + midSq + highSq).coerceAtLeast(1e-9)
        val lowRatio = (lowSq / totalBand).toFloat().coerceIn(0f, 1f)
        val midRatio = (midSq / totalBand).toFloat().coerceIn(0f, 1f)
        val highRatio = (highSq / totalBand).toFloat().coerceIn(0f, 1f)
        val isVoiced = rms >= VOICED_RMS_THRESHOLD && abs(zcr) < 0.45f

        return ProtoAudioFeatures(
            rmsEnergy = rms,
            lowBandRatio = lowRatio,
            midBandRatio = midRatio,
            highBandRatio = highRatio,
            zeroCrossingRate = zcr,
            isVoiced = isVoiced,
            startFrameIndex = startFrameIndex
        )
    }
}
