package com.example.data

import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Abstraction for delivering a privacy-safe parent/guardian alert.
 * NEVER pass raw child content, transcripts, or PII into any notification payload.
 */
interface SafetyNotificationDispatcher {
    /**
     * Dispatches a privacy-safe alert for a safeguarding escalation.
     * Returns true if delivered successfully, false if unavailable/denied/failed.
     */
    suspend fun notifyParent(
        eventKind: SafetyEventKind,
        severity: SafetySeverity,
        sourceType: SafetySourceType
    ): Result<Boolean>
}

class NoOpSafetyNotificationDispatcher : SafetyNotificationDispatcher {
    override suspend fun notifyParent(
        eventKind: SafetyEventKind,
        severity: SafetySeverity,
        sourceType: SafetySourceType
    ): Result<Boolean> = Result.success(false)
}

/**
 * Coordinates privacy-first safety event creation, time-window deduplication,
 * routine-block vs safeguarding-escalation classification, and parent alerting.
 */
class SafetyEventCoordinator(
    private val notificationDispatcher: SafetyNotificationDispatcher = NoOpSafetyNotificationDispatcher(),
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val dedupeWindowMillis: Long = SafetyPolicyConstants.DEDUPE_WINDOW_MINUTES * 60_000L
) {
    private val recentEventTimes = ConcurrentHashMap<String, Long>()

    data class PreparedSafetyEvent(
        val documentId: String,
        val fingerprint: String,
        val eventKind: SafetyEventKind,
        val reviewStatus: SafetyReviewStatus,
        val notificationStatus: SafetyNotificationStatus,
        val decision: SafetyDecision,
        val isDuplicate: Boolean
    )

    /**
     * Computes a deterministic privacy-preserving fingerprint over metadata ONLY.
     * NEVER hashes or contains raw child text or PII.
     */
    fun buildEventFingerprint(
        userId: String,
        learnerId: String,
        sourceType: SafetySourceType,
        action: SafetyAction,
        categories: List<SafetyCategory>,
        epochMillis: Long = clockMillis()
    ): String {
        val windowBucket = epochMillis / dedupeWindowMillis.coerceAtLeast(1L)
        val sortedCats = categories.map { it.code }.sorted().joinToString(",")
        val raw = "$userId|$learnerId|${sourceType.value}|${action.value}|$sortedCats|$windowBucket"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(40)
    }

    /**
     * Prepares a deduplicated event and, for safeguarding escalations, invokes the parent
     * notification dispatcher safely without throwing on notification failures.
     */
    suspend fun prepareAndNotify(
        userId: String,
        decision: SafetyDecision
    ): PreparedSafetyEvent {
        val now = clockMillis()
        // Prune expired entries opportunistically.
        recentEventTimes.entries.removeIf { (_, ts) -> now - ts > dedupeWindowMillis }

        val fingerprint = buildEventFingerprint(
            userId = userId,
            learnerId = decision.learnerId,
            sourceType = decision.sourceType,
            action = decision.action,
            categories = decision.detectedCategories,
            epochMillis = now
        )
        val docId = "evt_${fingerprint.take(32)}"

        val previous = recentEventTimes.putIfAbsent(fingerprint, now)
        if (previous != null && now - previous <= dedupeWindowMillis) {
            return PreparedSafetyEvent(
                documentId = docId,
                fingerprint = fingerprint,
                eventKind = decision.eventKind,
                reviewStatus = reviewStatusFor(decision),
                notificationStatus = SafetyNotificationStatus.NOT_REQUIRED,
                decision = decision,
                isDuplicate = true
            )
        }

        val notificationStatus = if (decision.requiresParentNotification) {
            val dispatchRes = try {
                notificationDispatcher.notifyParent(
                    eventKind = decision.eventKind,
                    severity = decision.severity,
                    sourceType = decision.sourceType
                )
            } catch (_: Exception) {
                Result.success(false)
            }
            when {
                dispatchRes.isFailure -> SafetyNotificationStatus.FAILED
                dispatchRes.getOrNull() == true -> SafetyNotificationStatus.SENT
                else -> SafetyNotificationStatus.IN_APP_PENDING
            }
        } else {
            SafetyNotificationStatus.NOT_REQUIRED
        }

        return PreparedSafetyEvent(
            documentId = docId,
            fingerprint = fingerprint,
            eventKind = decision.eventKind,
            reviewStatus = reviewStatusFor(decision),
            notificationStatus = notificationStatus,
            decision = decision,
            isDuplicate = false
        )
    }

    private fun reviewStatusFor(decision: SafetyDecision): SafetyReviewStatus =
        when (decision.eventKind) {
            SafetyEventKind.SAFEGUARDING_ESCALATION -> SafetyReviewStatus.PENDING_REVIEW
            SafetyEventKind.ROUTINE_BLOCK -> if (decision.requiresAdultReview) {
                SafetyReviewStatus.PENDING_REVIEW
            } else {
                SafetyReviewStatus.NOT_REQUIRED
            }
            SafetyEventKind.ROUTINE_CHECK -> if (decision.requiresAdultReview) {
                SafetyReviewStatus.PENDING_REVIEW
            } else {
                SafetyReviewStatus.NOT_REQUIRED
            }
        }

    fun clearCache() {
        recentEventTimes.clear()
    }
}
