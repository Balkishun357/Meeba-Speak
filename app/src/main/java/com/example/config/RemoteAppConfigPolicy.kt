package com.example.config

import com.example.data.AIRoleDefinition
import com.example.data.AIRoleId
import com.example.data.CurriculumStageConfig
import com.example.data.EvidenceContextType
import com.example.data.SkillDomainId
import java.net.URI

data class ResolvedEngineRouting(
    val engineId: String,
    val enabled: Boolean,
    val primaryModel: String,
    val fallbackModel: String,
    val primaryThinkingLevel: String,
    val fallbackThinkingLevel: String
)

data class ResolvedAvatarAsset(
    val useCustomUrl: Boolean,
    val httpsUrl: String?,
    val expectedSha256: String?,
    val expectedSizeBytes: Long?,
    val shouldApplyGlbOverrides: Boolean,
    val glbOverrides: RemoteGlbOverrides?,
    val avatarVersion: String? = null,
    val avatarReleaseTag: String? = null
)

data class ResolvedAvatarBehavior(
    val idleSpeed: Float = 1.0f,
    val headNodScale: Float = 1.0f,
    val eyeBlinkRate: Float = 1.0f,
    val lipSyncGain: Float = 1.0f,
    val expressionPreset: String? = null
)

/**
 * Pure, unit-testable runtime safety, clamping, routing, and allowlist enforcement rules
 * for published Meeba Speak Console remote configuration.
 */
object RemoteAppConfigPolicy {

    fun clampMaxLiveSessionSeconds(raw: Int?): Int =
        (raw ?: RemoteAppConfigConstants.DEFAULT_MAX_LIVE_SESSION_SECONDS)
            .coerceIn(
                RemoteAppConfigConstants.MIN_LIVE_SESSION_SECONDS,
                RemoteAppConfigConstants.MAX_LIVE_SESSION_SECONDS
            )

    fun clampAvatarFpsCap(raw: Int?): Int =
        (raw ?: RemoteAppConfigConstants.DEFAULT_AVATAR_FPS_CAP)
            .coerceIn(
                RemoteAppConfigConstants.MIN_AVATAR_FPS_CAP,
                RemoteAppConfigConstants.MAX_AVATAR_FPS_CAP
            )

    fun avatarFrameIntervalMs(fpsCap: Int): Long {
        val clamped = clampAvatarFpsCap(fpsCap)
        return (1000L / clamped.toLong()).coerceIn(16L, 67L)
    }

    fun clampSafetyRetentionDays(raw: Long?): Long =
        (raw ?: RemoteAppConfigConstants.DEFAULT_SAFETY_RETENTION_DAYS)
            .coerceIn(
                RemoteAppConfigConstants.MIN_SAFETY_RETENTION_DAYS,
                RemoteAppConfigConstants.MAX_SAFETY_RETENTION_DAYS
            )

    /**
     * `gemini-4-hydrogen` rejects `ThinkingLevel.MINIMAL` with HTTP 400.
     * Always bump `MINIMAL` to `LOW` for `gemini-4-hydrogen` (case-insensitive).
     */
    fun enforceThinkingLevel(
        modelName: String,
        rawLevel: String?,
        defaultLevel: String = RemoteAppConfigConstants.DEFAULT_PRIMARY_THINKING_LEVEL
    ): String {
        val normalized = rawLevel?.trim()?.uppercase()
            ?.takeIf { it in ALLOWED_THINKING_LEVELS }
            ?: defaultLevel.trim().uppercase()
        val isHydrogen = modelName.trim().lowercase().startsWith("gemini-4-hydrogen")
        return if (isHydrogen && normalized == "MINIMAL") "LOW" else normalized
    }

    private val ALLOWED_THINKING_LEVELS = setOf("MINIMAL", "LOW", "MEDIUM", "HIGH")

