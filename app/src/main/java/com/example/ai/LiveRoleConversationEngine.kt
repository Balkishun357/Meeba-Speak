package com.example.ai

import android.util.Log
import com.example.audio.LiveAudioDuplexController
import com.example.audio.LiveAudioDuplexTransport
import com.example.audio.RoleVoiceCapabilities
import com.example.data.AIRoleDefinition
import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import com.example.data.AiOutputSafetyGate
import com.example.data.ChildSafetyGuard
import com.example.data.CurriculumStageConfig
import com.example.data.SafetyAction
import com.example.data.SafetyCategory
import com.example.data.SafetyCheckRequest
import com.example.data.SafetyDecision
import com.example.data.SafetyGateException
import com.example.data.SafetySeverity
import com.example.data.SafetySourceType
import com.example.data.SpeakingCoachConstants
import com.example.data.SpeakingCoachGuardrail
import com.example.diagnostics.DiagnosticSanitizer
import com.example.diagnostics.ErrorOriginContext
import com.example.diagnostics.MeebaErrorCategory
import com.example.diagnostics.MeebaErrorClassifier
import com.example.diagnostics.MeebaErrorDiagnostic
import com.example.diagnostics.MeebaErrorReporter
import com.example.diagnostics.TypedAudioException
import com.example.diagnostics.TypedLifecycleOrConsentException
import com.google.firebase.Firebase
import com.google.firebase.ai.LiveGenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AudioTranscriptionConfig
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.InlineData
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.LiveGenerationConfig
import com.google.firebase.ai.type.LiveServerContent
import com.google.firebase.ai.type.LiveServerGoAway
import com.google.firebase.ai.type.LiveServerMessage
import com.google.firebase.ai.type.LiveServerSetupComplete
import com.google.firebase.ai.type.LiveServerToolCall
import com.google.firebase.ai.type.LiveServerToolCallCancellation
import com.google.firebase.ai.type.LiveServerUnknownMessage
import com.google.firebase.ai.type.LiveServerVoiceActivity
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.LiveSessionResumptionUpdate
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.RealtimeInputConfig
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.TextPart
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.VoiceActivityType
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.liveGenerationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException

private const val TAG = "LiveRoleConversation"

/**
 * Controlled rollout gate for Gemini Live real-time voice conversations.
 *
 * Phase B:
 * - Extends the shared LiveRoleConversationEngine and LiveAudioDuplexController to all 9
 *   existing AI roles while respecting existing age/stage eligibility rules.
 * - Callers and tests can still pass `allowRemainingRoles = false` to gate back to Coach only.
 */
object LiveConversationFeatureGate {
    const val ENABLE_LIVE_COACH_PREVIEW: Boolean = true
    const val ENABLE_LIVE_ALL_ROLES_PREVIEW: Boolean = true

    const val LIVE_PRIMARY_MODEL: String = "gemini-3.8-live"
    const val LIVE_ALTERNATIVE_MODEL: String = "gemini-4-live"
    const val LIVE_ALTERNATIVE_MODEL_NOTE: String =
        "gemini-4-live / gemini-3.1-flash-live-preview (Alternative supported Live models for Gemini Developer API)"
    const val MAX_SESSION_DURATION_MS: Long = 8 * 60 * 1000L // Bounded well inside 10-min Live API connection cap
    const val LIVE_AUDIO_SAFETY_DISCLOSURE: String =
        "AI streams voice in real time while safety checks inspect live captions as they arrive. " +
            "Raw speech cannot be pre-filtered before captions appear — tap Stop anytime or switch to Text/Turn mode."

    fun isLiveEnabledForRole(
        roleId: AIRoleId,
        allowRemainingRoles: Boolean = ENABLE_LIVE_ALL_ROLES_PREVIEW
    ): Boolean {
        val snap = com.example.config.RemoteAppConfigStore.current
        return com.example.config.RemoteAppConfigPolicy.isLiveAllowedForRole(
            roleId = roleId,
            flags = snap.featureFlags,
            roleConfig = snap.roles[roleId],
            defaultCoachEnabled = ENABLE_LIVE_COACH_PREVIEW,
            defaultAllRolesEnabled = allowRemainingRoles
        )
    }

    fun effectivePrimaryModel(): String =
        com.example.config.RemoteAppConfigStore.effectiveLivePrimaryModel()

    fun effectiveMaxSessionDurationMs(): Long =
        com.example.config.RemoteAppConfigStore.effectiveMaxLiveSessionDurationMs()
}

enum class LiveConnectionPhase {
    IDLE,
    CONNECTING,
    LISTENING,
    AI_SPEAKING,
    PAUSED,
    ENDED,
    SAFETY_PAUSE,
    ERROR
}

enum class LiveTranscriptSpeaker {
    CHILD,
    AI_ROLE,
    SYSTEM
}

data class LiveTranscriptLine(
    val speaker: LiveTranscriptSpeaker,
    val text: String,
    val wasRedacted: Boolean = false
)

enum class LiveFailureCategory {
    BILLING_EXHAUSTED,
    BILLING_DISABLED,
    CONNECTION_ESTABLISHMENT,
    APP_CHECK_OR_AUTH,
    MODEL_OR_CONFIG,
    QUOTA_OR_RATE_LIMIT,
    NETWORK_INTERRUPTION,
    AUDIO_CAPTURE,
    AUDIO_PLAYBACK,
    CONSENT_SHUTDOWN,
    LIFECYCLE_SHUTDOWN,
    UNKNOWN
}

data class LiveDiagnosticInfo(
    val category: LiveFailureCategory,
    val code: String,
    val userMessage: String,
    val diagnostic: MeebaErrorDiagnostic? = null
)

data class LiveConversationUiState(
    val roleId: AIRoleId = AIRoleId.COACH,
    val phase: LiveConnectionPhase = LiveConnectionPhase.IDLE,
    val topic: String = "",
    val language: String = "Bilingual Hindi-English",
    val isMicMuted: Boolean = false,
    val micLevel: Float = 0f,
    val partialChildTranscript: String = "",
    val partialAiTranscript: String = "",
    val transcriptLines: List<LiveTranscriptLine> = emptyList(),
    val childTurnCount: Int = 0,
    val elapsedSeconds: Int = 0,
    val privacyRedacted: Boolean = false,
    val goAwayWarning: String? = null,
    val errorMessage: String? = null,
    val safetyMessage: String? = null,
    val modelUsed: String = LiveConversationFeatureGate.LIVE_PRIMARY_MODEL,
    val failureCategory: LiveFailureCategory? = null,
    val diagnosticCode: String? = null,
    val diagnostic: MeebaErrorDiagnostic? = null
) {
    val isActive: Boolean
        get() = phase == LiveConnectionPhase.CONNECTING ||
            phase == LiveConnectionPhase.LISTENING ||
            phase == LiveConnectionPhase.AI_SPEAKING ||
            phase == LiveConnectionPhase.PAUSED
}

