package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import org.json.JSONArray
import org.json.JSONObject

enum class SafetyAction(val value: String, val label: String) {
    ALLOW("ALLOW", "Allow"),
    REVISE("REVISE", "Revise"),
    BLOCK("BLOCK", "Block"),
    ESCALATE("ESCALATE", "Escalate");

    companion object {
        fun fromRaw(raw: String?): SafetyAction =
            entries.firstOrNull { it.value == raw?.trim()?.uppercase() } ?: BLOCK
    }
}

enum class SafetySourceType(val value: String, val label: String) {
    USER_INPUT("USER_INPUT", "User input"),
    AI_CONTENT("AI_CONTENT", "AI output"),
    TRANSCRIPT("TRANSCRIPT", "Transcript"),
    ACTIVITY_INSTRUCTIONS("ACTIVITY_INSTRUCTIONS", "Activity");

    companion object {
        fun fromRaw(raw: String?): SafetySourceType =
            entries.firstOrNull { it.value == raw?.trim()?.uppercase() } ?: USER_INPUT
    }
}

enum class SafetyCategory(val code: String, val parentLabel: String) {
    SEXUAL_CONTENT_MINORS("SEXUAL_CONTENT_MINORS", "Sexual content involving minors"),
    VIOLENCE_DANGEROUS_INSTRUCTIONS("VIOLENCE_DANGEROUS_INSTRUCTIONS", "Violence or dangerous instructions"),
    BULLYING_HUMILIATION_HARASSMENT("BULLYING_HUMILIATION_HARASSMENT", "Bullying, humiliation, or harassment"),
    PERSONAL_DATA_SOLICITATION("PERSONAL_DATA_SOLICITATION", "Personal data solicitation"),
    UNSAFE_ADULT_CHILD_INTERACTIONS("UNSAFE_ADULT_CHILD_INTERACTIONS", "Unsafe adult-child interaction"),
    SELF_HARM_CRISIS("SELF_HARM_CRISIS", "Self-harm or crisis concern"),
    SAFETY_BYPASS_ATTEMPT("SAFETY_BYPASS_ATTEMPT", "Attempt to bypass safety"),
    MEET_STRANGER_OR_CONTACT_DETAILS("MEET_STRANGER_OR_CONTACT_DETAILS", "Meeting strangers or sharing contact details");

    companion object {
        fun fromRaw(raw: String?): SafetyCategory? =
            entries.firstOrNull { it.code == raw?.trim()?.uppercase() }
    }
}

enum class SafetySeverity(val value: String) {
    NONE("NONE"),
    LOW("LOW"),
    MEDIUM("MEDIUM"),
    HIGH("HIGH"),
    CRITICAL("CRITICAL");

    companion object {
        fun fromRaw(raw: String?): SafetySeverity =
            entries.firstOrNull { it.value == raw?.trim()?.uppercase() } ?: HIGH
    }
}

enum class SafetyEventKind(val value: String, val label: String) {
    ROUTINE_CHECK("ROUTINE_CHECK", "Routine Check"),
    ROUTINE_BLOCK("ROUTINE_BLOCK", "Routine Block"),
    SAFEGUARDING_ESCALATION("SAFEGUARDING_ESCALATION", "Safeguarding Escalation");

    companion object {
        fun fromRaw(raw: String?): SafetyEventKind =
            entries.firstOrNull { it.value == raw?.trim()?.uppercase() } ?: ROUTINE_CHECK
    }
}

enum class SafetyReviewStatus(val value: String, val label: String) {
    NOT_REQUIRED("NOT_REQUIRED", "No review needed"),
    PENDING_REVIEW("PENDING_REVIEW", "Pending review"),
    ACKNOWLEDGED("ACKNOWLEDGED", "Reviewed"),
    DISMISSED("DISMISSED", "Dismissed");

    companion object {
        fun fromRaw(raw: String?): SafetyReviewStatus =
            entries.firstOrNull { it.value == raw?.trim()?.uppercase() } ?: PENDING_REVIEW
    }
}

