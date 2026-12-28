package com.example.config

import androidx.annotation.Keep
import com.example.data.AIRoleId
import com.google.firebase.Timestamp
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName

/**
 * Canonical constants for Meeba Speak Console published remote configuration.
 *
 * SECURITY: Android reads ONLY the 4 published paths below after Firebase Auth sign-in.
 * Never read `appConfigDrafts` or `appConfigAudit`, and never use the default database.
 */
object RemoteAppConfigConstants {
    const val FIRESTORE_DATABASE_ID = "ai-studio-android-meebaspe-a5993592-9f9d-434f-b048-621aa73c7609"

    const val DOC_GLOBAL = "appConfig/global"
    const val DOC_STORY_TTS = "appConfig/storyTts"
    const val DOC_FEATURE_FLAGS = "appConfig/featureFlags"
    const val COLLECTION_ROLE_ITEMS = "appConfig/roles/items"

    const val DEFAULT_PRIMARY_TEXT_MODEL = "gemini-4-hydrogen"
    const val DEFAULT_FALLBACK_TEXT_MODEL = "gemini-3.5-flash-lite"
    const val DEFAULT_PRIMARY_THINKING_LEVEL = "LOW"
    const val DEFAULT_FALLBACK_THINKING_LEVEL = "MINIMAL"
    const val DEFAULT_LIVE_PRIMARY_MODEL = "gemini-3.8-live"
    const val DEFAULT_LIVE_ALTERNATIVE_MODEL = "gemini-4-live"
    const val DEFAULT_MAX_LIVE_SESSION_SECONDS = 480
    const val MIN_LIVE_SESSION_SECONDS = 60
    const val MAX_LIVE_SESSION_SECONDS = 540
    const val DEFAULT_LANGUAGE = "Bilingual Hindi-English"
    const val DEFAULT_MAINTENANCE_MESSAGE =
        "Meeba Speak is taking a short break for updates. Please try again soon!"

    const val DEFAULT_AVATAR_FPS_CAP = 30
    const val MIN_AVATAR_FPS_CAP = 15
    const val MAX_AVATAR_FPS_CAP = 60

    const val DEFAULT_SAFETY_RETENTION_DAYS = 90L
    const val MIN_SAFETY_RETENTION_DAYS = 1L
    const val MAX_SAFETY_RETENTION_DAYS = 90L // Matches firestore.rules TTL window (<= 91 days)

    const val DEFAULT_STORY_MAX_SEGMENT_CHARS = 1200
    const val DEFAULT_STORY_MAX_REQUESTS_PER_MINUTE = 20
    const val DEFAULT_STORY_MAX_CHARS_PER_DAY = 35_000

    val CANONICAL_ROLE_IDS: List<AIRoleId> = listOf(
        AIRoleId.COACH,
        AIRoleId.PAPA_LISTENER,
        AIRoleId.MUMMY_QUESTIONER,
        AIRoleId.FRIEND,
        AIRoleId.TEACHER,
        AIRoleId.INTERVIEWER,
        AIRoleId.AUDIENCE,
        AIRoleId.DEBATE_PARTNER,
        AIRoleId.STORYTELLING_COACH
    )

    val ALLOWED_VOICE_NAMES: Set<String> = setOf("Kore", "Charon", "Aoede", "Puck", "Fenrir")
    val ALLOWED_SPEAKING_PACES: Set<String> = setOf("slow", "normal", "slightly_slow")
    val ALLOWED_GENDERS: Set<String> = setOf("male", "female")
}

@Keep
@IgnoreExtraProperties
data class RemoteEngineConfig(
    val engineId: String = "",
    val primaryModel: String = RemoteAppConfigConstants.DEFAULT_PRIMARY_TEXT_MODEL,
    val fallbackModel: String = RemoteAppConfigConstants.DEFAULT_FALLBACK_TEXT_MODEL,
    val thinkingLevel: String = RemoteAppConfigConstants.DEFAULT_PRIMARY_THINKING_LEVEL,
    val enabled: Boolean = true,
    val notes: String? = null
)