    fun resolveEngineRouting(
        global: RemoteGlobalConfig,
        engineId: String
    ): ResolvedEngineRouting {
        val override = global.engines[engineId]
            ?: global.engines.entries.firstOrNull { it.key.equals(engineId, ignoreCase = true) }?.value
        val globalPrimary = sanitizeModelName(
            global.primaryTextModel,
            RemoteAppConfigConstants.DEFAULT_PRIMARY_TEXT_MODEL
        )
        val globalFallback = sanitizeModelName(
            global.fallbackTextModel,
            RemoteAppConfigConstants.DEFAULT_FALLBACK_TEXT_MODEL
        )
        val primaryModel = sanitizeModelName(override?.primaryModel, globalPrimary)
        val fallbackModel = sanitizeModelName(override?.fallbackModel, globalFallback)
        val primaryLevel = enforceThinkingLevel(
            modelName = primaryModel,
            rawLevel = override?.thinkingLevel ?: global.primaryThinkingLevel,
            defaultLevel = RemoteAppConfigConstants.DEFAULT_PRIMARY_THINKING_LEVEL
        )
        val fallbackLevel = enforceThinkingLevel(
            modelName = fallbackModel,
            rawLevel = global.fallbackThinkingLevel,
            defaultLevel = RemoteAppConfigConstants.DEFAULT_FALLBACK_THINKING_LEVEL
        )
        return ResolvedEngineRouting(
            engineId = engineId,
            enabled = override?.enabled ?: true,
            primaryModel = primaryModel,
            fallbackModel = fallbackModel,
            primaryThinkingLevel = primaryLevel,
            fallbackThinkingLevel = fallbackLevel
        )
    }

    fun sanitizeModelName(raw: String?, fallback: String): String {
        val cleaned = raw?.trim().orEmpty()
        if (cleaned.isEmpty() || cleaned.length > 80) return fallback
        return if (MODEL_NAME_REGEX.matches(cleaned)) cleaned else fallback
    }

    private val MODEL_NAME_REGEX = Regex("^[a-zA-Z0-9._-]+$")

    fun isAppVersionSupported(currentVersionCode: Int, global: RemoteGlobalConfig): Boolean =
        currentVersionCode >= global.minSupportedVersionCode.coerceAtLeast(1)

    fun isMaintenanceBlocking(global: RemoteGlobalConfig): Boolean = global.maintenanceMode

    fun maintenanceMessage(global: RemoteGlobalConfig): String =
        global.maintenanceMessage.trim().ifBlank {
            RemoteAppConfigConstants.DEFAULT_MAINTENANCE_MESSAGE
        }

    fun isLiveAllowedForRole(
        roleId: AIRoleId,
        flags: RemoteFeatureFlagsConfig,
        roleConfig: RemoteRoleConfig?,
        defaultCoachEnabled: Boolean = true,
        defaultAllRolesEnabled: Boolean = true
    ): Boolean {
        if (flags.forceTurnBasedFallback) return false
        if (roleConfig?.enabled == false) return false
        val featureGateOpen = when (roleId) {
            AIRoleId.COACH -> flags.enableLiveCoachPreview ?: defaultCoachEnabled
            else -> flags.enableLiveAllRolesPreview ?: defaultAllRolesEnabled
        }
        if (!featureGateOpen) return false
        return roleConfig?.liveEnabled ?: true
    }

    fun isRoleAvatar3dAllowed(
        roleConfig: RemoteRoleConfig?,
        globalRemoteFlag: Boolean
    ): Boolean {
        if (!globalRemoteFlag) return false
        if (roleConfig?.enabled == false) return false
        return roleConfig?.avatar3dEnabled ?: true
    }

    fun resolveVoiceName(
        roleConfig: RemoteRoleConfig?,
        fallbackVoice: String
    ): String {
        val requested = roleConfig?.voiceName?.trim().orEmpty()
        return RemoteAppConfigConstants.ALLOWED_VOICE_NAMES
            .firstOrNull { it.equals(requested, ignoreCase = true) }
            ?: fallbackVoice
    }

    fun resolveSpeakingPace(roleConfig: RemoteRoleConfig?): String? {
        val raw = roleConfig?.speakingPace?.trim()?.lowercase().orEmpty()
        return raw.takeIf { it in RemoteAppConfigConstants.ALLOWED_SPEAKING_PACES }
    }

    fun resolveGender(roleConfig: RemoteRoleConfig?): String? {
        val raw = roleConfig?.gender?.trim()?.lowercase().orEmpty()
        return raw.takeIf { it in RemoteAppConfigConstants.ALLOWED_GENDERS }
    }

