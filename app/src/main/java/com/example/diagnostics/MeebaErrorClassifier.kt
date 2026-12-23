package com.example.diagnostics

import android.util.Log
import androidx.credentials.exceptions.GetCredentialException
import com.example.data.ChildSafetyGuard
import com.example.data.SafetyGateException
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.FirebaseException
import com.google.firebase.ai.type.InvalidAPIKeyException
import com.google.firebase.ai.type.InvalidLocationException
import com.google.firebase.ai.type.InvalidStateException
import com.google.firebase.ai.type.PermissionMissingException
import com.google.firebase.ai.type.PromptBlockedException
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.SerializationException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ServiceConnectionHandshakeFailedException
import com.google.firebase.ai.type.ServiceDisabledException
import com.google.firebase.ai.type.SessionAlreadyReceivingException
import com.google.firebase.ai.type.UnsupportedUserLocationException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.EOFException
import java.io.FileNotFoundException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

private const val DIAGNOSTICS_TAG = "MeebaDiagnostics"
private const val MAX_REPORTED_DIAGNOSTICS = 25

object DiagnosticSanitizer {
    private val querySecretRegex = Regex("(?i)(key|api_key|token|authorization|auth|secret|password)=[^&\\s,;]+")
    private val bearerRegex = Regex("(?i)bearer\\s+[A-Za-z0-9._-]+")
    private val apiKeyRegex = Regex("AIza[0-9A-Za-z_-]{8,}")
    private val emailRegex = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val uidPathRegex = Regex("users/[A-Za-z0-9_.:-]{6,}")

    fun sanitize(raw: String?, maxLength: Int = 220): String {
        if (raw.isNullOrBlank()) return ""
        val firstPass = raw
            .replace(querySecretRegex, "$1=[REDACTED]")
            .replace(bearerRegex, "Bearer [REDACTED]")
            .replace(apiKeyRegex, "[REDACTED_KEY]")
            .replace(emailRegex, "[REDACTED_EMAIL]")
            .replace(uidPathRegex, "users/[REDACTED_UID]")
        return ChildSafetyGuard.redactSensitiveInfo(firstPass)
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(maxLength)
    }
}

object MeebaErrorClassifier {

    private val httpStatusRegex = Regex(
        "(?:http(?:/\\d\\.\\d)?\\s*(?:status(?:\\s*code)?)?\\s*[:=]?\\s*|status(?:\\s*_?code)?\\s*[:=\\s]+\\s*|\"code\"\\s*:\\s*|error(?:\\s*code)?\\s*[:=]\\s*)(4\\d{2}|5\\d{2})\\b",
        RegexOption.IGNORE_CASE
    )
    private val wsCloseRegex = Regex("\\b(100[2-9]|101[0-5])\\b")
    private val billingExhaustedPhrases = listOf(
        "prepayment",
        "credits are depleted",
        "credits depleted",
        "credit exhausted",
        "insufficient credits",
        "out of credits",
        "payment required",
        "billing_exhausted",
        "prepaid balance"
    )
    private val billingDisabledPhrases = listOf(
        "billing disabled",
        "billing_disabled",
        "enable billing",
        "billing must be enabled",
        "billing account is not active",
        "billing is not enabled",
        "no active billing"
    )
    private val appCheckPhrases = listOf(
        "app check",
        "appcheck",
        "attestation",
        "debug token",
        "play integrity",
        "recaptcha"
    )
    private val authPhrases = listOf(
        "api key not valid",
        "api_key_invalid",
        "invalid api key",
        "unauthenticated",
        "unauthorized",
        "invalid credential",
        "auth token",
        "sign in with google",
        "permission_denied"
    )
    private val modelConfigPhrases = listOf(
        "not found",
        "not supported for bidigeneratecontent",
        "not supported for generatecontent",
        "model not enabled",
        "model unavailable",
        "unsupported location",
        "service disabled",
        "service_disabled",
        "invalid_argument",
        "invalid argument",
        "default_web_client_id",
        "1007"
    )
    private val quotaPhrases = listOf(
        "resource_exhausted",
        "resource exhausted",
        "rate limit",
        "too many requests",
        "quota exceeded",
        "high demand",
        "overloaded"
    )
    private val dnsPhrases = listOf(
        "unable to resolve host",
        "unknownhostexception",
        "nodename nor servname",
        "dns lookup",
        "name or service not known"
    )
    private val timeoutPhrases = listOf(
        "timed out",
        "timeout",
        "deadline exceeded",
        "deadline_exceeded"
    )
    private val liveSessionPhrases = listOf(
        "handshake",
        "stream_closed_unexpectedly",
        "stream closed unexpectedly",
        "websocket",
        "bidigeneratecontent",
        "session already receiving",
        "unable to connect",
        "1008",
        "1002"
    )
    private val networkInterruptionPhrases = listOf(
        "connection reset",
        "broken pipe",
        "channel was closed",
        "connection aborted",
        "network is unreachable",
        "eofexception",
        "unexpected end of stream",
        "socket closed"
    )