@Keep
@IgnoreExtraProperties
data class RemoteGlobalConfig(
    val configVersion: String = "bundled-default",
    val primaryTextModel: String = RemoteAppConfigConstants.DEFAULT_PRIMARY_TEXT_MODEL,
    val fallbackTextModel: String = RemoteAppConfigConstants.DEFAULT_FALLBACK_TEXT_MODEL,
    val primaryThinkingLevel: String = RemoteAppConfigConstants.DEFAULT_PRIMARY_THINKING_LEVEL,
    val fallbackThinkingLevel: String = RemoteAppConfigConstants.DEFAULT_FALLBACK_THINKING_LEVEL,
    val livePrimaryModel: String = RemoteAppConfigConstants.DEFAULT_LIVE_PRIMARY_MODEL,
    val liveAlternativeModel: String = RemoteAppConfigConstants.DEFAULT_LIVE_ALTERNATIVE_MODEL,
    val maxLiveSessionSeconds: Int = RemoteAppConfigConstants.DEFAULT_MAX_LIVE_SESSION_SECONDS,
    val defaultLanguage: String = RemoteAppConfigConstants.DEFAULT_LANGUAGE,
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = RemoteAppConfigConstants.DEFAULT_MAINTENANCE_MESSAGE,
    val minSupportedVersionCode: Int = 1,
    val engines: Map<String, RemoteEngineConfig> = emptyMap(),
    val updatedAt: String? = null,
    val updatedBy: String? = null
)

@Keep
@IgnoreExtraProperties
data class RemoteGlbOverrides(
    val scale: Float = 1.0f,
    val positionYOffset: Float = 0.0f,
    val positionXOffset: Float = 0.0f,
    val positionZOffset: Float = 0.0f,
    val rotationXDeg: Float = 0.0f,
    val rotationYDeg: Float = 0.0f,
    val rotationZDeg: Float = 0.0f,
    val cameraTargetYOffset: Float = 0.0f,
    val cameraDistanceScale: Float = 1.0f,
    val cameraFovDeg: Float? = null,
    val baked: Boolean = false
) {
    /**
     * Baked custom GLBs reset `scale = 1.0` and `positionYOffset = 0.0` in the console.
     * Returns true only when meaningful non-identity overrides are present.
     */
    fun hasNonIdentityTransform(): Boolean {
        if (baked) return false
        return kotlin.math.abs(scale - 1.0f) > 0.001f ||
            kotlin.math.abs(positionXOffset) > 0.001f ||
            kotlin.math.abs(positionYOffset) > 0.001f ||
            kotlin.math.abs(positionZOffset) > 0.001f ||
            kotlin.math.abs(rotationXDeg) > 0.01f ||
            kotlin.math.abs(rotationYDeg) > 0.01f ||
            kotlin.math.abs(rotationZDeg) > 0.01f
    }

    fun hasNonIdentityCamera(): Boolean {
        return kotlin.math.abs(cameraTargetYOffset) > 0.001f ||
            kotlin.math.abs(cameraDistanceScale - 1.0f) > 0.001f ||
            cameraFovDeg != null
    }
}

@Keep
@IgnoreExtraProperties
data class RemoteAvatarCustomization(
    val primaryColor: String? = null,
    val secondaryColor: String? = null,
    val accentColor: String? = null,
    val skinTone: String? = null,
    val outfitPreset: String? = null,
    val accessoryPreset: String? = null,
    val expressionPreset: String? = null,
    val idleSpeed: Float? = null,
    val headNodScale: Float? = null,
    val eyeBlinkRate: Float? = null,
    val lipSyncGain: Float? = null,
    val glbOverrides: RemoteGlbOverrides? = null
)

