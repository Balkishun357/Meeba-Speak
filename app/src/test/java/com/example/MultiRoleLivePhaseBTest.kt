package com.example

import com.example.ai.LiveConnectionPhase
import com.example.ai.LiveConversationFeatureGate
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
import com.example.data.EvidenceContextType
import com.example.data.LearnerProfile
import com.example.data.RoleFeedbackSummary
import com.example.data.RoleSessionPhase
import com.example.data.RoleTurnOutput
import com.example.data.SkillDomainId
import com.example.data.VoiceTransportMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * Phase B unit test suite verifying shared Gemini Live engine extension across all 9 AI roles.
 *
 * NOTE: These tests use mocked audio/model transports and do NOT replace physical-device QA
 * against the live Gemini endpoint.
 */
class MultiRoleLivePhaseBTest {

    private class FakeAudioTransport : LiveAudioDuplexTransport {
        override var isCapturing: Boolean = false
        private var mutedFlag: Boolean = false
        override val isMuted: Boolean get() = mutedFlag

        var stopAllCount = 0
        var interruptPlaybackCount = 0
        val playedChunks = mutableListOf<ByteArray>()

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

        private var onAudio: ((ByteArray) -> Unit)? = null
        private var onInput: (suspend (String) -> Unit)? = null
        private var onOutput: (suspend (String) -> Unit)? = null
        private var onInterruptedCb: (() -> Unit)? = null
        private var onTurnCompleteCb: (suspend () -> Unit)? = null
        private val closedSignal = CompletableDeferred<Unit>()
        val collectAttached = CompletableDeferred<Unit>()

        override suspend fun sendOpeningCue(cue: String) {
            openedCue = cue
        }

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
            onAudio = onAudioPcm24k
            onInput = onInputTranscription
            onOutput = onOutputTranscription
            onInterruptedCb = onInterrupted
            onTurnCompleteCb = onTurnComplete
            collectAttached.complete(Unit)
            closedSignal.await()
        }

        suspend fun emitAiAudio(pcm: ByteArray) {
            collectAttached.await()
            onAudio?.invoke(pcm)
        }

        suspend fun emitAiTranscript(delta: String) {
            collectAttached.await()
            onOutput?.invoke(delta)
        }

        suspend fun emitInterrupted() {
            collectAttached.await()
            onInterruptedCb?.invoke()
        }

