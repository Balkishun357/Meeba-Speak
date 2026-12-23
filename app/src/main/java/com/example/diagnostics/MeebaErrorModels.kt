package com.example.diagnostics

import java.util.UUID

/**
 * Canonical 22-category error taxonomy shared across AI, Live Voice, Audio, Auth,
 * App Check, Firestore, Storage, Curriculum loading, Consent, and Lifecycle paths.
 */
enum class MeebaErrorCategory {
    BILLING_EXHAUSTED,
    BILLING_DISABLED,
    AUTHENTICATION,
    APP_CHECK,
    MODEL_OR_CONFIGURATION,
    QUOTA_OR_RATE_LIMIT,
    NETWORK_DNS,
    NETWORK_TIMEOUT,
    NETWORK_INTERRUPTION,
    LIVE_SESSION,
    AUDIO_CAPTURE,
    AUDIO_PLAYBACK,
    TRANSCRIPTION,
    ASSESSMENT,
    FIRESTORE_PERMISSION,
    FIRESTORE_NETWORK,
    STORAGE_UPLOAD,
    STORAGE_DOWNLOAD,
    CONSENT_SHUTDOWN,
    LIFECYCLE_SHUTDOWN,
    PROVIDER_INTERNAL,
    UNKNOWN
}

enum class ErrorRecoverability {
    /** Invalid API key, model unavailable/404, billing disabled/exhausted, App Check config error. Never auto-retry. */
    PERMANENT_CONFIG,

    /** Network timeout, temporary 5xx provider/server error, recoverable connection interruption. Bounded backoff retry. */
    TRANSIENT_RETRYABLE,

    /** Rate limits, user re-record, transcription retry, text fallback, DNS/offline needing user action. */
    USER_RECOVERABLE,

    /** Consent revocation, safety policy block, or Android lifecycle stop. Never auto-restart. */
    POLICY_OR_LIFECYCLE_STOP
}

data class ErrorOriginContext(
    val component: String,
    val operation: String,
    val sessionPhase: String = "",
    val modelId: String? = null
)

data class MeebaErrorDiagnostic(
    val category: MeebaErrorCategory,
    val code: String,
    val recoverability: ErrorRecoverability,
    val component: String,
    val operation: String,
    val sessionPhase: String,
    val modelId: String?,
    val correlationId: String,
    val originalExceptionClass: String,
    val rootCauseClass: String,
    val providerErrorCode: String?,
    val httpStatus: Int?,
    val sanitizedSummary: String,
    val childMessage: String,
    val parentMessage: String,
    val parentActionRequired: Boolean,
    val isTemporary: Boolean,
    val developerSummary: String,
    val causeChainSummary: String,
    val timestampMs: Long = System.currentTimeMillis()
)

class MeebaDiagnosticException(
    val diagnostic: MeebaErrorDiagnostic,
    cause: Throwable? = null
) : Exception(diagnostic.sanitizedSummary.ifBlank { diagnostic.childMessage }, cause)

class TypedAudioException(
    val isPlayback: Boolean,
    val errorCode: String,
    val nativeCode: Int? = null,
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

class TypedStorageException(
    val isUpload: Boolean,
    val errorCode: String,
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

class TypedSpeechPipelineException(
    val isAssessment: Boolean,
    val errorCode: String,
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

class TypedLifecycleOrConsentException(
    val isConsentRevocation: Boolean,
    val errorCode: String,
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

class TypedAppCheckException(
    val errorCode: String,
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

object DiagnosticCorrelation {
    fun nextId(): String = "mb-" + UUID.randomUUID().toString().substring(0, 8)
}

/**
 * Guarantees secondary cleanup failures (e.g., transport.close(), AudioRecord.release())
 * NEVER overwrite or hide the original root cause exception.
 */
fun preserveRootCause(primary: Throwable, cleanupError: Throwable?): Throwable {
    if (cleanupError != null && cleanupError !== primary) {
        runCatching { primary.addSuppressed(cleanupError) }
    }
    return primary
}
