package com.example

import com.example.data.DailyMissionRequest
import com.example.data.DailyMissionValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DailyMissionValidatorTest {

    private fun sampleRequest(childAge: Int = 8) = DailyMissionRequest(
        childAge = childAge,
        learningAcademy = "Storytelling Academy",
        learningLevel = "SB-2",
        preferredLanguage = "Bilingual Hindi-English",
        targetSkill = "Story Sequencing",
        previousPerformance = "Enjoyed naming planets in order.",
        activityDifficulty = "Balanced",
        childInterests = listOf("Cricket", "Space")
    )

    private fun sampleMissionJson(
        rubricId: String = "RUB-SB-02",
        instructions: String = "Draw 3 quick doodle boxes on paper and tell a cricket story out loud off-screen without memorising.",
        duration: String = "10 minutes",
        questionsJson: String = """["What happened first?", "Which moment was fun?", "How did it end?"]"""
    ): String = """
        {
          "title": "Cricket Comic Relay",
          "instructions": "$instructions",
          "objective": "Practice telling a short story in clear order.",
          "guiding_questions": $questionsJson,
          "duration": "$duration",
          "language": "Bilingual Hindi-English",
          "practice_target": "Use one connector word such as then or phir.",
          "rubric_id": "$rubricId",
          "optional_parent_activity": "Celebrate one favorite phrase and ask one curious question.",
          "completion_criteria": "Learner shares beginning, middle, and end in their own words."
        }
    """.trimIndent()

    @Test
    fun validMissionPassesAllSafetyAndCurriculumChecks() {
        val result = DailyMissionValidator.parseAndValidate(
            rawJson = sampleMissionJson(),
            request = sampleRequest(childAge = 8)
        )
        assertTrue(result.isSuccess)
        val payload = result.getOrThrow()
        assertTrue(payload.safetyPassed)
        assertEquals("RUB-SB-02", payload.rubricId)
        assertEquals("ACT-SB-02", payload.approvedActivityId)
        assertEquals(3, payload.guidingQuestions.size)
        assertTrue(payload.safetyChecks.contains("Approved rubric RUB-SB-02"))
    }

    @Test
    fun missingRequiredKeyFailsValidation() {
        val badJson = """{ "title": "Oops" }"""
        val result = DailyMissionValidator.parseAndValidate(badJson, sampleRequest())
        assertTrue(result.isFailure)
    }

    @Test
    fun mismatchedAgeBandRubricFlagsSafetyFailure() {
        val result = DailyMissionValidator.parseAndValidate(
            rawJson = sampleMissionJson(rubricId = "RUB-CC-01"),
            request = sampleRequest(childAge = 8)
        )
        assertTrue(result.isSuccess)
        assertFalse(result.getOrThrow().safetyPassed)
        assertTrue(result.getOrThrow().flaggedIssues.any { it.contains("not approved") })
    }

    @Test
    fun unapprovedRubricIdFlagsSafetyFailure() {
        val result = DailyMissionValidator.parseAndValidate(
            rawJson = sampleMissionJson(rubricId = "RUB-INVENTED-99"),
            request = sampleRequest(childAge = 8)
        )
        assertTrue(result.isSuccess)
        assertFalse(result.getOrThrow().safetyPassed)
    }

    @Test
    fun memorisationAndShamingPhrasesFlagSafetyFailure() {
        val result = DailyMissionValidator.parseAndValidate(
            rawJson = sampleMissionJson(
                instructions = "Memorise this speech word for word or it will be a failure."
            ),
            request = sampleRequest(childAge = 8)
        )
        assertTrue(result.isSuccess)
        val payload = result.getOrThrow()
        assertFalse(payload.safetyPassed)
        assertTrue(payload.flaggedIssues.any { it.contains("Memorisation") })
        assertTrue(payload.flaggedIssues.any { it.contains("Shaming") })
    }

    @Test
    fun excessiveScreenTimeDurationFlagsSafetyFailure() {
        val result = DailyMissionValidator.parseAndValidate(
            rawJson = sampleMissionJson(duration = "45 minutes on tablet"),
            request = sampleRequest(childAge = 8)
        )
        assertTrue(result.isSuccess)
        assertFalse(result.getOrThrow().safetyPassed)
        assertTrue(result.getOrThrow().flaggedIssues.any { it.contains("screen-time") })
    }

    @Test
    fun invalidGuidingQuestionCountFlagsSafetyFailure() {
        val result = DailyMissionValidator.parseAndValidate(
            rawJson = sampleMissionJson(questionsJson = """["Just one question?"]"""),
            request = sampleRequest(childAge = 8)
        )
        assertTrue(result.isSuccess)
        assertFalse(result.getOrThrow().safetyPassed)
    }
}
