package com.example

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.auth.ParentAccessGate
import com.example.data.GuardianConsentPolicy
import com.example.auth.findHostActivity
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.ChildSafetyGuardEngine
import com.example.ai.DailyMissionDesignerEngine
import com.example.ai.LearnerIntelligenceEngine
import com.example.ai.ProgressIntelligenceEngine
import com.example.ai.SpeakingCoachEngine
import com.example.ai.SpeechEvaluationEngine
import com.example.audio.SpeakingAudioRecorder
import com.example.auth.signOutFromGoogle
import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import com.example.data.AIRoleSessionManager
import com.example.data.ChildMissionPlan
import com.example.data.CurriculumLevelId
import com.example.data.CurriculumStageConfig
import com.example.data.DailyMission
import com.example.data.IntelligenceReport
import com.example.data.ClassroomChallengeEngine
import com.example.data.CommunicationGrowthPassportBuilder
import com.example.data.DailyVoiceJourneyCoordinator
import com.example.data.EvidenceSourceType
import com.example.data.LearnerProfile
import com.example.data.MeebaRepository
import com.example.data.ProgressReport
import com.example.data.SkillDomainId
import com.example.data.SpeechEvaluation
import com.example.data.StoryWorldRepository
import com.example.data.UnifiedProgressEngine
import com.example.data.WeeklyLearningPlanGenerator
import com.example.firebase.configureAppCheck
import com.example.ui.screens.AddEditLearnerScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChildHomeScreen
import com.example.ui.screens.ChildLearnScreen
import com.example.ui.screens.ChildMissionPlayerScreen
import com.example.ui.screens.ChildProgressScreen
import com.example.ui.screens.ChildRewardsScreen
import com.example.ui.screens.CurriculumScreen
import com.example.ui.screens.DailyMissionScreen
import com.example.ui.screens.EvaluationDetailScreen
import com.example.ui.screens.IntelligenceEngineScreen
import com.example.ui.screens.LearnerDetailScreen
import com.example.ui.screens.LearnersHomeScreen
import com.example.ui.screens.MissionDetailScreen
import com.example.ui.screens.ParentHubScreen
import com.example.ui.screens.ProgressDetailScreen
import com.example.ui.screens.ProgressIntelligenceScreen
import com.example.ui.screens.ReportDetailScreen
import com.example.ui.screens.RolePlaySessionScreen
import com.example.ui.screens.SafetyGuardScreen
import com.example.ui.screens.SpeakInRealLifeScreen
import com.example.ui.screens.SpeakingCoachScreen
import com.example.ui.screens.SpeakingStudioScreen
import com.example.ui.screens.SpeechEvaluationScreen
import com.example.ui.screens.StoryWorldScreen
import com.example.ui.theme.MeebaSpeakTheme
import com.example.viewmodel.MeebaViewModel
import com.example.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class ChildTab(val labelRes: Int) {
    HOME(R.string.nav_child_home),
    LEARN(R.string.nav_child_learn),
    PRACTICE(R.string.nav_child_practice),
    PROGRESS(R.string.nav_child_progress),
    REWARDS(R.string.nav_child_rewards)
}

private enum class ParentTab(val labelRes: Int) {
    LEARNERS(R.string.nav_learners),
    MISSIONS(R.string.nav_missions),
    EVALUATE(R.string.nav_evaluate),
    ENGINE(R.string.nav_engine),
    CURRICULUM(R.string.nav_curriculum)
}

private sealed interface AppDestination {
    data object ChildShell : AppDestination
    data class MissionPlayer(val learner: LearnerProfile, val plan: ChildMissionPlan) : AppDestination
    data class Studio(val learner: LearnerProfile, val plan: ChildMissionPlan?) : AppDestination
    data object ParentHub : AppDestination
    data object ParentTools : AppDestination
    data class AddEditLearner(val existing: LearnerProfile?) : AppDestination
    data class LearnerDetail(val learnerId: String) : AppDestination
    data class ReportDetail(val learnerName: String, val report: IntelligenceReport) : AppDestination
    data class MissionDetail(val learnerName: String, val mission: DailyMission) : AppDestination
    data class EvaluationDetail(val learnerName: String, val evaluation: SpeechEvaluation) : AppDestination
    data class SpeakingCoach(
        val learner: LearnerProfile,
        val missionTopic: String? = null,
        val missionContext: String = "",
        val returnToChild: Boolean = true
    ) : AppDestination
    data class RolePlay(
        val learner: LearnerProfile,
        val roleId: AIRoleId,
        val topic: String,
        val objective: String,
        val skillDomain: SkillDomainId,
        val language: String = learner.preferredLanguage,
        val missionContext: String = ""
    ) : AppDestination
    data class StoryWorld(
        val learner: LearnerProfile,
        val initialStoryId: String? = null
    ) : AppDestination
    data class RealLife(
        val learner: LearnerProfile,
        val topic: String
    ) : AppDestination
    data class ProgressIntelligence(val learnerId: String) : AppDestination
    data class ProgressDetail(val learnerName: String, val report: ProgressReport) : AppDestination
    data object SafetyGuard : AppDestination
    data class CoachV2(val learner: LearnerProfile) : AppDestination
}

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_OPEN_AVATAR_V2 = "open_avatar_v2"
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI, ViewModels, or Firebase operations.
        configureAppCheck(this, intent)

        // Refresh the remote 3D avatar rollout flag (release stays false unless enabled remotely).
        com.example.avatar.CoachAvatarFeatureGate.refreshRemoteFlag()

        // Purge any orphaned temporary local recordings older than 24 hours.
        SpeakingAudioRecorder.purgeStaleRecordings(this)

        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = androidx.activity.SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        setContent {
            MeebaSpeakTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppContent()
                }
            }
        }
    }
}

@Composable
private fun AppContent() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val context = LocalContext.current
    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = {
                val signedIn = Firebase.auth.currentUser
                if (signedIn != null) {
                    ParentAccessGate.markGuardianVerifiedForUid(context, signedIn.uid)
                }
                currentUser = signedIn
            }
        )
    } else {
        // Key composition AND ViewModel by authenticated UID to isolate state across account switches.
        key(user.uid) {
            AuthenticatedMeebaApp(
                currentUserId = user.uid,
                userDisplayName = user.displayName
            )
        }
    }
}

