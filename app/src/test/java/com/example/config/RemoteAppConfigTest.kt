package com.example.config

import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteAppConfigTest {

    @After
    fun tearDown() {
        RemoteAppConfigStore.resetToBundledDefaults()
    }

    @Test
    fun constants_useNamedDatabaseAndNineCanonicalRoles() {
        assertEquals(
            "ai-studio-android-meebaspe-a5993592-9f9d-434f-b048-621aa73c7609",
            RemoteAppConfigConstants.FIRESTORE_DATABASE_ID
        )
        assertEquals(9, RemoteAppConfigConstants.CANONICAL_ROLE_IDS.size)
        assertEquals(
            listOf(
                "COACH", "PAPA_LISTENER", "MUMMY_QUESTIONER", "FRIEND",
                "TEACHER", "INTERVIEWER", "AUDIENCE", "DEBATE_PARTNER", "STORYTELLING_COACH"
            ),
            RemoteAppConfigConstants.CANONICAL_ROLE_IDS.map { it.code }
        )
    }

    @Test
    fun clamping_enforcesLiveDurationFpsAndRetentionBounds() {
        assertEquals(60, RemoteAppConfigPolicy.clampMaxLiveSessionSeconds(10))
        assertEquals(540, RemoteAppConfigPolicy.clampMaxLiveSessionSeconds(999))
        assertEquals(300, RemoteAppConfigPolicy.clampMaxLiveSessionSeconds(300))

        assertEquals(15, RemoteAppConfigPolicy.clampAvatarFpsCap(5))
        assertEquals(60, RemoteAppConfigPolicy.clampAvatarFpsCap(120))
        assertEquals(33L, RemoteAppConfigPolicy.avatarFrameIntervalMs(30))
        assertEquals(16L, RemoteAppConfigPolicy.avatarFrameIntervalMs(60))

        assertEquals(1L, RemoteAppConfigPolicy.clampSafetyRetentionDays(0L))
        assertEquals(90L, RemoteAppConfigPolicy.clampSafetyRetentionDays(365L))
        assertEquals(45L, RemoteAppConfigPolicy.clampSafetyRetentionDays(45L))
    }

    @Test
    fun thinkingLevel_bumpsMinimalToLowForHydrogen() {
        assertEquals("LOW", RemoteAppConfigPolicy.enforceThinkingLevel("gemini-4-hydrogen", "MINIMAL"))
        assertEquals("LOW", RemoteAppConfigPolicy.enforceThinkingLevel("gemini-4-hydrogen-preview", "minimal"))
        assertEquals("HIGH", RemoteAppConfigPolicy.enforceThinkingLevel("gemini-4-hydrogen", "HIGH"))
        assertEquals("MINIMAL", RemoteAppConfigPolicy.enforceThinkingLevel("gemini-3.5-flash-lite", "MINIMAL"))
    }

    @Test
    fun engineRouting_usesPerEngineOverrideAndFallsBackToGlobal() {
        val global = RemoteGlobalConfig(
            primaryTextModel = "gemini-4-hydrogen",
            fallbackTextModel = "gemini-3.5-flash-lite",
            primaryThinkingLevel = "LOW",
            fallbackThinkingLevel = "MINIMAL",
            engines = mapOf(
                "SpeakingCoachEngine" to RemoteEngineConfig(
                    engineId = "SpeakingCoachEngine",
                    primaryModel = "gemini-4-hydrogen",
                    fallbackModel = "gemini-3.5-flash-lite",
                    thinkingLevel = "MINIMAL",
                    enabled = true
                ),
                "DailyMissionDesignerEngine" to RemoteEngineConfig(
                    engineId = "DailyMissionDesignerEngine",
                    enabled = false
                )
            )
        )

        val coach = RemoteAppConfigPolicy.resolveEngineRouting(global, "SpeakingCoachEngine")
        assertTrue(coach.enabled)
        assertEquals("gemini-4-hydrogen", coach.primaryModel)
        assertEquals("LOW", coach.primaryThinkingLevel) // bumped from MINIMAL!
        assertEquals("MINIMAL", coach.fallbackThinkingLevel)

        val mission = RemoteAppConfigPolicy.resolveEngineRouting(global, "DailyMissionDesignerEngine")
        assertFalse(mission.enabled)

        val fallback = RemoteAppConfigPolicy.resolveEngineRouting(global, "UnknownEngine")
        assertTrue(fallback.enabled)
        assertEquals("gemini-4-hydrogen", fallback.primaryModel)
    }

    @Test
    fun forceTurnBasedFallback_disablesLiveForAllRolesEvenIfRoleLiveEnabledTrue() {
        val flags = RemoteFeatureFlagsConfig(
            enableLiveCoachPreview = true,
            enableLiveAllRolesPreview = true,
            forceTurnBasedFallback = true
        )
        val role = RemoteRoleConfig(roleId = "COACH", enabled = true, liveEnabled = true)
        RemoteAppConfigConstants.CANONICAL_ROLE_IDS.forEach { roleId ->
            assertFalse(RemoteAppConfigPolicy.isLiveAllowedForRole(roleId, flags, role))
        }
    }

    @Test
    fun maintenanceAndMinVersion_gateCorrectly() {
        val g = RemoteGlobalConfig(
            maintenanceMode = true,
            maintenanceMessage = "Back in 15 mins",
            minSupportedVersionCode = 99
        )
        assertTrue(RemoteAppConfigPolicy.isMaintenanceBlocking(g))
        assertEquals("Back in 15 mins", RemoteAppConfigPolicy.maintenanceMessage(g))
        assertFalse(RemoteAppConfigPolicy.isAppVersionSupported(30, g))
        assertTrue(RemoteAppConfigPolicy.isAppVersionSupported(99, g))
    }

    @Test
    fun roleOverrides_preserveHardcodedSafetyRulesAndSimulationDisclosures() {
        val base = AIRoleRegistry.roleById(AIRoleId.PAPA_LISTENER)
        val remote = RemoteRoleConfig(
            roleId = "PAPA_LISTENER",
            title = "Papa Calm Listener",
            voiceName = "InvalidVoice",
            simulationLabel = "Your actual dad", // missing disclosure -> must be rejected!
            additionalSafetyNotes = "Keep stories extra gentle for ages 4-6.",
            voiceToneStyle = "warm and unhurried",
            speakingPace = "slightly_slow"
        )
        val merged = RemoteAppConfigPolicy.applyRoleOverrides(base, remote)
        assertEquals("Papa Calm Listener", merged.title)
        assertTrue(merged.safetyConstraints.size == base.safetyConstraints.size + 1)
        assertTrue(merged.safetyConstraints.containsAll(base.safetyConstraints))
        assertTrue(merged.safetyConstraints.last().contains("extra gentle"))
        assertEquals("Charon", RemoteAppConfigPolicy.resolveVoiceName(remote, "Charon"))
        assertEquals(AIRoleId.PAPA_LISTENER.simulationLabel, RemoteAppConfigPolicy.effectiveSimulationLabel(AIRoleId.PAPA_LISTENER, remote))
        assertTrue(RemoteAppConfigPolicy.effectiveVoiceGuidanceSuffix(remote).contains("slightly slow"))
    }

    @Test
    fun avatarAssetResolution_enforcesHttpsSha256AndAvoidsDoubleApplyingBakedOverrides() {
        val validSha = "a".repeat(64)
        val customUrl = "https://github.com/Balkishun357/Meeba-Speak/releases/download/v2/coach.glb"
        val flags = RemoteFeatureFlagsConfig(
            avatarAssets = listOf(
                RemoteAvatarAssetEntry(
                    key = "custom_coach",
                    url = customUrl,
                    sha256 = validSha,
                    sizeBytes = 123456L,
                    rollbackSafe = true
                )
            )
        )

        // Reject http://
        val insecure = RemoteAppConfigPolicy.resolveAvatarAsset(
            RemoteRoleConfig(avatarAssetKey = "custom_url", avatarAssetUrl = "http://example.com/a.glb"),
            flags
        )
        assertFalse(insecure.useCustomUrl)
        assertNull(insecure.httpsUrl)

        // Reject non-custom_url key even with https URL
        val wrongKey = RemoteAppConfigPolicy.resolveAvatarAsset(
            RemoteRoleConfig(avatarAssetKey = "bundled_v2", avatarAssetUrl = customUrl),
            flags
        )
        assertFalse(wrongKey.useCustomUrl)

        // Reject private/localhost IP
        val ssrf = RemoteAppConfigPolicy.resolveAvatarAsset(
            RemoteRoleConfig(avatarAssetKey = "custom_url", avatarAssetUrl = "https://127.0.0.1/a.glb"),
            flags
        )
        assertFalse(ssrf.useCustomUrl)

        // Accept valid custom_url https:// with matching SHA-256 and baked reset overrides (do NOT double-apply)
        val bakedCustom = RemoteAppConfigPolicy.resolveAvatarAsset(
            RemoteRoleConfig(
                avatarAssetKey = "custom_url",
                avatarAssetUrl = customUrl,
                avatarCustomization = RemoteAvatarCustomization(
                    glbOverrides = RemoteGlbOverrides(scale = 1.0f, positionYOffset = 0.0f)
                )
            ),
            flags
        )
        assertTrue(bakedCustom.useCustomUrl)
        assertEquals(customUrl, bakedCustom.httpsUrl)
        assertEquals(validSha, bakedCustom.expectedSha256)
        assertEquals(123456L, bakedCustom.expectedSizeBytes)
        assertFalse(bakedCustom.shouldApplyGlbOverrides)

        // Non-identity overrides on bundled asset ARE applied
        val bundledOverride = RemoteAppConfigPolicy.resolveAvatarAsset(
            RemoteRoleConfig(
                avatarAssetKey = "bundled_v2",
                avatarCustomization = RemoteAvatarCustomization(
                    glbOverrides = RemoteGlbOverrides(scale = 1.15f, positionYOffset = -0.05f)
                )
            ),
            flags
        )
        assertFalse(bundledOverride.useCustomUrl)
        assertTrue(bundledOverride.shouldApplyGlbOverrides)
        assertNotNull(bundledOverride.glbOverrides)
    }

    @Test
    fun parsers_handleMixedFirestoreTypesAndExtraFieldsSafely() {
        val flags = RemoteAppConfigParser.parseFeatureFlags(
            mapOf(
                "enable_coach_3d_avatar" to true,
                "targetAvatarFpsCap" to 45L,
                "safetyRetentionDays" to 60.0,
                "forceTurnBasedFallback" to false,
                "unknownFutureField" to "ignored",
                "avatarAssets" to listOf(
                    mapOf(
                        "key" to "coach_v3",
                        "url" to "https://example.com/coach.glb",
                        "sha256" to "B".repeat(64),
                        "isRollbackSafe" to true,
                        "isDefault" to false,
                        "sizeBytes" to 9999
                    )
                )
            )
        )
        assertEquals(true, flags.enableCoach3dAvatar)
        assertEquals(45, flags.targetAvatarFpsCap)
        assertEquals(60L, flags.safetyRetentionDays)
        assertEquals(1, flags.avatarAssets.size)
        assertTrue(flags.avatarAssets[0].rollbackSafe)
        assertEquals("b".repeat(64), flags.avatarAssets[0].sha256)

        val tts = RemoteAppConfigParser.parseStoryTts(
            mapOf(
                "providers" to listOf(
                    mapOf("id" to "SARVAM_BULBUL_PROXY", "priority" to 2, "enabled" to true, "timeoutMs" to 20000),
                    mapOf("id" to "GEMINI_CLOUD_PROXY", "priority" to 1, "enabled" to true, "model" to "gemini-2.5-flash-preview-tts"),
                    mapOf("id" to "ELEVENLABS_CLOUD_PROXY", "priority" to 3, "enabled" to false)
                ),
                "sarvamNarrators" to mapOf("DADI" to "kavitha", "NANI" to "roopa"),
                "maxSegmentChars" to 1000,
                "maxRequestsPerMinute" to 15,
                "maxCharsPerDay" to 25000
            )
        )
        val ordered = RemoteAppConfigPolicy.orderedEnabledStoryTtsProviders(tts)
        assertEquals(listOf("GEMINI_CLOUD_PROXY", "SARVAM_BULBUL_PROXY"), ordered.map { it.id })
        assertEquals("kavitha", tts.sarvamNarrators["DADI"])
        assertEquals(1000, tts.maxSegmentChars)
    }

    @Test
    fun avatarAssetResolution_supportsRegisteredKeyAndPreventsVersionCrossMatch() {
        val shaCoach = "1".repeat(64)
        val shaPapa = "2".repeat(64)
        val coachUrl = "https://firebasestorage.googleapis.com/v0/b/demo/o/coach.glb?alt=media"
        val papaUrl = "https://firebasestorage.googleapis.com/v0/b/demo/o/papa.glb?alt=media"
        val flags = RemoteFeatureFlagsConfig(
            avatarAssets = listOf(
                RemoteAvatarAssetEntry(
                    key = "coach_custom_v1",
                    url = coachUrl,
                    version = "v1",
                    sha256 = shaCoach,
                    sizeBytes = 200_000L
                ),
                RemoteAvatarAssetEntry(
                    key = "papa_custom_v1",
                    url = papaUrl,
                    version = "v1",
                    sha256 = shaPapa,
                    sizeBytes = 350_000L
                )
            )
        )

        // Registered non-bundled key resolves URL and SHA from featureFlags.avatarAssets
        val resolvedPapa = RemoteAppConfigPolicy.resolveAvatarAsset(
            RemoteRoleConfig(roleId = "PAPA_LISTENER", avatarAssetKey = "papa_custom_v1"),
            flags
        )
        assertTrue(resolvedPapa.useCustomUrl)
        assertEquals(papaUrl, resolvedPapa.httpsUrl)
        assertEquals(shaPapa, resolvedPapa.expectedSha256)
        assertEquals(350_000L, resolvedPapa.expectedSizeBytes)

        // Unregistered custom_url sharing version="v1" must NOT inherit coach's or papa's SHA/size
        val unrelatedUrl = "https://firebasestorage.googleapis.com/v0/b/demo/o/friend.glb?alt=media"
        val resolvedFriend = RemoteAppConfigPolicy.resolveAvatarAsset(
            RemoteRoleConfig(
                roleId = "FRIEND",
                avatarAssetKey = "custom_url",
                avatarAssetUrl = unrelatedUrl,
                avatarVersion = "v1",
                avatarReleaseTag = "rel-2026-12"
            ),
            flags
        )
        assertTrue(resolvedFriend.useCustomUrl)
        assertEquals(unrelatedUrl, resolvedFriend.httpsUrl)
        assertNull(resolvedFriend.expectedSha256)
        assertNull(resolvedFriend.expectedSizeBytes)
        assertEquals("v1", resolvedFriend.avatarVersion)
        assertEquals("rel-2026-12", resolvedFriend.avatarReleaseTag)

        // Registered asset entry supplies version when role doc leaves it blank
        assertEquals("v1", resolvedPapa.avatarVersion)
    }

    @Test
    fun parsers_acceptMapShapedAvatarAssetsAndFieldAliases() {
        val flags = RemoteAppConfigParser.parseFeatureFlags(
            mapOf(
                "avatarAssets" to mapOf(
                    "friend_3d" to mapOf(
                        "downloadUrl" to "https://example.com/friend.glb",
                        "checksum" to "C".repeat(64),
                        "size" to 42_000L
                    )
                )
            )
        )
        assertEquals(1, flags.avatarAssets.size)
        assertEquals("friend_3d", flags.avatarAssets[0].key)
        assertEquals("https://example.com/friend.glb", flags.avatarAssets[0].url)
        assertEquals("c".repeat(64), flags.avatarAssets[0].sha256)
        assertEquals(42_000L, flags.avatarAssets[0].sizeBytes)

        val roleCustom = RemoteAppConfigParser.parseRole(
            "FRIEND",
            mapOf(
                "avatarAssetKey" to "custom_url",
                "customAvatarUrl" to "https://example.com/custom-friend.glb"
            )
        )
        assertEquals("https://example.com/custom-friend.glb", roleCustom?.avatarAssetUrl)

        val roleModelAlias = RemoteAppConfigParser.parseRole(
            "PAPA_LISTENER",
            mapOf(
                "avatarAssetKey" to "custom_url",
                "modelUrl" to "https://example.com/model-papa.glb"
            )
        )
        assertEquals("https://example.com/model-papa.glb", roleModelAlias?.avatarAssetUrl)
    }

    @Test
    fun glbHeaderLengthValidation_allowsAlignmentPaddingAndRejectsCorruptSizes() {
        assertTrue(RemoteAvatarAssetCache.isValidGlbHeaderLength(1000L, 1000L))
        assertTrue(RemoteAvatarAssetCache.isValidGlbHeaderLength(1000L, 1001L))
        assertTrue(RemoteAvatarAssetCache.isValidGlbHeaderLength(1000L, 1003L))
        assertFalse(RemoteAvatarAssetCache.isValidGlbHeaderLength(1000L, 1004L))
        assertFalse(RemoteAvatarAssetCache.isValidGlbHeaderLength(1000L, 999L))
        assertFalse(RemoteAvatarAssetCache.isValidGlbHeaderLength(20L, 20L))
        assertFalse(RemoteAvatarAssetCache.isValidGlbHeaderLength(100L, 24L))
    }

    @Test
    fun remoteRoleLabelsAndAvatarBehavior_clampAndFallbackCleanly() {
        val remote = RemoteRoleConfig(
            roleId = "FRIEND",
            displayNameHindi = "दोस्त सिमुलेशन",
            shortBadge = "Buddy",
            avatarCustomization = RemoteAvatarCustomization(
                idleSpeed = 9.0f,
                headNodScale = 0.01f,
                eyeBlinkRate = -1.0f,
                lipSyncGain = Float.NaN,
                expressionPreset = "  SMILE "
            )
        )
        assertEquals("दोस्त सिमुलेशन", RemoteAppConfigPolicy.effectiveDisplayNameHindi(AIRoleId.FRIEND, remote))
        assertEquals("Buddy", RemoteAppConfigPolicy.effectiveShortBadge(AIRoleId.FRIEND, remote))
        assertEquals(AIRoleId.FRIEND.displayNameHindi, RemoteAppConfigPolicy.effectiveDisplayNameHindi(AIRoleId.FRIEND, null))
        assertEquals(AIRoleId.FRIEND.shortBadge, RemoteAppConfigPolicy.effectiveShortBadge(AIRoleId.FRIEND, null))

        val behavior = RemoteAppConfigPolicy.effectiveRoleCustomization(remote)
        assertEquals(2.0f, behavior.idleSpeed, 0.0001f)
        assertEquals(0.2f, behavior.headNodScale, 0.0001f)
        assertEquals(0.4f, behavior.eyeBlinkRate, 0.0001f)
        assertEquals(1.0f, behavior.lipSyncGain, 0.0001f)
        assertEquals("smile", behavior.expressionPreset)
    }
}
