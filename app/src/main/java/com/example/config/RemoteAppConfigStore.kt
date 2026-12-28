package com.example.config

import android.util.Log
import com.example.avatar.CoachAvatarFeatureGate
import com.example.data.AIRoleId
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

private const val TAG = "MeebaRemoteConfig"

/**
 * Thread-safe in-memory holder of the latest published Meeba Speak Console config snapshot.
 * Always falls back cleanly to bundled defaults when Firestore is offline or docs are missing.
 */
object RemoteAppConfigStore {
    private val _snapshotFlow = MutableStateFlow(RemoteAppConfigSnapshot.BUNDLED_DEFAULT)
    val snapshotFlow: StateFlow<RemoteAppConfigSnapshot> = _snapshotFlow.asStateFlow()

    val current: RemoteAppConfigSnapshot
        get() = _snapshotFlow.value

    fun roleConfig(roleId: AIRoleId): RemoteRoleConfig? = _snapshotFlow.value.roles[roleId]

    fun resolveEngine(engineId: String): ResolvedEngineRouting =
        RemoteAppConfigPolicy.resolveEngineRouting(_snapshotFlow.value.global, engineId)

    fun effectiveLivePrimaryModel(): String =
        RemoteAppConfigPolicy.sanitizeModelName(
            _snapshotFlow.value.global.livePrimaryModel,
            RemoteAppConfigConstants.DEFAULT_LIVE_PRIMARY_MODEL
        )

    fun effectiveLiveAlternativeModel(): String =
        RemoteAppConfigPolicy.sanitizeModelName(
            _snapshotFlow.value.global.liveAlternativeModel,
            RemoteAppConfigConstants.DEFAULT_LIVE_ALTERNATIVE_MODEL
        )

    fun effectiveMaxLiveSessionSeconds(): Int =
        RemoteAppConfigPolicy.clampMaxLiveSessionSeconds(
            _snapshotFlow.value.global.maxLiveSessionSeconds
        )

    fun effectiveMaxLiveSessionDurationMs(): Long =
        effectiveMaxLiveSessionSeconds() * 1000L

    fun effectiveAvatarFpsCap(): Int =
        RemoteAppConfigPolicy.clampAvatarFpsCap(_snapshotFlow.value.featureFlags.targetAvatarFpsCap)

    fun effectiveAvatarFrameIntervalMs(): Long =
        RemoteAppConfigPolicy.avatarFrameIntervalMs(effectiveAvatarFpsCap())

    fun effectiveSafetyRetentionDays(): Long =
        RemoteAppConfigPolicy.clampSafetyRetentionDays(
            _snapshotFlow.value.featureFlags.safetyRetentionDays
        )

    fun effectiveStoryCloudTtsEnabled(): Boolean =
        _snapshotFlow.value.featureFlags.enableStoryCloudTts ?: true

    fun resolveSarvamNarrator(narratorCode: String, fallback: String): String {
        val map = _snapshotFlow.value.storyTts.sarvamNarrators
        return map.entries
            .firstOrNull { it.key.equals(narratorCode.trim(), ignoreCase = true) }
            ?.value
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: fallback
    }

    internal fun updateGlobal(config: RemoteGlobalConfig) {
        _snapshotFlow.update {
            it.copy(
                global = config,
                syncedAtMs = System.currentTimeMillis(),
                isFromCloud = true
            )
        }
    }

    internal fun updateRole(roleId: AIRoleId, config: RemoteRoleConfig?) {
        _snapshotFlow.update { prev ->
            val updated = prev.roles.toMutableMap().apply {
                if (config == null) remove(roleId) else put(roleId, config)
            }
            prev.copy(
                roles = updated,
                syncedAtMs = System.currentTimeMillis(),
                isFromCloud = true
            )
        }
    }

    internal fun updateStoryTts(config: RemoteStoryTtsConfig) {
        _snapshotFlow.update {
            it.copy(
                storyTts = config,
                syncedAtMs = System.currentTimeMillis(),
                isFromCloud = true
            )
        }
    }

    internal fun updateFeatureFlags(config: RemoteFeatureFlagsConfig) {
        _snapshotFlow.update {
            it.copy(
                featureFlags = config,
                syncedAtMs = System.currentTimeMillis(),
                isFromCloud = true
            )
        }
        config.enableCoach3dAvatar?.let { enabled ->
            CoachAvatarFeatureGate.setRemoteAvatarFlag(enabled)
        }
    }

    /** Replaces current snapshot (used by unit tests or clean reset on sign-out). */
    internal fun replaceSnapshotForTesting(snapshot: RemoteAppConfigSnapshot) {
        _snapshotFlow.value = snapshot
    }

    fun resetToBundledDefaults() {
        _snapshotFlow.value = RemoteAppConfigSnapshot.BUNDLED_DEFAULT
    }
}

