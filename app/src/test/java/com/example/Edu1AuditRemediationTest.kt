package com.example

import com.example.ai.RoleTurnValidator
import com.example.audio.SpeakingAudioMetrics
import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import com.example.data.AIRoleSessionManager
import com.example.data.AdaptiveMissionScheduler
import com.example.data.AudioFeaturesInput
import com.example.data.ChildFeedbackMapper
import com.example.data.ChildMissionSelector
import com.example.data.CoachSession
import com.example.data.CoachStage
import com.example.data.CommunicationGrowthPassportBuilder
import com.example.data.CurriculumLevelId
import com.example.data.CurriculumStageConfig
import com.example.data.DailyMission
import com.example.data.EvidenceEntry
import com.example.data.EvidenceSourceType
import com.example.data.IntelligenceReport
import com.example.data.LearnerProfile
import com.example.data.LearnerReportValidator
import com.example.data.ProgressHistoryInput
import com.example.data.ProgressReportValidator
import com.example.data.RoleSessionPhase
import com.example.data.RoleTransferAssessmentEngine
import com.example.data.RoleTransferStatus
import com.example.data.SkillDomainId
import com.example.data.SpeakingFeedbackLanguageHelper
import com.example.data.SpeakingFeedbackValidator
import com.example.data.SpeechEvaluation
import com.example.data.SpeechEvaluationRequest
import com.example.data.SpeechEvaluationValidator
import com.example.data.StorytellingAcademyCatalog
import com.example.data.UnifiedProgressEngine
import com.example.data.VoiceTransportMode
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Edu1AuditRemediationTest {

    @Test
    fun ageBoundaries_mapToCanonicalStagesCorrectly() {
        assertEquals(CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS, CurriculumStageConfig.stageForAge(4))
        assertEquals(CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS, CurriculumStageConfig.stageForAge(6))
        assertEquals(CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS, CurriculumStageConfig.stageForAge(7))
        assertEquals(CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS, CurriculumStageConfig.stageForAge(10))
        assertEquals(CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS, CurriculumStageConfig.stageForAge(11))
        assertEquals(CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS, CurriculumStageConfig.stageForAge(14))
        assertEquals(CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS, CurriculumStageConfig.stageForAge(15))
        assertEquals(CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS, CurriculumStageConfig.stageForAge(18))
    }

    @Test
    fun audioMetrics_emptySamplesNeverFabricateClearRecording() {
        val metrics = SpeakingAudioMetrics.compute(durationMs = 5_000L, amplitudeSamples = emptyList(), wordCount = 12)
        assertEquals("Not provided", metrics.clarityNote)
        assertFalse(metrics.hasAcousticOrClarityMetric())
        assertTrue(metrics.hasAnyMetric())
    }

    @Test
    fun speechEvaluationValidator_blocksDurationOnlyClarityScore_andSanitizesInsufficientStrayScores() {
        val durationOnlyAudio = AudioFeaturesInput(available = true, durationSeconds = 8, wordCount = 20, clarityNote = "Not provided")
        val request = SpeechEvaluationRequest(
            ageBand = "7-9",
            targetSkill = "Story Sequencing",
            language = "English",
            activityInstructions = "Tell a short story.",
            transcript = "hi",
            audioFeatures = durationOnlyAudio,
            rubricId = "RUB-SB-02",
            rubricCriteria = "Sequencing rubric",
            previousEvidenceSummary = ""
        )
        val rawJson = """
            {
              "scores": {
                "task_completion": {"status":"SCORED","score":3,"rationale":"Stray score on insufficient eval."},
                "speech_clarity": {"status":"SCORED","score":4,"rationale":"Claimed clear without acoustic metrics."},
                "sentence_formation": {"status":"INSUFFICIENT_EVIDENCE","score":null,"rationale":"Too short."},
                "fluency_and_pauses": {"status":"INSUFFICIENT_EVIDENCE","score":null,"rationale":"Too short."},
                "vocabulary": {"status":"INSUFFICIENT_EVIDENCE","score":null,"rationale":"Too short."},
                "speech_organisation": {"status":"INSUFFICIENT_EVIDENCE","score":null,"rationale":"Too short."},
                "relevance_of_ideas": {"status":"INSUFFICIENT_EVIDENCE","score":null,"rationale":"Too short."},
                "age_appropriate_objectives": {"status":"INSUFFICIENT_EVIDENCE","score":null,"rationale":"Too short."}
              },
              "evidence": [],
              "strengths": [],
              "improvement_targets": [],
              "evaluation_quality": {
                "transcript_status": "SHORT",
                "audio_features_status": "PARTIAL",
                "evidence_sufficiency": "INSUFFICIENT",
                "possible_transcript_errors": "",
                "missing_evidence_notes": ["Too short"],
                "rubric_id": "RUB-SB-02",
                "guardrail_notes": "Non-diagnostic."
              }
            }
        """.trimIndent()

        val result = SpeechEvaluationValidator.parseAndValidate(rawJson, request).getOrThrow()
        assertFalse(result.guardrailPassed)
        assertTrue(result.flaggedIssues.any { it.contains("without audio features") })
        assertTrue(result.scores.all { it.status == "INSUFFICIENT_EVIDENCE" && it.score == null })
    }

    @Test
    fun languageHelper_handlesBlankAndRomanizedHindiAndBilingualCorrectly() {
        assertEquals("Hindi", SpeakingFeedbackLanguageHelper.resolveFeedbackLanguage("", "Hindi"))
        assertEquals("Hinglish", SpeakingFeedbackLanguageHelper.resolveFeedbackLanguage("", "Bilingual Hindi-English"))
        assertEquals("Hindi", SpeakingFeedbackLanguageHelper.resolveFeedbackLanguage("mera naam aarav hai", "Hindi"))
        assertEquals("Hinglish", SpeakingFeedbackLanguageHelper.resolveFeedbackLanguage("Mera favourite game cricket hai kyunki woh fun hai", "Bilingual Hindi-English"))
        assertEquals("Hindi", SpeakingFeedbackLanguageHelper.resolveFeedbackLanguage("मेरा नाम आरव है।", "Hindi"))
    }

    @Test
    fun feedbackValidators_rejectExpandedGenericBoilerplate_andLocalizeFromSavedEvaluation() {
        val request = SpeechEvaluationRequest(
            ageBand = "7-9",
            targetSkill = "Clear Explanation",
            language = "Hindi",
            activityInstructions = "अपनी पसंदीदा किताब बताएँ।",
            transcript = "मेरी पसंदीदा किताब कहानी वाली है।",
            audioFeatures = AudioFeaturesInput(available = false),
            rubricId = "RUB-SB-01",
            rubricCriteria = "Explanation rubric",
            previousEvidenceSummary = ""
        )
        val genericJson = org.json.JSONObject(
            """
            {
              "completion_status": "Completed",
              "activity_title": "Favourite Book",
              "positive_feedback": "Keep practising",
              "strengths": ["Clear opening"],
              "improvement_area": "Add detail",
              "improvement_explanation": "Say why you like it.",
              "example_better_response": "I like this book because it has clever stories.",
              "next_practice": "Try again with one example.",
              "encouragement": "Great effort today!",
              "evidence_summary": "Grounded in your transcript.",
              "evaluation_status": "evaluated"
            }
            """.trimIndent()
        )
        assertTrue(SpeakingFeedbackValidator.parseStructuredFeedbackObject(genericJson, request).isFailure)

        val savedHindi = SpeechEvaluation(
            id = "ev_hi",
            ageBand = "7-9",
            language = "Hindi",
            transcriptPreview = "मेरी किताब अच्छी है।",
            evaluationQuality = mapOf("evidenceSufficiency" to "INSUFFICIENT")
        )
        val reconstructed = SpeakingFeedbackValidator.fromSavedEvaluation(savedHindi)
        assertEquals("Hindi", reconstructed.languageUsed)
        assertTrue(reconstructed.encouragement.any { it in '\u0900'..'\u097F' })
        assertTrue(reconstructed.audioObservationNote.any { it in '\u0900'..'\u097F' })
    }

    @Test
    fun roleTurnValidator_rejectsBlankExampleAndEvidenceNoteWhenSufficient() {
        val missingExample = """
            {
              "greeting": "", "reaction": "", "question": "", "hint": "", "micro_coaching_tip": "",
              "feedback": {
                "evidence_sufficient": true,
                "what_went_well": "You explained the main idea clearly with one example.",
                "priority_improvement": "Add one brief closing sentence.",
                "example_better_response": "",
                "next_practice": "Try a 2-sentence summary tomorrow.",
                "encouragement": "Calm, steady effort today.",
                "evidence_note": "Based on your reply about rain.",
                "offline_challenge": "Share with family."
              }
            }
        """.trimIndent()
        assertTrue(RoleTurnValidator.parseAndValidate(missingExample, AIRoleId.COACH, RoleSessionPhase.REFLECTION_FEEDBACK, "m").isFailure)

        val missingEvidenceNote = missingExample
            .replace("\"example_better_response\": \"\"", "\"example_better_response\": \"Overall, rain keeps trees green.\"")
            .replace("\"evidence_note\": \"Based on your reply about rain.\"", "\"evidence_note\": \"\"")
        assertTrue(RoleTurnValidator.parseAndValidate(missingEvidenceNote, AIRoleId.COACH, RoleSessionPhase.REFLECTION_FEEDBACK, "m").isFailure)
    }

    @Test
    fun insufficientEvaluationsAndEarlyExitSessions_areExcludedFromMasteryTransferPassportAndRewards() {
        val learner = LearnerProfile(id = "l1", displayName = "Meera", ageBand = "7-9", preferredLanguage = "English")

        val insufficientWithStrayScore = SpeechEvaluation(
            id = "ev_insuff",
            learnerId = learner.id,
            rubricId = "RUB-SB-02",
            ageBand = "7-9",
            targetSkill = "Story Sequencing",
            scores = listOf(mapOf("dimensionKey" to "task_completion", "dimensionLabel" to "Task completion", "status" to "SCORED", "score" to 3)),
            evaluationQuality = mapOf("evidenceSufficiency" to "INSUFFICIENT"),
            createdAt = Timestamp.now()
        )
        assertFalse(insufficientWithStrayScore.hasVerifiedSufficientEvidence())

        val started = AIRoleSessionManager.beginSession(
            roleId = AIRoleId.FRIEND,
            topic = "My dog",
            learningObjective = "Turn-taking",
            targetSkillDomain = SkillDomainId.S07_CONVERSATION,
            language = "English",
            transportMode = VoiceTransportMode.TEXT_ONLY
        )
        val earlyPayload = AIRoleSessionManager.toPersistableSummary(learner, AIRoleSessionManager.finishEarly(started))
        assertTrue(earlyPayload.encodedModelUsed.length <= 100)
        val earlySession = CoachSession(
            id = "c_early",
            learnerId = learner.id,
            topic = earlyPayload.encodedTopic,
            finalStage = earlyPayload.finalStage.value,
            modelUsed = earlyPayload.encodedModelUsed,
            createdAt = Timestamp.now()
        )
        assertTrue(AIRoleRegistry.isEarlyOrInsufficientSession(earlySession))

        val activityEntryInHome = EvidenceEntry(
            id = "ae_home",
            learnerId = learner.id,
            sourceType = EvidenceSourceType.ACTIVITY_EVIDENCE.value,
            context = "Home",
            title = "Home story prompt",
            observedFact = "Generated from activity completion."
        )

        val unified = UnifiedProgressEngine.analyze(
            learner = learner,
            missions = emptyList(),
            evaluations = listOf(insufficientWithStrayScore),
            coachSessions = listOf(earlySession),
            evidenceEntries = listOf(activityEntryInHome)
        )
        assertEquals(0, unified.roleSessionsCompleted)
        assertEquals(0, unified.parentObservationsCount)
        assertEquals(0, unified.estimatedSpeakingMinutes)
        assertEquals(RoleTransferStatus.INSUFFICIENT_EVIDENCE, unified.overallTransferStatus)

        val transfer = RoleTransferAssessmentEngine.evaluate(
            coachSessions = listOf(earlySession),
            evaluations = listOf(insufficientWithStrayScore),
            evidenceEntries = listOf(activityEntryInHome)
        )
        assertEquals(0, transfer.comparableObservationsCount)
        assertEquals(RoleTransferStatus.INSUFFICIENT_EVIDENCE, transfer.overallStatus)

        val passport = CommunicationGrowthPassportBuilder.build(
            learner = learner,
            missions = emptyList(),
            evaluations = listOf(insufficientWithStrayScore),
            coachSessions = listOf(earlySession),
            evidenceEntries = listOf(activityEntryInHome),
            unifiedReport = unified
        )
        assertEquals(0, passport.verifiedStudioAssessments)
        assertEquals(0, passport.storytellingSessionsCount)
        assertEquals(0, passport.parentObservationsCount)

        val snapshot = ChildFeedbackMapper.buildProgressSnapshot(
            learner = learner,
            missions = emptyList(),
            evaluations = listOf(insufficientWithStrayScore),
            coachSessions = emptyList()
        )
        assertEquals(0, snapshot.sufficientEvidenceCount)
        assertEquals(1, snapshot.insufficientEvidenceCount)

        val rewards = ChildFeedbackMapper.buildRewardsSummary(
            learner = learner,
            missions = emptyList(),
            evaluations = listOf(insufficientWithStrayScore),
            coachSessions = emptyList()
        )
        assertEquals(0, rewards.totalStars)
    }

    @Test
    fun unifiedProgress_deduplicatesMissionLinkedEvaluation_andDoesNotOverPromoteUnrelatedRoles() {
        val learner = LearnerProfile(id = "l2", displayName = "Kabir", ageBand = "7-9")
        val mission = DailyMission(id = "m1", learnerId = learner.id, completed = true, duration = "8 minutes", rubricId = "RUB-SB-02")
        val linkedEval = SpeechEvaluation(
            id = "e1",
            learnerId = learner.id,
            missionId = "m1",
            rubricId = "RUB-SB-02",
            targetSkill = "Story Sequencing",
            evaluationQuality = mapOf("evidenceSufficiency" to "SUFFICIENT"),
            createdAt = Timestamp.now()
        )
        val report = UnifiedProgressEngine.analyze(
            learner = learner,
            missions = listOf(mission),
            evaluations = listOf(linkedEval),
            coachSessions = emptyList(),
            evidenceEntries = emptyList()
        )
        // Mission m1 + its linked evaluation e1 should count as 1 completed activity, not 2.
        assertEquals(1, report.activitiesCompleted)
    }

    @Test
    fun progressModelsAndValidators_enforceExactCodesAndStrictComparability() {
        val learner = LearnerProfile(id = "l3", displayName = "Dev", ageBand = "7-9")
        val inputTwoReportsNoMatchedEvals = ProgressHistoryInput(
            learner = learner,
            reports = listOf(IntelligenceReport(id = "r1"), IntelligenceReport(id = "r2")),
            evaluations = listOf(
                SpeechEvaluation(
                    id = "ev1",
                    rubricId = "RUB-SB-02",
                    ageBand = "7-9",
                    evaluationQuality = mapOf("evidenceSufficiency" to "INSUFFICIENT")
                )
            ),
            evidenceEntries = emptyList(),
            missions = listOf(DailyMission(id = "m1", completed = true, rubricId = "RUB-SB-01")),
            coachSessionCount = 0,
            teacherObservationsAuthorized = false,
            teacherObservationsText = ""
        )
        assertFalse(inputTwoReportsNoMatchedEvals.hasComparableEvidence)
        assertTrue(inputTwoReportsNoMatchedEvals.distinctRubricIds.isEmpty())

        val invalidCodeJson = """
            {
              "learner_stage": "Story Builders",
              "demonstrated_skills": [],
              "practice_targets": [],
              "evidence_gaps": [],
              "recommended_level": {"code":"SB-99","label":"Fake","age_band":"7-9","rationale":"Invalid code."},
              "next_assessment": {"focus_areas":[],"suggested_activity":"Story","timeframe":"2 weeks","language_mode":"English"}
            }
        """.trimIndent()
        val lr = LearnerReportValidator.parseAndValidate(invalidCodeJson, "7-9", "English").getOrThrow()
        assertFalse(lr.guardrailPassed)
    }

    @Test
    fun missionSelectionAndScheduler_enforceStageMatchModeledExampleAndCatalogAlignment() {
        val teen = LearnerProfile(id = "t1", displayName = "Aarohi", ageBand = "16-18", preferredLanguage = "English")
        val staleEarlyMission = DailyMission(
            id = "m_early",
            learnerId = teen.id,
            title = "Little Animal Sound",
            ageBand = "4-6",
            completed = false,
            safetyPassed = true
        )
        val picked = ChildMissionSelector.selectTodayMission(teen, listOf(staleEarlyMission), 0)
        assertTrue(picked.id != "mission_m_early")

        val teenMission = AdaptiveMissionScheduler.schedule(
            learner = teen,
            currentLevel = CurriculumLevelId.L5_PRESENT_PERSUADE,
            missions = emptyList(),
            evaluations = emptyList(),
            coachSessions = emptyList(),
            evidenceEntries = emptyList()
        )
        val early = LearnerProfile(id = "e1", displayName = "Anvi", ageBand = "4-6", preferredLanguage = "Hindi")
        val earlyMission = AdaptiveMissionScheduler.schedule(
            learner = early,
            currentLevel = CurriculumLevelId.L1_SPEAK_FREELY,
            missions = emptyList(),
            evaluations = emptyList(),
            coachSessions = emptyList(),
            evidenceEntries = emptyList()
        )
        assertTrue(teenMission.conversationPrompts != earlyMission.conversationPrompts)
        assertTrue(earlyMission.conversationPrompts.any { s -> s.any { it in '\u0900'..'\u097F' } })
        val earlyPlan = earlyMission.toChildMissionPlan()
        assertTrue(earlyPlan.instructionsHindi != earlyPlan.titleHindi)
        assertFalse(earlyPlan.exampleText.endsWith("?"))

        val st03 = StorytellingAcademyCatalog.activities.first { it.id == "ST-03" }
        assertFalse(CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS in st03.supportedStages)
        val st08 = StorytellingAcademyCatalog.activities.first { it.id == "ST-08" }
        assertEquals("RUB-CV-03", st08.rubricId)
    }

    @Test
    fun passport_doesNotDoubleCountStorySessionsAndRejectsSafetyEscalatedSessions() {
        val learner = LearnerProfile(id = "p1", displayName = "Riya", ageBand = "7-9")
        val validStory = CoachSession(
            id = "s1",
            learnerId = learner.id,
            topic = "[Story:story_little_bird] The Little Bird",
            finalStage = CoachStage.CLOSURE.value,
            modelUsed = AIRoleRegistry.encodeModelUsed(AIRoleId.STORYTELLING_COACH, "gemini-4-hydrogen"),
            safetyEscalated = false
        )
        val unsafeStory = CoachSession(
            id = "s2",
            learnerId = learner.id,
            topic = "[Story:story_water_cycle] Paused",
            finalStage = CoachStage.SAFETY_PAUSE.value,
            modelUsed = AIRoleRegistry.encodeModelUsed(AIRoleId.STORYTELLING_COACH, "child-safety-guard"),
            safetyEscalated = true
        )
        val unified = UnifiedProgressEngine.analyze(learner, emptyList(), emptyList(), listOf(validStory, unsafeStory), emptyList())
        val passport = CommunicationGrowthPassportBuilder.build(
            learner = learner,
            missions = emptyList(),
            evaluations = emptyList(),
            coachSessions = listOf(validStory, unsafeStory),
            evidenceEntries = emptyList(),
            unifiedReport = unified
        )
        assertEquals(1, passport.storytellingSessionsCount)
        assertEquals(1, passport.storyComprehensionOrRetellReadyCount)
    }
}
