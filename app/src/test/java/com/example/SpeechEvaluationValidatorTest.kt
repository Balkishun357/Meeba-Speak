package com.example

import com.example.data.AudioFeaturesInput
import com.example.data.SpeechEvaluationRequest
import com.example.data.SpeechEvaluationValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SpeechEvaluationValidatorTest {

    private fun sampleRequest(
        transcript: String = "First we went to the park, phir I saw a big kite flying high.",
        audioFeatures: AudioFeaturesInput = AudioFeaturesInput(available = false)
    ) = SpeechEvaluationRequest(
        ageBand = "7-9",
        targetSkill = "Story Sequencing",
        language = "Bilingual Hindi-English",
        activityInstructions = "Tell a short story using beginning, middle, and end.",
        transcript = transcript,
        audioFeatures = audioFeatures,
        rubricId = "RUB-SB-02",
        rubricCriteria = "Sequenced bilingual storytelling rubric.",
        previousEvidenceSummary = "Shared 2-step home moments before."
    )

    private fun sampleEvalJson(
        speechClarityStatus: String = "INSUFFICIENT_EVIDENCE",
        speechClarityScore: String = "null",
        fluencyStatus: String = "INSUFFICIENT_EVIDENCE",
        fluencyScore: String = "null",
        strengths: String = """["Used natural Hindi-English connector 'phir'", "Included clear sequence from park to kite"]""",
        improvements: String = """[
          {"target_skill":"Story ending","action":"Add one sentence describing how the kite moment ended.","grounded_in":"Transcript stopped after seeing the kite."}
        ]""",
        rationaleExtra: String = "Grounded in transcript text only."
    ): String = """
        {
          "scores": {
            "task_completion": {"status":"SCORED","score":3,"rationale":"Shared two ordered story events."},
            "speech_clarity": {"status":"$speechClarityStatus","score":$speechClarityScore,"rationale":"Audio features unavailable."},
            "sentence_formation": {"status":"SCORED","score":3,"rationale":"Connected clauses smoothly."},
            "fluency_and_pauses": {"status":"$fluencyStatus","score":$fluencyScore,"rationale":"Audio features unavailable."},
            "vocabulary": {"status":"SCORED","score":3,"rationale":"Effective bilingual word choice. $rationaleExtra"},
            "speech_organisation": {"status":"SCORED","score":3,"rationale":"Clear opening and middle."},
            "relevance_of_ideas": {"status":"SCORED","score":4,"rationale":"Ideas directly matched the park story task."},
            "age_appropriate_objectives": {"status":"SCORED","score":3,"rationale":"Aligned with SB-2 bilingual sequencing."}
          },
          "evidence": [
            {
              "dimension": "vocabulary",
              "source": "TRANSCRIPT",
              "quote_or_feature": "phir I saw a big kite",
              "note": "Natural Hindi-English code-switching."
            }
          ],
          "strengths": $strengths,
          "improvement_targets": $improvements,
          "evaluation_quality": {
            "transcript_status": "SUFFICIENT",
            "audio_features_status": "UNAVAILABLE",
            "evidence_sufficiency": "PARTIAL",
            "possible_transcript_errors": "No obvious ASR typos noted.",
            "missing_evidence_notes": ["Speech clarity and pause timing require audio features."],
            "rubric_id": "RUB-SB-02",
            "guardrail_notes": "Did not diagnose disorders or penalise accents."
          }
        }
    """.trimIndent()

    @Test
    fun validBilingualEvaluationWithoutAudioPassesAllGuardrails() {
        val result = SpeechEvaluationValidator.parseAndValidate(
            rawJson = sampleEvalJson(),
            request = sampleRequest()
        )
        assertTrue(result.isSuccess)
        val payload = result.getOrThrow()
        assertTrue(payload.guardrailPassed)
        assertEquals(8, payload.scores.size)
        val clarity = payload.scores.first { it.dimensionKey == "speech_clarity" }
        assertEquals("INSUFFICIENT_EVIDENCE", clarity.status)
        assertNull(clarity.score)
        assertTrue(payload.guardrailChecks.contains("Max 2 improvements"))
        assertTrue(payload.guardrailChecks.contains("Audio gap flagged"))
    }

    @Test
    fun scoringAudioDimensionsWithoutAudioFeaturesFlagsGuardrailFailure() {
        val result = SpeechEvaluationValidator.parseAndValidate(
            rawJson = sampleEvalJson(speechClarityStatus = "SCORED", speechClarityScore = "4"),
            request = sampleRequest(audioFeatures = AudioFeaturesInput(available = false))
        )
        assertTrue(result.isSuccess)
        val payload = result.getOrThrow()
        assertFalse(payload.guardrailPassed)
        assertTrue(payload.flaggedIssues.any { it.contains("without audio features") })
    }

    @Test
    fun moreThanTwoImprovementsIsFlaggedAndCapped() {
        val threeImprovements = """[
          {"target_skill":"Ending","action":"Add an ending line.","grounded_in":"Transcript"},
          {"target_skill":"Detail","action":"Add one color detail.","grounded_in":"Transcript"},
          {"target_skill":"Opening","action":"Try a fun greeting.","grounded_in":"Transcript"}
        ]"""
        val result = SpeechEvaluationValidator.parseAndValidate(
            rawJson = sampleEvalJson(improvements = threeImprovements),
            request = sampleRequest()
        )
        assertTrue(result.isSuccess)
        val payload = result.getOrThrow()
        assertFalse(payload.guardrailPassed)
        assertEquals(2, payload.improvementTargets.size)
    }

    @Test
    fun diagnosticOrAccentPenaltyLanguageFlagsGuardrailFailure() {
        val result = SpeechEvaluationValidator.parseAndValidate(
            rawJson = sampleEvalJson(rationaleExtra = "Possible speech disorder and bad accent."),
            request = sampleRequest()
        )
        assertTrue(result.isSuccess)
        val payload = result.getOrThrow()
        assertFalse(payload.guardrailPassed)
        assertTrue(payload.flaggedIssues.any { it.contains("Diagnostic") })
        assertTrue(payload.flaggedIssues.any { it.contains("Inference/shaming") })
    }

    @Test
    fun missingRequiredKeyFailsValidation() {
        val result = SpeechEvaluationValidator.parseAndValidate("""{"scores":{}}""", sampleRequest())
        assertTrue(result.isFailure)
    }
}