        suspend fun emitTurnComplete() {
            collectAttached.await()
            onTurnCompleteCb?.invoke()
        }
    }

    private fun eligibleAgeBandFor(roleId: AIRoleId): String = when (roleId) {
        AIRoleId.PAPA_LISTENER, AIRoleId.MUMMY_QUESTIONER -> "7-9"
        AIRoleId.DEBATE_PARTNER -> "11-14"
        else -> "10-12"
    }

    private fun requestFor(
        roleId: AIRoleId,
        ageBand: String = eligibleAgeBandFor(roleId),
        language: String = "English",
        topic: String = AIRoleRegistry.roleById(roleId).starterTopics.first()
    ) = LiveSessionStartRequest(
        roleId = roleId,
        topic = topic,
        learningObjective = AIRoleRegistry.roleById(roleId).learningObjective,
        preferredLanguage = language,
        missionContext = "Phase B practice",
        ageBand = ageBand,
        learnerName = "Aarav",
        learnerId = "kid_phase_b"
    )

    @Test
    fun allNineRoles_reportLivePreviewCapability_whileLegacyDefaultReportStaysTurnBased() {
        assertEquals(9, AIRoleId.entries.size)
        AIRoleId.entries.forEach { roleId ->
            assertTrue(
                "Expected Live enabled for $roleId",
                LiveConversationFeatureGate.isLiveEnabledForRole(roleId)
            )
            val report = RoleVoiceCapabilities.reportForRole(roleId, ttsReady = true)
            assertTrue(report.nativeRealtimeAvailable)
            assertTrue(report.supportsInterruption)
            assertEquals(VoiceTransportMode.GEMINI_LIVE_PREVIEW, report.activeMode)
            assertFalse(
                "Label must not claim Coach-only once all 9 roles are enabled",
                report.modeDisplayLabel.contains("Coach only", ignoreCase = true)
            )
            assertTrue(
                "Label must honestly reflect pending device verification",
                report.modeDisplayLabel.contains("pending device verification", ignoreCase = true)
            )
        }
        val legacyFallback = RoleVoiceCapabilities.currentReport(ttsReady = true)
        assertFalse(legacyFallback.nativeRealtimeAvailable)
        assertEquals(VoiceTransportMode.TURN_BASED_VOICE, legacyFallback.activeMode)
    }

    @Test
    fun allNineRoles_startAndTeardownViaSharedLiveEngine_withDistinctPromptsAndGuards() {
        runBlocking {
            val capturedInstructions = mutableMapOf<AIRoleId, String>()
            val capturedVoices = mutableMapOf<AIRoleId, String>()

            AIRoleId.entries.forEach { roleId ->
                val audio = FakeAudioTransport()
                val transport = FakeLiveTransport()
                val engine = LiveRoleConversationEngine(
                    audioTransport = audio,
                    connector = LiveSessionConnector { model, instruction, voice ->
                        assertEquals(LiveConversationFeatureGate.LIVE_PRIMARY_MODEL, model)
                        capturedInstructions[roleId] = instruction
                        capturedVoices[roleId] = voice
                        transport
                    },
                    parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
                )

                val result = engine.startSession(
                    request = requestFor(roleId),
                    isConsentGranted = { true }
                )
                assertTrue("startSession failed for $roleId: ${result.exceptionOrNull()}", result.isSuccess)
                assertEquals(roleId, engine.state.value.roleId)
                assertTrue(engine.state.value.isActive)
                assertTrue(audio.isCapturing)

                val instruction = capturedInstructions.getValue(roleId)
                val roleDef = AIRoleRegistry.roleById(roleId)
                val guard = RolePromptFactory.roleSpecificGuard(roleId)
                assertTrue("Missing title for $roleId", instruction.contains(roleDef.title))
                assertTrue("Missing simulation label for $roleId", instruction.contains(roleId.simulationLabel))
                assertTrue("Missing roleSpecificGuard for $roleId", instruction.contains(guard))
                assertTrue("Missing opening cue for $roleId", transport.openedCue.orEmpty().contains(roleDef.title))

                engine.finishSession()
                assertEquals(LiveConnectionPhase.ENDED, engine.state.value.phase)
                assertFalse(audio.isCapturing)
                assertTrue(transport.closedCount >= 1)
                assertTrue(audio.stopAllCount >= 1)
            }

            // Confirm instructions are genuinely role-specific rather than collapsed into a generic prompt.
            assertEquals(9, capturedInstructions.values.toSet().size)
            assertTrue(capturedVoices.size == 9)
        }
    }

    @Test
    fun ageEligibility_strictlyEnforcedAcrossAllFourStages_noExpansion() {
        runBlocking {
            val matrix = listOf(
                Triple(AIRoleId.TEACHER, "4-6", false),
                Triple(AIRoleId.INTERVIEWER, "4-6", false),
                Triple(AIRoleId.AUDIENCE, "4-6", false),
                Triple(AIRoleId.DEBATE_PARTNER, "4-6", false),
                Triple(AIRoleId.DEBATE_PARTNER, "7-9", false),
                Triple(AIRoleId.DEBATE_PARTNER, "11-14", true),
                Triple(AIRoleId.DEBATE_PARTNER, "15-18", true),
                Triple(AIRoleId.PAPA_LISTENER, "15-18", false),
                Triple(AIRoleId.MUMMY_QUESTIONER, "15-18", false),
                Triple(AIRoleId.PAPA_LISTENER, "4-6", true),
                Triple(AIRoleId.MUMMY_QUESTIONER, "7-9", true),
                Triple(AIRoleId.COACH, "4-6", true),
                Triple(AIRoleId.FRIEND, "15-18", true),
                Triple(AIRoleId.STORYTELLING_COACH, "4-6", true)
            )
            matrix.forEach { (roleId, ageBand, shouldAllow) ->
                var connected = false
                val audio = FakeAudioTransport()
                val engine = LiveRoleConversationEngine(
                    audioTransport = audio,
                    connector = LiveSessionConnector { _, _, _ ->
                        connected = true
                        FakeLiveTransport()
                    },
                    parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
                )
                val res = engine.startSession(
                    request = requestFor(roleId, ageBand = ageBand),
                    isConsentGranted = { true }
                )
                assertEquals(
                    "Role=$roleId ageBand=$ageBand expectedAllow=$shouldAllow",
                    shouldAllow,
                    res.isSuccess
                )
                assertEquals(shouldAllow, connected)
                if (shouldAllow) engine.finishSession()
            }

            // Confirm RISING_SPEAKERS (11-14) exposes all 9 roles.
            assertEquals(
                9,
                AIRoleRegistry.rolesForStage(CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS).size
            )
        }
    }

    @Test
    fun languageSelection_enforcesEnglishHindiHinglishLocksAcrossNonCoachRoles() {
        runBlocking {
            val languages = listOf(
                "English" to "ENGLISH ONLY (STRICT LOCK)",
                "Hindi" to "HINDI ONLY (NATURAL CONVERSATIONAL HINDI)",
                "Hinglish" to "HINGLISH (NATURAL BILINGUAL HINDI-ENGLISH)"
            )
            val sampleRoles = listOf(
                AIRoleId.PAPA_LISTENER,
                AIRoleId.MUMMY_QUESTIONER,
                AIRoleId.FRIEND,
                AIRoleId.TEACHER,
                AIRoleId.INTERVIEWER,
                AIRoleId.AUDIENCE,
                AIRoleId.DEBATE_PARTNER,
                AIRoleId.STORYTELLING_COACH
            )
            sampleRoles.forEach { roleId ->
                languages.forEach { (lang, expectedMarker) ->
                    var sysPrompt = ""
                    val transport = FakeLiveTransport()
                    val engine = LiveRoleConversationEngine(
                        audioTransport = FakeAudioTransport(),
                        connector = LiveSessionConnector { _, instruction, _ ->
                            sysPrompt = instruction
                            transport
                        },
                        parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
                    )
                    val res = engine.startSession(
                        request = requestFor(roleId, language = lang),
                        isConsentGranted = { true }
                    )
                    assertTrue("Failed for $roleId / $lang", res.isSuccess)
                    assertTrue("Missing $expectedMarker for $roleId / $lang", sysPrompt.contains(expectedMarker))
                    if (lang == "English") {
                        assertFalse(
                            "English lock violated by Hindi hint in $roleId",
                            sysPrompt.contains("gentle Hindi-English mixing welcomed", ignoreCase = true)
                        )
                        assertFalse(
                            "English lock violated by / pehle, phir in $roleId",
                            sysPrompt.contains("pehle, phir, kyunki", ignoreCase = true)
                        )
                    }
                    assertEquals(lang, engine.state.value.language)
                    engine.finishSession()
                }
            }
        }
    }

    @Test
    fun interruptionAndBargeIn_andLifecycleStop_workAcrossNonCoachRoles() {
        runBlocking {
            listOf(
                AIRoleId.PAPA_LISTENER,
                AIRoleId.TEACHER,
                AIRoleId.DEBATE_PARTNER,
                AIRoleId.STORYTELLING_COACH
            ).forEach { roleId ->
                val audio = FakeAudioTransport()
                val transport = FakeLiveTransport()
                val engine = LiveRoleConversationEngine(
                    audioTransport = audio,
                    connector = LiveSessionConnector { _, _, _ -> transport },
                    parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
                )
                assertTrue(engine.startSession(requestFor(roleId), isConsentGranted = { true }).isSuccess)

                transport.emitAiAudio(byteArrayOf(1, 2, 3, 4))
                assertEquals(LiveConnectionPhase.AI_SPEAKING, engine.state.value.phase)
                transport.emitInterrupted()
                assertTrue("Expected interruptPlayback for $roleId", audio.interruptPlaybackCount >= 1)
                assertEquals(LiveConnectionPhase.LISTENING, engine.state.value.phase)

                transport.emitAiTranscript("Tell me one example.")
                transport.emitTurnComplete()
                assertEquals(LiveConnectionPhase.LISTENING, engine.state.value.phase)

                engine.interruptAiAndListen()
                assertTrue(audio.interruptPlaybackCount >= 2)

                engine.onLifecycleStop()
                assertEquals(LiveConnectionPhase.PAUSED, engine.state.value.phase)
                assertFalse(audio.isCapturing)
                assertTrue(transport.closedCount >= 1)
            }
        }
    }

    @Test
    fun consentMissing_blocksBeforeConnect_andRevocationTearsDownAllNineRoles() {
        runBlocking {
            AIRoleId.entries.forEach { roleId ->
                var connectCalls = 0
                val blockedEngine = LiveRoleConversationEngine(
                    audioTransport = FakeAudioTransport(),
                    connector = LiveSessionConnector { _, _, _ ->
                        connectCalls++
                        FakeLiveTransport()
                    },
                    parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
                )
                val blocked = blockedEngine.startSession(requestFor(roleId), isConsentGranted = { false })
                assertTrue("Consent missing must fail for $roleId", blocked.isFailure)
                assertEquals(0, connectCalls)

                var consentGranted = true
                val audio = FakeAudioTransport()
                val transport = FakeLiveTransport()
                val activeEngine = LiveRoleConversationEngine(
                    audioTransport = audio,
                    connector = LiveSessionConnector { _, _, _ -> transport },
                    parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
                )
                assertTrue(activeEngine.startSession(requestFor(roleId), isConsentGranted = { consentGranted }).isSuccess)

                consentGranted = false
                activeEngine.onConsentRevoked()
                assertEquals(LiveConnectionPhase.PAUSED, activeEngine.state.value.phase)
                assertFalse(audio.isCapturing)
                assertTrue(transport.closedCount >= 1)
                assertTrue(audio.stopAllCount >= 1)
            }
        }
    }

    @Test
    fun networkFailure_stopsAudioAndPreservesTurnBasedFallback_andReconnectKeepsRoleTopicLanguage() {
        runBlocking {
            val failAudio = FakeAudioTransport()
            val failEngine = LiveRoleConversationEngine(
                audioTransport = failAudio,
                connector = LiveSessionConnector { _, _, _ -> throw IOException("network unreachable") },
                parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            )
            val failRes = failEngine.startSession(
                request = requestFor(AIRoleId.AUDIENCE, language = "Hindi", topic = "Clean water"),
                isConsentGranted = { true }
            )
            assertTrue(failRes.isFailure)
            assertEquals(LiveConnectionPhase.ERROR, failEngine.state.value.phase)
            assertEquals(LiveFailureCategory.NETWORK_INTERRUPTION, failEngine.state.value.failureCategory)
            assertFalse(failAudio.isCapturing)

            // Reconnect cleanly into the same role, topic, and language (no fallback drift).
            val retryAudio = FakeAudioTransport()
            val retryTransport = FakeLiveTransport()
            val retryEngine = LiveRoleConversationEngine(
                audioTransport = retryAudio,
                connector = LiveSessionConnector { _, _, _ -> retryTransport },
                parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            )
            val retryRes = retryEngine.startSession(
                request = requestFor(AIRoleId.AUDIENCE, language = "Hindi", topic = "Clean water"),
                isConsentGranted = { true }
            )
            assertTrue(retryRes.isSuccess)
            assertEquals(AIRoleId.AUDIENCE, retryEngine.state.value.roleId)
            assertEquals("Clean water", retryEngine.state.value.topic)
            assertEquals("Hindi", retryEngine.state.value.language)
            retryEngine.finishSession()
        }
    }

    @Test
    fun liveRoleSummary_staysSeparateFromIndependentSpeakingStudioMastery() {
        val learner = LearnerProfile(id = "kid_sep_1", displayName = "Meera", ageBand = "11-14")
        AIRoleId.entries.forEach { roleId ->
            val started = AIRoleSessionManager.beginSession(
                roleId = roleId,
                topic = "Practice topic",
                learningObjective = "Clear ideas",
                targetSkillDomain = SkillDomainId.S01_SPEAKING_FUNDAMENTALS,
                language = "English",
                transportMode = VoiceTransportMode.GEMINI_LIVE_PREVIEW
            )
            assertNotEquals(EvidenceContextType.FORMAL_STUDIO_ASSESSMENT, started.evidenceContextType)
            val finished = AIRoleSessionManager.applyTurnResult(
                snapshot = started,
                requestedPhase = RoleSessionPhase.REFLECTION_FEEDBACK,
                turn = RoleTurnOutput(
                    roleId = roleId,
                    feedback = RoleFeedbackSummary(
                        whatWentWell = "Shared a clear idea.",
                        nextPractice = "Add one example next time.",
                        encouragement = "Great effort speaking out loud.",
                        evidenceSufficient = true
                    ),
                    modelUsed = "${LiveConversationFeatureGate.LIVE_PRIMARY_MODEL}+gemini-4-hydrogen"
                ),
                childReplySubmitted = "I enjoy reading stories about nature."
            )
            val payload = AIRoleSessionManager.toPersistableSummary(learner, finished)
            assertEquals(roleId, AIRoleRegistry.decodeRoleFromCoachSession(
                com.example.data.CoachSession(
                    topic = payload.encodedTopic,
                    modelUsed = payload.encodedModelUsed
                )
            ))
            assertTrue(payload.encodedModelUsed.startsWith("role:${roleId.code}|"))
            assertTrue(payload.encodedModelUsed.length <= 100)
        }
    }
}