/**
 * Read-only Firestore listener bound STRICTLY to the named Meeba Speak database and ONLY the
 * 4 published config paths (`appConfig/global`, `appConfig/roles/items/{roleId}`,
 * `appConfig/storyTts`, `appConfig/featureFlags`).
 *
 * NEVER reads `appConfigDrafts` or `appConfigAudit`.
 * NEVER touches default Firestore or `/users/{userId}/...` collections.
 */
class RemoteAppConfigRepository(
    private val db: FirebaseFirestore = Firebase.firestore(RemoteAppConfigConstants.FIRESTORE_DATABASE_ID)
) {
    private val listeners = mutableListOf<ListenerRegistration>()

    @Volatile
    private var activeUid: String? = null

    fun startSyncIfSignedIn(expectedUid: String? = null) {
        val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        val uid = currentUser?.uid?.takeIf { it.isNotBlank() } ?: return
        if (expectedUid != null && expectedUid != uid) return
        if (activeUid == uid && listeners.isNotEmpty()) return

        stopSync()
        activeUid = uid

        // 1. appConfig/global
        attachDocListener(RemoteAppConfigConstants.DOC_GLOBAL) { data ->
            if (data != null) {
                val parsed = RemoteAppConfigParser.parseGlobal(data)
                RemoteAppConfigStore.updateGlobal(parsed)
                runCatching {
                    Log.i(TAG, "Synced global config v=${parsed.configVersion} maintenance=${parsed.maintenanceMode}")
                }
            }
        }

        // 2. appConfig/roles/items/{roleId} (canonical 9 IDs only)
        RemoteAppConfigConstants.CANONICAL_ROLE_IDS.forEach { roleId ->
            val path = "${RemoteAppConfigConstants.COLLECTION_ROLE_ITEMS}/${roleId.code}"
            attachDocListener(path) { data ->
                val parsed = RemoteAppConfigParser.parseRole(roleId.code, data)
                RemoteAppConfigStore.updateRole(roleId, parsed)
                runCatching {
                    if (parsed != null) {
                        Log.i(
                            TAG,
                            "Synced role=${roleId.code} enabled=${parsed.enabled} avatar3d=${parsed.avatar3dEnabled} " +
                                "assetKey=${parsed.avatarAssetKey} hasUrl=${!parsed.avatarAssetUrl.isNullOrBlank()} ver=${parsed.avatarVersion}"
                        )
                    } else {
                        Log.i(TAG, "Role doc missing for ${roleId.code}; using bundled defaults.")
                    }
                }
            }
        }

        // 3. appConfig/storyTts
        attachDocListener(RemoteAppConfigConstants.DOC_STORY_TTS) { data ->
            if (data != null) {
                val parsed = RemoteAppConfigParser.parseStoryTts(data)
                RemoteAppConfigStore.updateStoryTts(parsed)
                runCatching {
                    Log.i(TAG, "Synced storyTts providers=${parsed.providers.size} maxSeg=${parsed.maxSegmentChars}")
                }
            }
        }

        // 4. appConfig/featureFlags
        attachDocListener(RemoteAppConfigConstants.DOC_FEATURE_FLAGS) { data ->
            if (data != null) {
                val parsed = RemoteAppConfigParser.parseFeatureFlags(data)
                RemoteAppConfigStore.updateFeatureFlags(parsed)
                runCatching {
                    Log.i(
                        TAG,
                        "Synced featureFlags forceTurnBased=${parsed.forceTurnBasedFallback} " +
                            "fpsCap=${parsed.targetAvatarFpsCap} assets=${parsed.avatarAssets.size}"
                    )
                }
            }
        }
    }

    private val loggedFailurePaths = mutableSetOf<String>()

    private fun attachDocListener(
        path: String,
        onData: (Map<String, Any?>?) -> Unit
    ) {
        val reg = db.document(path).addSnapshotListener { snapshot, error ->
            if (error != null) {
                if (loggedFailurePaths.add(path)) {
                    runCatching {
                        Log.w(
                            TAG,
                            "Remote config unavailable for $path (${error.code.name}); using bundled defaults."
                        )
                    }
                }
                // Offline/permission error: keep bundled defaults / last good snapshot without
                // flooding parent-facing safety diagnostics.
                return@addSnapshotListener
            }
            loggedFailurePaths.remove(path)
            if (snapshot == null || !snapshot.exists()) {
                onData(null)
                return@addSnapshotListener
            }
            onData(snapshot.data)
        }
        listeners.add(reg)
    }

    fun stopSync() {
        listeners.forEach { reg -> runCatching { reg.remove() } }
        listeners.clear()
        loggedFailurePaths.clear()
        activeUid = null
    }
}