    fun classify(throwable: Throwable, origin: ErrorOriginContext): MeebaErrorDiagnostic {
        val chain = generateSequence(throwable) { it.cause }.take(10).toList()
        val existingDiagnostic = chain.filterIsInstance<MeebaDiagnosticException>().firstOrNull()?.diagnostic
        if (existingDiagnostic != null) {
            return existingDiagnostic.copy(
                component = existingDiagnostic.component.ifBlank { origin.component },
                operation = existingDiagnostic.operation.ifBlank { origin.operation },
                sessionPhase = existingDiagnostic.sessionPhase.ifBlank { origin.sessionPhase },
                modelId = existingDiagnostic.modelId ?: origin.modelId
            )
        }

        val rootCause = chain.lastOrNull() ?: throwable
        val combinedText = chain
            .mapNotNull { it.message?.takeIf(String::isNotBlank) }
            .joinToString(" | ")
            .lowercase()

        val httpStatus = extractHttpStatus(chain, combinedText)
        val providerCode = extractProviderCode(chain, combinedText)
        val sanitizedSummary = buildSanitizedSummary(chain)
        val causeChainSummary = buildCauseChainSummary(chain)
        val opLower = origin.operation.lowercase()
        val compLower = origin.component.lowercase()

        val (category, code, recoverability) = determineCategory(
            chain = chain,
            combinedText = combinedText,
            httpStatus = httpStatus,
            opLower = opLower,
            compLower = compLower
        )

        val messages = MeebaUserMessageFactory.build(
            category = category,
            code = code,
            recoverability = recoverability,
            origin = origin,
            httpStatus = httpStatus,
            providerCode = providerCode,
            sanitizedSummary = sanitizedSummary
        )

        val originalExceptionClass = throwable.javaClass.simpleName.ifBlank { "Throwable" }
        val rootCauseClass = rootCause.javaClass.simpleName.ifBlank { "Throwable" }
        val correlationId = DiagnosticCorrelation.nextId()
        val developerSummary = buildString {
            append("[$category/$code]")
            if (httpStatus != null) append(" http=$httpStatus")
            if (!providerCode.isNullOrBlank()) append(" provider=$providerCode")
            append(" comp=${origin.component}.${origin.operation}")
            if (origin.sessionPhase.isNotBlank()) append(" phase=${origin.sessionPhase}")
            if (!origin.modelId.isNullOrBlank()) append(" model=${origin.modelId}")
            append(" orig=$originalExceptionClass")
            if (rootCauseClass != originalExceptionClass) append(" root=$rootCauseClass")
            append(" corr=$correlationId")
            if (causeChainSummary.isNotBlank()) append(" trace=$causeChainSummary")
        }

        return MeebaErrorDiagnostic(
            category = category,
            code = code,
            recoverability = recoverability,
            component = origin.component,
            operation = origin.operation,
            sessionPhase = origin.sessionPhase,
            modelId = origin.modelId,
            correlationId = correlationId,
            originalExceptionClass = throwable.javaClass.simpleName.ifBlank { "Throwable" },
            rootCauseClass = rootCause.javaClass.simpleName.ifBlank { "Throwable" },
            providerErrorCode = providerCode,
            httpStatus = httpStatus,
            sanitizedSummary = sanitizedSummary,
            childMessage = messages.childMessage,
            parentMessage = messages.parentMessage,
            parentActionRequired = messages.parentActionRequired,
            isTemporary = recoverability == ErrorRecoverability.TRANSIENT_RETRYABLE,
            developerSummary = developerSummary,
            causeChainSummary = causeChainSummary
        )
    }

