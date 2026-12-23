package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.StoryCategory
import com.example.data.StoryRecord
import com.example.data.StoryWorldRepository
import com.example.storytelling.ExpressiveTtsProvider
import com.example.storytelling.ExpressiveTtsRouter
import com.example.storytelling.NarratorPersonalityId
import com.example.storytelling.PlaybackStatus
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StoryWorldContinuityTest {

    private val director = StoryDirectorEngine()

    private val catalogAgeBandAssignments = mapOf(
        "story_little_bird" to "4-6",
        "story_cloud_post_office" to "4-6",
        "story_lost_brass_bell" to "4-6",
        "story_peacock_rabbit" to "7-10",
        "story_water_cycle" to "7-10",
        "story_tree_for_lane" to "7-10",
        "story_class_presentation" to "11-14",
        "story_solar_lamp" to "11-14",
        "story_library_puzzle" to "15-18"
    )

    @Test
    fun allNineCatalogStories_passContinuityLengthAndLanguageChecksInEnHiHinglish() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val catalog = StoryWorldRepository.load(context)
        assertEquals(9, catalog.stories.size)

        val languages = listOf("English", "Hindi", "Hinglish")
        var checked = 0
        catalog.stories.forEach { story ->
            val ageBand = catalogAgeBandAssignments.getValue(story.storyId)
            val narrator = if (ageBand in setOf("11-14", "15-18")) NarratorPersonalityId.STORY_MASTER else NarratorPersonalityId.DADI
            languages.forEach { lang ->
                val text = story.textForLanguage(lang)
                val script = director.directDeterministically(
                    story = story,
                    language = lang,
                    narratorId = narrator,
                    ageBand = ageBand,
                    bedtimeMode = false
                )
                val audit = StoryVoiceQualityEvaluator.auditNarrativeQuality(
                    sourceText = text,
                    storyCharacters = story.characters,
                    language = lang,
                    ageBand = ageBand,
                    script = script
                )
                println(
                    "AUDIT ${story.storyId} [$lang|$ageBand]: words=${audit.wordCount} (${audit.targetWordRange}) " +
                        "segs=${audit.segmentCount} dlg=${audit.dialogueTurnCount} maxChars=${audit.maxSegmentChars} " +
                        "maxGapMs=${audit.maxCombinedGapMs} midOpen=${audit.midStoryOpeningResets} " +
                        "ret=${"%.2f".format(audit.wordRetentionRatio)} pass=${audit.allStructuralChecksPassed} issues=${audit.issues}"
                )
                assertTrue(
                    "Narrative audit failed for ${story.storyId} [$lang|$ageBand]: ${audit.issues}",
                    audit.allStructuralChecksPassed
                )
                checked++
            }
        }
        assertEquals(27, checked)
    }

    @Test
    fun twelveStoryRepresentativeCorpus_coversAllFourAgeBandsWithThreeStoriesEach() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val catalog = StoryWorldRepository.load(context)

        // 9 expanded catalog stories + 3 teen/upper-band corpus stories = 3 stories per band (12 total)
        val extraUpperBandCorpus = listOf(
            buildOriginalCorpusStory(
                id = "corpus_11_14_radio_club",
                title = "The Monsoon Weather Bulletin",
                ageBand = "11-14",
                leadCharacter = "Nikhil",
                supportingCharacter = "Meera",
                themeWord = "bulletin",
                targetWords = 1280
            ),
            buildOriginalCorpusStory(
                id = "corpus_15_18_town_hall",
                title = "Voices at the Bicycle Stand",
                ageBand = "15-18",
                leadCharacter = "Aisha",
                supportingCharacter = "Siddharth",
                themeWord = "survey",
                targetWords = 1580
            ),
            buildOriginalCorpusStory(
                id = "corpus_15_18_mentorship",
                title = "The Evening Study Circle",
                ageBand = "15-18",
                leadCharacter = "Pranav",
                supportingCharacter = "Kavita",
                themeWord = "mentorship",
                targetWords = 1600
            )
        )

        val bandCounts = mutableMapOf("4-6" to 0, "7-10" to 0, "11-14" to 0, "15-18" to 0)
        catalog.stories.forEach { story ->
            val band = catalogAgeBandAssignments.getValue(story.storyId)
            bandCounts[band] = (bandCounts[band] ?: 0) + 1
            val script = director.directDeterministically(story, "English", NarratorPersonalityId.DADI, band)
            val audit = StoryVoiceQualityEvaluator.auditNarrativeQuality(
                story.textForLanguage("English"), story.characters, "English", band, script
            )
            assertTrue("Catalog corpus failed ${story.storyId}: ${audit.issues}", audit.allStructuralChecksPassed)
        }
        extraUpperBandCorpus.forEach { (band, story) ->
            bandCounts[band] = (bandCounts[band] ?: 0) + 1
            val script = director.directDeterministically(story, "English", NarratorPersonalityId.STORY_MASTER, band)
            val audit = StoryVoiceQualityEvaluator.auditNarrativeQuality(
                story.textForLanguage("English"), story.characters, "English", band, script
            )
            assertTrue("Extra corpus failed ${story.storyId}: ${audit.issues}", audit.allStructuralChecksPassed)
        }

        assertEquals(3, bandCounts["4-6"])
        assertEquals(3, bandCounts["7-10"])
        assertEquals(3, bandCounts["11-14"])
        assertEquals(3, bandCounts["15-18"])
    }

    @Test
    fun director_coalescesNarratorSentencesAndAddsContinuationStylePrompt() {
        val multiSentenceStory = StoryRecord(
            storyId = "coalesce_check",
            title = "Courtyard Evening",
            titleHindi = "शाम का आँगन",
            description = "Tests narrator coalescing",
            descriptionHindi = "जाँच",
            ageMin = 4,
            ageMax = 10,
            supportedLanguages = listOf("en"),
            category = StoryCategory.MORAL_VALUES,
            difficulty = "Gentle",
            estimatedDurationMinutes = 5,
            narrationAsset = "tts:coalesce",
            illustrationAssets = emptyList(),
            storyContentEn = "Warm yellow light spilled across the verandah. Sparrows settled quietly inside the neem leaves. Steam floated gently above the brass teapot. Grandfather smiled and said, 'Shall we begin tonight?' Everyone nodded happily beside the cool stone step.",
            storyContentHi = "",
            storyContentHinglish = "",
            characters = listOf("Grandfather"),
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
        val script = director.directDeterministically(multiSentenceStory, "English", NarratorPersonalityId.DADI, "4-6")

        // First 3 narrator sentences coalesce into 1 smooth chunk, dialogue stays separate, closing stays separate => 3 chunks (not 5!)
        assertEquals(3, script.segments.size)
        assertEquals(SpeakerType.NARRATOR, script.segments[0].speakerType)
        assertEquals(SpeakerType.CHARACTER, script.segments[1].speakerType)
        assertEquals(SpeakerType.NARRATOR, script.segments[2].speakerType)
        assertEquals(StoryEmotion.WARM_OPENING, script.segments[0].emotion)
        assertTrue(script.segments[2].emotion != StoryEmotion.WARM_OPENING)

        val openingPrompt = script.segments[0].toGeminiStylePrompt(
            NarratorPersonalityId.DADI, "English", bedtimeMode = false, isStoryOpening = true, isStoryEnding = false
        )
        val middlePrompt = script.segments[1].toGeminiStylePrompt(
            NarratorPersonalityId.DADI, "English", bedtimeMode = false, isStoryOpening = false, isStoryEnding = false
        )
        val endingPrompt = script.segments[2].toGeminiStylePrompt(
            NarratorPersonalityId.DADI, "English", bedtimeMode = false, isStoryOpening = false, isStoryEnding = true
        )
        assertTrue(openingPrompt.contains("Open the story gently"))
        assertTrue(middlePrompt.contains("Continue seamlessly"))
        assertTrue(endingPrompt.contains("warm closure"))
    }

    @Test
    fun player_doesNotDoubleCountPauseDelaysAndPropagatesLearnerIdOnPrefetch() = runTest {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "meeba_continuity_${System.nanoTime()}")
        try {
            val cache = StoryAudioCacheManager(tempDir)
            val seenRequests = mutableListOf<TtsSynthesisRequest>()
            val fakeProvider = object : ExpressiveTtsProvider {
                override val providerType = TtsProviderType.GEMINI_CLOUD_PROXY
                override val displayName = "Continuity Test Proxy"
                override val isNeuralExpressive = true
                override val supportsMultiCharacter = true
                override fun availability() = TtsProviderStatus.Ready
                override suspend fun synthesize(request: TtsSynthesisRequest): Result<TtsSynthesisResult> {
                    seenRequests += request
                    return Result.success(
                        TtsSynthesisResult(
                            audioBytes = ByteArray(16) { request.segment.segmentIndex.toByte() },
                            mimeType = "audio/wav",
                            durationMs = 1000L,
                            providerType = providerType,
                            isNeuralExpressive = true,
                            latencyMs = 10L,
                            characterCount = request.characterCount,
                            estimatedCostUsd = 0.001,
                            honestQualityNote = "Test audio"
                        )
                    )
                }
            }
            val dispatcher = StandardTestDispatcher(testScheduler)
            val backend = ManualCompleteBackend()
            val controller = StoryNarrationPlayerController(
                ttsRouter = ExpressiveTtsRouter(listOf(fakeProvider), cacheManager = cache),
                playbackBackend = backend,
                scope = TestScope(dispatcher),
                skipInterSegmentDelays = false,
                authTokenProvider = { "tok" },
                learnerId = "learner-42"
            )
            controller.updateAiConsent(true)

            val context = ApplicationProvider.getApplicationContext<Context>()
            val piku = StoryWorldRepository.load(context).stories.first { it.storyId == "story_little_bird" }
            val script = director.directDeterministically(piku, "English", NarratorPersonalityId.DADI, "4-6")
            // Confirm second segment has zero pauseBeforeMs on continuous script
            assertEquals(0L, script.segments[1].pauseBeforeMs)

            controller.loadScript(script)
            controller.play()
            // Initial pauseBeforeMs is 120ms for segment 0
            advanceTimeBy(150L)
            advanceUntilIdle()
            assertEquals(0, controller.uiState.value.activeSegmentIndex)
            assertEquals(PlaybackStatus.PLAYING, controller.uiState.value.status)

            // Both play request and prefetched request carry learnerId & totalSegments
            assertTrue(seenRequests.size >= 2)
            assertTrue(seenRequests.all { it.learnerId == "learner-42" && it.totalSegments == script.segments.size })

            // Advance through entire story to final sentence completion
            repeat(script.segments.size) {
                backend.completeCurrent()
                advanceTimeBy(800L)
                advanceUntilIdle()
            }
            assertEquals(PlaybackStatus.COMPLETED, controller.uiState.value.status)
            assertEquals(script.segments.lastIndex, controller.uiState.value.activeSegmentIndex)
            controller.release()
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun qualityEvaluator_flagsShortTruncatedBoilerplateAndLanguageDrift() {
        val badShortStory = StoryRecord(
            storyId = "bad_story",
            title = "Short Fragment",
            titleHindi = "अधूरी कहानी",
            description = "",
            descriptionHindi = "",
            ageMin = 7,
            ageMax = 10,
            supportedLanguages = listOf("en"),
            category = StoryCategory.MORAL_VALUES,
            difficulty = "Gentle",
            estimatedDurationMinutes = 2,
            narrationAsset = "tts:bad",
            illustrationAssets = emptyList(),
            storyContentEn = "Once upon a time a cat walked down the lane and in the next part of our story he saw",
            storyContentHi = "एक समय की बात है a cat walked down the lane",
            storyContentHinglish = "",
            characters = listOf("Moti"),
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
        val enScript = director.directDeterministically(badShortStory, "English", NarratorPersonalityId.DADI, "7-10")
        val enAudit = StoryVoiceQualityEvaluator.auditNarrativeQuality(
            badShortStory.storyContentEn, badShortStory.characters, "English", "7-10", enScript
        )
        assertFalse(enAudit.wordCountInTargetRange)
        assertFalse(enAudit.endsCleanly)
        assertFalse(enAudit.noBoilerplateTransitions)
        assertFalse(enAudit.charactersConsistent)
        assertFalse(enAudit.allStructuralChecksPassed)

        val hiScript = director.directDeterministically(badShortStory, "Hindi", NarratorPersonalityId.NANI, "7-10")
        val hiAudit = StoryVoiceQualityEvaluator.auditNarrativeQuality(
            badShortStory.storyContentHi, badShortStory.characters, "Hindi", "7-10", hiScript
        )
        assertFalse(hiAudit.languageConsistent)
        assertFalse(hiAudit.noBoilerplateTransitions)
    }

    @Test
    fun bedtimeMode_staysCalmOnLongFormExpandedStories() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val catalog = StoryWorldRepository.load(context)
        catalog.stories.forEach { story ->
            val bedtimeScript = director.directDeterministically(
                story = story,
                language = "Hindi",
                narratorId = NarratorPersonalityId.NANI,
                ageBand = "4-6",
                bedtimeMode = true
            )
            assertTrue("Energy exceeded in ${story.storyId}", bedtimeScript.segments.all { it.energyLevel <= 0.35f })
            assertTrue("SUSPENSE/ACTION leaked in ${story.storyId}", bedtimeScript.segments.none { it.emotion == StoryEmotion.SUSPENSE || it.emotion == StoryEmotion.ACTION })
            assertTrue("Bedtime pause too short in ${story.storyId}", bedtimeScript.segments.all { it.pauseAfterMs >= 650L })
        }
    }

    private fun buildOriginalCorpusStory(
        id: String,
        title: String,
        ageBand: String,
        leadCharacter: String,
        supportingCharacter: String,
        themeWord: String,
        targetWords: Int
    ): Pair<String, StoryRecord> {
        val openings = listOf(
            "After final period on a breezy August afternoon, $leadCharacter spread three neat sheets of graph paper across the verandah table beside a glass of spiced buttermilk.",
            "Earlier that week, $supportingCharacter had asked why so many campus projects sounded exciting on posters yet struggled to survive past the very first rainy Tuesday.",
            "Instead of dismissing the question, $leadCharacter drafted a candid $themeWord connecting real student observations with calm, measurable schedules."
        )
        val bodyParagraphs = (1..62).map { idx ->
            when (idx % 4) {
                0 -> "During round $idx of reviewing notes near the neem courtyard, $leadCharacter noticed how clearly stating one concrete constraint stopped small misunderstandings from growing sharper before Friday's meeting."
                1 -> "$supportingCharacter tilted the clipboard thoughtfully toward the sunlight and pointed out detail number $idx inside their shared ledger, noting how listening calmly invited quieter voices forward."
                2 -> "Every teammate appreciated that step $idx relied on honest observation rather than dramatic claims, giving seniors and younger classmates alike a practical rhythm they could follow."
                else -> "By afternoon check-in number $idx beside the library noticeboard, small tweaks to timing, signage, and turn-taking kept the whole initiative steady, welcoming, and grounded in respect."
            }
        }
        val dialogue = "$supportingCharacter smiled warmly near the courtyard bench and asked, 'How did this stay calm when two schedules collided?' $leadCharacter answered clearly, 'Because we summarized both sides first and tested one fair step together.'"
        val closing = "Months later, future student teams still referenced the tidy half-page summary pinned beside the bulletin board — quiet proof that thoughtful preparation, attentive listening, and dignified dialogue build trust long after any single school term closes."

        val combined = buildString {
            append(openings.joinToString(" "))
            append(" ")
            append(dialogue)
            for (para in bodyParagraphs) {
                if (trim().split(Regex("\\s+")).size >= targetWords - 45) break
                append(" ")
                append(para)
            }
            append(" ")
            append(closing)
        }
        val story = StoryRecord(
            storyId = id,
            title = title,
            titleHindi = title,
            description = "Representative corpus story for $ageBand",
            descriptionHindi = "प्रतिनिधि कहानी",
            ageMin = if (ageBand == "11-14") 11 else 15,
            ageMax = if (ageBand == "11-14") 14 else 18,
            supportedLanguages = listOf("en"),
            category = StoryCategory.LEADERSHIP_PROBLEM_SOLVING,
            difficulty = "Stretch",
            estimatedDurationMinutes = 12,
            narrationAsset = "tts:$id",
            illustrationAssets = emptyList(),
            storyContentEn = combined,
            storyContentHi = "",
            storyContentHinglish = "",
            characters = listOf(leadCharacter, supportingCharacter),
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
        return ageBand to story
    }

    private class ManualCompleteBackend : StoryPlaybackBackend {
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
