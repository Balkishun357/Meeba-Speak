package com.example.avatarprototype

import android.util.Log

/**
 * Structured, non-PII diagnostic snapshot for the fresh independent AI Coach 3D prototype.
 * All runtime logs strictly use tag [TAG] (`MeebaAvatarPrototype`) so physical-device testing
 * can filter cleanly with `adb logcat -s MeebaAvatarPrototype`.
 */
data class ProtoDiagnosticSnapshot(
    val assetLoaded: Boolean = false,
    val assetPath: String = ProtoAvatarAssetSpec.ASSET_PATH,
    val assetBytes: Int = 0,
    val entityCount: Int = 0,
    val renderableCount: Int = 0,
    val morphEntityCount: Int = 0,
    val clipsLoaded: List<String> = emptyList(),
    val rendererInitialized: Boolean = false,
    val surfaceReady: Boolean = false,
    val surfaceWidthPx: Int = 0,
    val surfaceHeightPx: Int = 0,
    val staticPoseOnly: Boolean = true,
    val animationState: ProtoAnimState = ProtoAnimState.STATIC_IDLE,
    val audioObserverConnected: Boolean = false,
    val liveLipSyncActive: Boolean = false,
    val framesRendered: Long = 0L,
    val fps: Float = 0f,
    val modelBounds: String = "n/a",
    val cameraInfo: String = "n/a",
    val playbackHeadFrame: Long = 0L,
    val rmsEnergy: Float = 0f,
    val jawOpen: Float = 0f,
    val renderError: String? = null
) {
    val hasError: Boolean get() = !renderError.isNullOrBlank()
}

object ProtoAvatarLogger {
    const val TAG = "MeebaAvatarPrototype"

    fun info(stage: String, message: String) {
        runCatching { Log.i(TAG, "[$stage] $message") }
    }

    fun warn(stage: String, message: String, error: Throwable? = null) {
        runCatching {
            if (error != null) Log.w(TAG, "[$stage] $message", error)
            else Log.w(TAG, "[$stage] $message")
        }
    }

    fun error(stage: String, message: String, error: Throwable? = null) {
        runCatching {
            if (error != null) Log.e(TAG, "[$stage] $message", error)
            else Log.e(TAG, "[$stage] $message")
        }
    }
}
