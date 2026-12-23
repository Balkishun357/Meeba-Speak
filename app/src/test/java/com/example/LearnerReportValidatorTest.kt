package com.example

import com.example.data.LearnerReportValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LearnerReportValidatorTest {

    private fun sampleJson(
        stage: String = "Story Builders",
        levelCode: String = "SB-2",
        rationale: String = "Grounded in Aarav's own observed show-and-tell sequence.",
        assumptionsNote: String = "Did not assume confidence from speaking volume and avoids diagnosing speech disorders."
    ): String = """
        {
          "learner_stage": "$stage",
          "demonstrated_skills": [
            {
              "skill": "Topic sequencing",
              "evidence": "Listed planets in order during home show-and-tell",
              "context": "Home",
              "language_noted": "Mixed / Code-Switched",
              "verification_status": "OBSERVED"
            }
          ],
          "practice_targets": [
            {
              "objective": "Add cause-and-effect connectors",
              "grounded_in": "Observed planet description",
              "bilingual_activity": "Retell a cricket moment using because / kyunki",
              "timeframe": "Next 3 weeks"
            }
          ],
          "evidence_gaps": [
            {
              "area": "Peer discussion",
              "status": "unknown",
              "unknown_detail": "No peer observation recorded yet",
              "suggested_observation": "Log one small-group reading moment"
            }
          ],
          "recommended_level": {
            "code": "$levelCode",
            "label": "Sequenced Bilingual Storytelling",
            "age_band": "7-9",
            "rationale": "$rationale"
          },
          "next_assessment": {
            "focus_areas": ["Sequencing", "Peer turn-taking"],
            "suggested_activity": "Two-minute bilingual comic strip retell",
            "timeframe": "3 weeks",
            "language_mode": "Bilingual Hindi-English"
          },
          "self_comparison_note": "Baseline established for future self-comparison.",
          "assumptions_avoided_note": "$assumptionsNote"
        }
    """.trimIndent()

    @Test
    fun validBilingualReportPassesAllGuardrails() {
        val result = LearnerReportValidator.parseAndValidate(
            rawJson = sampleJson(),
            ageBand = "7-9",
            preferredLanguage = "Bilingual Hindi-English"
        )
        assertTrue(result.isSuccess)
        val payload = result.getOrThrow()
        assertTrue(payload.guardrailPassed)
        assertEquals("SB-2", payload.recommendedLevel)
        assertTrue(payload.guardrailChecks.contains("Bilingual-aware"))
        assertTrue(payload.guardrailChecks.contains("Non-diagnostic"))
        assertTrue(payload.guardrailChecks.contains("No harmful labels"))
    }

    @Test
    fun missingRequiredFieldFailsValidation() {
        val badJson = """{ "learner_stage": "Story Builders" }"""
        val result = LearnerReportValidator.parseAndValidate(badJson, "7-9", "English")
        assertTrue(result.isFailure)
    }

    @Test
    fun diagnosticTermFlagsGuardrailFailure() {
        val result = LearnerReportValidator.parseAndValidate(
            rawJson = sampleJson(rationale = "May indicate a speech disorder requiring therapy."),
            ageBand = "7-9",
            preferredLanguage = "English"
        )
        assertTrue(result.isSuccess)
        val payload = result.getOrThrow()
        assertFalse(payload.guardrailPassed)
        assertTrue(payload.flaggedTerms.contains("speech disorder"))
    }

    @Test
    fun labelingTermFlagsGuardrailFailure() {
        val result = LearnerReportValidator.parseAndValidate(
            rawJson = sampleJson(rationale = "This weak child struggles compared to siblings."),
            ageBand = "7-9",
            preferredLanguage = "English"
        )
        assertTrue(result.isSuccess)
        val payload = result.getOrThrow()
        assertFalse(payload.guardrailPassed)
        assertTrue(payload.flaggedTerms.any { it.contains("weak child") })
    }

    @Test
    fun mismatchedCurriculumBandFlagsGuardrailFailure() {
        val result = LearnerReportValidator.parseAndValidate(
            rawJson = sampleJson(levelCode = "CC-1"),
            ageBand = "7-9",
            preferredLanguage = "Hindi"
        )
        assertTrue(result.isSuccess)
        assertFalse(result.getOrThrow().guardrailPassed)
    }
}