    private fun determineCategory(
        chain: List<Throwable>,
        combinedText: String,
        httpStatus: Int?,
        opLower: String,
        compLower: String
    ): Triple<MeebaErrorCategory, String, ErrorRecoverability> {
        val lifecycleEx = chain.filterIsInstance<TypedLifecycleOrConsentException>().firstOrNull()
        if (lifecycleEx != null) {
            return if (lifecycleEx.isConsentRevocation) {
                Triple(MeebaErrorCategory.CONSENT_SHUTDOWN, lifecycleEx.errorCode, ErrorRecoverability.POLICY_OR_LIFECYCLE_STOP)
            } else {
                Triple(MeebaErrorCategory.LIFECYCLE_SHUTDOWN, lifecycleEx.errorCode, ErrorRecoverability.POLICY_OR_LIFECYCLE_STOP)
            }
        }

        if (chain.any { it is SafetyGateException }) {
            return Triple(MeebaErrorCategory.CONSENT_SHUTDOWN, "SAFETY_POLICY_STOP", ErrorRecoverability.POLICY_OR_LIFECYCLE_STOP)
        }

        // 1. Billing MUST be evaluated before Quota/ServerException/Network so depleted credits are never hidden.
        if (httpStatus == 402 || billingExhaustedPhrases.any { it in combinedText }) {
            return Triple(MeebaErrorCategory.BILLING_EXHAUSTED, "BILLING_PREPAYMENT_DEPLETED", ErrorRecoverability.PERMANENT_CONFIG)
        }
        if (billingDisabledPhrases.any { it in combinedText }) {
            return Triple(MeebaErrorCategory.BILLING_DISABLED, "BILLING_NOT_ENABLED", ErrorRecoverability.PERMANENT_CONFIG)
        }

        // 2. App Check rejections & initialization failures
        val typedAppCheck = chain.filterIsInstance<TypedAppCheckException>().firstOrNull()
        if (typedAppCheck != null) {
            return Triple(MeebaErrorCategory.APP_CHECK, typedAppCheck.errorCode, ErrorRecoverability.PERMANENT_CONFIG)
        }
        if (appCheckPhrases.any { it in combinedText }) {
            return Triple(MeebaErrorCategory.APP_CHECK, "APP_CHECK_REJECTED", ErrorRecoverability.PERMANENT_CONFIG)
        }
        if (chain.any { it is PermissionMissingException } && !authPhrases.any { it in combinedText }) {
            return Triple(MeebaErrorCategory.APP_CHECK, "APP_CHECK_OR_PERMISSION_403", ErrorRecoverability.PERMANENT_CONFIG)
        }

        // 3. Authentication & credentials
        if (chain.any { it is InvalidAPIKeyException }) {
            return Triple(MeebaErrorCategory.AUTHENTICATION, "INVALID_API_KEY", ErrorRecoverability.PERMANENT_CONFIG)
        }
        if (chain.any { it is FirebaseAuthException || it is GoogleIdTokenParsingException }) {
            return Triple(MeebaErrorCategory.AUTHENTICATION, "FIREBASE_AUTH_FAILED", ErrorRecoverability.PERMANENT_CONFIG)
        }
        if (chain.any { it is GetCredentialException }) {
            return Triple(MeebaErrorCategory.AUTHENTICATION, "CREDENTIAL_SIGN_IN_FAILED", ErrorRecoverability.USER_RECOVERABLE)
        }
        if (httpStatus == 401 || (chain.any { it is PermissionMissingException } && authPhrases.any { it in combinedText })) {
            return Triple(MeebaErrorCategory.AUTHENTICATION, "AUTH_UNAUTHORIZED", ErrorRecoverability.PERMANENT_CONFIG)
        }
        if ("sign in with google" in combinedText || "not signed in" in combinedText || "api key not valid" in combinedText) {
            return Triple(MeebaErrorCategory.AUTHENTICATION, "AUTH_SESSION_OR_KEY_INVALID", ErrorRecoverability.PERMANENT_CONFIG)
        }

        // 4. Model or SDK/project configuration errors
        if (chain.any {
                it is UnsupportedUserLocationException ||
                    it is InvalidLocationException ||
                    it is ServiceDisabledException ||
                    it is SerializationException
            } || httpStatus == 404 || modelConfigPhrases.any { it in combinedText }
        ) {
            val code = when {
                chain.any { it is UnsupportedUserLocationException || it is InvalidLocationException } -> "UNSUPPORTED_REGION"
                chain.any { it is ServiceDisabledException } -> "AI_SERVICE_DISABLED"
                httpStatus == 404 || "not found" in combinedText -> "MODEL_NOT_FOUND_404"
                else -> "MODEL_OR_CONFIG_INVALID"
            }
            return Triple(MeebaErrorCategory.MODEL_OR_CONFIGURATION, code, ErrorRecoverability.PERMANENT_CONFIG)
        }

        // 5. Quota or rate limits (distinct from billing, does not run repeated retry loops)
        if (chain.any { it is QuotaExceededException } || httpStatus == 429 || quotaPhrases.any { it in combinedText }) {
            return Triple(MeebaErrorCategory.QUOTA_OR_RATE_LIMIT, "QUOTA_EXCEEDED_429", ErrorRecoverability.USER_RECOVERABLE)
        }

        // 6. Firestore structured codes & network operations
        val firestoreEx = chain.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
        if (firestoreEx != null) {
            return when (firestoreEx.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED,
                FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                    Triple(MeebaErrorCategory.FIRESTORE_PERMISSION, "FIRESTORE_${firestoreEx.code.name}", ErrorRecoverability.PERMANENT_CONFIG)

                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
                FirebaseFirestoreException.Code.ABORTED,
                FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
                    Triple(MeebaErrorCategory.FIRESTORE_NETWORK, "FIRESTORE_${firestoreEx.code.name}", ErrorRecoverability.TRANSIENT_RETRYABLE)

                else ->
                    Triple(MeebaErrorCategory.FIRESTORE_NETWORK, "FIRESTORE_${firestoreEx.code.name}", ErrorRecoverability.USER_RECOVERABLE)
            }
        }
        if ("firestore" in compLower || "repository" in compLower) {
            if ("permission" in combinedText) {
                return Triple(MeebaErrorCategory.FIRESTORE_PERMISSION, "FIRESTORE_PERMISSION_DENIED", ErrorRecoverability.PERMANENT_CONFIG)
            }
            if (chain.any { it is IOException || it is TimeoutCancellationException }) {
                return Triple(MeebaErrorCategory.FIRESTORE_NETWORK, "FIRESTORE_IO_ERROR", ErrorRecoverability.TRANSIENT_RETRYABLE)
            }
        }

        // 7. Storage upload/download (including local story audio cache read/write & cloud storage operations)
        val storageEx = chain.filterIsInstance<TypedStorageException>().firstOrNull()
        if (storageEx != null) {
            return if (storageEx.isUpload) {
                Triple(MeebaErrorCategory.STORAGE_UPLOAD, storageEx.errorCode, ErrorRecoverability.USER_RECOVERABLE)
            } else {
                Triple(MeebaErrorCategory.STORAGE_DOWNLOAD, storageEx.errorCode, ErrorRecoverability.USER_RECOVERABLE)
            }
        }
        if ("storage" in opLower || "cache" in compLower) {
            return if ("upload" in opLower || "write" in opLower || "save" in opLower) {
                Triple(MeebaErrorCategory.STORAGE_UPLOAD, "STORAGE_UPLOAD_FAILED", ErrorRecoverability.USER_RECOVERABLE)
            } else {
                Triple(MeebaErrorCategory.STORAGE_DOWNLOAD, "STORAGE_DOWNLOAD_FAILED", ErrorRecoverability.USER_RECOVERABLE)
            }
        }

        // 8. Audio capture & playback
        val audioEx = chain.filterIsInstance<TypedAudioException>().firstOrNull()
        if (audioEx != null) {
            return if (audioEx.isPlayback) {
                Triple(MeebaErrorCategory.AUDIO_PLAYBACK, audioEx.errorCode, ErrorRecoverability.USER_RECOVERABLE)
            } else {
                Triple(MeebaErrorCategory.AUDIO_CAPTURE, audioEx.errorCode, ErrorRecoverability.USER_RECOVERABLE)
            }
        }
        if ("audiotrack" in combinedText || "mediaplayer" in combinedText || "texttospeech" in combinedText ||
            "playback" in opLower || "speaker" in opLower || "tts" in opLower
        ) {
            return Triple(MeebaErrorCategory.AUDIO_PLAYBACK, "AUDIO_PLAYBACK_FAILED", ErrorRecoverability.USER_RECOVERABLE)
        }
        if ("audiorecord" in combinedText || "mediarecorder" in combinedText || "microphone" in combinedText ||
            "capture" in opLower || "record" in opLower
        ) {
            return Triple(MeebaErrorCategory.AUDIO_CAPTURE, "AUDIO_CAPTURE_FAILED", ErrorRecoverability.USER_RECOVERABLE)
        }

        // 9. Speech transcription & assessment domain errors
        val speechEx = chain.filterIsInstance<TypedSpeechPipelineException>().firstOrNull()
        if (speechEx != null) {
            return if (speechEx.isAssessment) {
                Triple(MeebaErrorCategory.ASSESSMENT, speechEx.errorCode, ErrorRecoverability.USER_RECOVERABLE)
            } else {
                Triple(MeebaErrorCategory.TRANSCRIPTION, speechEx.errorCode, ErrorRecoverability.USER_RECOVERABLE)
            }
        }

        // 10. Specific Network & Live Session failure classification
        if (chain.any { it is UnknownHostException } || dnsPhrases.any { it in combinedText }) {
            return Triple(MeebaErrorCategory.NETWORK_DNS, "DNS_RESOLUTION_FAILED", ErrorRecoverability.USER_RECOVERABLE)
        }
        if (chain.any {
                it is RequestTimeoutException ||
                    it is TimeoutCancellationException ||
                    it is SocketTimeoutException
            } || httpStatus == 408 || httpStatus == 504 || timeoutPhrases.any { it in combinedText }
        ) {
            return Triple(MeebaErrorCategory.NETWORK_TIMEOUT, "REQUEST_TIMEOUT", ErrorRecoverability.TRANSIENT_RETRYABLE)
        }
        if (chain.any {
                it is ServiceConnectionHandshakeFailedException ||
                    it is SessionAlreadyReceivingException ||
                    it is InvalidStateException
            } || liveSessionPhrases.any { it in combinedText } || wsCloseRegex.containsMatchIn(combinedText)
        ) {
            val code = when {
                "stream_closed_unexpectedly" in combinedText || "stream closed unexpectedly" in combinedText -> "STREAM_CLOSED_UNEXPECTEDLY"
                chain.any { it is ServiceConnectionHandshakeFailedException } || "handshake" in combinedText -> "LIVE_HANDSHAKE_FAILED"
                else -> "LIVE_SESSION_ERROR"
            }
            return Triple(MeebaErrorCategory.LIVE_SESSION, code, ErrorRecoverability.TRANSIENT_RETRYABLE)
        }
        if (chain.any { it is ConnectException || it is SocketException || it is SSLException || it is EOFException || it is IOException } ||
            networkInterruptionPhrases.any { it in combinedText }
        ) {
            return Triple(MeebaErrorCategory.NETWORK_INTERRUPTION, "CONNECTION_INTERRUPTED", ErrorRecoverability.TRANSIENT_RETRYABLE)
        }

        // 11. Provider / upstream internal errors (only after billing, auth, model, DNS, timeout, IO are eliminated)
        if (chain.any { it is ServerException } || (httpStatus != null && httpStatus in 500..599) ||
            chain.any { it is PromptBlockedException || it is ResponseStoppedException }
        ) {
            val code = if (httpStatus != null) "PROVIDER_HTTP_$httpStatus" else "PROVIDER_INTERNAL_ERROR"
            return Triple(MeebaErrorCategory.PROVIDER_INTERNAL, code, ErrorRecoverability.TRANSIENT_RETRYABLE)
        }

        // 12. Domain fallbacks ONLY when structured IO/pipeline evidence exists cleanly
        if (chain.any { it is FileNotFoundException } && ("curriculum" in compLower || "story" in compLower)) {
            return Triple(MeebaErrorCategory.MODEL_OR_CONFIGURATION, "CURRICULUM_ASSET_MISSING", ErrorRecoverability.PERMANENT_CONFIG)
        }
        if ("transcrib" in opLower && combinedText.isNotBlank() && ("no clear" in combinedText || "empty" in combinedText || "short" in combinedText)) {
            return Triple(MeebaErrorCategory.TRANSCRIPTION, "TRANSCRIPTION_NO_SPEECH", ErrorRecoverability.USER_RECOVERABLE)
        }
        if ("evaluat" in opLower && ("insufficient" in combinedText || "incomplete" in combinedText || "rubric" in combinedText)) {
            return Triple(MeebaErrorCategory.ASSESSMENT, "ASSESSMENT_INSUFFICIENT_EVIDENCE", ErrorRecoverability.USER_RECOVERABLE)
        }

        return Triple(MeebaErrorCategory.UNKNOWN, "UNCLASSIFIED_ERROR", ErrorRecoverability.USER_RECOVERABLE)
    }

