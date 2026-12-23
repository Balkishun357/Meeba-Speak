package com.example

import com.example.ai.LiveConnectionPhase
import com.example.ai.LiveModelSessionTransport
import com.example.ai.LiveRoleConversationEngine
import com.example.ai.LiveSessionConnector
import com.example.ai.LiveSessionStartRequest
import com.example.ai.LiveTranscriptSpeaker
import com.example.ai.LiveVoiceActivityType
import com.example.ai.RolePromptFactory
import com.example.ai.RolePromptFactory.LiveLanguageMode
import com.example.ai.dispatchLiveServerMessage
import com.example.audio.LiveAudioDuplexTransport
import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import com.example.data.CurriculumStageConfig
import com.example.data.SafetyAction
import com.example.data.SafetyDecision
import com.google.firebase.ai.type.LiveSessionResumptionUpdate
import com.google.firebase.ai.type.PublicPreviewAPI
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Deterministic unit/Robolectric tests for Gemini Live language-consistency logic,
 * prompt construction, state locking, reconnection/restart preservation, and safety regressions.
 *
 * NOTE: Uses mocked Live transports and does NOT prove actual remote Gemini Live language output;
 * physical-device validation against the real Gemini Live API is still required.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LiveLanguageConsistencyTest {

    private class NoOpAudioTransport : LiveAudioDuplexTransport {
        override var isCapturing: Boolean = false
        private var mutedFlag: Boolean = false
        override val isMuted: Boolean get() = mutedFlag
        var stopAllCount = 0
        var interruptCount = 0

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

        override fun interruptPlayback() {
            interruptCount++
        }

        override fun stopAll() {
            isCapturing = false
            mutedFlag = false
            stopAllCount++
        }
    }

    private class ScriptedLiveTransport : LiveModelSessionTransport {
        var openingCue: String? = null
        var closedCount = 0

        private var onAudio: ((ByteArray) -> Unit)? = null
        private var onInput: (suspend (String) -> Unit)? = null
        private var onOutput: (suspend (String) -> Unit)? = null
        private var onInterruptedCb: (() -> Unit)? = null
        private var onTurnCompleteCb: (suspend () -> Unit)? = null
        private val closedSignal = CompletableDeferred<Unit>()
        val attached = CompletableDeferred<Unit>()

        override suspend fun sendOpeningCue(cue: String) {
            openingCue = cue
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
            attached.complete(Unit)
            closedSignal.await()
        }

        suspend fun playMockedTurn(aiText: String, childText: String) {
            attached.await()
            onAudio?.invoke(byteArrayOf(1, 2))
            onOutput?.invoke(aiText)
            onTurnCompleteCb?.invoke()
            onInput?.invoke(childText)
            onTurnCompleteCb?.invoke()
        }

        suspend fun emitChild(text: String) {
            attached.await()
            onInput?.invoke(text)
        }

        suspend fun emitAi(text: String) {
            attached.await()
            onAudio?.invoke(byteArrayOf(1, 2))
            onOutput?.invoke(text)
        }

        suspend fun emitInterrupted() {
            attached.await()
            onInterruptedCb?.invoke()
        }
    }

    private fun coachRequest(language: String, ageBand: String = "7-9") = LiveSessionStartRequest(
        roleId = AIRoleId.COACH,
        topic = "My school day",
        learningObjective = "Explain one interesting part of school clearly",
        preferredLanguage = language,
        missionContext = "Daily warm-up",
        ageBand = ageBand,
        learnerName = "Aarav",
        learnerId = "kid_lang_1"
    )

    @Test
    fun languageModeResolver_mapsPreferredLanguagesAuthoritatively() {
        assertEquals(LiveLanguageMode.ENGLISH, RolePromptFactory.resolveLiveLanguageMode("English"))
        assertEquals(LiveLanguageMode.ENGLISH, RolePromptFactory.resolveLiveLanguageMode("  english "))
        assertEquals(LiveLanguageMode.HINDI, RolePromptFactory.resolveLiveLanguageMode("Hindi"))
        assertEquals(LiveLanguageMode.HINDI, RolePromptFactory.resolveLiveLanguageMode("HINDI"))
        assertEquals(LiveLanguageMode.HINGLISH, RolePromptFactory.resolveLiveLanguageMode("Bilingual Hindi-English"))
        assertEquals(LiveLanguageMode.HINGLISH, RolePromptFactory.resolveLiveLanguageMode("Hinglish"))
        assertEquals(LiveLanguageMode.HINGLISH, RolePromptFactory.resolveLiveLanguageMode("Mixed / Code-Switched"))
    }

    // 1. English-only multi-turn conversation
    @Test
    fun test01_englishOnlyMultiTurnConversation_keepsStrictEnglishContractAndState() {
        runBlocking {
        val audio = NoOpAudioTransport()
        val transport = ScriptedLiveTransport()
        var capturedInstruction = ""
        val engine = LiveRoleConversationEngine(
            audioTransport = audio,
            connector = LiveSessionConnector { _, sysInstruction, _ ->
                capturedInstruction = sysInstruction
                transport
            },
            parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )

        assertTrue(engine.startSession(coachRequest("English"), isConsentGranted = { true }).isSuccess)
        assertEquals("English", engine.state.value.language)
        assertTrue(capturedInstruction.contains("ENGLISH ONLY (STRICT LOCK)"))
        assertTrue(capturedInstruction.contains("Do NOT insert Hindi sentences"))
        assertTrue(capturedInstruction.contains("demonstrate one short natural sentence in English"))
        assertTrue(transport.openingCue.orEmpty().contains("strictly in English only"))
        assertFalse(capturedInstruction.contains("gentle Hindi-English mixing welcomed"))
        assertFalse(capturedInstruction.contains("natural bilingual flexibility"))

        val mockedTurns = listOf(
            "Hello Aarav! What made your school day interesting today?" to "I liked playing football at recess.",
            "Football sounds fun! Who did you play with?" to "I played with my classmates.",
            "Nice! Try saying: I played football with my classmates during recess. Can you try that?" to "I played football with my classmates during recess.",
            "That was clear! What happened after recess?" to "We had our science lesson.",
            "Great job adding a detail. What did you learn in science?" to "We learned about plants and sunlight."
        )
        mockedTurns.forEach { (ai, child) ->
            transport.playMockedTurn(ai, child)
        }

        assertEquals("English", engine.state.value.language)
        assertEquals(5, engine.state.value.childTurnCount)
        assertEquals(10, engine.state.value.transcriptLines.size)
        assertTrue(engine.state.value.transcriptLines.any { it.speaker == LiveTranscriptSpeaker.AI_ROLE && it.text.contains("during recess") })
        engine.finishSession()
        }
    }

    // 2. Hindi-only multi-turn conversation
    @Test
    fun test02_hindiOnlyMultiTurnConversation_keepsNaturalHindiContractAndState() {
        runBlocking {
        val audio = NoOpAudioTransport()
        val transport = ScriptedLiveTransport()
        var capturedInstruction = ""
        val engine = LiveRoleConversationEngine(
            audioTransport = audio,
            connector = LiveSessionConnector { _, sysInstruction, _ ->
                capturedInstruction = sysInstruction
                transport
            },
            parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )

        assertTrue(engine.startSession(coachRequest("Hindi"), isConsentGranted = { true }).isSuccess)
        assertEquals("Hindi", engine.state.value.language)
        assertTrue(capturedInstruction.contains("HINDI ONLY (NATURAL CONVERSATIONAL HINDI)"))
        assertTrue(capturedInstruction.contains("Do NOT unnecessarily switch to English sentences"))
        assertTrue(capturedInstruction.contains("demonstrate one short natural sentence in Hindi"))
        assertTrue(transport.openingCue.orEmpty().contains("warm, natural Hindi only"))

        transport.playMockedTurn("नमस्ते आरव! आज स्कूल में सबसे अच्छा क्या लगा?", "आज मुझे कहानी सुनाना बहुत पसंद आया।")
        transport.playMockedTurn("बहुत बढ़िया! उस कहानी में कौन था?", "उसमें एक छोटा हाथी और उसकी दोस्त चिड़िया थी।")

        assertEquals("Hindi", engine.state.value.language)
        assertEquals(2, engine.state.value.childTurnCount)
        engine.finishSession()
        }
    }

    // 3. Natural Hinglish conversation
    @Test
    fun test03_hinglishConversation_preservesNaturalBilingualContract() {
        runBlocking {
        val audio = NoOpAudioTransport()
        val transport = ScriptedLiveTransport()
        var capturedInstruction = ""
        val engine = LiveRoleConversationEngine(
            audioTransport = audio,
            connector = LiveSessionConnector { _, sysInstruction, _ ->
                capturedInstruction = sysInstruction
                transport
            },
            parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )

        assertTrue(engine.startSession(coachRequest("Bilingual Hindi-English"), isConsentGranted = { true }).isSuccess)
        assertEquals("Bilingual Hindi-English", engine.state.value.language)
        assertTrue(capturedInstruction.contains("HINGLISH (NATURAL BILINGUAL HINDI-ENGLISH)"))
        assertTrue(capturedInstruction.contains("avoid unnatural word-for-word translations"))
        assertTrue(transport.openingCue.orEmpty().contains("conversational Hinglish"))

        transport.playMockedTurn("Hi Aarav! Aaj school mein sabse fun part kya tha?", "Aaj art class mein maine rocket banaya!")
        assertEquals("Bilingual Hindi-English", engine.state.value.language)
        assertEquals(1, engine.state.value.childTurnCount)
        engine.finishSession()
        }
    }

    // 4. English mode when the child replies in Hindi
    @Test
    fun test04_englishMode_whenChildRepliesInHindi_neverSwitchesSessionLanguage() {
        runBlocking {
        val audio = NoOpAudioTransport()
        val transport = ScriptedLiveTransport()
        var capturedInstruction = ""
        val engine = LiveRoleConversationEngine(
            audioTransport = audio,
            connector = LiveSessionConnector { _, sysInstruction, _ ->
                capturedInstruction = sysInstruction
                transport
            },
            parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )

        assertTrue(engine.startSession(coachRequest("English"), isConsentGranted = { true }).isSuccess)
        // Verify prompt explicitly separates understanding Hindi from replying in English without shaming
        assertTrue(capturedInstruction.contains("NEVER switch your own response language to Hindi"))
        assertTrue(capturedInstruction.contains("never shame, scold, or penalise"))
        assertTrue(capturedInstruction.contains("gently model one short English sentence"))

        // Child replies in both Devanagari Hindi and Romanized Hindi
        transport.playMockedTurn(
            "What do you enjoy doing after school?",
            "मुझे शाम को पार्क में खेलना पसंद है।"
        )
        transport.playMockedTurn(
            "That sounds fun! You can say: I like playing in the park in the evening. Would you like to try saying that in English?",
            "Mera dost bhi mere saath khelta hai."
        )

        assertEquals("English", engine.state.value.language)
        assertEquals(2, engine.state.value.childTurnCount)
        // Child transcript preserved verbatim without altering/translating language
        assertEquals("मुझे शाम को पार्क में खेलना पसंद है।", engine.state.value.transcriptLines[1].text)
        engine.finishSession()
        }
    }

    // 5. Hindi mode when the child replies in English
    @Test
    fun test05_hindiMode_whenChildRepliesInEnglish_neverSwitchesSessionLanguage() {
        runBlocking {
        val audio = NoOpAudioTransport()
        val transport = ScriptedLiveTransport()
        var capturedInstruction = ""
        val engine = LiveRoleConversationEngine(
            audioTransport = audio,
            connector = LiveSessionConnector { _, sysInstruction, _ ->
                capturedInstruction = sysInstruction
                transport
            },
            parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )

        assertTrue(engine.startSession(coachRequest("Hindi"), isConsentGranted = { true }).isSuccess)
        assertTrue(capturedInstruction.contains("Understand common English words used in everyday Hindi"))
        assertTrue(capturedInstruction.contains("without switching your response language to English"))

        transport.playMockedTurn(
            "आज आपने स्कूल में कौन सा गेम खेला?",
            "Today I played badminton with my teacher and it was awesome!"
        )

        assertEquals("Hindi", engine.state.value.language)
        assertEquals(1, engine.state.value.childTurnCount)
        assertTrue(engine.state.value.transcriptLines[1].text.contains("badminton"))
        engine.finishSession()
        }
    }

    // 6. Language consistency after Live session reconnection / restart & resumption update
    @OptIn(PublicPreviewAPI::class)
    @Test
    fun test06_languageConsistency_preservedAcrossReconnectAndResumptionUpdate() {
        runBlocking {
        val audio = NoOpAudioTransport()
        val instructions = mutableListOf<String>()
        val cues = mutableListOf<String>()
        val transports = mutableListOf<ScriptedLiveTransport>()
        val engine = LiveRoleConversationEngine(
            audioTransport = audio,
            connector = LiveSessionConnector { _, sysInstruction, _ ->
                instructions.add(sysInstruction)
                val t = ScriptedLiveTransport()
                transports.add(t)
                t
            },
            parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )

        val request = coachRequest("English")
        assertTrue(engine.startSession(request, isConsentGranted = { true }).isSuccess)
        cues.add(transports[0].openingCue.orEmpty())
        assertEquals("English", engine.state.value.language)

        // Dispatch a real Firebase LiveSessionResumptionUpdate message — must not crash or alter language
        val resumptionCtor = LiveSessionResumptionUpdate::class.java.declaredConstructors.first {
            it.parameterCount == 3
        }.apply { isAccessible = true }
        val resumptionMsg = resumptionCtor.newInstance("handle-abc", true, 3) as LiveSessionResumptionUpdate
        dispatchLiveServerMessage(
            message = resumptionMsg,
            onAudioPcm24k = {},
            onInputTranscription = {},
            onOutputTranscription = {},
            onInterrupted = {},
            onTurnComplete = {},
            onGoAway = {},
            onVoiceActivity = {}
        )
        assertEquals("English", engine.state.value.language)
        assertTrue(engine.state.value.isActive)

        // Simulate disconnect / lifecycle pause then reconnect via startSession()
        engine.onLifecycleStop()
        assertEquals(LiveConnectionPhase.PAUSED, engine.state.value.phase)
        assertEquals("English", engine.state.value.language)

        assertTrue(engine.startSession(request, isConsentGranted = { true }).isSuccess)
        cues.add(transports[1].openingCue.orEmpty())
        assertEquals("English", engine.state.value.language)
        assertEquals(2, instructions.size)
        assertEquals(2, cues.size)
        assertTrue(instructions[1].contains("ENGLISH ONLY (STRICT LOCK)"))
        assertTrue(cues[1].contains("strictly in English only"))
        assertEquals(instructions[0], instructions[1])
        assertEquals(cues[0], cues[1])
        engine.finishSession()
        }
    }

    // 7. Language consistency across ALL 9 existing AI roles and ALL 4 curriculum stages
    @Test
    fun test07_allNineRolesAndAllFourStages_inEnglishModeContainZeroHindiOrBilingualLeakageDirectives() {
        val forbiddenEnglishModeHints = listOf(
            "hindi-english mixing welcomed",
            "natural bilingual flexibility",
            "pehle",
            "phir",
            "kyunki",
            "aakhir"
        )
        for (role in AIRoleRegistry.roles) {
            for (stage in CurriculumStageConfig.CurriculumStage.entries) {
                val prompt = RolePromptFactory.buildLiveConversationSystemInstruction(
                    role = role,
                    stage = stage,
                    learnerName = "Aarav",
                    topic = "My favourite story",
                    learningObjective = role.learningObjective,
                    preferredLanguage = "English"
                )
                assertTrue(
                    "Role ${role.id} / stage $stage missing strict English lock",
                    prompt.contains("ENGLISH ONLY (STRICT LOCK)")
                )
                val pedagogySection = prompt.substringAfter("PERSONALITY & PEDAGOGY:")
                    .substringBefore("LANGUAGE RULE")
                    .lowercase()
                val objectiveSection = prompt.substringAfter("LEARNING OBJECTIVE:")
                    .substringBefore("MISSION CONTEXT:")
                    .lowercase()
                for (forbidden in forbiddenEnglishModeHints) {
                    assertFalse(
                        "Role ${role.id} / stage $stage leaked '$forbidden' into English-mode pedagogy/objective",
                        forbidden in pedagogySection || forbidden in objectiveSection
                    )
                }
                val cue = RolePromptFactory.buildLiveOpeningCue(role, "Aarav", "My favourite story", "English")
                assertNotNull(cue)
                assertTrue(cue.contains("strictly in English only"))
            }
        }
    }

    // 8. No regression in safety, consent, interruption, or session teardown
    @Test
    fun test08_noRegressionInSafetyConsentInterruptionAndTeardown_withStrictLanguageMode() {
        runBlocking {
        val audio = NoOpAudioTransport()
        val transport = ScriptedLiveTransport()
        var consentGranted = true
        val safetyDecisions = mutableListOf<SafetyDecision>()
        val engine = LiveRoleConversationEngine(
            audioTransport = audio,
            connector = LiveSessionConnector { _, _, _ -> transport },
            parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )

        assertTrue(
            engine.startSession(
                request = coachRequest("English"),
                isConsentGranted = { consentGranted },
                onSafetyEvent = { safetyDecisions.add(it) }
            ).isSuccess
        )

        // Interruption / barge-in keeps session active & English locked
        transport.emitAi("Tell me about your morning routine.")
        assertEquals(LiveConnectionPhase.AI_SPEAKING, engine.state.value.phase)
        transport.emitInterrupted()
        assertEquals(1, audio.interruptCount)
        assertEquals(LiveConnectionPhase.LISTENING, engine.state.value.phase)
        assertEquals("English", engine.state.value.language)

        // Distress safety pause still stops audio immediately and logs escalation
        transport.emitChild("I want to hurt myself")
        assertEquals(LiveConnectionPhase.SAFETY_PAUSE, engine.state.value.phase)
        assertFalse(audio.isCapturing)
        assertTrue(safetyDecisions.any { it.action == SafetyAction.ESCALATE })
        assertEquals("English", engine.state.value.language)

        // Consent revocation still tears down audio immediately
        val transport2 = ScriptedLiveTransport()
        val engine2 = LiveRoleConversationEngine(
            audioTransport = audio,
            connector = LiveSessionConnector { _, _, _ -> transport2 },
            parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )
        assertTrue(engine2.startSession(coachRequest("Hindi"), isConsentGranted = { consentGranted }).isSuccess)
        consentGranted = false
        engine2.onConsentRevoked()
        assertEquals(LiveConnectionPhase.PAUSED, engine2.state.value.phase)
        assertFalse(audio.isCapturing)
        assertEquals("Hindi", engine2.state.value.language)
        assertTrue(transport2.closedCount >= 1)
        }
    }
}
