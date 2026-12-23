package com.example.avatarprototype

/**
 * Isolated data models for the fresh independent AI Coach 3D Avatar Prototype.
 * Asset: `avatar_prototype/meeba_coach_proto.glb`
 */
object ProtoAvatarAssetSpec {
    const val ASSET_PATH = "avatar_prototype/meeba_coach_proto.glb"
    const val TARGET_FRAME_INTERVAL_MS = 33L // ~30 fps cap to protect mobile battery & thermals
    const val MAX_SESSION_SECONDS = 8 * 60 // 8-minute Live Coach session window
    const val SAMPLE_RATE_HZ = 24_000
}

enum class ProtoAnimState(val label: String) {
    STATIC_IDLE("Static Idle"),
    LISTENING("Listening"),
    SPEAKING("Speaking"),
    THINKING("Thinking"),
    INTERRUPTED("Interrupted"),
    ERROR("Error"),
    DISCONNECTED("Disconnected")
}

/**
 * Optional manual QA preview override (used ONLY in debug builds for isolated verification).
 */
enum class ProtoPreviewMode(val label: String) {
    LIVE_AUTO("Auto"),
    STATIC_IDLE("Static"),
    PREVIEW_IDLE("Idle"),
    PREVIEW_SPEAKING("Speak"),
    PREVIEW_THINKING("Think"),
    PREVIEW_BLINK("Blink")
}

/**
 * Read-only acoustic energy & spectral band slice from one 20 ms window (480 samples @ 24 kHz PCM16 LE mono).
 *
 * IMPORTANT: This is an acoustic energy/spectral estimator for expressive, low-latency mouth animation
 * across English, Hindi, and Hinglish. It is NOT phoneme-perfect viseme alignment.
 */
data class ProtoAudioFeatures(
    val rmsEnergy: Float = 0f,
    val lowBandRatio: Float = 0f,
    val midBandRatio: Float = 0f,
    val highBandRatio: Float = 0f,
    val zeroCrossingRate: Float = 0f,
    val isVoiced: Boolean = false,
    val startFrameIndex: Long = -1L
) {
    companion object {
        val SILENCE = ProtoAudioFeatures()
    }
}

/**
 * Exact 10 morph target blendshape weights matching `meeba_coach_proto.glb` indices 0..9:
 * [0] jawOpen, [1] mouthOpen, [2] mouthFunnel, [3] mouthSmile, [4] mouthPucker,
 * [5] mouthClose, [6] eyeBlinkLeft, [7] eyeBlinkRight, [8] browUp, [9] browSoftThink
 */
data class ProtoBlendshapes(
    val jawOpen: Float = 0f,
    val mouthOpen: Float = 0f,
    val mouthFunnel: Float = 0f,
    val mouthSmile: Float = 0f,
    val mouthPucker: Float = 0f,
    val mouthClose: Float = 0f,
    val eyeBlinkLeft: Float = 0f,
    val eyeBlinkRight: Float = 0f,
    val browUp: Float = 0f,
    val browSoftThink: Float = 0f
) {
    fun toFloatArray(out: FloatArray = FloatArray(MORPH_TARGET_COUNT)): FloatArray {
        out[0] = jawOpen.coerceIn(0f, 1f)
        out[1] = mouthOpen.coerceIn(0f, 1f)
        out[2] = mouthFunnel.coerceIn(0f, 1f)
        out[3] = mouthSmile.coerceIn(0f, 1f)
        out[4] = mouthPucker.coerceIn(0f, 1f)
        out[5] = mouthClose.coerceIn(0f, 1f)
        out[6] = eyeBlinkLeft.coerceIn(0f, 1f)
        out[7] = eyeBlinkRight.coerceIn(0f, 1f)
        out[8] = browUp.coerceIn(0f, 1f)
        out[9] = browSoftThink.coerceIn(0f, 1f)
        return out
    }

    val isMouthClosed: Boolean
        get() = jawOpen < 0.03f && mouthOpen < 0.03f && mouthFunnel < 0.03f && mouthPucker < 0.03f

    companion object {
        const val MORPH_TARGET_COUNT = 10
        val NEUTRAL = ProtoBlendshapes()
        val ORDERED_TARGET_NAMES = listOf(
            "jawOpen",
            "mouthOpen",
            "mouthFunnel",
            "mouthSmile",
            "mouthPucker",
            "mouthClose",
            "eyeBlinkLeft",
            "eyeBlinkRight",
            "browUp",
            "browSoftThink"
        )
    }
}

data class ProtoPose(
    val yawDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val gazeX: Float = 0f,
    val gazeY: Float = 0f,
    val clipName: String = CLIP_IDLE_LISTEN
) {
    companion object {
        const val CLIP_IDLE_LISTEN = "idle_listen"
        const val CLIP_SPEAKING = "speaking"
        const val CLIP_THINKING = "thinking"
    }
}

data class ProtoFrame(
    val state: ProtoAnimState = ProtoAnimState.STATIC_IDLE,
    val blendshapes: ProtoBlendshapes = ProtoBlendshapes.NEUTRAL,
    val pose: ProtoPose = ProtoPose(),
    val isLiveLipSyncActive: Boolean = false,
    val playbackHeadFrame: Long = 0L,
    val bufferedMs: Long = 0L,
    val rmsEnergy: Float = 0f
)
