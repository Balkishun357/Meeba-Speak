package com.example.avatarv2

import android.util.Log
import com.example.avatar.LivePlaybackObserver
import com.example.avatar.PlaybackAudioMonitor
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Read-only playback-head-synchronized acoustic tracker for Meeba AI Coach v2.
 * Never opens a microphone or plays audio — observes `LiveAudioDuplexController` exclusively.
 */
class CoachV2AudioVisemeTracker(
    private val sampleRateHz: Int = CoachV2Spec.SAMPLE_RATE_HZ
) : LivePlaybackObserver {

    companion object {
        const val WINDOW_SAMPLES = 480 // 20 ms @ 24 kHz
        private const val MAX_WINDOWS = 160
        private const val VOICED_RMS_THRESHOLD = 0.014f
    }

    private val lock = ReentrantLock()
    private val ring = ArrayDeque<CoachV2AudioSlice>(MAX_WINDOWS)
    private var monitor: PlaybackAudioMonitor? = null
    @Volatile private var interrupted = false
    @Volatile private var lastWrittenFrame = 0L

    val isConnected: Boolean get() = lock.withLock { monitor != null }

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
        runCatching { Log.i(CoachV2Spec.LOG_TAG, "[audio] Read-only monitor attached=${playbackMonitor != null}") }
    }

    fun detach() {
        lock.withLock {
            monitor?.setPlaybackObserver(null)
            monitor = null
            ring.clear()
            interrupted = false
            lastWrittenFrame = 0L
        }
    }

    override fun onOutputPcmWritten(
        pcm24kBytes: ByteArray,
        byteOffset: Int,
        byteLength: Int,
        startFrameIndex: Long
    ) {
        if (byteLength < 2) return
        val start = byteOffset.coerceAtLeast(0)
        val end = (start + byteLength).coerceAtMost(pcm24kBytes.size)
        val totalSamples = (end - start) / 2
        if (totalSamples <= 0) return

        val slices = ArrayList<CoachV2AudioSlice>((totalSamples / WINDOW_SAMPLES) + 1)
        var sOff = 0
        while (sOff < totalSamples) {
            val n = minOf(WINDOW_SAMPLES, totalSamples - sOff)
            if (n >= 64) {
                slices.add(extract(pcm24kBytes, start + sOff * 2, n, startFrameIndex + sOff))
            }
            sOff += n
        }

        lock.withLock {
            if (startFrameIndex < lastWrittenFrame) ring.clear()
            interrupted = false
            for (sl in slices) {
                if (ring.size >= MAX_WINDOWS) ring.removeFirst()
                ring.addLast(sl)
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
        runCatching { Log.i(CoachV2Spec.LOG_TAG, "[audio] Interrupted — mouth buffer wiped") }
    }

    override fun onPlaybackStopped() {
        lock.withLock {
            ring.clear()
            interrupted = false
            lastWrittenFrame = 0L
        }
    }

    data class Snapshot(
        val slice: CoachV2AudioSlice,
        val isTrackPlaying: Boolean,
        val wasInterrupted: Boolean,
        val playbackHeadFrame: Long
    )

    fun sampleAtPlaybackHead(): Snapshot = lock.withLock {
        val mon = monitor
        val playing = mon?.isPlaybackCurrentlyActive() == true
        val head = mon?.currentPlaybackHeadFrame() ?: 0L
        if (interrupted) {
            return@withLock Snapshot(CoachV2AudioSlice.SILENCE, false, true, head)
        }
        if (!playing || ring.isEmpty()) {
            return@withLock Snapshot(CoachV2AudioSlice.SILENCE, playing, false, head)
        }
        while (ring.size > 1 && ring.first().startFrameIndex + WINDOW_SAMPLES < head) {
            ring.removeFirst()
        }
        val slice = ring.firstOrNull { f ->
            head >= f.startFrameIndex - (WINDOW_SAMPLES / 2) &&
                head <= f.startFrameIndex + WINDOW_SAMPLES * 2
        } ?: if (head <= ring.first().startFrameIndex + WINDOW_SAMPLES * 3) ring.first() else CoachV2AudioSlice.SILENCE
        Snapshot(slice, true, false, head)
    }

    private fun extract(bytes: ByteArray, byteStart: Int, count: Int, frameIdx: Long): CoachV2AudioSlice {
        var sumSq = 0.0
        var zc = 0
        var prev = 0f
        var lp = 0f
        var prevLp = 0f
        var lowSq = 0.0
        var midSq = 0.0
        var highSq = 0.0
        for (i in 0 until count) {
            val k = byteStart + i * 2
            val pcm16 = (bytes[k + 1].toInt() shl 8) or (bytes[k].toInt() and 0xFF)
            val s = pcm16 / 32768f
            sumSq += (s * s).toDouble()
            if (i > 0 && ((prev >= 0f && s < 0f) || (prev < 0f && s >= 0f))) zc++
            prev = s
            lp += 0.135f * (s - lp)
            val hp = s - lp
            val mid = lp - prevLp
            prevLp = lp
            lowSq += (lp * lp).toDouble()
            midSq += (mid * mid).toDouble() * 6.0
            highSq += (hp * hp).toDouble()
        }
        val rms = sqrt(sumSq / count).toFloat().coerceIn(0f, 1f)
        val zcr = (zc.toFloat() / count).coerceIn(0f, 1f)
        val tot = (lowSq + midSq + highSq).coerceAtLeast(1e-9)
        return CoachV2AudioSlice(
            rmsEnergy = rms,
            lowRatio = (lowSq / tot).toFloat().coerceIn(0f, 1f),
            midRatio = (midSq / tot).toFloat().coerceIn(0f, 1f),
            highRatio = (highSq / tot).toFloat().coerceIn(0f, 1f),
            zcr = zcr,
            isVoiced = rms >= VOICED_RMS_THRESHOLD && abs(zcr) < 0.45f,
            startFrameIndex = frameIdx
        )
    }
}
