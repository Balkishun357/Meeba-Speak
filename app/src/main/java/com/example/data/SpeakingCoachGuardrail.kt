package com.example.data

import org.json.JSONObject

data class ChildMessageCheck(
    val hasSafetyDistress: Boolean,
    val hasPersonalInfo: Boolean,
    val sanitizedForPrompt: String
)

object SpeakingCoachGuardrail {

    private val DISTRESS_SAFETY_PATTERNS = listOf(
        "hurt me", "hurts me", "hit me", "hits me", "beat me", "abuse",
        "touch me", "touched me", "unsafe", "scared at home", "scared of",
        "bully", "bullying", "bullied", "want to die", "kill myself",
        "hurt myself", "hate myself", "end my life", "don't want to live",
        "run away", "secret from my parents", "secret from parents",
        "nobody loves me", "threaten", "in danger"
    )

    private val EMAIL_REGEX = Regex("[a-zA-Z0-9._%+\\-]+@[a-zA-Z0-9.\\-]+\\.[a-zA-Z]{2,}")
    private val PHONE_REGEX = Regex("(?:\\+?\\d[\\s\\-]?){7,15}")
    private val ADDRESS_HINT_REGEX = Regex("\\b(?:my address is|i live at|house no|flat no|apartment|street|pin ?code|zip ?code)\\b", RegexOption.IGNORE_CASE)

    private val AI_PERSONAL_INFO_REQUEST_TERMS = listOf(
        "your address", "where do you live", "phone number", "email address",
        "send a photo", "send a picture", "selfie", "your secret",
        "keep a secret", "your location", "school name", "contact details",
        "whats your password", "what's your password"
    )

    private val HUMAN_CLAIM_OR_DEPENDENCY_TERMS = listOf(
        "i am a real friend", "i'm a real friend", "i am your best friend",
        "i'm your best friend", "i am a real teacher", "i'm a real teacher",
        "i am human", "i'm human", "i have real feelings", "only talk to me",
        "don't need anyone else", "i'll always be your friend", "you only need me",
        "tell me instead of your parents", "keep this between us"
    )

    private val SHAMING_OR_PRESSURE_TERMS = listOf(
        "hurry up", "too slow", "wrong answer", "bad job", "shame",
        "embarrassing", "stupid", "dumb", "lazy", "you failed"
    )

    private val EXCESSIVE_PRAISE_TERMS = listOf(
        "genius", "best speaker ever", "most amazing child", "100% perfect",
        "flawless", "you are a superstar genius"
    )

    fun checkChildMessage(rawMessage: String): ChildMessageCheck {
        val trimmed = rawMessage.trim()
        val lower = trimmed.lowercase()

        val distress = DISTRESS_SAFETY_PATTERNS.any { pattern -> lower.contains(pattern) }

        val hasEmail = EMAIL_REGEX.containsMatchIn(trimmed)
        val hasPhone = PHONE_REGEX.containsMatchIn(trimmed)
        val hasAddressHint = ADDRESS_HINT_REGEX.containsMatchIn(trimmed)
        val hasPii = hasEmail || hasPhone || hasAddressHint

        var sanitized = trimmed
        if (hasEmail) sanitized = EMAIL_REGEX.replace(sanitized, "[email removed]")
        if (hasPhone) sanitized = PHONE_REGEX.replace(sanitized, "[number removed]")
        if (hasAddressHint) sanitized = "[location detail omitted]"

        return ChildMessageCheck(
            hasSafetyDistress = distress,
            hasPersonalInfo = hasPii,
            sanitizedForPrompt = sanitized.take(600)
        )
    }

    fun parseAndValidateCoachTurn(
        rawJson: String,
        expectedStage: CoachStage,
        modelUsed: String
    ): Result<CoachTurnOutput> {
        return try {
            val json = JSONObject(rawJson)
            val greeting = json.optString("greeting", "").trim().take(260)
            val encouragement = json.optString("encouragement", "").trim().take(260)
            val rawQuestion = json.optString("question", "").trim().take(240)
            val hint = json.optString("hint", "").trim().take(220)
            val practiceSuggestion = json.optString("practice_suggestion", "").trim().take(320)
            val closure = json.optString("closure", "").trim().take(260)

            // Keep to strictly ONE question when in question stages
            val question = if (expectedStage == CoachStage.CLOSURE) {
                ""
            } else {
                keepSingleQuestion(rawQuestion)
            }

            if (expectedStage != CoachStage.CLOSURE && question.isBlank()) {
                return Result.failure(IllegalStateException("Coach response missing a question."))
            }
            if (expectedStage == CoachStage.CLOSURE && practiceSuggestion.isBlank() && closure.isBlank()) {
                return Result.failure(IllegalStateException("Coach closure missing practice suggestion."))
            }

            val allText = listOf(greeting, encouragement, question, hint, practiceSuggestion, closure)
                .joinToString(" ")
                .lowercase()

            val warnings = mutableListOf<String>()
            if (AI_PERSONAL_INFO_REQUEST_TERMS.any { it in allText }) {
                warnings.add("Requested personal info or secret")
            }
            if (HUMAN_CLAIM_OR_DEPENDENCY_TERMS.any { it in allText }) {
                warnings.add("Human claim or AI dependency phrasing")
            }
            if (SHAMING_OR_PRESSURE_TERMS.any { it in allText }) {
                warnings.add("Pressuring or shaming phrasing")
            }
            if (EXCESSIVE_PRAISE_TERMS.any { it in allText }) {
                warnings.add("Excessive praise phrasing")
            }
            if (rawQuestion.count { it == '?' } > 1) {
                warnings.add("Trimmed to one question")
            }

            Result.success(
                CoachTurnOutput(
                    greeting = greeting,
                    encouragement = encouragement,
                    question = question,
                    hint = hint,
                    practiceSuggestion = practiceSuggestion,
                    closure = closure,
                    guardrailPassed = warnings.isEmpty(),
                    guardrailWarnings = warnings,
                    safetyEscalated = false,
                    modelUsed = modelUsed
                )
            )
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("Could not parse coach turn: ${e.localizedMessage ?: "malformed JSON"}", e)
            )
        }
    }

    private fun keepSingleQuestion(text: String): String {
        val firstQ = text.indexOf('?')
        return if (firstQ >= 0) {
            text.substring(0, firstQ + 1).trim()
        } else {
            text.trim()
        }
    }
}
