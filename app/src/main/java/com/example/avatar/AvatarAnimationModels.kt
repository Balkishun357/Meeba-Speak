package com.example.avatar

/**
 * Read-only playback progress snapshot exposed by [com.example.audio.LiveAudioDuplexController]
 * so avatar lip-sync follows actual AudioTrack playback position rather than incoming network PCM.
 */
interface LivePlaybackObserver {
    fun onOutputPcmWritten(pcm24kBytes: ByteArray, byteOffset: Int, byteLength: Int, startFrameIndex: Long)
    fun onPlaybackInterrupted()
    fun onPlaybackStopped()
}

interface PlaybackAudioMonitor {
    fun setPlaybackObserver(observer: LivePlaybackObserver?)
    /** Actual unsigned 32-bit AudioTrack playbackHeadPosition (frames elapsed since last flush/start). */
    fun currentPlaybackHeadFrame(): Long
    /** Total 24 kHz mono frames handed to AudioTrack.write since the last flush/start. */
    fun currentWrittenFrames(): Long
    /** True only while AudioTrack is actively in PLAYSTATE_PLAYING. */
    fun isPlaybackCurrentlyActive(): Boolean
}

enum class AvatarAnimationState(val displayLabel: String) {
    IDLE("Ready"),
    LISTENING("Listening"),
    THINKING("Thinking"),
    SPEAKING("Speaking"),
    ENCOURAGING("Encouraging"),
    INTERRUPTED("Listening"),
    DISCONNECTED("Disconnected")
}

/**
 * Compact acoustic feature slice extracted from one 20 ms window (480 samples @ 24 kHz PCM mono).
 * Works language-agnostically for English, Hindi (Devanagari speech), and Hinglish.
 */
data class AudioSpeechFeatures(
    val rmsEnergy: Float = 0f,
    val lowBandRatio: Float = 0f,
    val midBandRatio: Float = 0f,
    val highBandRatio: Float = 0f,
    val zeroCrossingRate: Float = 0f,
    val isVoiced: Boolean = false,
    val startFrameIndex: Long = -1L
) {
    companion object {
        val SILENCE = AudioSpeechFeatures()
    }
}

/**
 * Exact 9 morph-target blendshape weights matching `avatars/ai_coach.glb` target indices 0..8.
 * Verified targetNames in glTF:
 * [0] jawOpen, [1] mouthFunnel, [2] mouthSpread, [3] mouthClose, [4] mouthSmile,
 * [5] eyeBlinkLeft, [6] eyeBlinkRight, [7] browInnerUp, [8] browOuterUp
 */
data class AvatarBlendshapeWeights(
    val jawOpen: Float = 0f,
    val mouthFunnel: Float = 0f,
    val mouthSpread: Float = 0f,
    val mouthClose: Float = 0f,
    val mouthSmile: Float = 0f,
    val eyeBlinkLeft: Float = 0f,
    val eyeBlinkRight: Float = 0f,
    val browInnerUp: Float = 0f,
    val browOuterUp: Float = 0f
) {
    fun toFloatArray(out: FloatArray = FloatArray(MORPH_TARGET_COUNT)): FloatArray {
        out[0] = jawOpen.coerceIn(0f, 1f)
        out[1] = mouthFunnel.coerceIn(0f, 1f)
        out[2] = mouthSpread.coerceIn(0f, 1f)
        out[3] = mouthClose.coerceIn(0f, 1f)
        out[4] = mouthSmile.coerceIn(0f, 1f)
        out[5] = eyeBlinkLeft.coerceIn(0f, 1f)
        out[6] = eyeBlinkRight.coerceIn(0f, 1f)
        out[7] = browInnerUp.coerceIn(0f, 1f)
        out[8] = browOuterUp.coerceIn(0f, 1f)
        return out
    }

    val isMouthClosed: Boolean
        get() = jawOpen < 0.03f && mouthFunnel < 0.03f && mouthSpread < 0.03f

    companion object {
        const val MORPH_TARGET_COUNT = 9
        val NEUTRAL = AvatarBlendshapeWeights()
        val ORDERED_TARGET_NAMES = listOf(
            "jawOpen",
            "mouthFunnel",
            "mouthSpread",
            "mouthClose",
            "mouthSmile",
            "eyeBlinkLeft",
            "eyeBlinkRight",
            "browInnerUp",
            "browOuterUp"
        )
    }
}

data class AvatarHeadAndGazePose(
    val yawDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val gazeX: Float = 0f,
    val gazeY: Float = 0f,
    val activeClipName: String = CLIP_IDLE_LISTEN
) {
    companion object {
        const val CLIP_IDLE_LISTEN = "idle_listen"
        const val CLIP_TALK_CALM = "talk_calm"
        const val CLIP_THINK_BRIEF = "think_brief"
        const val CLIP_ENCOURAGING = "encouraging"
        const val CLIP_NOD_WARM = "nod_warm"
    }
}

data class AvatarAnimationFrame(
    val state: AvatarAnimationState = AvatarAnimationState.IDLE,
    val blendshapes: AvatarBlendshapeWeights = AvatarBlendshapeWeights.NEUTRAL,
    val pose: AvatarHeadAndGazePose = AvatarHeadAndGazePose(),
    val isAudioPlaying: Boolean = false,
    val syncBufferedMs: Long = 0L,
    val playbackHeadFrame: Long = 0L,
    val fallbackReason: String? = null
)
