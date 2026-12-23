package com.example.avatar

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Pure-Kotlin, zero-network, zero-allocation-per-read acoustic lip-sync analyzer driven by
 * the **actual AudioTrack playbackHeadPosition** rather than incoming network PCM arrival.
 *
 * Contract:
 * - Sample rate: 24,000 Hz, 16-bit signed PCM, mono, little-endian (matching LiveAudioDuplexController).
 * - Window size: 480 samples = 20 ms per feature frame.
 * - Ring capacity: 512 windows (~10.24 seconds of buffered look-behind/ahead).
 * - Language-agnostic: uses RMS + low/mid/high band energy proxies + zero-crossing rate,
 *   so English, Hindi, and Hinglish speech drive lip shape uniformly without script dictionaries.
 */
class PlaybackSyncedAudioLipSyncAnalyzer(
    private val sampleRateHz: Int = DEFAULT_SAMPLE_RATE_HZ,
    private val windowSamples: Int = WINDOW_SAMPLES,
    private val ringCapacity: Int = RING_CAPACITY
) : LivePlaybackObserver {

    companion object {
        const val DEFAULT_SAMPLE_RATE_HZ = 24_000
        const val WINDOW_SAMPLES = 480 // 20 ms @ 24 kHz
        const val RING_CAPACITY = 512
        private const val NOISE_FLOOR_RMS = 0.025f
        private const val RMS_NORM_DIVISOR = 9_500.0
    }

    private val lock = Any()
    private val ring = arrayOfNulls<AudioSpeechFeatures>(ringCapacity)
    private val pendingSamples = ShortArray(windowSamples)
    private var pendingCount = 0
    private var pendingStartFrame = 0L
    private var lastWrittenEndFrame = 0L
    private var prevSample = 0f
    private var lowPassState = 0f

    @Volatile
    private var interrupted = false

    @Volatile
    private var lastInterruptedAtNanos = 0L

    override fun onOutputPcmWritten(
        pcm24kBytes: ByteArray,
        byteOffset: Int,
        byteLength: Int,
        startFrameIndex: Long
    ) {
        if (byteLength < 2) return
        val endByte = (byteOffset + byteLength).coerceAtMost(pcm24kBytes.size)
        synchronized(lock) {
            interrupted = false
            lastInterruptedAtNanos = 0L
            // If AudioTrack restarted/flushed and frame counter jumped backward, clear stale windows.
            if (startFrameIndex < lastWrittenEndFrame - windowSamples) {
                clearLocked()
            }
            if (pendingCount == 0) {
                pendingStartFrame = startFrameIndex
            }
            var curFrame = startFrameIndex
            var i = byteOffset
            while (i + 1 < endByte) {
                val lo = pcm24kBytes[i].toInt() and 0xFF
                val hi = pcm24kBytes[i + 1].toInt()
                val sample = ((hi shl 8) or lo).toShort()
                if (pendingCount == 0) {
                    pendingStartFrame = curFrame
                }
                pendingSamples[pendingCount++] = sample
                curFrame++
                if (pendingCount == windowSamples) {
                    val feat = extractWindowFeatures(pendingSamples, windowSamples, pendingStartFrame)
                    storeWindow(feat)
                    pendingCount = 0
                }
                i += 2
            }
            lastWrittenEndFrame = curFrame
        }
    }

    override fun onPlaybackInterrupted() {
        synchronized(lock) {
            interrupted = true
            lastInterruptedAtNanos = System.nanoTime()
            clearLocked()
        }
    }

    override fun onPlaybackStopped() {
        synchronized(lock) {
            interrupted = true
            lastInterruptedAtNanos = 0L
            clearLocked()
        }
    }

    /**
     * Returns true briefly after [onPlaybackInterrupted] until fresh output PCM resumes,
     * allowing [AvatarStateMapper] to enter [AvatarAnimationState.INTERRUPTED] cleanly.
     */
    fun isRecentlyInterrupted(
        nowNanos: Long = System.nanoTime(),
        windowMs: Long = 450L
    ): Boolean {
        val ts = lastInterruptedAtNanos
        if (!interrupted || ts == 0L) return false
        val ageNanos = nowNanos - ts
        return ageNanos in 0L..(windowMs * 1_000_000L)
    }

    /**
     * Returns the exact 20 ms acoustic feature frame currently exiting the speaker at
     * [playbackHeadFrame]. Returns [AudioSpeechFeatures.SILENCE] if playback is stopped,
     * interrupted, or the playback head has passed all written audio.
     */
    fun sampleAtPlaybackHead(
        playbackHeadFrame: Long,
        isTrackPlaying: Boolean,
        outputLatencyFrames: Long = 0L
    ): AudioSpeechFeatures {
        if (!isTrackPlaying || interrupted || playbackHeadFrame < 0L) {
            return AudioSpeechFeatures.SILENCE
        }
        val compensatedFrame = (playbackHeadFrame - outputLatencyFrames).coerceAtLeast(0L)
        synchronized(lock) {
            if (interrupted || lastWrittenEndFrame <= 0L) {
                return AudioSpeechFeatures.SILENCE
            }
            // If playback head caught up with the tail (no unplayed audio remaining), mouth stays closed.
            if (compensatedFrame >= lastWrittenEndFrame) {
                return AudioSpeechFeatures.SILENCE
            }
            val targetWindow = compensatedFrame / windowSamples
            val slot = ((targetWindow % ringCapacity) + ringCapacity).toInt() % ringCapacity
            val exact = ring[slot]
            if (exact != null && exact.startFrameIndex / windowSamples == targetWindow) {
                return exact
            }
            // Tolerate a 1-window edge miss (e.g., partial tail window currently accumulating).
            val prevSlot = ((slot - 1) + ringCapacity) % ringCapacity
            val prev = ring[prevSlot]
            if (prev != null && abs((prev.startFrameIndex / windowSamples) - targetWindow) <= 1L) {
                return prev
            }
            // If we're inside the still-filling partial tail buffer, compute live partial RMS.
            if (pendingCount >= 64 && compensatedFrame >= pendingStartFrame) {
                return extractWindowFeatures(pendingSamples, pendingCount, pendingStartFrame)
            }
            return AudioSpeechFeatures.SILENCE
        }
    }

    /** How many milliseconds of unplayed audio remain ahead of [playbackHeadFrame]. */
    fun bufferedMillisAhead(playbackHeadFrame: Long): Long {
        synchronized(lock) {
            val remaining = (lastWrittenEndFrame - playbackHeadFrame).coerceAtLeast(0L)
            return (remaining * 1000L) / sampleRateHz
        }
    }

    fun clear() {
        synchronized(lock) {
            interrupted = false
            lastInterruptedAtNanos = 0L
            clearLocked()
        }
    }

    private fun storeWindow(features: AudioSpeechFeatures) {
        val windowIdx = (features.startFrameIndex / windowSamples).coerceAtLeast(0L)
        val slot = (windowIdx % ringCapacity).toInt()
        ring[slot] = features
    }

    private fun clearLocked() {
        ring.fill(null)
        pendingCount = 0
        pendingStartFrame = 0L
        lastWrittenEndFrame = 0L
        prevSample = 0f
        lowPassState = 0f
    }

    private fun extractWindowFeatures(
        samples: ShortArray,
        count: Int,
        startFrameIndex: Long
    ): AudioSpeechFeatures {
        if (count <= 0) return AudioSpeechFeatures.SILENCE
        var sumSq = 0.0
        var lowEnergy = 0.0
        var midEnergy = 0.0
        var highEnergy = 0.0
        var zeroCrossings = 0

        var lp = lowPassState
        var prev = prevSample
        // Simple 1-pole crossover @ ~650 Hz (alpha ≈ 0.16 @ 24 kHz)
        val alphaLow = 0.16f

        for (i in 0 until count) {
            val x = samples[i].toFloat()
            val xNorm = x / 32768f
            sumSq += x.toDouble() * x.toDouble()

            lp += alphaLow * (xNorm - lp)
            val high = xNorm - prev
            val mid = xNorm - lp - high * 0.45f

            lowEnergy += (lp * lp).toDouble()
            midEnergy += (mid * mid).toDouble()
            highEnergy += (high * high).toDouble()

            if ((prev >= 0f && xNorm < 0f) || (prev < 0f && xNorm >= 0f)) {
                zeroCrossings++
            }
            prev = xNorm
        }
        lowPassState = lp
        prevSample = prev

        val rms = (sqrt(sumSq / count) / RMS_NORM_DIVISOR).toFloat().coerceIn(0f, 1f)
        val totalBand = (lowEnergy + midEnergy + highEnergy).coerceAtLeast(1e-9)
        val lowRatio = (lowEnergy / totalBand).toFloat().coerceIn(0f, 1f)
        val midRatio = (midEnergy / totalBand).toFloat().coerceIn(0f, 1f)
        val highRatio = (highEnergy / totalBand).toFloat().coerceIn(0f, 1f)
        val zcr = (zeroCrossings.toFloat() / count.toFloat()).coerceIn(0f, 1f)
        val voiced = rms >= NOISE_FLOOR_RMS

        return AudioSpeechFeatures(
            rmsEnergy = if (voiced) rms else 0f,
            lowBandRatio = if (voiced) lowRatio else 0f,
            midBandRatio = if (voiced) midRatio else 0f,
            highBandRatio = if (voiced) highRatio else 0f,
            zeroCrossingRate = if (voiced) zcr else 0f,
            isVoiced = voiced,
            startFrameIndex = startFrameIndex
        )
    }
}
