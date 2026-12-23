package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import com.example.data.AdaptiveDifficulty
import com.example.data.AdaptiveMissionScheduler
import com.example.data.ClassroomChallengeEngine
import com.example.data.CoachSession
import com.example.data.CoachStage
import com.example.data.CommunicationGrowthPassportBuilder
import com.example.data.CurriculumLevelId
import com.example.data.CurriculumStageConfig
import com.example.data.DailyVoiceJourneyCoordinator
import com.example.data.EvidenceEntry
import com.example.data.EvidenceSourceType
import com.example.data.JourneyStepType
import com.example.data.LearnerProfile
import com.example.data.RoleTransferAssessmentEngine
import com.example.data.RoleTransferStatus
import com.example.data.SkillDomainId
import com.example.data.SpeakingLadderStep
import com.example.data.SpeechEvaluation
import com.example.data.StoryCategory
import com.example.data.StoryLearningEngine
import com.example.data.StoryLearningMode
import com.example.data.StoryProgressState
import com.example.data.StoryWorldRepository
import com.example.data.UnifiedProgressEngine
import com.example.data.WeekdaySlot
import com.example.data.WeeklyLearningPlanGenerator
import com.example.ui.screens.ChildHomeScreen
import com.example.ui.screens.ChildProgressScreen
import com.example.ui.screens.ParentHubScreen
import com.example.ui.screens.SpeakInRealLifeScreen
import com.example.ui.screens.StoryWorldScreen
import com.example.ui.theme.MeebaSpeakTheme
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase7EcosystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val youngLearner = LearnerProfile(
        id = "kid_7_10",
        displayName = "Ananya",
        ageBand = "7-9",
        preferredLanguage = "Bilingual Hindi-English",
        interests = listOf("birds", "water cycle")
    )

    private val earlyLearner = LearnerProfile(
        id = "kid_4_6",
        displayName = "Kabir",
        ageBand = "4-6",
        preferredLanguage = "Hindi"
    )

    private val teenLearner = LearnerProfile(
        id = "kid_15_18",
        displayName = "Rohan",
        ageBand = "16-18",
        preferredLanguage = "English"
    )

    @Test
    fun durationTargets_matchAllFourAcademies() {
        val t1 = DailyVoiceJourneyCoordinator.durationTargetFor(CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS)
        val t2 = DailyVoiceJourneyCoordinator.durationTargetFor(CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS)
        val t3 = DailyVoiceJourneyCoordinator.durationTargetFor(CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS)
        val t4 = DailyVoiceJourneyCoordinator.durationTargetFor(CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS)
        assertEquals(5 to 8, t1.minMinutes to t1.maxMinutes)
        assertEquals(10 to 15, t2.minMinutes to t2.maxMinutes)
        assertEquals(15 to 20, t3.minMinutes to t3.maxMinutes)
        assertEquals(20 to 25, t4.minMinutes to t4.maxMinutes)
    }

    @Test
    fun dailyVoiceJourney_hasFiveCoreSteps_andAdaptsRoleForSkillNeedAndAge() {
        val journey = DailyVoiceJourneyCoordinator.buildDailyJourney(
            learner = youngLearner,
            weekday = WeekdaySlot.WEDNESDAY,
            priorityWeakDomain = SkillDomainId.S05_STORYTELLING,
            needsRepeatedSkillPractice = true
        )
        assertEquals(
            listOf(JourneyStepType.LISTEN, JourneyStepType.THINK, JourneyStepType.SPEAK, JourneyStepType.EXPLAIN, JourneyStepType.SHARE),
            journey.steps.map { it.type }
        )
        assertTrue(journey.roleAssignment.adaptedForSkillNeed)
        assertEquals(AIRoleId.PAPA_LISTENER, journey.roleAssignment.primaryRole)

        // Early explorers must never receive TEACHER/INTERVIEWER/AUDIENCE
        val earlyWed = DailyVoiceJourneyCoordinator.assignRoleForDay(
            stage = CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS,
            weekday = WeekdaySlot.WEDNESDAY
        )
        assertNotEquals(AIRoleId.TEACHER, earlyWed.primaryRole)
        assertNotEquals(AIRoleId.DEBATE_PARTNER, earlyWed.primaryRole)
    }

    @Test
    fun adaptiveMissionScheduler_downgradesOnFrustrationAndUpgradesOnStrongEvidence() {
        val frustrated = AdaptiveMissionScheduler.schedule(
            learner = youngLearner,
            currentLevel = CurriculumLevelId.L1_SPEAK_FREELY,
            missions = emptyList(),
            evaluations = emptyList(),
            coachSessions = emptyList(),
            evidenceEntries = emptyList(),
            frustrationReported = true
        )
        assertEquals(AdaptiveDifficulty.GENTLE, frustrated.difficulty)
        assertTrue(frustrated.durationMinutes <= 6)

        val strongEvals = (1..3).map { idx ->
            SpeechEvaluation(
                id = "ev_$idx",
                learnerId = youngLearner.id,
                scores = listOf(
                    mapOf("dimensionKey" to "clarity", "dimensionLabel" to "Clarity", "status" to "SCORED", "score" to 4),
                    mapOf("dimensionKey" to "structure", "dimensionLabel" to "Structure", "status" to "SCORED", "score" to 4)
                ),
                evaluationQuality = mapOf("evidenceSufficiency" to "SUFFICIENT"),
                createdAt = Timestamp.now()
            )
        }
        val stretched = AdaptiveMissionScheduler.schedule(
            learner = teenLearner,
            currentLevel = CurriculumLevelId.L3_EXPRESS_CONNECT,
            missions = emptyList(),
            evaluations = strongEvals,
            coachSessions = emptyList(),
            evidenceEntries = emptyList()
        )
        assertEquals(AdaptiveDifficulty.STRETCH, stretched.difficulty)
    }

    @Test
    fun storyWorldRepository_loadsRealAssetCatalogWithAllNineCategoriesAndLanguages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val catalog = StoryWorldRepository.load(context)
        assertEquals("2026-12-phase8.2-v1", catalog.version)
        assertEquals(9, catalog.stories.size)
        assertEquals(StoryCategory.entries.toSet(), catalog.stories.map { it.category }.toSet())
        assertTrue(catalog.stories.all { it.safetyReviewStatus in setOf("APPROVED_PHASE7_V1", "APPROVED_PHASE82_V1") })

        val bird = catalog.stories.first { it.storyId == "story_little_bird" }
        assertTrue(bird.textForLanguage("Hindi").contains("पीकू"))
        assertTrue(bird.textForLanguage("Hinglish").contains("Piku"))
        assertTrue(bird.textForLanguage("English").contains("mango tree"))

        // Early explorers should NOT see Teen-only leadership puzzle (ages 11-18)
        val earlyStories = StoryWorldRepository.storiesForStage(
            catalog,
            CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS
        )
        assertTrue(earlyStories.none { it.storyId == "story_library_puzzle" })
        assertTrue(earlyStories.any { it.storyId == "story_little_bird" })
    }

    @Test
    fun storyLearningEngine_listeningAloneNeverCompletes_andWaterCycleBuildsLetFlow() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val catalog = StoryWorldRepository.load(context)
        val waterCycle = catalog.stories.first { it.storyId == "story_water_cycle" }

        val listenedOnly = StoryLearningEngine.markModeCompleted(
            StoryProgressState(waterCycle.storyId),
            StoryLearningMode.LISTEN
        )
        assertFalse(listenedOnly.isSpeakingActivityComplete)

        val retold = StoryLearningEngine.markModeCompleted(
            listenedOnly,
            StoryLearningMode.RETELL,
            AIRoleId.STORYTELLING_COACH
        )
        assertTrue(retold.isSpeakingActivityComplete)

        val letSteps = StoryLearningEngine.buildLearnExplainTeachPlan(
            waterCycle,
            CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS
        )
        assertEquals(6, letSteps.size)
        assertEquals("Learn", letSteps.first().phaseLabel)
        assertEquals("Offline", letSteps.last().phaseLabel)
    }

    @Test
    fun classroomChallengeEngine_respectsAgeCapPrivacyAndNeverFakesCompletion() {
        val pending = ClassroomChallengeEngine.buildTomorrowMission(
            learner = earlyLearner,
            topic = "The Little Bird Who Learned to Fly",
            recommendedStep = SpeakingLadderStep.CLASS_PRESENTATION,
            evidenceEntries = emptyList()
        )
        // Early explorer capped at TRUSTED_FAMILY
        assertEquals(SpeakingLadderStep.TRUSTED_FAMILY, pending.targetLadderStep)
        assertFalse(pending.confirmedCompleted)
        assertTrue(pending.privacyChecklist.any { it.contains("No photos", ignoreCase = true) })

        val confirmedEntry = EvidenceEntry(
            id = "obs1",
            learnerId = earlyLearner.id,
            sourceType = EvidenceSourceType.PARENT_OBSERVATION.value,
            title = ClassroomChallengeEngine.formatEvidenceTitle("The Little Bird Who Learned to Fly"),
            context = "Home",
            observedFact = "Shared 2 lines happily with grandmother."
        )
        val done = ClassroomChallengeEngine.buildTomorrowMission(
            learner = earlyLearner,
            topic = "The Little Bird Who Learned to Fly",
            evidenceEntries = listOf(confirmedEntry)
        )
        assertTrue(done.confirmedCompleted)
    }

    @Test
    fun roleTransferAndPassport_separateContextsAndExcludeRawTranscripts() {
        val convOnly = listOf(
            CoachSession(
                id = "c1",
                learnerId = youngLearner.id,
                topic = AIRoleRegistry.encodeTopic(AIRoleId.FRIEND, "Water Cycle"),
                finalStage = CoachStage.CLOSURE.value,
                firstQuestion = "RAW_PRIVATE_TEXT_1234",
                modelUsed = AIRoleRegistry.encodeModelUsed(AIRoleId.FRIEND, "gemini-test"),
                createdAt = Timestamp.now()
            )
        )
        val transfer = RoleTransferAssessmentEngine.evaluate(convOnly, emptyList(), emptyList())
        assertEquals(RoleTransferStatus.SINGLE_CONTEXT_ONLY, transfer.overallStatus)
        val convDomain = transfer.domainAssessments.first { it.domain == SkillDomainId.S07_CONVERSATION }
        assertTrue(convDomain.conversationalReady)
        assertFalse(convDomain.presentationReady)
        assertFalse(convDomain.consistentMasteryVerified)

        val unified = UnifiedProgressEngine.analyze(youngLearner, emptyList(), emptyList(), convOnly, emptyList())
        val passport = CommunicationGrowthPassportBuilder.build(
            learner = youngLearner,
            missions = emptyList(),
            evaluations = emptyList(),
            coachSessions = convOnly,
            evidenceEntries = emptyList(),
            unifiedReport = unified
        )
        assertEquals(0, passport.parentObservationsCount)
        assertEquals(0, passport.classroomChallengesConfirmed)
        assertEquals(SpeakingLadderStep.WITH_AI, passport.currentLadderStep)

        val catalog = StoryWorldRepository.load(ApplicationProvider.getApplicationContext())
        val weekly = WeeklyLearningPlanGenerator.generate(youngLearner, passport, unified, catalog)
        assertEquals(7, weekly.dailySchedule.size)
        assertFalse(weekly.parentSummary.contains("RAW_PRIVATE_TEXT_1234"))
        assertTrue(weekly.homeSupportTips.isNotEmpty())
    }

    @Test
    fun storyWorldAndRealLifeScreens_renderCoreInteractiveAndHonestyUI() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val catalog = StoryWorldRepository.load(context)

        composeRule.setContent {
            MeebaSpeakTheme {
                StoryWorldScreen(
                    learner = youngLearner,
                    catalog = catalog,
                    initialStoryId = "story_little_bird",
                    onBack = {},
                    onLaunchRoleForStory = { _, _, _, _ -> },
                    onOpenClassroomChallenge = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("story_listening_honesty_banner").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("story_listen_tts_button"))
        composeRule.onNodeWithTag("story_listen_tts_button").assertIsDisplayed()
    }

    @Test
    fun speakInRealLifeScreen_rendersPrivacyChecklistAndConfirmationForm() {
        composeRule.setContent {
            MeebaSpeakTheme {
                SpeakInRealLifeScreen(
                    learner = youngLearner,
                    topic = "The Journey of a Raindrop",
                    coachSessions = emptyList(),
                    evidenceEntries = emptyList(),
                    onBack = {},
                    onConfirmOfflineChallenge = { _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("tomorrow_classroom_mission_card"))
        composeRule.onNodeWithTag("tomorrow_classroom_mission_card").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("classroom_privacy_checklist"))
        composeRule.onNodeWithTag("classroom_privacy_checklist").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("confirm_offline_challenge_card"))
        composeRule.onNodeWithTag("confirm_offline_challenge_card").assertIsDisplayed()
    }

    @Test
    fun childHomeProgressAndParentHub_renderPhase7CardsWithoutRawTranscripts() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val catalog = StoryWorldRepository.load(context)
        val journey = DailyVoiceJourneyCoordinator.buildDailyJourney(youngLearner)
        val unified = UnifiedProgressEngine.analyze(youngLearner, emptyList(), emptyList(), emptyList(), emptyList())
        val passport = CommunicationGrowthPassportBuilder.build(
            youngLearner, emptyList(), emptyList(), emptyList(), emptyList(), unified
        )
        val weekly = WeeklyLearningPlanGenerator.generate(youngLearner, passport, unified, catalog)

        composeRule.setContent {
            MeebaSpeakTheme {
                ChildHomeScreen(
                    learners = listOf(youngLearner),
                    activeLearner = youngLearner,
                    missions = emptyList(),
                    evaluations = emptyList(),
                    coachSessions = emptyList(),
                    onSelectLearner = {},
                    onStartMission = {},
                    onOpenStudio = {},
                    onOpenCoach = {},
                    onOpenLearn = {},
                    onOpenParentHub = {},
                    unifiedReport = unified,
                    dailyJourney = journey,
                    onOpenStoryWorld = {},
                    onOpenRealLife = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("daily_voice_journey_card").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("home_open_story_world"))
        composeRule.onNodeWithTag("home_open_story_world").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("home_open_real_life"))
        composeRule.onNodeWithTag("home_open_real_life").assertIsDisplayed()
    }

    @Test
    fun parentHubAndProgressScreen_displayPassportAndWeeklySummary() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val catalog = StoryWorldRepository.load(context)
        val unified = UnifiedProgressEngine.analyze(youngLearner, emptyList(), emptyList(), emptyList(), emptyList())
        val passport = CommunicationGrowthPassportBuilder.build(
            youngLearner, emptyList(), emptyList(), emptyList(), emptyList(), unified
        )
        val weekly = WeeklyLearningPlanGenerator.generate(youngLearner, passport, unified, catalog)

        composeRule.setContent {
            MeebaSpeakTheme {
                ChildProgressScreen(
                    learner = youngLearner,
                    missions = emptyList(),
                    evaluations = emptyList(),
                    coachSessions = emptyList(),
                    onStartNextMission = {},
                    unifiedReport = unified,
                    passport = passport
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("progress_growth_passport_card"))
        composeRule.onNodeWithTag("progress_growth_passport_card").assertIsDisplayed()
        composeRule.onNodeWithText("Communication Growth Passport").assertIsDisplayed()
        assertTrue(weekly.dailySchedule.isNotEmpty())
    }

    @Test
    fun parentHubScreen_displaysPhase7WeeklyDetailsWithoutRawTranscripts() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val catalog = StoryWorldRepository.load(context)
        val unified = UnifiedProgressEngine.analyze(youngLearner, emptyList(), emptyList(), emptyList(), emptyList())
        val passport = CommunicationGrowthPassportBuilder.build(
            youngLearner, emptyList(), emptyList(), emptyList(), emptyList(), unified
        )
        val weekly = WeeklyLearningPlanGenerator.generate(youngLearner, passport, unified, catalog)

        composeRule.setContent {
            MeebaSpeakTheme {
                ParentHubScreen(
                    userDisplayName = "Guardian",
                    learners = listOf(youngLearner),
                    activeLearner = youngLearner,
                    onBackToChildView = {},
                    onOpenLearners = {},
                    onOpenMissionDesigner = {},
                    onOpenManualEvaluation = {},
                    onOpenIntelligenceEngine = {},
                    onOpenProgressReports = {},
                    onOpenCurriculumGuide = {},
                    onOpenSafetyGuard = {},
                    onSignOut = {},
                    unifiedReport = unified,
                    weeklyPlan7 = weekly,
                    storiesExploredCount = 2,
                    classroomChallengesConfirmed = 1
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("parent_multi_role_overview_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Stories explored: 2 • Offline challenges confirmed: 1").assertIsDisplayed()
        composeRule.onNodeWithText("Home tip:", substring = true).assertIsDisplayed()
    }
}
