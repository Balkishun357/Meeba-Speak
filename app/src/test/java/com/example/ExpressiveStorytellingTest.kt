package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.LearnerProfile
import com.example.data.StoryCategory
import com.example.data.StoryRecord
import com.example.data.StoryWorldRepository
import com.example.storytelling.ExpressiveTtsProvider
import com.example.storytelling.ExpressiveTtsRouter
import com.example.storytelling.NarratorPersonalityId
import com.example.storytelling.PlaybackStatus
import com.example.storytelling.RemoteStoryTtsProxyProvider
import com.example.storytelling.ScriptSource
import com.example.storytelling.SpeakerType
import com.example.storytelling.StoryAudioCacheManager
import com.example.storytelling.StoryDirectorEngine
import com.example.storytelling.StoryEmotion
import com.example.storytelling.StoryNarrationPlayerController
import com.example.storytelling.StoryPlaybackBackend
import com.example.storytelling.StoryVoiceQualityEvaluator
import com.example.storytelling.TtsProviderStatus
import com.example.storytelling.TtsProviderType
import com.example.storytelling.TtsSynthesisRequest
import com.example.storytelling.TtsSynthesisResult
import com.example.storytelling.VoiceEvalVerificationStatus
import com.example.storytelling.VoiceQualityRubricScore
import com.example.ui.screens.StoryWorldScreen
import com.example.ui.theme.MeebaSpeakTheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExpressiveStorytellingTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val director = StoryDirectorEngine()

    private val sampleStory = StoryRecord(
        storyId = "story_peacock_rabbit",
        title = "The Peacock and the Wise Rabbit",
        titleHindi = "मोर और समझदार खरगोश",
        description = "An original banyan-pond tale about listening before speaking.",
        descriptionHindi = "बरगद के पेड़ के पास की एक लोककथा।",
        ageMin = 4,
        ageMax = 12,
        supportedLanguages = listOf("en", "hi", "hinglish"),
        category = StoryCategory.INDIAN_FOLKTALES,
        difficulty = "Gentle",
        estimatedDurationMinutes = 8,
        narrationAsset = "tts:story_peacock_rabbit",
        illustrationAssets = listOf("img_story_indian_folktale_1797675500753"),
        storyContentEn = "Under a glowing banyan tree by the lotus pond, Neelu the peacock loved to talk. One evening, Golu the wise rabbit quietly asked, 'Neelu, what did you notice about the pond today?' Neelu paused and heard frogs singing. From that evening on, Neelu realised that listening makes every story richer.",
        storyContentHi = "कमल के तालाब किनारे मोर नीलू को बोलना पसंद था। एक शाम समझदार खरगोश गोलू ने शांत स्वर में पूछा, 'नीलू, आज तुमने तालाब में क्या सुना?' उस दिन नीलू ने सीखा कि अच्छा वक्ता पहले अच्छा श्रोता होता है।",
        storyContentHinglish = "Lotus pond ke paas Neelu peacock hamesha baat karta tha. Ek shaam wise rabbit Golu ne pucha, 'Neelu, aaj pond mein kya khaas suna?' Tab usne samjha ki achha speaker pehle achha listener hota hai!",
        characters = listOf("Neelu the Peacock", "Golu the Wise Rabbit"),
        learningObjectives = listOf("Active listening"),
        communicationSkills = listOf("Storytelling"),
        comprehensionQuestions = emptyList(),
        retellingPrompts = listOf("Retell Golu's question"),
        roleActivityTemplates = emptyList(),
        offlineChallenge = "Listen fully to one family member today.",
        isLearnExplainTeach = false,
        contentVersion = "1.0",
        safetyReviewStatus = "APPROVED_PHASE7_V1"
    )

    @Test
    fun narratorPersonalities_haveFourFictionalPersonasWithHonestDisclosure() {
        val all = NarratorPersonalityId.entries
        assertEquals(4, all.size)
        assertTrue(NarratorPersonalityId.DADI.recommendedForBedtime)
        assertTrue(NarratorPersonalityId.NANI.recommendedForBedtime)
        assertFalse(NarratorPersonalityId.STORY_MASTER.recommendedForBedtime)
        assertFalse(NarratorPersonalityId.MAGIC_STORYTELLER.recommendedForBedtime)
        assertTrue(NarratorPersonalityId.AI_PERSONA_DISCLOSURE.contains("Fictional AI", ignoreCase = true))
        assertTrue(NarratorPersonalityId.AI_PERSONA_DISCLOSURE.contains("never", ignoreCase = true))
    }

    @Test
    fun storyDirector_splitsNarratorAndDialogueAcrossEnglishHindiAndHinglish() {
        val en = director.directDeterministically(sampleStory, "English", NarratorPersonalityId.DADI, "7-10")
        val hi = director.directDeterministically(sampleStory, "Hindi", NarratorPersonalityId.NANI, "4-6")
        val hl = director.directDeterministically(sampleStory, "Hinglish", NarratorPersonalityId.DADI, "7-10")

        assertEquals(ScriptSource.DETERMINISTIC_PARSER, en.scriptSource)
        assertTrue("English should isolate quoted dialogue", en.segments.any { it.speakerType == SpeakerType.CHARACTER })
        assertTrue("Hindi should isolate quoted dialogue", hi.segments.any { it.speakerType == SpeakerType.CHARACTER })
        assertTrue("Hinglish should isolate quoted dialogue", hl.segments.any { it.speakerType == SpeakerType.CHARACTER })

        val enDialogue = en.segments.first { it.speakerType == SpeakerType.CHARACTER }
        assertTrue(enDialogue.speakerName.contains("Golu"))

        // Character voices must be distinct from the narrator's default voice
        val castVoices = en.characterCast.map { it.geminiVoiceName }.distinct()
        assertEquals(en.characterCast.size, castVoices.size)
        assertFalse(en.characterCast.any { it.geminiVoiceName == NarratorPersonalityId.DADI.geminiPrebuiltVoice })

        // Age-adaptive pacing: younger kids slower than older teens
        val young = director.directDeterministically(sampleStory, "English", NarratorPersonalityId.DADI, "4-6")
        val teen = director.directDeterministically(sampleStory, "English", NarratorPersonalityId.DADI, "15-18")
        assertTrue(young.segments.first().paceMultiplier < teen.segments.first().paceMultiplier)
    }

    @Test
    fun storyDirector_bedtimeModeCapsEnergyAndRemovesSuspenseOrAction() {
        val bedtimeScript = director.directDeterministically(
            story = sampleStory,
            language = "English",
            narratorId = NarratorPersonalityId.NANI,
            ageBand = "4-6",
            bedtimeMode = true
        )
        assertTrue(bedtimeScript.bedtimeMode)
        assertTrue(bedtimeScript.segments.all { it.energyLevel <= 0.35f })
        assertTrue(bedtimeScript.segments.none { it.emotion == StoryEmotion.SUSPENSE })
        assertTrue(bedtimeScript.segments.none { it.emotion == StoryEmotion.ACTION })
        assertTrue(bedtimeScript.segments.all { it.pauseAfterMs >= 650L })
    }

    @Test
    fun ttsRouter_reportsFallbackHonestlyWhenConsentOffOrProxyUnconfigured() = runTest {
        val unconfiguredRouter = ExpressiveTtsRouter(
            neuralProviders = listOf(RemoteStoryTtsProxyProvider(proxyEndpointUrl = ""))
        )
        val noConsentDisclosure = unconfiguredRouter.currentDisclosure(aiConsentGranted = false)
        assertFalse(noConsentDisclosure.isNeuralExpressive)
        assertEquals(TtsProviderType.ANDROID_ON_DEVICE_FALLBACK, noConsentDisclosure.activeProvider)

        val unconfiguredDisclosure = unconfiguredRouter.currentDisclosure(aiConsentGranted = true)
        assertFalse(unconfiguredDisclosure.isNeuralExpressive)
        assertEquals(TtsProviderType.ANDROID_ON_DEVICE_FALLBACK, unconfiguredDisclosure.activeProvider)

        val script = director.directDeterministically(sampleStory, "English", NarratorPersonalityId.DADI, "7-10")
        val synth = unconfiguredRouter.synthesizeOrFallback(
            request = TtsSynthesisRequest(
                storyId = sampleStory.storyId,
                contentVersion = sampleStory.contentVersion,
                segment = script.segments.first(),
                narrator = NarratorPersonalityId.DADI,
                language = "English",
                bedtimeMode = false
            ),
            aiConsentGranted = true
        )
        assertFalse(synth.isNeuralExpressive)
        assertEquals(TtsProviderType.ANDROID_ON_DEVICE_FALLBACK, synth.providerType)
    }

    @Test
    fun cacheManager_cachesByContentHashEvictsLruAndRejectsPathTraversal() = runTest {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "meeba_cache_test_${System.nanoTime()}")
        try {
            val cache = StoryAudioCacheManager(cacheRootDir = tempDir, maxBytes = 60L)
            val key1 = cache.computeKey("s1", "1.0", "English", NarratorPersonalityId.DADI, "v1", 0, false, TtsProviderType.GEMINI_CLOUD_PROXY)
            val key2 = cache.computeKey("s1", "1.0", "Hindi", NarratorPersonalityId.DADI, "v1", 0, false, TtsProviderType.GEMINI_CLOUD_PROXY)
            val key3 = cache.computeKey("s1", "1.0", "English", NarratorPersonalityId.NANI, "v1", 0, true, TtsProviderType.GEMINI_CLOUD_PROXY)
            assertNotEquals(key1, key2)
            assertNotEquals(key1, key3)

            // Reject path traversal
            assertNull(cache.get("../../etc/passwd", TtsProviderType.GEMINI_CLOUD_PROXY, 10))

            // Fake neural provider verifying cache hit skips second network call
            val calls = AtomicInteger(0)
            val fakeProvider = object : ExpressiveTtsProvider {
                override val providerType = TtsProviderType.GEMINI_CLOUD_PROXY
                override val displayName = "Fake Gemini Proxy"
                override val isNeuralExpressive = true
                override val supportsMultiCharacter = true
                override fun availability() = TtsProviderStatus.Ready
                override suspend fun synthesize(request: TtsSynthesisRequest): Result<TtsSynthesisResult> {
                    calls.incrementAndGet()
                    return Result.success(
                        TtsSynthesisResult(
                            audioBytes = ByteArray(28) { 1 },
                            mimeType = "audio/wav",
                            durationMs = 1500L,
                            providerType = providerType,
                            isNeuralExpressive = true,
                            latencyMs = 120L,
                            characterCount = request.characterCount,
                            estimatedCostUsd = 0.002,
                            honestQualityNote = "Test neural byte payload"
                        )
                    )
                }
            }
            val router = ExpressiveTtsRouter(neuralProviders = listOf(fakeProvider), cacheManager = cache)
            val script = director.directDeterministically(sampleStory, "English", NarratorPersonalityId.DADI, "7-10")
            val req = TtsSynthesisRequest(sampleStory.storyId, "1.0", script.segments[0], NarratorPersonalityId.DADI, "English", false)

            val first = router.synthesizeOrFallback(req, aiConsentGranted = true)
            val second = router.synthesizeOrFallback(req, aiConsentGranted = true)
            assertEquals(1, calls.get())
            assertFalse(first.fromCache)
            assertTrue(second.fromCache)
            assertEquals(1, cache.telemetry().cacheHits)

            // Fill past maxBytes (60) to trigger LRU eviction
            cache.put(key2, first.copy(audioBytes = ByteArray(40) { 2 }, fromCache = false))
            assertTrue(cache.telemetry().totalCachedBytes <= 60L)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun playerController_supportsTransportAudioFocusLossAndBedtimeIsolation() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)
        val fakeBackend = FakePlaybackBackend()
        val controller = StoryNarrationPlayerController(
            ttsRouter = ExpressiveTtsRouter(neuralProviders = emptyList()),
            playbackBackend = fakeBackend,
            audioManager = null,
            scope = scope,
            skipInterSegmentDelays = true
        )
        val script = director.directDeterministically(sampleStory, "English", NarratorPersonalityId.DADI, "7-10")
        controller.loadScript(script)

        // Start playback & step through
        controller.play()
        advanceUntilIdle()
        assertEquals(PlaybackStatus.PLAYING, controller.uiState.value.status)
        assertEquals(0, controller.uiState.value.activeSegmentIndex)

        // Audio focus loss pauses cleanly
        controller.onAudioFocusLost()
        assertEquals(PlaybackStatus.PAUSED, controller.uiState.value.status)

        // Resume & advance all segments to completion
        controller.resume()
        advanceUntilIdle()
        controller.nextSegment()
        advanceUntilIdle()
        assertEquals(1, controller.uiState.value.activeSegmentIndex)
        controller.previousSegment()
        advanceUntilIdle()
        assertEquals(0, controller.uiState.value.activeSegmentIndex)

        repeat(script.segments.size) {
            fakeBackend.completeCurrent()
            advanceUntilIdle()
        }
        assertEquals(PlaybackStatus.COMPLETED, controller.uiState.value.status)
        assertTrue(controller.uiState.value.countsTowardLearningActivity)

        // Bedtime Mode: isolated from mastery & stops on sleep timer with zero autoplay
        val bedtimeController = StoryNarrationPlayerController(
            ttsRouter = ExpressiveTtsRouter(neuralProviders = emptyList()),
            playbackBackend = FakePlaybackBackend(),
            scope = scope,
            skipInterSegmentDelays = true
        )
        bedtimeController.setBedtimeMode(enabled = true, timerMinutes = 5)
        bedtimeController.loadScript(
            director.directDeterministically(sampleStory, "Hindi", NarratorPersonalityId.NANI, "4-6", bedtimeMode = true)
        )
        bedtimeController.play()
        advanceTimeBy(5 * 60 * 1000L + 2_000L)
        assertEquals(PlaybackStatus.SLEEP_TIMER_PAUSED, bedtimeController.uiState.value.status)
        assertFalse(bedtimeController.uiState.value.countsTowardLearningActivity)
        assertFalse(bedtimeController.uiState.value.hasCompletedStandardListen)
        controller.release()
        bedtimeController.release()
    }

    @Test
    fun voiceEvalCorpus_containsTenEachHindiEnglishHinglishAndPassesStructuralAudit() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val corpus = StoryVoiceQualityEvaluator.loadCorpus(context)
        assertTrue("Expected >=10 Hindi items, got ${corpus.hindiCount}", corpus.hindiCount >= 10)
        assertTrue("Expected >=10 English items, got ${corpus.englishCount}", corpus.englishCount >= 10)
        assertTrue("Expected >=10 Hinglish items, got ${corpus.hinglishCount}", corpus.hinglishCount >= 10)

        corpus.items.forEach { item ->
            val synthetic = sampleStory.copy(
                storyId = item.id,
                characters = item.characters,
                storyContentEn = item.text,
                storyContentHi = item.text,
                storyContentHinglish = item.text
            )
            val lang = when (item.language) {
                "hi" -> "Hindi"
                "hinglish" -> "Hinglish"
                else -> "English"
            }
            val script = director.directDeterministically(
                story = synthetic,
                language = lang,
                narratorId = item.recommendedNarrator,
                ageBand = item.ageBand,
                bedtimeMode = item.isBedtimeCase
            )
            val audit = StoryVoiceQualityEvaluator.auditScriptStructure(item, script)
            assertTrue("Expected segments for ${item.id}", audit.segmentCount >= 1)
            assertTrue("Bedtime safety failed for ${item.id}", audit.bedtimeEnergySafe)
            assertTrue("Missing pauses for ${item.id}", audit.pausesPresent)
            assertTrue("Inconsistent cast voices for ${item.id}", audit.characterVoicesConsistent)
            assertEquals(VoiceEvalVerificationStatus.AUTOMATED_STRUCTURAL_ONLY, audit.verificationStatus)
            if (item.hasMultiCharacterDialogue) {
                assertTrue("Expected dialogue split for ${item.id}", audit.dialogueSegmentsFound >= 1)
            }
        }

        // Rubric requires human listening before claiming pilot readiness
        val automatedOnly = VoiceQualityRubricScore(
            4.5f, 4.5f, 4.5f, 4.5f, 4.5f, 4.5f, 4.5f, 4.5f, 4.5f, 4.5f,
            verificationStatus = VoiceEvalVerificationStatus.HUMAN_LISTENING_REQUIRED
        )
        assertFalse(automatedOnly.meetsPilotBar)
        assertTrue(automatedOnly.copy(verificationStatus = VoiceEvalVerificationStatus.VERIFIED_BY_HUMAN).meetsPilotBar)
    }

    @Test
    fun storyWorldScreen_showsExpressiveControlsDisclosureAndIsolatesBedtimeMode() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val catalog = StoryWorldRepository.load(context)
        val learner = LearnerProfile(
            id = "l1",
            displayName = "Aarav",
            ageBand = "7-9",
            preferredLanguage = "English",
            grade = "Class 3"
        )

        composeRule.setContent {
            MeebaSpeakTheme {
                StoryWorldScreen(
                    learner = learner,
                    catalog = catalog,
                    initialStoryId = "story_peacock_rabbit",
                    aiConsentGranted = false,
                    onBack = {},
                    onLaunchRoleForStory = { _, _, _, _ -> },
                    onOpenClassroomChallenge = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Scroll to narrator selector & verify all 4 personas + fictional AI disclosure
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("story_narrator_selector"))
        composeRule.onNodeWithTag("narrator_chip_dadi").assertIsDisplayed()
        composeRule.onNodeWithTag("narrator_chip_nani").assertIsDisplayed()
        composeRule.onNodeWithTag("narrator_chip_story_master").assertIsDisplayed()
        composeRule.onNodeWithTag("narrator_chip_magic_storyteller").assertIsDisplayed()

        // Honest fallback badge visible when unconfigured/no consent
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("story_voice_engine_badge"))
        composeRule.onNodeWithText("On-Device Fallback TTS").assertIsDisplayed()

        // Transport controls & synchronized transcript rendered
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("story_transport_controls"))
        composeRule.onNodeWithTag("story_listen_tts_button").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("story_segment_0"))
        composeRule.onNodeWithTag("story_segment_0").assertIsDisplayed()

        // Toggle Bedtime Mode ON -> quizzes/mode tabs/honesty banner must disappear
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("story_bedtime_toggle"))
        composeRule.onNodeWithTag("story_bedtime_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bedtime_timer_15").assertIsDisplayed()
        assertNotNull(composeRule.onNodeWithText("Bedtime Calm Listening • Not tracked for scores"))
        composeRule.onNodeWithTag("story_mode_retell").assertDoesNotExist()
        composeRule.onNodeWithTag("story_listening_honesty_banner").assertDoesNotExist()
    }

    private class FakePlaybackBackend : StoryPlaybackBackend {
        private var currentComplete: (() -> Unit)? = null
        override fun playAudioBytes(
            audioBytes: ByteArray,
            mimeType: String,
            volume: Float,
            speed: Float,
            onComplete: () -> Unit,
            onError: (String) -> Unit
        ) {
            currentComplete = onComplete
        }

        override fun speakFallbackText(
            text: String,
            language: String,
            rate: Float,
            pitch: Float,
            volume: Float,
            utteranceId: String,
            onComplete: () -> Unit,
            onError: (String) -> Unit
        ) {
            currentComplete = onComplete
        }

        fun completeCurrent() {
            val cb = currentComplete
            currentComplete = null
            cb?.invoke()
        }

        override fun stop() {
            currentComplete = null
        }

        override fun shutdown() {
            currentComplete = null
        }
    }
}
