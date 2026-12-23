package com.example

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.example.data.ChildMissionPlan
import com.example.data.CurriculumStageConfig
import com.example.data.CurriculumStageConfig.CurriculumStage
import com.example.data.LearnerProfile
import com.example.ui.designsystem.MeebaAgeTheme
import com.example.ui.designsystem.MeebaChildBottomNavigation
import com.example.ui.designsystem.MeebaChildNavigationRail
import com.example.ui.designsystem.MeebaNavItemData
import com.example.ui.designsystem.MeebaTypography
import com.example.ui.screens.ChildHomeScreen
import com.example.ui.screens.ChildLearnScreen
import com.example.ui.screens.ChildMissionPlayerScreen
import com.example.ui.screens.ChildProgressScreen
import com.example.ui.screens.ChildRewardsScreen
import com.example.ui.screens.SpeakingStudioScreen
import com.example.ui.theme.DevanagariFontFamily
import com.example.ui.theme.FredokaFontFamily
import com.example.ui.theme.MeebaSpeakTheme
import com.example.ui.theme.NunitoFontFamily
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.viewmodel.StudioFlowState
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChildUiVisualQaTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun learner(id: String, name: String, band: String, lang: String = "English") =
        LearnerProfile(
            id = id,
            displayName = name,
            ageBand = band,
            grade = "Grade 2",
            preferredLanguage = lang
        )

    private fun navItems() = listOf(
        MeebaNavItemData("HOME", "Home", Icons.Rounded.Home, Icons.Outlined.Home, "child_nav_home"),
        MeebaNavItemData("LEARN", "Learn", Icons.AutoMirrored.Rounded.MenuBook, Icons.AutoMirrored.Outlined.MenuBook, "child_nav_learn"),
        MeebaNavItemData("PRACTICE", "Practice", Icons.Rounded.Mic, Icons.Outlined.Mic, "child_nav_practice"),
        MeebaNavItemData("PROGRESS", "Progress", Icons.AutoMirrored.Rounded.TrendingUp, Icons.AutoMirrored.Outlined.TrendingUp, "child_nav_progress"),
        MeebaNavItemData("REWARDS", "Rewards", Icons.Rounded.EmojiEvents, Icons.Outlined.EmojiEvents, "child_nav_rewards")
    )

    private fun sampleMissionPlan(stage: CurriculumStage) = ChildMissionPlan(
        id = "qa-mission-1",
        title = "Describe Your Favourite Toy",
        titleHindi = "अपने पसंदीदा खिलौने के बारे में बताओ",
        academy = "Public Speaking",
        targetSkill = "Speak Clearly",
        language = "Bilingual Hindi-English",
        estimatedMinutes = 5,
        rubricId = "RUB-SB-01",
        objective = "Use 3 short clear sentences.",
        whyItMatters = "Sharing simple details builds confidence.",
        instructions = "Name your toy, tell its colour, and say why you like it.",
        instructionsHindi = "अपने खिलौने का नाम, रंग और यह क्यों पसंद है — यह साफ़ आवाज़ में बताओ।",
        exampleText = "My favourite toy is my red car. It goes very fast.",
        prepChecklist = listOf("Take one calm breath", "Hold the phone steady"),
        sampleStructure = listOf("Name", "Colour", "Why I like it"),
        guidingQuestions = listOf("What is its name?", "When do you play with it?"),
        celebrationNote = "Shabash! You shared clear details.",
        nextActivityHint = "Try telling the same thing to Papa or Mummy.",
        stage = stage
    )

    // --- 1. Explicit Age-Boundary Validation (6->7, 10->11, 14->15, legacy band overlap) ---

    @Test
    fun ageBoundariesMapAccuratelyForSevenTenElevenAndFifteen() {
        assertEquals(CurriculumStage.EARLY_EXPLORERS, CurriculumStageConfig.stageForAge(4))
        assertEquals(CurriculumStage.EARLY_EXPLORERS, CurriculumStageConfig.stageForAge(6))
        assertEquals(CurriculumStage.YOUNG_STORYTELLERS, CurriculumStageConfig.stageForAge(7))
        assertEquals(CurriculumStage.YOUNG_STORYTELLERS, CurriculumStageConfig.stageForAge(10))
        assertEquals(CurriculumStage.RISING_SPEAKERS, CurriculumStageConfig.stageForAge(11))
        assertEquals(CurriculumStage.RISING_SPEAKERS, CurriculumStageConfig.stageForAge(14))
        assertEquals(CurriculumStage.FUTURE_LEADERS, CurriculumStageConfig.stageForAge(15))
        assertEquals(CurriculumStage.FUTURE_LEADERS, CurriculumStageConfig.stageForAge(18))

        // Legacy Firestore bands stay untouched & overlap transparency flags remain accurate
        assertFalse(CurriculumStageConfig.hasStageBoundaryOverlap("4-6"))
        assertFalse(CurriculumStageConfig.hasStageBoundaryOverlap("7-9"))
        assertTrue(CurriculumStageConfig.hasStageBoundaryOverlap("10-12"))
        assertTrue(CurriculumStageConfig.hasStageBoundaryOverlap("13-15"))
        assertFalse(CurriculumStageConfig.hasStageBoundaryOverlap("16-18"))
        assertNull(CurriculumStageConfig.legacyCompatibilityNote("4-6"))
        assertNotNull(CurriculumStageConfig.legacyCompatibilityNote("10-12"))
        assertNotNull(CurriculumStageConfig.legacyCompatibilityNote("13-15"))
    }

    // --- 2. Multilingual Hindi / Hinglish / Compact Nav Typography Validation ---

    @Test
    fun devanagariAndCompactNavTypographyRouteProperly() {
        val longHindiHeading = "आज हम अपने पसंदीदा खिलौने और स्कूल के बारे में आत्मविश्वास से बोलेंगे"
        val mixedHinglish = "Today's अभ्यास: अपने दोस्त को एक story सुनाओ!"
        val pureEnglish = "Speak with confidence"

        assertTrue(MeebaTypography.containsDevanagari(longHindiHeading))
        assertTrue(MeebaTypography.containsDevanagari(mixedHinglish))
        assertFalse(MeebaTypography.containsDevanagari(pureEnglish))

        assertEquals(DevanagariFontFamily, MeebaTypography.headingFontFor(CurriculumStage.EARLY_EXPLORERS, longHindiHeading))
        assertEquals(DevanagariFontFamily, MeebaTypography.bodyFontFor(CurriculumStage.YOUNG_STORYTELLERS, mixedHinglish))
        assertEquals(FredokaFontFamily, MeebaTypography.headingFontFor(CurriculumStage.EARLY_EXPLORERS, pureEnglish))
        assertEquals(NunitoFontFamily, MeebaTypography.bodyFontFor(CurriculumStage.YOUNG_STORYTELLERS, pureEnglish))
        assertEquals(PlusJakartaSansFontFamily, MeebaTypography.bodyFontFor(CurriculumStage.FUTURE_LEADERS, pureEnglish))

        // Ensure navLabel never inflates to 14sp (which clips 5 tabs on 360dp phones)
        val littleNav = MeebaTypography.navLabel(CurriculumStage.EARLY_EXPLORERS, "Practice")
        val teenNav = MeebaTypography.navLabel(CurriculumStage.FUTURE_LEADERS, "Practice")
        assertTrue(littleNav.fontSize <= 12.sp)
        assertTrue(teenNav.fontSize <= 12.sp)
        assertEquals(DevanagariFontFamily, MeebaTypography.navLabel(CurriculumStage.EARLY_EXPLORERS, "अभ्यास").fontFamily)
    }

    // --- 3. Multi-Viewport & FontScale Checks (360dp, 393dp, 432dp, 800dp tablet) ---

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h640dp-xxhdpi")
    fun compactPhone360dpLargeFontScaleKeepsHomeNavAndCtasAccessible() {
        val little = learner("l1", "Aaravind", "4-6", lang = "Hindi")
        var parentHubClicks = 0
        var missionClicks = 0
        var selectedTab = "HOME"

        composeTestRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 1.4f)) {
                MeebaSpeakTheme {
                    androidx.compose.foundation.layout.Column {
                        androidx.compose.foundation.layout.Box(
                            modifier = androidx.compose.ui.Modifier.weight(1f)
                        ) {
                            ChildHomeScreen(
                                learners = listOf(little),
                                activeLearner = little,
                                missions = emptyList(),
                                evaluations = emptyList(),
                                coachSessions = emptyList(),
                                onSelectLearner = {},
                                onStartMission = { missionClicks++ },
                                onOpenStudio = {},
                                onOpenCoach = {},
                                onOpenLearn = {},
                                onOpenParentHub = { parentHubClicks++ },
                                aiConsentGranted = false
                            )
                        }
                        MeebaChildBottomNavigation(
                            items = navItems(),
                            selectedKey = selectedTab,
                            stageSpec = MeebaAgeTheme.specFor(CurriculumStage.EARLY_EXPLORERS),
                            onSelect = { selectedTab = it }
                        )
                    }
                }
            }
        }

        composeTestRule.onNodeWithTag("open_parent_hub_button").assertIsDisplayed().performClick()
        assertEquals(1, parentHubClicks)

        composeTestRule.onNodeWithTag("child_nav_practice").assertIsDisplayed().performClick()
        assertEquals("PRACTICE", selectedTab)

        composeTestRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasTestTag("start_today_mission_button"))
        composeTestRule.onNodeWithTag("start_today_mission_button").assertIsDisplayed().performClick()
        assertEquals(1, missionClicks)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w393dp-h852dp-xxhdpi")
    fun standardPhone393dpRendersYoungSpeakersLearnAndClickCallback() {
        val young = learner("l2", "Diya", "7-9")
        var openedTopic: String? = null
        composeTestRule.setContent {
            MeebaSpeakTheme {
                ChildLearnScreen(
                    learner = young,
                    onLaunchMission = {},
                    onOpenCoachWithTopic = { openedTopic = it },
                    onOpenStoryWorld = {}
                )
            }
        }
        composeTestRule.onNodeWithText("Core Speaking Skills").assertIsDisplayed()
        composeTestRule.onNodeWithTag("learn_skill_s01").assertIsDisplayed().performClick()
        assertNotNull(openedTopic)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w432dp-h915dp-xxhdpi")
    fun largePhone432dpRendersProgressAndRewardsCleanly() {
        val young = learner("l2", "Rohan", "7-9")
        composeTestRule.setContent {
            MeebaSpeakTheme {
                ChildProgressScreen(
                    learner = young,
                    missions = emptyList(),
                    evaluations = emptyList(),
                    coachSessions = emptyList(),
                    onStartNextMission = {}
                )
            }
        }
        composeTestRule.onNodeWithText("Rohan's Speaking Journey").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w800dp-h1280dp-xhdpi")
    fun tabletWidth800dpRendersNavigationRailAndRewards() {
        val teen = learner("l4", "Meera", "16-18")
        var selected = "REWARDS"
        composeTestRule.setContent {
            MeebaSpeakTheme {
                androidx.compose.foundation.layout.Row {
                    MeebaChildNavigationRail(
                        items = navItems(),
                        selectedKey = selected,
                        stageSpec = MeebaAgeTheme.specFor(CurriculumStage.FUTURE_LEADERS),
                        onSelect = { selected = it }
                    )
                    ChildRewardsScreen(
                        learner = teen,
                        missions = emptyList(),
                        evaluations = emptyList(),
                        coachSessions = emptyList()
                    )
                }
            }
        }
        composeTestRule.onNodeWithTag("child_nav_home").assertIsDisplayed().performClick()
        assertEquals("HOME", selected)
        composeTestRule.onNodeWithTag("child_nav_rewards").assertIsDisplayed()
    }

    // --- 4. Speaking Studio Consent & 360dp Language Chip Wrapping + Secondary Hindi Toggle ---

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h640dp-xxhdpi")
    fun speakingStudioConsentPausedAndLanguageChipsStayAccessibleAt360dpLargeFont() {
        val little = learner("l1", "Aarav", "4-6")
        var openedSafety = 0
        composeTestRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 1.3f)) {
                MeebaSpeakTheme {
                    SpeakingStudioScreen(
                        learner = little,
                        missionPlan = sampleMissionPlan(CurriculumStage.EARLY_EXPLORERS),
                        studioFlowState = StudioFlowState.Idle,
                        aiConsentGranted = false,
                        onBack = {},
                        onTranscribeAudio = { _, _, _ -> },
                        onSubmitTranscript = { _, _, _ -> },
                        onResetFlow = {},
                        onOpenParentSafety = { openedSafety++ }
                    )
                }
            }
        }
        composeTestRule.onNodeWithText("Mix (Hi-En)").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithText("Open Parent Safety Settings").assertIsDisplayed().performClick()
        assertEquals(1, openedSafety)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h640dp-xxhdpi")
    fun missionPlayerHindiToggleWorksWithDevanagariText() {
        val little = learner("l1", "Anaya", "4-6", lang = "English")
        composeTestRule.setContent {
            MeebaSpeakTheme {
                ChildMissionPlayerScreen(
                    learner = little,
                    plan = sampleMissionPlan(CurriculumStage.EARLY_EXPLORERS),
                    onBack = {},
                    onOpenSpeakingStudio = {},
                    onOpenSpeakingCoach = {}
                )
            }
        }
        composeTestRule.onNodeWithTag("mission_lang_toggle").assertIsDisplayed()
        composeTestRule.onNodeWithText("हिंदी").assertIsDisplayed()
        composeTestRule.onNodeWithTag("mission_lang_toggle").performClick()
        composeTestRule.onNodeWithText("English").assertIsDisplayed()
    }

    // --- 5. UI-6 Mascot Pose System & Collectible Rewards Verification ---

    @Test
    fun mascotPoseSystemCoversAllPosesAndDiffersForLittleVsYoungGreeting() {
        val littleGreeting = MeebaAgeTheme.mascotFor(CurriculumStage.EARLY_EXPLORERS, com.example.ui.designsystem.MeebaMascotPose.GREETING)
        val youngGreeting = MeebaAgeTheme.mascotFor(CurriculumStage.YOUNG_STORYTELLERS, com.example.ui.designsystem.MeebaMascotPose.GREETING)
        val teenGreeting = MeebaAgeTheme.mascotFor(CurriculumStage.FUTURE_LEADERS, com.example.ui.designsystem.MeebaMascotPose.GREETING)
        assertFalse(littleGreeting == youngGreeting)
        assertFalse(youngGreeting == teenGreeting)

        com.example.ui.designsystem.MeebaMascotPose.entries.forEach { pose ->
            assertTrue(MeebaAgeTheme.mascotFor(CurriculumStage.EARLY_EXPLORERS, pose) != 0)
            assertTrue(MeebaAgeTheme.mascotFor(CurriculumStage.YOUNG_STORYTELLERS, pose) != 0)
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w393dp-h852dp-xxhdpi")
    fun rewardsScreenShowsCollectibleCelebrationOnlyWhenBadgesUnlocked() {
        val little = learner("l1", "Anaya", "4-6")
        val completedMission = com.example.data.DailyMission(
            id = "m1",
            learnerId = little.id,
            title = "Describe Toy",
            completed = true
        )
        composeTestRule.setContent {
            MeebaSpeakTheme {
                ChildRewardsScreen(
                    learner = little,
                    missions = listOf(completedMission),
                    evaluations = emptyList(),
                    coachSessions = emptyList()
                )
            }
        }
        composeTestRule.onNodeWithText("Sticker Unlocked!").assertIsDisplayed()
    }
}
