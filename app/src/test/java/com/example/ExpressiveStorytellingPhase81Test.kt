package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.data.StoryCategory
import com.example.data.StoryRecord
import com.example.storytelling.ExpressiveTtsProvider
import com.example.storytelling.ExpressiveTtsRouter
import com.example.storytelling.NarratorPersonalityId
import com.example.storytelling.PlaybackStatus
import com.example.storytelling.RemoteStoryTtsProxyProvider
import com.example.storytelling.StoryAudioCacheManager
import com.example.storytelling.StoryDirectorEngine
import com.example.storytelling.StoryNarrationPlayerController
import com.example.storytelling.StoryPlaybackBackend
import com.example.storytelling.TtsProviderStatus
import com.example.storytelling.TtsProviderType
import com.example.storytelling.TtsSynthesisRequest
import com.example.storytelling.TtsSynthesisResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExpressiveStorytellingPhase81Test {

    private val director = StoryDirectorEngine()

    private val story = StoryRecord(
        storyId = "story_lantern",
        title = "The Singing Lantern",
        titleHindi = "गाती लालटेन",
        description = "Seven-beat benchmark",
        descriptionHindi = "सात भावनाओं की कहानी",
        ageMin = 4,
        ageMax = 14,
        supportedLanguages = listOf("en", "hi", "hinglish"),
        category = StoryCategory.INDIAN_FOLKTALES,
        difficulty = "Gentle",
        estimatedDurationMinutes = 6,
        narrationAsset = "tts:story_lantern",
        illustrationAssets = emptyList(),
        storyContentEn = "Come sit close by the neem tree. Meera laughed, 'Look Golu!' Then the lantern glowed softly.",
        storyContentHi = "आओ नीम के पेड़ के पास बैठो। मीरा बोली, 'देखो गोलू!' फिर लालटेन चमक उठी।",
        storyContentHinglish = "Aao neem tree ke paas baitho. Meera boli, 'Dekho Golu!' Phir lantern chamak uthi.",
        characters = listOf("Meera", "Golu the Wise Rabbit"),
        learningObjectives = emptyList(),
        communicationSkills = emptyList(),
        comprehensionQuestions = emptyList(),
        retellingPrompts = emptyList(),
        roleActivityTemplates = emptyList(),
        offlineChallenge = "",
        isLearnExplainTeach = false,
        contentVersion = "1.0",
        safetyReviewStatus = "APPROVED_PHASE7_V1"
    )

    @Test
    fun midFlightConsentRevocation_cancelsActiveRequestAndStopsCloudPlayback() = runTest {
        val gate = CompletableDeferred<ByteArray>()
        val backend = RecordingBackend()
        val slowNeuralProvider = object : ExpressiveTtsProvider {
            override val providerType = TtsProviderType.GEMINI_CLOUD_PROXY
            override val displayName = "Slow Gemini Proxy"
            override val isNeuralExpressive = true
            override val supportsMultiCharacter = true
            override fun availability() = TtsProviderStatus.Ready
            override suspend fun synthesize(request: TtsSynthesisRequest): Result<TtsSynthesisResult> {
                val bytes = gate.await()
                return Result.success(
                    TtsSynthesisResult(
                        audioBytes = bytes,
                        mimeType = "audio/wav",
                        durationMs = 1500L,
                        providerType = providerType,
                        isNeuralExpressive = true,
                        latencyMs = 250L,
                        characterCount = request.characterCount,
                        estimatedCostUsd = 0.001,
                        honestQualityNote = "Neural test audio"
                    )
                )
            }
        }

        val scope = TestScope(StandardTestDispatcher(testScheduler))
        var capturedToken: String? = null
        val controller = StoryNarrationPlayerController(
            ttsRouter = ExpressiveTtsRouter(neuralProviders = listOf(slowNeuralProvider)),
            playbackBackend = backend,
            scope = scope,
            skipInterSegmentDelays = true,
            authTokenProvider = { "firebase-id-token-123".also { capturedToken = it } }
        )
        controller.updateAiConsent(true)
        controller.loadScript(director.directDeterministically(story, "English", NarratorPersonalityId.DADI, "7-10"))

        controller.play()
        advanceUntilIdle()
        assertEquals(PlaybackStatus.LOADING, controller.uiState.value.status)

        // Revoke consent mid-flight BEFORE synthesis completes!
        controller.updateAiConsent(false)
        gate.complete(ByteArray(32) { 1 })
        advanceUntilIdle()

        assertEquals(PlaybackStatus.PAUSED, controller.uiState.value.status)
        assertFalse(controller.uiState.value.activeSegmentNeural)
        assertEquals(0, backend.neuralPlayCount)
        assertTrue(controller.uiState.value.fallbackReason?.contains("consent", ignoreCase = true) == true)
        assertEquals("firebase-id-token-123", capturedToken)
        controller.release()
    }

    @Test
    fun lookaheadPrefetch_warmsNextSegmentCacheAndAvoidsGap() = runTest {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "meeba_p81_prefetch_${System.nanoTime()}")
        try {
            val cache = StoryAudioCacheManager(tempDir)
            val synthCalls = AtomicInteger(0)
            val provider = object : ExpressiveTtsProvider {
                override val providerType = TtsProviderType.GEMINI_CLOUD_PROXY
                override val displayName = "Test Gemini"
                override val isNeuralExpressive = true
                override val supportsMultiCharacter = true
                override fun availability() = TtsProviderStatus.Ready
                override suspend fun synthesize(request: TtsSynthesisRequest): Result<TtsSynthesisResult> {
                    synthCalls.incrementAndGet()
                    return Result.success(
                        TtsSynthesisResult(
                            audioBytes = ByteArray(24) { request.segment.segmentIndex.toByte() },
                            mimeType = "audio/wav",
                            durationMs = 1000L,
                            providerType = providerType,
                            isNeuralExpressive = true,
                            latencyMs = 95L,
                            characterCount = request.characterCount,
                            estimatedCostUsd = 0.001,
                            honestQualityNote = "Neural test"
                        )
                    )
                }
            }

            val scope = TestScope(StandardTestDispatcher(testScheduler))
            val backend = RecordingBackend()
            val controller = StoryNarrationPlayerController(
                ttsRouter = ExpressiveTtsRouter(neuralProviders = listOf(provider), cacheManager = cache),
                playbackBackend = backend,
                scope = scope,
                skipInterSegmentDelays = true,
                authTokenProvider = { "tok" }
            )
            controller.updateAiConsent(true)
            val script = director.directDeterministically(story, "English", NarratorPersonalityId.DADI, "7-10")
            assertTrue(script.segments.size >= 2)
            controller.loadScript(script)

            // Playing segment 0 triggers background prefetch of segment 1
            controller.play()
            advanceUntilIdle()
            assertEquals(2, synthCalls.get())
            assertTrue(controller.uiState.value.activeSegmentNeural)

            // Advancing to segment 1 should serve straight from cache without extra synthesis call
            controller.nextSegment()
            advanceUntilIdle()
            assertTrue(controller.uiState.value.lastServedFromCache)
            assertTrue(cache.telemetry().cacheHits >= 1)
            controller.release()
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun cloudProxyProvider_requiresBearerTokenAndFallsBackHonestlyWithReason() = runTest {
        val provider = RemoteStoryTtsProxyProvider(
            providerType = TtsProviderType.GEMINI_CLOUD_PROXY,
            proxyEndpointUrl = "https://example.invalid/synthesizeStoryTts"
        )
        val script = director.directDeterministically(story, "English", NarratorPersonalityId.DADI, "7-10")
        val missingAuth = provider.synthesize(
            TtsSynthesisRequest(
                storyId = story.storyId,
                contentVersion = "1.0",
                segment = script.segments.first(),
                narrator = NarratorPersonalityId.DADI,
                language = "English",
                bedtimeMode = false,
                authIdToken = null
            )
        )
        assertTrue(missingAuth.isFailure)
        assertTrue(missingAuth.exceptionOrNull() is SecurityException)

        val router = ExpressiveTtsRouter(neuralProviders = listOf(provider))
        val fallback = router.synthesizeOrFallback(
            TtsSynthesisRequest(
                storyId = story.storyId,
                contentVersion = "1.0",
                segment = script.segments.first(),
                narrator = NarratorPersonalityId.DADI,
                language = "English",
                bedtimeMode = false,
                authIdToken = null
            ),
            aiConsentGranted = true
        )
        assertFalse(fallback.isNeuralExpressive)
        assertEquals(TtsProviderType.ANDROID_ON_DEVICE_FALLBACK, fallback.providerType)
        assertNotNull(fallback.fallbackReason)
    }

    @Test
    fun dadiNaniBenchmarkStory_hasAllSevenEmotionalBeatsInThreeLanguages() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val raw = ctx.assets.open("dadi_nani_benchmark_story.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val json = JSONObject(raw)
        val beats = json.getJSONArray("beats")
        assertEquals(7, beats.length())
        val expectedEmotions = setOf("WARM_OPENING", "HAPPY", "WONDER", "SUSPENSE", "FUNNY", "GENTLE_SAD", "WARM_ENDING")
        val foundEmotions = mutableSetOf<String>()
        for (i in 0 until beats.length()) {
            val b = beats.getJSONObject(i)
            foundEmotions += b.getString("emotion")
            assertTrue(b.getString("text_en").isNotBlank())
            assertTrue(b.getString("text_hi").isNotBlank())
            assertTrue(b.getString("text_hinglish").isNotBlank())
        }
        assertEquals(expectedEmotions, foundEmotions)
    }

    private class RecordingBackend : StoryPlaybackBackend {
        var neuralPlayCount = 0
        override fun playAudioBytes(
            audioBytes: ByteArray,
            mimeType: String,
            volume: Float,
            speed: Float,
            onComplete: () -> Unit,
            onError: (String) -> Unit
        ) {
            neuralPlayCount++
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
        ) {}

        override fun stop() {}
        override fun shutdown() {}
    }
}
