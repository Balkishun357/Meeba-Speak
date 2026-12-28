package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AIRoleConversationEngine
import com.example.ai.AudioTranscriptionEngine
import com.example.ai.ChildSafetyGuardEngine
import com.example.ai.DailyMissionDesignerEngine
import com.example.ai.LearnerIntelligenceEngine
import com.example.ai.LiveConnectionPhase
import com.example.ai.LiveConversationFeatureGate
import com.example.ai.LiveConversationUiState
import com.example.ai.LiveRoleConversationEngine
import com.example.ai.LiveSessionStartRequest
import com.example.ai.LiveTranscriptSpeaker
import com.example.ai.ProgressIntelligenceEngine
import com.example.ai.SpeechEvaluationEngine
import com.example.ai.SpeakingCoachEngine
import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import com.example.data.AIRoleSessionManager
import com.example.data.AudioFeaturesInput
import com.example.data.ChildFeedbackMapper
import com.example.data.ChildFriendlyFeedback
import com.example.data.CurriculumStageConfig
import com.example.data.RoleFeedbackSummary
import com.example.data.RoleSessionPhase
import com.example.data.RoleSessionSnapshot
import com.example.data.RoleTurnOutput
import com.example.data.RoleTurnRequest
import com.example.data.SkillDomainId
import com.example.data.VoiceTransportMode
import com.example.data.ChildMissionPlan
import com.example.data.CoachSession
import com.example.data.CoachStage
import com.example.data.CoachTurnOutput
import com.example.data.CoachTurnRequest
import com.example.data.SpeechEvaluationConstants
import java.io.File
import com.example.data.DailyMission
import com.example.data.DailyMissionRequest
import com.example.data.EvidenceEntry
import com.example.data.EvidenceSourceType
import com.example.data.IntelligenceReport
import com.example.data.LearnerProfile
import com.example.data.MeebaRepository
import com.example.data.ProgressHistoryInput
import com.example.data.ProgressReport
import com.example.data.AiOutputSafetyGate
import com.example.data.ChildSafetyGuard
import com.example.data.ConsentAction
import com.example.data.ConsentJobCoordinator
import com.example.data.GuardianConsentPolicy
import com.example.data.GuardianPreferences
import com.example.data.SafetyAuditLog
import com.example.data.SafetyCheckRequest
import com.example.data.SafetyDecision
import com.example.data.SafetyEventCoordinator
import com.example.data.SafetyReviewStatus
import com.example.data.SpeakingEvaluationStatus
import com.example.data.SpeakingFeedbackValidator
import com.example.data.SpeechEvaluation
import com.example.data.SpeechEvaluationRequest
import com.example.data.StructuredSpeakingFeedback
import com.example.diagnostics.AppCheckStatusHolder
import com.example.diagnostics.ErrorOriginContext
import com.example.diagnostics.MeebaDiagnosticException
import com.example.diagnostics.MeebaErrorClassifier
import com.example.diagnostics.MeebaErrorDiagnostic
import com.example.diagnostics.MeebaErrorReporter
import com.example.diagnostics.TypedLifecycleOrConsentException
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface EngineRunState {
    data object Idle : EngineRunState
    data class Running(val statusMessage: String) : EngineRunState
    data class Completed(val report: IntelligenceReport) : EngineRunState
    data class Failed(val message: String) : EngineRunState
}

sealed interface MissionGenState {
    data object Idle : MissionGenState
    data class Running(val statusMessage: String) : MissionGenState
    data class Completed(val mission: DailyMission) : MissionGenState
    data class Failed(val message: String) : MissionGenState
}

sealed interface EvalRunState {
    data object Idle : EvalRunState
    data class Running(val statusMessage: String) : EvalRunState
    data class Completed(val evaluation: SpeechEvaluation) : EvalRunState
    data class Failed(val message: String) : EvalRunState
}

sealed interface ProgressRunState {
    data object Idle : ProgressRunState
    data class Running(val statusMessage: String) : ProgressRunState
    data class Completed(val report: ProgressReport) : ProgressRunState
    data class Failed(val message: String) : ProgressRunState
}