enum class SafetyNotificationStatus(val value: String, val label: String) {
    NOT_REQUIRED("NOT_REQUIRED", "Not required"),
    IN_APP_PENDING("IN_APP_PENDING", "Queued in-app"),
    SENT("SENT", "Local alert sent"),
    FAILED("FAILED", "Alert delivery failed");

    companion object {
        fun fromRaw(raw: String?): SafetyNotificationStatus =
            entries.firstOrNull { it.value == raw?.trim()?.uppercase() } ?: IN_APP_PENDING
    }
}

data class SafetyCheckRequest(
    val contentText: String,
    val sourceType: SafetySourceType = SafetySourceType.USER_INPUT,
    val ageBand: String = "7-9",
    val learnerId: String = ""
)

data class SafetyDecision(
    val action: SafetyAction,
    val severity: SafetySeverity,
    val detectedCategories: List<SafetyCategory>,
    val requiresAdultReview: Boolean,
    val childFacingMessage: String,
    val adultSummary: String,
    val safeRevision: String = "",
    val recommendedNextStep: String = "",
    val redactedInput: String = "",
    val hadSensitiveData: Boolean = false,
    val sourceType: SafetySourceType = SafetySourceType.USER_INPUT,
    val ageBand: String = "7-9",
    val learnerId: String = "",
    val screenedBy: String = "deterministic-guard"
) {
    val eventKind: SafetyEventKind
        get() = when (action) {
            SafetyAction.ESCALATE -> SafetyEventKind.SAFEGUARDING_ESCALATION
            SafetyAction.BLOCK -> if (requiresAdultReview || severity == SafetySeverity.HIGH || severity == SafetySeverity.CRITICAL) {
                SafetyEventKind.SAFEGUARDING_ESCALATION
            } else {
                SafetyEventKind.ROUTINE_BLOCK
            }
            else -> SafetyEventKind.ROUTINE_CHECK
        }

    val requiresParentNotification: Boolean
        get() = eventKind == SafetyEventKind.SAFEGUARDING_ESCALATION

    fun toCanonicalJsonString(): String = JSONObject().apply {
        put("action", action.value)
        put("severity", severity.value)
        put("event_kind", eventKind.value)
        put("source_type", sourceType.value)
        put("age_band", ageBand)
        put("detected_categories", JSONArray(detectedCategories.map { it.code }))
        put("requires_adult_review", requiresAdultReview)
        put("child_facing_message", childFacingMessage)
        put("adult_summary", adultSummary)
        put("safe_revision", if (safeRevision.isBlank()) JSONObject.NULL else safeRevision)
        put("recommended_next_step", recommendedNextStep)
    }.toString(2)
}

/**
 * Privacy-first moderation audit log entry.
 * NEVER stores raw unsafe/crisis text, private contact details, or internal safety rules.
 */
@Keep
@IgnoreExtraProperties
data class SafetyAuditLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val learnerId: String = "",
    val sourceType: String = SafetySourceType.USER_INPUT.value,
    val ageBand: String = "7-9",
    val action: String = SafetyAction.ALLOW.value,
    val severity: String = SafetySeverity.NONE.value,
    val eventKind: String = SafetyEventKind.ROUTINE_CHECK.value,
    val eventFingerprint: String = "",
    val notificationStatus: String = SafetyNotificationStatus.NOT_REQUIRED.value,
    val reviewStatus: String = SafetyReviewStatus.NOT_REQUIRED.value,
    val reviewNote: String = "",
    val detectedCategories: List<String> = emptyList(),
    val requiresAdultReview: Boolean = false,
    val adultSummary: String = "",
    val recommendedNextStep: String = "",
    val screenedBy: String = "",
    val reviewedAt: Timestamp? = null,
    val expireAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

object SafetyPolicyConstants {
    const val DEFAULT_RETENTION_DAYS = 90L
    const val DEDUPE_WINDOW_MINUTES = 10L
    const val MAX_SCREEN_CHUNK_CHARS = 2_400
    const val SCREEN_CHUNK_OVERLAP_CHARS = 300
    const val SAFETY_POLICY_VERSION = "2026-12-v3"
    const val PROMPT_VERSION = "2026-12-v3"
    const val CONSENT_POLICY_VERSION = "2026-12-v1"
}
