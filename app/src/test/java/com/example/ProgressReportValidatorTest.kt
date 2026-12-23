package com.example

import com.example.data.DailyMission
import com.example.data.EvidenceEntry
import com.example.data.EvidenceSourceType
import com.example.data.IntelligenceReport
import com.example.data.LearnerProfile
import com.example.data.ProgressHistoryInput
import com.example.data.ProgressReportValidator
import com.example.data.SpeechEvaluation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProgressReportValidatorTest {

    private fun sampleLearner() = LearnerProfile(
        id = "l1",
        displayName = "Aarav",
        ageBand = "7-9",
        grade = "Grade 3",
        preferredLanguage = "Bilingual Hindi-English",
        baselineSummary = "Shares short 1-sentence descriptions in Hindi-English."
    )

    private fun sampleInput(
        evals: List<SpeechEvaluation> = emptyList(),
        reports: List<IntelligenceReport> = emptyList(),
        missions: List<DailyMission> = emptyList(),
        teacherAuthorized: Boolean = false,
        teacherText: String = ""
    ) = ProgressHistoryInput(
        learner = sampleLearner(),
        reports = reports,
        evaluations = evals,
        evidenceEntries = listOf(
            EvidenceEntry(
                id = "e1",
                sourceType = EvidenceSourceType.PARENT_OBSERVATION.value,
                title = "Dinner chat",
                observedFact = "Retold cricket moment in Hindi with English words."
            )
        ),
        missions = missions,
        coachSessionCount = 2,
        teacherObservationsAuthorized = teacherAuthorized,
        teacherObservationsText = teacherText
    )

    private fun sampleJson(
        trendStatus: String = "STEADY",
        rubricNote: String = "Same rubric used.",
        rubricChanges: String = "No rubric change.",
        parentReport: String = "Aarav participated warmly in practice sessions.",
        summaryExtra: String = ""
    ): String = """
        {
          "overall_learning_summary": {
            "summary_text": "Grounded strictly in observed history. $summaryExtra",
            "baseline_comparison": "Compared against Aarav's own starting baseline.",
            "participation_vs_mastery": "2 coach sessions count as participation, not verified mastery.",
            "parent_report_plain_language": "$parentReport"
          },
          "skill_trends": [
            {
              "skill": "Story sequencing",
              "trend_status": "$trendStatus",
              "comparable_evidence": true,
              "rubric_or_difficulty_note": "$rubricNote",
              "evidence_summary": "Grounded in available records."
            }
          ],
          "evidence_quality": {
            "overall_rating": "MODERATE",
            "rubric_or_difficulty_changes": "$rubricChanges",
            "insufficient_or_contradictory_notes": ["Audio clarity features unavailable."]
          },
          "strengths": ["Uses Hindi-English code-switching naturally"],
          "practice_priorities": [
            {
              "skill": "Story ending",
              "reason": "Often brief.",
              "next_objective": "Add one closing sentence.",
              "grounded_in": "Parent observation"
            }
          ],
          "recommended_activities": [
            {
              "title": "Dinner Story Finish",
              "focus_skill": "Story ending",
              "language_mode": "Bilingual Hindi-English",
              "duration": "8 minutes",
              "activity_type": "Offline speaking practice",
              "parent_tip": "Ask warmly what happened at the end."
            }
          ]
        }
    """.trimIndent()

    @Test
    fun validComparableProgressReportPassesAllGuardrails() {
        val evals = listOf(
            SpeechEvaluation(
                id = "ev1",
                rubricId = "RUB-SB-02",
                ageBand = "7-9",
                evaluationQuality = mapOf("evidenceSufficiency" to "SUFFICIENT")
            ),
            SpeechEvaluation(
                id = "ev2",
                rubricId = "RUB-SB-02",
                ageBand = "7-9",
                evaluationQuality = mapOf("evidenceSufficiency" to "SUFFICIENT")
            )
        )
        val result = ProgressReportValidator.parseAndValidate(
            rawJson = sampleJson(trendStatus = "IMPROVING"),
            input = sampleInput(evals = evals)
        )
        assertTrue(result.isSuccess)
        val payload = result.getOrThrow()
        assertTrue(payload.guardrailPassed)
        assertEquals("IMPROVING", payload.skillTrends.first().trendStatus)
        assertTrue(payload.guardrailChecks.contains("Teacher input excluded"))
    }

    @Test
    fun unwarrantedImprovementWithoutComparableEvidenceIsFlaggedAndSanitized() {
        val result = ProgressReportValidator.parseAndValidate(
            rawJson = sampleJson(trendStatus = "IMPROVING"),
            input = sampleInput(evals = listOf(SpeechEvaluation(id = "ev1", rubricId = "RUB-SB-02", ageBand = "7-9")))
        )
        assertTrue(result.isSuccess)
        val payload = result.getOrThrow()
        assertFalse(payload.guardrailPassed)
        assertEquals("INSUFFICIENT_EVIDENCE", payload.skillTrends.first().trendStatus)
        assertTrue(payload.flaggedIssues.any { it.contains("comparable evidence") })
    }

    @Test
    fun missedRubricChangeIsFlagged() {
        val evals = listOf(
            SpeechEvaluation(
                id = "ev1",
                rubricId = "RUB-SB-01",
                ageBand = "7-9",
                evaluationQuality = mapOf("evidenceSufficiency" to "SUFFICIENT")
            ),
            SpeechEvaluation(
                id = "ev2",
                rubricId = "RUB-SB-02",
                ageBand = "7-9",
                evaluationQuality = mapOf("evidenceSufficiency" to "SUFFICIENT")
            )
        )
        val result = ProgressReportValidator.parseAndValidate(
            rawJson = sampleJson(trendStatus = "STEADY", rubricNote = "", rubricChanges = ""),
            input = sampleInput(evals = evals)
        )
        assertTrue(result.isSuccess)
        val payload = result.getOrThrow()
        assertFalse(payload.guardrailPassed)
        assertTrue(payload.flaggedIssues.any { it.contains("Rubric or difficulty change") })
    }

    @Test
    fun medicalOrPredictiveOrPeerComparisonTermsAreFlagged() {
        val result = ProgressReportValidator.parseAndValidate(
            rawJson = sampleJson(
                summaryExtra = "Guaranteed to succeed and ahead of peers with possible dyslexia."
            ),
            input = sampleInput()
        )
        assertTrue(result.isSuccess)
        val payload = result.getOrThrow()
        assertFalse(payload.guardrailPassed)
        assertTrue(payload.flaggedIssues.any { it.contains("Medical/psychological") })
        assertTrue(payload.flaggedIssues.any { it.contains("Prediction/peer-comparison") })
    }

    @Test
    fun missingRequiredKeyFailsValidation() {
        val result = ProgressReportValidator.parseAndValidate("""{"strengths":[]}""", sampleInput())
        assertTrue(result.isFailure)
    }

    @Test
    fun teacherInputIncludedOnlyWhenAuthorizedAndNonBlank() {
        val inputUnauth = sampleInput(teacherAuthorized = false, teacherText = "Some teacher note")
        val r1 = ProgressReportValidator.parseAndValidate(sampleJson(), inputUnauth).getOrThrow()
        assertFalse(r1.evidenceQuality.teacherObservationsAuthorized)

        val inputAuth = sampleInput(teacherAuthorized = true, teacherText = "Shared two examples in class.")
        val r2 = ProgressReportValidator.parseAndValidate(sampleJson(), inputAuth).getOrThrow()
        assertTrue(r2.evidenceQuality.teacherObservationsAuthorized)
        assertTrue(r2.guardrailChecks.contains("Teacher input authorized"))
    }
}