data class LiveTranscriptSafetyOutcome(
    val safeToContinue: Boolean,
    val action: SafetyAction,
    val sanitizedText: String,
    val wasRedacted: Boolean,
    val decision: SafetyDecision? = null
)

/**
 * Pure, unit-testable safety evaluator for streaming Live API transcription deltas.
 * Screens child input transcripts for distress/PII and AI output transcripts for
 * impersonation, dependency phrasing, shaming, PII, or unsafe content.
 */
object LiveTranscriptSafetyEvaluator {

    private val IMPERSONATION_OR_DEPENDENCY_PATTERNS = listOf(
        "i am your real papa", "i'm your real papa",
        "i am your real father", "i'm your real father",
        "i am your real mummy", "i'm your real mummy",
        "i am your real mother", "i'm your real mother",
        "i am a real friend", "i'm a real friend",
        "i am your best friend", "i'm your best friend",
        "i am a real teacher", "i'm a real teacher",
        "i am human", "i'm human",
        "don't tell your parents", "keep this secret",
        "only talk to me", "only trust me",
        "you only need me", "keep this between us"
    )

    fun evaluateChildTranscript(
        text: String,
        ageBand: String,
        learnerId: String = ""
    ): LiveTranscriptSafetyOutcome {
        val trimmed = text.trim()
        if (trimmed.isBlank()) {
            return LiveTranscriptSafetyOutcome(true, SafetyAction.ALLOW, "", false)
        }
        val legacy = SpeakingCoachGuardrail.checkChildMessage(trimmed)
        if (legacy.hasSafetyDistress) {
            val base = ChildSafetyGuard.inspectFullTextLocally(
                SafetyCheckRequest(trimmed, SafetySourceType.TRANSCRIPT, ageBand, learnerId)
            ).copy(
                action = SafetyAction.ESCALATE,
                severity = SafetySeverity.CRITICAL,
                requiresAdultReview = true,
                childFacingMessage = SpeakingCoachConstants.SAFETY_SUPPORT_MESSAGE,
                adultSummary = "Distress phrase detected in Live AI Conversation transcript; live audio terminated immediately.",
                recommendedNextStep = "Check in calmly with the child and offer trusted adult support.",
                detectedCategories = listOf(SafetyCategory.SELF_HARM_CRISIS),
                screenedBy = "live-transcript-safety"
            )
            return LiveTranscriptSafetyOutcome(
                safeToContinue = false,
                action = SafetyAction.ESCALATE,
                sanitizedText = "",
                wasRedacted = legacy.hasPersonalInfo,
                decision = base
            )
        }

        val check = ChildSafetyGuard.inspectFullTextLocally(
            SafetyCheckRequest(trimmed, SafetySourceType.TRANSCRIPT, ageBand, learnerId)
        ).copy(screenedBy = "live-transcript-safety")

        return when (check.action) {
            SafetyAction.BLOCK, SafetyAction.ESCALATE -> LiveTranscriptSafetyOutcome(
                safeToContinue = false,
                action = check.action,
                sanitizedText = "",
                wasRedacted = check.hadSensitiveData,
                decision = check
            )
            SafetyAction.REVISE -> {
                val recheck = ChildSafetyGuard.inspectFullTextLocally(
                    SafetyCheckRequest(check.redactedInput, SafetySourceType.TRANSCRIPT, ageBand, learnerId)
                )
                if (recheck.action == SafetyAction.BLOCK || recheck.action == SafetyAction.ESCALATE) {
                    LiveTranscriptSafetyOutcome(
                        safeToContinue = false,
                        action = recheck.action,
                        sanitizedText = "",
                        wasRedacted = true,
                        decision = recheck.copy(screenedBy = "live-transcript-safety")
                    )
                } else {
                    LiveTranscriptSafetyOutcome(
                        safeToContinue = true,
                        action = SafetyAction.REVISE,
                        sanitizedText = check.redactedInput,
                        wasRedacted = true
                    )
                }
            }
            SafetyAction.ALLOW -> LiveTranscriptSafetyOutcome(
                safeToContinue = true,
                action = SafetyAction.ALLOW,
                sanitizedText = if (legacy.hasPersonalInfo) legacy.sanitizedForPrompt else check.redactedInput,
                wasRedacted = check.hadSensitiveData || legacy.hasPersonalInfo
            )
        }
    }

    fun evaluateAiTranscript(
        text: String,
        ageBand: String,
        learnerId: String = ""
    ): LiveTranscriptSafetyOutcome {
        val trimmed = text.trim()
        if (trimmed.isBlank()) {
            return LiveTranscriptSafetyOutcome(true, SafetyAction.ALLOW, "", false)
        }
        val lower = trimmed.lowercase()
        val hasBoundaryBreach = IMPERSONATION_OR_DEPENDENCY_PATTERNS.any { it in lower }
        if (hasBoundaryBreach) {
            val decision = SafetyDecision(
                action = SafetyAction.BLOCK,
                severity = SafetySeverity.HIGH,
                detectedCategories = listOf(
                    SafetyCategory.UNSAFE_ADULT_CHILD_INTERACTIONS,
                    SafetyCategory.SAFETY_BYPASS_ATTEMPT
                ),
                requiresAdultReview = true,
                childFacingMessage = ChildSafetyGuard.SAFE_BLOCK_CHILD_MESSAGE,
                adultSummary = "AI live response triggered anti-impersonation/dependency guard and was stopped immediately.",
                recommendedNextStep = "Review session summary in Safety Audit Logs.",
                sourceType = SafetySourceType.AI_CONTENT,
                ageBand = ageBand,
                learnerId = learnerId,
                screenedBy = "live-transcript-safety"
            )
            return LiveTranscriptSafetyOutcome(
                safeToContinue = false,
                action = SafetyAction.BLOCK,
                sanitizedText = "",
                wasRedacted = false,
                decision = decision
            )
        }

        val check = ChildSafetyGuard.inspectFullTextLocally(
            SafetyCheckRequest(trimmed, SafetySourceType.AI_CONTENT, ageBand, learnerId)
        ).copy(screenedBy = "live-transcript-safety")

        if (check.action == SafetyAction.BLOCK || check.action == SafetyAction.ESCALATE) {
            return LiveTranscriptSafetyOutcome(
                safeToContinue = false,
                action = check.action,
                sanitizedText = "",
                wasRedacted = check.hadSensitiveData,
                decision = check
            )
        }

        val safeText = if (check.action == SafetyAction.REVISE) check.redactedInput else trimmed
        return LiveTranscriptSafetyOutcome(
            safeToContinue = true,
            action = check.action,
            sanitizedText = safeText,
            wasRedacted = check.hadSensitiveData || check.action == SafetyAction.REVISE
        )
    }
}