@Composable
private fun AuthenticatedMeebaApp(
    currentUserId: String,
    userDisplayName: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: MeebaViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                MeebaViewModel(
                    repository = MeebaRepository(db),
                    engine = LearnerIntelligenceEngine(),
                    missionEngine = DailyMissionDesignerEngine(),
                    evalEngine = SpeechEvaluationEngine(),
                    coachEngine = SpeakingCoachEngine(),
                    progressEngine = ProgressIntelligenceEngine(),
                    safetyEngine = ChildSafetyGuardEngine(),
                    currentUserId = currentUserId,
                    safetyCoordinator = com.example.data.SafetyEventCoordinator(
                        notificationDispatcher = com.example.data.AndroidSafetyNotificationDispatcher(app)
                    ),
                    liveRoleEngine = com.example.ai.LiveRoleConversationEngine(
                        audioTransport = com.example.audio.LiveAudioDuplexController(app)
                    )
                )
            }
        }
    )

    val learnersState by viewModel.learnersState.collectAsStateWithLifecycle()
    val selectedLearnerId by viewModel.selectedLearnerId.collectAsStateWithLifecycle()
    val evidenceState by viewModel.activeEvidenceState.collectAsStateWithLifecycle()
    val reportsState by viewModel.activeReportsState.collectAsStateWithLifecycle()
    val missionsState by viewModel.activeMissionsState.collectAsStateWithLifecycle()
    val evaluationsState by viewModel.activeEvaluationsState.collectAsStateWithLifecycle()
    val coachSessionsState by viewModel.activeCoachSessionsState.collectAsStateWithLifecycle()
    val progressReportsState by viewModel.activeProgressReportsState.collectAsStateWithLifecycle()
    val safetyAuditLogsState by viewModel.safetyAuditLogsState.collectAsStateWithLifecycle()
    val guardianPreferences by viewModel.guardianPreferencesState.collectAsStateWithLifecycle()
    val guardianPreferencesError by viewModel.guardianPreferencesError.collectAsStateWithLifecycle()
    val engineState by viewModel.engineState.collectAsStateWithLifecycle()
    val missionGenState by viewModel.missionGenState.collectAsStateWithLifecycle()
    val evalRunState by viewModel.evalRunState.collectAsStateWithLifecycle()
    val coachSessionState by viewModel.coachSessionState.collectAsStateWithLifecycle()
    val roleSessionState by viewModel.roleSessionState.collectAsStateWithLifecycle()
    val liveSessionState by viewModel.liveSessionState.collectAsStateWithLifecycle()
    val studioFlowState by viewModel.studioFlowState.collectAsStateWithLifecycle()
    val progressRunState by viewModel.progressRunState.collectAsStateWithLifecycle()
    val safetyCheckState by viewModel.safetyCheckState.collectAsStateWithLifecycle()
    val prefillMission by viewModel.prefillMissionForEval.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    val recentDiagnostics by viewModel.recentDiagnostics.collectAsStateWithLifecycle()
    val latestDiagnostic by viewModel.latestDiagnostic.collectAsStateWithLifecycle()
    val appCheckStatus by viewModel.appCheckStatus.collectAsStateWithLifecycle()
    val remoteConfig by com.example.config.RemoteAppConfigStore.snapshotFlow.collectAsStateWithLifecycle()

    val remoteConfigRepo = remember(context, currentUserId) {
        val dbId = context.getString(R.string.firestore_database_id)
        com.example.config.RemoteAppConfigRepository(FirebaseFirestore.getInstance(dbId))
    }
    DisposableEffect(currentUserId, remoteConfigRepo) {
        remoteConfigRepo.startSyncIfSignedIn(expectedUid = currentUserId)
        onDispose {
            remoteConfigRepo.stopSync()
        }
    }

    LaunchedEffect(
        currentUserId,
        GuardianConsentPolicy.isAiProcessingAllowed(guardianPreferences),
        guardianPreferences.safeguardingAlertsEnabled
    ) {
        if (GuardianConsentPolicy.isAiProcessingAllowed(guardianPreferences) && guardianPreferences.safeguardingAlertsEnabled) {
            runCatching {
                com.google.firebase.messaging.FirebaseMessaging.getInstance().token
                    .addOnSuccessListener { token ->
                        if (!token.isNullOrBlank()) {
                            viewModel.syncFcmToken(token)
                        }
                    }
            }
        }
    }

    var childTab by remember { mutableStateOf(ChildTab.HOME) }
    var parentTab by remember { mutableStateOf(ParentTab.LEARNERS) }
    var destination by remember { mutableStateOf<AppDestination>(AppDestination.ChildShell) }

    val snackbarHostState = remember { SnackbarHostState() }

    // One-time parent verification per signed-in UID: stays active across background/restart
    // and normal Parent Hub / Safety Guard actions. Parent verification is asked during Sign Out.
    var isGuardianVerified by remember(context, currentUserId) {
        mutableStateOf(ParentAccessGate.isGuardianVerifiedForUid(context, currentUserId))
    }
    var isVerifyingParent by remember { mutableStateOf(false) }
    var showSignOutConfirmDialog by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                isVerifyingParent = false
                viewModel.stopLiveOnBackground()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun requireParentAccess(forceFresh: Boolean = false, onVerified: () -> Unit) {
        if (!forceFresh && isGuardianVerified) {
            onVerified()
            return
        }
        if (isVerifyingParent) return
        val activity = context.findHostActivity()
        if (activity == null) {
            scope.launch {
                snackbarHostState.showSnackbar("Could not open parent account verification.")
            }
            return
        }
        isVerifyingParent = true
        scope.launch {
            try {
                val res = ParentAccessGate.reauthenticateGuardianWithGoogle(activity, credentialManager)
                res.onSuccess {
                    ParentAccessGate.markGuardianVerifiedForUid(context, currentUserId)
                    isGuardianVerified = true
                    onVerified()
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(
                        err.localizedMessage ?: "Parent Google account verification required."
                    )
                }
            } finally {
                isVerifyingParent = false
            }
        }
    }

    fun performVerifiedSignOut() {
        requireParentAccess(forceFresh = true) {
            ParentAccessGate.clearGuardianVerification(context)
            isGuardianVerified = false
            SpeakingAudioRecorder.clearAllLocalRecordings(context)
            remoteConfigRepo.stopSync()
            com.example.config.RemoteAppConfigStore.resetToBundledDefaults()
            signOutFromGoogle(credentialManager, scope)
        }
    }

    if (showSignOutConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirmDialog = false },
            title = { Text("Parent Sign-Out Verification") },
            text = {
                Text(
                    "Confirm with your Google parent account to sign out of Meeba Speak. Local voice recordings on this device will be cleared."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutConfirmDialog = false
                        performVerifiedSignOut()
                    },
                    modifier = Modifier.testTag("confirm_parent_sign_out_button")
                ) {
                    Text("Verify & Sign Out")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    LaunchedEffect(actionMessage) {
        val msg = actionMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    val learnersList = (learnersState as? UiState.Success)?.data ?: emptyList()
    val activeLearner = learnersList.firstOrNull { it.id == selectedLearnerId } ?: learnersList.firstOrNull()
    var handledCoachV2LaunchIntent by remember { mutableStateOf(false) }
    LaunchedEffect(activeLearner?.id, handledCoachV2LaunchIntent) {
        if (BuildConfig.DEBUG && !handledCoachV2LaunchIntent && activeLearner != null) {
            val intent = context.findHostActivity()?.intent
            val openV2 = intent?.getBooleanExtra(MainActivity.EXTRA_OPEN_AVATAR_V2, false) == true
            if (openV2) {
                handledCoachV2LaunchIntent = true
                destination = AppDestination.CoachV2(activeLearner)
            }
        }
    }
    val missionsList = (missionsState as? UiState.Success)?.data ?: emptyList()
    val evaluationsList = (evaluationsState as? UiState.Success)?.data ?: emptyList()
    val coachList = (coachSessionsState as? UiState.Success)?.data ?: emptyList()
    val evidenceList = (evidenceState as? UiState.Success)?.data ?: emptyList()
    val unifiedReport = remember(activeLearner?.id, activeLearner?.ageBand, missionsList, evaluationsList, coachList, evidenceList) {
        activeLearner?.let { learner ->
            UnifiedProgressEngine.analyze(
                learner = learner,
                missions = missionsList,
                evaluations = evaluationsList,
                coachSessions = coachList,
                evidenceEntries = evidenceList
            )
        }
    }
    val storyCatalog = remember(context) { StoryWorldRepository.load(context) }
    val passport = remember(activeLearner?.id, unifiedReport, missionsList, evaluationsList, coachList, evidenceList) {
        val learner = activeLearner
        val report = unifiedReport
        if (learner != null && report != null) {
            CommunicationGrowthPassportBuilder.build(
                learner = learner,
                missions = missionsList,
                evaluations = evaluationsList,
                coachSessions = coachList,
                evidenceEntries = evidenceList,
                unifiedReport = report
            )
        } else null
    }
    val weeklyPlan7 = remember(activeLearner?.id, passport, unifiedReport, storyCatalog) {
        val learner = activeLearner
        val p = passport
        val r = unifiedReport
        if (learner != null && p != null && r != null) {
            WeeklyLearningPlanGenerator.generate(learner, p, r, storyCatalog)
        } else null
    }
    val dailyJourney = remember(activeLearner?.id, activeLearner?.ageBand, unifiedReport) {
        activeLearner?.let { learner ->
            DailyVoiceJourneyCoordinator.buildDailyJourney(
                learner = learner,
                priorityWeakDomain = unifiedReport?.weeklyPlan?.targetSkillDomain,
                recentRolesUsed = unifiedReport?.recentRolesUsed ?: emptyList()
            )
        }
    }

    // Ensure a learner is always selected once loaded so Firestore listeners stay warm.
    LaunchedEffect(learnersList, selectedLearnerId) {
        if (activeLearner != null && selectedLearnerId != activeLearner.id) {
            viewModel.selectLearner(activeLearner.id)
        }
    }

    if (com.example.config.RemoteAppConfigPolicy.isMaintenanceBlocking(remoteConfig.global)) {
        RemoteConfigGateScreen(
            title = "Short Maintenance Break",
            message = com.example.config.RemoteAppConfigPolicy.maintenanceMessage(remoteConfig.global),
            onSignOut = {
                scope.launch {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                        ParentAccessGate.clearGuardianVerification(context)
                        remoteConfigRepo.stopSync()
                        com.example.config.RemoteAppConfigStore.resetToBundledDefaults()
                        Firebase.auth.signOut()
                    }
                }
            }
        )
        return
    }
    if (!com.example.config.RemoteAppConfigPolicy.isAppVersionSupported(BuildConfig.VERSION_CODE, remoteConfig.global)) {
        RemoteConfigGateScreen(
            title = "Update Required",
            message = "Please update Meeba Speak to the latest version (build ${remoteConfig.global.minSupportedVersionCode}+) to keep practicing safely.",
            onSignOut = {
                scope.launch {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                        ParentAccessGate.clearGuardianVerification(context)
                        remoteConfigRepo.stopSync()
                        com.example.config.RemoteAppConfigStore.resetToBundledDefaults()
                        Firebase.auth.signOut()
                    }
                }
            }
        )
        return
    }

    when (val dest = destination) {
        is AppDestination.MissionPlayer -> {
            ChildMissionPlayerScreen(
                learner = dest.learner,
                plan = dest.plan,
                onBack = { destination = AppDestination.ChildShell },
                onOpenSpeakingStudio = { plan ->
                    viewModel.resetStudioFlow()
                    destination = AppDestination.Studio(dest.learner, plan)
                },
                onOpenSpeakingCoach = { plan ->
                    viewModel.resetCoachSession()
                    destination = AppDestination.SpeakingCoach(
                        learner = dest.learner,
                        missionTopic = plan.title,
                        missionContext = plan.instructions,
                        returnToChild = true
                    )
                }
            )
        }

        is AppDestination.Studio -> {
            SpeakingStudioScreen(
                learner = dest.learner,
                missionPlan = dest.plan,
                studioFlowState = studioFlowState,
                aiConsentGranted = GuardianConsentPolicy.isAiProcessingAllowed(guardianPreferences),
                onBack = {
                    viewModel.resetStudioFlow()
                    destination = AppDestination.ChildShell
                },
                onTranscribeAudio = { file, language, features ->
                    viewModel.transcribeStudioAudio(dest.learner, file, language, features)
                },
                onSubmitTranscript = { transcript, features, language ->
                    viewModel.evaluateStudioTranscript(
                        learner = dest.learner,
                        missionPlan = dest.plan,
                        transcript = transcript,
                        audioFeatures = features,
                        language = language
                    )
                },
                onResetFlow = viewModel::resetStudioFlow,
                onOpenParentSafety = {
                    requireParentAccess { destination = AppDestination.SafetyGuard }
                }
            )
        }

        AppDestination.ParentHub -> {
            if (!isGuardianVerified) {
                LaunchedEffect(Unit) {
                    destination = AppDestination.ChildShell
                }
            } else {
                ParentHubScreen(
                    userDisplayName = userDisplayName,
                    learners = learnersList,
                    activeLearner = activeLearner,
                    onBackToChildView = {
                        destination = AppDestination.ChildShell
                    },
                onOpenLearners = {
                    parentTab = ParentTab.LEARNERS
                    destination = AppDestination.ParentTools
                },
                onOpenMissionDesigner = {
                    parentTab = ParentTab.MISSIONS
                    destination = AppDestination.ParentTools
                },
                onOpenManualEvaluation = {
                    parentTab = ParentTab.EVALUATE
                    destination = AppDestination.ParentTools
                },
                onOpenIntelligenceEngine = {
                    parentTab = ParentTab.ENGINE
                    destination = AppDestination.ParentTools
                },
                onOpenProgressReports = {
                    if (activeLearner != null) {
                        destination = AppDestination.ProgressIntelligence(activeLearner.id)
                    } else {
                        parentTab = ParentTab.LEARNERS
                        destination = AppDestination.ParentTools
                    }
                },
                onOpenCurriculumGuide = {
                    parentTab = ParentTab.CURRICULUM
                    destination = AppDestination.ParentTools
                },
                onOpenSafetyGuard = { destination = AppDestination.SafetyGuard },
                    onSignOut = {
                        showSignOutConfirmDialog = true
                    },
                    unifiedReport = unifiedReport,
                    weeklyPlan7 = weeklyPlan7,
                    storiesExploredCount = passport?.storiesExploredIds?.size ?: 0,
                    classroomChallengesConfirmed = passport?.classroomChallengesConfirmed ?: 0,
                    latestDiagnostic = latestDiagnostic
                )
            }
        }

        is AppDestination.AddEditLearner -> {
            AddEditLearnerScreen(
                existingLearner = dest.existing,
                isSaving = isSaving,
                onBack = {
                    destination = if (dest.existing != null) {
                        AppDestination.LearnerDetail(dest.existing.id)
                    } else if (learnersList.isEmpty()) {
                        AppDestination.ChildShell
                    } else {
                        AppDestination.ParentTools
                    }
                },
                onSave = { name, band, grade, lang, bilingualNote, interests, baseline, contexts, listening, comfort ->
                    viewModel.saveLearner(
                        existingLearnerId = dest.existing?.id,
                        displayName = name,
                        ageBand = band,
                        grade = grade,
                        preferredLanguage = lang,
                        bilingualBalanceNote = bilingualNote,
                        interests = interests,
                        baselineSummary = baseline,
                        baselineContexts = contexts,
                        baselineListeningNote = listening,
                        baselineComfortNote = comfort,
                        onSaved = { savedId ->
                            viewModel.selectLearner(savedId)
                            destination = if (dest.existing != null) {
                                AppDestination.LearnerDetail(savedId)
                            } else {
                                AppDestination.ChildShell
                            }
                        }
                    )
                }
            )
        }

        is AppDestination.LearnerDetail -> {
            val learner = learnersList.firstOrNull { it.id == dest.learnerId }
            if (learner == null) {
                destination = AppDestination.ParentTools
            } else {
                LaunchedEffect(learner.id) { viewModel.selectLearner(learner.id) }
                LearnerDetailScreen(
                    learner = learner,
                    evidenceState = evidenceState,
                    reportsState = reportsState,
                    isSaving = isSaving,
                    onBack = { destination = AppDestination.ParentTools },
                    onEditProfile = { destination = AppDestination.AddEditLearner(learner) },
                    onDeleteProfile = {
                        viewModel.deleteLearner(learner.id) {
                            destination = if (learnersList.size <= 1) AppDestination.ChildShell else AppDestination.ParentTools
                        }
                    },
                    onRunEngine = {
                        viewModel.selectLearner(learner.id)
                        parentTab = ParentTab.ENGINE
                        destination = AppDestination.ParentTools
                    },
                    onOpenCoach = {
                        viewModel.resetCoachSession()
                        destination = AppDestination.SpeakingCoach(learner = learner, returnToChild = false)
                    },
                    onOpenProgress = {
                        viewModel.selectLearner(learner.id)
                        destination = AppDestination.ProgressIntelligence(learner.id)
                    },
                    onAddEvidence = { src, title, ctx, lang, fact, note, dateLabel, onSaved ->
                        viewModel.addEvidence(
                            learnerId = learner.id,
                            sourceType = src,
                            title = title,
                            context = ctx,
                            languageUsed = lang,
                            observedFact = fact,
                            parentNote = note,
                            activityDateLabel = dateLabel,
                            onSaved = onSaved
                        )
                    },
                    onDeleteEvidence = { entry ->
                        viewModel.deleteEvidence(learner.id, entry.id, learner.evidenceCount)
                    },
                    onOpenReport = { report ->
                        destination = AppDestination.ReportDetail(learner.displayName, report)
                    }
                )
            }
        }

        is AppDestination.ReportDetail -> {
            val targetLearner = learnersList.firstOrNull { it.id == dest.report.learnerId }
            ReportDetailScreen(
                learnerName = dest.learnerName,
                report = dest.report,
                onBack = {
                    destination = if (targetLearner != null) {
                        AppDestination.LearnerDetail(targetLearner.id)
                    } else {
                        AppDestination.ParentTools
                    }
                },
                onDeleteReport = {
                    viewModel.deleteReport(
                        learnerId = dest.report.learnerId,
                        reportId = dest.report.id,
                        currentCount = targetLearner?.reportCount ?: 1L
                    ) {
                        destination = if (targetLearner != null) {
                            AppDestination.LearnerDetail(targetLearner.id)
                        } else {
                            AppDestination.ParentTools
                        }
                    }
                },
                onNotify = {}
            )
        }

        is AppDestination.MissionDetail -> {
            val liveMission = missionsList.firstOrNull { it.id == dest.mission.id } ?: dest.mission
            MissionDetailScreen(
                learnerName = dest.learnerName,
                mission = liveMission,
                onBack = { destination = AppDestination.ParentTools },
                onToggleCompleted = { nextCompleted ->
                    viewModel.toggleMissionCompleted(
                        learnerId = liveMission.learnerId,
                        missionId = liveMission.id,
                        completed = nextCompleted
                    )
                },
                onEvaluateMission = {
                    viewModel.selectLearner(liveMission.learnerId)
                    viewModel.setPrefillMissionForEval(liveMission)
                    parentTab = ParentTab.EVALUATE
                    destination = AppDestination.ParentTools
                },
                onPracticeWithCoach = {
                    val learner = learnersList.firstOrNull { it.id == liveMission.learnerId }
                    if (learner != null) {
                        viewModel.resetCoachSession()
                        destination = AppDestination.SpeakingCoach(
                            learner = learner,
                            missionTopic = liveMission.title,
                            missionContext = liveMission.instructions,
                            returnToChild = false
                        )
                    }
                },
                onDeleteMission = {
                    viewModel.deleteMission(liveMission.learnerId, liveMission.id) {
                        destination = AppDestination.ParentTools
                    }
                }
            )
        }

        is AppDestination.SpeakingCoach -> {
            SpeakingCoachScreen(
                learner = dest.learner,
                missionTopic = dest.missionTopic,
                sessionState = coachSessionState,
                onBack = {
                    viewModel.resetCoachSession()
                    destination = if (dest.returnToChild) AppDestination.ChildShell else AppDestination.ParentTools
                },
                onStartSession = { topic, language ->
                    viewModel.startCoachSession(
                        learner = dest.learner,
                        topic = topic,
                        language = language,
                        missionContext = dest.missionContext
                    )
                },
                onSubmitReply = { reply ->
                    viewModel.submitCoachReply(dest.learner, reply)
                },
                onResetSession = viewModel::resetCoachSession,
                aiConsentGranted = GuardianConsentPolicy.isAiProcessingAllowed(guardianPreferences),
                liveSessionState = liveSessionState,
                onStartLiveSession = { topic, language ->
                    viewModel.startLiveCoachSession(
                        learner = dest.learner,
                        topic = topic,
                        language = language,
                        missionContext = dest.missionContext
                    )
                },
                onToggleLiveMute = viewModel::toggleLiveMicMute,
                onInterruptLiveAi = viewModel::interruptLiveAi,
                onFinishLiveSession = { viewModel.finishLiveCoachSession(dest.learner) },
                onStopLiveOnBackground = viewModel::stopLiveOnBackground,
                onSwitchFromLiveToText = viewModel::stopLiveForModeSwitch,
                onOpenParentSafety = {
                    requireParentAccess { destination = AppDestination.SafetyGuard }
                },
                livePlaybackMonitor = viewModel.livePlaybackAudioMonitor()
            )
        }

        is AppDestination.RolePlay -> {
            val stage = CurriculumStageConfig.stageForBand(dest.learner.ageBand)
            if (!AIRoleRegistry.isRoleAvailableForStage(dest.roleId, stage)) {
                LaunchedEffect(dest.learner.id, dest.roleId, dest.learner.ageBand) {
                    viewModel.resetRoleSession()
                    destination = AppDestination.ChildShell
                }
            } else {
            val effectiveLanguage = dest.language.ifBlank { dest.learner.preferredLanguage }
            LaunchedEffect(
                dest.learner.id,
                effectiveLanguage,
                dest.roleId,
                dest.topic,
                dest.objective,
                dest.skillDomain,
                dest.missionContext
            ) {
                val current = roleSessionState
                if (current == null ||
                    current.roleId != dest.roleId ||
                    current.topic != dest.topic ||
                    current.targetSkillDomain != dest.skillDomain ||
                    current.language != effectiveLanguage ||
                    current.missionContext != dest.missionContext.trim()
                ) {
                    viewModel.prepareRoleSession(
                        roleId = dest.roleId,
                        topic = dest.topic,
                        learningObjective = dest.objective,
                        targetSkillDomain = dest.skillDomain,
                        language = effectiveLanguage,
                        missionContext = dest.missionContext,
                        ageBand = dest.learner.ageBand
                    )
                }
            }
            val activeSession = roleSessionState ?: remember(
                dest.roleId,
                dest.topic,
                dest.objective,
                dest.skillDomain,
                effectiveLanguage,
                dest.missionContext
            ) {
                AIRoleSessionManager.beginSession(
                    roleId = dest.roleId,
                    topic = dest.topic,
                    learningObjective = dest.objective,
                    targetSkillDomain = dest.skillDomain,
                    language = effectiveLanguage,
                    missionContext = dest.missionContext
                )
            }
            val nextRotationRole = remember(dest.roleId, dest.learner.ageBand, unifiedReport) {
                unifiedReport?.weeklyPlan?.rotationPlan?.steps
                    ?.mapNotNull { it.roleId }
                    ?.firstOrNull { it != dest.roleId && AIRoleRegistry.isRoleAvailableForStage(it, stage) }
                    ?: AIRoleRegistry.rolesForStage(stage)
                        .map { it.id }
                        .firstOrNull { it != dest.roleId }
            }
            RolePlaySessionScreen(
                learner = dest.learner,
                session = activeSession,
                aiConsentGranted = GuardianConsentPolicy.isAiProcessingAllowed(guardianPreferences),
                onBack = {
                    viewModel.resetRoleSession()
                    destination = AppDestination.ChildShell
                },
                onStartTurn = { viewModel.startRoleTurn(dest.learner, dest.missionContext) },
                onSubmitReply = { reply -> viewModel.submitRoleReply(dest.learner, reply, dest.missionContext) },
                onTranscribeVoiceNote = { file, lang, onText, onErr ->
                    viewModel.transcribeVoiceNoteForRole(dest.learner, file, lang, onText, onErr)
                },
                onPause = viewModel::pauseRoleSession,
                onResume = viewModel::resumeRoleSession,
                onSkip = { viewModel.skipRoleTurn(dest.learner) },
                onRepeat = viewModel::repeatRoleTurn,
                onFinishEarly = { viewModel.finishRoleSessionEarly(dest.learner) },
                onOpenParentSafety = {
                    requireParentAccess { destination = AppDestination.SafetyGuard }
                },
                onStartNextRole = { nextRole ->
                    if (AIRoleRegistry.isRoleAvailableForStage(nextRole, stage)) {
                        val plan = unifiedReport?.weeklyPlan?.rotationPlan
                        val nextDef = AIRoleRegistry.roleById(nextRole)
                        val nextDomain = nextDef.primarySkillDomains.firstOrNull() ?: dest.skillDomain
                        val nextTopic = plan?.topic ?: dest.topic
                        val nextObjective = plan?.learningObjective
                            ?: "Practise ${nextDomain.label} with ${nextDef.id.shortBadge}."
                        viewModel.resetRoleSession()
                        destination = AppDestination.RolePlay(
                            learner = dest.learner,
                            roleId = nextRole,
                            topic = nextTopic,
                            objective = nextObjective,
                            skillDomain = nextDomain,
                            language = effectiveLanguage
                        )
                    }
                },
                nextRecommendedRole = nextRotationRole,
                liveSessionState = liveSessionState,
                onStartLiveSession = { viewModel.startLiveRoleSession(dest.learner, dest.missionContext) },
                onToggleLiveMute = viewModel::toggleLiveMicMute,
                onInterruptLiveAi = viewModel::interruptLiveAi,
                onFinishLiveSession = { viewModel.finishLiveRoleSession(dest.learner) },
                onStopLiveOnBackground = viewModel::stopLiveOnBackground,
                onSwitchFromLiveToTurnBased = viewModel::stopLiveForModeSwitch,
                livePlaybackMonitor = viewModel.livePlaybackAudioMonitor()
            )
            }
        }

        is AppDestination.StoryWorld -> {
            StoryWorldScreen(
                learner = dest.learner,
                catalog = storyCatalog,
                initialStoryId = dest.initialStoryId,
                exploredStoryIds = passport?.storiesExploredIds ?: emptySet(),
                aiConsentGranted = GuardianConsentPolicy.isAiProcessingAllowed(guardianPreferences),
                onBack = { destination = AppDestination.ChildShell },
                onLaunchRoleForStory = { roleId, topic, objective, domain ->
                    val storyStage = CurriculumStageConfig.stageForBand(dest.learner.ageBand)
                    if (AIRoleRegistry.isRoleAvailableForStage(roleId, storyStage)) {
                        viewModel.prepareRoleSession(
                            roleId = roleId,
                            topic = topic,
                            learningObjective = objective,
                            targetSkillDomain = domain,
                            language = dest.learner.preferredLanguage,
                            ageBand = dest.learner.ageBand
                        )
                        destination = AppDestination.RolePlay(
                            learner = dest.learner,
                            roleId = roleId,
                            topic = topic,
                            objective = objective,
                            skillDomain = domain,
                            language = dest.learner.preferredLanguage
                        )
                    }
                },
                onLaunchRoleForStoryWithLanguage = { roleId, topic, objective, domain, selectedStoryLanguage ->
                    val storyStage = CurriculumStageConfig.stageForBand(dest.learner.ageBand)
                    if (AIRoleRegistry.isRoleAvailableForStage(roleId, storyStage)) {
                        val resolvedLang = selectedStoryLanguage.ifBlank { dest.learner.preferredLanguage }
                        viewModel.prepareRoleSession(
                            roleId = roleId,
                            topic = topic,
                            learningObjective = objective,
                            targetSkillDomain = domain,
                            language = resolvedLang,
                            ageBand = dest.learner.ageBand
                        )
                        destination = AppDestination.RolePlay(
                            learner = dest.learner,
                            roleId = roleId,
                            topic = topic,
                            objective = objective,
                            skillDomain = domain,
                            language = resolvedLang
                        )
                    }
                },
                onOpenClassroomChallenge = { storyTitle ->
                    destination = AppDestination.RealLife(dest.learner, storyTitle)
                }
            )
        }

        is AppDestination.RealLife -> {
            SpeakInRealLifeScreen(
                learner = dest.learner,
                topic = dest.topic,
                coachSessions = coachList,
                evidenceEntries = evidenceList,
                isSaving = isSaving,
                onBack = { destination = AppDestination.ChildShell },
                onConfirmOfflineChallenge = { contextLabel, note ->
                    viewModel.addEvidence(
                        learnerId = dest.learner.id,
                        sourceType = EvidenceSourceType.PARENT_OBSERVATION,
                        title = ClassroomChallengeEngine.formatEvidenceTitle(dest.topic),
                        context = contextLabel,
                        languageUsed = dest.learner.preferredLanguage,
                        observedFact = note,
                        parentNote = "Verified offline real-world speaking challenge.",
                        activityDateLabel = "Today",
                        onSaved = {}
                    )
                }
            )
        }

        is AppDestination.EvaluationDetail -> {
            EvaluationDetailScreen(
                learnerName = dest.learnerName,
                evaluation = dest.evaluation,
                onBack = { destination = AppDestination.ParentTools },
                onDeleteEvaluation = {
                    viewModel.deleteEvaluation(dest.evaluation.learnerId, dest.evaluation.id) {
                        destination = AppDestination.ParentTools
                    }
                }
            )
        }

        is AppDestination.ProgressIntelligence -> {
            val learner = learnersList.firstOrNull { it.id == dest.learnerId }
            if (learner == null) {
                destination = AppDestination.ParentHub
            } else {
                LaunchedEffect(learner.id) { viewModel.selectLearner(learner.id) }
                ProgressIntelligenceScreen(
                    learner = learner,
                    reportsState = reportsState,
                    evaluationsState = evaluationsState,
                    evidenceState = evidenceState,
                    missionsState = missionsState,
                    coachSessionsState = coachSessionsState,
                    progressReportsState = progressReportsState,
                    progressRunState = progressRunState,
                    onBack = { destination = AppDestination.ParentHub },
                    onGenerateReport = { historyInput ->
                        viewModel.runProgressIntelligence(historyInput) { savedReport ->
                            destination = AppDestination.ProgressDetail(learner.displayName, savedReport)
                        }
                    },
                    onOpenProgressReport = { report ->
                        destination = AppDestination.ProgressDetail(learner.displayName, report)
                    }
                )
            }
        }

        is AppDestination.ProgressDetail -> {
            ProgressDetailScreen(
                learnerName = dest.learnerName,
                report = dest.report,
                onBack = { destination = AppDestination.ProgressIntelligence(dest.report.learnerId) },
                onDeleteReport = {
                    viewModel.deleteProgressReport(dest.report.learnerId, dest.report.id) {
                        destination = AppDestination.ProgressIntelligence(dest.report.learnerId)
                    }
                }
            )
        }

        AppDestination.SafetyGuard -> {
            if (!isGuardianVerified) {
                LaunchedEffect(Unit) {
                    destination = AppDestination.ChildShell
                }
            } else {
                SafetyGuardScreen(
                    safetyCheckState = safetyCheckState,
                    auditLogsState = safetyAuditLogsState,
                    guardianPreferences = guardianPreferences,
                    isBusy = isSaving,
                    onBack = { destination = AppDestination.ParentHub },
                    onRunSafetyCheck = viewModel::runSafetyCheck,
                    onReviewAuditLog = viewModel::reviewSafetyAuditLog,
                    onDeleteAuditLog = viewModel::deleteSafetyAuditLog,
                    onUpdatePreferences = { alerts, summary, consent ->
                        viewModel.updateGuardianPreferences(alerts, summary, consent)
                    },
                    onExportAllData = { onReady ->
                        viewModel.exportAllAccountData(onReady)
                    },
                    onPurgeExpiredLogs = viewModel::purgeExpiredSafetyLogs,
                    onRevokeConsentAndDeleteAll = {
                        SpeakingAudioRecorder.clearAllLocalRecordings(context)
                        viewModel.revokeConsentAndDeleteAllData {
                            destination = AppDestination.ChildShell
                        }
                    },
                    recentDiagnostics = recentDiagnostics,
                    appCheckStatus = appCheckStatus,
                    guardianPreferencesError = guardianPreferencesError,
                    externalSnackbarHostState = snackbarHostState
                )
            }
        }

        is AppDestination.CoachV2 -> {
            if (!BuildConfig.DEBUG) {
                LaunchedEffect(Unit) {
                    destination = AppDestination.ChildShell
                }
            } else {
                com.example.avatarv2.CoachV2Screen(
                    learner = dest.learner,
                    liveSessionState = liveSessionState,
                    aiConsentGranted = GuardianConsentPolicy.isAiProcessingAllowed(guardianPreferences),
                    livePlaybackMonitor = viewModel.livePlaybackAudioMonitor(),
                    onBack = {
                        viewModel.stopLiveOnBackground()
                        destination = AppDestination.ChildShell
                    },
                    onStartLiveSession = { topic, language ->
                        viewModel.startLiveCoachSession(
                            learner = dest.learner,
                            topic = topic,
                            language = language
                        )
                    },
                    onToggleLiveMute = viewModel::toggleLiveMicMute,
                    onInterruptLiveAi = viewModel::interruptLiveAi,
                    onFinishLiveSession = { viewModel.finishLiveCoachSession(dest.learner) },
                    onStopLiveOnBackground = viewModel::stopLiveOnBackground,
                    onSwitchToTurnBased = {
                        viewModel.stopLiveForModeSwitch()
                        viewModel.resetCoachSession()
                        destination = AppDestination.SpeakingCoach(
                            learner = dest.learner,
                            missionTopic = "My School",
                            returnToChild = true
                        )
                    },
                    onOpenParentSafety = {
                        requireParentAccess { destination = AppDestination.SafetyGuard }
                    }
                )
            }
        }

        AppDestination.ChildShell -> {
            // If no learner profile exists yet, keep smooth parent onboarding to add the first child.
            if (activeLearner == null) {
                LearnersHomeScreen(
                    userDisplayName = userDisplayName,
                    learnersState = learnersState,
                    onOpenLearner = { learner ->
                        viewModel.selectLearner(learner.id)
                        destination = AppDestination.ChildShell
                    },
                    onAddLearner = { destination = AppDestination.AddEditLearner(null) },
                    onRunEngineForLearner = { learner ->
                        viewModel.selectLearner(learner.id)
                        destination = AppDestination.ChildShell
                    },
                    onSignOut = {
                        showSignOutConfirmDialog = true
                    }
                )
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useNavRail = maxWidth >= 700.dp
                    val childStage = CurriculumStageConfig.stageForBand(activeLearner.ageBand)
                    val childStageSpec = com.example.ui.designsystem.MeebaAgeTheme.rememberSpec(childStage)
                    val navItems = ChildTab.entries.map { tab ->
                        com.example.ui.designsystem.MeebaNavItemData(
                            key = tab.name,
                            label = stringResource(tab.labelRes),
                            selectedIcon = childTabIcon(tab, true),
                            unselectedIcon = childTabIcon(tab, false),
                            testTag = "child_nav_${tab.name.lowercase()}"
                        )
                    }

                    Scaffold(
                        containerColor = childStageSpec.screenBackground,
                        contentWindowInsets = WindowInsets.safeDrawing,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        floatingActionButton = {
                            if (BuildConfig.DEBUG && childTab == ChildTab.HOME) {
                                ExtendedFloatingActionButton(
                                    onClick = { destination = AppDestination.CoachV2(activeLearner) },
                                    icon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                                    text = { Text("Coach 3D v2") },
                                    modifier = Modifier.testTag("dev_open_coach_v2_fab")
                                )
                            }
                        },
                        bottomBar = {
                            if (!useNavRail) {
                                com.example.ui.designsystem.MeebaChildBottomNavigation(
                                    items = navItems,
                                    selectedKey = childTab.name,
                                    stageSpec = childStageSpec,
                                    onSelect = { key -> childTab = ChildTab.valueOf(key) }
                                )
                            }
                        }
                    ) { innerPadding ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            if (useNavRail) {
                                com.example.ui.designsystem.MeebaChildNavigationRail(
                                    items = navItems,
                                    selectedKey = childTab.name,
                                    stageSpec = childStageSpec,
                                    onSelect = { key -> childTab = ChildTab.valueOf(key) }
                                )
                            }

                            when (childTab) {
                                ChildTab.HOME -> ChildHomeScreen(
                                    learners = learnersList,
                                    activeLearner = activeLearner,
                                    missions = missionsList,
                                    evaluations = evaluationsList,
                                    coachSessions = coachList,
                                    onSelectLearner = viewModel::selectLearner,
                                    onStartMission = { plan ->
                                        destination = AppDestination.MissionPlayer(activeLearner, plan)
                                    },
                                    onOpenStudio = { plan ->
                                        viewModel.resetStudioFlow()
                                        destination = AppDestination.Studio(activeLearner, plan)
                                    },
                                    onOpenCoach = {
                                        viewModel.resetCoachSession()
                                        destination = AppDestination.SpeakingCoach(
                                            learner = activeLearner,
                                            returnToChild = true
                                        )
                                    },
                                    onOpenLearn = { childTab = ChildTab.LEARN },
                                    aiConsentGranted = GuardianConsentPolicy.isAiProcessingAllowed(guardianPreferences),
                                    onOpenParentSafety = {
                                        requireParentAccess { destination = AppDestination.SafetyGuard }
                                    },
                                    onOpenParentHub = {
                                        requireParentAccess {
                                            destination = AppDestination.ParentHub
                                        }
                                    },
                                    unifiedReport = unifiedReport,
                                    onOpenRole = { roleId, topic, objective, domain ->
                                        val homeStage = CurriculumStageConfig.stageForBand(activeLearner.ageBand)
                                        if (AIRoleRegistry.isRoleAvailableForStage(roleId, homeStage)) {
                                            viewModel.prepareRoleSession(
                                                roleId = roleId,
                                                topic = topic,
                                                learningObjective = objective,
                                                targetSkillDomain = domain,
                                                language = activeLearner.preferredLanguage,
                                                ageBand = activeLearner.ageBand
                                            )
                                            destination = AppDestination.RolePlay(
                                                learner = activeLearner,
                                                roleId = roleId,
                                                topic = topic,
                                                objective = objective,
                                                skillDomain = domain,
                                                language = activeLearner.preferredLanguage
                                            )
                                        }
                                    },
                                    dailyJourney = dailyJourney,
                                    onOpenStoryWorld = { storyId ->
                                        destination = AppDestination.StoryWorld(activeLearner, storyId)
                                    },
                                    onOpenRealLife = { topic ->
                                        destination = AppDestination.RealLife(activeLearner, topic)
                                    }
                                )

                                ChildTab.LEARN -> ChildLearnScreen(
                                    learner = activeLearner,
                                    onLaunchMission = { plan ->
                                        destination = AppDestination.MissionPlayer(activeLearner, plan)
                                    },
                                    onOpenCoachWithTopic = { topic ->
                                        viewModel.resetCoachSession()
                                        destination = AppDestination.SpeakingCoach(
                                            learner = activeLearner,
                                            missionTopic = topic,
                                            returnToChild = true
                                        )
                                    },
                                    currentLevel = unifiedReport?.curriculumStatus?.currentLevel
                                        ?: CurriculumLevelId.L1_SPEAK_FREELY,
                                    onOpenRole = { roleId, topic, objective, domain ->
                                        val learnStage = CurriculumStageConfig.stageForBand(activeLearner.ageBand)
                                        if (AIRoleRegistry.isRoleAvailableForStage(roleId, learnStage)) {
                                            viewModel.prepareRoleSession(
                                                roleId = roleId,
                                                topic = topic,
                                                learningObjective = objective,
                                                targetSkillDomain = domain,
                                                language = activeLearner.preferredLanguage,
                                                ageBand = activeLearner.ageBand
                                            )
                                            destination = AppDestination.RolePlay(
                                                learner = activeLearner,
                                                roleId = roleId,
                                                topic = topic,
                                                objective = objective,
                                                skillDomain = domain,
                                                language = activeLearner.preferredLanguage
                                            )
                                        }
                                    },
                                    onOpenStoryWorld = { storyId ->
                                        destination = AppDestination.StoryWorld(activeLearner, storyId)
                                    },
                                    onOpenCoachLesson = { lesson ->
                                        viewModel.resetCoachSession()
                                        destination = AppDestination.SpeakingCoach(
                                            learner = activeLearner,
                                            missionTopic = "${lesson.lessonId}: ${lesson.title}",
                                            missionContext = com.example.data.FoundationCurriculumBatch1.toCoachMissionContext(lesson),
                                            returnToChild = true
                                        )
                                    }
                                )

                                ChildTab.PRACTICE -> SpeakingStudioScreen(
                                    learner = activeLearner,
                                    missionPlan = null,
                                    studioFlowState = studioFlowState,
                                    aiConsentGranted = GuardianConsentPolicy.isAiProcessingAllowed(guardianPreferences),
                                    showBackButton = false,
                                    onBack = {
                                        viewModel.resetStudioFlow()
                                        childTab = ChildTab.HOME
                                    },
                                    onTranscribeAudio = { file, language, features ->
                                        viewModel.transcribeStudioAudio(activeLearner, file, language, features)
                                    },
                                    onSubmitTranscript = { transcript, features, language ->
                                        viewModel.evaluateStudioTranscript(
                                            learner = activeLearner,
                                            missionPlan = null,
                                            transcript = transcript,
                                            audioFeatures = features,
                                            language = language
                                        )
                                    },
                                    onResetFlow = viewModel::resetStudioFlow,
                                    onOpenParentSafety = {
                                        requireParentAccess { destination = AppDestination.SafetyGuard }
                                    }
                                )

                                ChildTab.PROGRESS -> ChildProgressScreen(
                                    learner = activeLearner,
                                    missions = missionsList,
                                    evaluations = evaluationsList,
                                    coachSessions = coachList,
                                    onStartNextMission = {
                                        val plan = com.example.data.ChildMissionSelector.selectTodayMission(
                                            activeLearner,
                                            missionsList,
                                            evaluationsList.size
                                        )
                                        destination = AppDestination.MissionPlayer(activeLearner, plan)
                                    },
                                    unifiedReport = unifiedReport,
                                    passport = passport
                                )

                                ChildTab.REWARDS -> ChildRewardsScreen(
                                    learner = activeLearner,
                                    missions = missionsList,
                                    evaluations = evaluationsList,
                                    coachSessions = coachList
                                )
                            }
                        }
                    }
                }
            }
        }

        AppDestination.ParentTools -> {
            if (!isGuardianVerified) {
                LaunchedEffect(Unit) {
                    destination = AppDestination.ChildShell
                }
            } else {
                BackHandler { destination = AppDestination.ParentHub }
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavRail = maxWidth >= 700.dp

                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    floatingActionButton = {
                        if (parentTab == ParentTab.LEARNERS && learnersList.isNotEmpty()) {
                            ExtendedFloatingActionButton(
                                onClick = { destination = AppDestination.AddEditLearner(null) },
                                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                                text = { Text(stringResource(R.string.add_learner)) },
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.testTag("add_learner_fab")
                            )
                        }
                    },
                    bottomBar = {
                        if (!useNavRail) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                ParentTab.entries.forEach { tab ->
                                    val selected = parentTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { parentTab = tab },
                                        icon = {
                                            Icon(
                                                imageVector = parentTabIcon(tab, selected),
                                                contentDescription = stringResource(tab.labelRes)
                                            )
                                        },
                                        label = { Text(stringResource(tab.labelRes)) },
                                        modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useNavRail) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                NavigationRailItem(
                                    selected = false,
                                    onClick = { destination = AppDestination.ParentHub },
                                    icon = { Icon(Icons.Rounded.Shield, contentDescription = "Parent Hub") },
                                    label = { Text("Hub") }
                                )
                                ParentTab.entries.forEach { tab ->
                                    val selected = parentTab == tab
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { parentTab = tab },
                                        icon = {
                                            Icon(
                                                imageVector = parentTabIcon(tab, selected),
                                                contentDescription = stringResource(tab.labelRes)
                                            )
                                        },
                                        label = { Text(stringResource(tab.labelRes)) }
                                    )
                                }
                            }
                        }

                        when (parentTab) {
                            ParentTab.LEARNERS -> LearnersHomeScreen(
                                userDisplayName = userDisplayName,
                                learnersState = learnersState,
                                onOpenLearner = { learner ->
                                    viewModel.selectLearner(learner.id)
                                    destination = AppDestination.LearnerDetail(learner.id)
                                },
                                onAddLearner = { destination = AppDestination.AddEditLearner(null) },
                                onRunEngineForLearner = { learner ->
                                    viewModel.selectLearner(learner.id)
                                    parentTab = ParentTab.ENGINE
                                },
                                onSignOut = {
                                    showSignOutConfirmDialog = true
                                }
                            )

                            ParentTab.MISSIONS -> DailyMissionScreen(
                                learnersState = learnersState,
                                selectedLearnerId = selectedLearnerId,
                                missionsState = missionsState,
                                missionGenState = missionGenState,
                                onSelectLearner = viewModel::selectLearner,
                                onAddLearner = { destination = AppDestination.AddEditLearner(null) },
                                onDesignMission = { learner, request ->
                                    viewModel.designDailyMission(
                                        learner = learner,
                                        request = request,
                                        onMissionReady = { saved ->
                                            destination = AppDestination.MissionDetail(learner.displayName, saved)
                                        }
                                    )
                                },
                                onToggleCompleted = { mission ->
                                    viewModel.toggleMissionCompleted(
                                        learnerId = mission.learnerId,
                                        missionId = mission.id,
                                        completed = !mission.completed
                                    )
                                },
                                onOpenMission = { mission ->
                                    val learnerName = learnersList.firstOrNull { it.id == mission.learnerId }?.displayName ?: "Learner"
                                    destination = AppDestination.MissionDetail(learnerName, mission)
                                }
                            )

                            ParentTab.EVALUATE -> SpeechEvaluationScreen(
                                learnersState = learnersState,
                                selectedLearnerId = selectedLearnerId,
                                evidenceState = evidenceState,
                                evaluationsState = evaluationsState,
                                evalRunState = evalRunState,
                                prefillMission = prefillMission,
                                onSelectLearner = viewModel::selectLearner,
                                onAddLearner = { destination = AppDestination.AddEditLearner(null) },
                                onClearPrefill = { viewModel.setPrefillMissionForEval(null) },
                                onEvaluate = { learner, request ->
                                    viewModel.evaluateSpeech(
                                        learner = learner,
                                        request = request,
                                        onEvaluationReady = { savedEval ->
                                            destination = AppDestination.EvaluationDetail(learner.displayName, savedEval)
                                        }
                                    )
                                },
                                onOpenEvaluation = { evaluation ->
                                    val learnerName = learnersList.firstOrNull { it.id == evaluation.learnerId }?.displayName ?: "Learner"
                                    destination = AppDestination.EvaluationDetail(learnerName, evaluation)
                                }
                            )

                            ParentTab.ENGINE -> IntelligenceEngineScreen(
                                learnersState = learnersState,
                                selectedLearnerId = selectedLearnerId,
                                evidenceState = evidenceState,
                                reportsState = reportsState,
                                engineState = engineState,
                                onSelectLearner = viewModel::selectLearner,
                                onAddLearner = { destination = AppDestination.AddEditLearner(null) },
                                onRunEngine = { learner, evidence, prevReport ->
                                    viewModel.runIntelligenceEngine(
                                        learner = learner,
                                        evidence = evidence,
                                        previousReport = prevReport,
                                        onReportReady = { report ->
                                            destination = AppDestination.ReportDetail(learner.displayName, report)
                                        }
                                    )
                                },
                                onOpenReport = { report ->
                                    val learnerName = learnersList.firstOrNull { it.id == report.learnerId }?.displayName ?: "Learner"
                                    destination = AppDestination.ReportDetail(learnerName, report)
                                }
                            )

                            ParentTab.CURRICULUM -> CurriculumScreen(
                                onOpenSafetyGuard = { destination = AppDestination.SafetyGuard }
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

private fun childTabIcon(tab: ChildTab, selected: Boolean) = when (tab) {
    ChildTab.HOME -> if (selected) Icons.Rounded.Home else Icons.Outlined.Home
    ChildTab.LEARN -> if (selected) Icons.AutoMirrored.Rounded.MenuBook else Icons.AutoMirrored.Outlined.MenuBook
    ChildTab.PRACTICE -> if (selected) Icons.Rounded.Mic else Icons.Outlined.Mic
    ChildTab.PROGRESS -> if (selected) Icons.Rounded.TrendingUp else Icons.Outlined.TrendingUp
    ChildTab.REWARDS -> if (selected) Icons.Rounded.EmojiEvents else Icons.Outlined.EmojiEvents
}

private fun parentTabIcon(tab: ParentTab, selected: Boolean) = when (tab) {
    ParentTab.LEARNERS -> if (selected) Icons.Rounded.Groups else Icons.Outlined.Groups
    ParentTab.MISSIONS -> if (selected) Icons.Rounded.RocketLaunch else Icons.Outlined.RocketLaunch
    ParentTab.EVALUATE -> if (selected) Icons.Rounded.GraphicEq else Icons.Outlined.GraphicEq
    ParentTab.ENGINE -> if (selected) Icons.Rounded.AutoAwesome else Icons.Outlined.AutoAwesome
    ParentTab.CURRICULUM -> if (selected) Icons.AutoMirrored.Rounded.MenuBook else Icons.AutoMirrored.Outlined.MenuBook
}

@Composable
private fun RemoteConfigGateScreen(
    title: String,
    message: String,
    onSignOut: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(24.dp))
            androidx.compose.material3.OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Sign Out")
            }
        }
    }
}
