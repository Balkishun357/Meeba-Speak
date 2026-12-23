package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.ai.LiveConnectionPhase
import com.example.ai.LiveConversationFeatureGate
import com.example.ai.LiveConversationUiState
import com.example.ai.LiveFailureCategory
import com.example.ai.LiveModelSessionTransport
import com.example.ai.LiveRoleConversationEngine
import com.example.ai.LiveSessionConnector
import com.example.ai.LiveSessionStartRequest
import com.example.ai.LiveVoiceActivityType
import com.example.ai.RolePromptFactory
import com.example.audio.LiveAudioDuplexTransport
import com.example.audio.RoleVoiceCapabilities
import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import com.example.data.AIRoleSessionManager
import com.example.data.CurriculumStageConfig
import com.example.data.LearnerProfile
import com.example.data.RoleSessionPhase
import com.example.data.RoleTurnOutput
import com.example.data.SkillDomainId
import com.example.data.StoryWorldRepository
import com.example.data.VoiceTransportMode
import com.example.ui.screens.RolePlaySessionScreen
import com.example.ui.screens.StoryWorldScreen
import com.example.ui.theme.MeebaSpeakTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase B.2 targeted regression tests for integration gaps A–G.
 *
 * NOTE: Uses mocked transports; does NOT replace physical-device QA against live Gemini Live.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhaseB2IntegrationGapsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeAudioTransport : LiveAudioDuplexTransport {
        override var isCapturing: Boolean = false
        private var mutedFlag: Boolean = false
        override val isMuted: Boolean get() = mutedFlag
        var stopAllCount = 0

        override fun startCapture(
            onAudioChunk: suspend (ByteArray) -> Unit,
            onMicLevel: (Float) -> Unit,
            onError: (String) -> Unit
        ): Result<Unit> {
            isCapturing = true
            mutedFlag = false
            return Result.success(Unit)
        }

        override fun setMuted(muted: Boolean) {
            mutedFlag = muted
        }

        override fun enqueuePlaybackPcm(pcm24kBytes: ByteArray) {}
        override fun interruptPlayback() {}

        override fun stopAll() {
            isCapturing = false
            mutedFlag = false
            stopAllCount++
        }
    }

    private class FakeLiveTransport : LiveModelSessionTransport {
        var closedCount = 0
        private val closedSignal = CompletableDeferred<Unit>()

        override suspend fun sendOpeningCue(cue: String) {}
        override suspend fun sendAudioPcm16k(pcmBytes: ByteArray) {}
        override suspend fun close() {
            closedCount++
            closedSignal.complete(Unit)
        }

        override suspend fun collectServerMessages(
            onAudioPcm24k: (ByteArray) -> Unit,
            onInputTranscription: suspend (String) -> Unit,
            onOutputTranscription: suspend (String) -> Unit,
            onInterrupted: () -> Unit,
            onTurnComplete: suspend () -> Unit,
            onGoAway: (Long?) -> Unit,
            onVoiceActivity: (LiveVoiceActivityType) -> Unit
        ) {
            closedSignal.await()
        }
    }

    @Test
    fun gapA_missionContextPropagatesIntoLivePrompt_andBlankDoesNotInventContext() {
        runBlocking {
            val suppliedContext = "Focus on clear 3-step explanation about clean drinking water."
            val snap = AIRoleSessionManager.beginSession(
                roleId = AIRoleId.TEACHER,
                topic = "Clean water",
                learningObjective = "Explain why clean water matters",
                targetSkillDomain = SkillDomainId.S06_THINKING,
                language = "English",
                missionContext = suppliedContext
            )
            assertEquals(suppliedContext, snap.missionContext)

            var capturedInstruction = ""
            val engine = LiveRoleConversationEngine(
                audioTransport = FakeAudioTransport(),
                connector = LiveSessionConnector { _, instruction, _ ->
                    capturedInstruction = instruction
                    FakeLiveTransport()
                },
                parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            )
            val res = engine.startSession(
                request = LiveSessionStartRequest(
                    roleId = snap.roleId,
                    topic = snap.topic,
                    learningObjective = snap.learningObjective,
                    preferredLanguage = snap.language,
                    missionContext = snap.missionContext,
                    ageBand = "10-12",
                    learnerName = "Diya",
                    learnerId = "kid_b2"
                ),
                isConsentGranted = { true }
            )
            assertTrue(res.isSuccess)
            assertTrue("Expected supplied missionContext in Live prompt", capturedInstruction.contains(suppliedContext))
            engine.finishSession()

            val emptySnap = AIRoleSessionManager.beginSession(
                roleId = AIRoleId.COACH,
                topic = "My hobby",
                learningObjective = "Speak clearly",
                targetSkillDomain = SkillDomainId.S01_SPEAKING_FUNDAMENTALS,
                language = "English"
            )
            assertEquals("", emptySnap.missionContext)
        }
    }

    @Test
    fun gapD_storyWorldPropagatesSelectedLanguageToRolePlay_insteadOfRevertingToProfileDefault() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val catalog = StoryWorldRepository.load(context)
        val learner = LearnerProfile(
            id = "kid_lang_1",
            displayName = "Ananya",
            ageBand = "7-9",
            preferredLanguage = "English",
            grade = "Class 3"
        )

        var capturedRole: AIRoleId? = null
        var capturedLanguage: String? = null
        composeRule.setContent {
            MeebaSpeakTheme {
                StoryWorldScreen(
                    learner = learner,
                    catalog = catalog,
                    initialStoryId = "story_little_bird",
                    onBack = {},
                    onLaunchRoleForStory = { role, _, _, _ ->
                        capturedRole = role
                        capturedLanguage = learner.preferredLanguage
                    },
                    onLaunchRoleForStoryWithLanguage = { role, _, _, _, lang ->
                        capturedRole = role
                        capturedLanguage = lang
                    },
                    onOpenClassroomChallenge = {}
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Scroll to and select Hindi in LISTEN mode (default mode)
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Hindi"))
        composeRule.onNodeWithText("Hindi").performClick()
        composeRule.waitForIdle()
        // 2. Scroll to and switch to RETELL mode (Storytelling Coach), then launch role
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("story_mode_retell"))
        composeRule.onNodeWithTag("story_mode_retell").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("story_launch_role_button"))
        composeRule.onNodeWithTag("story_launch_role_button").performClick()
        composeRule.waitForIdle()

        assertEquals(AIRoleId.STORYTELLING_COACH, capturedRole)
        assertEquals("Hindi", capturedLanguage)
    }

    @Test
    fun gapD_rolePlayLanguageModesLockStrictlyForEnglishHindiAndHinglish() {
        val role = AIRoleRegistry.roleById(AIRoleId.STORYTELLING_COACH)
        val stage = CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS

        val en = RolePromptFactory.buildLiveConversationSystemInstruction(
            role = role, stage = stage, learnerName = "Aarav", topic = "Rainy day",
            learningObjective = role.learningObjective, preferredLanguage = "English"
        )
        val hi = RolePromptFactory.buildLiveConversationSystemInstruction(
            role = role, stage = stage, learnerName = "Aarav", topic = "Rainy day",
            learningObjective = role.learningObjective, preferredLanguage = "Hindi"
        )
        val hinglish = RolePromptFactory.buildLiveConversationSystemInstruction(
            role = role, stage = stage, learnerName = "Aarav", topic = "Rainy day",
            learningObjective = role.learningObjective, preferredLanguage = "Hinglish"
        )

        assertTrue(en.contains("ENGLISH ONLY (STRICT LOCK)"))
        assertTrue(hi.contains("HINDI ONLY (NATURAL CONVERSATIONAL HINDI)"))
        assertTrue(hinglish.contains("HINGLISH (NATURAL BILINGUAL HINDI-ENGLISH)"))
    }

    @Test
    fun gapC_capabilityReportingMatchesFeatureGateAndOverrideAcrossAllNineRoles() {
        AIRoleId.entries.forEach { roleId ->
            val enabledCap = RoleVoiceCapabilities.reportForRole(roleId, ttsReady = true)
            assertEquals(
                LiveConversationFeatureGate.isLiveEnabledForRole(roleId),
                enabledCap.nativeRealtimeAvailable
            )
            assertEquals(VoiceTransportMode.GEMINI_LIVE_PREVIEW, enabledCap.activeMode)

            val overrideOffCap = RoleVoiceCapabilities.reportForRole(
                roleId = roleId,
                ttsReady = true,
                allowAllRolesGateOverride = false
            )
            assertEquals(
                LiveConversationFeatureGate.isLiveEnabledForRole(roleId, allowRemainingRoles = false),
                overrideOffCap.nativeRealtimeAvailable
            )
            if (roleId == AIRoleId.COACH) {
                assertTrue(overrideOffCap.nativeRealtimeAvailable)
            } else {
                assertFalse(overrideOffCap.nativeRealtimeAvailable)
                assertEquals(VoiceTransportMode.TURN_BASED_VOICE, overrideOffCap.activeMode)
            }
        }
    }

    @Test
    fun gapE_intentionalModeSwitchClearsStateWithoutLifecycleError_whileGenuineOnStopRemainsVisible() {
        runBlocking {
            // 1. Intentional Live -> Turn-Based / Text switch
            val switchAudio = FakeAudioTransport()
            val switchTransport = FakeLiveTransport()
            val switchEngine = LiveRoleConversationEngine(
                audioTransport = switchAudio,
                connector = LiveSessionConnector { _, _, _ -> switchTransport },
                parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            )
            val req = LiveSessionStartRequest(
                roleId = AIRoleId.FRIEND,
                topic = "Games",
                learningObjective = "Turn-taking",
                preferredLanguage = "English",
                ageBand = "10-12",
                learnerName = "Riya",
                learnerId = "kid_switch"
            )
            assertTrue(switchEngine.startSession(req, isConsentGranted = { true }).isSuccess)
            switchEngine.stopForModeSwitch()
            assertEquals(LiveConnectionPhase.IDLE, switchEngine.state.value.phase)
            assertNull("Intentional switch must not show lifecycle error", switchEngine.state.value.errorMessage)
            assertNull(switchEngine.state.value.failureCategory)
            assertNull(switchEngine.state.value.diagnosticCode)
            assertFalse(switchAudio.isCapturing)
            assertTrue(switchTransport.closedCount >= 1)

            // 2. Genuine ON_STOP background shutdown remains visible with diagnostic
            val bgAudio = FakeAudioTransport()
            val bgTransport = FakeLiveTransport()
            val bgEngine = LiveRoleConversationEngine(
                audioTransport = bgAudio,
                connector = LiveSessionConnector { _, _, _ -> bgTransport },
                parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            )
            assertTrue(bgEngine.startSession(req, isConsentGranted = { true }).isSuccess)
            bgEngine.onLifecycleStop()
            assertEquals(LiveConnectionPhase.PAUSED, bgEngine.state.value.phase)
            assertEquals(LiveFailureCategory.LIFECYCLE_SHUTDOWN, bgEngine.state.value.failureCategory)
            assertEquals("LIFECYCLE_ON_STOP", bgEngine.state.value.diagnosticCode)
            assertNotNull("Genuine ON_STOP must remain visible", bgEngine.state.value.errorMessage)
            assertFalse(bgAudio.isCapturing)
        }
    }

    @Test
    fun gapF_ageEligibilityBlocksIneligibleRolesAtSessionBoundary() {
        runBlocking {
            val engine = LiveRoleConversationEngine(
                audioTransport = FakeAudioTransport(),
                connector = LiveSessionConnector { _, _, _ -> FakeLiveTransport() },
                parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            )
            val debateYoung = engine.startSession(
                request = LiveSessionStartRequest(
                    roleId = AIRoleId.DEBATE_PARTNER,
                    topic = "Books vs movies",
                    learningObjective = "Reasoning",
                    preferredLanguage = "English",
                    ageBand = "7-9",
                    learnerName = "Kabir",
                    learnerId = "kid_young"
                ),
                isConsentGranted = { true }
            )
            assertTrue(debateYoung.isFailure)
            assertFalse(
                AIRoleRegistry.isRoleAvailableForStage(
                    AIRoleId.DEBATE_PARTNER,
                    CurriculumStageConfig.stageForBand("7-9")
                )
            )
        }
    }

    @Test
    fun gapG_manualRestartPreservesRoleMissionContextAndLanguage() {
        runBlocking {
            val seenInstructions = mutableListOf<String>()
            val mission = "Use Beginning, Middle, and End."
            val engine = LiveRoleConversationEngine(
                audioTransport = FakeAudioTransport(),
                connector = LiveSessionConnector { _, instruction, _ ->
                    seenInstructions.add(instruction)
                    FakeLiveTransport()
                },
                parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            )
            val request = LiveSessionStartRequest(
                roleId = AIRoleId.STORYTELLING_COACH,
                topic = "A rainy day",
                learningObjective = "Retell clearly",
                preferredLanguage = "Hinglish",
                missionContext = mission,
                ageBand = "7-9",
                learnerName = "Meera",
                learnerId = "kid_restart"
            )
            assertTrue(engine.startSession(request, isConsentGranted = { true }).isSuccess)
            engine.onLifecycleStop()
            assertEquals(LiveConnectionPhase.PAUSED, engine.state.value.phase)

            // Manual restart cleanly re-opens with identical role, missionContext, and language.
            assertTrue(engine.startSession(request, isConsentGranted = { true }).isSuccess)
            assertEquals(AIRoleId.STORYTELLING_COACH, engine.state.value.roleId)
            assertEquals("Hinglish", engine.state.value.language)
            assertEquals(2, seenInstructions.size)
            assertTrue(seenInstructions[1].contains(mission))
            assertTrue(seenInstructions[1].contains("HINGLISH (NATURAL BILINGUAL HINDI-ENGLISH)"))
            engine.finishSession()
        }
    }

    @Test
    fun gapB_rolePlayTransportLabelHonestBeforeConnecting() {
        val learner = LearnerProfile(id = "kid_lbl", displayName = "Ananya", ageBand = "7-9", preferredLanguage = "English")
        val introSession = AIRoleSessionManager.beginSession(
            roleId = AIRoleId.FRIEND,
            topic = "School break",
            learningObjective = "Turn taking",
            targetSkillDomain = SkillDomainId.S07_CONVERSATION,
            language = "English",
            transportMode = VoiceTransportMode.TURN_BASED_VOICE
        )
        composeRule.setContent {
            MeebaSpeakTheme {
                RolePlaySessionScreen(
                    learner = learner,
                    session = introSession,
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
                    onOpenParentSafety = {}
                )
            }
        }
        composeRule.onNodeWithText("Not connected yet • Turn-Based / Text fallback ready").assertIsDisplayed()
    }

    @Test
    fun gapB_rolePlayTransportLabelHonestDuringTurnBasedSession() {
        val learner = LearnerProfile(id = "kid_lbl", displayName = "Ananya", ageBand = "7-9", preferredLanguage = "English")
        val introSession = AIRoleSessionManager.beginSession(
            roleId = AIRoleId.FRIEND,
            topic = "School break",
            learningObjective = "Turn taking",
            targetSkillDomain = SkillDomainId.S07_CONVERSATION,
            language = "English",
            transportMode = VoiceTransportMode.TURN_BASED_VOICE
        )
        val turnSession = AIRoleSessionManager.applyTurnResult(
            snapshot = introSession,
            requestedPhase = RoleSessionPhase.OPENING_TURN,
            turn = RoleTurnOutput(roleId = AIRoleId.FRIEND, greeting = "Hi!", question = "What did you play today?")
        )
        composeRule.setContent {
            MeebaSpeakTheme {
                RolePlaySessionScreen(
                    learner = learner,
                    session = turnSession,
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
                    liveSessionState = LiveConversationUiState(roleId = AIRoleId.FRIEND, phase = LiveConnectionPhase.IDLE)
                )
            }
        }
        composeRule.onNodeWithText(VoiceTransportMode.TURN_BASED_VOICE.displayLabel).assertIsDisplayed()
    }
}