    fun isSafeHttpsUrl(rawUrl: String?): Boolean {
        val trimmed = rawUrl?.trim().orEmpty()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        if (trimmed.any { it.isISOControl() || it.isWhitespace() }) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return false
        if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host.endsWith(".local")) {
            return false
        }
        // Block private IPv4 literals and link-local metadata endpoints
        val ipv4 = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$").matchEntire(host)
        if (ipv4 != null) {
            val octets = ipv4.groupValues.drop(1).mapNotNull { it.toIntOrNull() }
            if (octets.size != 4 || octets.any { it !in 0..255 }) return false
            val (a, b) = octets[0] to octets[1]
            if (a == 10 || a == 127 || a == 0 || (a == 169 && b == 254) ||
                (a == 172 && b in 16..31) || (a == 192 && b == 168)
            ) {
                return false
            }
        }
        return true
    }

    private val BUNDLED_AVATAR_KEYS = setOf(
        "",
        "bundled",
        "bundled_v2",
        "bundled_meshy",
        "default",
        "default_coach",
        "meeba_coach_v2",
        "meeba_coach_meshy_rigged",
        "none"
    )

    /**
     * Resolves whether a role should render a remote custom HTTPS `.glb` or the bundled asset.
     * - Bundled keys (`bundled_v2`, `default`, etc.) ALWAYS stay on bundled assets.
     * - `avatarAssetKey == "custom_url"` uses `role.avatarAssetUrl` when it is a safe `https://` URL.
     * - Any non-bundled key matching an entry in `featureFlags.avatarAssets` uses that entry's
     *   safe `https://` URL (or `role.avatarAssetUrl` if explicitly set on the role).
     * - Matches `sha256` strictly by URL or exact asset key (NEVER across different URLs by
     *   version alone, which previously caused cross-asset SHA mismatch fallbacks).
     * - Avoids double-applying `glbOverrides` on newly baked custom GLBs.
     */
    fun resolveAvatarAsset(
        roleConfig: RemoteRoleConfig?,
        flags: RemoteFeatureFlagsConfig
    ): ResolvedAvatarAsset {
        val overrides = roleConfig?.avatarCustomization?.glbOverrides
        val rawKey = roleConfig?.avatarAssetKey?.trim().orEmpty()
        val key = rawKey.lowercase()
        val roleUrl = roleConfig?.avatarAssetUrl?.trim()?.takeIf { it.isNotEmpty() }

        val entryByKey = if (key.isNotEmpty() && key != "custom_url" && key !in BUNDLED_AVATAR_KEYS) {
            flags.avatarAssets.firstOrNull { it.key.trim().equals(rawKey, ignoreCase = true) }
        } else {
            null
        }

        val candidateUrl: String? = when {
            key == "custom_url" -> roleUrl
            key in BUNDLED_AVATAR_KEYS -> null
            entryByKey != null -> roleUrl ?: entryByKey.url?.trim()?.takeIf { it.isNotEmpty() }
            else -> null
        }

        if (!isSafeHttpsUrl(candidateUrl)) {
            val applyOverrides = overrides != null &&
                (overrides.hasNonIdentityTransform() || overrides.hasNonIdentityCamera())
            return ResolvedAvatarAsset(
                useCustomUrl = false,
                httpsUrl = null,
                expectedSha256 = null,
                expectedSizeBytes = null,
                shouldApplyGlbOverrides = applyOverrides,
                glbOverrides = if (applyOverrides) overrides else null
            )
        }

        val resolvedUrl = candidateUrl!!.trim()
        val matchingMeta = flags.avatarAssets.firstOrNull { entry ->
            !entry.url.isNullOrBlank() && entry.url.trim() == resolvedUrl
        } ?: entryByKey?.takeIf { entry ->
            entry.url.isNullOrBlank() || entry.url.trim() == resolvedUrl
        }

        val cleanSha = matchingMeta?.sha256?.trim()?.lowercase()
            ?.takeIf { Regex("^[a-f0-9]{64}$").matches(it) }

        // Console resets glbOverrides (scale=1.0, positionYOffset=0.0) on baked custom GLB uploads.
        // Never double-apply transform overrides onto a newly baked custom_url GLB.
        val bakedReset = overrides == null ||
            overrides.baked ||
            (kotlin.math.abs(overrides.scale - 1.0f) <= 0.001f &&
                kotlin.math.abs(overrides.positionYOffset) <= 0.001f &&
                !overrides.hasNonIdentityTransform())
        val applyCameraOnly = overrides != null && overrides.hasNonIdentityCamera() && !overrides.baked
        val resolvedVersion = roleConfig?.avatarVersion?.trim()?.takeIf { it.isNotEmpty() }
            ?: matchingMeta?.version?.trim()?.takeIf { it.isNotEmpty() }
        val resolvedReleaseTag = roleConfig?.avatarReleaseTag?.trim()?.takeIf { it.isNotEmpty() }
            ?: matchingMeta?.releaseTag?.trim()?.takeIf { it.isNotEmpty() }
        return ResolvedAvatarAsset(
            useCustomUrl = true,
            httpsUrl = resolvedUrl,
            expectedSha256 = cleanSha,
            expectedSizeBytes = matchingMeta?.sizeBytes?.takeIf { it > 0L },
            shouldApplyGlbOverrides = (!bakedReset) || applyCameraOnly,
            glbOverrides = if ((!bakedReset) || applyCameraOnly) overrides else null,
            avatarVersion = resolvedVersion,
            avatarReleaseTag = resolvedReleaseTag
        )
    }

    /**
     * Merges published role overrides onto the hardcoded [AIRoleDefinition].
     * SAFETY INVARIANT: `additionalSafetyNotes` is strictly ADDITIVE — hardcoded child-safety
     * rules and simulation disclosures can NEVER be removed or bypassed.
     */
    fun applyRoleOverrides(
        base: AIRoleDefinition,
        remote: RemoteRoleConfig?
    ): AIRoleDefinition {
        if (remote == null) return base

        val mergedSafety = buildList {
            addAll(base.safetyConstraints)
            val note = remote.additionalSafetyNotes?.trim()
            if (!note.isNullOrBlank() && note !in this) {
                add(note.take(1000))
            }
        }

        val mappedDomains = remote.primarySkillDomains
            .mapNotNull { code ->
                SkillDomainId.entries.firstOrNull {
                    it.code.equals(code.trim(), ignoreCase = true) ||
                        it.name.equals(code.trim(), ignoreCase = true)
                }
            }
            .distinct()
            .takeIf { it.isNotEmpty() }
            ?: base.primarySkillDomains

        val mappedEvidence = remote.evidenceContextType?.let { raw ->
            EvidenceContextType.entries.firstOrNull {
                it.code.equals(raw.trim(), ignoreCase = true)
            }
        } ?: base.evidenceContextType

        val mappedStages = remote.recommendedStages
            .mapNotNull { raw ->
                CurriculumStageConfig.CurriculumStage.entries.firstOrNull {
                    it.name.equals(raw.trim(), ignoreCase = true)
                }
            }
            .toSet()
            .takeIf { it.isNotEmpty() }
            ?: base.recommendedStages

        val minQ = (remote.minQuestions ?: base.minQuestions).coerceIn(1, 6)
        val maxQ = (remote.maxQuestions ?: base.maxQuestions).coerceIn(minQ, 8)
        val duration = (remote.defaultDurationMinutes ?: base.defaultDurationMinutes).coerceIn(2, 20)
        val topics = remote.starterTopics.map { it.trim() }.filter { it.isNotBlank() }.take(8)
            .ifEmpty { base.starterTopics }

        return base.copy(
            title = remote.title?.trim()?.takeIf { it.isNotBlank() }?.take(80) ?: base.title,
            tagline = remote.tagline?.trim()?.takeIf { it.isNotBlank() }?.take(160) ?: base.tagline,
            personality = remote.personality?.trim()?.takeIf { it.isNotBlank() }?.take(600) ?: base.personality,
            pedagogicalResponsibility = remote.pedagogicalResponsibility?.trim()?.takeIf { it.isNotBlank() }?.take(800)
                ?: base.pedagogicalResponsibility,
            learningObjective = remote.learningObjective?.trim()?.takeIf { it.isNotBlank() }?.take(500)
                ?: base.learningObjective,
            conversationStrategy = remote.conversationStrategy?.trim()?.takeIf { it.isNotBlank() }?.take(600)
                ?: base.conversationStrategy,
            questionStrategy = remote.questionStrategy?.trim()?.takeIf { it.isNotBlank() }?.take(600)
                ?: base.questionStrategy,
            feedbackStrategy = remote.feedbackStrategy?.trim()?.takeIf { it.isNotBlank() }?.take(600)
                ?: base.feedbackStrategy,
            safetyConstraints = mergedSafety,
            assessmentEvidenceRequirements = remote.assessmentEvidenceRequirements?.trim()?.takeIf { it.isNotBlank() }?.take(600)
                ?: base.assessmentEvidenceRequirements,
            primarySkillDomains = mappedDomains,
            evidenceContextType = mappedEvidence,
            recommendedStages = mappedStages,
            minQuestions = minQ,
            maxQuestions = maxQ,
            defaultDurationMinutes = duration,
            starterTopics = topics
        )
    }

    /**
     * Preserves anti-impersonation simulation labels even if remote config sends a shortened value.
     */
    fun effectiveSimulationLabel(roleId: AIRoleId, remote: RemoteRoleConfig?): String {
        val candidate = remote?.simulationLabel?.trim().orEmpty()
        if (candidate.isBlank()) return roleId.simulationLabel
        val requiresDisclosure = roleId in setOf(
            AIRoleId.PAPA_LISTENER,
            AIRoleId.MUMMY_QUESTIONER,
            AIRoleId.FRIEND,
            AIRoleId.TEACHER
        )
        val hasDisclosureKeyword = candidate.contains("simulation", ignoreCase = true) ||
            candidate.contains("not your real", ignoreCase = true) ||
            candidate.contains("not a real", ignoreCase = true)
        return if (requiresDisclosure && !hasDisclosureKeyword) {
            roleId.simulationLabel
        } else {
            candidate.take(140)
        }
    }

    fun effectiveVoiceGuidanceSuffix(remote: RemoteRoleConfig?): String {
        if (remote == null) return ""
        val lines = buildList {
            remote.voiceToneStyle?.trim()?.takeIf { it.isNotBlank() }?.let {
                add("VOICE TONE STYLE: ${it.take(240)}")
            }
            resolveSpeakingPace(remote)?.let { pace ->
                val hint = when (pace) {
                    "slow" -> "slow, gentle, unhurried pacing with clear pauses"
                    "slightly_slow" -> "slightly slow, calm pacing suited for clear comprehension"
                    else -> "natural, comfortable conversational pacing"
                }
                add("SPEAKING PACE: $hint")
            }
            remote.languageMixHint?.trim()?.takeIf { it.isNotBlank() }?.let {
                add("LANGUAGE MIX HINT: ${it.take(240)}")
            }
        }
        return lines.joinToString("\n")
    }

    fun effectiveDisplayNameHindi(roleId: AIRoleId, remote: RemoteRoleConfig?): String =
        remote?.displayNameHindi?.trim()?.takeIf { it.isNotBlank() }?.take(80)
            ?: roleId.displayNameHindi

    fun effectiveShortBadge(roleId: AIRoleId, remote: RemoteRoleConfig?): String =
        remote?.shortBadge?.trim()?.takeIf { it.isNotBlank() }?.take(40)
            ?: roleId.shortBadge

    fun effectiveRoleCustomization(remote: RemoteRoleConfig?): ResolvedAvatarBehavior {
        val c = remote?.avatarCustomization ?: return ResolvedAvatarBehavior()
        return ResolvedAvatarBehavior(
            idleSpeed = (c.idleSpeed ?: 1.0f).takeIf { it.isFinite() }?.coerceIn(0.5f, 2.0f) ?: 1.0f,
            headNodScale = (c.headNodScale ?: 1.0f).takeIf { it.isFinite() }?.coerceIn(0.2f, 2.0f) ?: 1.0f,
            eyeBlinkRate = (c.eyeBlinkRate ?: 1.0f).takeIf { it.isFinite() }?.coerceIn(0.4f, 2.5f) ?: 1.0f,
            lipSyncGain = (c.lipSyncGain ?: 1.0f).takeIf { it.isFinite() }?.coerceIn(0.3f, 2.0f) ?: 1.0f,
            expressionPreset = c.expressionPreset?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
        )
    }

    fun orderedEnabledStoryTtsProviders(config: RemoteStoryTtsConfig): List<RemoteStoryTtsProviderConfig> =
        config.providers
            .filter { it.enabled && it.id.isNotBlank() }
            .sortedBy { it.priority }
}