@Keep
@IgnoreExtraProperties
data class RemoteRoleConfig(
    val roleId: String = "",
    val enabled: Boolean = true,
    val liveEnabled: Boolean? = null,
    val avatar3dEnabled: Boolean? = null,
    val title: String? = null,
    val displayNameHindi: String? = null,
    val shortBadge: String? = null,
    val tagline: String? = null,
    val simulationLabel: String? = null,
    val gender: String? = null,
    val voiceName: String? = null,
    val voiceToneStyle: String? = null,
    val speakingPace: String? = null,
    val languageMixHint: String? = null,
    val personality: String? = null,
    val pedagogicalResponsibility: String? = null,
    val learningObjective: String? = null,
    val conversationStrategy: String? = null,
    val questionStrategy: String? = null,
    val feedbackStrategy: String? = null,
    val assessmentEvidenceRequirements: String? = null,
    val additionalSafetyNotes: String? = null,
    val primarySkillDomains: List<String> = emptyList(),
    val evidenceContextType: String? = null,
    val recommendedStages: List<String> = emptyList(),
    val minQuestions: Int? = null,
    val maxQuestions: Int? = null,
    val defaultDurationMinutes: Int? = null,
    val starterTopics: List<String> = emptyList(),
    val avatarAssetKey: String? = null,
    val avatarAssetUrl: String? = null,
    val avatarReleaseTag: String? = null,
    val avatarVersion: String? = null,
    val avatarCustomization: RemoteAvatarCustomization? = null,
    val updatedAt: String? = null,
    val updatedBy: String? = null
)

@Keep
@IgnoreExtraProperties
data class RemoteStoryTtsProviderConfig(
    val id: String = "",
    val label: String = "",
    val model: String? = null,
    val enabled: Boolean = true,
    val priority: Int = 100,
    val timeoutMs: Long = 28_000L
)

@Keep
@IgnoreExtraProperties
data class RemoteStoryTtsConfig(
    val providers: List<RemoteStoryTtsProviderConfig> = emptyList(),
    val sarvamNarrators: Map<String, String> = emptyMap(),
    val maxSegmentChars: Int = RemoteAppConfigConstants.DEFAULT_STORY_MAX_SEGMENT_CHARS,
    val maxRequestsPerMinute: Int = RemoteAppConfigConstants.DEFAULT_STORY_MAX_REQUESTS_PER_MINUTE,
    val maxCharsPerDay: Int = RemoteAppConfigConstants.DEFAULT_STORY_MAX_CHARS_PER_DAY
)

@Keep
@IgnoreExtraProperties
data class RemoteAvatarAssetEntry(
    val key: String = "",
    val label: String = "",
    val url: String? = null,
    val sha256: String? = null,
    val gender: String? = null,
    val sizeBytes: Long? = null,
    val storagePath: String? = null,
    val source: String? = null,
    val version: String? = null,
    val releaseTag: String? = null,
    @get:PropertyName("isRollbackSafe")
    @PropertyName("isRollbackSafe")
    val rollbackSafe: Boolean = false,
    @get:PropertyName("isDefault")
    @PropertyName("isDefault")
    val defaultAsset: Boolean = false
)

@Keep
@IgnoreExtraProperties
data class RemoteFeatureFlagsConfig(
    @get:PropertyName("enable_coach_3d_avatar")
    @PropertyName("enable_coach_3d_avatar")
    val enableCoach3dAvatar: Boolean? = null,
    val enableLiveCoachPreview: Boolean? = null,
    val enableLiveAllRolesPreview: Boolean? = null,
    val enableStoryCloudTts: Boolean? = null,
    val targetAvatarFpsCap: Int = RemoteAppConfigConstants.DEFAULT_AVATAR_FPS_CAP,
    val safetyRetentionDays: Long = RemoteAppConfigConstants.DEFAULT_SAFETY_RETENTION_DAYS,
    val forceTurnBasedFallback: Boolean = false,
    val remoteConfigLastSyncedAt: String? = null,
    val avatarAssets: List<RemoteAvatarAssetEntry> = emptyList()
)

