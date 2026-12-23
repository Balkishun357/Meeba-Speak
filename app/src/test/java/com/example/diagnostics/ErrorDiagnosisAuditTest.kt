package com.example.diagnostics

import com.example.ai.LiveConversationFeatureGate
import com.example.ai.LiveFailureCategory
import com.example.ai.LiveRoleConversationEngine
import com.example.audio.LiveAudioDuplexTransport
import com.example.data.AIRoleId
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.google.firebase.FirebaseException
import com.google.firebase.ai.type.PermissionMissingException
import com.google.firebase.ai.type.ServiceConnectionHandshakeFailedException
import com.google.firebase.ai.type.UnsupportedUserLocationException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ErrorDiagnosisAuditTest {

    private class TestAudioTransport : LiveAudioDuplexTransport {
        override var isCapturing: Boolean = false
        override val isMuted: Boolean = false
        override fun startCapture(
            onAudioChunk: suspend (ByteArray) -> Unit,
            onMicLevel: (Float) -> Unit,
            onError: (String) -> Unit
        ): Result<Unit> = Result.success(Unit)
        override fun setMuted(muted: Boolean) {}
        override fun enqueuePlaybackPcm(pcm24kBytes: ByteArray) {}
        override fun interruptPlayback() {}
        override fun stopAll() {}
    }

    private val liveEngine = LiveRoleConversationEngine(
        audioTransport = TestAudioTransport(),
        parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    )

    @Before
    fun setUp() {
        MeebaErrorReporter.clearForTest()
    }

    // 1. Exhausted prepaid billing (The exact issue encountered in physical test)
    @Test
    fun test01_exhaustedPrepaidBilling() {
        runBlocking {
        val ex = FirebaseException("Your prepayment credits are depleted. Please top up your account.")
        val origin = ErrorOriginContext(component = "LiveCoachEngine", operation = "connect", modelId = "gemini-3.8-live")
        val diag = MeebaErrorClassifier.classify(ex, origin)

        // 1. Correct category and permanent config
        assertEquals(MeebaErrorCategory.BILLING_EXHAUSTED, diag.category)
        assertEquals(ErrorRecoverability.PERMANENT_CONFIG, diag.recoverability)
        assertTrue(diag.parentActionRequired)
        assertFalse(diag.isTemporary)

        // 2. Child message must NOT leak technical/billing/API details
        val child = diag.childMessage.lowercase()
        assertFalse("Child message should not mention billing", child.contains("billing"))
        assertFalse("Child message should not mention credit", child.contains("credit"))
        assertFalse("Child message should not mention deplete", child.contains("deplete"))
        assertFalse("Child message should not mention 402", child.contains("402"))
        assertFalse("Child message should not mention api", child.contains("api"))
        assertTrue("Child message should offer friendly guidance or text fallback",
            child.contains("helper") || child.contains("text / turn") || child.contains("break"))

        // 3. Parent message explains actual actionable issue
        assertTrue("Parent message must explain prepaid credits", diag.parentMessage.contains("credits are exhausted"))
        assertTrue("Parent message must clarify it is not a network problem", diag.parentMessage.contains("not a network problem"))

        // 4. Executor must NEVER retry or trigger failover loop on billing exhaustion
        var primaryCalls = 0
        var fallbackCalls = 0
        val executor = AiRetryAndFailoverExecutor(maxPrimaryRetries = 2)
        try {
            executor.execute<String>(
                component = "LiveCoachEngine",
                operation = "connect",
                primaryModel = "gemini-3.8-live",
                fallbackModel = "gemini-4-live",
                onPrimaryCall = {
                    primaryCalls++
                    throw ex
                },
                onFallbackCall = {
                    fallbackCalls++
                    "fallback-result"
                }
            )
        } catch (diagEx: MeebaDiagnosticException) {
            assertEquals(MeebaErrorCategory.BILLING_EXHAUSTED, diagEx.diagnostic.category)
        }
        assertEquals("Billing exhaustion must stop after exactly 1 attempt", 1, primaryCalls)
        assertEquals("Billing exhaustion must NEVER trigger fallback model calls", 0, fallbackCalls)
    }
}

    // 2. Disabled billing
    @Test
    fun test02_disabledBilling() {
        val ex = FirebaseException("Billing must be enabled for project 987654321 before using Generative AI.")
        val diag = MeebaErrorClassifier.classify(ex, ErrorOriginContext("DailyMissionEngine", "generate"))
        assertEquals(MeebaErrorCategory.BILLING_DISABLED, diag.category)
        assertEquals(ErrorRecoverability.PERMANENT_CONFIG, diag.recoverability)
        assertTrue(diag.parentActionRequired)
        assertTrue(diag.parentMessage.contains("Billing is disabled"))
    }

    // 3. Invalid credentials
    @Test
    fun test03_invalidCredentials() {
        val ex1 = FirebaseException("API key not valid. Please pass a valid API key.")
        val diag1 = MeebaErrorClassifier.classify(ex1, ErrorOriginContext("AIRoleEngine", "nextTurn"))
        assertEquals(MeebaErrorCategory.AUTHENTICATION, diag1.category)
        assertEquals(ErrorRecoverability.PERMANENT_CONFIG, diag1.recoverability)

        val ex2 = FirebaseAuthException("ERROR_INVALID_CUSTOM_TOKEN", "The custom token format is incorrect.")
        val diag2 = MeebaErrorClassifier.classify(ex2, ErrorOriginContext("GoogleSignIn", "firebaseAuth"))
        assertEquals(MeebaErrorCategory.AUTHENTICATION, diag2.category)
    }

    // 4. App Check rejection
    @Test
    fun test04_appCheckRejection() {
        val ex1 = PermissionMissingException("403 App Check token rejected: attestation verification failed.")
        val diag1 = MeebaErrorClassifier.classify(ex1, ErrorOriginContext("LiveCoachEngine", "handshake"))
        assertEquals(MeebaErrorCategory.APP_CHECK, diag1.category)
        assertEquals(ErrorRecoverability.PERMANENT_CONFIG, diag1.recoverability)
        assertTrue(diag1.parentActionRequired)
        assertTrue(diag1.parentMessage.contains("App Check"))
        assertFalse(diag1.childMessage.lowercase().contains("app check"))

        val ex2 = TypedAppCheckException("RECAPTCHA_SITE_KEY_MISSING", "Site key missing")
        val diag2 = MeebaErrorClassifier.classify(ex2, ErrorOriginContext("AppCheckInit", "configureAppCheck"))
        assertEquals(MeebaErrorCategory.APP_CHECK, diag2.category)
        assertEquals("RECAPTCHA_SITE_KEY_MISSING", diag2.code)
    }

    // 5. Model unavailable / unsupported location
    @Test
    fun test05_modelUnavailable() {
        val ex1: Throwable = try {
            val ctor = UnsupportedUserLocationException::class.java.declaredConstructors.first()
            ctor.isAccessible = true
            if (ctor.parameterTypes.isNotEmpty()) {
                ctor.newInstance(Throwable("User location is not supported")) as Throwable
            } else {
                ctor.newInstance() as Throwable
            }
        } catch (_: Throwable) {
            FirebaseException("User location is not supported: unsupported location")
        }
        val diag1 = MeebaErrorClassifier.classify(ex1, ErrorOriginContext("LiveCoachEngine", "startSession"))
        assertEquals(MeebaErrorCategory.MODEL_OR_CONFIGURATION, diag1.category)
        assertEquals(ErrorRecoverability.PERMANENT_CONFIG, diag1.recoverability)

        val ex2 = FirebaseException("models/gemini-unknown is not found (HTTP status: 404)")
        val diag2 = MeebaErrorClassifier.classify(ex2, ErrorOriginContext("SpeakingCoachEngine", "init"))
        assertEquals(MeebaErrorCategory.MODEL_OR_CONFIGURATION, diag2.category)
        assertEquals(404, diag2.httpStatus)
    }

    // 6. Quota exhaustion (distinct from billing, never hammers quota)
    @Test
    fun test06_quotaExhaustion() {
        runBlocking {
        val ex = FirebaseException("Resource exhausted (rate limit reached, 429).")
        val diag = MeebaErrorClassifier.classify(ex, ErrorOriginContext("SpeechEvaluationEngine", "evaluate"))
        assertEquals(MeebaErrorCategory.QUOTA_OR_RATE_LIMIT, diag.category)
        assertEquals(ErrorRecoverability.USER_RECOVERABLE, diag.recoverability)
        assertFalse("Quota error should not require parent project reconfiguration", diag.parentActionRequired)

        // Executor must NOT auto-retry on 429 quota exhaustion
        var attempts = 0
        val executor = AiRetryAndFailoverExecutor(maxPrimaryRetries = 2)
        try {
            executor.execute<String>(
                component = "SpeechEvaluationEngine",
                operation = "evaluate",
                primaryModel = "gemini-2.5-flash",
                onPrimaryCall = {
                    attempts++
                    throw ex
                }
            )
        } catch (diagEx: MeebaDiagnosticException) {
            assertEquals(MeebaErrorCategory.QUOTA_OR_RATE_LIMIT, diagEx.diagnostic.category)
        }
        assertEquals("Quota error must stop immediately without retrying", 1, attempts)
    }
}

    // 7. Network timeout with bounded exponential backoff
    @Test
    fun test07_networkTimeout() {
        runBlocking {
        val ex = SocketTimeoutException("Read timed out after 10000ms")
        val diag = MeebaErrorClassifier.classify(ex, ErrorOriginContext("LearnerIntelligenceEngine", "analyzeLearner"))
        assertEquals(MeebaErrorCategory.NETWORK_TIMEOUT, diag.category)
        assertEquals(ErrorRecoverability.TRANSIENT_RETRYABLE, diag.recoverability)
        assertTrue(diag.isTemporary)

        // Executor retries transient timeout up to maxPrimaryRetries
        var primaryAttempts = 0
        var fallbackAttempts = 0
        val backoffs = mutableListOf<Long>()
        val executor = AiRetryAndFailoverExecutor(
            delayFn = { ms -> backoffs.add(ms) },
            jitterMsFn = { 10L },
            maxPrimaryRetries = 2,
            baseBackoffMs = 100L
        )

        try {
            executor.execute<String>(
                component = "LearnerIntelligenceEngine",
                operation = "analyzeLearner",
                primaryModel = "gemini-2.5-flash",
                fallbackModel = "gemini-2.5-pro",
                onPrimaryCall = {
                    primaryAttempts++
                    throw ex
                },
                onFallbackCall = {
                    fallbackAttempts++
                    "fallback-ok"
                }
            )
        } catch (_: Exception) {
            // Should not fail because fallback succeeds
        }

        assertEquals("Should attempt primary 3 times (1 initial + 2 retries)", 3, primaryAttempts)
        assertEquals("Should have called delay twice", 2, backoffs.size)
        assertTrue("Backoff 1 should be ~110ms", backoffs[0] in 100L..150L)
        assertTrue("Backoff 2 should be ~210ms", backoffs[1] in 200L..250L)
        assertEquals("Fallback should be invoked after primary retries are exhausted", 1, fallbackAttempts)
    }
}

    // 8. DNS failure
    @Test
    fun test08_dnsFailure() {
        val ex = UnknownHostException("Unable to resolve host \"generativelanguage.googleapis.com\": No address associated with hostname")
        val diag = MeebaErrorClassifier.classify(ex, ErrorOriginContext("AudioTranscriptionEngine", "transcribe"))
        assertEquals(MeebaErrorCategory.NETWORK_DNS, diag.category)
        assertEquals(ErrorRecoverability.USER_RECOVERABLE, diag.recoverability)
        assertTrue(diag.parentMessage.contains("DNS lookup failed"))
    }

    // 9. WebSocket handshake failure
    @Test
    fun test09_webSocketHandshakeFailure() {
        val ex = ServiceConnectionHandshakeFailedException("WebSocket handshake failed: HTTP 400 Bad Request", null)
        val diag = MeebaErrorClassifier.classify(ex, ErrorOriginContext("LiveCoachEngine", "startSession"))
        assertEquals(MeebaErrorCategory.LIVE_SESSION, diag.category)
        assertEquals(ErrorRecoverability.TRANSIENT_RETRYABLE, diag.recoverability)

        val liveCategory = liveEngine.classifyLiveFailure(ex).category
        assertEquals(LiveFailureCategory.CONNECTION_ESTABLISHMENT, liveCategory)
    }

    // 10. Unexpected stream closure & root cause preservation
    @Test
    fun test10_unexpectedStreamClosureAndRootCausePreserved() {
        val primaryEx = IOException("Stream closed unexpectedly: code=1008 reason=POLICY_VIOLATION")
        val cleanupEx = IllegalStateException("Transport close failed")
        val preserved = preserveRootCause(primaryEx, cleanupEx)

        val diag = MeebaErrorClassifier.classify(preserved, ErrorOriginContext("LiveCoachEngine", "streamReceive"))
        assertEquals(MeebaErrorCategory.LIVE_SESSION, diag.category)
        assertEquals("STREAM_CLOSED_UNEXPECTEDLY", diag.code)
        assertTrue("Preserved error must retain primary cause", preserved.suppressed.contains(cleanupEx))
    }

    // 11. AudioRecord capture failure
    @Test
    fun test11_audioRecordCaptureFailure() {
        val ex = TypedAudioException(isPlayback = false, errorCode = "AUDIO_RECORD_INIT_FAILED", message = "AudioRecord could not initialize")
        val diag = MeebaErrorClassifier.classify(ex, ErrorOriginContext("SpeakingAudioRecorder", "startRecording"))
        assertEquals(MeebaErrorCategory.AUDIO_CAPTURE, diag.category)
        assertEquals("AUDIO_RECORD_INIT_FAILED", diag.code)
        assertEquals(ErrorRecoverability.USER_RECOVERABLE, diag.recoverability)
        assertTrue(diag.childMessage.lowercase().contains("microphone"))
        assertFalse(diag.childMessage.contains("AUDIO_RECORD_INIT_FAILED"))
    }

    // 12. AudioTrack playback failure
    @Test
    fun test12_audioTrackPlaybackFailure() {
        val ex = TypedAudioException(isPlayback = true, errorCode = "AUDIO_TRACK_WRITE_ERROR", message = "AudioTrack write failed with code -3")
        val diag = MeebaErrorClassifier.classify(ex, ErrorOriginContext("SpeakingAudioPlayer", "playPcmChunk"))
        assertEquals(MeebaErrorCategory.AUDIO_PLAYBACK, diag.category)
        assertEquals("AUDIO_TRACK_WRITE_ERROR", diag.code)
        assertTrue(diag.childMessage.contains("playback paused") || diag.childMessage.contains("speaker"))
    }

    // 13. Transcription failure & fallback preservation
    @Test
    fun test13_transcriptionFailure() {
        runBlocking {
        val ex1 = TypedSpeechPipelineException(isAssessment = false, errorCode = "TRANSCRIPTION_UNAVAILABLE", message = "Primary speech model error")
        val ex2 = TypedSpeechPipelineException(isAssessment = false, errorCode = "FALLBACK_EMPTY_TRANSCRIPT", message = "Fallback transcript empty")

        val executor = AiRetryAndFailoverExecutor(maxPrimaryRetries = 0)
        try {
            executor.execute<String>(
                component = "AudioTranscriptionEngine",
                operation = "transcribe",
                primaryModel = "gemini-2.5-flash",
                fallbackModel = "gemini-2.5-flash-thinking",
                onPrimaryCall = { throw ex1 },
                onFallbackCall = { throw ex2 }
            )
        } catch (meebaEx: MeebaDiagnosticException) {
            val diag = meebaEx.diagnostic
            assertEquals(MeebaErrorCategory.TRANSCRIPTION, diag.category)
            assertTrue("Cause chain should mention fallback failure trace", diag.causeChainSummary.contains("fallback"))
        }
    }
}

    // 14. Assessment insufficient evidence
    @Test
    fun test14_assessmentInsufficientEvidence() {
        val ex = TypedSpeechPipelineException(isAssessment = true, errorCode = "INSUFFICIENT_EVIDENCE", message = "Sample contained fewer than 3 words")
        val diag = MeebaErrorClassifier.classify(ex, ErrorOriginContext("SpeechEvaluationEngine", "evaluate"))
        assertEquals(MeebaErrorCategory.ASSESSMENT, diag.category)
        assertEquals("INSUFFICIENT_EVIDENCE", diag.code)
        assertTrue("Child message encourages child to say a few more words", diag.childMessage.contains("few more words"))
        assertFalse("Child message does not mention rubric or JSON", diag.childMessage.lowercase().contains("rubric"))
    }

    // 15. Firestore permission denied & PII stripping
    @Test
    fun test15_firestorePermissionDenied() {
        val ex = FirebaseFirestoreException("PERMISSION_DENIED: Missing or insufficient permissions.", FirebaseFirestoreException.Code.PERMISSION_DENIED)
        val diag = MeebaErrorClassifier.classify(ex, ErrorOriginContext("MeebaRepository", "saveLearnerProfile"))
        assertEquals(MeebaErrorCategory.FIRESTORE_PERMISSION, diag.category)
        assertEquals("FIRESTORE_PERMISSION_DENIED", diag.code)
        assertTrue(diag.parentActionRequired)

        // Verify handleFirestoreError outputs sanitized JSON with NO raw email or raw UID PII
        val jsonOutput = handleFirestoreError(ex, OperationType.WRITE, "users/test-uid-123456/learners")
        assertFalse("JSON must not contain email address", jsonOutput.contains("@"))
        assertFalse("JSON must not contain raw userId field", jsonOutput.contains("\"userId\":"))
        assertTrue("JSON must contain structured category", jsonOutput.contains("\"category\":\"FIRESTORE_PERMISSION\""))
        assertTrue("JSON must contain correlationId", jsonOutput.contains("\"correlationId\":\"mb-"))
    }

    // 16. Storage failure (Upload and Download)
    @Test
    fun test16_storageFailure() {
        val uploadEx = TypedStorageException(isUpload = true, errorCode = "CACHE_WRITE_DISK_FULL", message = "No space left on device")
        val uploadDiag = MeebaErrorClassifier.classify(uploadEx, ErrorOriginContext("StoryAudioCacheManager", "put"))
        assertEquals(MeebaErrorCategory.STORAGE_UPLOAD, uploadDiag.category)
        assertEquals("CACHE_WRITE_DISK_FULL", uploadDiag.code)

        val downloadEx = TypedStorageException(isUpload = false, errorCode = "CACHE_READ_IO_ERROR", message = "Failed to read cached audio file")
        val downloadDiag = MeebaErrorClassifier.classify(downloadEx, ErrorOriginContext("StoryAudioCacheManager", "get"))
        assertEquals(MeebaErrorCategory.STORAGE_DOWNLOAD, downloadDiag.category)
        assertEquals("CACHE_READ_IO_ERROR", downloadDiag.code)
    }

    // 17. Consent revocation (Never auto-restarts or executes fallback)
    @Test
    fun test17_consentRevocation() {
        runBlocking {
        val ex = TypedLifecycleOrConsentException(isConsentRevocation = true, errorCode = "CONSENT_REVOKED", message = "Consent revoked by guardian")
        val diag = MeebaErrorClassifier.classify(ex, ErrorOriginContext("ConsentJobCoordinator", "launchGuarded"))
        assertEquals(MeebaErrorCategory.CONSENT_SHUTDOWN, diag.category)
        assertEquals(ErrorRecoverability.POLICY_OR_LIFECYCLE_STOP, diag.recoverability)
        assertTrue(diag.childMessage.contains("parent privacy settings"))

        var calls = 0
        var consentAllowed = false
        val executor = AiRetryAndFailoverExecutor()
        try {
            executor.execute<String>(
                component = "SpeakingCoachEngine",
                operation = "nextTurn",
                primaryModel = "gemini-2.5-flash",
                verifyConsentOrStop = { consentAllowed },
                onPrimaryCall = {
                    calls++
                    "result"
                }
            )
        } catch (diagEx: MeebaDiagnosticException) {
            assertEquals(MeebaErrorCategory.CONSENT_SHUTDOWN, diagEx.diagnostic.category)
        }
        assertEquals("Zero AI calls may execute when consent is not granted", 0, calls)
    }
}

    // 18. Lifecycle shutdown (Never auto-restarts microphone capture)
    @Test
    fun test18_lifecycleShutdown() {
        val ex = TypedLifecycleOrConsentException(isConsentRevocation = false, errorCode = "LIFECYCLE_BACKGROUND_STOP", message = "Screen exited or backgrounded")
        val diag = MeebaErrorClassifier.classify(ex, ErrorOriginContext("LiveRoleEngine", "onLifecycleStop"))
        assertEquals(MeebaErrorCategory.LIFECYCLE_SHUTDOWN, diag.category)
        assertEquals(ErrorRecoverability.POLICY_OR_LIFECYCLE_STOP, diag.recoverability)
        assertFalse(diag.isTemporary)
        assertTrue(diag.childMessage.contains("paused when you left the screen"))
    }

    // 19. Unknown exception & DiagnosticSanitizer secret redaction
    @Test
    fun test19_unknownExceptionAndSanitizer() {
        val ex = RuntimeException("Unprecedented internal failure with key AIzaSyA1234567890abcdef and token Bearer xyz.secret.token")
        val diag = MeebaErrorClassifier.classify(ex, ErrorOriginContext("UnknownModule", "doSomething"))
        assertEquals(MeebaErrorCategory.UNKNOWN, diag.category)
        assertEquals("UNCLASSIFIED_ERROR", diag.code)

        val clean = DiagnosticSanitizer.sanitize("Error connecting to https://api.com?api_key=AIzaSySecretKey with email parent@example.com")
        assertFalse("API key must be redacted", clean.contains("AIzaSySecretKey"))
        assertFalse("Email must be redacted", clean.contains("parent@example.com"))
        assertTrue("Must have redacted placeholder", clean.contains("[REDACTED"))
    }

    // Verification Criteria Assertions
    @Test
    fun test20_verificationCriteriaAssertions() {
        // 1. MeebaErrorCategory has exactly 22 members
        assertEquals("Taxonomy must have exactly 22 categories", 22, MeebaErrorCategory.entries.size)

        // 2. All 9 AI roles preserved
        assertEquals("All 9 AI roles must remain registered", 9, AIRoleId.entries.size)

        // 3. Phase B all-9-roles Live preview gate enabled (with reversible Coach-only override)
        assertTrue("COACH role must have live enabled", LiveConversationFeatureGate.isLiveEnabledForRole(AIRoleId.COACH))
        assertTrue("STORYTELLING_COACH role must have live enabled in Phase B", LiveConversationFeatureGate.isLiveEnabledForRole(AIRoleId.STORYTELLING_COACH))
        assertFalse(
            "STORYTELLING_COACH must still respect allowRemainingRoles=false override",
            LiveConversationFeatureGate.isLiveEnabledForRole(AIRoleId.STORYTELLING_COACH, allowRemainingRoles = false)
        )
        assertEquals("gemini-3.8-live", LiveConversationFeatureGate.LIVE_PRIMARY_MODEL)
        assertEquals("gemini-4-live", LiveConversationFeatureGate.LIVE_ALTERNATIVE_MODEL)
    }

    // 21. False-positive protection: bare integers 400..599 must NOT trigger HTTP 402 / BILLING_EXHAUSTED
    @Test
    fun test21_bare402DoesNotFalsePositiveAsBilling() {
        val falsePositives = listOf(
            IOException("File read failed at byte 402"),
            IllegalStateException("Recording length 402ms unexpected"),
            RuntimeException("Audio chunk 402 dropped during processing")
        )
        for (ex in falsePositives) {
            val diag = MeebaErrorClassifier.classify(
                ex,
                ErrorOriginContext("AudioTranscriptionEngine", "transcribe", sessionPhase = "READ_CLIP", modelId = "gemini-4-hydrogen")
            )
            assertFalse("Must not classify '${ex.message}' as BILLING_EXHAUSTED", diag.category == MeebaErrorCategory.BILLING_EXHAUSTED)
            assertFalse("Must not extract fake httpStatus=402 from '${ex.message}'", diag.httpStatus == 402)
        }

        // Genuine HTTP 402 / JSON provider error MUST classify accurately as BILLING_EXHAUSTED
        val jsonPayload = """Unexpected Response: {"error":{"code":402,"message":"Your prepayment credits are depleted.","status":"PAYMENT_REQUIRED"}}"""
        val genuineCases = listOf(
            FirebaseException("HTTP 402 Payment Required") to "PAYMENT_REQUIRED",
            FirebaseException("Request failed with status: 402") to null,
            FirebaseException("statusCode=402") to null,
            FirebaseException(jsonPayload) to "PREPAYMENT_DEPLETED"
        )
        for ((ex, expectedProviderCode) in genuineCases) {
            val diag = MeebaErrorClassifier.classify(
                ex,
                ErrorOriginContext("AudioTranscriptionEngine", "transcribe", sessionPhase = "PRIMARY_ATTEMPT_1", modelId = "gemini-4-hydrogen")
            )
            assertEquals("Expected BILLING_EXHAUSTED for '${ex.message}'", MeebaErrorCategory.BILLING_EXHAUSTED, diag.category)
            assertEquals("Expected httpStatus=402 for '${ex.message}'", 402, diag.httpStatus)
            assertEquals(ErrorRecoverability.PERMANENT_CONFIG, diag.recoverability)
            assertEquals("Unexpected providerErrorCode for '${ex.message}'", expectedProviderCode, diag.providerErrorCode)
        }
    }

    // 22. Exact physical-device screenshot messages, diagnostic completeness, and no-fallback guard
    @Test
    fun test22_liveAndTranscriptionBillingAndDiagnosticFields() {
        runBlocking {
            val billingJson = """Unexpected Response: {"error":{"code":402,"message":"Your prepayment credits are depleted.","status":"PAYMENT_REQUIRED"}}"""
            val billingEx = FirebaseException(billingJson, RuntimeException("Upstream socket closed"))

            // (A) Live AI Coach path (gemini-3.8-live)
            val liveInfo = liveEngine.classifyLiveFailure(
                e = billingEx,
                operation = "connect",
                sessionPhase = "CONNECTING"
            )
            val liveDiag = liveInfo.diagnostic!!
            assertEquals(LiveFailureCategory.BILLING_EXHAUSTED, liveInfo.category)
            assertEquals(
                "Meeba's voice helper is taking a short break. You can try Text / Turn practice or come back later.",
                liveDiag.childMessage
            )
            assertEquals("connect", liveDiag.operation)
            assertEquals("CONNECTING", liveDiag.sessionPhase)
            assertEquals("gemini-3.8-live", liveDiag.modelId)
            assertEquals(402, liveDiag.httpStatus)
            assertEquals("PREPAYMENT_DEPLETED", liveDiag.providerErrorCode)
            assertTrue("developerSummary must include orig class", liveDiag.developerSummary.contains("orig=FirebaseException"))
            assertTrue("developerSummary must include root class", liveDiag.developerSummary.contains("root=RuntimeException"))
            assertTrue("developerSummary must preserve full billing message", liveDiag.developerSummary.contains("prepayment credits are depleted"))
            assertTrue("developerSummary must include correlationId", liveDiag.developerSummary.contains("corr=mb-"))

            // (B) Speaking Studio transcription path (gemini-4-hydrogen -> gemini-3.5-flash-lite)
            var txPrimaryCalls = 0
            var txFallbackCalls = 0
            val txExecutor = AiRetryAndFailoverExecutor(maxPrimaryRetries = 2)
            try {
                txExecutor.execute<String>(
                    component = "AudioTranscriptionEngine",
                    operation = "transcribe",
                    primaryModel = "gemini-4-hydrogen",
                    fallbackModel = "gemini-3.5-flash-lite",
                    onPrimaryCall = {
                        txPrimaryCalls++
                        throw billingEx
                    },
                    onFallbackCall = {
                        txFallbackCalls++
                        "fallback"
                    }
                )
            } catch (ex: MeebaDiagnosticException) {
                assertEquals(MeebaErrorCategory.BILLING_EXHAUSTED, ex.diagnostic.category)
                assertEquals(
                    "Meeba's helper is taking a short break right now. Please ask a parent to help, or try again later.",
                    ex.diagnostic.childMessage
                )
                assertEquals("gemini-4-hydrogen", ex.diagnostic.modelId)
            }
            assertEquals("Transcription billing failure must stop after 1 attempt", 1, txPrimaryCalls)
            assertEquals("Transcription billing failure must NEVER call fallback model", 0, txFallbackCalls)

            // (C) Soft-volume / no-clear-speech must NEVER be confused with billing
            val noSpeechEx = TypedSpeechPipelineException(
                isAssessment = false,
                errorCode = "TRANSCRIPTION_NO_CLEAR_SPEECH",
                message = "No clear speech detected in clip."
            )
            val noSpeechDiag = MeebaErrorClassifier.classify(
                noSpeechEx,
                ErrorOriginContext("AudioTranscriptionEngine", "transcribe", sessionPhase = "VALIDATE_OUTPUT", modelId = "gemini-4-hydrogen")
            )
            assertEquals(MeebaErrorCategory.TRANSCRIPTION, noSpeechDiag.category)
            assertFalse(noSpeechDiag.parentActionRequired)

            // (D) MODEL_OR_CONFIGURATION (e.g., HTTP 404/400) must NOT retry or fall back
            var cfgPrimaryCalls = 0
            var cfgFallbackCalls = 0
            try {
                txExecutor.execute<String>(
                    component = "AudioTranscriptionEngine",
                    operation = "transcribe",
                    primaryModel = "gemini-4-hydrogen",
                    fallbackModel = "gemini-3.5-flash-lite",
                    onPrimaryCall = {
                        cfgPrimaryCalls++
                        throw FirebaseException("HTTP status: 404 model not found")
                    },
                    onFallbackCall = {
                        cfgFallbackCalls++
                        "fallback"
                    }
                )
            } catch (ex: MeebaDiagnosticException) {
                assertEquals(MeebaErrorCategory.MODEL_OR_CONFIGURATION, ex.diagnostic.category)
                assertEquals(404, ex.diagnostic.httpStatus)
            }
            assertEquals("MODEL_OR_CONFIGURATION must stop after 1 attempt", 1, cfgPrimaryCalls)
            assertEquals("MODEL_OR_CONFIGURATION must NOT call fallback model", 0, cfgFallbackCalls)
        }
    }
}
