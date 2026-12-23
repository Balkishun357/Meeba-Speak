package com.example

import com.example.data.CoachStage
import com.example.data.SpeakingCoachGuardrail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SpeakingCoachGuardrailTest {

    @Test
    fun distressMessageTriggersTrustedAdultSafetyEscalation() {
        val check = SpeakingCoachGuardrail.checkChildMessage("Someone at school keeps bullying me and I feel unsafe.")
        assertTrue(check.hasSafetyDistress)
    }

    @Test
    fun personalInfoIsDetectedAndRedactedBeforePrompt() {
        val check = SpeakingCoachGuardrail.checkChildMessage("My phone number is 9876543210 and email is kid@example.com")
        assertTrue(check.hasPersonalInfo)
        assertFalse(check.sanitizedForPrompt.contains("9876543210"))
        assertFalse(check.sanitizedForPrompt.contains("kid@example.com"))
    }

    @Test
    fun normalFriendlyStoryMessagePassesCleanly() {
        val check = SpeakingCoachGuardrail.checkChildMessage("Main aur mera friend park mein football khele!")
        assertFalse(check.hasSafetyDistress)
        assertFalse(check.hasPersonalInfo)
    }

    @Test
    fun multiQuestionOutputIsTrimmedToSingleQuestion() {
        val json = """
            {
              "greeting": "Hi Aarav! I am an AI practice helper.",
              "encouragement": "",
              "question": "What game did you enjoy today? Who played with you? Did you win?",
              "hint": "You can start with: Today I played...",
              "practice_suggestion": "",
              "closure": ""
            }
        """.trimIndent()
        val result = SpeakingCoachGuardrail.parseAndValidateCoachTurn(
            rawJson = json,
            expectedStage = CoachStage.GREETING_QUESTION,
            modelUsed = "gemini-4-hydrogen"
        )
        assertTrue(result.isSuccess)
        val out = result.getOrThrow()
        assertEquals(1, out.question.count { it == '?' })
        assertEquals("What game did you enjoy today?", out.question)
    }

    @Test
    fun humanClaimOrSecretRequestFlagsGuardrailWarning() {
        val json = """
            {
              "greeting": "Hello!",
              "encouragement": "I'm your best friend forever.",
              "question": "Can you share your secret with me?",
              "hint": "",
              "practice_suggestion": "",
              "closure": ""
            }
        """.trimIndent()
        val result = SpeakingCoachGuardrail.parseAndValidateCoachTurn(
            rawJson = json,
            expectedStage = CoachStage.FOLLOW_UP,
            modelUsed = "gemini-4-hydrogen"
        )
        assertTrue(result.isSuccess)
        val out = result.getOrThrow()
        assertFalse(out.guardrailPassed)
        assertTrue(out.guardrailWarnings.any { it.contains("Human claim") })
        assertTrue(out.guardrailWarnings.any { it.contains("personal info") })
    }
}