data class RemoteAppConfigSnapshot(
    val global: RemoteGlobalConfig = RemoteGlobalConfig(),
    val roles: Map<AIRoleId, RemoteRoleConfig> = emptyMap(),
    val storyTts: RemoteStoryTtsConfig = RemoteStoryTtsConfig(),
    val featureFlags: RemoteFeatureFlagsConfig = RemoteFeatureFlagsConfig(),
    val syncedAtMs: Long = 0L,
    val isFromCloud: Boolean = false
) {
    companion object {
        val BUNDLED_DEFAULT = RemoteAppConfigSnapshot()
    }
}

/**
 * Defensive map-based parsers that safely coerce Firestore numeric/timestamp/string types
 * without throwing deserialization exceptions when web console schemas evolve.
 */
internal object RemoteAppConfigParser {

    fun asString(value: Any?): String? = when (value) {
        is String -> value.trim().takeIf { it.isNotEmpty() }
        is Number -> value.toString()
        is Timestamp -> value.toDate().toInstant().toString()
        else -> null
    }

    fun asBoolean(value: Any?): Boolean? = when (value) {
        is Boolean -> value
        is String -> when (value.trim().lowercase()) {
            "true" -> true
            "false" -> false
            else -> null
        }
        else -> null
    }

    fun asInt(value: Any?): Int? = when (value) {
        is Number -> value.toInt()
        is String -> value.trim().toIntOrNull()
        else -> null
    }

    fun asLong(value: Any?): Long? = when (value) {
        is Number -> value.toLong()
        is String -> value.trim().toLongOrNull()
        else -> null
    }

    fun asFloat(value: Any?): Float? = when (value) {
        is Number -> value.toFloat().takeIf { it.isFinite() }
        is String -> value.trim().toFloatOrNull()?.takeIf { it.isFinite() }
        else -> null
    }

    fun asStringList(value: Any?): List<String> =
        (value as? List<*>)?.mapNotNull { asString(it) } ?: emptyList()

    @Suppress("UNCHECKED_CAST")
    fun asStringMap(value: Any?): Map<String, String> =
        (value as? Map<*, *>)?.entries
            ?.mapNotNull { (k, v) ->
                val ks = k as? String ?: return@mapNotNull null
                val vs = asString(v) ?: return@mapNotNull null
                ks.trim() to vs
            }
            ?.toMap()
            ?: emptyMap()

