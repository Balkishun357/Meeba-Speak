package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.ai.RolePromptFactory
import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import com.example.data.CurriculumStageConfig.CurriculumStage
import com.example.data.FoundationCurriculumBatch1
import com.example.data.FoundationLesson
import com.example.data.LearnerProfile
import com.example.data.PracticeEvidenceTier
import com.example.data.RoleSessionPhase
import com.example.data.RoleTurnRequest
import com.example.data.SkillDomainId
import com.example.data.SpeechEvaluation
import com.example.ui.screens.ChildLearnScreen
import com.example.ui.screens.ChildMissionPlayerScreen
import com.example.ui.screens.CurriculumScreen
import com.example.ui.theme.MeebaSpeakTheme
import com.google.firebase.Timestamp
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
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FoundationBatch1Test {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun learner(id: String, name: String, band: String, lang: String = "English") =
        LearnerProfile(
            id = id,
            displayName = name,
            ageBand = band,
            grade = if (band == "4-6") "KG" else "Grade 3",
            preferredLanguage = lang
        )

    private fun hasDevanagari(text: String): Boolean =
        text.any { it in '\u0900'..'\u097F' }

    @Test
    fun batch1ContainsExact40TrilingualLessonsAcrossLittleAndYoungSpeakers() {
        val little = FoundationCurriculumBatch1.lessonsForStage(CurriculumStage.EARLY_EXPLORERS)
        val young = FoundationCurriculumBatch1.lessonsForStage(CurriculumStage.YOUNG_STORYTELLERS)

        assertEquals(20, little.size)
        assertEquals(20, young.size)
        assertEquals(40, FoundationCurriculumBatch1.allLessons.size)
        assertEquals((1..20).map { "LS-${it.toString().padStart(2, '0')}" }, little.map { it.lessonId })
        assertEquals((1..20).map { "YS-${it.toString().padStart(2, '0')}" }, young.map { it.lessonId })

        (1..4).forEach { week ->
            assertEquals(5, FoundationCurriculumBatch1.lessonsForStageAndWeek(CurriculumStage.EARLY_EXPLORERS, week).size)
            assertEquals(5, FoundationCurriculumBatch1.lessonsForStageAndWeek(CurriculumStage.YOUNG_STORYTELLERS, week).size)
            assertNotNull(FoundationCurriculumBatch1.weekSummary(CurriculumStage.EARLY_EXPLORERS, week))
            assertNotNull(FoundationCurriculumBatch1.weekSummary(CurriculumStage.YOUNG_STORYTELLERS, week))
        }

        assertTrue(FoundationCurriculumBatch1.supportsStage(CurriculumStage.EARLY_EXPLORERS))
        assertTrue(FoundationCurriculumBatch1.supportsStage(CurriculumStage.YOUNG_STORYTELLERS))
        assertFalse(FoundationCurriculumBatch1.supportsStage(CurriculumStage.RISING_SPEAKERS))
        assertFalse(FoundationCurriculumBatch1.supportsStage(CurriculumStage.FUTURE_LEADERS))
        assertNull(FoundationCurriculumBatch1.stageOutcomeSummary(CurriculumStage.RISING_SPEAKERS))

        little.forEach { lesson ->
            assertTrue("Little Speakers duration must be 5–8 min for ${lesson.lessonId}", lesson.estimatedMinutes in 5..8)
        }
        young.forEach { lesson ->
            assertTrue("Young Speakers duration must be 10–15 min for ${lesson.lessonId}", lesson.estimatedMinutes in 10..15)
        }

        FoundationCurriculumBatch1.allLessons.forEach { lesson ->
            assertTrue("${lesson.lessonId} objective blank", lesson.objective.isNotBlank())
            assertTrue("${lesson.lessonId} parent offline activity blank", lesson.parentOfflineActivity.isNotBlank())
            assertTrue("${lesson.lessonId} non-mastery rule blank", lesson.nonMasteryRule.isNotBlank())
            assertTrue("${lesson.lessonId} guided prompts empty", lesson.guidedPracticePrompts.isNotEmpty())
            assertTrue("${lesson.lessonId} follow-up questions empty", lesson.followUpQuestions.isNotEmpty())

            listOf(
                lesson.demonstrationOrIntro,
                lesson.coachOpening,
                lesson.listenAndRepeatModel,
                lesson.independentChallenge
            ).forEach { set ->
                assertTrue("${lesson.lessonId} english blank", set.english.isNotBlank())
                assertTrue("${lesson.lessonId} hindi missing Devanagari", hasDevanagari(set.hindi))
                assertTrue("${lesson.lessonId} hinglish blank", set.hinglish.isNotBlank())
            }
        }
    }

    @Test
    fun batch1KeyLessonsResolveDrawablesListeningPassagesAndSafetyBoundaries() {
        val ls10 = FoundationCurriculumBatch1.lessonById("LS-10")
        val ys10 = FoundationCurriculumBatch1.lessonById("YS-10")
        assertNotNull(ls10)
        assertNotNull(ys10)
        assertNotNull(FoundationCurriculumBatch1.resolvePictureDrawable(ls10!!.pictureDrawableKey))
        assertNotNull(FoundationCurriculumBatch1.resolvePictureDrawable(ys10!!.pictureDrawableKey))

        val ls16 = FoundationCurriculumBatch1.lessonById("LS-16")
        val ys16 = FoundationCurriculumBatch1.lessonById("YS-16")
        val ysPassage = ys16?.listeningPassage
        assertNotNull(ls16?.listeningPassage)
        assertNotNull(ysPassage)
        assertTrue(ysPassage!!.english.contains("Rohan went to the park"))
        assertTrue(ysPassage.english.contains("played football with his friends"))

        val ls19 = FoundationCurriculumBatch1.lessonById("LS-19")!!
        val ys09 = FoundationCurriculumBatch1.lessonById("YS-09")!!
        assertTrue(ls19.safetyNotes.joinToString(" ").contains("address", ignoreCase = true))
        assertTrue(ys09.safetyNotes.joinToString(" ").contains("address", ignoreCase = true))

        val ys14 = FoundationCurriculumBatch1.lessonById("YS-14")!!
        assertTrue(ys14.safetyNotes.joinToString(" ").contains("therapist", ignoreCase = true))
        assertTrue(ys14.correctiveCoachingRule.contains("diagnose", ignoreCase = true))
    }

    @Test
    fun masteryRuleRequiresTwoSeparateOccasionsOfSufficientIndependentEvidence() {
        val day1 = Timestamp(Date(1_700_000_000_000L))
        val day2 = Timestamp(Date(1_700_100_000_000L))

        fun eval(id: String, day: Timestamp, sufficiency: String, tier: PracticeEvidenceTier) = SpeechEvaluation(
            id = id,
            missionId = "LS-01",
            rubricId = "RUB-L1-01",
            activityInstructions = "LS-01 My Name Is...",
            evaluationQuality = mapOf(
                "evidenceSufficiency" to sufficiency,
                "evidenceTier" to tier.code
            ),
            createdAt = day
        )

        // Single attempt never grants mastery
        assertFalse(
            FoundationCurriculumBatch1.hasMetLessonMasteryRule(
                "LS-01",
                listOf(eval("e1", day1, "SUFFICIENT", PracticeEvidenceTier.INDEPENDENT))
            )
        )

        // Guided / Imitation evidence never grants mastery even on 2 separate days
        assertFalse(
            FoundationCurriculumBatch1.hasMetLessonMasteryRule(
                "LS-01",
                listOf(
                    eval("e1", day1, "SUFFICIENT", PracticeEvidenceTier.GUIDED),
                    eval("e2", day2, "SUFFICIENT", PracticeEvidenceTier.GUIDED)
                )
            )
        )
        assertFalse(
            FoundationCurriculumBatch1.hasMetLessonMasteryRule(
                "LS-01",
                listOf(
                    eval("e1", day1, "SUFFICIENT", PracticeEvidenceTier.IMITATION),
                    eval("e2", day2, "SUFFICIENT", PracticeEvidenceTier.IMITATION)
                )
            )
        )

        // Insufficient evidence never grants mastery
        assertFalse(
            FoundationCurriculumBatch1.hasMetLessonMasteryRule(
                "LS-01",
                listOf(
                    eval("e1", day1, "INSUFFICIENT", PracticeEvidenceTier.INDEPENDENT),
                    eval("e2", day2, "INSUFFICIENT", PracticeEvidenceTier.INDEPENDENT)
                )
            )
        )

        // Same day 2 attempts never grants mastery
        assertFalse(
            FoundationCurriculumBatch1.hasMetLessonMasteryRule(
                "LS-01",
                listOf(
                    eval("e1", day1, "SUFFICIENT", PracticeEvidenceTier.INDEPENDENT),
                    eval("e2", day1, "SUFFICIENT", PracticeEvidenceTier.INDEPENDENT)
                )
            )
        )

        // 2 separate days of sufficient independent evidence meets mastery rule
        assertTrue(
            FoundationCurriculumBatch1.hasMetLessonMasteryRule(
                "LS-01",
                listOf(
                    eval("e1", day1, "SUFFICIENT", PracticeEvidenceTier.INDEPENDENT),
                    eval("e2", day2, "SUFFICIENT", PracticeEvidenceTier.INDEPENDENT)
                )
            )
        )
    }

    @Test
    fun coachingAndLivePromptsPropagateBatch1Rules() {
        val ls01 = FoundationCurriculumBatch1.lessonById("LS-01")!!
        val contextText = FoundationCurriculumBatch1.toCoachMissionContext(ls01)
        assertTrue(contextText.contains("LS-01"))
        assertTrue(contextText.contains("thinking time", ignoreCase = true))
        assertTrue(contextText.contains("1-2 gentle tips", ignoreCase = true))

        val turnPrompt = RolePromptFactory.buildTurnPrompt(
            request = RoleTurnRequest(
                roleId = AIRoleId.COACH,
                phase = RoleSessionPhase.FOLLOW_UP_TURN,
                ageBand = "4-6",
                preferredLanguage = "Hindi",
                topic = ls01.title,
                learningObjective = ls01.objective,
                targetSkillDomain = SkillDomainId.S01_SPEAKING_FUNDAMENTALS,
                missionContext = contextText,
                priorQuestions = listOf("What is your name?"),
                childResponses = listOf("मेरा नाम आर्या है")
            ),
            learnerName = "Aarya"
        )
        assertTrue(turnPrompt.contains("FOUNDATION BATCH 1"))
        assertTrue(turnPrompt.contains("लड़का/लड़की"))
        assertTrue(turnPrompt.contains("1–2 gentle tips"))

        val liveInstruction = RolePromptFactory.buildLiveConversationSystemInstruction(
            role = AIRoleRegistry.roleById(AIRoleId.COACH),
            stage = CurriculumStage.EARLY_EXPLORERS,
            learnerName = "Aarya",
            topic = ls01.title,
            learningObjective = ls01.objective,
            preferredLanguage = "Hinglish",
            missionContext = contextText
        )
        assertTrue(liveInstruction.contains("thinking time", ignoreCase = true))
        assertTrue(liveInstruction.contains("1–2 gentle suggestions", ignoreCase = true))
        assertTrue(liveInstruction.contains("single-word name", ignoreCase = true))
    }

    @Test
    fun childLearnScreenDisplaysAndLaunchesWeek1To4FoundationLessonsForLittleAndYoungSpeakers() {
        val little = learner("l1", "Aarav", "4-6")
        var launchedPlanId: String? = null
        var coachLesson: FoundationLesson? = null

        composeTestRule.setContent {
            MeebaSpeakTheme {
                ChildLearnScreen(
                    learner = little,
                    onLaunchMission = { launchedPlanId = it.foundationLessonId },
                    onOpenCoachWithTopic = {},
                    onOpenCoachLesson = { coachLesson = it }
                )
            }
        }

        // Core skill tracks stay immediately visible (preserves ChildUiRedesignTest contract)
        composeTestRule.onNodeWithTag("learn_skill_s01").assertIsDisplayed()

        composeTestRule.onNodeWithTag("child_learn_list")
            .performScrollToNode(hasTestTag("learn_week_chip_1"))
        composeTestRule.onNodeWithTag("learn_week_chip_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("learn_week_chip_2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("learn_week_chip_3").assertIsDisplayed()
        composeTestRule.onNodeWithTag("learn_week_chip_4").assertIsDisplayed()

        composeTestRule.onNodeWithTag("child_learn_list")
            .performScrollToNode(hasTestTag("foundation_lesson_LS-01"))
        composeTestRule.onNodeWithTag("foundation_launch_LS-01").performClick()
        assertEquals("LS-01", launchedPlanId)

        composeTestRule.onNodeWithTag("foundation_coach_LS-01").performClick()
        assertEquals("LS-01", coachLesson?.lessonId)

        // Switch to Week 2 -> exposes LS-10 (Describe a Picture)
        composeTestRule.onNodeWithTag("child_learn_list")
            .performScrollToNode(hasTestTag("learn_week_chip_2"))
        composeTestRule.onNodeWithTag("learn_week_chip_2").performClick()
        composeTestRule.onNodeWithTag("child_learn_list")
            .performScrollToNode(hasTestTag("foundation_lesson_LS-10"))
        composeTestRule.onNodeWithTag("foundation_lesson_LS-10").assertIsDisplayed()
    }

    @Test
    fun childLearnScreenSwitchesToYoungSpeakersWeek4Lessons() {
        val young = learner("l2", "Meera", "7-9")
        composeTestRule.setContent {
            MeebaSpeakTheme {
                ChildLearnScreen(
                    learner = young,
                    onLaunchMission = {},
                    onOpenCoachWithTopic = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("child_learn_list")
            .performScrollToNode(hasTestTag("learn_week_chip_4"))
        composeTestRule.onNodeWithTag("learn_week_chip_4").performClick()
        composeTestRule.onNodeWithTag("child_learn_list")
            .performScrollToNode(hasTestTag("foundation_lesson_YS-16"))
        composeTestRule.onNodeWithTag("foundation_lesson_YS-16").assertIsDisplayed()
    }

    @Test
    fun missionPlayerRendersPicturePromptTrilingualChipsThreeTierFlowAndMasteryNotice() {
        val little = learner("l1", "Aarav", "4-6")
        val ls10Plan = FoundationCurriculumBatch1.toChildMissionPlan(
            FoundationCurriculumBatch1.lessonById("LS-10")!!,
            little
        )

        composeTestRule.setContent {
            MeebaSpeakTheme {
                ChildMissionPlayerScreen(
                    learner = little,
                    plan = ls10Plan,
                    onBack = {},
                    onOpenSpeakingStudio = {},
                    onOpenSpeakingCoach = {}
                )
            }
        }

        // Step 0 -> Next -> Step 1 (Instructions)
        composeTestRule.onNodeWithTag("mission_next_step").performClick()
        composeTestRule.onNodeWithTag("mission_picture_prompt").assertIsDisplayed()
        composeTestRule.onNodeWithTag("mission_lang_chip_hinglish").assertIsDisplayed()
        composeTestRule.onNodeWithTag("mission_lang_chip_hinglish").performClick()
        composeTestRule.onNodeWithTag("mission_hear_model_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("3-Step Speaking Path").performScrollTo().assertIsDisplayed()

        // Step 2 (Prep + Home practice activity)
        composeTestRule.onNodeWithTag("mission_next_step").performClick()
        composeTestRule.onNodeWithTag("mission_parent_offline_card").performScrollTo().assertIsDisplayed()

        // Step 3 (Ready + PracticeEvidenceTier selector + non-mastery disclaimer)
        composeTestRule.onNodeWithTag("mission_next_step").performClick()
        composeTestRule.onNodeWithTag("mission_tier_chip_imitation").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("mission_tier_chip_guided").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("mission_tier_chip_independent").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("mission_mastery_policy_note").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun missionPlayerDisplaysYs16ListeningPassageCard() {
        val young = learner("l2", "Riya", "7-9")
        val ys16Plan = FoundationCurriculumBatch1.toChildMissionPlan(
            FoundationCurriculumBatch1.lessonById("YS-16")!!,
            young
        )

        composeTestRule.setContent {
            MeebaSpeakTheme {
                ChildMissionPlayerScreen(
                    learner = young,
                    plan = ys16Plan,
                    onBack = {},
                    onOpenSpeakingStudio = {},
                    onOpenSpeakingCoach = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("mission_next_step").performClick()
        composeTestRule.onNodeWithTag("mission_listening_passage").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("mission_hear_passage_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun curriculumScreenDisplaysBatch1FoundationSummaryCard() {
        composeTestRule.setContent {
            MeebaSpeakTheme {
                CurriculumScreen()
            }
        }

        composeTestRule.onNodeWithTag("curriculum_list")
            .performScrollToNode(hasTestTag("curriculum_batch1_card"))
        composeTestRule.onNodeWithTag("curriculum_batch1_card").assertIsDisplayed()
    }
}