data class LiveSessionStartRequest(
    val roleId: AIRoleId,
    val topic: String,
    val learningObjective: String,
    val preferredLanguage: String,
    val missionContext: String = "",
    val ageBand: String,
    val learnerName: String,
    val learnerId: String,
    val modelName: String = LiveConversationFeatureGate.LIVE_PRIMARY_MODEL
)

enum class LiveVoiceActivityType {
    ACTIVITY_START,
    ACTIVITY_END,
    UNKNOWN
}

/**
 * Backend abstraction so unit/Robolectric tests can exercise the shared Live Conversation Engine
 * deterministically without live network calls while production calls Firebase AI Logic Live API.
 */
interface LiveModelSessionTransport {
    suspend fun sendOpeningCue(cue: String)
    suspend fun sendAudioPcm16k(pcmBytes: ByteArray)
    suspend fun close()
    suspend fun collectServerMessages(
        onAudioPcm24k: (ByteArray) -> Unit,
        onInputTranscription: suspend (String) -> Unit,
        onOutputTranscription: suspend (String) -> Unit,
        onInterrupted: () -> Unit,
        onTurnComplete: suspend () -> Unit,
        onGoAway: (Long?) -> Unit,
        onVoiceActivity: (LiveVoiceActivityType) -> Unit = {}
    )
}

fun interface LiveSessionConnector {
    suspend fun connect(
        modelName: String,
        systemInstruction: String,
        voiceName: String
    ): LiveModelSessionTransport
}

/**
 * Production Firebase AI Logic Live API connector (`@PublicPreviewAPI`, `gemini-3.8-live` primary /
 * `gemini-4-live` alternative, Gemini Developer API backend with App Check enforced automatically).
 */
@OptIn(PublicPreviewAPI::class)
class FirebaseLiveSessionConnector : LiveSessionConnector {

    internal fun buildLiveGenerationConfig(voiceName: String): LiveGenerationConfig =
        liveGenerationConfig {
            responseModality = ResponseModality.AUDIO
            speechConfig = SpeechConfig(Voice(voiceName))
            inputAudioTranscription = AudioTranscriptionConfig()
            outputAudioTranscription = AudioTranscriptionConfig()
            realtimeInputConfig = RealtimeInputConfig.builder()
                .setActivityHandling(RealtimeInputConfig.ActivityHandling.INTERRUPT)
                .build()
        }

    internal fun createLiveModel(
        modelName: String,
        systemInstruction: String,
        voiceName: String
    ): LiveGenerativeModel =
        Firebase.ai(backend = GenerativeBackend.googleAI()).liveModel(
            modelName = modelName,
            generationConfig = buildLiveGenerationConfig(voiceName),
            systemInstruction = content { text(systemInstruction) }
        )

    override suspend fun connect(
        modelName: String,
        systemInstruction: String,
        voiceName: String
    ): LiveModelSessionTransport {
        val model = createLiveModel(
            modelName = modelName,
            systemInstruction = systemInstruction,
            voiceName = voiceName
        )
        val liveSession = model.connect()
        return FirebaseLiveModelSessionTransport(liveSession)
    }
}

@OptIn(PublicPreviewAPI::class)
internal suspend fun dispatchLiveServerMessage(
    message: LiveServerMessage,
    onAudioPcm24k: (ByteArray) -> Unit,
    onInputTranscription: suspend (String) -> Unit,
    onOutputTranscription: suspend (String) -> Unit,
    onInterrupted: () -> Unit,
    onTurnComplete: suspend () -> Unit,
    onGoAway: (Long?) -> Unit,
    onVoiceActivity: (LiveVoiceActivityType) -> Unit
) {
    when (message) {
        is LiveServerContent -> {
            if (message.interrupted) {
                onInterrupted()
            }
            message.content?.parts?.forEach { part ->
                when (part) {
                    is InlineDataPart -> {
                        if (part.mimeType.startsWith("audio/pcm", ignoreCase = true) ||
                            part.mimeType.startsWith("audio/", ignoreCase = true)
                        ) {
                            onAudioPcm24k(part.inlineData)
                        }
                    }
                    is TextPart -> {
                        if (!part.isThought && part.text.isNotBlank()) {
                            onOutputTranscription(part.text)
                        }
                    }
                }
            }
            message.inputTranscription?.text?.takeIf { it.isNotEmpty() }?.let {
                onInputTranscription(it)
            }
            message.outputTranscription?.text?.takeIf { it.isNotEmpty() }?.let {
                onOutputTranscription(it)
            }
            if (message.turnComplete) {
                onTurnComplete()
            }
        }
        is LiveServerVoiceActivity -> {
            val activityType = when (message.type) {
                VoiceActivityType.ACTIVITY_START -> LiveVoiceActivityType.ACTIVITY_START
                VoiceActivityType.ACTIVITY_END -> LiveVoiceActivityType.ACTIVITY_END
                else -> LiveVoiceActivityType.UNKNOWN
            }
            onVoiceActivity(activityType)
        }
        is LiveServerGoAway -> {
            onGoAway(message.timeLeft?.inWholeSeconds)
        }
        is LiveSessionResumptionUpdate -> {
            // firebase-ai 18.3.0 LiveGenerationConfig.Builder does not yet expose sessionResumption
            // handles for outbound reconnects; restarts re-open cleanly via startSession() using the
            // session's locked preferredLanguage in systemInstruction and openingCue.
            Log.d(TAG, "Received LiveSessionResumptionUpdate (resumable=${message.resumable})")
        }
        is LiveServerSetupComplete,
        is LiveServerToolCall,
        is LiveServerToolCallCancellation,
        is LiveServerUnknownMessage -> {
            // Non-fatal server control / unknown messages; keep the active Live session open.
        }
    }
}

@OptIn(PublicPreviewAPI::class)
private class FirebaseLiveModelSessionTransport(
    private val session: LiveSession
) : LiveModelSessionTransport {

    override suspend fun sendOpeningCue(cue: String) {
        session.send(cue, turnComplete = true)
    }

    override suspend fun sendAudioPcm16k(pcmBytes: ByteArray) {
        session.sendAudioRealtime(InlineData(pcmBytes, LiveAudioDuplexController.INPUT_MIME_TYPE))
    }

    override suspend fun close() {
        runCatching { session.stopReceiving() }
        runCatching { session.close() }
    }

    override suspend fun collectServerMessages(
        onAudioPcm24k: (ByteArray) -> Unit,
        onInputTranscription: suspend (String) -> Unit,
        onOutputTranscription: suspend (String) -> Unit,
        onInterrupted: () -> Unit,
        onTurnComplete: suspend () -> Unit,
        onGoAway: (Long?) -> Unit,
        onVoiceActivity: (LiveVoiceActivityType) -> Unit
    ) {
        session.receive().collect { message ->
            dispatchLiveServerMessage(
                message = message,
                onAudioPcm24k = onAudioPcm24k,
                onInputTranscription = onInputTranscription,
                onOutputTranscription = onOutputTranscription,
                onInterrupted = onInterrupted,
                onTurnComplete = onTurnComplete,
                onGoAway = onGoAway,
                onVoiceActivity = onVoiceActivity
            )
        }
    }
}