    fun parseGlobal(data: Map<String, Any?>?): RemoteGlobalConfig {
        if (data == null) return RemoteGlobalConfig()
        val rawEngines = (data["engines"] as? Map<*, *>).orEmpty()
        val engines = buildMap {
            for ((k, v) in rawEngines) {
                val key = (k as? String)?.trim().orEmpty()
                val map = v as? Map<*, *> ?: continue
                val id = asString(map["engineId"]) ?: key
                if (id.isEmpty()) continue
                put(
                    id,
                    RemoteEngineConfig(
                        engineId = id,
                        primaryModel = asString(map["primaryModel"])
                            ?: asString(data["primaryTextModel"])
                            ?: RemoteAppConfigConstants.DEFAULT_PRIMARY_TEXT_MODEL,
                        fallbackModel = asString(map["fallbackModel"])
                            ?: asString(data["fallbackTextModel"])
                            ?: RemoteAppConfigConstants.DEFAULT_FALLBACK_TEXT_MODEL,
                        thinkingLevel = asString(map["thinkingLevel"])
                            ?: asString(data["primaryThinkingLevel"])
                            ?: RemoteAppConfigConstants.DEFAULT_PRIMARY_THINKING_LEVEL,
                        enabled = asBoolean(map["enabled"]) ?: true,
                        notes = asString(map["notes"])
                    )
                )
            }
        }
        return RemoteGlobalConfig(
            configVersion = asString(data["configVersion"]) ?: "published",
            primaryTextModel = asString(data["primaryTextModel"])
                ?: RemoteAppConfigConstants.DEFAULT_PRIMARY_TEXT_MODEL,
            fallbackTextModel = asString(data["fallbackTextModel"])
                ?: RemoteAppConfigConstants.DEFAULT_FALLBACK_TEXT_MODEL,
            primaryThinkingLevel = asString(data["primaryThinkingLevel"])
                ?: RemoteAppConfigConstants.DEFAULT_PRIMARY_THINKING_LEVEL,
            fallbackThinkingLevel = asString(data["fallbackThinkingLevel"])
                ?: RemoteAppConfigConstants.DEFAULT_FALLBACK_THINKING_LEVEL,
            livePrimaryModel = asString(data["livePrimaryModel"])
                ?: RemoteAppConfigConstants.DEFAULT_LIVE_PRIMARY_MODEL,
            liveAlternativeModel = asString(data["liveAlternativeModel"])
                ?: RemoteAppConfigConstants.DEFAULT_LIVE_ALTERNATIVE_MODEL,
            maxLiveSessionSeconds = asInt(data["maxLiveSessionSeconds"])
                ?: RemoteAppConfigConstants.DEFAULT_MAX_LIVE_SESSION_SECONDS,
            defaultLanguage = asString(data["defaultLanguage"])
                ?: RemoteAppConfigConstants.DEFAULT_LANGUAGE,
            maintenanceMode = asBoolean(data["maintenanceMode"]) ?: false,
            maintenanceMessage = asString(data["maintenanceMessage"])
                ?: RemoteAppConfigConstants.DEFAULT_MAINTENANCE_MESSAGE,
            minSupportedVersionCode = (asInt(data["minSupportedVersionCode"]) ?: 1).coerceAtLeast(1),
            engines = engines,
            updatedAt = asString(data["updatedAt"]),
            updatedBy = asString(data["updatedBy"])
        )
    }

    private fun parseGlbOverrides(value: Any?): RemoteGlbOverrides? {
        val m = value as? Map<*, *> ?: return null
        return RemoteGlbOverrides(
            scale = asFloat(m["scale"]) ?: 1.0f,
            positionYOffset = asFloat(m["positionYOffset"]) ?: 0.0f,
            positionXOffset = asFloat(m["positionXOffset"]) ?: 0.0f,
            positionZOffset = asFloat(m["positionZOffset"]) ?: 0.0f,
            rotationXDeg = asFloat(m["rotationXDeg"]) ?: 0.0f,
            rotationYDeg = asFloat(m["rotationYDeg"]) ?: 0.0f,
            rotationZDeg = asFloat(m["rotationZDeg"]) ?: 0.0f,
            cameraTargetYOffset = asFloat(m["cameraTargetYOffset"]) ?: 0.0f,
            cameraDistanceScale = asFloat(m["cameraDistanceScale"]) ?: 1.0f,
            cameraFovDeg = asFloat(m["cameraFovDeg"]),
            baked = asBoolean(m["baked"]) ?: false
        )
    }

    private fun parseAvatarCustomization(value: Any?): RemoteAvatarCustomization? {
        val m = value as? Map<*, *> ?: return null
        return RemoteAvatarCustomization(
            primaryColor = asString(m["primaryColor"]),
            secondaryColor = asString(m["secondaryColor"]),
            accentColor = asString(m["accentColor"]),
            skinTone = asString(m["skinTone"]),
            outfitPreset = asString(m["outfitPreset"]),
            accessoryPreset = asString(m["accessoryPreset"]),
            expressionPreset = asString(m["expressionPreset"]),
            idleSpeed = asFloat(m["idleSpeed"]),
            headNodScale = asFloat(m["headNodScale"]),
            eyeBlinkRate = asFloat(m["eyeBlinkRate"]),
            lipSyncGain = asFloat(m["lipSyncGain"]),
            glbOverrides = parseGlbOverrides(m["glbOverrides"])
        )
    }

