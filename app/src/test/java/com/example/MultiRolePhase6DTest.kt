package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import com.example.data.AIRoleSessionManager
import com.example.data.CoachSession
import com.example.data.CoachStage
import com.example.data.EvidenceContextType
import com.example.data.EvidenceEntry
import com.example.data.EvidenceSourceType
import com.example.data.LearnerProfile
import com.example.data.RoleTransferStatus
import com.example.data.SkillDomainId
import com.example.data.SpeechEvaluation
import com.example.data.UnifiedProgressEngine
import com.example.ui.screens.ChildProgressScreen
import com.example.ui.screens.ParentHubScreen
import com.example.ui.screens.RolePlaySessionScreen
import com.example.ui.theme.MeebaSpeakTheme
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MultiRolePhase6DTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val learner = LearnerProfile(
        id = "kid_phase6d",
        displayName = "Aarav",
        ageBand = "10-12",
        preferredLanguage = "Bilingual Hindi-English"
    )

    @Test
    fun unifiedProgress_noEvidence_reportsInsufficientEvidence() {
        val report = UnifiedProgressEngine.analyze(
            learner = learner,
            missions = emptyList(),
            evaluations = emptyList(),
            coachSessions = emptyList(),
            evidenceEntries = emptyList()
        )
        assertEquals(RoleTransferStatus.INSUFFICIENT_EVIDENCE, report.overallTransferStatus)
        assertEquals(0, report.roleSessionsCompleted)
        assertTrue(report.skillTransferRecords.all { it.transferStatus == RoleTransferStatus.INSUFFICIENT_EVIDENCE })
        assertTrue(report.curriculumStatus.evidenceShortfall != null)
    }

    @Test
    fun unifiedProgress_singleAiConversation_isNotMastery() {
        val singleCoach = CoachSession(
            id = "c1",
            learnerId = learner.id,
            ageBand = learner.ageBand,
            topic = AIRoleRegistry.encodeTopic(AIRoleId.COACH, "Favourite festival"),
            finalStage = CoachStage.CLOSURE.value,
            modelUsed = AIRoleRegistry.encodeModelUsed(AIRoleId.COACH, "gemini-test"),
            createdAt = Timestamp.now()
        )
        val report = UnifiedProgressEngine.analyze(
            learner = learner,
            missions = emptyList(),
            evaluations = emptyList(),
            coachSessions = listOf(singleCoach),
            evidenceEntries = emptyList()
        )
        assertEquals(RoleTransferStatus.SINGLE_CONTEXT_ONLY, report.overallTransferStatus)
        assertEquals(1, report.evidenceCountsByContext[EvidenceContextType.AI_CONVERSATION])
        assertEquals(0, report.evidenceCountsByContext[EvidenceContextType.AI_AUDIENCE_SIMULATION])
        assertEquals(0, report.evidenceCountsByContext[EvidenceContextType.FORMAL_STUDIO_ASSESSMENT])
        assertEquals(0, report.evidenceCountsByContext[EvidenceContextType.PARENT_OBSERVED_REAL_WORLD])
        assertTrue(report.honestyNote.contains("never count as proof", ignoreCase = true))
    }

    @Test
    fun unifiedProgress_twoAiRoles_reportsTransferredAcrossAiContexts() {
        val s1 = CoachSession(
            id = "c1",
            learnerId = learner.id,
            ageBand = learner.ageBand,
            topic = AIRoleRegistry.encodeTopic(AIRoleId.PAPA_LISTENER, "Storytelling"),
            finalStage = CoachStage.CLOSURE.value,
            modelUsed = AIRoleRegistry.encodeModelUsed(AIRoleId.PAPA_LISTENER, "gemini-test"),
            createdAt = Timestamp.now()
        )
        val s2 = CoachSession(
            id = "c2",
            learnerId = learner.id,
            ageBand = learner.ageBand,
            topic = AIRoleRegistry.encodeTopic(AIRoleId.INTERVIEWER, "School club"),
            finalStage = CoachStage.CLOSURE.value,
            modelUsed = AIRoleRegistry.encodeModelUsed(AIRoleId.INTERVIEWER, "gemini-test"),
            createdAt = Timestamp.now()
        )
        val report = UnifiedProgressEngine.analyze(
            learner = learner,
            missions = emptyList(),
            evaluations = emptyList(),
            coachSessions = listOf(s1, s2),
            evidenceEntries = emptyList()
        )
        assertEquals(RoleTransferStatus.TRANSFERRED_AI_CONTEXTS, report.overallTransferStatus)
        assertEquals(2, report.rolesPractised.size)
        assertEquals(2, report.evidenceCountsByContext[EvidenceContextType.AI_CONVERSATION])
    }

    @Test
    fun unifiedProgress_separatesAllFourEvidenceSources_andVerifiesRealWorldTransfer_withoutTranscriptLeaks() {
        val secretTranscript = "PRIVATE_CHILD_TRANSCRIPT_SHOULD_NOT_APPEAR_9988"
        val secretObservation = "PRIVATE_PARENT_DETAIL_XYZ_7766"

        val aiConv = CoachSession(
            id = "c1",
            learnerId = learner.id,
            ageBand = learner.ageBand,
            topic = AIRoleRegistry.encodeTopic(AIRoleId.COACH, "Public speaking"),
            finalStage = CoachStage.CLOSURE.value,
            firstQuestion = secretTranscript,
            followUpQuestion = secretTranscript,
            closureMessage = secretTranscript,
            modelUsed = AIRoleRegistry.encodeModelUsed(AIRoleId.COACH, "gemini-test"),
            createdAt = Timestamp.now()
        )
        val aiAudience = CoachSession(
            id = "c2",
            learnerId = learner.id,
            ageBand = learner.ageBand,
            topic = AIRoleRegistry.encodeTopic(AIRoleId.AUDIENCE, "Stage presentation"),
            finalStage = CoachStage.CLOSURE.value,
            modelUsed = AIRoleRegistry.encodeModelUsed(AIRoleId.AUDIENCE, "gemini-test"),
            createdAt = Timestamp.now()
        )
        val formalEval = SpeechEvaluation(
            id = "e1",
            learnerId = learner.id,
            ageBand = learner.ageBand,
            targetSkill = "Voice Clarity & Projection",
            transcriptPreview = secretTranscript,
            evaluationQuality = mapOf("evidenceSufficiency" to "SUFFICIENT"),
            scores = listOf(
                mapOf(
                    "dimensionKey" to "clarity",
                    "dimensionLabel" to "Clarity",
                    "status" to "SCORED",
                    "score" to 3
                )
            ),
            createdAt = Timestamp.now()
        )
        val parentObs = EvidenceEntry(
            id = "ev1",
            learnerId = learner.id,
            sourceType = EvidenceSourceType.PARENT_OBSERVATION.value,
            title = "Public speaking at home",
            context = "Home",
            observedFact = secretObservation,
            createdAt = Timestamp.now()
        )

        val report = UnifiedProgressEngine.analyze(
            learner = learner,
            missions = emptyList(),
            evaluations = listOf(formalEval),
            coachSessions = listOf(aiConv, aiAudience),
            evidenceEntries = listOf(parentObs)
        )

        assertEquals(1, report.evidenceCountsByContext[EvidenceContextType.AI_CONVERSATION])
        assertEquals(1, report.evidenceCountsByContext[EvidenceContextType.AI_AUDIENCE_SIMULATION])
        assertEquals(1, report.evidenceCountsByContext[EvidenceContextType.FORMAL_STUDIO_ASSESSMENT])
        assertEquals(1, report.evidenceCountsByContext[EvidenceContextType.PARENT_OBSERVED_REAL_WORLD])
        assertEquals(RoleTransferStatus.REAL_WORLD_VERIFIED, report.overallTransferStatus)

        assertFalse(report.parentSummaryPlainLanguage.contains(secretTranscript))
        assertFalse(report.parentSummaryPlainLanguage.contains(secretObservation))
        assertFalse(report.parentSummaryPlainLanguage.contains("PRIVATE_"))
    }

    @Test
    fun rolePlaySessionScreen_displaysSimulationDisclosureAndTurnBasedVoiceLabel() {
        val session = AIRoleSessionManager.beginSession(
            roleId = AIRoleId.PAPA_LISTENER,
            topic = "My science project",
            learningObjective = "Explain one idea clearly",
            targetSkillDomain = SkillDomainId.S03_EXPRESSION,
            language = "Bilingual Hindi-English"
        )
        composeRule.setContent {
            MeebaSpeakTheme {
                RolePlaySessionScreen(
                    learner = learner,
                    session = session,
                    aiConsentGranted = true,
                    onBack = {},
                    onStartTurn = {},
                    onSubmitReply = {},
                    onTranscribeVoiceNote = { _, _, _, _ -> },
                    onPause = {},
                    onResume = {},
                    onSkip = {},
                    onRepeat = {},
                    onFinishEarly = {},
                    onOpenParentSafety = {}
                )
            }
        }
        composeRule.onNodeWithTag("role_play_disclosure_banner").assertIsDisplayed()
        composeRule.onNodeWithText(AIRoleId.PAPA_LISTENER.simulationLabel).assertIsDisplayed()
        composeRule.onNodeWithText(com.example.data.VoiceTransportMode.GEMINI_LIVE_PREVIEW.displayLabel)
            .assertIsDisplayed()
    }

    @Test
    fun parentHubScreen_displaysPrivacySafeMultiRoleOverviewCard() {
        val secretTranscript = "CHILD_RAW_TRANSCRIPT_DO_NOT_SHOW"
        val report = UnifiedProgressEngine.analyze(
            learner = learner,
            missions = emptyList(),
            evaluations = listOf(
                SpeechEvaluation(
                    id = "e1",
                    learnerId = learner.id,
                    ageBand = learner.ageBand,
                    targetSkill = "Story Structure",
                    transcriptPreview = secretTranscript,
                    evaluationQuality = mapOf("evidenceSufficiency" to "SUFFICIENT"),
                    createdAt = Timestamp.now()
                )
            ),
            coachSessions = listOf(
                CoachSession(
                    id = "c1",
                    learnerId = learner.id,
                    ageBand = learner.ageBand,
                    topic = AIRoleRegistry.encodeTopic(AIRoleId.MUMMY_QUESTIONER, "Story"),
                    finalStage = CoachStage.CLOSURE.value,
                    firstQuestion = secretTranscript,
                    modelUsed = AIRoleRegistry.encodeModelUsed(AIRoleId.MUMMY_QUESTIONER, "gemini-test"),
                    createdAt = Timestamp.now()
                )
            ),
            evidenceEntries = emptyList()
        )
        composeRule.setContent {
            MeebaSpeakTheme {
                ParentHubScreen(
                    userDisplayName = "Parent",
                    learners = listOf(learner),
                    activeLearner = learner,
                    onBackToChildView = {},
                    onOpenLearners = {},
                    onOpenMissionDesigner = {},
                    onOpenManualEvaluation = {},
                    onOpenIntelligenceEngine = {},
                    onOpenProgressReports = {},
                    onOpenCurriculumGuide = {},
                    onOpenSafetyGuard = {},
                    onSignOut = {},
                    unifiedReport = report
                )
            }
        }
        composeRule.onNodeWithTag("parent_multi_role_overview_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Role Transfer:", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText(secretTranscript, substring = true).assertDoesNotExist()
    }

    @Test
    fun childProgressScreen_displaysRoleTransferCard() {
        val report = UnifiedProgressEngine.analyze(
            learner = learner,
            missions = emptyList(),
            evaluations = emptyList(),
            coachSessions = emptyList(),
            evidenceEntries = emptyList()
        )
        composeRule.setContent {
            MeebaSpeakTheme {
                ChildProgressScreen(
                    learner = learner,
                    missions = emptyList(),
                    evaluations = emptyList(),
                    coachSessions = emptyList(),
                    onStartNextMission = {},
                    unifiedReport = report
                )
            }
        }
        composeRule.onNodeWithTag("progress_role_transfer_card").assertIsDisplayed()
    }
}