data class CoachSessionUiState(
    val stage: CoachStage = CoachStage.READY,
    val topic: String = "",
    val language: String = "Bilingual Hindi-English",
    val missionContext: String = "",
    val firstQuestion: String = "",
    val firstResponse: String = "",
    val followUpQuestion: String = "",
    val currentTurn: CoachTurnOutput? = null,
    val privacyRedacted: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

data class SafetyCheckUiState(
    val isLoading: Boolean = false,
    val decision: SafetyDecision? = null,
    val errorMessage: String? = null
)

enum class StudioProcessingPhase {
    TRANSCRIBING,
    EVALUATING
}

sealed interface StudioFlowState {
    data object Idle : StudioFlowState
    data class Processing(
        val phase: StudioProcessingPhase,
        val statusMessage: String
    ) : StudioFlowState
    data class ReviewTranscript(
        val transcript: String,
        val audioFeatures: AudioFeaturesInput,
        val modelNote: String = ""
    ) : StudioFlowState
    data class Evaluated(
        val feedback: StructuredSpeakingFeedback,
        val savedEvaluation: SpeechEvaluation?
    ) : StudioFlowState
    data class InsufficientEvidence(
        val feedback: StructuredSpeakingFeedback,
        val audioFeatures: AudioFeaturesInput
    ) : StudioFlowState
    data class TranscriptionFailed(
        val message: String,
        val audioFeatures: AudioFeaturesInput
    ) : StudioFlowState
    data class EvaluationFailed(
        val message: String,
        val transcript: String,
        val audioFeatures: AudioFeaturesInput
    ) : StudioFlowState
    data class ConsentPaused(
        val message: String,
        val audioFeatures: AudioFeaturesInput
    ) : StudioFlowState
}

@OptIn(ExperimentalCoroutinesApi::class)
class MeebaViewModel(
    private val repository: MeebaRepository,
    private val engine: LearnerIntelligenceEngine,
    private val missionEngine: DailyMissionDesignerEngine,
    private val evalEngine: SpeechEvaluationEngine,
    private val coachEngine: SpeakingCoachEngine,
    private val progressEngine: ProgressIntelligenceEngine,
    private val safetyEngine: ChildSafetyGuardEngine,
    private val currentUserId: String,
    private val safetyCoordinator: SafetyEventCoordinator = SafetyEventCoordinator(),
    private val transcriptionEngine: AudioTranscriptionEngine = AudioTranscriptionEngine(),
    private val roleEngine: AIRoleConversationEngine = AIRoleConversationEngine(),
    private val liveRoleEngine: LiveRoleConversationEngine = LiveRoleConversationEngine()
) : ViewModel() {

    private val _selectedLearnerId = MutableStateFlow<String?>(null)
    val selectedLearnerId: StateFlow<String?> = _selectedLearnerId.asStateFlow()

    private val _studioFlowState = MutableStateFlow<StudioFlowState>(StudioFlowState.Idle)
    val studioFlowState: StateFlow<StudioFlowState> = _studioFlowState.asStateFlow()
    private var studioJob: Job? = null

    private val _engineState = MutableStateFlow<EngineRunState>(EngineRunState.Idle)
    val engineState: StateFlow<EngineRunState> = _engineState.asStateFlow()

    private val _missionGenState = MutableStateFlow<MissionGenState>(MissionGenState.Idle)
    val missionGenState: StateFlow<MissionGenState> = _missionGenState.asStateFlow()

    private val _evalRunState = MutableStateFlow<EvalRunState>(EvalRunState.Idle)
    val evalRunState: StateFlow<EvalRunState> = _evalRunState.asStateFlow()

    private val _coachSessionState = MutableStateFlow(CoachSessionUiState())
    val coachSessionState: StateFlow<CoachSessionUiState> = _coachSessionState.asStateFlow()

    private val _roleSessionState = MutableStateFlow<RoleSessionSnapshot?>(null)
    val roleSessionState: StateFlow<RoleSessionSnapshot?> = _roleSessionState.asStateFlow()
    private val roleReplyHistory = mutableListOf<String>()

    val liveSessionState: StateFlow<LiveConversationUiState> = liveRoleEngine.state

    private val _progressRunState = MutableStateFlow<ProgressRunState>(ProgressRunState.Idle)
    val progressRunState: StateFlow<ProgressRunState> = _progressRunState.asStateFlow()

    val recentDiagnostics: StateFlow<List<MeebaErrorDiagnostic>> = MeebaErrorReporter.recentDiagnostics
    val latestDiagnostic: StateFlow<MeebaErrorDiagnostic?> = MeebaErrorReporter.latestDiagnostic
    val appCheckStatus: StateFlow<String> = AppCheckStatusHolder.lastStatus

    private val _safetyCheckState = MutableStateFlow(SafetyCheckUiState())
    val safetyCheckState: StateFlow<SafetyCheckUiState> = _safetyCheckState.asStateFlow()

    val safetyAuditLogsState: StateFlow<UiState<List<SafetyAuditLog>>> =
        repository.observeSafetyAuditLogs(currentUserId)
            .map<List<SafetyAuditLog>, UiState<List<SafetyAuditLog>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                emit(UiState.Error(parentFacingFailure(rootError, "MeebaViewModel", "observeSafetyAuditLogs", reportIfUnwrapped = false)))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    private val _guardianPreferencesError = MutableStateFlow<String?>(null)
    val guardianPreferencesError: StateFlow<String?> = _guardianPreferencesError.asStateFlow()

    val guardianPreferencesState: StateFlow<GuardianPreferences> =
        repository.observeGuardianPreferencesChecked(currentUserId)
            .map { result ->
                result.onSuccess {
                    _guardianPreferencesError.value = null
                }.onFailure { err ->
                    _guardianPreferencesError.value =
                        parentFacingFailure(err, "MeebaViewModel", "observeGuardianPreferences", reportIfUnwrapped = false)
                }
                result.getOrDefault(GuardianPreferences(userId = currentUserId))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = GuardianPreferences(userId = currentUserId)
            )

    private val consentCoordinator = ConsentJobCoordinator(::isAiConsentGranted)

    private fun isAiConsentGranted(): Boolean =
        GuardianConsentPolicy.isAiProcessingAllowed(guardianPreferencesState.value)

    private fun cancelActiveAiJobsAndResetPausedUi() {
        val hadRunningWork = consentCoordinator.activeJobCount > 0 ||
            studioJob?.isActive == true ||
            _coachSessionState.value.isLoading ||
            _roleSessionState.value?.isLoading == true
        consentCoordinator.cancelAll()
        studioJob?.cancel()
        studioJob = null
        if (hadRunningWork) {
            MeebaErrorReporter.report(
                TypedLifecycleOrConsentException(
                    isConsentRevocation = true,
                    errorCode = "CONSENT_REVOKED_MID_OPERATION",
                    message = "AI operation cancelled because parental consent was revoked."
                ),
                ErrorOriginContext(component = "ConsentCoordinator", operation = "cancelActiveAiJobs"),
                logAsWarningOnly = true
            )
        }
        if (_studioFlowState.value is StudioFlowState.Processing) {
            _studioFlowState.value = StudioFlowState.ConsentPaused(consentPausedMessage, AudioFeaturesInput(available = false))
        }
        if (_engineState.value is EngineRunState.Running) {
            _engineState.value = EngineRunState.Failed(consentPausedMessage)
        }
        if (_missionGenState.value is MissionGenState.Running) {
            _missionGenState.value = MissionGenState.Failed(consentPausedMessage)
        }
        if (_evalRunState.value is EvalRunState.Running) {
            _evalRunState.value = EvalRunState.Failed(consentPausedMessage)
        }
        if (_progressRunState.value is ProgressRunState.Running) {
            _progressRunState.value = ProgressRunState.Failed(consentPausedMessage)
        }
        if (_coachSessionState.value.isLoading) {
            _coachSessionState.value = _coachSessionState.value.copy(isLoading = false, errorMessage = consentPausedMessage)
        }
        val currentRole = _roleSessionState.value
        if (currentRole != null && currentRole.isLoading) {
            _roleSessionState.value = currentRole.copy(isLoading = false, errorMessage = consentPausedMessage)
        }
        liveRoleEngine.onConsentRevoked()
        if (_safetyCheckState.value.isLoading) {
            _safetyCheckState.value = SafetyCheckUiState(isLoading = false, errorMessage = consentPausedMessage)
        }
    }

    init {
        // React immediately if consent is revoked remotely (e.g., from another signed-in device).
        var previouslyGranted = false
        viewModelScope.launch {
            guardianPreferencesState.collect { prefs ->
                val grantedNow = GuardianConsentPolicy.isAiProcessingAllowed(prefs)
                if (previouslyGranted && !grantedNow) {
                    cancelActiveAiJobsAndResetPausedUi()
                }
                previouslyGranted = grantedNow
            }
        }
        // Mirror live safety escalation into active Coach/Role screens & persist safety session notice.
        viewModelScope.launch {
            liveRoleEngine.state.collect { live ->
                if (live.phase == LiveConnectionPhase.SAFETY_PAUSE) {
                    if (live.roleId == AIRoleId.COACH && _coachSessionState.value.topic.isNotBlank()) {
                        _coachSessionState.value = _coachSessionState.value.copy(
                            stage = CoachStage.SAFETY_PAUSE,
                            isLoading = false,
                            privacyRedacted = _coachSessionState.value.privacyRedacted || live.privacyRedacted
                        )
                    }
                    val curRole = _roleSessionState.value
                    if (curRole != null && curRole.roleId == live.roleId && curRole.phase != RoleSessionPhase.SAFETY_PAUSE) {
                        _roleSessionState.value = curRole.copy(
                            phase = RoleSessionPhase.SAFETY_PAUSE,
                            isLoading = false,
                            privacyRedacted = curRole.privacyRedacted || live.privacyRedacted
                        )
                    }
                }
            }
        }
    }

    private val consentPausedMessage =
        "AI processing is paused because explicit parent consent is turned off. A parent can review and enable consent in Parent Hub > Child Safety Guard."

    private val _prefillMissionForEval = MutableStateFlow<DailyMission?>(null)
    val prefillMissionForEval: StateFlow<DailyMission?> = _prefillMissionForEval.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    val learnersState: StateFlow<UiState<List<LearnerProfile>>> =
        repository.observeLearners(currentUserId)
            .map<List<LearnerProfile>, UiState<List<LearnerProfile>>> { list ->
                if (_selectedLearnerId.value == null && list.isNotEmpty()) {
                    _selectedLearnerId.value = list.first().id
                } else if (_selectedLearnerId.value != null && list.none { it.id == _selectedLearnerId.value }) {
                    _selectedLearnerId.value = list.firstOrNull()?.id
                }
                UiState.Success(list)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                emit(UiState.Error(parentFacingFailure(rootError, "MeebaViewModel", "observeLearners", reportIfUnwrapped = false)))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val activeEvidenceState: StateFlow<UiState<List<EvidenceEntry>>> =
        _selectedLearnerId.flatMapLatest { learnerId ->
            if (learnerId.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeEvidence(currentUserId, learnerId)
                    .map<List<EvidenceEntry>, UiState<List<EvidenceEntry>>> { UiState.Success(it) }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val rootError = firestoreError ?: error
                        emit(UiState.Error(parentFacingFailure(rootError, "MeebaViewModel", "observeEvidence", reportIfUnwrapped = false)))
                    }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val activeReportsState: StateFlow<UiState<List<IntelligenceReport>>> =
        _selectedLearnerId.flatMapLatest { learnerId ->
            if (learnerId.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeReports(currentUserId, learnerId)
                    .map<List<IntelligenceReport>, UiState<List<IntelligenceReport>>> { list ->
                        UiState.Success(list.map { sanitizeCachedReport(it) })
                    }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val rootError = firestoreError ?: error
                        emit(UiState.Error(parentFacingFailure(rootError, "MeebaViewModel", "observeReports", reportIfUnwrapped = false)))
                    }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val activeMissionsState: StateFlow<UiState<List<DailyMission>>> =
        _selectedLearnerId.flatMapLatest { learnerId ->
            if (learnerId.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeMissions(currentUserId, learnerId)
                    .map<List<DailyMission>, UiState<List<DailyMission>>> { list ->
                        UiState.Success(list.map { sanitizeCachedMission(it) })
                    }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val rootError = firestoreError ?: error
                        emit(UiState.Error(parentFacingFailure(rootError, "MeebaViewModel", "observeMissions", reportIfUnwrapped = false)))
                    }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val activeEvaluationsState: StateFlow<UiState<List<SpeechEvaluation>>> =
        _selectedLearnerId.flatMapLatest { learnerId ->
            if (learnerId.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeEvaluations(currentUserId, learnerId)
                    .map<List<SpeechEvaluation>, UiState<List<SpeechEvaluation>>> { list ->
                        UiState.Success(list.map { sanitizeCachedEvaluation(it) })
                    }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val rootError = firestoreError ?: error
                        emit(UiState.Error(parentFacingFailure(rootError, "MeebaViewModel", "observeEvaluations", reportIfUnwrapped = false)))
                    }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val activeCoachSessionsState: StateFlow<UiState<List<CoachSession>>> =
        _selectedLearnerId.flatMapLatest { learnerId ->
            if (learnerId.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeCoachSessions(currentUserId, learnerId)
                    .map<List<CoachSession>, UiState<List<CoachSession>>> { list ->
                        UiState.Success(list.map { sanitizeCachedCoachSession(it) })
                    }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val rootError = firestoreError ?: error
                        emit(UiState.Error(parentFacingFailure(rootError, "MeebaViewModel", "observeCoachSessions", reportIfUnwrapped = false)))
                    }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val activeProgressReportsState: StateFlow<UiState<List<ProgressReport>>> =
        _selectedLearnerId.flatMapLatest { learnerId ->
            if (learnerId.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeProgressReports(currentUserId, learnerId)
                    .map<List<ProgressReport>, UiState<List<ProgressReport>>> { list ->
                        UiState.Success(list.map { sanitizeCachedProgressReport(it) })
                    }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val rootError = firestoreError ?: error
                        emit(UiState.Error(parentFacingFailure(rootError, "MeebaViewModel", "observeProgressReports", reportIfUnwrapped = false)))
                    }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    fun selectLearner(learnerId: String) {
        _selectedLearnerId.value = learnerId
        _engineState.value = EngineRunState.Idle
        _missionGenState.value = MissionGenState.Idle
        _evalRunState.value = EvalRunState.Idle
        _progressRunState.value = ProgressRunState.Idle
    }

    fun setPrefillMissionForEval(mission: DailyMission?) {
        _prefillMissionForEval.value = mission
    }

    fun clearMessage() {
        _actionMessage.value = null
    }

    fun clearEngineState() {
        _engineState.value = EngineRunState.Idle
    }

    fun saveLearner(
        existingLearnerId: String?,
        displayName: String,
        ageBand: String,
        grade: String,
        preferredLanguage: String,
        bilingualBalanceNote: String,
        interests: List<String>,
        baselineSummary: String,
        baselineContexts: String,
        baselineListeningNote: String,
        baselineComfortNote: String,
        onSaved: (String) -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.saveLearnerProfile(
                existingLearnerId = existingLearnerId,
                displayName = displayName,
                ageBand = ageBand,
                grade = grade,
                preferredLanguage = preferredLanguage,
                bilingualBalanceNote = bilingualBalanceNote,
                interests = interests,
                baselineSummary = baselineSummary,
                baselineContexts = baselineContexts,
                baselineListeningNote = baselineListeningNote,
                baselineComfortNote = baselineComfortNote
            )
            _isSaving.value = false
            result.onSuccess { learnerId ->
                _selectedLearnerId.value = learnerId
                _actionMessage.value = if (existingLearnerId == null) {
                    "Learner profile saved."
                } else {
                    "Learner profile updated."
                }
                onSaved(learnerId)
            }.onFailure { err ->
                _actionMessage.value = parentFacingFailure(err, "MeebaViewModel", "saveLearner", reportIfUnwrapped = false)
            }
        }
    }

    fun deleteLearner(learnerId: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.deleteLearnerProfile(learnerId)
            _isSaving.value = false
            result.onSuccess {
                if (_selectedLearnerId.value == learnerId) {
                    _selectedLearnerId.value = null
                }
                _actionMessage.value = "Learner profile deleted."
                onDeleted()
            }.onFailure { err ->
                _actionMessage.value = parentFacingFailure(err, "MeebaViewModel", "deleteLearner", reportIfUnwrapped = false)
            }
        }
    }

    fun addEvidence(
        learnerId: String,
        sourceType: EvidenceSourceType,
        title: String,
        context: String,
        languageUsed: String,
        observedFact: String,
        parentNote: String,
        activityDateLabel: String,
        onSaved: () -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.addEvidenceEntry(
                learnerId = learnerId,
                sourceType = sourceType,
                title = title,
                context = context,
                languageUsed = languageUsed,
                observedFact = observedFact,
                parentNote = parentNote,
                activityDateLabel = activityDateLabel
            )
            _isSaving.value = false
            result.onSuccess {
                _actionMessage.value = "${sourceType.label} saved."
                onSaved()
            }.onFailure { err ->
                _actionMessage.value = parentFacingFailure(err, "MeebaViewModel", "addEvidence", reportIfUnwrapped = false)
            }
        }
    }

    fun deleteEvidence(learnerId: String, evidenceId: String, currentCount: Long) {
        viewModelScope.launch {
            val result = repository.deleteEvidenceEntry(learnerId, evidenceId, currentCount)
            result.onSuccess {
                _actionMessage.value = "Entry removed."
            }.onFailure { err ->
                _actionMessage.value = parentFacingFailure(err, "MeebaViewModel", "deleteEvidence", reportIfUnwrapped = false)
            }
        }
    }

    fun deleteReport(learnerId: String, reportId: String, currentCount: Long, onDeleted: () -> Unit) {
        viewModelScope.launch {
            val result = repository.deleteReport(learnerId, reportId, currentCount)
            result.onSuccess {
                _actionMessage.value = "Report removed."
                onDeleted()
            }.onFailure { err ->
                _actionMessage.value = parentFacingFailure(err, "MeebaViewModel", "deleteReport", reportIfUnwrapped = false)
            }
        }
    }

    fun runIntelligenceEngine(
        learner: LearnerProfile,
        evidence: List<EvidenceEntry>,
        previousReport: IntelligenceReport?,
        onReportReady: (IntelligenceReport) -> Unit
    ) {
        if (_engineState.value is EngineRunState.Running) return
        consentCoordinator.launchGuarded(
            scope = viewModelScope,
            onConsentBlocked = { _engineState.value = EngineRunState.Failed(consentPausedMessage) }
        ) { verifyConsentOrStop ->
            _engineState.value = EngineRunState.Running("Reviewing learner profile & own previous evidence…")
            val analysisResult = engine.analyzeLearner(
                learner = learner,
                evidence = evidence,
                previousReport = previousReport,
                onProgressText = { status ->
                    _engineState.value = EngineRunState.Running(status)
                },
                onSafetyEvent = ::recordSafetyEvent
            )
            if (!verifyConsentOrStop()) return@launchGuarded
            analysisResult.onSuccess { generated ->
                _engineState.value = EngineRunState.Running("Running guardrail checks & saving validated JSON…")
                val saveResult = repository.saveIntelligenceReport(
                    learnerId = learner.id,
                    generated = generated.validated,
                    ageBandUsed = learner.ageBand,
                    evidenceCountUsed = evidence.size,
                    previousReportId = previousReport?.id,
                    modelUsed = generated.modelUsed
                )
                saveResult.onSuccess { savedReport ->
                    _engineState.value = EngineRunState.Completed(savedReport)
                    onReportReady(savedReport)
                }.onFailure { saveErr ->
                    _engineState.value = EngineRunState.Failed(
                        parentFacingFailure(saveErr, "MeebaViewModel", "saveIntelligenceReport", reportIfUnwrapped = false)
                    )
                }
            }.onFailure { err ->
                _engineState.value = EngineRunState.Failed(
                    parentFacingFailure(err, "LearnerIntelligenceEngine", "analyzeLearner")
                )
            }
        }
    }

    fun designDailyMission(
        learner: LearnerProfile,
        request: DailyMissionRequest,
        onMissionReady: (DailyMission) -> Unit
    ) {
        if (_missionGenState.value is MissionGenState.Running) return
        consentCoordinator.launchGuarded(
            scope = viewModelScope,
            onConsentBlocked = { _missionGenState.value = MissionGenState.Failed(consentPausedMessage) }
        ) { verifyConsentOrStop ->
            _missionGenState.value = MissionGenState.Running("Picking an approved curriculum activity…")
            val result = missionEngine.designMission(
                request = request,
                learnerName = learner.displayName,
                learnerId = learner.id,
                onProgressText = { status ->
                    _missionGenState.value = MissionGenState.Running(status)
                },
                onSafetyEvent = ::recordSafetyEvent
            )
            if (!verifyConsentOrStop()) return@launchGuarded
            result.onSuccess { generated ->
                _missionGenState.value = MissionGenState.Running("Checking child-safety guardrails & saving…")
                val saveResult = repository.saveDailyMission(
                    learnerId = learner.id,
                    request = request,
                    generated = generated.validated,
                    modelUsed = generated.modelUsed
                )
                saveResult.onSuccess { savedMission ->
                    _missionGenState.value = MissionGenState.Completed(savedMission)
                    onMissionReady(savedMission)
                }.onFailure { saveErr ->
                    _missionGenState.value = MissionGenState.Failed(
                        parentFacingFailure(saveErr, "MeebaViewModel", "saveDailyMission", reportIfUnwrapped = false)
                    )
                }
            }.onFailure { err ->
                _missionGenState.value = MissionGenState.Failed(
                    parentFacingFailure(err, "DailyMissionDesignerEngine", "designMission")
                )
            }
        }
    }

    fun toggleMissionCompleted(learnerId: String, missionId: String, completed: Boolean) {
        viewModelScope.launch {
            val result = repository.toggleMissionCompleted(learnerId, missionId, completed)
            result.onSuccess {
                _actionMessage.value = if (completed) "Mission completed! Great effort." else "Mission marked active."
            }.onFailure { err ->
                _actionMessage.value = parentFacingFailure(err, "MeebaViewModel", "toggleMissionCompleted", reportIfUnwrapped = false)
            }
        }
    }

    fun deleteMission(learnerId: String, missionId: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            val result = repository.deleteMission(learnerId, missionId)
            result.onSuccess {
                _actionMessage.value = "Mission removed."
                onDeleted()
            }.onFailure { err ->
                _actionMessage.value = parentFacingFailure(err, "MeebaViewModel", "deleteMission", reportIfUnwrapped = false)
            }
        }
    }

    fun evaluateSpeech(
        learner: LearnerProfile,
        request: SpeechEvaluationRequest,
        onEvaluationReady: (SpeechEvaluation) -> Unit
    ) {
        if (_evalRunState.value is EvalRunState.Running) return
        consentCoordinator.launchGuarded(
            scope = viewModelScope,
            onConsentBlocked = { _evalRunState.value = EvalRunState.Failed(consentPausedMessage) }
        ) { verifyConsentOrStop ->
            _evalRunState.value = EvalRunState.Running("Checking transcript & audio evidence…")
            val result = evalEngine.evaluateSpeech(
                request = request,
                learnerName = learner.displayName,
                learnerId = learner.id,
                onProgressText = { status ->
                    _evalRunState.value = EvalRunState.Running(status)
                },
                onSafetyEvent = ::recordSafetyEvent
            )
            if (!verifyConsentOrStop()) return@launchGuarded
            result.onSuccess { generated ->
                _evalRunState.value = EvalRunState.Running("Running anti-fabrication checks & saving…")
                val saveResult = repository.saveSpeechEvaluation(
                    learnerId = learner.id,
                    request = generated.redactedRequest,
                    generated = generated.validated,
                    modelUsed = generated.modelUsed
                )
                saveResult.onSuccess { savedEval ->
                    _evalRunState.value = EvalRunState.Completed(savedEval)
                    _prefillMissionForEval.value = null
                    onEvaluationReady(savedEval)
                }.onFailure { saveErr ->
                    _evalRunState.value = EvalRunState.Failed(
                        parentFacingFailure(saveErr, "MeebaViewModel", "saveSpeechEvaluation", reportIfUnwrapped = false)
                    )
                }
            }.onFailure { err ->
                _evalRunState.value = EvalRunState.Failed(
                    parentFacingFailure(err, "SpeechEvaluationEngine", "evaluateSpeech")
                )
            }
        }
    }

    fun resetStudioFlow() {
        studioJob?.cancel()
        studioJob = null
        _studioFlowState.value = StudioFlowState.Idle
    }

    fun transcribeStudioAudio(
        learner: LearnerProfile,
        audioFile: File,
        languageHint: String,
        audioFeatures: AudioFeaturesInput
    ) {
        if (_studioFlowState.value is StudioFlowState.Processing) return
        if (!isAiConsentGranted()) {
            _studioFlowState.value = StudioFlowState.ConsentPaused(consentPausedMessage, audioFeatures)
            return
        }
        studioJob?.cancel()
        studioJob = viewModelScope.launch {
            _studioFlowState.value = StudioFlowState.Processing(
                phase = StudioProcessingPhase.TRANSCRIBING,
                statusMessage = "Listening and turning your voice into text…"
            )
            val result = transcriptionEngine.transcribe(
                audioFile = audioFile,
                languageHint = languageHint,
                ageBand = learner.ageBand,
                learnerId = learner.id,
                onSafetyEvent = ::recordSafetyEvent
            )
            // Re-verify consent after async transcription completes (handles mid-flight revocation).
            if (!isAiConsentGranted()) {
                _studioFlowState.value = StudioFlowState.ConsentPaused(consentPausedMessage, AudioFeaturesInput(available = false))
                return@launch
            }
            result.onSuccess { transcribed ->
                val enrichedFeatures = audioFeatures.copy(wordCount = transcribed.detectedWordCount)
                val note = if (transcribed.wasRedacted) {
                    "Personal details were gently removed before review."
                } else {
                    "Please check that these words sound right before sending."
                }
                _studioFlowState.value = StudioFlowState.ReviewTranscript(
                    transcript = transcribed.transcript,
                    audioFeatures = enrichedFeatures,
                    modelNote = note
                )
            }.onFailure { err ->
                _studioFlowState.value = StudioFlowState.TranscriptionFailed(
                    message = childFacingFailure(err, "AudioTranscriptionEngine", "transcribe"),
                    audioFeatures = audioFeatures
                )
            }
        }
    }

    fun evaluateStudioTranscript(
        learner: LearnerProfile,
        missionPlan: ChildMissionPlan?,
        transcript: String,
        audioFeatures: AudioFeaturesInput,
        language: String
    ) {
        if (_studioFlowState.value is StudioFlowState.Processing) return
        if (!isAiConsentGranted()) {
            _studioFlowState.value = StudioFlowState.ConsentPaused(consentPausedMessage, audioFeatures)
            return
        }
        val cleanTranscript = transcript.trim()
        val activityTitle = missionPlan?.title?.ifBlank { "Speaking Practice" } ?: "Speaking Practice"
        val safeRubricId = com.example.data.CurriculumStageConfig.rubricIdForStorageBand(
            rawBand = learner.ageBand,
            targetSkill = missionPlan?.targetSkill?.ifBlank { "Clear Explanation" } ?: "Clear Explanation",
            requestedRubricId = missionPlan?.rubricId.orEmpty()
        )
        val request = SpeechEvaluationRequest(
            ageBand = learner.ageBand,
            targetSkill = missionPlan?.targetSkill?.ifBlank { "Clear Explanation" } ?: "Clear Explanation",
            language = language.ifBlank { learner.preferredLanguage },
            activityInstructions = missionPlan?.instructions
                ?: "Share a short speaking clip in your own words.",
            transcript = cleanTranscript,
            audioFeatures = if (audioFeatures.available) {
                audioFeatures.copy(wordCount = cleanTranscript.split(Regex("\\s+")).count { it.isNotBlank() })
            } else {
                AudioFeaturesInput(available = false)
            },
            rubricId = safeRubricId,
            rubricCriteria = SpeechEvaluationConstants.rubricCriteriaFor(safeRubricId, learner.ageBand),
            previousEvidenceSummary = learner.baselineSummary.take(400),
            missionId = missionPlan?.sourceMissionId ?: missionPlan?.foundationLessonId,
            activityTitle = activityTitle,
            foundationLessonId = missionPlan?.foundationLessonId,
            evidenceTier = missionPlan?.evidenceTier ?: com.example.data.PracticeEvidenceTier.INDEPENDENT
        )
        if (cleanTranscript.length < 3) {
            _studioFlowState.value = StudioFlowState.InsufficientEvidence(
                feedback = SpeakingFeedbackValidator.buildLocalInsufficientEvidence(
                    request = request,
                    reason = "We didn't catch enough spoken words to give fair feedback yet."
                ),
                audioFeatures = audioFeatures
            )
            return
        }
        studioJob?.cancel()
        studioJob = viewModelScope.launch {
            _studioFlowState.value = StudioFlowState.Processing(
                phase = StudioProcessingPhase.EVALUATING,
                statusMessage = "Reading your words carefully to build personalised feedback…"
            )
            val result = evalEngine.evaluateSpeech(
                request = request,
                learnerName = learner.displayName,
                learnerId = learner.id,
                onProgressText = { status ->
                    _studioFlowState.value = StudioFlowState.Processing(
                        phase = StudioProcessingPhase.EVALUATING,
                        statusMessage = status
                    )
                },
                onSafetyEvent = ::recordSafetyEvent
            )
            // Re-verify consent after async evaluation returns before saving anything to Firestore.
            if (!isAiConsentGranted()) {
                _studioFlowState.value = StudioFlowState.ConsentPaused(consentPausedMessage, AudioFeaturesInput(available = false))
                return@launch
            }
            result.onSuccess { generated ->
                val structured = generated.validated.structuredFeedback
                if (structured == null) {
                    _studioFlowState.value = StudioFlowState.EvaluationFailed(
                        message = "We couldn't build complete feedback this time. Your words are still here — please try again.",
                        transcript = cleanTranscript,
                        audioFeatures = request.audioFeatures
                    )
                    return@launch
                }

                // Insufficient evidence: explain honestly and invite retry — NEVER mark completed or fabricate scores.
                if (structured.evaluationStatus == SpeakingEvaluationStatus.INSUFFICIENT_EVIDENCE) {
                    _studioFlowState.value = StudioFlowState.InsufficientEvidence(
                        feedback = structured.copy(savedToCloud = false),
                        audioFeatures = request.audioFeatures
                    )
                    return@launch
                }

                _studioFlowState.value = StudioFlowState.Processing(
                    phase = StudioProcessingPhase.EVALUATING,
                    statusMessage = "Saving your feedback & practice progress…"
                )
                val saveResult = repository.saveSpeechEvaluation(
                    learnerId = learner.id,
                    request = generated.redactedRequest,
                    generated = generated.validated,
                    modelUsed = generated.modelUsed
                )
                saveResult.onSuccess { savedEval ->
                    missionPlan?.sourceMissionId?.takeIf { it.isNotBlank() }?.let { linkedId ->
                        repository.toggleMissionCompleted(learner.id, linkedId, true)
                    }
                    _studioFlowState.value = StudioFlowState.Evaluated(
                        feedback = structured.copy(
                            evaluationId = savedEval.id,
                            savedToCloud = true
                        ),
                        savedEvaluation = savedEval
                    )
                }.onFailure {
                    // Never discard valid, already-generated AI feedback just because cloud save failed.
                    _studioFlowState.value = StudioFlowState.Evaluated(
                        feedback = structured.copy(savedToCloud = false),
                        savedEvaluation = null
                    )
                }
            }.onFailure { err ->
                _studioFlowState.value = StudioFlowState.EvaluationFailed(
                    message = childFacingFailure(err, "SpeechEvaluationEngine", "evaluateStudioTranscript"),
                    transcript = cleanTranscript,
                    audioFeatures = request.audioFeatures
                )
            }
        }
    }

    fun deleteEvaluation(learnerId: String, evaluationId: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            val result = repository.deleteEvaluation(learnerId, evaluationId)
            result.onSuccess {
                _actionMessage.value = "Evaluation removed."
                onDeleted()
            }.onFailure { err ->
                _actionMessage.value = parentFacingFailure(err, "MeebaViewModel", "deleteEvaluation", reportIfUnwrapped = false)
            }
        }
    }

    fun resetCoachSession() {
        liveRoleEngine.reset()
        _coachSessionState.value = CoachSessionUiState()
    }

    // --- Live AI Conversation (Phase 2: AI Public Speaking Coach first behind feature gate) ---

    fun startLiveCoachSession(
        learner: LearnerProfile,
        topic: String,
        language: String,
        missionContext: String = "",
        modelName: String = LiveConversationFeatureGate.LIVE_PRIMARY_MODEL
    ) {
        if (!isAiConsentGranted()) {
            _coachSessionState.value = CoachSessionUiState(
                stage = CoachStage.READY,
                topic = topic,
                language = language,
                missionContext = missionContext,
                errorMessage = consentPausedMessage
            )
            return
        }
        val globalCfg = com.example.config.RemoteAppConfigStore.current.global
        if (com.example.config.RemoteAppConfigPolicy.isMaintenanceBlocking(globalCfg)) {
            _coachSessionState.value = _coachSessionState.value.copy(
                errorMessage = com.example.config.RemoteAppConfigPolicy.maintenanceMessage(globalCfg)
            )
            return
        }
        if (!com.example.config.RemoteAppConfigPolicy.isAppVersionSupported(com.example.BuildConfig.VERSION_CODE, globalCfg)) {
            _coachSessionState.value = _coachSessionState.value.copy(
                errorMessage = "Please update Meeba Speak to the latest version to continue."
            )
            return
        }
        if (!com.example.audio.RoleVoiceCapabilities.reportForRole(AIRoleId.COACH, ttsReady = true).nativeRealtimeAvailable) {
            _coachSessionState.value = _coachSessionState.value.copy(errorMessage = "Live coach preview is currently disabled.")
            return
        }
        _coachSessionState.value = CoachSessionUiState(
            stage = CoachStage.READY,
            topic = topic,
            language = language,
            missionContext = missionContext
        )
        viewModelScope.launch {
            val coachDef = AIRoleRegistry.roleById(AIRoleId.COACH)
            liveRoleEngine.startSession(
                request = LiveSessionStartRequest(
                    roleId = AIRoleId.COACH,
                    topic = topic,
                    learningObjective = coachDef.learningObjective,
                    preferredLanguage = language,
                    missionContext = missionContext,
                    ageBand = learner.ageBand,
                    learnerName = learner.displayName,
                    learnerId = learner.id,
                    modelName = modelName
                ),
                isConsentGranted = ::isAiConsentGranted,
                onSafetyEvent = ::recordSafetyEvent
            )
        }
    }

    fun startLiveRoleSession(learner: LearnerProfile, missionContext: String = "") {
        val current = _roleSessionState.value ?: return
        val stage = CurriculumStageConfig.stageForBand(learner.ageBand)
        if (!AIRoleRegistry.isRoleAvailableForStage(current.roleId, stage)) {
            _roleSessionState.value = current.copy(
                errorMessage = "${AIRoleRegistry.roleById(current.roleId).title} is not available for ${stage.title}."
            )
            return
        }
        val globalCfg = com.example.config.RemoteAppConfigStore.current.global
        if (com.example.config.RemoteAppConfigPolicy.isMaintenanceBlocking(globalCfg)) {
            _roleSessionState.value = current.copy(
                errorMessage = com.example.config.RemoteAppConfigPolicy.maintenanceMessage(globalCfg)
            )
            return
        }
        if (!com.example.config.RemoteAppConfigPolicy.isAppVersionSupported(com.example.BuildConfig.VERSION_CODE, globalCfg)) {
            _roleSessionState.value = current.copy(
                errorMessage = "Please update Meeba Speak to the latest version to continue."
            )
            return
        }
        val cap = com.example.audio.RoleVoiceCapabilities.reportForRole(current.roleId, ttsReady = true)
        if (!cap.nativeRealtimeAvailable) {
            _roleSessionState.value = current.copy(
                errorMessage = "Live voice mode is currently unavailable for this role. Please use Turn-Based / Text practice."
            )
            return
        }
        if (!isAiConsentGranted()) {
            _roleSessionState.value = current.copy(errorMessage = consentPausedMessage)
            return
        }
        val resolvedMissionContext = missionContext.trim().ifBlank { current.missionContext }
        viewModelScope.launch {
            liveRoleEngine.startSession(
                request = LiveSessionStartRequest(
                    roleId = current.roleId,
                    topic = current.topic,
                    learningObjective = current.learningObjective,
                    preferredLanguage = current.language,
                    missionContext = resolvedMissionContext,
                    ageBand = learner.ageBand,
                    learnerName = learner.displayName,
                    learnerId = learner.id
                ),
                isConsentGranted = ::isAiConsentGranted,
                onSafetyEvent = ::recordSafetyEvent
            )
        }
    }

    fun toggleLiveMicMute() {
        liveRoleEngine.toggleMicMute()
    }

    fun interruptLiveAi() {
        liveRoleEngine.interruptAiAndListen()
    }

    fun stopLiveOnBackground() {
        liveRoleEngine.onLifecycleStop()
    }

    fun stopLiveForModeSwitch() {
        liveRoleEngine.stopForModeSwitch()
    }

    /** Read-only audio playback progress monitor for the gated AI Coach 3D avatar PoC. */
    fun livePlaybackAudioMonitor(): com.example.avatar.PlaybackAudioMonitor? =
        liveRoleEngine.playbackAudioMonitor()

    fun finishLiveCoachSession(learner: LearnerProfile) {
        val finished = liveRoleEngine.finishSession()
        val coachTopic = finished.topic.ifBlank { _coachSessionState.value.topic }
        val coachLang = finished.language.ifBlank { _coachSessionState.value.language }
        val redactedChildLines = finished.transcriptLines
            .filter { it.speaker == LiveTranscriptSpeaker.CHILD }
            .map { ChildSafetyGuard.redactSensitiveInfo(it.text) }
        val redactedAiQuestions = finished.transcriptLines
            .filter { it.speaker == LiveTranscriptSpeaker.AI_ROLE }
            .map { it.text }
        val firstChild = redactedChildLines.firstOrNull().orEmpty()
        val restChild = redactedChildLines.drop(1).joinToString(" ").trim()
        val totalWords = redactedChildLines.joinToString(" ").split(Regex("\\s+")).count { it.isNotBlank() }

        if (totalWords < 2 || !isAiConsentGranted()) {
            val offlineTip = AIRoleRegistry.stageProfile(CurriculumStageConfig.stageForBand(learner.ageBand))
                .offlineChallengeExamples.first()
            val turn = CoachTurnOutput(
                encouragement = "Nice try warming up your voice today!",
                practiceSuggestion = offlineTip,
                closure = "Conversational live practice wrapped up. Try sharing one idea aloud with family, a friend, or your teacher.",
                guardrailPassed = true,
                privacyRedacted = finished.privacyRedacted,
                modelUsed = finished.modelUsed.ifBlank { LiveConversationFeatureGate.LIVE_PRIMARY_MODEL }
            )
            _coachSessionState.value = _coachSessionState.value.copy(
                stage = CoachStage.CLOSURE,
                topic = coachTopic,
                language = coachLang,
                firstQuestion = redactedAiQuestions.firstOrNull().orEmpty(),
                followUpQuestion = redactedAiQuestions.drop(1).firstOrNull().orEmpty(),
                currentTurn = turn,
                privacyRedacted = finished.privacyRedacted,
                isLoading = false
            )
            viewModelScope.launch {
                if (isAiConsentGranted()) {
                    repository.saveCoachSession(
                        learnerId = learner.id,
                        ageBand = learner.ageBand,
                        language = coachLang,
                        topic = coachTopic,
                        finalStage = CoachStage.CLOSURE,
                        firstQuestion = redactedAiQuestions.firstOrNull().orEmpty(),
                        followUpQuestion = redactedAiQuestions.drop(1).firstOrNull().orEmpty(),
                        practiceSuggestion = turn.practiceSuggestion,
                        closureMessage = turn.closure,
                        safetyEscalated = false,
                        guardrailPassed = true,
                        modelUsed = AIRoleRegistry.encodeModelUsed(AIRoleId.COACH, "${finished.modelUsed}|early")
                    )
                }
            }
            return
        }

        _coachSessionState.value = _coachSessionState.value.copy(
            stage = CoachStage.FOLLOW_UP,
            topic = coachTopic,
            language = coachLang,
            firstQuestion = redactedAiQuestions.firstOrNull().orEmpty(),
            followUpQuestion = redactedAiQuestions.drop(1).firstOrNull().orEmpty(),
            privacyRedacted = finished.privacyRedacted,
            isLoading = true,
            errorMessage = null
        )

        consentCoordinator.launchGuarded(
            scope = viewModelScope,
            onConsentBlocked = {
                _coachSessionState.value = _coachSessionState.value.copy(
                    stage = CoachStage.CLOSURE,
                    isLoading = false,
                    errorMessage = consentPausedMessage
                )
            }
        ) { verifyConsentOrStop ->
            // Note: Conversational reflection ONLY — NEVER creates formal SpeechEvaluation mastery evidence.
            val req = CoachTurnRequest(
                stage = CoachStage.CLOSURE,
                ageBand = learner.ageBand,
                preferredLanguage = coachLang,
                topic = coachTopic,
                missionContext = _coachSessionState.value.missionContext,
                firstChildResponse = firstChild,
                secondChildResponse = restChild.ifBlank { firstChild },
                priorQuestion = redactedAiQuestions.lastOrNull().orEmpty()
            )
            val result = coachEngine.nextTurn(
                request = req,
                learnerName = learner.displayName,
                learnerId = learner.id,
                onSafetyEvent = ::recordSafetyEvent
            )
            if (!verifyConsentOrStop()) return@launchGuarded
            result.onSuccess { turn ->
                val resolvedStage = if (turn.safetyEscalated) CoachStage.SAFETY_PAUSE else CoachStage.CLOSURE
                _coachSessionState.value = _coachSessionState.value.copy(
                    stage = resolvedStage,
                    currentTurn = turn.copy(
                        privacyRedacted = turn.privacyRedacted || finished.privacyRedacted,
                        modelUsed = "${finished.modelUsed}+${turn.modelUsed}"
                    ),
                    privacyRedacted = _coachSessionState.value.privacyRedacted || turn.privacyRedacted || finished.privacyRedacted,
                    isLoading = false,
                    errorMessage = null
                )
                repository.saveCoachSession(
                    learnerId = learner.id,
                    ageBand = learner.ageBand,
                    language = coachLang,
                    topic = coachTopic,
                    finalStage = resolvedStage,
                    firstQuestion = redactedAiQuestions.firstOrNull().orEmpty().take(300),
                    followUpQuestion = redactedAiQuestions.drop(1).firstOrNull().orEmpty().take(300),
                    practiceSuggestion = turn.practiceSuggestion,
                    closureMessage = turn.closure.ifBlank { turn.encouragement },
                    safetyEscalated = turn.safetyEscalated,
                    guardrailPassed = turn.guardrailPassed,
                    modelUsed = AIRoleRegistry.encodeModelUsed(AIRoleId.COACH, finished.modelUsed)
                )
            }.onFailure { err ->
                // Graceful conversational fallback if wrap-up JSON call fails — never lose session cleanly.
                val fallbackTurn = CoachTurnOutput(
                    encouragement = "Great effort speaking aloud with your AI practice coach!",
                    practiceSuggestion = AIRoleRegistry.stageProfile(CurriculumStageConfig.stageForBand(learner.ageBand))
                        .offlineChallengeExamples.first(),
                    closure = "Live conversation finished. Practise sharing your thoughts with family, friends, or your teacher!",
                    guardrailPassed = true,
                    privacyRedacted = finished.privacyRedacted,
                    modelUsed = finished.modelUsed
                )
                _coachSessionState.value = _coachSessionState.value.copy(
                    stage = CoachStage.CLOSURE,
                    currentTurn = fallbackTurn,
                    isLoading = false,
                    errorMessage = childFacingFailure(err, "SpeakingCoachEngine", "finishLiveCoachSession")
                )
            }
        }
    }

    fun finishLiveRoleSession(learner: LearnerProfile) {
        val current = _roleSessionState.value ?: return
        val finished = liveRoleEngine.finishSession()
        val childLines = finished.transcriptLines
            .filter { it.speaker == LiveTranscriptSpeaker.CHILD }
            .map { ChildSafetyGuard.redactSensitiveInfo(it.text) }
        val aiQuestions = finished.transcriptLines
            .filter { it.speaker == LiveTranscriptSpeaker.AI_ROLE }
            .map { it.text }
        val totalWords = childLines.joinToString(" ").split(Regex("\\s+")).count { it.isNotBlank() }

        val liveEstablished = finished.transcriptLines.isNotEmpty() || finished.elapsedSeconds > 0
        val updatedSnapshot = current.copy(
            transportMode = if (liveEstablished) VoiceTransportMode.GEMINI_LIVE_PREVIEW else current.transportMode,
            questionsAsked = aiQuestions.ifEmpty { current.questionsAsked },
            childRepliesCount = childLines.size.coerceAtLeast(current.childRepliesCount),
            privacyRedacted = current.privacyRedacted || finished.privacyRedacted,
            isLoading = true,
            errorMessage = null
        )
        _roleSessionState.value = updatedSnapshot

        if (!isAiConsentGranted() || totalWords < 2) {
            val earlyEnded = AIRoleSessionManager.finishEarly(updatedSnapshot.copy(isLoading = false))
            _roleSessionState.value = earlyEnded
            viewModelScope.launch { persistRoleSessionSummary(learner, earlyEnded) }
            return
        }

        consentCoordinator.launchGuarded(
            scope = viewModelScope,
            onConsentBlocked = {
                _roleSessionState.value = updatedSnapshot.copy(isLoading = false, errorMessage = consentPausedMessage)
            }
        ) { verifyConsentOrStop ->
            val result = roleEngine.nextTurn(
                request = RoleTurnRequest(
                    roleId = current.roleId,
                    phase = RoleSessionPhase.REFLECTION_FEEDBACK,
                    ageBand = learner.ageBand,
                    preferredLanguage = current.language,
                    topic = current.topic,
                    learningObjective = current.learningObjective,
                    targetSkillDomain = current.targetSkillDomain,
                    missionContext = current.missionContext,
                    priorQuestions = aiQuestions,
                    childResponses = childLines
                ),
                learnerName = learner.displayName,
                learnerId = learner.id,
                onSafetyEvent = ::recordSafetyEvent
            )
            if (!verifyConsentOrStop()) return@launchGuarded
            result.onSuccess { turn ->
                val wrapped = AIRoleSessionManager.applyTurnResult(
                    snapshot = updatedSnapshot,
                    requestedPhase = RoleSessionPhase.REFLECTION_FEEDBACK,
                    turn = turn.copy(modelUsed = "${finished.modelUsed}+${turn.modelUsed}"),
                    childReplySubmitted = childLines.lastOrNull()
                )
                _roleSessionState.value = wrapped
                persistRoleSessionSummary(learner, wrapped)
            }.onFailure { err ->
                val fallbackFeedback = RoleFeedbackSummary(
                    whatWentWell = "You spoke aloud cleanly during your live ${current.roleId.shortBadge} practice.",
                    nextPractice = "Try sharing your same answer in 2 calm sentences with a family member or teacher.",
                    encouragement = "Great job showing up to practise out loud today!",
                    evidenceSufficient = false,
                    evidenceNote = childFacingFailure(err, "AIRoleConversationEngine", "finishLiveRoleSession"),
                    offlineChallenge = AIRoleRegistry.stageProfile(CurriculumStageConfig.stageForBand(learner.ageBand))
                        .offlineChallengeExamples.first()
                )
                val finalSnap = updatedSnapshot.copy(
                    phase = RoleSessionPhase.REFLECTION_FEEDBACK,
                    isLoading = false,
                    latestTurn = RoleTurnOutput(
                        roleId = current.roleId,
                        feedback = fallbackFeedback,
                        privacyRedacted = finished.privacyRedacted,
                        modelUsed = finished.modelUsed
                    )
                )
                _roleSessionState.value = finalSnap
                persistRoleSessionSummary(learner, finalSnap)
            }
        }
    }

    fun resetLiveSession() {
        liveRoleEngine.reset()
    }

    fun startCoachSession(
        learner: LearnerProfile,
        topic: String,
        language: String,
        missionContext: String = ""
    ) {
        if (_coachSessionState.value.isLoading) return
        val globalCfg = com.example.config.RemoteAppConfigStore.current.global
        if (com.example.config.RemoteAppConfigPolicy.isMaintenanceBlocking(globalCfg)) {
            _coachSessionState.value = CoachSessionUiState(
                stage = CoachStage.READY,
                topic = topic,
                language = language,
                missionContext = missionContext,
                errorMessage = com.example.config.RemoteAppConfigPolicy.maintenanceMessage(globalCfg)
            )
            return
        }
        if (!com.example.config.RemoteAppConfigPolicy.isAppVersionSupported(com.example.BuildConfig.VERSION_CODE, globalCfg)) {
            _coachSessionState.value = CoachSessionUiState(
                stage = CoachStage.READY,
                topic = topic,
                language = language,
                missionContext = missionContext,
                errorMessage = "Please update Meeba Speak to the latest version to continue."
            )
            return
        }
        if (!isAiConsentGranted()) {
            _coachSessionState.value = CoachSessionUiState(
                stage = CoachStage.READY,
                topic = topic,
                language = language,
                missionContext = missionContext,
                errorMessage = consentPausedMessage
            )
            return
        }
        _coachSessionState.value = CoachSessionUiState(
            stage = CoachStage.READY,
            topic = topic,
            language = language,
            missionContext = missionContext,
            isLoading = true
        )
        consentCoordinator.launchGuarded(
            scope = viewModelScope,
            onConsentBlocked = {
                _coachSessionState.value = _coachSessionState.value.copy(
                    isLoading = false,
                    errorMessage = consentPausedMessage
                )
            }
        ) { verifyConsentOrStop ->
            val result = coachEngine.nextTurn(
                request = CoachTurnRequest(
                    stage = CoachStage.GREETING_QUESTION,
                    ageBand = learner.ageBand,
                    preferredLanguage = language,
                    topic = topic,
                    missionContext = missionContext
                ),
                learnerName = learner.displayName,
                learnerId = learner.id,
                onSafetyEvent = ::recordSafetyEvent
            )
            if (!verifyConsentOrStop()) return@launchGuarded
            result.onSuccess { turn ->
                val resolvedStage = if (turn.safetyEscalated) CoachStage.SAFETY_PAUSE else CoachStage.GREETING_QUESTION
                _coachSessionState.value = _coachSessionState.value.copy(
                    stage = resolvedStage,
                    firstQuestion = if (turn.safetyEscalated) "" else turn.question,
                    currentTurn = turn,
                    isLoading = false,
                    errorMessage = null
                )
                if (resolvedStage == CoachStage.SAFETY_PAUSE) {
                    repository.saveCoachSession(
                        learnerId = learner.id,
                        ageBand = learner.ageBand,
                        language = language,
                        topic = "Paused session",
                        finalStage = CoachStage.SAFETY_PAUSE,
                        firstQuestion = "",
                        followUpQuestion = "",
                        practiceSuggestion = "",
                        closureMessage = turn.closure.ifBlank { turn.encouragement },
                        safetyEscalated = true,
                        guardrailPassed = turn.guardrailPassed,
                        modelUsed = turn.modelUsed
                    )
                }
            }.onFailure { err ->
                _coachSessionState.value = _coachSessionState.value.copy(
                    isLoading = false,
                    errorMessage = childFacingFailure(err, "SpeakingCoachEngine", "startCoachSession")
                )
            }
        }
    }

    fun submitCoachReply(learner: LearnerProfile, reply: String) {
        val current = _coachSessionState.value
        if (current.isLoading) return
        val nextStage = when (current.stage) {
            CoachStage.GREETING_QUESTION -> CoachStage.FOLLOW_UP
            CoachStage.FOLLOW_UP -> CoachStage.CLOSURE
            else -> return
        }
        if (!isAiConsentGranted()) {
            _coachSessionState.value = current.copy(errorMessage = consentPausedMessage)
            return
        }
        _coachSessionState.value = current.copy(isLoading = true, errorMessage = null)
        consentCoordinator.launchGuarded(
            scope = viewModelScope,
            onConsentBlocked = {
                _coachSessionState.value = current.copy(
                    isLoading = false,
                    errorMessage = consentPausedMessage
                )
            }
        ) { verifyConsentOrStop ->
            val req = if (nextStage == CoachStage.FOLLOW_UP) {
                CoachTurnRequest(
                    stage = CoachStage.FOLLOW_UP,
                    ageBand = learner.ageBand,
                    preferredLanguage = current.language,
                    topic = current.topic,
                    missionContext = current.missionContext,
                    firstChildResponse = reply,
                    priorQuestion = current.firstQuestion
                )
            } else {
                CoachTurnRequest(
                    stage = CoachStage.CLOSURE,
                    ageBand = learner.ageBand,
                    preferredLanguage = current.language,
                    topic = current.topic,
                    missionContext = current.missionContext,
                    firstChildResponse = current.firstResponse,
                    secondChildResponse = reply,
                    priorQuestion = current.followUpQuestion
                )
            }
            val result = coachEngine.nextTurn(
                request = req,
                learnerName = learner.displayName,
                learnerId = learner.id,
                onSafetyEvent = ::recordSafetyEvent
            )
            if (!verifyConsentOrStop()) return@launchGuarded
            result.onSuccess { turn ->
                val resolvedStage = if (turn.safetyEscalated) CoachStage.SAFETY_PAUSE else nextStage
                val updated = current.copy(
                    stage = resolvedStage,
                    firstResponse = if (nextStage == CoachStage.FOLLOW_UP) reply else current.firstResponse,
                    followUpQuestion = if (nextStage == CoachStage.FOLLOW_UP) turn.question else current.followUpQuestion,
                    currentTurn = turn,
                    privacyRedacted = current.privacyRedacted || turn.privacyRedacted,
                    isLoading = false,
                    errorMessage = null
                )
                _coachSessionState.value = updated

                // Persist short privacy-first session summary (no personal child replies) on finish or safety pause
                if (resolvedStage == CoachStage.CLOSURE || resolvedStage == CoachStage.SAFETY_PAUSE) {
                    repository.saveCoachSession(
                        learnerId = learner.id,
                        ageBand = learner.ageBand,
                        language = current.language,
                        topic = current.topic,
                        finalStage = resolvedStage,
                        firstQuestion = updated.firstQuestion,
                        followUpQuestion = updated.followUpQuestion,
                        practiceSuggestion = turn.practiceSuggestion,
                        closureMessage = turn.closure.ifBlank { turn.encouragement },
                        safetyEscalated = turn.safetyEscalated,
                        guardrailPassed = turn.guardrailPassed,
                        modelUsed = turn.modelUsed
                    )
                }
            }.onFailure { err ->
                _coachSessionState.value = current.copy(
                    isLoading = false,
                    errorMessage = childFacingFailure(err, "SpeakingCoachEngine", "submitCoachReply")
                )
            }
        }
    }

    // --- Phase 6 Multi-Role AI Session Management (shared engine + fail-closed consent) ---

    fun prepareRoleSession(
        roleId: AIRoleId,
        topic: String,
        learningObjective: String,
        targetSkillDomain: SkillDomainId,
        language: String,
        transportMode: VoiceTransportMode = VoiceTransportMode.TURN_BASED_VOICE,
        missionContext: String = "",
        ageBand: String? = null
    ) {
        if (ageBand != null) {
            val stage = CurriculumStageConfig.stageForBand(ageBand)
            if (!AIRoleRegistry.isRoleAvailableForStage(roleId, stage)) {
                roleReplyHistory.clear()
                _roleSessionState.value = null
                return
            }
        }
        roleReplyHistory.clear()
        _roleSessionState.value = AIRoleSessionManager.beginSession(
            roleId = roleId,
            topic = topic,
            learningObjective = learningObjective,
            targetSkillDomain = targetSkillDomain,
            language = language,
            transportMode = transportMode,
            missionContext = missionContext
        )
    }

    fun startRoleTurn(learner: LearnerProfile, missionContext: String = "") {
        val current = _roleSessionState.value ?: return
        if (current.isLoading) return
        val stage = CurriculumStageConfig.stageForBand(learner.ageBand)
        if (!AIRoleRegistry.isRoleAvailableForStage(current.roleId, stage)) {
            _roleSessionState.value = current.copy(
                errorMessage = "${AIRoleRegistry.roleById(current.roleId).title} is not available for ${stage.title}."
            )
            return
        }
        if (!isAiConsentGranted()) {
            _roleSessionState.value = current.copy(errorMessage = consentPausedMessage)
            return
        }
        val resolvedMissionContext = missionContext.trim().ifBlank { current.missionContext }
        _roleSessionState.value = current.copy(isLoading = true, errorMessage = null)
        consentCoordinator.launchGuarded(
            scope = viewModelScope,
            onConsentBlocked = {
                _roleSessionState.value = _roleSessionState.value?.copy(
                    isLoading = false,
                    errorMessage = consentPausedMessage
                )
            }
        ) { verifyConsentOrStop ->
            val result = roleEngine.nextTurn(
                request = RoleTurnRequest(
                    roleId = current.roleId,
                    phase = RoleSessionPhase.OPENING_TURN,
                    ageBand = learner.ageBand,
                    preferredLanguage = current.language,
                    topic = current.topic,
                    learningObjective = current.learningObjective,
                    targetSkillDomain = current.targetSkillDomain,
                    missionContext = resolvedMissionContext
                ),
                learnerName = learner.displayName,
                learnerId = learner.id,
                onSafetyEvent = ::recordSafetyEvent
            )
            if (!verifyConsentOrStop()) return@launchGuarded
            result.onSuccess { turn ->
                val updated = AIRoleSessionManager.applyTurnResult(
                    snapshot = current,
                    requestedPhase = RoleSessionPhase.OPENING_TURN,
                    turn = turn
                )
                _roleSessionState.value = updated
                if (updated.phase == RoleSessionPhase.SAFETY_PAUSE) {
                    persistRoleSessionSummary(learner, updated)
                }
            }.onFailure { err ->
                _roleSessionState.value = current.copy(
                    isLoading = false,
                    errorMessage = childFacingFailure(err, "AIRoleConversationEngine", "startRoleTurn")
                )
            }
        }
    }

    fun submitRoleReply(learner: LearnerProfile, reply: String, missionContext: String = "") {
        val current = _roleSessionState.value ?: return
        if (current.isLoading) return
        if (current.phase != RoleSessionPhase.OPENING_TURN && current.phase != RoleSessionPhase.FOLLOW_UP_TURN) return
        if (!isAiConsentGranted()) {
            _roleSessionState.value = current.copy(errorMessage = consentPausedMessage)
            return
        }
        val cleanReply = reply.trim()
        val nextPhase = AIRoleSessionManager.nextPhaseAfter(current.phase)
        val pendingReplies = roleReplyHistory + cleanReply
        _roleSessionState.value = current.copy(isLoading = true, errorMessage = null)
        consentCoordinator.launchGuarded(
            scope = viewModelScope,
            onConsentBlocked = {
                _roleSessionState.value = _roleSessionState.value?.copy(
                    isLoading = false,
                    errorMessage = consentPausedMessage
                )
            }
        ) { verifyConsentOrStop ->
            val result = roleEngine.nextTurn(
                request = RoleTurnRequest(
                    roleId = current.roleId,
                    phase = nextPhase,
                    ageBand = learner.ageBand,
                    preferredLanguage = current.language,
                    topic = current.topic,
                    learningObjective = current.learningObjective,
                    targetSkillDomain = current.targetSkillDomain,
                    missionContext = missionContext.trim().ifBlank { current.missionContext },
                    priorQuestions = current.questionsAsked,
                    childResponses = pendingReplies
                ),
                learnerName = learner.displayName,
                learnerId = learner.id,
                onSafetyEvent = ::recordSafetyEvent
            )
            if (!verifyConsentOrStop()) return@launchGuarded
            result.onSuccess { turn ->
                roleReplyHistory.add(cleanReply)
                val updated = AIRoleSessionManager.applyTurnResult(
                    snapshot = current,
                    requestedPhase = nextPhase,
                    turn = turn,
                    childReplySubmitted = cleanReply
                )
                _roleSessionState.value = updated
                if (updated.phase == RoleSessionPhase.REFLECTION_FEEDBACK ||
                    updated.phase == RoleSessionPhase.SAFETY_PAUSE
                ) {
                    persistRoleSessionSummary(learner, updated)
                }
            }.onFailure { err ->
                _roleSessionState.value = current.copy(
                    isLoading = false,
                    errorMessage = childFacingFailure(err, "AIRoleConversationEngine", "submitRoleReply")
                )
            }
        }
    }

    fun transcribeVoiceNoteForRole(
        learner: LearnerProfile,
        audioFile: File,
        languageHint: String,
        onTranscriptReady: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!isAiConsentGranted()) {
            onError(consentPausedMessage)
            return
        }
        consentCoordinator.launchGuarded(
            scope = viewModelScope,
            onConsentBlocked = { onError(consentPausedMessage) }
        ) { verifyConsentOrStop ->
            val res = transcriptionEngine.transcribe(
                audioFile = audioFile,
                languageHint = languageHint,
                ageBand = learner.ageBand,
                learnerId = learner.id,
                onSafetyEvent = ::recordSafetyEvent
            )
            if (!verifyConsentOrStop()) return@launchGuarded
            res.onSuccess { onTranscriptReady(it.transcript) }
                .onFailure { err ->
                    onError(childFacingFailure(err, "AudioTranscriptionEngine", "transcribeVoiceNoteForRole"))
                }
        }
    }

    fun pauseRoleSession() {
        _roleSessionState.value = _roleSessionState.value?.let(AIRoleSessionManager::pause)
    }

    fun resumeRoleSession() {
        _roleSessionState.value = _roleSessionState.value?.let(AIRoleSessionManager::resume)
    }

    fun skipRoleTurn(learner: LearnerProfile) {
        val current = _roleSessionState.value ?: return
        val marked = AIRoleSessionManager.markSkipped(current)
        _roleSessionState.value = marked
        submitRoleReply(learner, "")
    }

    fun repeatRoleTurn() {
        _roleSessionState.value = _roleSessionState.value?.let(AIRoleSessionManager::markRepeated)
    }

    fun finishRoleSessionEarly(learner: LearnerProfile) {
        val current = _roleSessionState.value ?: return
        val ended = AIRoleSessionManager.finishEarly(current)
        _roleSessionState.value = ended
        viewModelScope.launch { persistRoleSessionSummary(learner, ended) }
    }

    fun resetRoleSession() {
        liveRoleEngine.reset()
        roleReplyHistory.clear()
        _roleSessionState.value = null
    }

    override fun onCleared() {
        liveRoleEngine.reset()
        super.onCleared()
    }

    private suspend fun persistRoleSessionSummary(learner: LearnerProfile, snapshot: RoleSessionSnapshot) {
        if (!isAiConsentGranted()) return
        val payload = AIRoleSessionManager.toPersistableSummary(learner, snapshot)
        repository.saveCoachSession(
            learnerId = payload.learnerId,
            ageBand = payload.ageBand,
            language = payload.language,
            topic = payload.encodedTopic,
            finalStage = payload.finalStage,
            firstQuestion = payload.firstQuestion,
            followUpQuestion = payload.followUpQuestion,
            practiceSuggestion = payload.practiceSuggestion,
            closureMessage = payload.closureMessage,
            safetyEscalated = payload.safetyEscalated,
            guardrailPassed = payload.guardrailPassed,
            modelUsed = payload.encodedModelUsed
        )
    }

    fun runProgressIntelligence(
        input: ProgressHistoryInput,
        onReportReady: (ProgressReport) -> Unit
    ) {
        if (_progressRunState.value is ProgressRunState.Running) return
        consentCoordinator.launchGuarded(
            scope = viewModelScope,
            onConsentBlocked = { _progressRunState.value = ProgressRunState.Failed(consentPausedMessage) }
        ) { verifyConsentOrStop ->
            _progressRunState.value = ProgressRunState.Running("Checking verified history & rubric comparability…")
            val result = progressEngine.analyzeProgress(
                input = input,
                onProgressText = { status ->
                    _progressRunState.value = ProgressRunState.Running(status)
                },
                onSafetyEvent = ::recordSafetyEvent
            )
            if (!verifyConsentOrStop()) return@launchGuarded
            result.onSuccess { generated ->
                _progressRunState.value = ProgressRunState.Running("Running progress guardrails & saving report…")
                val saveResult = repository.saveProgressReport(
                    learnerId = input.learner.id,
                    input = input,
                    generated = generated.validated,
                    modelUsed = generated.modelUsed
                )
                saveResult.onSuccess { saved ->
                    _progressRunState.value = ProgressRunState.Completed(saved)
                    onReportReady(saved)
                }.onFailure { saveErr ->
                    _progressRunState.value = ProgressRunState.Failed(
                        parentFacingFailure(saveErr, "MeebaViewModel", "saveProgressReport", reportIfUnwrapped = false)
                    )
                }
            }.onFailure { err ->
                _progressRunState.value = ProgressRunState.Failed(
                    parentFacingFailure(err, "ProgressIntelligenceEngine", "analyzeProgress")
                )
            }
        }
    }

    fun deleteProgressReport(learnerId: String, progressReportId: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            val result = repository.deleteProgressReport(learnerId, progressReportId)
            result.onSuccess {
                _actionMessage.value = "Progress report removed."
                onDeleted()
            }.onFailure { err ->
                _actionMessage.value = parentFacingFailure(err, "MeebaViewModel", "deleteProgressReport", reportIfUnwrapped = false)
            }
        }
    }

    private suspend fun recordSafetyEvent(decision: SafetyDecision) {
        val prepared = safetyCoordinator.prepareAndNotify(currentUserId, decision)
        if (!prepared.isDuplicate) {
            repository.saveSafetyAuditLog(decision, prepared)
        }
    }

    fun runSafetyCheck(request: SafetyCheckRequest) {
        if (_safetyCheckState.value.isLoading) return
        if (!isAiConsentGranted()) {
            _safetyCheckState.value = SafetyCheckUiState(errorMessage = consentPausedMessage)
            return
        }
        _safetyCheckState.value = SafetyCheckUiState(isLoading = true)
        consentCoordinator.launchGuarded(
            scope = viewModelScope,
            onConsentBlocked = {
                _safetyCheckState.value = SafetyCheckUiState(
                    isLoading = false,
                    errorMessage = consentPausedMessage
                )
            }
        ) { verifyConsentOrStop ->
            val result = safetyEngine.inspectContent(
                request = request,
                onSafetyEvent = ::recordSafetyEvent
            )
            if (!verifyConsentOrStop()) return@launchGuarded
            result.onSuccess { decision ->
                _safetyCheckState.value = SafetyCheckUiState(
                    isLoading = false,
                    decision = decision,
                    errorMessage = null
                )
                // Only write routine ALLOW/REVISE here; BLOCK/ESCALATE were already recorded & deduped.
                if (decision.action != com.example.data.SafetyAction.BLOCK &&
                    decision.action != com.example.data.SafetyAction.ESCALATE
                ) {
                    val prepared = safetyCoordinator.prepareAndNotify(currentUserId, decision)
                    repository.saveSafetyAuditLog(decision, prepared)
                }
            }.onFailure { err ->
                _safetyCheckState.value = SafetyCheckUiState(
                    isLoading = false,
                    decision = null,
                    errorMessage = parentFacingFailure(err, "ChildSafetyGuardEngine", "inspectContent")
                )
            }
        }
    }

    fun reviewSafetyAuditLog(logId: String, status: SafetyReviewStatus, note: String) {
        viewModelScope.launch {
            val result = repository.reviewSafetyAuditLog(logId, status, note)
            result.onSuccess {
                _actionMessage.value = "Safety event marked as ${status.label.lowercase()}."
            }.onFailure { err ->
                _actionMessage.value = parentFacingFailure(err, "MeebaViewModel", "reviewSafetyAuditLog", reportIfUnwrapped = false)
            }
        }
    }

    fun purgeExpiredSafetyLogs() {
        viewModelScope.launch {
            val result = repository.purgeExpiredSafetyLogs()
            result.onSuccess { count ->
                _actionMessage.value = if (count == 0) {
                    "No expired safety logs found."
                } else {
                    "Removed $count expired safety log(s)."
                }
            }.onFailure { err ->
                _actionMessage.value = parentFacingFailure(err, "MeebaViewModel", "purgeExpiredSafetyLogs", reportIfUnwrapped = false)
            }
        }
    }

    fun updateGuardianPreferences(
        safeguardingAlertsEnabled: Boolean,
        routineBlockSummaryEnabled: Boolean,
        aiProcessingConsentGranted: Boolean
    ) {
        viewModelScope.launch {
            val prev = guardianPreferencesState.value
            val prevGranted = GuardianConsentPolicy.isAiProcessingAllowed(prev)
            val action = when {
                prevGranted && !aiProcessingConsentGranted -> ConsentAction.REVOKED
                !prevGranted && aiProcessingConsentGranted -> ConsentAction.GRANTED
                else -> ConsentAction.UPDATED
            }
            if (!aiProcessingConsentGranted) {
                cancelActiveAiJobsAndResetPausedUi()
            }
            val result = repository.saveGuardianPreferences(
                safeguardingAlertsEnabled = safeguardingAlertsEnabled,
                routineBlockSummaryEnabled = routineBlockSummaryEnabled,
                aiProcessingConsentGranted = aiProcessingConsentGranted,
                consentAction = action
            )
            result.onSuccess {
                _guardianPreferencesError.value = null
                if (!safeguardingAlertsEnabled || !aiProcessingConsentGranted) {
                    repository.deactivateAllNotificationTokens()
                }
                _actionMessage.value = "Guardian preferences saved."
            }.onFailure { err ->
                val message = parentFacingFailure(err, "MeebaViewModel", "updateGuardianPreferences", reportIfUnwrapped = false)
                _guardianPreferencesError.value = message
                _actionMessage.value = message
            }
        }
    }

    fun syncFcmToken(token: String) {
        if (token.isBlank()) return
        val prefs = guardianPreferencesState.value
        if (!isAiConsentGranted() || !prefs.safeguardingAlertsEnabled) return
        viewModelScope.launch {
            repository.upsertNotificationToken(token)
        }
    }

    fun exportAllAccountData(onExportReady: (String) -> Unit) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.buildBulkAccountExportJson()
            _isSaving.value = false
            result.onSuccess { json ->
                onExportReady(json)
            }.onFailure { err ->
                _actionMessage.value = parentFacingFailure(err, "MeebaViewModel", "exportAllAccountData", reportIfUnwrapped = false)
            }
        }
    }

    fun revokeConsentAndDeleteAllData(onComplete: () -> Unit) {
        cancelActiveAiJobsAndResetPausedUi()
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.revokeConsentAndDeleteAllData()
            _isSaving.value = false
            result.onSuccess {
                _selectedLearnerId.value = null
                _safetyCheckState.value = SafetyCheckUiState()
                _actionMessage.value = "Consent revoked. Learner records, safety logs, and push tokens deleted."
                onComplete()
            }.onFailure { err ->
                _actionMessage.value = parentFacingFailure(err, "MeebaViewModel", "revokeConsentAndDeleteAllData", reportIfUnwrapped = false)
            }
        }
    }

    fun deleteSafetyAuditLog(logId: String) {
        viewModelScope.launch {
            val result = repository.deleteSafetyAuditLog(logId)
            result.onSuccess {
                _actionMessage.value = "Safety log entry removed."
            }.onFailure { err ->
                _actionMessage.value = parentFacingFailure(err, "MeebaViewModel", "deleteSafetyAuditLog", reportIfUnwrapped = false)
            }
        }
    }

    private fun resolveDiagnostic(
        err: Throwable,
        component: String,
        operation: String,
        reportIfUnwrapped: Boolean = true
    ): MeebaErrorDiagnostic {
        val unwrapped = generateSequence(err) { it.cause }
            .filterIsInstance<MeebaDiagnosticException>()
            .firstOrNull()
        if (unwrapped != null) return unwrapped.diagnostic
        val origin = ErrorOriginContext(component = component, operation = operation)
        return if (reportIfUnwrapped) {
            MeebaErrorReporter.report(err, origin)
        } else {
            MeebaErrorClassifier.classify(err, origin)
        }
    }

    private fun childFacingFailure(
        err: Throwable,
        component: String,
        operation: String,
        reportIfUnwrapped: Boolean = true
    ): String = resolveDiagnostic(err, component, operation, reportIfUnwrapped).childMessage

    private fun parentFacingFailure(
        err: Throwable,
        component: String,
        operation: String,
        reportIfUnwrapped: Boolean = true
    ): String = resolveDiagnostic(err, component, operation, reportIfUnwrapped).parentMessage

    private fun sanitizeCachedMission(m: DailyMission): DailyMission {
        val check = AiOutputSafetyGate.isCachedMissionSafe(m)
        return if (check.action == com.example.data.SafetyAction.ALLOW) m else m.copy(
            title = "Paused for Safety Review",
            instructions = ChildSafetyGuard.CACHED_CONTENT_BLOCKED_MESSAGE,
            objective = "Unavailable pending parent review.",
            guidingQuestions = emptyList(),
            practiceTarget = "Paused by updated safety checks.",
            optionalParentActivity = "Open Guide > Child Safety Guard to review or delete this item.",
            completionCriteria = "Create a new safe mission.",
            safetyPassed = false
        )
    }

    private fun sanitizeCachedEvaluation(e: SpeechEvaluation): SpeechEvaluation {
        val check = AiOutputSafetyGate.isCachedEvaluationSafe(e)
        return if (check.action == com.example.data.SafetyAction.ALLOW) {
            // Also defensively redact PII in displayed legacy transcript previews
            e.copy(
                transcriptPreview = ChildSafetyGuard.redactSensitiveInfo(e.transcriptPreview),
                activityInstructions = ChildSafetyGuard.redactSensitiveInfo(e.activityInstructions)
            )
        } else {
            e.copy(
                activityInstructions = ChildSafetyGuard.CACHED_CONTENT_BLOCKED_MESSAGE,
                transcriptPreview = "[Hidden by safety check]",
                scores = emptyList(),
                evidence = emptyList(),
                strengths = emptyList(),
                improvementTargets = emptyList(),
                guardrailPassed = false
            )
        }
    }

    private fun sanitizeCachedReport(r: IntelligenceReport): IntelligenceReport {
        val check = AiOutputSafetyGate.isCachedReportSafe(r)
        return if (check.action == com.example.data.SafetyAction.ALLOW) r else r.copy(
            recommendedLevelRationale = ChildSafetyGuard.CACHED_CONTENT_BLOCKED_MESSAGE,
            demonstratedSkills = emptyList(),
            practiceTargets = emptyList(),
            evidenceGaps = emptyList(),
            guardrailPassed = false
        )
    }

    private fun sanitizeCachedProgressReport(p: ProgressReport): ProgressReport {
        val check = AiOutputSafetyGate.isCachedProgressReportSafe(p)
        return if (check.action == com.example.data.SafetyAction.ALLOW) p else p.copy(
            overallLearningSummary = mapOf(
                "summaryText" to ChildSafetyGuard.CACHED_CONTENT_BLOCKED_MESSAGE,
                "baselineComparison" to "",
                "participationVsMastery" to "",
                "parentReportPlainLanguage" to ChildSafetyGuard.CACHED_CONTENT_BLOCKED_MESSAGE
            ),
            skillTrends = emptyList(),
            strengths = emptyList(),
            practicePriorities = emptyList(),
            recommendedActivities = emptyList(),
            guardrailPassed = false
        )
    }

    private fun sanitizeCachedCoachSession(s: CoachSession): CoachSession {
        val check = AiOutputSafetyGate.isCachedCoachSessionSafe(s)
        return if (check.action == com.example.data.SafetyAction.ALLOW) s else s.copy(
            topic = "Paused session",
            firstQuestion = "",
            followUpQuestion = "",
            practiceSuggestion = "",
            closureMessage = ChildSafetyGuard.CACHED_CONTENT_BLOCKED_MESSAGE,
            safetyEscalated = true,
            guardrailPassed = false
        )
    }

    private companion object {
        const val TAG = "MeebaViewModel"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