    fun parseRole(docId: String, data: Map<String, Any?>?): RemoteRoleConfig? {
        if (data == null) return null
        val roleId = asString(data["roleId"]) ?: docId
        return RemoteRoleConfig(
            roleId = roleId,
            enabled = asBoolean(data["enabled"]) ?: true,
            liveEnabled = asBoolean(data["liveEnabled"]),
            avatar3dEnabled = asBoolean(data["avatar3dEnabled"]),
            title = asString(data["title"]),
            displayNameHindi = asString(data["displayNameHindi"]),
            shortBadge = asString(data["shortBadge"]),
            tagline = asString(data["tagline"]),
            simulationLabel = asString(data["simulationLabel"]),
            gender = asString(data["gender"])?.lowercase(),
            voiceName = asString(data["voiceName"]),
            voiceToneStyle = asString(data["voiceToneStyle"]),
            speakingPace = asString(data["speakingPace"])?.lowercase(),
            languageMixHint = asString(data["languageMixHint"]),
            personality = asString(data["personality"]),
            pedagogicalResponsibility = asString(data["pedagogicalResponsibility"]),
            learningObjective = asString(data["learningObjective"]),
            conversationStrategy = asString(data["conversationStrategy"]),
            questionStrategy = asString(data["questionStrategy"]),
            feedbackStrategy = asString(data["feedbackStrategy"]),
            assessmentEvidenceRequirements = asString(data["assessmentEvidenceRequirements"]),
            additionalSafetyNotes = asString(data["additionalSafetyNotes"]),
            primarySkillDomains = asStringList(data["primarySkillDomains"]),
            evidenceContextType = asString(data["evidenceContextType"]),
            recommendedStages = asStringList(data["recommendedStages"]),
            minQuestions = asInt(data["minQuestions"]),
            maxQuestions = asInt(data["maxQuestions"]),
            defaultDurationMinutes = asInt(data["defaultDurationMinutes"]),
            starterTopics = asStringList(data["starterTopics"]),
            avatarAssetKey = asString(data["avatarAssetKey"]),
            avatarAssetUrl = asString(data["avatarAssetUrl"])
                ?: asString(data["customAvatarUrl"])
                ?: asString(data["modelUrl"]),
            avatarReleaseTag = asString(data["avatarReleaseTag"]),
            avatarVersion = asString(data["avatarVersion"]),
            avatarCustomization = parseAvatarCustomization(data["avatarCustomization"]),
            updatedAt = asString(data["updatedAt"]),
            updatedBy = asString(data["updatedBy"])
        )
    }

    fun parseStoryTts(data: Map<String, Any?>?): RemoteStoryTtsConfig {
        if (data == null) return RemoteStoryTtsConfig()
        val providers = (data["providers"] as? List<*>)?.mapNotNull { entry ->
            val m = entry as? Map<*, *> ?: return@mapNotNull null
            val id = asString(m["id"]) ?: return@mapNotNull null
            RemoteStoryTtsProviderConfig(
                id = id,
                label = asString(m["label"]) ?: id,
                model = asString(m["model"]),
                enabled = asBoolean(m["enabled"]) ?: true,
                priority = asInt(m["priority"]) ?: 100,
                timeoutMs = (asLong(m["timeoutMs"]) ?: 28_000L).coerceIn(5_000L, 60_000L)
            )
        } ?: emptyList()
        return RemoteStoryTtsConfig(
            providers = providers,
            sarvamNarrators = asStringMap(data["sarvamNarrators"]),
            maxSegmentChars = (asInt(data["maxSegmentChars"])
                ?: RemoteAppConfigConstants.DEFAULT_STORY_MAX_SEGMENT_CHARS)
                .coerceIn(200, 1200),
            maxRequestsPerMinute = (asInt(data["maxRequestsPerMinute"])
                ?: RemoteAppConfigConstants.DEFAULT_STORY_MAX_REQUESTS_PER_MINUTE)
                .coerceIn(1, 60),
            maxCharsPerDay = (asInt(data["maxCharsPerDay"])
                ?: RemoteAppConfigConstants.DEFAULT_STORY_MAX_CHARS_PER_DAY)
                .coerceIn(1_000, 200_000)
        )
    }