    private fun extractHttpStatus(chain: List<Throwable>, combinedText: String): Int? {
        for (ex in chain) {
            val statusMethod = runCatching {
                ex.javaClass.methods.firstOrNull {
                    it.parameterCount == 0 && (it.name == "getStatusCode" || it.name == "getHttpStatusCode")
                }?.invoke(ex) as? Int
            }.getOrNull()
            if (statusMethod != null && statusMethod in 100..599) return statusMethod
        }
        return httpStatusRegex.find(combinedText)?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private fun extractProviderCode(chain: List<Throwable>, combinedText: String): String? {
        for (ex in chain) {
            if (ex is FirebaseFirestoreException) return ex.code.name
            if (ex is FirebaseAuthException) return ex.errorCode
            if (ex is TypedAudioException) return ex.errorCode
            if (ex is TypedStorageException) return ex.errorCode
            if (ex is TypedSpeechPipelineException) return ex.errorCode
            if (ex is TypedAppCheckException) return ex.errorCode
            if (ex is FirebaseException) {
                val msg = ex.message.orEmpty()
                if ("PERMISSION_DENIED" in msg) return "PERMISSION_DENIED"
                if ("RESOURCE_EXHAUSTED" in msg) return "RESOURCE_EXHAUSTED"
                if ("UNAUTHENTICATED" in msg) return "UNAUTHENTICATED"
            }
        }
        return when {
            "prepayment" in combinedText || "credits are depleted" in combinedText || "credits depleted" in combinedText || "credit exhausted" in combinedText || "insufficient credits" in combinedText || "out of credits" in combinedText || "prepaid balance" in combinedText -> "PREPAYMENT_DEPLETED"
            "payment required" in combinedText -> "PAYMENT_REQUIRED"
            billingDisabledPhrases.any { it in combinedText } -> "BILLING_DISABLED"
            "resource_exhausted" in combinedText -> "RESOURCE_EXHAUSTED"
            "permission_denied" in combinedText -> "PERMISSION_DENIED"
            "invalid_argument" in combinedText -> "INVALID_ARGUMENT"
            "not_found" in combinedText -> "NOT_FOUND"
            else -> null
        }
    }

    private fun buildSanitizedSummary(chain: List<Throwable>): String {
        val raw = chain.firstNotNullOfOrNull { it.message?.takeIf(String::isNotBlank) }
            ?: chain.firstOrNull()?.javaClass?.simpleName
            ?: "Unexpected error"
        return DiagnosticSanitizer.sanitize(raw, maxLength = 200)
    }

    private fun buildCauseChainSummary(chain: List<Throwable>): String {
        return chain.take(4).joinToString(" -> ") { ex ->
            val clean = DiagnosticSanitizer.sanitize(ex.message, maxLength = 160)
            if (clean.isNotBlank()) "${ex.javaClass.simpleName}($clean)" else ex.javaClass.simpleName
        }
    }
}

internal data class AudienceMessages(
    val childMessage: String,
    val parentMessage: String,
    val parentActionRequired: Boolean
)

internal object MeebaUserMessageFactory {
    fun build(
        category: MeebaErrorCategory,
        code: String,
        recoverability: ErrorRecoverability,
        origin: ErrorOriginContext,
        httpStatus: Int?,
        providerCode: String?,
        sanitizedSummary: String
    ): AudienceMessages {
        val isLiveOrRole = origin.component.contains("Live", ignoreCase = true) ||
            origin.component.contains("Role", ignoreCase = true) ||
            origin.component.contains("Coach", ignoreCase = true)

        return when (category) {
            MeebaErrorCategory.BILLING_EXHAUSTED -> AudienceMessages(
                childMessage = if (isLiveOrRole) {
                    "Meeba's voice helper is taking a short break. You can try Text / Turn practice or come back later."
                } else {
                    "Meeba's helper is taking a short break right now. Please ask a parent to help, or try again later."
                },
                parentMessage = "AI service prepaid credits are exhausted (configuration/billing issue — not a network problem). Top up or review billing in the linked Google Cloud / Firebase project. [$code]",
                parentActionRequired = true
            )

            MeebaErrorCategory.BILLING_DISABLED -> AudienceMessages(
                childMessage = "Meeba's helper isn't ready right now. Please ask a parent to check the settings.",
                parentMessage = "Billing is disabled on the Firebase / Google Cloud AI project (configuration issue). Enable billing in Google Cloud Console before retrying AI features. [$code]",
                parentActionRequired = true
            )

            MeebaErrorCategory.AUTHENTICATION -> AudienceMessages(
                childMessage = "We couldn't verify your sign-in right now. Please ask a parent to check the account.",
                parentMessage = "Authentication or credential verification failed (account/configuration issue). Sign in again or verify the OAuth / API credentials in Firebase Console. [$code]",
                parentActionRequired = true
            )

            MeebaErrorCategory.APP_CHECK -> AudienceMessages(
                childMessage = if (isLiveOrRole) {
                    "Voice helper needs a parent check before starting. You can still use Text / Turn mode below."
                } else {
                    "Meeba needs a quick parent check before this helper can start."
                },
                parentMessage = "Firebase App Check verification rejected this request (configuration issue). Verify the App Check debug token or release Play Integrity / reCAPTCHA setup in Firebase Console. [$code]",
                parentActionRequired = true
            )

            MeebaErrorCategory.MODEL_OR_CONFIGURATION -> AudienceMessages(
                childMessage = if (isLiveOrRole) {
                    "Live voice isn't available on this device right now. You can use Text / Turn mode below."
                } else {
                    "This learning activity isn't ready right now. Ask a parent to check the app setup."
                },
                parentMessage = "AI model or project configuration is unsupported or unavailable ($code${httpStatus?.let { ", HTTP $it" }.orEmpty()}). Check enabled Gemini model IDs, Firebase AI API activation, and supported region. [$code]",
                parentActionRequired = true
            )

            MeebaErrorCategory.QUOTA_OR_RATE_LIMIT -> AudienceMessages(
                childMessage = "Meeba is helping lots of learners right now! Wait a minute and try again, or use Text / Turn practice.",
                parentMessage = "Temporary AI quota or rate limit reached (429 RESOURCE_EXHAUSTED). Wait a few moments before retrying or review Gemini API quota limits. [$code]",
                parentActionRequired = false
            )

            MeebaErrorCategory.NETWORK_DNS -> AudienceMessages(
                childMessage = "We can't reach the internet right now. Check Wi-Fi or try Text / Turn practice.",
                parentMessage = "DNS lookup failed — the device could not resolve the server address (temporary connectivity issue). Check Wi-Fi or mobile data connection. [$code]",
                parentActionRequired = false
            )

            MeebaErrorCategory.NETWORK_TIMEOUT -> AudienceMessages(
                childMessage = if (isLiveOrRole) {
                    "That took too long to connect. Tap Try Again or switch to Text / Turn mode."
                } else {
                    "That took a bit too long. Please tap Try Again in a moment."
                },
                parentMessage = "Request timed out waiting for the server (temporary network latency). Retry once the connection is steady. [$code]",
                parentActionRequired = false
            )

            MeebaErrorCategory.NETWORK_INTERRUPTION -> AudienceMessages(
                childMessage = if (isLiveOrRole) {
                    "Live voice connection paused. Tap Retry or keep practising with Text / Turn mode below."
                } else {
                    "Connection dropped for a moment. Tap Try Again when you're ready."
                },
                parentMessage = "Network connection was interrupted mid-request (temporary connectivity issue). Check Wi-Fi/signal and retry. [$code]",
                parentActionRequired = false
            )

            MeebaErrorCategory.LIVE_SESSION -> AudienceMessages(
                childMessage = if (code == "STREAM_CLOSED_UNEXPECTEDLY") {
                    "Voice practice ended unexpectedly. Tap Try Again or use Text / Turn mode below."
                } else {
                    "Could not start live voice just now. Tap Try Again or use Text / Turn mode below."
                },
                parentMessage = "Live voice WebSocket session could not stay connected ($code). Retry the live session or use Text / Turn mode while checking network stability. [$code]",
                parentActionRequired = false
            )

            MeebaErrorCategory.AUDIO_CAPTURE -> AudienceMessages(
                childMessage = if ("busy" in sanitizedSummary.lowercase() || "mic" in sanitizedSummary.lowercase()) {
                    "Microphone is busy or couldn't hear right now. Check mic access and try recording again."
                } else {
                    "We couldn't record clearly right now. Check microphone access and try speaking again."
                },
                parentMessage = "Device microphone capture failed ($code: $sanitizedSummary). Ensure microphone permission is granted and no other call or recorder holds the mic. [$code]",
                parentActionRequired = false
            )

            MeebaErrorCategory.AUDIO_PLAYBACK -> AudienceMessages(
                childMessage = "Sound playback paused. Check your speaker volume and tap Listen again.",
                parentMessage = "Audio playback failed on this device ($code). Check speaker volume or audio output availability and retry playback. [$code]",
                parentActionRequired = false
            )

            MeebaErrorCategory.TRANSCRIPTION -> AudienceMessages(
                childMessage = "We couldn't turn that clip into words just yet. Try speaking a bit closer, or type what you said below.",
                parentMessage = "Speech-to-text transcription did not complete ($code). You can retry transcription, re-record closer to the microphone, or edit the transcript manually. [$code]",
                parentActionRequired = false
            )

            MeebaErrorCategory.ASSESSMENT -> AudienceMessages(
                childMessage = "We need a few more words to give helpful feedback. Try saying a little more and tap again!",
                parentMessage = "Speech assessment could not verify enough evidence for reliable scoring ($code). Ask the learner to speak a longer sample or provide clearer words. [$code]",
                parentActionRequired = false
            )

            MeebaErrorCategory.FIRESTORE_PERMISSION -> AudienceMessages(
                childMessage = "We couldn't save your practice right now. Please ask a parent to check sign-in.",
                parentMessage = "Cloud database permission was denied ($code). Verify parent Google Sign-In status and Firestore security rules. [$code]",
                parentActionRequired = true
            )

            MeebaErrorCategory.FIRESTORE_NETWORK -> AudienceMessages(
                childMessage = "We couldn't sync right now because the connection is weak. Please try again in a moment.",
                parentMessage = "Cloud database sync encountered a temporary connection error ($code). Changes will work once connectivity stabilizes. [$code]",
                parentActionRequired = false
            )

            MeebaErrorCategory.STORAGE_UPLOAD -> AudienceMessages(
                childMessage = "We couldn't save that audio file right now. Please try recording again.",
                parentMessage = "Audio/media storage save failed ($code). Check available device storage space or upload configuration. [$code]",
                parentActionRequired = false
            )

            MeebaErrorCategory.STORAGE_DOWNLOAD -> AudienceMessages(
                childMessage = "We couldn't load that audio clip right now. Please tap Listen again.",
                parentMessage = "Audio/media storage read failed ($code). Retry playback or regenerate the audio clip. [$code]",
                parentActionRequired = false
            )

            MeebaErrorCategory.CONSENT_SHUTDOWN -> AudienceMessages(
                childMessage = "AI helper is paused right now by parent privacy settings.",
                parentMessage = "Operation stopped because parental AI consent is not granted or safety policy paused the session. Re-enable AI consent in Parent Hub > Child Safety Guard if intended. [$code]",
                parentActionRequired = false
            )

            MeebaErrorCategory.LIFECYCLE_SHUTDOWN -> AudienceMessages(
                childMessage = "Practice paused when you left the screen. Tap to start again when ready.",
                parentMessage = "Audio capture or session was stopped cleanly on Android lifecycle transition (background/screen exit) and will only restart on user tap. [$code]",
                parentActionRequired = false
            )

            MeebaErrorCategory.PROVIDER_INTERNAL -> AudienceMessages(
                childMessage = if (isLiveOrRole) {
                    "Meeba's voice helper bumped into a quick hiccup. Tap Try Again or use Text / Turn mode."
                } else {
                    "Meeba bumped into a quick hiccup. Please tap Try Again in a moment."
                },
                parentMessage = "Temporary upstream AI provider/server error (${httpStatus ?: providerCode ?: code}). Retry in a moment. [$code]",
                parentActionRequired = false
            )

            MeebaErrorCategory.UNKNOWN -> AudienceMessages(
                childMessage = if (isLiveOrRole) {
                    "Something interrupted practice. Tap Try Again or continue with Text / Turn mode below."
                } else {
                    "Something unexpected happened. Please tap Try Again or ask a parent if it continues."
                },
                parentMessage = "Unclassified error in ${origin.component}.${origin.operation} (insufficient diagnostic evidence for a specific cause). Check developer diagnostics [${code}].",
                parentActionRequired = false
            )
        }
    }
}

object MeebaErrorReporter {
    private val lock = Any()
    private val buffer = ArrayDeque<MeebaErrorDiagnostic>(MAX_REPORTED_DIAGNOSTICS)

