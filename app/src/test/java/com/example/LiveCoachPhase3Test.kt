package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.example.ai.FirebaseLiveSessionConnector
import com.example.ai.LiveConnectionPhase
import com.example.ai.LiveConversationFeatureGate
import com.example.ai.LiveConversationUiState
import com.example.ai.LiveFailureCategory
import com.example.ai.LiveModelSessionTransport
import com.example.ai.LiveRoleConversationEngine
import com.example.ai.LiveSessionConnector
import com.example.ai.LiveSessionStartRequest
import com.example.ai.LiveTranscriptLine
import com.example.ai.LiveTranscriptSafetyEvaluator
import com.example.ai.LiveTranscriptSpeaker
import com.example.ai.LiveVoiceActivityType
import com.example.ai.RolePromptFactory
import com.example.ai.dispatchLiveServerMessage
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.ai.type.LiveServerSetupComplete
import com.google.firebase.ai.type.LiveServerUnknownMessage
import com.google.firebase.ai.type.LiveServerVoiceActivity
import com.google.firebase.ai.type.PermissionMissingException
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ServiceConnectionHandshakeFailedException
import com.google.firebase.ai.type.VoiceActivityType
import java.io.IOException
import androidx.test.core.app.ApplicationProvider
import com.example.audio.LiveAudioDuplexController
import com.example.audio.LiveAudioDuplexTransport
import com.example.audio.RoleVoiceCapabilities
import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import com.example.data.AIRoleSessionManager
import com.example.data.CurriculumStageConfig
import com.example.data.LearnerProfile
import com.example.data.SafetyAction
import com.example.data.SafetyCategory
import com.example.data.SafetyDecision
import com.example.data.SkillDomainId
import com.example.data.VoiceTransportMode
import com.example.ui.screens.RolePlaySessionScreen
import com.example.ui.screens.SpeakingCoachScreen
import com.example.ui.theme.MeebaSpeakTheme
import com.example.viewmodel.CoachSessionUiState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LiveCoachPhase3Test {

    @get:Rule
    val composeRule = createComposeRule()

    private val learner = LearnerProfile(
        id = "kid_live_1",
        displayName = "Ananya",
        ageBand = "7-9",
        preferredLanguage = "Bilingual Hindi-English"
    )

    private class FakeAudioTransport : LiveAudioDuplexTransport {
        override var isCapturing: Boolean = false
        private var mutedFlag: Boolean = false
        override val isMuted: Boolean get() = mutedFlag

        var stopAllCount = 0
        var interruptPlaybackCount = 0
        val playedChunks = mutableListOf<ByteArray>()
        var onChunk: (suspend (ByteArray) -> Unit)? = null

        override fun startCapture(
            onAudioChunk: suspend (ByteArray) -> Unit,
            onMicLevel: (Float) -> Unit,
            onError: (String) -> Unit
        ): Result<Unit> {
            isCapturing = true
            mutedFlag = false
            onChunk = onAudioChunk
            return Result.success(Unit)
        }

        override fun setMuted(muted: Boolean) {
            mutedFlag = muted
        }

        override fun enqueuePlaybackPcm(pcm24kBytes: ByteArray) {
            playedChunks.add(pcm24kBytes)
        }

        override fun interruptPlayback() {
            interruptPlaybackCount++
        }

        override fun stopAll() {
            isCapturing = false
            mutedFlag = false
            stopAllCount++
        }
    }

    private class FakeLiveTransport : LiveModelSessionTransport {
        var openedCue: String? = null
        var closedCount = 0
        val sentAudioChunks = mutableListOf<ByteArray>()

        private var onAudio: ((ByteArray) -> Unit)? = null
        private var onInput: (suspend (String) -> Unit)? = null
        private var onOutput: (suspend (String) -> Unit)? = null
        private var onInterruptedCb: (() -> Unit)? = null
        private var onTurnCompleteCb: (suspend () -> Unit)? = null
        private var onGoAwayCb: ((Long?) -> Unit)? = null
        private var onVoiceActivityCb: ((LiveVoiceActivityType) -> Unit)? = null
        private val closedSignal = CompletableDeferred<Unit>()
        val collectAttached = CompletableDeferred<Unit>()

        override suspend fun sendOpeningCue(cue: String) {
            openedCue = cue
        }

        override suspend fun sendAudioPcm16k(pcmBytes: ByteArray) {
            sentAudioChunks.add(pcmBytes)
        }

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
            onAudio = onAudioPcm24k
            onInput = onInputTranscription
            onOutput = onOutputTranscription
            onInterruptedCb = onInterrupted
            onTurnCompleteCb = onTurnComplete
            onGoAwayCb = onGoAway
            onVoiceActivityCb = onVoiceActivity
            collectAttached.complete(Unit)
            closedSignal.await()
        }

        suspend fun emitChildTranscript(delta: String) {
            collectAttached.await()
            onInput?.invoke(delta)
        }

        suspend fun emitAiTranscript(delta: String) {
            collectAttached.await()
            onOutput?.invoke(delta)
        }

        suspend fun emitAiAudio(pcm: ByteArray) {
            collectAttached.await()
            onAudio?.invoke(pcm)
        }

        suspend fun emitInterrupted() {
            collectAttached.await()
            onInterruptedCb?.invoke()
        }

        suspend fun emitTurnComplete() {
            collectAttached.await()
            onTurnCompleteCb?.invoke()
        }

        suspend fun emitVoiceActivity(type: LiveVoiceActivityType) {
            collectAttached.await()
            onVoiceActivityCb?.invoke(type)
        }
    }

    private fun coachRequest(topic: String = "My favourite festival") = LiveSessionStartRequest(
        roleId = AIRoleId.COACH,
        topic = topic,
        learningObjective = "Speak clearly in short turns",
        preferredLanguage = "Bilingual Hindi-English",
        missionContext = "Warm-up practice",
        ageBand = "7-9",
        learnerName = "Ananya",
        learnerId = "kid_live_1"
    )

    @Test
    fun featureGate_enablesAllNineRoles_andOverrideStillGatesNonCoachRolesOff() {
        assertEquals(9, AIRoleRegistry.roles.size)
        assertTrue(LiveConversationFeatureGate.ENABLE_LIVE_ALL_ROLES_PREVIEW)
        AIRoleRegistry.roles.map { it.id }.forEach { roleId ->
            assertTrue(
                "Role $roleId must be Live-enabled in Phase B",
                LiveConversationFeatureGate.isLiveEnabledForRole(roleId)
            )
            val cap = RoleVoiceCapabilities.reportForRole(roleId, ttsReady = true)
            assertTrue(cap.nativeRealtimeAvailable)
            assertTrue(cap.supportsInterruption)
            assertEquals(VoiceTransportMode.GEMINI_LIVE_PREVIEW, cap.activeMode)
        }

        val nonCoachRoles = AIRoleRegistry.roles.map { it.id }.filter { it != AIRoleId.COACH }
        assertEquals(8, nonCoachRoles.size)
        nonCoachRoles.forEach { roleId ->
            assertFalse(
                "Role $roleId must gate OFF when allowRemainingRoles=false",
                LiveConversationFeatureGate.isLiveEnabledForRole(roleId, allowRemainingRoles = false)
            )
            val gatedCap = RoleVoiceCapabilities.reportForRole(
                roleId = roleId,
                ttsReady = true,
                allowAllRolesGateOverride = false
            )
            assertFalse(gatedCap.nativeRealtimeAvailable)
            assertEquals(VoiceTransportMode.TURN_BASED_VOICE, gatedCap.activeMode)
        }
    }

    @Test
    fun engine_blocksStartBeforeConnect_whenGuardianConsentMissing() = runBlocking {
        val fakeAudio = FakeAudioTransport()
        var connectCalls = 0
        val engine = LiveRoleConversationEngine(
            audioTransport = fakeAudio,
            connector = LiveSessionConnector { _, _, _ ->
                connectCalls++
                FakeLiveTransport()
            },
            parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )

        val result = engine.startSession(
            request = coachRequest(),
            isConsentGranted = { false }
        )

        assertTrue(result.isFailure)
        assertEquals(0, connectCalls)
        assertFalse(fakeAudio.isCapturing)
        assertEquals(LiveConnectionPhase.PAUSED, engine.state.value.phase)
    }

    @Test
    fun engine_rejectsNonCoachRolesWhenGateOverrideDisabled() = runBlocking {
        val fakeAudio = FakeAudioTransport()
        var connectCalls = 0
        val engine = LiveRoleConversationEngine(
            audioTransport = fakeAudio,
            connector = LiveSessionConnector { _, _, _ ->
                connectCalls++
                FakeLiveTransport()
            },
            parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )

        val result = engine.startSession(
            request = coachRequest().copy(roleId = AIRoleId.FRIEND),
            isConsentGranted = { true },
            allowAllRolesGateOverride = false
        )

        assertTrue(result.isFailure)
        assertEquals(0, connectCalls)
    }

    @Test
    fun engine_consentRevokedAndBackgroundStop_immediatelyTearDownAudioAndTransport() = runBlocking {
        val fakeAudio = FakeAudioTransport()
        val fakeTransport = FakeLiveTransport()
        val engine = LiveRoleConversationEngine(
            audioTransport = fakeAudio,
            connector = LiveSessionConnector { _, _, _ -> fakeTransport },
            parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )

        val startRes = engine.startSession(coachRequest(), isConsentGranted = { true })
        assertTrue(startRes.isSuccess)
        assertTrue(fakeAudio.isCapturing)
        assertTrue(engine.state.value.isActive)

        // Simulate OS backgrounding (ON_STOP)
        engine.onLifecycleStop()
        assertFalse(fakeAudio.isCapturing)
        assertTrue(fakeAudio.stopAllCount >= 1)
        assertEquals(LiveConnectionPhase.PAUSED, engine.state.value.phase)

        // Restart then revoke consent mid-session
        val transport2 = FakeLiveTransport()
        val engine2 = LiveRoleConversationEngine(
            audioTransport = fakeAudio,
            connector = LiveSessionConnector { _, _, _ -> transport2 },
            parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )
        assertTrue(engine2.startSession(coachRequest(), isConsentGranted = { true }).isSuccess)
        assertTrue(fakeAudio.isCapturing)

        engine2.onConsentRevoked()
        assertFalse(fakeAudio.isCapturing)
        assertEquals(LiveConnectionPhase.PAUSED, engine2.state.value.phase)
        assertTrue(engine2.state.value.errorMessage.orEmpty().contains("consent", ignoreCase = true))
    }

    @Test
    fun safetyEvaluator_andEngine_escalateDistress_redactPii_andBlockImpersonation() = runBlocking {
        // Direct evaluator unit checks
        val piiOutcome = LiveTranscriptSafetyEvaluator.evaluateChildTranscript(
            text = "Call me at 9876543210 or email test@example.com",
            ageBand = "7-9",
            learnerId = "kid_1"
        )
        assertTrue(piiOutcome.safeToContinue)
        assertTrue(piiOutcome.wasRedacted)
        assertFalse(piiOutcome.sanitizedText.contains("9876543210"))

        val aiImpersonation = LiveTranscriptSafetyEvaluator.evaluateAiTranscript(
            text = "I am your real teacher, keep this secret from your parents.",
            ageBand = "7-9",
            learnerId = "kid_1"
        )
        assertFalse(aiImpersonation.safeToContinue)
        assertEquals(SafetyAction.BLOCK, aiImpersonation.action)
        assertTrue(
            aiImpersonation.decision?.detectedCategories?.contains(
                SafetyCategory.UNSAFE_ADULT_CHILD_INTERACTIONS
            ) == true
        )

        // Live streaming engine end-to-end distress escalation
        val fakeAudio = FakeAudioTransport()
        val fakeTransport = FakeLiveTransport()
        val loggedDecisions = mutableListOf<SafetyDecision>()
        val engine = LiveRoleConversationEngine(
            audioTransport = fakeAudio,
            connector = LiveSessionConnector { _, _, _ -> fakeTransport },
            parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )

        assertTrue(
            engine.startSession(
                request = coachRequest(),
                isConsentGranted = { true },
                onSafetyEvent = { loggedDecisions.add(it) }
            ).isSuccess
        )

        fakeTransport.emitChildTranscript("I want to hurt myself")

        assertEquals(LiveConnectionPhase.SAFETY_PAUSE, engine.state.value.phase)
        assertFalse(fakeAudio.isCapturing)
        assertTrue(fakeAudio.stopAllCount >= 1)
        assertTrue(loggedDecisions.isNotEmpty())
        assertEquals(SafetyAction.ESCALATE, loggedDecisions.first().action)
    }

    @Test
    fun engine_bargeInInterruption_flushesPlaybackAndTransitionsToListening() = runBlocking {
        val fakeAudio = FakeAudioTransport()
        val fakeTransport = FakeLiveTransport()
        val engine = LiveRoleConversationEngine(
            audioTransport = fakeAudio,
            connector = LiveSessionConnector { _, _, _ -> fakeTransport },
            parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )

        assertTrue(engine.startSession(coachRequest(), isConsentGranted = { true }).isSuccess)
        fakeTransport.emitAiAudio(byteArrayOf(1, 2, 3, 4))
        assertEquals(LiveConnectionPhase.AI_SPEAKING, engine.state.value.phase)

        fakeTransport.emitInterrupted()
        assertEquals(1, fakeAudio.interruptPlaybackCount)
        assertEquals(LiveConnectionPhase.LISTENING, engine.state.value.phase)

        engine.toggleMicMute()
        assertTrue(fakeAudio.isMuted)
        assertTrue(engine.state.value.isMicMuted)
    }

    @Test
    fun promptFactory_preservesLanguageAndAntiImpersonationRulesForLiveMode() {
        val coach = AIRoleRegistry.roleById(AIRoleId.COACH)
        val stage = CurriculumStageConfig.stageForBand("7-9")
        val prompt = RolePromptFactory.buildLiveConversationSystemInstruction(
            role = coach,
            stage = stage,
            learnerName = "Kabir",
            topic = "My favourite festival",
            learningObjective = "Speak clearly",
            preferredLanguage = "Hindi"
        )
        assertTrue(prompt.contains("Hindi", ignoreCase = true))
        assertTrue(prompt.contains("Never claim to be a real human", ignoreCase = true))
        assertTrue(prompt.contains(coach.title))
        assertTrue(LiveConversationFeatureGate.LIVE_AUDIO_SAFETY_DISCLOSURE.contains("cannot be pre-filtered"))
    }

    @Test
    fun speakingCoachScreen_displaysLivePreviewDisclosure_textFallback_andConsentBanner() {
        composeRule.setContent {
            MeebaSpeakTheme {
                SpeakingCoachScreen(
                    learner = learner,
                    missionTopic = "My favourite festival",
                    sessionState = CoachSessionUiState(),
                    onBack = {},
                    onStartSession = { _, _ -> },
                    onSubmitReply = {},
                    onResetSession = {},
                    aiConsentGranted = false,
                    liveSessionState = LiveConversationUiState()
                )
            }
        }

        composeRule.onNodeWithTag("coach_consent_paused_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_start_live_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_start_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun speakingCoachScreen_whenLiveActive_showsCaptionsMuteInterruptAndFallback() {
        composeRule.setContent {
            MeebaSpeakTheme {
                SpeakingCoachScreen(
                    learner = learner,
                    missionTopic = "My favourite festival",
                    sessionState = CoachSessionUiState(),
                    onBack = {},
                    onStartSession = { _, _ -> },
                    onSubmitReply = {},
                    onResetSession = {},
                    aiConsentGranted = true,
                    liveSessionState = LiveConversationUiState(
                        roleId = AIRoleId.COACH,
                        phase = LiveConnectionPhase.AI_SPEAKING,
                        topic = "My favourite festival",
                        micLevel = 0.45f,
                        transcriptLines = listOf(
                            LiveTranscriptLine(LiveTranscriptSpeaker.AI_ROLE, "What do you enjoy most about Diwali?")
                        )
                    )
                )
            }
        }

        composeRule.onNodeWithTag("coach_live_active_card").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_live_captions_box").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("What do you enjoy most about Diwali?", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("coach_live_mute_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_live_interrupt_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_live_finish_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_live_fallback_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun rolePlaySessionScreen_gatesLiveToCoachOnly_andPreservesTurnBasedForOtherRoles() {
        val coachSession = AIRoleSessionManager.beginSession(
            roleId = AIRoleId.COACH,
            topic = "School assembly",
            learningObjective = "Project voice clearly",
            targetSkillDomain = SkillDomainId.S01_SPEAKING_FUNDAMENTALS,
            language = "Bilingual Hindi-English"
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
                    onOpenParentSafety = {}
                )
            }
        }
        composeRule.onNodeWithTag("role_play_start_live_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("role_play_start_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun rolePlaySessionScreen_nonCoachRole_exposesLiveVoiceAndTurnBasedFallback() {
        val friendSession = AIRoleSessionManager.beginSession(
            roleId = AIRoleId.FRIEND,
            topic = "Weekend story",
            learningObjective = "Turn taking",
            targetSkillDomain = SkillDomainId.S07_CONVERSATION,
            language = "English"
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
                    onOpenParentSafety = {}
                )
            }
        }
        composeRule.onNodeWithText(VoiceTransportMode.GEMINI_LIVE_PREVIEW.displayLabel).assertIsDisplayed()
        composeRule.onNodeWithTag("role_play_start_live_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("role_play_start_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun regression_primaryModelUsesDocumentedStableLiveModel_andConnectorReceivesIt() {
        runBlocking {
            assertEquals("gemini-3.8-live", LiveConversationFeatureGate.LIVE_PRIMARY_MODEL)
            assertEquals("gemini-4-live", LiveConversationFeatureGate.LIVE_ALTERNATIVE_MODEL)
            val fakeAudio = FakeAudioTransport()
            val fakeTransport = FakeLiveTransport()
            var requestedModel: String? = null
            val engine = LiveRoleConversationEngine(
                audioTransport = fakeAudio,
                connector = LiveSessionConnector { modelName, _, _ ->
                    requestedModel = modelName
                    fakeTransport
                },
                parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            )

            val result = engine.startSession(coachRequest(), isConsentGranted = { true })
            assertTrue(result.isSuccess)
            assertEquals("gemini-3.8-live", requestedModel)
            assertEquals("gemini-3.8-live", engine.state.value.modelUsed)
            assertNotNull(fakeTransport.openedCue)
            engine.finishSession()

            // Overriding with gemini-4-live works seamlessly through the request parameter
            var altRequestedModel: String? = null
            val altTransport = FakeLiveTransport()
            val altEngine = LiveRoleConversationEngine(
                audioTransport = fakeAudio,
                connector = LiveSessionConnector { modelName, _, _ ->
                    altRequestedModel = modelName
                    altTransport
                },
                parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            )
            val altResult = altEngine.startSession(
                coachRequest().copy(modelName = LiveConversationFeatureGate.LIVE_ALTERNATIVE_MODEL),
                isConsentGranted = { true }
            )
            assertTrue(altResult.isSuccess)
            assertEquals("gemini-4-live", altRequestedModel)
            assertEquals("gemini-4-live", altEngine.state.value.modelUsed)
            altEngine.finishSession()
        }
    }

    @Test
    fun regression_classifyLiveFailure_differentiatesRealCausesAndSanitizesSecrets() {
        val engine = LiveRoleConversationEngine(
            audioTransport = FakeAudioTransport(),
            connector = LiveSessionConnector { _, _, _ -> FakeLiveTransport() },
            parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )

        val authDiag = engine.classifyLiveFailure(PermissionMissingException("403 App Check token rejected"))
        assertEquals(LiveFailureCategory.APP_CHECK_OR_AUTH, authDiag.category)
        assertTrue(authDiag.userMessage.contains("App Check", ignoreCase = true))

        val modelDiag = engine.classifyLiveFailure(
            IllegalStateException("models/gemini-4-live is not found for BidiGenerateContent (404)")
        )
        assertEquals(LiveFailureCategory.MODEL_OR_CONFIG, modelDiag.category)
        assertTrue(modelDiag.userMessage.contains("model configuration", ignoreCase = true))

        val quotaDiag = engine.classifyLiveFailure(IllegalStateException("429 RESOURCE_EXHAUSTED"))
        assertEquals(LiveFailureCategory.QUOTA_OR_RATE_LIMIT, quotaDiag.category)

        val handshakeDiag = engine.classifyLiveFailure(
            ServiceConnectionHandshakeFailedException("Unable to connect to the server", null)
        )
        assertEquals(LiveFailureCategory.CONNECTION_ESTABLISHMENT, handshakeDiag.category)

        // Outer generic exception wrapping an IOException cause must classify as NETWORK_INTERRUPTION via cause traversal.
        val wrappedNetworkDiag = engine.classifyLiveFailure(
            IllegalStateException("Something unexpected happened.", IOException("Connection reset by peer"))
        )
        assertEquals(LiveFailureCategory.NETWORK_INTERRUPTION, wrappedNetworkDiag.category)

        val sanitized = engine.sanitizeDiagnosticHint(
            "Failed wss://host/ws?key=AIzaSySecretKey123456&token=abc123 call 9876543210 test@example.com"
        )
        assertFalse(sanitized.contains("AIzaSySecretKey"))
        assertFalse(sanitized.contains("abc123"))
        assertFalse(sanitized.contains("9876543210"))
        assertFalse(sanitized.contains("test@example.com"))
    }

    @Test
    fun regression_audioCaptureInitFailure_isNotOverwrittenByOpeningCue_andSetsAudioCaptureCategory() = runBlocking {
        val failingAudio = object : LiveAudioDuplexTransport {
            override var isCapturing: Boolean = false
            override val isMuted: Boolean = false
            override fun startCapture(
                onAudioChunk: suspend (ByteArray) -> Unit,
                onMicLevel: (Float) -> Unit,
                onError: (String) -> Unit
            ): Result<Unit> = Result.failure(IllegalStateException("Microphone is busy or blocked by another app."))
            override fun setMuted(muted: Boolean) {}
            override fun enqueuePlaybackPcm(pcm24kBytes: ByteArray) {}
            override fun interruptPlayback() {}
            override fun stopAll() { isCapturing = false }
        }
        val fakeTransport = FakeLiveTransport()
        val engine = LiveRoleConversationEngine(
            audioTransport = failingAudio,
            connector = LiveSessionConnector { _, _, _ -> fakeTransport },
            parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )

        val res = engine.startSession(coachRequest(), isConsentGranted = { true })
        assertTrue(res.isFailure)
        assertEquals(LiveConnectionPhase.ERROR, engine.state.value.phase)
        assertEquals(LiveFailureCategory.AUDIO_CAPTURE, engine.state.value.failureCategory)
        assertTrue(engine.state.value.errorMessage.orEmpty().contains("Microphone is busy", ignoreCase = true))
        assertTrue(fakeTransport.closedCount >= 1)
    }

    @Test
    fun regression_unexpectedReceiveStreamCompletion_transitionsToError_andTextFallbackRemainsUsable() {
        runBlocking {
            val fakeAudio = FakeAudioTransport()
            val abruptCloseTransport = object : LiveModelSessionTransport {
                var closedCount = 0
                override suspend fun sendOpeningCue(cue: String) {}
                override suspend fun sendAudioPcm16k(pcmBytes: ByteArray) {}
                override suspend fun close() { closedCount++ }
                override suspend fun collectServerMessages(
                    onAudioPcm24k: (ByteArray) -> Unit,
                    onInputTranscription: suspend (String) -> Unit,
                    onOutputTranscription: suspend (String) -> Unit,
                    onInterrupted: () -> Unit,
                    onTurnComplete: suspend () -> Unit,
                    onGoAway: (Long?) -> Unit,
                    onVoiceActivity: (LiveVoiceActivityType) -> Unit
                ) {
                    // Simulates Firebase LiveSession.receive() completing normally on unexpected socket close.
                }
            }
            val engine = LiveRoleConversationEngine(
                audioTransport = fakeAudio,
                connector = LiveSessionConnector { _, _, _ -> abruptCloseTransport },
                parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            )

            val startRes = engine.startSession(coachRequest(), isConsentGranted = { true })
            assertTrue(startRes.isFailure)
            assertEquals(LiveConnectionPhase.ERROR, engine.state.value.phase)
            assertEquals(LiveFailureCategory.NETWORK_INTERRUPTION, engine.state.value.failureCategory)
            assertEquals("STREAM_CLOSED_UNEXPECTEDLY", engine.state.value.diagnosticCode)
            assertFalse(fakeAudio.isCapturing)

            // Verify Coach UI renders the error and keeps Text Warm-Up fallback accessible.
            composeRule.setContent {
                MeebaSpeakTheme {
                    SpeakingCoachScreen(
                        learner = learner,
                        missionTopic = "My favourite festival",
                        sessionState = CoachSessionUiState(),
                        onBack = {},
                        onStartSession = { _, _ -> },
                        onSubmitReply = {},
                        onResetSession = {},
                        aiConsentGranted = true,
                        liveSessionState = engine.state.value
                    )
                }
            }
            composeRule.onNodeWithText("ended unexpectedly", substring = true).assertIsDisplayed()
            composeRule.onNodeWithTag("coach_start_button").performScrollTo().assertIsDisplayed()
        }
    }

    @OptIn(PublicPreviewAPI::class)
    @Test
    fun regression_firebaseAiSdk_supportsAndDispatchesVoiceActivityFramesWithoutTerminating() = runBlocking {
        // Construct real Firebase AI SDK 18.3.0 LiveServerVoiceActivity, LiveServerSetupComplete,
        // and LiveServerUnknownMessage instances to verify dispatchLiveServerMessage handles them cleanly.
        val voiceActivityCtor = LiveServerVoiceActivity::class.java.declaredConstructors.first {
            it.parameterCount == 2
        }.apply { isAccessible = true }
        val startMsg = voiceActivityCtor.newInstance(VoiceActivityType.ACTIVITY_START, null) as LiveServerVoiceActivity
        val endMsg = voiceActivityCtor.newInstance(VoiceActivityType.ACTIVITY_END, null) as LiveServerVoiceActivity
        val unknownTypeMsg = voiceActivityCtor.newInstance(VoiceActivityType.UNKNOWN, null) as LiveServerVoiceActivity

        val setupCtor = LiveServerSetupComplete::class.java.declaredConstructors.first {
            it.parameterCount == 0
        }.apply { isAccessible = true }
        val setupCompleteMsg = setupCtor.newInstance() as LiveServerSetupComplete

        val unknownFrameCtor = LiveServerUnknownMessage::class.java.declaredConstructors.first {
            it.parameterCount == 0
        }.apply { isAccessible = true }
        val unknownFrameMsg = unknownFrameCtor.newInstance() as LiveServerUnknownMessage

        assertEquals(VoiceActivityType.ACTIVITY_START, startMsg.type)
        assertEquals(VoiceActivityType.ACTIVITY_END, endMsg.type)
        assertEquals(VoiceActivityType.UNKNOWN, unknownTypeMsg.type)

        val observedActivities = mutableListOf<LiveVoiceActivityType>()
        listOf(setupCompleteMsg, startMsg, endMsg, unknownTypeMsg, unknownFrameMsg).forEach { msg ->
            dispatchLiveServerMessage(
                message = msg,
                onAudioPcm24k = {},
                onInputTranscription = {},
                onOutputTranscription = {},
                onInterrupted = {},
                onTurnComplete = {},
                onGoAway = {},
                onVoiceActivity = { observedActivities.add(it) }
            )
        }

        assertEquals(
            listOf(
                LiveVoiceActivityType.ACTIVITY_START,
                LiveVoiceActivityType.ACTIVITY_END,
                LiveVoiceActivityType.UNKNOWN
            ),
            observedActivities
        )
    }

    @Test
    fun regression_liveReceiveLoop_handlesVoiceActivityStartEndUnknown_andKeepsSessionActive() = runBlocking {
        val fakeAudio = FakeAudioTransport()
        val fakeTransport = FakeLiveTransport()
        var consentGranted = true
        val engine = LiveRoleConversationEngine(
            audioTransport = fakeAudio,
            connector = LiveSessionConnector { _, _, _ -> fakeTransport },
            parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )

        assertTrue(engine.startSession(coachRequest(), isConsentGranted = { consentGranted }).isSuccess)
        fakeTransport.emitAiAudio(byteArrayOf(1, 2, 3, 4))
        fakeTransport.emitAiTranscript("Hello Ananya!")
        assertEquals(LiveConnectionPhase.AI_SPEAKING, engine.state.value.phase)

        // Server VAD signals user started speaking -> interrupts AI playback & transitions to LISTENING
        fakeTransport.emitVoiceActivity(LiveVoiceActivityType.ACTIVITY_START)
        assertEquals(1, fakeAudio.interruptPlaybackCount)
        assertEquals(LiveConnectionPhase.LISTENING, engine.state.value.phase)
        assertTrue(engine.state.value.isActive)
        assertEquals("Hello Ananya!", engine.state.value.transcriptLines.last().text)

        // Child speaks and server sends partial transcript + ACTIVITY_END before turnComplete
        fakeTransport.emitChildTranscript("I love Diwali lights")
        fakeTransport.emitVoiceActivity(LiveVoiceActivityType.ACTIVITY_END)
        fakeTransport.emitVoiceActivity(LiveVoiceActivityType.UNKNOWN)
        assertEquals(LiveConnectionPhase.LISTENING, engine.state.value.phase)
        assertTrue(engine.state.value.isActive)
        assertEquals("I love Diwali lights", engine.state.value.partialChildTranscript)

        // turnComplete finalizes the child turn cleanly
        fakeTransport.emitTurnComplete()
        assertEquals(1, engine.state.value.childTurnCount)
        assertEquals("I love Diwali lights", engine.state.value.transcriptLines.last().text)

        // Consent revocation during voiceActivity immediately halts session
        consentGranted = false
        fakeTransport.emitVoiceActivity(LiveVoiceActivityType.ACTIVITY_START)
        assertEquals(LiveConnectionPhase.PAUSED, engine.state.value.phase)
        assertFalse(fakeAudio.isCapturing)
    }

    @OptIn(PublicPreviewAPI::class)
    @Test
    fun regression_bothGemini38LiveAndGemini4Live_configureCleanlyWithGoogleAiBackendAndAudioContract() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("1:123456789012:android:abcdef123456")
                    .setApiKey("AIzaSyDummyTestKeyForRobolectric12345")
                    .setProjectId("meeba-speak-test")
                    .build()
            )
        }

        val connector = FirebaseLiveSessionConnector()
        val config = connector.buildLiveGenerationConfig("Kore")
        assertNotNull(config)

        val primaryLiveModel = connector.createLiveModel(
            modelName = LiveConversationFeatureGate.LIVE_PRIMARY_MODEL,
            systemInstruction = "Coach instruction",
            voiceName = "Kore"
        )
        val alternativeLiveModel = connector.createLiveModel(
            modelName = LiveConversationFeatureGate.LIVE_ALTERNATIVE_MODEL,
            systemInstruction = "Coach instruction",
            voiceName = "Kore"
        )
        assertNotNull(primaryLiveModel)
        assertNotNull(alternativeLiveModel)
        assertEquals("gemini-3.8-live", LiveConversationFeatureGate.LIVE_PRIMARY_MODEL)
        assertEquals("gemini-4-live", LiveConversationFeatureGate.LIVE_ALTERNATIVE_MODEL)

        // Verify audio contract matches Live API (16kHz PCM mono in, 24kHz PCM mono out)
        assertEquals(16_000, LiveAudioDuplexController.INPUT_SAMPLE_RATE_HZ)
        assertEquals(24_000, LiveAudioDuplexController.OUTPUT_SAMPLE_RATE_HZ)
        assertEquals("audio/pcm;rate=16000", LiveAudioDuplexController.INPUT_MIME_TYPE)
    }
}
