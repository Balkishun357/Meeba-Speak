package com.example.avatar

import com.example.BuildConfig
import com.example.ai.LiveConversationFeatureGate
import com.example.data.AIRoleId
import com.google.firebase.Firebase
import com.google.firebase.remoteconfig.ConfigUpdate
import com.google.firebase.remoteconfig.ConfigUpdateListener
import com.google.firebase.remoteconfig.FirebaseRemoteConfigException
import com.google.firebase.remoteconfig.remoteConfig
import com.google.firebase.remoteconfig.remoteConfigSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Controlled feature gate for Meeba Speak's shared 3D Coach Avatar.
 *
 * Rules:
 * - Build-type baseline via `BuildConfig.ENABLE_AI_COACH_3D_AVATAR_POC`:
 *   - `release` (production): `false` by default until flipped remotely after phone testing.
 *   - `debug` (local/QA build): `true` for physical-device validation.
 * - Remote flag key [REMOTE_FLAG_KEY_ENABLE_3D_AVATAR] (Firebase Remote Config, default `false`)
 *   allows turning on release builds without shipping a new APK after device QA passes.
 * - Backed by a reactive [StateFlow] so Compose UI recomposes automatically as soon as
 *   Firebase Remote Config activates a new value (no app restart required).
 * - Enabled for every role where [LiveConversationFeatureGate.isLiveEnabledForRole] is `true`.
 * - Independent of [LiveConversationFeatureGate] so disabling the avatar never affects Gemini Live
 *   voice conversations.
 */
object CoachAvatarFeatureGate {
    val ENABLE_AI_COACH_3D_AVATAR_POC: Boolean
        get() = BuildConfig.ENABLE_AI_COACH_3D_AVATAR_POC

    const val REMOTE_FLAG_KEY_ENABLE_3D_AVATAR: String = "enable_coach_3d_avatar"
    const val AI_COACH_GLB_ASSET_PATH: String = "avatars/ai_coach.glb"
    const val TARGET_FRAME_INTERVAL_MS: Long = 33L // ~30 fps cap for battery & thermal stability

    private val _remoteAvatarFlagFlow = MutableStateFlow(false)

    val remoteAvatarFlagFlow: StateFlow<Boolean> = _remoteAvatarFlagFlow.asStateFlow()

    val isRemoteAvatarFlagEnabled: Boolean
        get() = _remoteAvatarFlagFlow.value

    @Volatile
    private var updateListenerRegistered: Boolean = false

    fun setRemoteAvatarFlag(enabled: Boolean) {
        _remoteAvatarFlagFlow.value = enabled
    }

    fun isAvatarFeatureEnabled(
        pocFlagOverride: Boolean = ENABLE_AI_COACH_3D_AVATAR_POC,
        remoteFlagOverride: Boolean = isRemoteAvatarFlagEnabled
    ): Boolean = pocFlagOverride || remoteFlagOverride

    fun isAvatarEnabledForRole(
        roleId: AIRoleId,
        pocFlagOverride: Boolean = ENABLE_AI_COACH_3D_AVATAR_POC,
        remoteFlagOverride: Boolean = isRemoteAvatarFlagEnabled,
        allowRemainingLiveRoles: Boolean = LiveConversationFeatureGate.ENABLE_LIVE_ALL_ROLES_PREVIEW
    ): Boolean {
        val baseEnabled = isAvatarFeatureEnabled(
            pocFlagOverride = pocFlagOverride,
            remoteFlagOverride = remoteFlagOverride
        )
        val roleCfg = com.example.config.RemoteAppConfigStore.roleConfig(roleId)
        val roleAvatarAllowed = com.example.config.RemoteAppConfigPolicy.isRoleAvatar3dAllowed(
            roleConfig = roleCfg,
            globalRemoteFlag = baseEnabled
        )
        return roleAvatarAllowed && LiveConversationFeatureGate.isLiveEnabledForRole(
            roleId = roleId,
            allowRemainingRoles = allowRemainingLiveRoles
        )
    }

    /**
     * Fetches the `enable_coach_3d_avatar` boolean flag from Firebase Remote Config with a safe
     * `false` default and listens for real-time updates. Any initialization or fetch error fails
     * closed (keeps release disabled) and logs under tag `MeebaAvatarRuntime`.
     */
    fun refreshRemoteFlag(onUpdated: ((Boolean) -> Unit)? = null) {
        runCatching {
            val rc = Firebase.remoteConfig
            rc.setConfigSettingsAsync(
                remoteConfigSettings {
                    minimumFetchIntervalInSeconds = if (BuildConfig.DEBUG) 0L else 300L
                }
            )
            rc.setDefaultsAsync(mapOf(REMOTE_FLAG_KEY_ENABLE_3D_AVATAR to false))
            // Apply cached activated value immediately before async network fetch.
            val cached = rc.getBoolean(REMOTE_FLAG_KEY_ENABLE_3D_AVATAR)
            _remoteAvatarFlagFlow.value = cached

            if (!updateListenerRegistered) {
                updateListenerRegistered = true
                rc.addOnConfigUpdateListener(object : ConfigUpdateListener {
                    override fun onUpdate(configUpdate: ConfigUpdate) {
                        if (configUpdate.updatedKeys.contains(REMOTE_FLAG_KEY_ENABLE_3D_AVATAR)) {
                            rc.activate().addOnCompleteListener { task ->
                                if (task.isSuccessful) {
                                    val updated = rc.getBoolean(REMOTE_FLAG_KEY_ENABLE_3D_AVATAR)
                                    _remoteAvatarFlagFlow.value = updated
                                    MeebaAvatarRuntimeLogger.info(
                                        "remote_flag",
                                        "$REMOTE_FLAG_KEY_ENABLE_3D_AVATAR=$updated (live update)"
                                    )
                                    onUpdated?.invoke(updated)
                                }
                            }
                        }
                    }

                    override fun onError(error: FirebaseRemoteConfigException) {
                        MeebaAvatarRuntimeLogger.error(
                            "remote_flag",
                            "Remote Config real-time listener error for $REMOTE_FLAG_KEY_ENABLE_3D_AVATAR",
                            error
                        )
                    }
                })
            }

            rc.fetchAndActivate().addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val value = rc.getBoolean(REMOTE_FLAG_KEY_ENABLE_3D_AVATAR)
                    _remoteAvatarFlagFlow.value = value
                    MeebaAvatarRuntimeLogger.info(
                        "remote_flag",
                        "$REMOTE_FLAG_KEY_ENABLE_3D_AVATAR=$value (fetched)"
                    )
                    onUpdated?.invoke(value)
                } else {
                    MeebaAvatarRuntimeLogger.error(
                        "remote_flag",
                        "Failed to fetch $REMOTE_FLAG_KEY_ENABLE_3D_AVATAR; keeping ${_remoteAvatarFlagFlow.value}",
                        task.exception
                    )
                }
            }
        }.onFailure { err ->
            _remoteAvatarFlagFlow.value = false
            MeebaAvatarRuntimeLogger.error(
                "remote_flag",
                "Remote Config unavailable for $REMOTE_FLAG_KEY_ENABLE_3D_AVATAR; defaulting to false",
                err
            )
        }
    }
}