    private val _recentDiagnostics = MutableStateFlow<List<MeebaErrorDiagnostic>>(emptyList())
    val recentDiagnostics: StateFlow<List<MeebaErrorDiagnostic>> = _recentDiagnostics.asStateFlow()

    private val _latestDiagnostic = MutableStateFlow<MeebaErrorDiagnostic?>(null)
    val latestDiagnostic: StateFlow<MeebaErrorDiagnostic?> = _latestDiagnostic.asStateFlow()

    fun report(
        throwable: Throwable,
        origin: ErrorOriginContext,
        logAsWarningOnly: Boolean = false
    ): MeebaErrorDiagnostic {
        val diagnostic = MeebaErrorClassifier.classify(throwable, origin)
        record(diagnostic, logAsWarningOnly)
        return diagnostic
    }

    fun record(diagnostic: MeebaErrorDiagnostic, logAsWarningOnly: Boolean = false) {
        synchronized(lock) {
            if (buffer.size >= MAX_REPORTED_DIAGNOSTICS) {
                buffer.removeLast()
            }
            buffer.addFirst(diagnostic)
            _recentDiagnostics.value = buffer.toList()
            _latestDiagnostic.value = diagnostic
        }
        runCatching {
            if (logAsWarningOnly || diagnostic.recoverability == ErrorRecoverability.POLICY_OR_LIFECYCLE_STOP) {
                Log.w(DIAGNOSTICS_TAG, diagnostic.developerSummary)
            } else {
                Log.e(DIAGNOSTICS_TAG, diagnostic.developerSummary)
            }
        }
    }

    fun clearForTest() {
        synchronized(lock) {
            buffer.clear()
            _recentDiagnostics.value = emptyList()
            _latestDiagnostic.value = null
        }
    }
}

object AppCheckStatusHolder {
    private val _lastStatus = MutableStateFlow("Not initialized")
    val lastStatus: StateFlow<String> = _lastStatus.asStateFlow()

    private val _lastFailure = MutableStateFlow<MeebaErrorDiagnostic?>(null)
    val lastFailure: StateFlow<MeebaErrorDiagnostic?> = _lastFailure.asStateFlow()

    fun markSuccess(status: String) {
        _lastStatus.value = status
        _lastFailure.value = null
    }

    fun markFailure(diagnostic: MeebaErrorDiagnostic) {
        _lastStatus.value = diagnostic.parentMessage
        _lastFailure.value = diagnostic
    }
}