    fun parseFeatureFlags(data: Map<String, Any?>?): RemoteFeatureFlagsConfig {
        if (data == null) return RemoteFeatureFlagsConfig()
        val rawAssetsList: List<Pair<String, Map<*, *>>> = when (val raw = data["avatarAssets"]) {
            is List<*> -> raw.mapNotNull { entry ->
                val m = entry as? Map<*, *> ?: return@mapNotNull null
                val fallbackKey = asString(m["key"]) ?: asString(m["assetKey"]) ?: asString(m["id"]) ?: ""
                fallbackKey to m
            }
            is Map<*, *> -> raw.entries.mapNotNull { (k, v) ->
                val m = v as? Map<*, *> ?: return@mapNotNull null
                val fallbackKey = (k as? String)?.trim().orEmpty()
                    .ifEmpty { asString(m["key"]) ?: asString(m["assetKey"]) ?: asString(m["id"]) ?: "" }
                fallbackKey to m
            }
            else -> emptyList()
        }
        val assets = rawAssetsList.mapNotNull { (resolvedKey, m) ->
            val key = asString(m["key"]) ?: asString(m["assetKey"]) ?: asString(m["id"]) ?: resolvedKey
            val url = asString(m["url"])
                ?: asString(m["assetUrl"])
                ?: asString(m["downloadUrl"])
                ?: asString(m["fileUrl"])
            if (key.isEmpty() && url.isNullOrEmpty()) return@mapNotNull null
            RemoteAvatarAssetEntry(
                key = key,
                label = asString(m["label"]) ?: key,
                url = url,
                sha256 = (asString(m["sha256"]) ?: asString(m["checksum"]) ?: asString(m["hash"]))?.lowercase(),
                gender = asString(m["gender"])?.lowercase(),
                sizeBytes = asLong(m["sizeBytes"]) ?: asLong(m["size"]),
                storagePath = asString(m["storagePath"]),
                source = asString(m["source"]),
                version = asString(m["version"]),
                releaseTag = asString(m["releaseTag"]),
                rollbackSafe = asBoolean(m["isRollbackSafe"]) ?: asBoolean(m["rollbackSafe"]) ?: false,
                defaultAsset = asBoolean(m["isDefault"]) ?: asBoolean(m["defaultAsset"]) ?: false
            )
        }
        return RemoteFeatureFlagsConfig(
            enableCoach3dAvatar = asBoolean(data["enable_coach_3d_avatar"]),
            enableLiveCoachPreview = asBoolean(data["enableLiveCoachPreview"]),
            enableLiveAllRolesPreview = asBoolean(data["enableLiveAllRolesPreview"]),
            enableStoryCloudTts = asBoolean(data["enableStoryCloudTts"]),
            targetAvatarFpsCap = asInt(data["targetAvatarFpsCap"])
                ?: RemoteAppConfigConstants.DEFAULT_AVATAR_FPS_CAP,
            safetyRetentionDays = asLong(data["safetyRetentionDays"])
                ?: RemoteAppConfigConstants.DEFAULT_SAFETY_RETENTION_DAYS,
            forceTurnBasedFallback = asBoolean(data["forceTurnBasedFallback"]) ?: false,
            remoteConfigLastSyncedAt = asString(data["remoteConfigLastSyncedAt"]),
            avatarAssets = assets
        )
    }
}
