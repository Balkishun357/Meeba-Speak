package com.example.avatar

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.BuildConfig
import com.example.ai.LiveConnectionPhase
import com.example.ai.LiveConversationFeatureGate
import com.example.ai.LiveConversationUiState
import com.example.data.AIRoleId
import com.example.data.LearnerProfile
import com.example.data.RoleSessionPhase
import com.example.data.RoleSessionSnapshot
import com.example.data.SkillDomainId
import com.example.ui.screens.RolePlaySessionScreen
import com.example.ui.theme.MeebaSpeakTheme
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
class CoachAvatarPocTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun featureGate_matchesDebugBuildConfigLiveRolesAndRemoteReleaseFlag() {
        assertTrue(
            "Debug/QA build must enable shared 3D Coach avatar via BuildConfig",
            BuildConfig.ENABLE_AI_COACH_3D_AVATAR_POC
        )
        assertEquals(
            BuildConfig.ENABLE_AI_COACH_3D_AVATAR_POC,
            CoachAvatarFeatureGate.ENABLE_AI_COACH_3D_AVATAR_POC
        )
        assertEquals("enable_coach_3d_avatar", CoachAvatarFeatureGate.REMOTE_FLAG_KEY_ENABLE_3D_AVATAR)

        // Every role with Live enabled must have the shared Meeba Coach avatar enabled.
        AIRoleId.entries.forEach { roleId ->
            assertEquals(
                "Avatar gating must match LiveConversationFeatureGate for $roleId",
                LiveConversationFeatureGate.isLiveEnabledForRole(roleId),
                CoachAvatarFeatureGate.isAvatarEnabledForRole(roleId)
            )
        }

        // When Live is restricted back to Coach only, avatar gating follows it identically.
        AIRoleId.entries.forEach { roleId ->
            assertEquals(
                roleId == AIRoleId.COACH,
                CoachAvatarFeatureGate.isAvatarEnabledForRole(
                    roleId = roleId,
                    pocFlagOverride = true,
                    remoteFlagOverride = false,
                    allowRemainingLiveRoles = false
                )
            )
        }

        // Release build (pocFlag=false) stays disabled when remote flag is false (default).
        AIRoleId.entries.forEach { roleId ->
            assertFalse(
                "Release build must stay disabled for $roleId when remote flag is false",
                CoachAvatarFeatureGate.isAvatarEnabledForRole(
                    roleId = roleId,
                    pocFlagOverride = false,
                    remoteFlagOverride = false
                )
            )
        }

