package com.example.diagnostics

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlin.random.Random

/**
 * Shared bounded retry & failover policy for Gemini AI calls.
 *
 * Guarantees:
 * - Permanent/configuration errors (BILLING_EXHAUSTED, BILLING_DISABLED, AUTHENTICATION,
 *   APP_CHECK, MODEL_OR_CONFIGURATION), quota exhaustion, and consent/safety/lifecycle stops
 *   NEVER trigger repeated automatic retries or failover loops.
 * - Temporary transient failures (NETWORK_TIMEOUT, PROVIDER_INTERNAL 5xx, NETWORK_INTERRUPTION)
 *   use bounded exponential backoff + jitter, respecting consent and cancellation.
 * - Original root causes are preserved across retries and fallback failures.
 */
class AiRetryAndFailoverExecutor(
    private val delayFn: suspend (Long) -> Unit = { ms -> delay(ms) },
    private val jitterMsFn: () -> Long = { Random.nextLong(0L, 120L) },
    private val maxPrimaryRetries: Int = 2,
    private val baseBackoffMs: Long = 350L
) {
    suspend fun <T> execute(
        component: String,
        operation: String,
        primaryModel: String,
        fallbackModel: String? = null,
        primaryTimeoutMs: Long = 22_000L,
        fallbackTimeoutMs: Long = 30_000L,
        verifyConsentOrStop: () -> Boolean = { true },
        onPrimaryCall: suspend () -> T,
        onFallbackCall: (suspend () -> T)? = null
    ): Pair<String, T> {
        if (!verifyConsentOrStop()) {
            val consentError = TypedLifecycleOrConsentException(
                isConsentRevocation = true,
                errorCode = "CONSENT_NOT_GRANTED",
                message = "AI consent is paused or revoked before $operation."
            )
            val diagnostic = MeebaErrorReporter.report(
                consentError,
                ErrorOriginContext(component = component, operation = operation, sessionPhase = "PRE_FLIGHT", modelId = primaryModel),
                logAsWarningOnly = true
            )
            throw MeebaDiagnosticException(diagnostic, consentError)
        }

        var lastPrimaryError: Throwable? = null
        var lastDiagnostic: MeebaErrorDiagnostic? = null
        val totalPrimaryAttempts = 1 + maxPrimaryRetries.coerceAtLeast(0)

        for (attempt in 0 until totalPrimaryAttempts) {
            currentCoroutineContext().ensureActive()
            if (!verifyConsentOrStop()) {
                val consentError = TypedLifecycleOrConsentException(
                    isConsentRevocation = true,
                    errorCode = "CONSENT_REVOKED_MID_RETRY",
                    message = "AI consent was revoked during $operation."
                )
                val diagnostic = MeebaErrorReporter.report(
                    consentError,
                    ErrorOriginContext(component = component, operation = operation, sessionPhase = "RETRY", modelId = primaryModel),
                    logAsWarningOnly = true
                )
                throw MeebaDiagnosticException(diagnostic, consentError)
            }

            try {
                val result = withTimeout(primaryTimeoutMs) {
                    onPrimaryCall()
                }
                if (!verifyConsentOrStop()) {
                    val consentError = TypedLifecycleOrConsentException(
                        isConsentRevocation = true,
                        errorCode = "CONSENT_REVOKED_POST_CALL",
                        message = "AI consent was revoked before accepting $operation output."
                    )
                    val diagnostic = MeebaErrorReporter.report(
                        consentError,
                        ErrorOriginContext(component = component, operation = operation, sessionPhase = "POST_CALL", modelId = primaryModel),
                        logAsWarningOnly = true
                    )
                    throw MeebaDiagnosticException(diagnostic, consentError)
                }
                return primaryModel to result
            } catch (e: Throwable) {
                if (e is CancellationException && e !is TimeoutCancellationException) {
                    throw e
                }
                lastPrimaryError = e
                val diagnostic = MeebaErrorReporter.report(
                    e,
                    ErrorOriginContext(
                        component = component,
                        operation = operation,
                        sessionPhase = "PRIMARY_ATTEMPT_${attempt + 1}",
                        modelId = primaryModel
                    )
                )
                lastDiagnostic = diagnostic

                // Permanent config, quota/rate-limit, safety, or consent errors NEVER auto-retry or fallback.
                if (diagnostic.category == MeebaErrorCategory.BILLING_EXHAUSTED ||
                    diagnostic.category == MeebaErrorCategory.BILLING_DISABLED ||
                    diagnostic.category == MeebaErrorCategory.AUTHENTICATION ||
                    diagnostic.category == MeebaErrorCategory.APP_CHECK ||
                    diagnostic.category == MeebaErrorCategory.MODEL_OR_CONFIGURATION ||
                    diagnostic.category == MeebaErrorCategory.QUOTA_OR_RATE_LIMIT ||
                    diagnostic.recoverability == ErrorRecoverability.POLICY_OR_LIFECYCLE_STOP
                ) {
                    throw MeebaDiagnosticException(diagnostic, e)
                }

                // If not transient retryable, do not retry the primary attempt, but proceed to fallback if available
                if (diagnostic.recoverability != ErrorRecoverability.TRANSIENT_RETRYABLE) {
                    break
                }

                if (attempt < totalPrimaryAttempts - 1) {
                    val exponential = baseBackoffMs * (1L shl attempt)
                    delayFn((exponential + jitterMsFn()).coerceAtLeast(50L))
                }
            }
        }

        // Only transient failures reach fallback, and only if consent & caller provided a fallback.
        val rootPrimary = lastPrimaryError!!
        val primaryDiagnostic = lastDiagnostic!!
        if (fallbackModel != null && onFallbackCall != null && verifyConsentOrStop()) {
            currentCoroutineContext().ensureActive()
            try {
                val fallbackResult = withTimeout(fallbackTimeoutMs) {
                    onFallbackCall()
                }
                if (!verifyConsentOrStop()) {
                    val consentError = TypedLifecycleOrConsentException(
                        isConsentRevocation = true,
                        errorCode = "CONSENT_REVOKED_POST_FALLBACK",
                        message = "AI consent was revoked before accepting fallback output."
                    )
                    val diagnostic = MeebaErrorReporter.report(
                        consentError,
                        ErrorOriginContext(component = component, operation = operation, sessionPhase = "POST_FALLBACK", modelId = fallbackModel),
                        logAsWarningOnly = true
                    )
                    throw MeebaDiagnosticException(diagnostic, consentError)
                }
                return fallbackModel to fallbackResult
            } catch (fbErr: Throwable) {
                if (fbErr is CancellationException && fbErr !is TimeoutCancellationException) {
                    throw fbErr
                }
                val preserved = preserveRootCause(rootPrimary, fbErr)
                val fallbackDiagnostic = MeebaErrorReporter.report(
                    fbErr,
                    ErrorOriginContext(
                        component = component,
                        operation = operation,
                        sessionPhase = "FALLBACK_MODEL",
                        modelId = fallbackModel
                    )
                )
                // Preserve the original root failure category/code when fallback also failed with transient error,
                // unless fallback uncovered a permanent config issue (like billing/auth).
                val effectiveDiagnostic = if (fallbackDiagnostic.recoverability == ErrorRecoverability.PERMANENT_CONFIG) {
                    fallbackDiagnostic
                } else {
                    primaryDiagnostic.copy(
                        causeChainSummary = "${primaryDiagnostic.causeChainSummary} | fallback=${fallbackDiagnostic.causeChainSummary}"
                    )
                }
                throw MeebaDiagnosticException(effectiveDiagnostic, preserved)
            }
        }

        throw MeebaDiagnosticException(primaryDiagnostic, rootPrimary)
    }

    companion object {
        val default: AiRetryAndFailoverExecutor = AiRetryAndFailoverExecutor()
    }
}