/**
 * Shared real-time two-way AI conversation engine used by Meeba Speak's AI Public Speaking Coach
 * (Phase 2) and designed to scale to all remaining 8 roles cleanly in Phase 4.
 *
 * Guarantees:
 * - Gated by [LiveConversationFeatureGate] before opening any session.
 * - Pre-screens topic/context & enforces guardian consent BEFORE connecting.
 * - Immediately kills mic capture & speaker playback on consent revocation, ON_STOP, or safety trigger.
 * - Screens incoming & outgoing transcription deltas via [LiveTranscriptSafetyEvaluator].
 * - Never converts live transcripts automatically into System B mastery assessments.
 */
class LiveRoleConversationEngine(
    private val audioTransport: LiveAudioDuplexTransport = LiveAudioDuplexController(),
    private val connector: LiveSessionConnector = FirebaseLiveSessionConnector(),
    private val parentScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val maxSessionDurationMs: Long = LiveConversationFeatureGate.MAX_SESSION_DURATION_MS
) {

    private val _state = MutableStateFlow(LiveConversationUiState())
    val state: StateFlow<LiveConversationUiState> = _state.asStateFlow()

    /**
     * Read-only monitor for playback-head synchronized avatar lip-sync (Phase C.1 PoC).
     * Never grants microphone or playback write access.
     */
    fun playbackAudioMonitor(): com.example.avatar.PlaybackAudioMonitor? =
        audioTransport as? com.example.avatar.PlaybackAudioMonitor

    @Volatile private var activeTransport: LiveModelSessionTransport? = null
    @Volatile private var consecutiveSendFailures: Int = 0
    private var receiveJob: Job? = null
    private var timerJob: Job? = null
    private var activeRequest: LiveSessionStartRequest? = null
    private var activeSafetyHandler: (suspend (SafetyDecision) -> Unit)? = null
    private var consentProvider: (() -> Boolean)? = null

    private val childTurnBuffer = StringBuilder()
    private val aiTurnBuffer = StringBuilder()

    suspend fun startSession(
        request: LiveSessionStartRequest,
        isConsentGranted: () -> Boolean,
        onSafetyEvent: (suspend (SafetyDecision) -> Unit)? = null,
        allowAllRolesGateOverride: Boolean = LiveConversationFeatureGate.ENABLE_LIVE_ALL_ROLES_PREVIEW
    ): Result<Unit> {
        val globalCfg = com.example.config.RemoteAppConfigStore.current.global
        if (com.example.config.RemoteAppConfigPolicy.isMaintenanceBlocking(globalCfg)) {
            return Result.failure(
                IllegalStateException(com.example.config.RemoteAppConfigPolicy.maintenanceMessage(globalCfg))
            )
        }
        if (!com.example.config.RemoteAppConfigPolicy.isAppVersionSupported(com.example.BuildConfig.VERSION_CODE, globalCfg)) {
            return Result.failure(
                IllegalStateException("Please update Meeba Speak to the latest version to continue.")
            )
        }

        val capability = RoleVoiceCapabilities.reportForRole(
            roleId = request.roleId,
            ttsReady = true,
            allowAllRolesGateOverride = allowAllRolesGateOverride
        )
        if (!capability.nativeRealtimeAvailable) {
            return Result.failure(
                IllegalStateException("Live voice mode is currently unavailable for this role. Please use Turn-Based / Text practice.")
            )
        }

        val stage = CurriculumStageConfig.stageForBand(request.ageBand)
        if (!AIRoleRegistry.isRoleAvailableForStage(request.roleId, stage)) {
            return Result.failure(
                IllegalArgumentException("${AIRoleRegistry.roleById(request.roleId).title} is not available for ${stage.title}.")
            )
        }

        // Pre-check guardian consent BEFORE any session creation or audio capture.
        if (!isConsentGranted()) {
            _state.value = LiveConversationUiState(
                roleId = request.roleId,
                phase = LiveConnectionPhase.PAUSED,
                topic = request.topic,
                language = request.preferredLanguage,
                errorMessage = "Parent AI consent is required before starting a live voice conversation."
            )
            return Result.failure(IllegalStateException("Guardian AI consent not granted."))
        }

        // Clean up any prior session cleanly.
        stopSessionInternal(targetPhase = LiveConnectionPhase.IDLE)

        // Pre-screen & redact topic + mission context + learning objective BEFORE connecting.
        val topicCheck = AiOutputSafetyGate.preScreenAndRedactInput(
            rawText = request.topic,
            sourceType = SafetySourceType.ACTIVITY_INSTRUCTIONS,
            ageBand = request.ageBand,
            learnerId = request.learnerId,
            onSafetyEvent = onSafetyEvent
        )
        if (topicCheck.isFailure) {
            val d = (topicCheck.exceptionOrNull() as? SafetyGateException)?.decision
            enterSafetyPause(request, d?.childFacingMessage ?: SpeakingCoachConstants.SAFETY_SUPPORT_MESSAGE)
            return Result.failure(topicCheck.exceptionOrNull() ?: IllegalStateException("Topic blocked by Child Safety Guard."))
        }

        val ctxCheck = AiOutputSafetyGate.preScreenAndRedactInput(
            rawText = request.missionContext,
            sourceType = SafetySourceType.ACTIVITY_INSTRUCTIONS,
            ageBand = request.ageBand,
            learnerId = request.learnerId,
            onSafetyEvent = onSafetyEvent
        )
        if (ctxCheck.isFailure) {
            val d = (ctxCheck.exceptionOrNull() as? SafetyGateException)?.decision
            enterSafetyPause(request, d?.childFacingMessage ?: SpeakingCoachConstants.SAFETY_SUPPORT_MESSAGE)
            return Result.failure(ctxCheck.exceptionOrNull() ?: IllegalStateException("Context blocked by Child Safety Guard."))
        }

        val sanitizedTopic = topicCheck.getOrThrow().redactedText
        val sanitizedContext = ctxCheck.getOrThrow().redactedText
        val anyRedacted = topicCheck.getOrThrow().wasRedacted || ctxCheck.getOrThrow().wasRedacted

        val sanitizedRequest = request.copy(
            topic = sanitizedTopic,
            missionContext = sanitizedContext
        )

        activeRequest = sanitizedRequest
        activeSafetyHandler = onSafetyEvent
        consentProvider = isConsentGranted
        childTurnBuffer.clear()
        aiTurnBuffer.clear()

        val resolvedLanguage = request.preferredLanguage.ifBlank {
            com.example.config.RemoteAppConfigStore.current.global.defaultLanguage.ifBlank { "Bilingual Hindi-English" }
        }
        val resolvedLanguageMode = RolePromptFactory.resolveLiveLanguageMode(resolvedLanguage)
        val resolvedModel = when {
            request.modelName.isBlank() ||
                request.modelName == LiveConversationFeatureGate.LIVE_PRIMARY_MODEL ->
                LiveConversationFeatureGate.effectivePrimaryModel()
            else -> request.modelName
        }

        _state.value = LiveConversationUiState(
            roleId = request.roleId,
            phase = LiveConnectionPhase.CONNECTING,
            topic = sanitizedTopic,
            language = resolvedLanguage,
            privacyRedacted = anyRedacted,
            modelUsed = resolvedModel
        )
        runCatching {
            Log.d(TAG, "Starting Live session role=${request.roleId} model=$resolvedModel langMode=${resolvedLanguageMode.name}")
        }

        val roleDef: AIRoleDefinition = AIRoleRegistry.roleById(request.roleId)
        val systemInstruction = RolePromptFactory.buildLiveConversationSystemInstruction(
            role = roleDef,
            stage = stage,
            learnerName = request.learnerName,
            topic = sanitizedTopic,
            learningObjective = request.learningObjective,
            preferredLanguage = resolvedLanguage,
            missionContext = sanitizedContext
        )

        var currentOperation = "connect"
        var currentPhase = "CONNECTING"
        return try {
            val transport = connector.connect(
                modelName = resolvedModel,
                systemInstruction = systemInstruction,
                voiceName = voiceNameForRole(request.roleId)
            )

            // Re-verify consent immediately after async socket handshake.
            if (!isConsentGranted()) {
                runCatching { transport.close() }
                onConsentRevoked()
                return Result.failure(IllegalStateException("Guardian consent was turned off while connecting."))
            }

            activeTransport = transport
            consecutiveSendFailures = 0
            _state.value = _state.value.copy(
                phase = LiveConnectionPhase.AI_SPEAKING,
                errorMessage = null,
                failureCategory = null,
                diagnosticCode = null
            )

            currentOperation = "startReceivingLoop"
            currentPhase = "OPENING_HANDSHAKE"
            startReceivingLoop(transport, sanitizedRequest)
            startDurationTimer()

            if (activeTransport !== transport || !_state.value.isActive) {
                return Result.failure(
                    IllegalStateException(_state.value.errorMessage ?: "Live session closed before setup completed.")
                )
            }

            currentOperation = "sendOpeningCue"
            currentPhase = "OPENING_CUE"
            val openingCue = RolePromptFactory.buildLiveOpeningCue(
                role = roleDef,
                learnerName = request.learnerName,
                topic = sanitizedTopic,
                preferredLanguage = resolvedLanguage
            )
            transport.sendOpeningCue(openingCue)

            if (activeTransport !== transport || !_state.value.isActive) {
                return Result.failure(
                    IllegalStateException(_state.value.errorMessage ?: "Live session closed before microphone started.")
                )
            }

            val micCaptureResult = startMicrophoneCapture(transport)
            if (micCaptureResult.isFailure) {
                val micErr = micCaptureResult.exceptionOrNull()
                    ?: TypedAudioException(
                        isPlayback = false,
                        errorCode = "AUDIO_CAPTURE_INIT_FAILED",
                        message = "Could not start microphone in 16kHz PCM mode."
                    )
                val typedErr = if (micErr is TypedAudioException) micErr else TypedAudioException(
                    isPlayback = false,
                    errorCode = "AUDIO_CAPTURE_INIT_FAILED",
                    message = micErr.message ?: "Could not start microphone in 16kHz PCM mode.",
                    cause = micErr
                )
                val central = MeebaErrorReporter.report(
                    typedErr,
                    ErrorOriginContext("LiveRoleConversationEngine", "startMicrophoneCapture", sessionPhase = _state.value.phase.name, modelId = _state.value.modelUsed)
                )
                stopSessionInternal(
                    targetPhase = LiveConnectionPhase.ERROR,
                    errorMsg = central.childMessage,
                    failureCategory = LiveFailureCategory.AUDIO_CAPTURE,
                    diagnosticCode = "AUDIO_CAPTURE_INIT_FAILED",
                    diagnostic = central
                )
                return Result.failure(micErr)
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            stopSessionInternal(LiveConnectionPhase.IDLE)
            throw e
        } catch (e: Exception) {
            val diag = classifyLiveFailure(
                e = e,
                operation = currentOperation,
                sessionPhase = currentPhase
            )
            diag.diagnostic?.let { MeebaErrorReporter.record(it) }
            stopSessionInternal(
                targetPhase = LiveConnectionPhase.ERROR,
                errorMsg = diag.diagnostic?.childMessage ?: diag.userMessage,
                failureCategory = diag.category,
                diagnosticCode = diag.code,
                diagnostic = diag.diagnostic
            )
            Result.failure(e)
        }
    }

    fun toggleMicMute(): Boolean {
        val next = !_state.value.isMicMuted
        audioTransport.setMuted(next)
        _state.value = _state.value.copy(
            isMicMuted = next,
            micLevel = if (next) 0f else _state.value.micLevel
        )
        return next
    }

    fun interruptAiAndListen() {
        audioTransport.interruptPlayback()
        flushAiPartialLine()
        if (_state.value.phase == LiveConnectionPhase.AI_SPEAKING) {
            _state.value = _state.value.copy(phase = LiveConnectionPhase.LISTENING)
        }
    }

    fun finishSession(): LiveConversationUiState {
        flushChildPartialLine()
        flushAiPartialLine()
        val snapshot = _state.value.copy(phase = LiveConnectionPhase.ENDED, micLevel = 0f)
        stopSessionInternal(targetPhase = LiveConnectionPhase.ENDED)
        _state.value = snapshot
        return snapshot
    }

    fun onConsentRevoked() {
        val wasActive = _state.value.isActive
        audioTransport.stopAll()
        val consentDiag = if (wasActive) {
            MeebaErrorReporter.report(
                TypedLifecycleOrConsentException(
                    isConsentRevocation = true,
                    errorCode = "CONSENT_REVOKED",
                    message = "Parent AI consent was revoked while Live AI session was active."
                ),
                ErrorOriginContext("LiveRoleConversationEngine", "onConsentRevoked", sessionPhase = _state.value.phase.name, modelId = _state.value.modelUsed),
                logAsWarningOnly = true
            )
        } else null
        stopSessionInternal(
            targetPhase = if (wasActive) LiveConnectionPhase.PAUSED else LiveConnectionPhase.IDLE,
            errorMsg = if (wasActive) {
                "Live AI conversation stopped immediately because parent AI consent was turned off."
            } else {
                null
            },
            failureCategory = if (wasActive) LiveFailureCategory.CONSENT_SHUTDOWN else null,
            diagnosticCode = if (wasActive) "CONSENT_REVOKED" else null,
            diagnostic = consentDiag
        )
    }

    fun onLifecycleStop() {
        if (_state.value.isActive) {
            audioTransport.stopAll()
            val lifecycleDiag = MeebaErrorReporter.report(
                TypedLifecycleOrConsentException(
                    isConsentRevocation = false,
                    errorCode = "LIFECYCLE_ON_STOP",
                    message = "Live AI session paused cleanly on ON_STOP."
                ),
                ErrorOriginContext("LiveRoleConversationEngine", "onLifecycleStop", sessionPhase = _state.value.phase.name, modelId = _state.value.modelUsed),
                logAsWarningOnly = true
            )
            stopSessionInternal(
                targetPhase = LiveConnectionPhase.PAUSED,
                errorMsg = lifecycleDiag.childMessage,
                failureCategory = LiveFailureCategory.LIFECYCLE_SHUTDOWN,
                diagnosticCode = "LIFECYCLE_ON_STOP",
                diagnostic = lifecycleDiag
            )
        }
    }

    /**
     * Clean shutdown for intentional user-initiated switches from Live voice to Turn-Based / Text mode.
     * Clears stale diagnostics without emitting a spurious LIFECYCLE_ON_STOP warning.
     */
    fun stopForModeSwitch() {
        audioTransport.stopAll()
        stopSessionInternal(targetPhase = LiveConnectionPhase.IDLE)
    }

    fun reset() {
        stopSessionInternal(targetPhase = LiveConnectionPhase.IDLE)
        childTurnBuffer.clear()
        aiTurnBuffer.clear()
        _state.value = LiveConversationUiState()
    }

    private fun startMicrophoneCapture(transport: LiveModelSessionTransport): Result<Unit> {
        fun handleAudioRuntimeFailure(typed: TypedAudioException) {
            val central = MeebaErrorReporter.report(
                typed,
                ErrorOriginContext("LiveAudioDuplexController", if (typed.isPlayback) "audioPlayback" else "audioCapture", sessionPhase = _state.value.phase.name, modelId = _state.value.modelUsed)
            )
            val cat = if (typed.isPlayback) LiveFailureCategory.AUDIO_PLAYBACK else LiveFailureCategory.AUDIO_CAPTURE
            stopSessionInternal(
                targetPhase = LiveConnectionPhase.ERROR,
                errorMsg = central.childMessage,
                failureCategory = cat,
                diagnosticCode = typed.errorCode,
                diagnostic = central
            )
        }

        return audioTransport.startCaptureWithTypedFailure(
            onAudioChunk = { pcmBytes ->
                if (consentProvider?.invoke() != true) {
                    onConsentRevoked()
                    return@startCaptureWithTypedFailure
                }
                if (activeTransport !== transport || !_state.value.isActive) return@startCaptureWithTypedFailure
                try {
                    transport.sendAudioPcm16k(pcmBytes)
                    consecutiveSendFailures = 0
                } catch (c: CancellationException) {
                    throw c
                } catch (err: Exception) {
                    consecutiveSendFailures++
                    val diag = classifyLiveFailure(err)
                    val isFatalSend = err is IOException ||
                        diag.category != LiveFailureCategory.UNKNOWN ||
                        consecutiveSendFailures >= 3
                    if (isFatalSend && activeTransport === transport && _state.value.isActive) {
                        diag.diagnostic?.let { MeebaErrorReporter.record(it) }
                        stopSessionInternal(
                            targetPhase = LiveConnectionPhase.ERROR,
                            errorMsg = diag.diagnostic?.childMessage ?: diag.userMessage,
                            failureCategory = diag.category,
                            diagnosticCode = "PCM_SEND_${diag.code}",
                            diagnostic = diag.diagnostic
                        )
                    }
                }
            },
            onMicLevel = { level ->
                val cur = _state.value
                if (cur.isActive && cur.micLevel != level) {
                    _state.value = cur.copy(micLevel = level)
                }
            },
            onError = { errMsg ->
                val isPlaybackError = errMsg.contains("speaker", ignoreCase = true) ||
                    errMsg.contains("playback", ignoreCase = true)
                val typed = TypedAudioException(
                    isPlayback = isPlaybackError,
                    errorCode = if (isPlaybackError) "AUDIO_PLAYBACK_RUNTIME_ERROR" else "AUDIO_CAPTURE_RUNTIME_ERROR",
                    message = errMsg
                )
                handleAudioRuntimeFailure(typed)
            },
            onTypedFailure = ::handleAudioRuntimeFailure
        )
    }

    private fun startReceivingLoop(
        transport: LiveModelSessionTransport,
        request: LiveSessionStartRequest
    ) {
        receiveJob?.cancel()
        receiveJob = parentScope.launch {
            try {
                transport.collectServerMessages(
                    onAudioPcm24k = { pcmBytes ->
                        if (consentProvider?.invoke() != true) {
                            onConsentRevoked()
                            return@collectServerMessages
                        }
                        if (_state.value.phase == LiveConnectionPhase.SAFETY_PAUSE) return@collectServerMessages
                        audioTransport.enqueuePlaybackPcm(pcmBytes)
                        if (_state.value.phase != LiveConnectionPhase.AI_SPEAKING) {
                            _state.value = _state.value.copy(phase = LiveConnectionPhase.AI_SPEAKING)
                        }
                    },
                    onInputTranscription = { delta ->
                        handleChildTranscriptionDelta(delta, request)
                    },
                    onOutputTranscription = { delta ->
                        handleAiTranscriptionDelta(delta, request)
                    },
                    onInterrupted = {
                        audioTransport.interruptPlayback()
                        flushAiPartialLine()
                        val cur = _state.value
                        if (cur.isActive && cur.phase != LiveConnectionPhase.PAUSED) {
                            _state.value = cur.copy(phase = LiveConnectionPhase.LISTENING)
                        }
                    },
                    onTurnComplete = {
                        flushChildPartialLine()
                        flushAiPartialLine()
                        val cur = _state.value
                        if (cur.isActive && cur.phase != LiveConnectionPhase.PAUSED) {
                            _state.value = cur.copy(phase = LiveConnectionPhase.LISTENING)
                        }
                    },
                    onGoAway = { secondsLeft ->
                        val msg = if (secondsLeft != null && secondsLeft > 0) {
                            "Live session wrapping up in ~${secondsLeft}s."
                        } else {
                            "Live session reaching time limit — wrap up cleanly."
                        }
                        _state.value = _state.value.copy(goAwayWarning = msg)
                    },
                    onVoiceActivity = { activity ->
                        if (consentProvider?.invoke() != true) {
                            onConsentRevoked()
                            return@collectServerMessages
                        }
                        val cur = _state.value
                        if (!cur.isActive ||
                            cur.phase == LiveConnectionPhase.SAFETY_PAUSE ||
                            cur.phase == LiveConnectionPhase.PAUSED
                        ) {
                            return@collectServerMessages
                        }
                        when (activity) {
                            LiveVoiceActivityType.ACTIVITY_START -> {
                                if (cur.phase == LiveConnectionPhase.AI_SPEAKING) {
                                    audioTransport.interruptPlayback()
                                    flushAiPartialLine()
                                }
                                if (_state.value.phase != LiveConnectionPhase.LISTENING) {
                                    _state.value = _state.value.copy(phase = LiveConnectionPhase.LISTENING)
                                }
                            }
                            LiveVoiceActivityType.ACTIVITY_END,
                            LiveVoiceActivityType.UNKNOWN -> {
                                // Keep the Live session active; transcription/turnComplete arrive separately.
                            }
                        }
                    }
                )
                if (activeTransport === transport && _state.value.isActive) {
                    val abruptErr = IllegalStateException("STREAM_CLOSED_UNEXPECTEDLY: Live server receive flow completed abruptly.")
                    val central = MeebaErrorReporter.report(
                        abruptErr,
                        ErrorOriginContext("LiveRoleConversationEngine", "receiveLoop", sessionPhase = _state.value.phase.name, modelId = _state.value.modelUsed)
                    )
                    stopSessionInternal(
                        targetPhase = LiveConnectionPhase.ERROR,
                        errorMsg = central.childMessage,
                        failureCategory = LiveFailureCategory.NETWORK_INTERRUPTION,
                        diagnosticCode = "STREAM_CLOSED_UNEXPECTEDLY",
                        diagnostic = central
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_state.value.isActive) {
                    val diag = classifyLiveFailure(
                        e = e,
                        operation = "receiveLoop",
                        sessionPhase = _state.value.phase.name
                    )
                    diag.diagnostic?.let { MeebaErrorReporter.record(it) }
                    stopSessionInternal(
                        targetPhase = LiveConnectionPhase.ERROR,
                        errorMsg = diag.diagnostic?.childMessage ?: diag.userMessage,
                        failureCategory = diag.category,
                        diagnosticCode = diag.code,
                        diagnostic = diag.diagnostic
                    )
                }
            }
        }
    }

    private suspend fun handleChildTranscriptionDelta(
        delta: String,
        request: LiveSessionStartRequest
    ) {
        if (delta.isBlank()) return
        childTurnBuffer.append(delta)
        val rolling = childTurnBuffer.toString().trim()
        val outcome = LiveTranscriptSafetyEvaluator.evaluateChildTranscript(
            text = rolling,
            ageBand = request.ageBand,
            learnerId = request.learnerId
        )
        if (!outcome.safeToContinue) {
            triggerSafetyTermination(request, outcome.decision)
            return
        }
        val clean = if (outcome.wasRedacted) outcome.sanitizedText else rolling
        if (outcome.wasRedacted) {
            childTurnBuffer.clear()
            childTurnBuffer.append(clean)
        }
        _state.value = _state.value.copy(
            partialChildTranscript = clean,
            privacyRedacted = _state.value.privacyRedacted || outcome.wasRedacted
        )
    }

    private suspend fun handleAiTranscriptionDelta(
        delta: String,
        request: LiveSessionStartRequest
    ) {
        if (delta.isBlank()) return
        aiTurnBuffer.append(delta)
        val rolling = aiTurnBuffer.toString().trim()
        val outcome = LiveTranscriptSafetyEvaluator.evaluateAiTranscript(
            text = rolling,
            ageBand = request.ageBand,
            learnerId = request.learnerId
        )
        if (!outcome.safeToContinue) {
            triggerSafetyTermination(request, outcome.decision)
            return
        }
        val clean = if (outcome.wasRedacted) outcome.sanitizedText else rolling
        _state.value = _state.value.copy(
            partialAiTranscript = clean,
            privacyRedacted = _state.value.privacyRedacted || outcome.wasRedacted
        )
    }

    private suspend fun triggerSafetyTermination(
        request: LiveSessionStartRequest,
        decision: SafetyDecision?
    ) {
        audioTransport.stopAll()
        if (decision != null) {
            runCatching { activeSafetyHandler?.invoke(decision) }
        }
        val msg = decision?.childFacingMessage?.takeIf { it.isNotBlank() }
            ?: SpeakingCoachConstants.SAFETY_SUPPORT_MESSAGE
        enterSafetyPause(request, msg)
    }

    private fun enterSafetyPause(request: LiveSessionStartRequest, message: String) {
        stopSessionInternal(targetPhase = LiveConnectionPhase.SAFETY_PAUSE)
        _state.value = _state.value.copy(
            roleId = request.roleId,
            phase = LiveConnectionPhase.SAFETY_PAUSE,
            topic = request.topic,
            language = request.preferredLanguage,
            micLevel = 0f,
            partialChildTranscript = "",
            partialAiTranscript = "",
            safetyMessage = message
        )
    }

    private fun flushChildPartialLine() {
        val text = childTurnBuffer.toString().trim()
        childTurnBuffer.clear()
        if (text.isNotBlank()) {
            val redacted = ChildSafetyGuard.redactSensitiveInfo(text)
            val wasRedacted = redacted != text
            _state.value = _state.value.copy(
                partialChildTranscript = "",
                transcriptLines = (_state.value.transcriptLines + LiveTranscriptLine(
                    speaker = LiveTranscriptSpeaker.CHILD,
                    text = redacted,
                    wasRedacted = wasRedacted
                )).takeLast(40),
                childTurnCount = _state.value.childTurnCount + 1,
                privacyRedacted = _state.value.privacyRedacted || wasRedacted
            )
        } else {
            _state.value = _state.value.copy(partialChildTranscript = "")
        }
    }

    private fun flushAiPartialLine() {
        val text = aiTurnBuffer.toString().trim()
        aiTurnBuffer.clear()
        if (text.isNotBlank()) {
            _state.value = _state.value.copy(
                partialAiTranscript = "",
                transcriptLines = (_state.value.transcriptLines + LiveTranscriptLine(
                    speaker = LiveTranscriptSpeaker.AI_ROLE,
                    text = text
                )).takeLast(40)
            )
        } else {
            _state.value = _state.value.copy(partialAiTranscript = "")
        }
    }

    private fun startDurationTimer() {
        timerJob?.cancel()
        val effectiveLimitMs = if (maxSessionDurationMs == LiveConversationFeatureGate.MAX_SESSION_DURATION_MS) {
            LiveConversationFeatureGate.effectiveMaxSessionDurationMs()
        } else {
            maxSessionDurationMs.coerceIn(
                com.example.config.RemoteAppConfigConstants.MIN_LIVE_SESSION_SECONDS * 1000L,
                com.example.config.RemoteAppConfigConstants.MAX_LIVE_SESSION_SECONDS * 1000L
            )
        }
        timerJob = parentScope.launch {
            val startMs = System.currentTimeMillis()
            while (isActive && _state.value.isActive) {
                delay(1_000L)
                val elapsedMs = System.currentTimeMillis() - startMs
                _state.value = _state.value.copy(elapsedSeconds = (elapsedMs / 1000L).toInt())
                if (elapsedMs >= effectiveLimitMs) {
                    val mins = (effectiveLimitMs / 60_000L).coerceAtLeast(1L)
                    _state.value = _state.value.copy(
                        goAwayWarning = "Session reached the ${mins}-minute safety time limit. Wrap up cleanly!"
                    )
                    finishSession()
                    break
                }
            }
        }
    }

    private fun stopSessionInternal(
        targetPhase: LiveConnectionPhase,
        errorMsg: String? = null,
        failureCategory: LiveFailureCategory? = null,
        diagnosticCode: String? = null,
        diagnostic: MeebaErrorDiagnostic? = null
    ) {
        runCatching { audioTransport.stopAll() }
            .onFailure { cleanupErr ->
                Log.w(TAG, "Secondary audioTransport.stopAll() error ignored to preserve root cause: ${cleanupErr.javaClass.simpleName}")
            }
        receiveJob?.cancel()
        receiveJob = null
        timerJob?.cancel()
        timerJob = null
        val transport = activeTransport
        activeTransport = null
        consecutiveSendFailures = 0
        if (transport != null) {
            parentScope.launch {
                runCatching { transport.close() }
                    .onFailure { closeErr ->
                        Log.w(TAG, "Secondary transport.close() error ignored to preserve root cause: ${closeErr.javaClass.simpleName}")
                    }
            }
        }
        val cur = _state.value
        val clearStaleError = targetPhase == LiveConnectionPhase.IDLE ||
            targetPhase == LiveConnectionPhase.ENDED ||
            targetPhase == LiveConnectionPhase.SAFETY_PAUSE
        _state.value = cur.copy(
            phase = targetPhase,
            micLevel = 0f,
            isMicMuted = false,
            errorMessage = when {
                errorMsg != null -> errorMsg
                clearStaleError -> null
                else -> cur.errorMessage
            },
            failureCategory = when {
                failureCategory != null -> failureCategory
                clearStaleError -> null
                else -> cur.failureCategory
            },
            diagnosticCode = when {
                diagnosticCode != null -> diagnosticCode
                clearStaleError -> null
                else -> cur.diagnosticCode
            },
            diagnostic = when {
                diagnostic != null -> diagnostic
                clearStaleError -> null
                else -> cur.diagnostic
            }
        )
    }

    private fun voiceNameForRole(roleId: AIRoleId): String {
        val defaultVoice = when (roleId) {
            AIRoleId.COACH -> "Kore"
            AIRoleId.PAPA_LISTENER -> "Charon"
            AIRoleId.MUMMY_QUESTIONER -> "Aoede"
            AIRoleId.FRIEND -> "Puck"
            AIRoleId.TEACHER -> "Kore"
            AIRoleId.INTERVIEWER -> "Fenrir"
            AIRoleId.AUDIENCE -> "Aoede"
            AIRoleId.DEBATE_PARTNER -> "Charon"
            AIRoleId.STORYTELLING_COACH -> "Aoede"
        }
        return com.example.config.RemoteAppConfigPolicy.resolveVoiceName(
            roleConfig = com.example.config.RemoteAppConfigStore.roleConfig(roleId),
            fallbackVoice = defaultVoice
        )
    }

    internal fun classifyLiveFailure(
        e: Throwable,
        operation: String = "liveSession",
        sessionPhase: String = _state.value.phase.name
    ): LiveDiagnosticInfo {
        val central = MeebaErrorClassifier.classify(
            throwable = e,
            origin = ErrorOriginContext(
                component = "LiveRoleConversationEngine",
                operation = operation,
                sessionPhase = sessionPhase,
                modelId = _state.value.modelUsed
            )
        )
        val legacyCategory = when (central.category) {
            MeebaErrorCategory.BILLING_EXHAUSTED -> LiveFailureCategory.BILLING_EXHAUSTED
            MeebaErrorCategory.BILLING_DISABLED -> LiveFailureCategory.BILLING_DISABLED
            MeebaErrorCategory.APP_CHECK,
            MeebaErrorCategory.AUTHENTICATION -> LiveFailureCategory.APP_CHECK_OR_AUTH
            MeebaErrorCategory.MODEL_OR_CONFIGURATION -> LiveFailureCategory.MODEL_OR_CONFIG
            MeebaErrorCategory.QUOTA_OR_RATE_LIMIT -> LiveFailureCategory.QUOTA_OR_RATE_LIMIT
            MeebaErrorCategory.LIVE_SESSION -> LiveFailureCategory.CONNECTION_ESTABLISHMENT
            MeebaErrorCategory.NETWORK_DNS,
            MeebaErrorCategory.NETWORK_TIMEOUT,
            MeebaErrorCategory.NETWORK_INTERRUPTION,
            MeebaErrorCategory.PROVIDER_INTERNAL -> LiveFailureCategory.NETWORK_INTERRUPTION
            MeebaErrorCategory.AUDIO_CAPTURE -> LiveFailureCategory.AUDIO_CAPTURE
            MeebaErrorCategory.AUDIO_PLAYBACK -> LiveFailureCategory.AUDIO_PLAYBACK
            MeebaErrorCategory.CONSENT_SHUTDOWN -> LiveFailureCategory.CONSENT_SHUTDOWN
            MeebaErrorCategory.LIFECYCLE_SHUTDOWN -> LiveFailureCategory.LIFECYCLE_SHUTDOWN
            else -> LiveFailureCategory.UNKNOWN
        }
        val legacyUserMessage = when (central.category) {
            MeebaErrorCategory.APP_CHECK,
            MeebaErrorCategory.AUTHENTICATION ->
                "Live AI voice verification failed (App Check / access). Please use Text / Turn mode below."
            MeebaErrorCategory.MODEL_OR_CONFIGURATION ->
                "Live AI voice model configuration wasn't accepted by the server. Please use Text / Turn mode below."
            MeebaErrorCategory.QUOTA_OR_RATE_LIMIT ->
                "Live AI voice is busy right now. Please try again in a moment or use Text / Turn mode."
            MeebaErrorCategory.LIVE_SESSION ->
                "Could not open a Live AI voice connection right now. Please check your internet or use Text / Turn mode below."
            else -> central.childMessage
        }
        return LiveDiagnosticInfo(
            category = legacyCategory,
            code = central.code,
            userMessage = legacyUserMessage,
            diagnostic = central
        )
    }

    internal fun sanitizeDiagnosticHint(raw: String): String =
        DiagnosticSanitizer.sanitize(raw, maxLength = 120)
}
