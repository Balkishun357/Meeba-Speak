package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.example.data.CurriculumStageConfig
import com.example.data.CurriculumStageConfig.CurriculumStage
import com.example.data.LearnerProfile
import com.example.ui.designsystem.MeebaAgeTheme
import com.example.ui.designsystem.MeebaTypography
import com.example.ui.screens.ChildHomeScreen
import com.example.ui.screens.ChildLearnScreen
import com.example.ui.screens.ChildProgressScreen
import com.example.ui.screens.ChildRewardsScreen
import com.example.ui.theme.DevanagariFontFamily
import com.example.ui.theme.FredokaFontFamily
import com.example.ui.theme.MeebaSpeakTheme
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
class ChildUiRedesignTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun sampleLearner(id: String, name: String, band: String, lang: String = "English") =
        LearnerProfile(
            id = id,
            displayName = name,
            ageBand = band,
            grade = "Grade 2",
            preferredLanguage = lang
        )

    @Test
    fun stageDisplayNamesUpdatedWhilePreservingLegacyIdsAndFirestoreCompatibility() {
        assertEquals("Little Speakers", CurriculumStage.EARLY_EXPLORERS.title)
        assertEquals("Young Speakers", CurriculumStage.YOUNG_STORYTELLERS.title)
        assertEquals("Confident Communicators", CurriculumStage.RISING_SPEAKERS.title)
        assertEquals("Future Leaders", CurriculumStage.FUTURE_LEADERS.title)

        // Legacy Firestore band mappings remain intact and lossless
        assertEquals(CurriculumStage.EARLY_EXPLORERS, CurriculumStageConfig.stageForBand("4-6"))
        assertEquals(CurriculumStage.YOUNG_STORYTELLERS, CurriculumStageConfig.stageForBand("7-9"))
        assertEquals(CurriculumStage.YOUNG_STORYTELLERS, CurriculumStageConfig.stageForBand("7-10"))
        assertEquals(CurriculumStage.RISING_SPEAKERS, CurriculumStageConfig.stageForBand("10-12"))
        assertEquals(CurriculumStage.RISING_SPEAKERS, CurriculumStageConfig.stageForBand("13-15"))
        assertEquals(CurriculumStage.FUTURE_LEADERS, CurriculumStageConfig.stageForBand("16-18"))
    }

    @Test
    fun ageThemeSpecsDifferVisiblyBetweenLittleYoungAndMatureStages() {
        val little = MeebaAgeTheme.specFor(CurriculumStage.EARLY_EXPLORERS)
        val young = MeebaAgeTheme.specFor(CurriculumStage.YOUNG_STORYTELLERS)
        val confident = MeebaAgeTheme.specFor(CurriculumStage.RISING_SPEAKERS)
        val leader = MeebaAgeTheme.specFor(CurriculumStage.FUTURE_LEADERS)

        assertTrue(little.isLittleSpeaker && little.isPlayfulChildMode)
        assertTrue(young.isYoungSpeaker && young.isPlayfulChildMode)
        assertTrue(confident.isMatureMode && !confident.isPlayfulChildMode)
        assertTrue(leader.isMatureMode && !leader.isPlayfulChildMode)

        assertTrue(little.buttonHeight > young.buttonHeight)
        assertTrue(little.avatarSize > young.avatarSize)
        assertTrue(little.cardCornerRadius > young.cardCornerRadius)
        assertNotEquals(little.mascotDrawableRes, young.mascotDrawableRes)
        assertEquals(0.dp, confident.heroImageHeight)
        assertEquals(0.dp, leader.heroImageHeight)
    }

    @Test
    fun typographyUsesDevanagariFallbackForHindiAndMixedText() {
        assertTrue(MeebaTypography.containsDevanagari("नमस्ते पीकू"))
        assertTrue(MeebaTypography.containsDevanagari("Today's कहानी"))
        assertFalse(MeebaTypography.containsDevanagari("Describe Your Toy"))

        assertEquals(
            DevanagariFontFamily,
            MeebaTypography.fontFamilyFor("चलो आज बोलें", FredokaFontFamily)
        )
        assertEquals(
            FredokaFontFamily,
            MeebaTypography.fontFamilyFor("Speak Clearly", FredokaFontFamily)
        )
    }

    @Test
    fun childHomeAdaptsForLittleSpeakersAndPreservesPrimaryTags() {
        val little = sampleLearner("l1", "Aarav", "4-6")
        composeTestRule.setContent {
            MeebaSpeakTheme {
                ChildHomeScreen(
                    learners = listOf(little),
                    activeLearner = little,
                    missions = emptyList(),
                    evaluations = emptyList(),
                    coachSessions = emptyList(),
                    onSelectLearner = {},
                    onStartMission = {},
                    onOpenStudio = {},
                    onOpenCoach = {},
                    onOpenLearn = {},
                    onOpenParentHub = {},
                    aiConsentGranted = false
                )
            }
        }
        composeTestRule.onNodeWithText("Hi, Aarav!").assertIsDisplayed()
        composeTestRule.onNodeWithText("Little Speakers • Ages 4–6").assertIsDisplayed()
        composeTestRule.onNodeWithTag("open_parent_hub_button").assertIsDisplayed()
        composeTestRule.onNode(androidx.compose.ui.test.hasScrollToNodeAction())
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("start_today_mission_button"))
        composeTestRule.onNodeWithTag("start_today_mission_button").assertIsDisplayed()
        composeTestRule.onNode(androidx.compose.ui.test.hasScrollToNodeAction())
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("child_home_parent_consent_button"))
        composeTestRule.onNodeWithTag("child_home_parent_consent_button").assertIsDisplayed()
    }

    @Test
    fun childHomeAdaptsForYoungSpeakersAndFutureLeaders() {
        val teen = sampleLearner("l4", "Meera", "16-18")
        composeTestRule.setContent {
            MeebaSpeakTheme {
                ChildHomeScreen(
                    learners = listOf(teen),
                    activeLearner = teen,
                    missions = emptyList(),
                    evaluations = emptyList(),
                    coachSessions = emptyList(),
                    onSelectLearner = {},
                    onStartMission = {},
                    onOpenStudio = {},
                    onOpenCoach = {},
                    onOpenLearn = {},
                    onOpenParentHub = {},
                    aiConsentGranted = true
                )
            }
        }
        composeTestRule.onNodeWithText("Welcome back, Meera").assertIsDisplayed()
        composeTestRule.onNodeWithText("Future Leaders • Ages 15–18").assertIsDisplayed()
        composeTestRule.onNodeWithText("TODAY'S BRIEF").assertIsDisplayed()
    }

    @Test
    fun childLearnPrioritizesPublicSpeakingSkillsOverStoryWorld() {
        val young = sampleLearner("l2", "Diya", "7-9")
        composeTestRule.setContent {
            MeebaSpeakTheme {
                ChildLearnScreen(
                    learner = young,
                    onLaunchMission = {},
                    onOpenCoachWithTopic = {},
                    onOpenStoryWorld = {}
                )
            }
        }
        composeTestRule.onNodeWithText("Let's Build Your Speaking Skills!").assertIsDisplayed()
        composeTestRule.onNodeWithText("Core Speaking Skills").assertIsDisplayed()
        composeTestRule.onNodeWithTag("learn_skill_s01").assertIsDisplayed()
    }

    @Test
    fun childProgressAndRewardsRenderAgeAdaptiveHeadings() {
        val little = sampleLearner("l1", "Kabir", "4-6")
        composeTestRule.setContent {
            MeebaSpeakTheme {
                ChildProgressScreen(
                    learner = little,
                    missions = emptyList(),
                    evaluations = emptyList(),
                    coachSessions = emptyList(),
                    onStartNextMission = {}
                )
            }
        }
        composeTestRule.onNodeWithText("My Speaking Journey").assertIsDisplayed()
        composeTestRule.onNodeWithText("Every time you speak, you grow!").assertIsDisplayed()
    }

    @Test
    fun childRewardsRendersStickersTitleForLittleSpeakers() {
        val little = sampleLearner("l1", "Anaya", "4-6")
        composeTestRule.setContent {
            MeebaSpeakTheme {
                ChildRewardsScreen(
                    learner = little,
                    missions = emptyList(),
                    evaluations = emptyList(),
                    coachSessions = emptyList()
                )
            }
        }
        composeTestRule.onNodeWithText("My Stickers & Stars").assertIsDisplayed()
    }
}
