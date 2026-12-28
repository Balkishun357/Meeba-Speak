package com.example.avatarv2

/**
 * Isolated constants and data models for Meeba AI Coach v2 (`avatar_v2/meeba_coach_v2.glb`).
 * Completely independent from legacy `com.example.avatar` and `com.example.avatarprototype`.
 */
object CoachV2Spec {
    const val ASSET_PATH = "avatar_v2/meeba_coach_v2.glb"
    const val COACH_MESHY_ASSET_PATH = "avatar_v2/meeba_coach_meshy_rigged.glb"
    const val LOG_TAG = "MeebaCoachV2"
    const val SAMPLE_RATE_HZ = 24_000
    const val TARGET_FRAME_INTERVAL_MS = 33L // ~30 fps cap
    const val MAX_SESSION_SECONDS = 8 * 60

    fun assetPathForRole(
        roleId: com.example.data.AIRoleId,
        remoteAssetKey: String? = null
    ): String {
        val normalized = remoteAssetKey?.trim()?.lowercase().orEmpty()
        return when (normalized) {
            "bundled_v2", "meeba_coach_v2" -> ASSET_PATH
            "bundled_meshy", "meeba_coach_meshy_rigged" -> COACH_MESHY_ASSET_PATH
            else -> COACH_MESHY_ASSET_PATH
        }
    }
}

enum class CoachV2State(val displayLabel: String) {
    IDLE("Idle"),
    LISTENING("Listening"),
    SPEAKING("Speaking"),
    SMILING("Smiling"),
    THINKING("Thinking"),
    NODDING("Encouraging"),
    INTERRUPTED("Interrupted"),
    ERROR("Error"),
    DISCONNECTED("Disconnected")
}

/**
 * Interactive visual verification modes (matching the 5 milestone poses + Auto live audio mode).
 */
enum class CoachV2Mode(val label: String) {
    AUTO("Live"),
    IDLE("Idle"),
    SMILE("Smile"),
    SPEAK("Speak"),
    THINK("Think"),
    LISTEN("Listen")
}

/**
 * Read-only acoustic energy & spectral band slice extracted from 20 ms of 24 kHz PCM16 mono output.
 * Honestly labeled: acoustic/spectral viseme estimation (NOT phoneme-perfect forced alignment).
 */
data class CoachV2AudioSlice(
    val rmsEnergy: Float = 0f,
    val lowRatio: Float = 0f,
    val midRatio: Float = 0f,
    val highRatio: Float = 0f,
    val zcr: Float = 0f,
    val isVoiced: Boolean = false,
    val startFrameIndex: Long = -1L
) {
    companion object {
        val SILENCE = CoachV2AudioSlice()
    }
}

/**
 * Exact 30 ordered morph-target blendshape weights matching `meeba_coach_v2.glb` indices 0..29:
 * - 19 L/R facial controls (0..18)
 * - 11 speech visemes (19..29)
 */
