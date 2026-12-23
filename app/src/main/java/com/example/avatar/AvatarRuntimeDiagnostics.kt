package com.example.avatar

import android.util.Log
import com.example.BuildConfig

/**
 * Exact runtime diagnostic states for Phase C.1.3 AI Coach 3D Avatar isolation.
 * Only displayed visibly inside Debug/QA builds; Release builds keep diagnostics suppressed.
 */
enum class AvatarDiagnosticState {
    FEATURE_DISABLED,
    ROLE_NOT_ELIGIBLE,
    COMPOSABLE_NOT_CREATED,
    CONTAINER_SIZE_INVALID,
    ASSET_LOAD_FAILED,
    FILAMENT_INITIALIZATION_FAILED,
    SURFACE_NOT_READY,
    MODEL_NOT_IN_CAMERA_VIEW,
    RENDER_LOOP_NOT_RUNNING,
    RENDERING_ACTIVE,
    FALLBACK_ACTIVE
}

enum class AvatarDisplayMode(val label: String) {
    LIVE_3D("Live 3D avatar"),
    STATIC_3D("Static 3D avatar"),
    STATIC_2D_FALLBACK("Static 2D fallback"),
    RENDERER_UNAVAILABLE("Renderer unavailable")
}

/**
 * Privacy-safe snapshot of avatar runtime state (zero child speech, transcripts, audio, or PII).
 */
data class AvatarDiagnosticSnapshot(
    val state: AvatarDiagnosticState = AvatarDiagnosticState.COMPOSABLE_NOT_CREATED,
    val reason: String = "Waiting for Coach avatar initialization",
    val displayMode: AvatarDisplayMode = AvatarDisplayMode.RENDERER_UNAVAILABLE,
    val buildType: String = BuildConfig.BUILD_TYPE,
    val versionCode: Int = BuildConfig.VERSION_CODE,
    val versionName: String = BuildConfig.VERSION_NAME,
    val featureFlagEnabled: Boolean = BuildConfig.ENABLE_AI_COACH_3D_AVATAR_POC,
    val roleId: String = "",
    val containerWidthPx: Int = 0,
    val containerHeightPx: Int = 0,
    val surfaceWidthPx: Int = 0,
    val surfaceHeightPx: Int = 0,
    val glbByteCount: Int = 0,
    val entityCount: Int = 0,
    val renderableCount: Int = 0,
    val morphEntityCount: Int = 0,
    val modelBoundsSummary: String = "n/a",
    val cameraSummary: String = "n/a",
    val framesRendered: Long = 0L,
    val lastError: String? = null
) {
    fun compactSummary(): String = buildString {
        append("${state.name} • ${displayMode.label}")
        append("\n$reason")
        append("\nbuild=${buildType.uppercase()} v$versionName ($versionCode) flag=$featureFlagEnabled role=$roleId")
        append("\nbox=${containerWidthPx}x${containerHeightPx} surf=${surfaceWidthPx}x${surfaceHeightPx} glb=${glbByteCount}B ent=$entityCount frames=$framesRendered")
        if (modelBoundsSummary != "n/a") {
            append("\nbounds=$modelBoundsSummary")
        }
        if (!lastError.isNullOrBlank()) {
            append("\nerr=${lastError.take(120)}")
        }
    }
}

/**
 * Structured logger under the single Phase C.1.3 QA tag `MeebaAvatarRuntime`.
 * Strictly gated to Debug builds and never logs child speech, transcripts, audio, or PII.
 */
object MeebaAvatarRuntimeLogger {
    const val TAG = "MeebaAvatarRuntime"

    fun info(event: String, detail: String) {
        if (!BuildConfig.DEBUG) return
        runCatching { Log.i(TAG, "[$event] $detail") }
    }

    fun warn(event: String, detail: String, cause: Throwable? = null) {
        if (!BuildConfig.DEBUG) return
        runCatching {
            if (cause != null) {
                Log.w(TAG, "[$event] $detail", cause)
            } else {
                Log.w(TAG, "[$event] $detail")
            }
        }
    }

    /**
     * Records non-PII renderer or asset failures under tag `MeebaAvatarRuntime` in both debug and
     * remote-flag release builds so real-device crashes/fallbacks remain diagnosable.
     */
    fun error(event: String, detail: String, cause: Throwable? = null) {
        runCatching {
            if (cause != null) {
                Log.e(TAG, "[$event] $detail", cause)
            } else {
                Log.e(TAG, "[$event] $detail")
            }
        }
    }

    fun snapshot(snap: AvatarDiagnosticSnapshot) {
        if (!BuildConfig.DEBUG) return
        val line = "state=${snap.state.name} mode=${snap.displayMode.name} " +
            "build=${snap.buildType} v=${snap.versionName}(${snap.versionCode}) " +
            "flag=${snap.featureFlagEnabled} role=${snap.roleId} " +
            "box=${snap.containerWidthPx}x${snap.containerHeightPx} " +
            "surf=${snap.surfaceWidthPx}x${snap.surfaceHeightPx} " +
            "glbBytes=${snap.glbByteCount} entities=${snap.entityCount} " +
            "renderables=${snap.renderableCount} morphEntities=${snap.morphEntityCount} " +
            "frames=${snap.framesRendered} bounds=${snap.modelBoundsSummary} " +
            "cam=${snap.cameraSummary} reason=\"${snap.reason}\"" +
            (if (!snap.lastError.isNullOrBlank()) " err=\"${snap.lastError}\"" else "")
        runCatching { Log.i(TAG, line) }
    }
}