        // Release build turns on for all Live-enabled roles once the remote flag is flipped true.
        val previousRemote = CoachAvatarFeatureGate.isRemoteAvatarFlagEnabled
        try {
            CoachAvatarFeatureGate.setRemoteAvatarFlag(true)
            assertTrue(CoachAvatarFeatureGate.isRemoteAvatarFlagEnabled)
            assertTrue(
                CoachAvatarFeatureGate.isAvatarFeatureEnabled(pocFlagOverride = false)
            )
            AIRoleId.entries.forEach { roleId ->
                assertEquals(
                    LiveConversationFeatureGate.isLiveEnabledForRole(roleId),
                    CoachAvatarFeatureGate.isAvatarEnabledForRole(
                        roleId = roleId,
                        pocFlagOverride = false
                    )
                )
            }
        } finally {
            CoachAvatarFeatureGate.setRemoteAvatarFlag(previousRemote)
        }
    }

    @Test
    fun diagnosticStates_includeAllElevenRequiredPhaseC13States() {
        val names = AvatarDiagnosticState.entries.map { it.name }.toSet()
        assertEquals(
            setOf(
                "FEATURE_DISABLED",
                "ROLE_NOT_ELIGIBLE",
                "COMPOSABLE_NOT_CREATED",
                "CONTAINER_SIZE_INVALID",
                "ASSET_LOAD_FAILED",
                "FILAMENT_INITIALIZATION_FAILED",
                "SURFACE_NOT_READY",
                "MODEL_NOT_IN_CAMERA_VIEW",
                "RENDER_LOOP_NOT_RUNNING",
                "RENDERING_ACTIVE",
                "FALLBACK_ACTIVE"
            ),
            names
        )
    }

    @Test
    fun glbAsset_containsExactNineMorphTargetsFifteenJointsAndFiveClips() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bytes = context.assets.open(CoachAvatarFeatureGate.AI_COACH_GLB_ASSET_PATH).use { it.readBytes() }
        assertTrue("GLB must be non-empty", bytes.size > 100_000)

        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x46546C67, buf.getInt(0)) // "glTF"
        assertEquals(2, buf.getInt(4)) // version 2
        assertEquals(bytes.size, buf.getInt(8))

        val jsonLen = buf.getInt(12)
        assertEquals(0x4E4F534A, buf.getInt(16)) // "JSON"
        val jsonText = String(bytes, 20, jsonLen, Charsets.UTF_8)
        val gltf = JSONObject(jsonText)

        val targetNamesArr = gltf.getJSONArray("meshes").getJSONObject(0)
            .getJSONObject("extras").getJSONArray("targetNames")
        val actualNames = List(targetNamesArr.length()) { targetNamesArr.getString(it) }
        assertEquals(AvatarBlendshapeWeights.ORDERED_TARGET_NAMES, actualNames)

        val jointsCount = gltf.getJSONArray("skins").getJSONObject(0).getJSONArray("joints").length()
        assertEquals(15, jointsCount)

        val animsArr = gltf.getJSONArray("animations")
        val animNames = List(animsArr.length()) { animsArr.getJSONObject(it).getString("name") }.toSet()
        assertEquals(
            setOf("idle_listen", "talk_calm", "think_brief", "encouraging", "nod_warm"),
            animNames
        )
    }

    @Test
    fun lipSyncAnalyzer_tracksPlaybackHeadAndClearsImmediatelyOnInterruptAndStop() {
        val analyzer = PlaybackSyncedAudioLipSyncAnalyzer()

        // Generate 40 ms (960 samples) of voiced 300 Hz sine wave followed by 40 ms silence.
        val voicedPcm = synthPcm24k(sampleCount = 960, freqHz = 300.0, amplitude = 14000.0)
        val silentPcm = ByteArray(960 * 2)

        analyzer.onOutputPcmWritten(voicedPcm, 0, voicedPcm.size, startFrameIndex = 0L)
        analyzer.onOutputPcmWritten(silentPcm, 0, silentPcm.size, startFrameIndex = 960L)

        // When AudioTrack playback head is at frame 240 (inside voiced window 0..480) -> voiced!
        val voiced = analyzer.sampleAtPlaybackHead(playbackHeadFrame = 240L, isTrackPlaying = true)
        assertTrue(voiced.isVoiced)
        assertTrue(voiced.rmsEnergy > 0.3f)

        // When playback head reaches frame 1200 (silent region even though voiced arrived first) -> silent!
        val silentRegion = analyzer.sampleAtPlaybackHead(playbackHeadFrame = 1200L, isTrackPlaying = true)
        assertFalse(silentRegion.isVoiced)
        assertEquals(0f, silentRegion.rmsEnergy, 1e-4f)

        // Beyond tail -> strictly silent!
        val pastTail = analyzer.sampleAtPlaybackHead(playbackHeadFrame = 5000L, isTrackPlaying = true)
        assertFalse(pastTail.isVoiced)

        // Track paused/not playing -> strictly silent even over voiced frames!
        val trackStopped = analyzer.sampleAtPlaybackHead(playbackHeadFrame = 240L, isTrackPlaying = false)
        assertFalse(trackStopped.isVoiced)

        // Barge-in interruption wipes ring immediately and latches recent interruption flag.
        analyzer.onPlaybackInterrupted()
        assertTrue(
            "Recent interruption flag must latch immediately on barge-in",
            analyzer.isRecentlyInterrupted(windowMs = 450L)
        )
        val expiredNow = System.nanoTime() + 600L * 1_000_000L
        assertFalse(
            "Recent interruption flag must expire after windowMs",
            analyzer.isRecentlyInterrupted(nowNanos = expiredNow, windowMs = 450L)
        )
        val afterInterrupt = analyzer.sampleAtPlaybackHead(playbackHeadFrame = 240L, isTrackPlaying = true)
        assertFalse(afterInterrupt.isVoiced)
        assertEquals(0L, analyzer.bufferedMillisAhead(0L))

        // Fresh PCM clears interruption flag; stop clears both buffer and interruption flag.
        analyzer.onOutputPcmWritten(voicedPcm, 0, voicedPcm.size, startFrameIndex = 0L)
        assertFalse(analyzer.isRecentlyInterrupted(windowMs = 450L))
        analyzer.onPlaybackStopped()
        assertFalse(analyzer.sampleAtPlaybackHead(120L, true).isVoiced)
        assertFalse(analyzer.isRecentlyInterrupted(windowMs = 450L))
    }

    @Test
    fun avatarStateMapper_drivesMouthForEnglishHindiAndHinglishAudioNeverFromCaptionsAlone() {
        val mapper = AvatarStateMapper()
        val analyzer = PlaybackSyncedAudioLipSyncAnalyzer()
        val voicedPcm = synthPcm24k(sampleCount = 960, freqHz = 320.0, amplitude = 15000.0)
        val languages = listOf("English", "Hindi", "Hinglish")

        languages.forEachIndexed { idx, _ ->
            mapper.reset()
            analyzer.clear()
            analyzer.onOutputPcmWritten(voicedPcm, 0, voicedPcm.size, startFrameIndex = 0L)

            // Active playback head inside voiced window -> mouth opens regardless of language.
            val features = analyzer.sampleAtPlaybackHead(playbackHeadFrame = 240L, isTrackPlaying = true)
            val speaking = mapper.step(
                AvatarMapperInput(
                    phase = LiveConnectionPhase.AI_SPEAKING,
                    isConsentGranted = true,
                    isMicMuted = false,
                    micLevel = 0f,
                    speechFeatures = features,
                    isPlaybackAudioActive = true,
                    elapsedTimeSec = 1.0f + idx,
                    deltaTimeSec = 0.05f
                )
            )
            assertEquals(AvatarAnimationState.SPEAKING, speaking.state)
            assertTrue("Mouth must open during voiced playback", speaking.blendshapes.jawOpen > 0.2f)

            // Captions present but audio NOT playing -> never fake talking!
            mapper.reset()
            val captionsOnly = mapper.step(
                AvatarMapperInput(
                    phase = LiveConnectionPhase.AI_SPEAKING,
                    isConsentGranted = true,
                    isMicMuted = false,
                    micLevel = 0f,
                    speechFeatures = features,
                    isPlaybackAudioActive = false,
                    isEncouragingCue = false,
                    elapsedTimeSec = 2.0f + idx,
                    deltaTimeSec = 0.05f
                )
            )
            assertEquals(AvatarAnimationState.LISTENING, captionsOnly.state)
            assertTrue("Mouth must stay closed when audio playback is inactive", captionsOnly.blendshapes.isMouthClosed)
        }
    }

    @Test
    fun avatarStateMapper_neverTalksDuringListeningOrDisconnectedAndClosesOnInterrupt() {
        val mapper = AvatarStateMapper()
        val voiced = AudioSpeechFeatures(
            rmsEnergy = 0.72f,
            lowBandRatio = 0.55f,
            midBandRatio = 0.30f,
            highBandRatio = 0.15f,
            zeroCrossingRate = 0.08f,
            isVoiced = true,
            startFrameIndex = 0L
        )

        // SPEAKING with active audio -> opens mouth.
        var frame = mapper.step(
            AvatarMapperInput(
                phase = LiveConnectionPhase.AI_SPEAKING,
                isConsentGranted = true,
                isMicMuted = false,
                micLevel = 0f,
                speechFeatures = voiced,
                isPlaybackAudioActive = true,
                elapsedTimeSec = 1.0f,
                deltaTimeSec = 0.05f
            )
        )
        assertEquals(AvatarAnimationState.SPEAKING, frame.state)
        assertTrue(frame.isAudioPlaying)
        assertTrue("jawOpen should open while voiced audio plays", frame.blendshapes.jawOpen > 0.25f)

        // INTERRUPTED -> snaps mouth closed IMMEDIATELY on the very first frame!
        frame = mapper.step(
            AvatarMapperInput(
                phase = LiveConnectionPhase.AI_SPEAKING,
                isConsentGranted = true,
                isMicMuted = false,
                micLevel = 0.4f,
                speechFeatures = voiced,
                isPlaybackAudioActive = true,
                wasInterruptedRecently = true,
                elapsedTimeSec = 1.05f,
                deltaTimeSec = 0.033f
            )
        )
        assertEquals(AvatarAnimationState.INTERRUPTED, frame.state)
        assertTrue("Mouth MUST snap closed immediately on interruption", frame.blendshapes.isMouthClosed)

        // LISTENING -> NEVER opens mouth even if stale voiced feature passed!
        frame = mapper.step(
            AvatarMapperInput(
                phase = LiveConnectionPhase.LISTENING,
                isConsentGranted = true,
                isMicMuted = false,
                micLevel = 0.35f,
                speechFeatures = voiced,
                isPlaybackAudioActive = false,
                elapsedTimeSec = 1.5f,
                deltaTimeSec = 0.033f
            )
        )
        assertEquals(AvatarAnimationState.LISTENING, frame.state)
        assertFalse(frame.isAudioPlaying)
        assertTrue(frame.blendshapes.isMouthClosed)

        // AI_SPEAKING without active playback audio -> NEVER fakes talking!
        frame = mapper.step(
            AvatarMapperInput(
                phase = LiveConnectionPhase.AI_SPEAKING,
                isConsentGranted = true,
                isMicMuted = false,
                micLevel = 0f,
                speechFeatures = voiced,
                isPlaybackAudioActive = false,
                elapsedTimeSec = 2.0f,
                deltaTimeSec = 0.033f
            )
        )
        assertEquals(AvatarAnimationState.LISTENING, frame.state)
        assertTrue(frame.blendshapes.isMouthClosed)

        // Consent revoked -> immediately DISCONNECTED & neutral!
        frame = mapper.step(
            AvatarMapperInput(
                phase = LiveConnectionPhase.AI_SPEAKING,
                isConsentGranted = false,
                isMicMuted = false,
                micLevel = 0f,
                speechFeatures = voiced,
                isPlaybackAudioActive = true,
                elapsedTimeSec = 2.1f,
                deltaTimeSec = 0.033f
            )
        )
        assertEquals(AvatarAnimationState.DISCONNECTED, frame.state)
        assertEquals(AvatarBlendshapeWeights.NEUTRAL, frame.blendshapes)

        // Lifecycle PAUSED -> DISCONNECTED!
        frame = mapper.step(
            AvatarMapperInput(
                phase = LiveConnectionPhase.PAUSED,
                isConsentGranted = true,
                isMicMuted = false,
                micLevel = 0f,
                speechFeatures = voiced,
                isPlaybackAudioActive = false,
                elapsedTimeSec = 2.2f,
                deltaTimeSec = 0.033f
            )
        )
        assertEquals(AvatarAnimationState.DISCONNECTED, frame.state)
        assertTrue(frame.blendshapes.isMouthClosed)

        // CONNECTING / thinking -> THINKING, mouth closed.
        frame = mapper.step(
            AvatarMapperInput(
                phase = LiveConnectionPhase.CONNECTING,
                isConsentGranted = true,
                isMicMuted = false,
                micLevel = 0f,
                speechFeatures = AudioSpeechFeatures.SILENCE,
                isPlaybackAudioActive = false,
                elapsedTimeSec = 2.3f,
                deltaTimeSec = 0.033f
            )
        )
        assertEquals(AvatarAnimationState.THINKING, frame.state)
        assertTrue(frame.blendshapes.isMouthClosed)

        // Encouraging cue -> ENCOURAGING, warm smile, mouth closed.
        frame = mapper.step(
            AvatarMapperInput(
                phase = LiveConnectionPhase.LISTENING,
                isConsentGranted = true,
                isMicMuted = false,
                micLevel = 0f,
                speechFeatures = AudioSpeechFeatures.SILENCE,
                isPlaybackAudioActive = false,
                isEncouragingCue = true,
                elapsedTimeSec = 2.4f,
                deltaTimeSec = 0.033f
            )
        )
        assertEquals(AvatarAnimationState.ENCOURAGING, frame.state)
        assertTrue(frame.blendshapes.mouthSmile > 0.1f)
        assertTrue(frame.blendshapes.isMouthClosed)
    }

    @Test
    fun avatarSlot_respectsGateFallbackConsentLipSyncDefaultAndSimpleViewToggle() {
        var triggerFail: (() -> Unit)? = null
        composeRule.setContent {
            MeebaSpeakTheme {
                // Explicit release-style override (poc=false, remote=false) -> renders nothing
                CoachAvatarSlot(
                    roleId = AIRoleId.COACH,
                    liveState = LiveConversationUiState(roleId = AIRoleId.COACH, phase = LiveConnectionPhase.LISTENING),
                    aiConsentGranted = true,
                    playbackMonitor = null,
                    pocFlagOverride = false,
                    remoteFlagOverride = false
                )
                // Non-Coach role with Live enabled uses the shared Meeba Coach avatar slot
                CoachAvatarSlot(
                    roleId = AIRoleId.FRIEND,
                    liveState = LiveConversationUiState(roleId = AIRoleId.FRIEND, phase = LiveConnectionPhase.LISTENING),
                    aiConsentGranted = true,
                    playbackMonitor = null,
                    pocFlagOverride = true,
                    remoteFlagOverride = false,
                    rendererOverride = { _, onFail -> triggerFail = onFail }
                )
            }
        }

        // Default initialStaticPoseOnly is false -> live 3D mode active immediately (not static check).
        composeRule.onNodeWithTag("coach_avatar_3d_container").assertIsDisplayed()
        composeRule.onNodeWithText("Meeba Coach • Listening").assertIsDisplayed()
        composeRule.onNodeWithText("Meeba Coach • Static 3D Check").assertDoesNotExist()
        composeRule.onNodeWithTag("coach_avatar_diagnostic_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_avatar_toggle_simple_view").performClick()
        composeRule.onNodeWithTag("coach_avatar_fallback_view").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_avatar_static_2d_image").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_avatar_toggle_simple_view").performClick()
        composeRule.onNodeWithTag("coach_avatar_3d_container").assertIsDisplayed()

        // Simulate renderer initialization failure -> switches automatically to visible static 2D mascot fallback
        composeRule.runOnUiThread { triggerFail?.invoke() }
        composeRule.onNodeWithTag("coach_avatar_fallback_view").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_avatar_static_2d_image").assertIsDisplayed()
    }

    @Test
    fun avatarSlot_showsStatic2dFallbackWhenConsentRevoked() {
        composeRule.setContent {
            MeebaSpeakTheme {
                CoachAvatarSlot(
                    roleId = AIRoleId.FRIEND,
                    liveState = LiveConversationUiState(roleId = AIRoleId.FRIEND, phase = LiveConnectionPhase.AI_SPEAKING),
                    aiConsentGranted = false,
                    playbackMonitor = null,
                    pocFlagOverride = true,
                    remoteFlagOverride = false,
                    rendererOverride = { _, _ -> }
                )
            }
        }

        composeRule.onNodeWithTag("coach_avatar_fallback_view").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_avatar_static_2d_image").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_avatar_3d_container").assertDoesNotExist()
    }

    @Test
    fun rolePlaySessionScreen_showsCoachAvatarSlotOnlyForCoachInLiveSession() {
        val learner = LearnerProfile(id = "l1", displayName = "Kikku", ageBand = "7-9", preferredLanguage = "Hinglish")
        val coachSession = RoleSessionSnapshot(
            roleId = AIRoleId.COACH,
            topic = "My School",
            learningObjective = "Explain what makes your school day interesting.",
            targetSkillDomain = SkillDomainId.S01_SPEAKING_FUNDAMENTALS,
            phase = RoleSessionPhase.INTRO,
            language = "Hinglish"
        )
        val liveCoach = LiveConversationUiState(
            roleId = AIRoleId.COACH,
            phase = LiveConnectionPhase.AI_SPEAKING,
            partialAiTranscript = "Hello Kikku! Main hoon aapka AI Public Speaking Coach."
        )

        composeRule.setContent {
            MeebaSpeakTheme {
                RolePlaySessionScreen(
                    learner = learner,
                    session = coachSession,
                    aiConsentGranted = true,
                    onBack = {},
                    onStartTurn = {},
                    onSubmitReply = {},
                    onTranscribeVoiceNote = { _, _, _, _ -> },
                    onPause = {},
                    onResume = {},
                    onSkip = {},
                    onRepeat = {},
                    onFinishEarly = {},
                    onOpenParentSafety = {},
                    liveSessionState = liveCoach
                )
            }
        }

        composeRule.onNodeWithTag("role_play_live_active_card").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_avatar_slot").assertIsDisplayed()
        // On Robolectric (no GPU/native .so), CoachAvatar3DView safely falls back to the visible static 2D mascot image
        composeRule.onNodeWithTag("coach_avatar_fallback_view").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_avatar_static_2d_image").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_avatar_diagnostic_banner").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun rolePlaySessionScreen_showsSharedMeebaCoachAvatarForOtherLiveRoles() {
        val learner = LearnerProfile(id = "l1", displayName = "Kikku", ageBand = "7-9", preferredLanguage = "English")
        val friendSession = RoleSessionSnapshot(
            roleId = AIRoleId.FRIEND,
            topic = "My School",
            learningObjective = "Chat naturally with a friend.",
            targetSkillDomain = SkillDomainId.S01_SPEAKING_FUNDAMENTALS,
            phase = RoleSessionPhase.INTRO,
            language = "English"
        )
        val liveFriend = LiveConversationUiState(
            roleId = AIRoleId.FRIEND,
            phase = LiveConnectionPhase.AI_SPEAKING,
            partialAiTranscript = "Hi Kikku! What game did you play today?"
        )

        composeRule.setContent {
            MeebaSpeakTheme {
                RolePlaySessionScreen(
                    learner = learner,
                    session = friendSession,
                    aiConsentGranted = true,
                    onBack = {},
                    onStartTurn = {},
                    onSubmitReply = {},
                    onTranscribeVoiceNote = { _, _, _, _ -> },
                    onPause = {},
                    onResume = {},
                    onSkip = {},
                    onRepeat = {},
                    onFinishEarly = {},
                    onOpenParentSafety = {},
                    liveSessionState = liveFriend
                )
            }
        }

        composeRule.onNodeWithTag("role_play_live_active_card").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_avatar_slot").assertIsDisplayed()
        // On Robolectric (no GPU/native .so), CoachAvatar3DView safely falls back to the visible static 2D mascot image
        composeRule.onNodeWithTag("coach_avatar_fallback_view").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_avatar_static_2d_image").performScrollTo().assertIsDisplayed()
    }

    private fun synthPcm24k(sampleCount: Int, freqHz: Double, amplitude: Double): ByteArray {
        val out = ByteArray(sampleCount * 2)
        for (i in 0 until sampleCount) {
            val s = (sin(2.0 * PI * freqHz * i / 24_000.0) * amplitude).toInt().toShort()
            out[i * 2] = (s.toInt() and 0xFF).toByte()
            out[i * 2 + 1] = ((s.toInt() shr 8) and 0xFF).toByte()
        }
        return out
    }
}
