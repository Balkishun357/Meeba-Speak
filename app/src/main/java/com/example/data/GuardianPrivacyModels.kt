package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

/**
 * Guardian-only notification & AI-processing consent preferences stored at:
 * users/{userId}/guardianSettings/preferences
 *
 * Only the authenticated guardian account may read or update these settings.
 * Children have no independent credential or write path to this document.
 */
@Keep
@IgnoreExtraProperties
data class GuardianPreferences(
    @DocumentId val id: String = "preferences",
    val userId: String = "",
    val safeguardingAlertsEnabled: Boolean = false,
    val routineBlockSummaryEnabled: Boolean = false,
    val aiProcessingConsentGranted: Boolean = false,
    val consentPolicyVersion: String = SafetyPolicyConstants.CONSENT_POLICY_VERSION,
    val consentUpdatedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

/**
 * Fail-closed parental AI processing consent policy & purpose metadata.
 *
 * Deployed firestore.rules enforces strict allowed keys and a scope length of 2..80 chars
 * on consentRecords; purpose is encoded directly into [AI_PROCESSING_PURPOSE_SCOPE].
 */
object GuardianConsentPolicy {
    /** Fits deployed firestore.rules consentRecords.scope max length (80 chars). */
    const val AI_PROCESSING_PURPOSE_SCOPE =
        "AI_SPEECH_TRANSCRIPTION_FEEDBACK_COACHING_AND_SAFETY_ALERTS"

    const val AI_PROCESSING_PURPOSE_DESCRIPTION =
        "Speech transcription, speaking feedback, coaching, mission design, progress reports, and child-safety alerts."

    /**
     * Returns true ONLY when the guardian has explicitly recorded affirmative AI consent
     * on a preference document belonging to their authenticated account.
     * Missing documents, blank userId, or missing consentUpdatedAt timestamp ALWAYS fail closed.
     */
    fun isAiProcessingAllowed(preferences: GuardianPreferences?): Boolean {
        if (preferences == null) return false
        return preferences.userId.isNotBlank() &&
            preferences.aiProcessingConsentGranted &&
            preferences.consentUpdatedAt != null
    }
}

/**
 * FCM device token associated strictly with an authenticated guardian account:
 * users/{userId}/notificationTokens/{tokenHash}
 *
 * Stored under a SHA-256 document ID to avoid exposing raw tokens in document paths.
 */
@Keep
@IgnoreExtraProperties
data class NotificationTokenRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val token: String = "",
    val tokenHash: String = "",
    val platform: String = "android",
    val appVersion: String = "1.0",
    val active: Boolean = true,
    val lastErrorCode: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

enum class ConsentAction(val value: String) {
    GRANTED("GRANTED"),
    REVOKED("REVOKED"),
    UPDATED("UPDATED");

    companion object {
        fun fromRaw(raw: String?): ConsentAction =
            entries.firstOrNull { it.value == raw?.trim()?.uppercase() } ?: UPDATED
    }
}

/**
 * Immutable consent lifecycle audit entry stored at:
 * users/{userId}/consentRecords/{recordId}
 */
@Keep
@IgnoreExtraProperties
data class ConsentRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val action: String = ConsentAction.REVOKED.value,
    val scope: String = GuardianConsentPolicy.AI_PROCESSING_PURPOSE_SCOPE,
    val policyVersion: String = SafetyPolicyConstants.CONSENT_POLICY_VERSION,
    val aiProcessingEnabled: Boolean = false,
    val safeguardingAlertsEnabled: Boolean = false,
    val source: String = "parent-app",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