data class CoachV2Blendshapes(
    val jawOpen: Float = 0f,
    val mouthOpen: Float = 0f,
    val mouthClose: Float = 0f,
    val mouthSmileLeft: Float = 0f,
    val mouthSmileRight: Float = 0f,
    val mouthFrownLeft: Float = 0f,
    val mouthFrownRight: Float = 0f,
    val mouthFunnel: Float = 0f,
    val mouthPucker: Float = 0f,
    val mouthStretchLeft: Float = 0f,
    val mouthStretchRight: Float = 0f,
    val cheekRaiseLeft: Float = 0f,
    val cheekRaiseRight: Float = 0f,
    val eyeBlinkLeft: Float = 0f,
    val eyeBlinkRight: Float = 0f,
    val browUpLeft: Float = 0f,
    val browUpRight: Float = 0f,
    val browDownLeft: Float = 0f,
    val browDownRight: Float = 0f,
    val visemeSil: Float = 0f,
    val visemeAA: Float = 0f,
    val visemeEE: Float = 0f,
    val visemeOH: Float = 0f,
    val visemeOO: Float = 0f,
    val visemeFV: Float = 0f,
    val visemeMBP: Float = 0f,
    val visemeL: Float = 0f,
    val visemeWQ: Float = 0f,
    val visemeTH: Float = 0f,
    val visemeCH: Float = 0f
) {
    fun toFloatArray(out: FloatArray = FloatArray(MORPH_TARGET_COUNT)): FloatArray {
        out[0] = jawOpen.coerceIn(0f, 1f)
        out[1] = mouthOpen.coerceIn(0f, 1f)
        out[2] = mouthClose.coerceIn(0f, 1f)
        out[3] = mouthSmileLeft.coerceIn(0f, 1f)
        out[4] = mouthSmileRight.coerceIn(0f, 1f)
        out[5] = mouthFrownLeft.coerceIn(0f, 1f)
        out[6] = mouthFrownRight.coerceIn(0f, 1f)
        out[7] = mouthFunnel.coerceIn(0f, 1f)
        out[8] = mouthPucker.coerceIn(0f, 1f)
        out[9] = mouthStretchLeft.coerceIn(0f, 1f)
        out[10] = mouthStretchRight.coerceIn(0f, 1f)
        out[11] = cheekRaiseLeft.coerceIn(0f, 1f)
        out[12] = cheekRaiseRight.coerceIn(0f, 1f)
        out[13] = eyeBlinkLeft.coerceIn(0f, 1f)
        out[14] = eyeBlinkRight.coerceIn(0f, 1f)
        out[15] = browUpLeft.coerceIn(0f, 1f)
        out[16] = browUpRight.coerceIn(0f, 1f)
        out[17] = browDownLeft.coerceIn(0f, 1f)
        out[18] = browDownRight.coerceIn(0f, 1f)
        out[19] = visemeSil.coerceIn(0f, 1f)
        out[20] = visemeAA.coerceIn(0f, 1f)
        out[21] = visemeEE.coerceIn(0f, 1f)
        out[22] = visemeOH.coerceIn(0f, 1f)
        out[23] = visemeOO.coerceIn(0f, 1f)
        out[24] = visemeFV.coerceIn(0f, 1f)
        out[25] = visemeMBP.coerceIn(0f, 1f)
        out[26] = visemeL.coerceIn(0f, 1f)
        out[27] = visemeWQ.coerceIn(0f, 1f)
        out[28] = visemeTH.coerceIn(0f, 1f)
        out[29] = visemeCH.coerceIn(0f, 1f)
        return out
    }

    val isMouthClosed: Boolean
        get() = jawOpen < 0.03f &&
            mouthOpen < 0.03f &&
            visemeAA < 0.03f &&
            visemeEE < 0.03f &&
            visemeOH < 0.03f &&
            visemeOO < 0.03f

    companion object {
        const val MORPH_TARGET_COUNT = 30
        val NEUTRAL = CoachV2Blendshapes()
        val ORDERED_TARGET_NAMES = listOf(
            "jawOpen", "mouthOpen", "mouthClose",
            "mouthSmileLeft", "mouthSmileRight",
            "mouthFrownLeft", "mouthFrownRight",
            "mouthFunnel", "mouthPucker",
            "mouthStretchLeft", "mouthStretchRight",
            "cheekRaiseLeft", "cheekRaiseRight",
            "eyeBlinkLeft", "eyeBlinkRight",
            "browUpLeft", "browUpRight",
            "browDownLeft", "browDownRight",
            "viseme_sil", "viseme_AA", "viseme_EE", "viseme_OH", "viseme_OO",
            "viseme_FV", "viseme_MBP", "viseme_L", "viseme_WQ", "viseme_TH", "viseme_CH"
        )
    }
}

data class CoachV2Pose(
    val yawDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val gazeX: Float = 0f,
    val gazeY: Float = 0f,
    val clipName: String = CLIP_IDLE_LISTEN
) {
    companion object {
        const val CLIP_IDLE_LISTEN = "idle_listen"
        const val CLIP_TALK_CALM = "talk_calm"
        const val CLIP_TALK_ENCOURAGING = "talk_encouraging"
        const val CLIP_THINK_BRIEF = "think_brief"
        const val CLIP_NOD_WARM = "nod_warm"
        const val CLIP_INTERRUPTED = "interrupted"
    }
}

data class CoachV2Frame(
    val state: CoachV2State = CoachV2State.IDLE,
    val blendshapes: CoachV2Blendshapes = CoachV2Blendshapes.NEUTRAL,
    val pose: CoachV2Pose = CoachV2Pose(),
    val isLiveLipSyncActive: Boolean = false,
    val playbackHeadFrame: Long = 0L,
    val rmsEnergy: Float = 0f
)

data class CoachV2Diagnostics(
    val assetLoaded: Boolean = false,
    val assetBytes: Int = 0,
    val embeddedTextureCount: Int = 0,
    val morphEntityCount: Int = 0,
    val boneCount: Int = 0,
    val clips: List<String> = emptyList(),
    val surfaceReady: Boolean = false,
    val surfaceSize: String = "0x0",
    val framesRendered: Long = 0L,
    val fps: Float = 0f,
    val error: String? = null,
    val loadedAssetPath: String = "",
    val fallbackReason: String? = null
)
