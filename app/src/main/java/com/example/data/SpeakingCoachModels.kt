package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class CoachStage(val value: String, val label: String, val stepNumber: Int) {
    READY("READY", "Ready", 0),
    GREETING_QUESTION("GREETING_QUESTION", "Question 1", 1),
    FOLLOW_UP("FOLLOW_UP", "Follow-up", 2),
    CLOSURE("CLOSURE", "Practice & Close", 3),
    SAFETY_PAUSE("SAFETY_PAUSE", "Trusted Adult Support", 3);

    companion object {
        fun fromRaw(raw: String?): CoachStage =
            entries.firstOrNull { it.value == raw } ?: READY
    }
}

object SpeakingCoachConstants {
    val SUGGESTED_TOPICS = listOf(
        "Favorite game",
        "A fun day",
        "Animal story",
        "Science wonder",
        "Yummy food",
        "Helping someone"
    )

    const val AI_IDENTITY_NOTE = "Practice helper (AI tool) — not a real person, friend, or teacher."
    const val SAFETY_SUPPORT_MESSAGE =
        "Thank you for telling me. I am just an AI practice tool, not a real person, so I cannot keep you safe. " +
            "Please talk right away with a trusted adult near you — like a parent, caregiver, or teacher. " +
            "They care about you and can help. Let's pause our speaking game here."
    const val PRIVACY_REMINDER =
        "Let's keep private info safe! Please don't share secrets, phone numbers, addresses, emails, location, or photos."
}

data class CoachTurnRequest(
    val stage: CoachStage,
    val ageBand: String,
    val preferredLanguage: String,
    val topic: String,
    val missionContext: String = "",
    val firstChildResponse: String = "",
    val secondChildResponse: String = "",
    val priorQuestion: String = ""
)

data class CoachTurnOutput(
    val greeting: String = "",
    val encouragement: String = "",
    val question: String = "",
    val hint: String = "",
    val practiceSuggestion: String = "",
    val closure: String = "",
    val guardrailPassed: Boolean = true,
    val guardrailWarnings: List<String> = emptyList(),
    val safetyEscalated: Boolean = false,
    val privacyRedacted: Boolean = false,
    val modelUsed: String = ""
)

@Keep
@IgnoreExtraProperties
data class CoachSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val learnerId: String = "",
    val ageBand: String = "7-9",
    val language: String = "Bilingual Hindi-English",
    val topic: String = "",
    val finalStage: String = CoachStage.CLOSURE.value,
    val firstQuestion: String = "",
    val followUpQuestion: String = "",
    val practiceSuggestion: String = "",
    val closureMessage: String = "",
    val safetyEscalated: Boolean = false,
    val guardrailPassed: Boolean = true,
    val modelUsed: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
