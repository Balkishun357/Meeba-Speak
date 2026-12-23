package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.auth.GoogleSignInOutcome
import com.example.auth.ParentAccessGate
import com.example.auth.classifyAuthThrowable
import com.example.data.StoryWorldRepository
import com.example.storytelling.AndroidFallbackTtsProvider
import com.example.storytelling.ExpressiveTtsRouter
import com.example.storytelling.InMemoryStoryProgressStore
import com.example.storytelling.NarratorPersonalityId
import com.example.storytelling.SpeakerType
import com.example.storytelling.StoryDirectorEngine
import com.example.storytelling.StoryEmotion
import com.example.storytelling.StoryNarrationPlayerController
import com.example.storytelling.StoryPlaybackBackend
import com.example.storytelling.StoryVoiceQualityEvaluator
import com.example.storytelling.TtsProviderType
import com.example.storytelling.TtsRoutingConfig
import com.google.firebase.auth.FirebaseAuthException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExpressiveStorytellingPhase82Test {

    @Test
    fun longFormPikuStoryHasComplete9SceneStructureInAllThreeLanguages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val catalog = StoryWorldRepository.load(context)
        val piku = catalog.stories.firstOrNull { it.storyId == "story_little_bird" }
        assertNotNull("story_little_bird must exist in catalog", piku)
        piku!!

        assertEquals(9, piku.scenes.size)
        assertTrue(piku.characters.size >= 4)
        assertTrue(piku.comprehensionQuestions.size >= 3)
        assertTrue(piku.discussionPrompts.size >= 3)
        assertTrue(piku.hasTextForLanguage("English"))
        assertTrue(piku.hasTextForLanguage("Hindi"))
        assertTrue(piku.hasTextForLanguage("Hinglish"))

        val director = StoryDirectorEngine()
        listOf("English", "Hindi", "Hinglish").forEach { lang ->
            val script = director.directDeterministically(
                story = piku,
                language = lang,
                narratorId = NarratorPersonalityId.DADI,
                ageBand = "7-9",
                bedtimeMode = false
            )
            // Substantially richer than the old 39-second 5-sentence sample
            assertTrue("Expected >= 160s duration for $lang, got ${script.estimatedDurationSeconds}", script.estimatedDurationSeconds >= 160)
            assertEquals("Expected 9 distinct scenes for $lang", 9, script.segments.map { it.sceneNumber }.distinct().size)
            assertTrue("Expected scene titles for $lang", script.segments.all { it.sceneTitle.isNotBlank() })
            assertTrue("Expected character dialogue turns for $lang", script.segments.count { it.speakerType == SpeakerType.CHARACTER } >= 5)
        }

        // Bedtime safety on long-form structured scenes
        val bedtimeScript = director.directDeterministically(
            story = piku,
            language = "Hindi",
            narratorId = NarratorPersonalityId.NANI,
            ageBand = "4-6",
            bedtimeMode = true
        )
        assertTrue(bedtimeScript.segments.all { it.energyLevel <= 0.35f })
        assertTrue(bedtimeScript.segments.none { it.emotion == StoryEmotion.SUSPENSE || it.emotion == StoryEmotion.ACTION })
    }

    @Test
    fun routingConfigSupportsPerLanguageOverrideAndBenchmarkOnlyMode() {
        val config = TtsRoutingConfig(
            primaryProvider = TtsProviderType.GEMINI_CLOUD_PROXY,
            secondaryProvider = TtsProviderType.SARVAM_BULBUL_PROXY,
            perLanguageOverride = mapOf(
                "hindi" to TtsProviderType.SARVAM_BULBUL_PROXY,
                "hinglish" to TtsProviderType.ELEVENLABS_CLOUD_PROXY
            )
        )
        assertEquals(
            listOf(TtsProviderType.GEMINI_CLOUD_PROXY, TtsProviderType.SARVAM_BULBUL_PROXY),
            config.orderedProvidersFor("English")
        )
        assertEquals(
            listOf(TtsProviderType.SARVAM_BULBUL_PROXY, TtsProviderType.GEMINI_CLOUD_PROXY),
            config.orderedProvidersFor("Hindi")
        )
        assertEquals(
            listOf(TtsProviderType.ELEVENLABS_CLOUD_PROXY, TtsProviderType.GEMINI_CLOUD_PROXY, TtsProviderType.SARVAM_BULBUL_PROXY),
            config.orderedProvidersFor("Hinglish")
        )

        val bench = config.copy(benchmarkOnlyProvider = TtsProviderType.ELEVENLABS_CLOUD_PROXY)
        assertEquals(listOf(TtsProviderType.ELEVENLABS_CLOUD_PROXY), bench.orderedProvidersFor("English"))
    }

    @Test
    fun playerResumesSavedSceneNavigatesScenesAndClearsOnFinish() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val piku = StoryWorldRepository.load(context).stories.first { it.storyId == "story_little_bird" }
        val script = StoryDirectorEngine().directDeterministically(
            story = piku,
            language = "English",
            narratorId = NarratorPersonalityId.DADI,
            ageBand = "7-9",
            bedtimeMode = false
        )

        val progressStore = InMemoryStoryProgressStore()
        progressStore.saveSegmentIndex(piku.storyId, "English", 4)

        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = NoOpBackend()
        val controller = StoryNarrationPlayerController(
            ttsRouter = ExpressiveTtsRouter(neuralProviders = emptyList(), fallbackProvider = AndroidFallbackTtsProvider()),
            playbackBackend = backend,
            scope = TestScope(dispatcher),
            skipInterSegmentDelays = true,
            progressStore = progressStore
        )

        controller.loadScript(script, preservePosition = false)
        assertEquals(4, controller.uiState.value.activeSegmentIndex)

        val startScene = controller.uiState.value.activeSegment!!.sceneNumber
        controller.nextScene()
        assertTrue(controller.uiState.value.activeSegment!!.sceneNumber > startScene)
        controller.previousScene()
        assertEquals(startScene, controller.uiState.value.activeSegment!!.sceneNumber)

        controller.jumpToSegment(script.segments.lastIndex)
        controller.play()
        advanceUntilIdle()
        assertNull("Saved resume index must clear once story finishes", progressStore.getSavedSegmentIndex(piku.storyId, "English"))
    }

    @Test
    fun analyzeWavBufferReportsValidDurationClippingAndRejectsCorruptHeader() {
        val corrupt = StoryVoiceQualityEvaluator.analyzeWavBuffer(byteArrayOf(1, 2, 3, 4))
        assertFalse(corrupt.isValidRiffWav)

        val wav = buildTestPcmWav(sampleRate = 24000, samples = ShortArray(24000) { if (it % 2 == 0) 32760 else -32760 })
        val metrics = StoryVoiceQualityEvaluator.analyzeWavBuffer(wav)
        assertTrue(metrics.isValidRiffWav)
        assertEquals(24000, metrics.sampleRateHz)
        assertEquals(1000L, metrics.durationMs)
        assertTrue(metrics.hasUnexpectedClipping)
        assertFalse(metrics.isMostlySilent)
    }

    @Test
    fun errorUserMismatchIsClassifiedActionablyAndEmailIsMasked() {
        val ex = FirebaseAuthException("ERROR_USER_MISMATCH", "User mismatch")
        val outcome = classifyAuthThrowable(ex)
        assertTrue(outcome is GoogleSignInOutcome.Error)
        outcome as GoogleSignInOutcome.Error
        assertEquals("ERROR_USER_MISMATCH", outcome.diagnosticCode)
        assertTrue(outcome.userMessage.contains("does not match", ignoreCase = true))

        assertEquals("bk***7@gmail.com", ParentAccessGate.maskEmailForHint("bkbanjare357@gmail.com"))
        assertEquals("a*@x.com", ParentAccessGate.maskEmailForHint("ab@x.com"))
        assertNull(ParentAccessGate.maskEmailForHint("invalid-email"))
    }

    private fun buildTestPcmWav(sampleRate: Int, samples: ShortArray): ByteArray {
        val dataBytes = samples.size * 2
        val buf = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(36 + dataBytes)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16)
        buf.putShort(1)
        buf.putShort(1)
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * 2)
        buf.putShort(2)
        buf.putShort(16)
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataBytes)
        samples.forEach { buf.putShort(it) }
        return buf.array()
    }

    private class NoOpBackend : StoryPlaybackBackend {
        override fun playAudioBytes(
            audioBytes: ByteArray,
            mimeType: String,
            volume: Float,
            speed: Float,
            onComplete: () -> Unit,
            onError: (String) -> Unit
        ) {
            onComplete()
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
            onComplete()
        }

        override fun stop() {}
        override fun shutdown() {}
    }
}
