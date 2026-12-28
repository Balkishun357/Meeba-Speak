package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WorkOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.config.RemoteAppConfigPolicy
import com.example.config.RemoteAppConfigStore
import com.example.ai.LiveConnectionPhase
import com.example.ai.LiveConversationFeatureGate
import com.example.ai.LiveConversationUiState
import com.example.ai.LiveTranscriptSpeaker
import com.example.audio.RoleTtsSpeaker
import com.example.audio.RoleVoiceCapabilities
import com.example.audio.SpeakingAudioRecorder
import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import com.example.data.CurriculumStageConfig
import com.example.data.LearnerProfile
import com.example.data.RoleSessionPhase
import com.example.data.RoleSessionSnapshot
import com.example.data.SpeakingCoachConstants
import com.example.diagnostics.ErrorOriginContext
import com.example.diagnostics.MeebaDiagnosticException
import com.example.diagnostics.MeebaErrorClassifier
import com.example.ui.components.EditorialBadge
import com.example.ui.components.InlineErrorBanner
import com.example.ui.designsystem.MeebaAgeTheme
import com.example.ui.theme.BilingualBlueBg
import com.example.ui.theme.BilingualBlueFg
import com.example.ui.theme.PracticeCoralBg
import com.example.ui.theme.PracticeCoralFg
import com.example.ui.theme.SoftLavenderBg
import com.example.ui.theme.SoftLavenderFg
import com.example.ui.theme.UnknownAmberBg
import com.example.ui.theme.UnknownAmberFg
import com.example.ui.theme.VerifiedGreenBg
import com.example.ui.theme.VerifiedGreenFg
import java.io.File

fun roleIconFor(roleId: AIRoleId): ImageVector = when (roleId) {
    AIRoleId.COACH -> Icons.Rounded.RecordVoiceOver
    AIRoleId.PAPA_LISTENER -> Icons.Rounded.FamilyRestroom
    AIRoleId.MUMMY_QUESTIONER -> Icons.Rounded.Lightbulb
    AIRoleId.FRIEND -> Icons.Rounded.Forum
    AIRoleId.TEACHER -> Icons.Rounded.School
    AIRoleId.INTERVIEWER -> Icons.Rounded.WorkOutline
    AIRoleId.AUDIENCE -> Icons.Rounded.Groups
    AIRoleId.DEBATE_PARTNER -> Icons.Rounded.Gavel
    AIRoleId.STORYTELLING_COACH -> Icons.Rounded.AutoStories
}

/**
 * Shared interactive Compose screen powering all 9 AI role-play learning experiences.
 *
 * Safety & Honesty Guarantees:
 * - Always displays explicit AI Role-Play Simulation disclosure.
 * - Clearly labels voice mode (Live Preview vs Turn-Based fallback) without overclaiming QA.
 * - Supports Pause, Skip, Repeat, and Finish Early with zero punishment.
 * - Never runs microphone in background (stops immediately on ON_STOP).
 * - Displays full structured end-of-session feedback — never bare "Done".
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RolePlaySessionScreen(
    learner: LearnerProfile,
    session: RoleSessionSnapshot,
    aiConsentGranted: Boolean,
    onBack: () -> Unit,
    onStartTurn: () -> Unit,
    onSubmitReply: (String) -> Unit,
    onTranscribeVoiceNote: (file: File, language: String, onText: (String) -> Unit, onErr: (String) -> Unit) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onSkip: () -> Unit,
    onRepeat: () -> Unit,
    onFinishEarly: () -> Unit,
    onOpenParentSafety: () -> Unit,
    onStartNextRole: ((AIRoleId) -> Unit)? = null,
    nextRecommendedRole: AIRoleId? = null,
    liveSessionState: LiveConversationUiState = LiveConversationUiState(),
    onStartLiveSession: () -> Unit = {},
    onToggleLiveMute: () -> Unit = {},
    onInterruptLiveAi: () -> Unit = {},
    onFinishLiveSession: () -> Unit = {},
    onStopLiveOnBackground: () -> Unit = {},
    onSwitchFromLiveToTurnBased: () -> Unit = onStopLiveOnBackground,
    livePlaybackMonitor: com.example.avatar.PlaybackAudioMonitor? = null
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val remoteSnapshot by RemoteAppConfigStore.snapshotFlow.collectAsStateWithLifecycle()
    val remoteRole = remoteSnapshot.roles[session.roleId]
    val roleDef = remember(session.roleId, remoteSnapshot) { AIRoleRegistry.roleById(session.roleId) }
    val voiceCap = remember(session.roleId, remoteSnapshot) { RoleVoiceCapabilities.reportForRole(session.roleId, ttsReady = true) }
    val effectiveShortBadge = remember(session.roleId, remoteRole) {
        RemoteAppConfigPolicy.effectiveShortBadge(session.roleId, remoteRole)
    }
    val effectiveDisplayNameHindi = remember(session.roleId, remoteRole) {
        RemoteAppConfigPolicy.effectiveDisplayNameHindi(session.roleId, remoteRole)
    }
    val effectiveSimulationLabel = remember(session.roleId, remoteRole) {
        RemoteAppConfigPolicy.effectiveSimulationLabel(session.roleId, remoteRole)
    }

    val ttsSpeaker = remember(context) { RoleTtsSpeaker(context) }
    val audioRecorder = remember(context) { SpeakingAudioRecorder(context) }

    var replyDraft by remember(session.phase, session.questionsAsked.size) { mutableStateOf("") }
    var showHint by remember(session.phase, session.questionsAsked.size) { mutableStateOf(false) }
    var isRecordingVoice by remember { mutableStateOf(false) }
    var isTranscribingVoice by remember { mutableStateOf(false) }
    var voiceStatusMessage by remember { mutableStateOf<String?>(null) }

    val liveMicPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            voiceStatusMessage = null
            onStartLiveSession()
        } else {
            voiceStatusMessage = "Microphone permission wasn't allowed — you can use turn-based practice below."
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val res = audioRecorder.startRecording(
                onInterrupted = { reason ->
                    isRecordingVoice = false
                    audioRecorder.stopAndRelease()
                    voiceStatusMessage = reason
                }
            )
            if (res.isSuccess) {
                isRecordingVoice = true
                voiceStatusMessage = "Recording your voice answer… tap Stop when ready."
            } else {
                val err = res.exceptionOrNull()
                val diag = (err as? MeebaDiagnosticException)?.diagnostic
                    ?: err?.let {
                        MeebaErrorClassifier.classify(
                            it,
                            ErrorOriginContext("SpeakingAudioRecorder", "startRecording")
                        )
                    }
                voiceStatusMessage = diag?.childMessage ?: "Could not start microphone."
            }
        } else {
            voiceStatusMessage = "Microphone permission wasn't allowed — you can type your reply below."
        }
    }

    // Never leave microphone or TTS active in the background.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                if (isRecordingVoice) {
                    audioRecorder.stopAndRelease()
                    isRecordingVoice = false
                }
                ttsSpeaker.stop()
                onStopLiveOnBackground()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            audioRecorder.stopAndRelease()
            ttsSpeaker.shutdown()
            onStopLiveOnBackground()
        }
    }

    // Stop recording or live streaming cleanly if consent is revoked mid-turn.
    LaunchedEffect(aiConsentGranted) {
        if (!aiConsentGranted) {
            if (isRecordingVoice) {
                audioRecorder.stopAndRelease()
                isRecordingVoice = false
            }
            onStopLiveOnBackground()
        }
    }

    val liveEnabledForThisRole = voiceCap.nativeRealtimeAvailable
    val liveActiveForThisRole = liveEnabledForThisRole &&
        liveSessionState.roleId == session.roleId &&
        liveSessionState.isActive
    val effectivePhase = if (liveEnabledForThisRole &&
        liveSessionState.roleId == session.roleId &&
        liveSessionState.phase == LiveConnectionPhase.SAFETY_PAUSE
    ) {
        RoleSessionPhase.SAFETY_PAUSE
    } else {
        session.phase
    }

    val progress = when {
        liveActiveForThisRole -> 0.5f
        effectivePhase == RoleSessionPhase.INTRO -> 0.08f
        effectivePhase == RoleSessionPhase.OPENING_TURN -> 0.36f
        effectivePhase == RoleSessionPhase.FOLLOW_UP_TURN -> 0.68f
        effectivePhase == RoleSessionPhase.PAUSED -> 0.5f
        else -> 1f
    }

    val stageSpec = MeebaAgeTheme.rememberSpec(CurriculumStageConfig.stageForBand(learner.ageBand))

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = roleDef.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${session.targetSkillDomain.code} • ${session.targetSkillDomain.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("role_play_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (session.phase == RoleSessionPhase.OPENING_TURN || session.phase == RoleSessionPhase.FOLLOW_UP_TURN) {
                        IconButton(
                            onClick = onPause,
                            modifier = Modifier.testTag("role_play_pause_button")
                        ) {
                            Icon(Icons.Rounded.Pause, contentDescription = "Pause session")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = stageSpec.screenBackground)
            )
        },
        containerColor = stageSpec.screenBackground
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 660.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Mandatory AI Role-Play Simulation Disclosure Banner
                item {
                    Surface(
                        color = SoftLavenderBg.copy(alpha = 0.78f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("role_play_disclosure_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = SoftLavenderFg,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = effectiveSimulationLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SoftLavenderFg
                                )
                                val transportLabel = when {
                                    liveActiveForThisRole && liveSessionState.phase == LiveConnectionPhase.CONNECTING ->
                                        "Connecting ${voiceCap.modeDisplayLabel}…"
                                    liveActiveForThisRole ->
                                        com.example.data.VoiceTransportMode.GEMINI_LIVE_PREVIEW.displayLabel
                                    effectivePhase == RoleSessionPhase.INTRO ->
                                        voiceCap.modeDisplayLabel
                                    else ->
                                        session.transportMode.displayLabel
                                }
                                Text(
                                    text = transportLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SoftLavenderFg.copy(alpha = 0.85f)
                                )
                                if (liveEnabledForThisRole && effectivePhase == RoleSessionPhase.INTRO && !liveActiveForThisRole) {
                                    Text(
                                        text = "Not connected yet • Turn-Based / Text fallback ready",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SoftLavenderFg.copy(alpha = 0.72f)
                                    )
                                }
                            }
                        }
                    }
                }

                // Consent paused banner if guardian AI processing consent is not granted
                if (!aiConsentGranted) {
                    item {
                        Surface(
                            color = UnknownAmberBg,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Parental AI consent required",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = UnknownAmberFg,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "AI role-play turns are paused until a parent grants consent in Child Safety Guard.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = UnknownAmberFg
                                    )
                                }
                                TextButton(onClick = onOpenParentSafety) {
                                    Text("Parent")
                                }
                            }
                        }
                    }
                }

                // Progress indicator
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${session.topic} • ${session.phase.label}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = "${roleDef.defaultDurationMinutes} min",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(100.dp))
                        )
                    }
                }

                if (session.privacyRedacted || (liveEnabledForThisRole && liveSessionState.privacyRedacted)) {
                    item {
                        Surface(color = UnknownAmberBg, shape = RoundedCornerShape(12.dp)) {
                            Text(
                                text = SpeakingCoachConstants.PRIVACY_REMINDER,
                                style = MaterialTheme.typography.bodySmall,
                                color = UnknownAmberFg,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                val roleError = session.errorMessage
                    ?: liveSessionState.errorMessage.takeIf {
                        liveEnabledForThisRole &&
                            effectivePhase == RoleSessionPhase.INTRO &&
                            liveSessionState.roleId == session.roleId &&
                            !liveActiveForThisRole
                    }
                if (roleError != null) {
                    item { InlineErrorBanner(message = roleError) }
                }

                when (effectivePhase) {
                    RoleSessionPhase.INTRO -> {
                        if (liveActiveForThisRole) {
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                    shape = RoundedCornerShape(24.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("role_play_live_active_card")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            EditorialBadge(
                                                text = when (liveSessionState.phase) {
                                                    LiveConnectionPhase.CONNECTING -> "Connecting…"
                                                    LiveConnectionPhase.AI_SPEAKING -> "AI Speaking…"
                                                    LiveConnectionPhase.LISTENING -> if (liveSessionState.isMicMuted) "Mic Muted" else "Listening…"
                                                    else -> "Live Preview"
                                                },
                                                backgroundColor = BilingualBlueBg,
                                                contentColor = BilingualBlueFg
                                            )
                                            Text(
                                                text = "%d:%02d / 8:00".format(
                                                    liveSessionState.elapsedSeconds / 60,
                                                    liveSessionState.elapsedSeconds % 60
                                                ),
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }
                                        // Shared Meeba AI Coach v2 (meeba_coach_v2.glb), gated by CoachAvatarFeatureGate
                                        com.example.avatarv2.CoachV2RoleSlot(
                                            roleId = session.roleId,
                                            liveState = liveSessionState,
                                            aiConsentGranted = aiConsentGranted,
                                            playbackMonitor = livePlaybackMonitor,
                                            isLiveActive = true,
                                            heroHeight = 244.dp
                                        )
                                        Surface(
                                            color = SoftLavenderBg.copy(alpha = 0.68f),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = LiveConversationFeatureGate.LIVE_AUDIO_SAFETY_DISCLOSURE,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = SoftLavenderFg,
                                                modifier = Modifier.padding(10.dp)
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (liveSessionState.isMicMuted) Icons.Rounded.MicOff else Icons.Rounded.GraphicEq,
                                                contentDescription = if (liveSessionState.isMicMuted) "Mic muted" else "Mic active",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            LinearProgressIndicator(
                                                progress = { if (liveSessionState.isMicMuted) 0f else liveSessionState.micLevel.coerceIn(0f, 1f) },
                                                modifier = Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(100.dp))
                                            )
                                        }
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = "Live Captions",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.secondary
                                                )
                                                liveSessionState.transcriptLines.takeLast(5).forEach { line ->
                                                    val prefix = if (line.speaker == LiveTranscriptSpeaker.AI_ROLE) {
                                                        "$effectiveShortBadge: "
                                                    } else {
                                                        "You: "
                                                    }
                                                    Text("$prefix${line.text}", style = MaterialTheme.typography.bodyMedium)
                                                }
                                                if (liveSessionState.partialAiTranscript.isNotBlank()) {
                                                    Text(
                                                        text = "$effectiveShortBadge: ${liveSessionState.partialAiTranscript}…",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                                if (liveSessionState.partialChildTranscript.isNotBlank()) {
                                                    Text(
                                                        text = "You: ${liveSessionState.partialChildTranscript}…",
                                                        style = MaterialTheme.typography.bodyMedium
                                                    )
                                                }
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = onToggleLiveMute,
                                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("role_play_live_mute_button")
                                            ) {
                                                Icon(
                                                    imageVector = if (liveSessionState.isMicMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(if (liveSessionState.isMicMuted) "Unmute" else "Mute")
                                            }
                                            OutlinedButton(
                                                onClick = onInterruptLiveAi,
                                                enabled = liveSessionState.phase == LiveConnectionPhase.AI_SPEAKING,
                                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("role_play_live_interrupt_button")
                                            ) {
                                                Icon(Icons.Rounded.PanTool, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Interrupt")
                                            }
                                        }
                                        Button(
                                            onClick = onFinishLiveSession,
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("role_play_live_finish_button")
                                        ) {
                                            Text("Finish & Get Feedback")
                                        }
                                        TextButton(
                                            onClick = {
                                                onSwitchFromLiveToTurnBased()
                                                onStartTurn()
                                            },
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                        ) {
                                            Text("Switch to Turn-Based / Text Practice")
                                        }
                                    }
                                }
                            }
                        } else {
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                    shape = RoundedCornerShape(24.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        // Show Meeba AI Coach v2 before Live Voice starts (gated by CoachAvatarFeatureGate)
                                        com.example.avatarv2.CoachV2RoleSlot(
                                            roleId = session.roleId,
                                            liveState = liveSessionState,
                                            aiConsentGranted = aiConsentGranted,
                                            playbackMonitor = livePlaybackMonitor,
                                            isLiveActive = false,
                                            heroHeight = 256.dp
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(54.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = roleIconFor(session.roleId),
                                                    contentDescription = roleDef.title,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(28.dp)
                                                )
                                            }
                                            Column {
                                                Text(
                                                    text = roleDef.title,
                                                    style = MaterialTheme.typography.titleLarge,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = effectiveDisplayNameHindi,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        Text(
                                            text = roleDef.tagline,
                                            style = MaterialTheme.typography.bodyLarge
                                        )
                                        Surface(
                                            color = BilingualBlueBg.copy(alpha = 0.7f),
                                            shape = RoundedCornerShape(14.dp)
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text(
                                                    text = "TODAY'S OBJECTIVE",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = BilingualBlueFg
                                                )
                                                Text(
                                                    text = session.learningObjective,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = BilingualBlueFg
                                                )
                                            }
                                        }
                                        Text(
                                            text = "Take your time. You can pause, skip a question, repeat, or finish early anytime.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (liveEnabledForThisRole) {
                                            Button(
                                                onClick = {
                                                    val hasMic = ContextCompat.checkSelfPermission(
                                                        context,
                                                        Manifest.permission.RECORD_AUDIO
                                                    ) == PackageManager.PERMISSION_GRANTED
                                                    if (hasMic) {
                                                        voiceStatusMessage = null
                                                        onStartLiveSession()
                                                    } else {
                                                        liveMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                                    }
                                                },
                                                enabled = aiConsentGranted && !session.isLoading,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 52.dp)
                                                    .testTag("role_play_start_live_button")
                                            ) {
                                                Icon(Icons.Rounded.Mic, contentDescription = null)
                                                Spacer(Modifier.width(8.dp))
                                                Text("Start Live Voice (Preview)")
                                            }
                                        }
                                        if (!voiceStatusMessage.isNullOrBlank()) {
                                            Text(
                                                text = voiceStatusMessage.orEmpty(),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (liveEnabledForThisRole) {
                                            OutlinedButton(
                                                onClick = onStartTurn,
                                                enabled = aiConsentGranted && !session.isLoading,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 52.dp)
                                                    .testTag("role_play_start_button")
                                            ) {
                                                if (session.isLoading) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(20.dp),
                                                        strokeWidth = 2.dp
                                                    )
                                                } else {
                                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                                    Spacer(Modifier.width(8.dp))
                                                    Text("Start Turn-Based / Text Practice")
                                                }
                                            }
                                        } else {
                                            Button(
                                                onClick = onStartTurn,
                                                enabled = aiConsentGranted && !session.isLoading,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 52.dp)
                                                    .testTag("role_play_start_button")
                                            ) {
                                                if (session.isLoading) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(20.dp),
                                                        strokeWidth = 2.dp,
                                                        color = MaterialTheme.colorScheme.onPrimary
                                                    )
                                                } else {
                                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                                    Spacer(Modifier.width(8.dp))
                                                    Text("Start $effectiveShortBadge Practice")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    RoleSessionPhase.PAUSED -> {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                                    Text("Paused — take a breath", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    Text(
                                        "Your spot is saved. Resume when ready or finish early with zero penalty.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = onResume,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("role_play_resume_button")
                                    ) {
                                        Text("Resume Practice")
                                    }
                                    OutlinedButton(
                                        onClick = onFinishEarly,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        Text("Finish Early")
                                    }
                                }
                            }
                        }
                    }

                    RoleSessionPhase.OPENING_TURN, RoleSessionPhase.FOLLOW_UP_TURN -> {
                        val turn = session.latestTurn
                        if (turn != null) {
                            if (turn.greeting.isNotBlank() || turn.reaction.isNotBlank()) {
                                item {
                                    Surface(
                                        color = VerifiedGreenBg.copy(alpha = 0.7f),
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = turn.reaction.ifBlank { turn.greeting },
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = VerifiedGreenFg,
                                            modifier = Modifier.padding(14.dp)
                                        )
                                    }
                                }
                            }

                            item {
                                Surface(
                                    color = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    shape = RoundedCornerShape(24.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            EditorialBadge(
                                                text = if (session.phase == RoleSessionPhase.OPENING_TURN) "Turn 1 of 2" else "Turn 2 of 2",
                                                backgroundColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.2f),
                                                contentColor = MaterialTheme.colorScheme.onPrimary
                                            )
                                            IconButton(
                                                onClick = {
                                                    ttsSpeaker.speak(
                                                        listOf(turn.reaction.ifBlank { turn.greeting }, turn.question)
                                                            .filter { it.isNotBlank() }
                                                            .joinToString(". "),
                                                        session.language
                                                    )
                                                },
                                                modifier = Modifier.testTag("role_play_listen_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                                    contentDescription = "Read question aloud",
                                                    tint = MaterialTheme.colorScheme.onPrimary
                                                )
                                            }
                                        }
                                        Text(
                                            text = turn.question,
                                            style = MaterialTheme.typography.headlineSmall
                                        )
                                        if (turn.microCoachingTip.isNotBlank()) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.14f),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text(
                                                    text = "Quick tip: ${turn.microCoachingTip}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.padding(10.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (turn.hint.isNotBlank()) {
                                item {
                                    if (!showHint) {
                                        OutlinedButton(
                                            onClick = { showHint = true },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Rounded.Lightbulb, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Need a hint?")
                                        }
                                    } else {
                                        Surface(
                                            color = UnknownAmberBg.copy(alpha = 0.8f),
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = turn.hint,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = UnknownAmberFg,
                                                modifier = Modifier.padding(12.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // Safeguarded turn-by-turn voice input OR typed reply
                            item {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(
                                                onClick = {
                                                    if (isRecordingVoice) {
                                                        val file = audioRecorder.stopRecording()
                                                        isRecordingVoice = false
                                                        if (file != null) {
                                                            isTranscribingVoice = true
                                                            voiceStatusMessage = "Turning your voice into text…"
                                                            onTranscribeVoiceNote(
                                                                file,
                                                                session.language,
                                                                { text ->
                                                                    isTranscribingVoice = false
                                                                    replyDraft = text
                                                                    voiceStatusMessage = "Check your words below, then tap Share Answer."
                                                                },
                                                                { err ->
                                                                    isTranscribingVoice = false
                                                                    voiceStatusMessage = err
                                                                }
                                                            )
                                                        } else {
                                                            voiceStatusMessage = "Clip was too short. Try holding a moment longer or type below."
                                                        }
                                                    } else {
                                                        val hasMic = ContextCompat.checkSelfPermission(
                                                            context,
                                                            Manifest.permission.RECORD_AUDIO
                                                        ) == PackageManager.PERMISSION_GRANTED
                                                        if (hasMic) {
                                                            val res = audioRecorder.startRecording(
                                                                onInterrupted = { reason ->
                                                                    isRecordingVoice = false
                                                                    audioRecorder.stopAndRelease()
                                                                    voiceStatusMessage = reason
                                                                }
                                                            )
                                                            if (res.isSuccess) {
                                                                isRecordingVoice = true
                                                                voiceStatusMessage = "Recording… tap Stop when finished."
                                                            } else {
                                                                voiceStatusMessage = "Microphone unavailable right now."
                                                            }
                                                        } else {
                                                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                                        }
                                                    }
                                                },
                                                enabled = aiConsentGranted && !isTranscribingVoice && !session.isLoading,
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("role_play_voice_button")
                                            ) {
                                                Icon(
                                                    imageVector = if (isRecordingVoice) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                                    contentDescription = null
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(if (isRecordingVoice) "Stop Voice" else "Record Answer")
                                            }
                                            if (isTranscribingVoice) {
                                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                            }
                                        }
                                        if (!voiceStatusMessage.isNullOrBlank()) {
                                            Text(
                                                text = voiceStatusMessage.orEmpty(),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        OutlinedTextField(
                                            value = replyDraft,
                                            onValueChange = { replyDraft = it.take(500) },
                                            label = { Text("Your answer (English, Hindi, or Hinglish)") },
                                            placeholder = { Text("Record above or type your reply here…") },
                                            minLines = 2,
                                            maxLines = 4,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("role_play_reply_input")
                                        )
                                        Button(
                                            onClick = { onSubmitReply(replyDraft.trim()) },
                                            enabled = aiConsentGranted && !session.isLoading && !isRecordingVoice && !isTranscribingVoice,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 50.dp)
                                                .testTag("role_play_send_button")
                                        ) {
                                            if (session.isLoading) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(20.dp),
                                                    strokeWidth = 2.dp,
                                                    color = MaterialTheme.colorScheme.onPrimary
                                                )
                                            } else {
                                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null)
                                                Spacer(Modifier.width(8.dp))
                                                Text(if (replyDraft.isBlank()) "Skip & Continue" else "Share Answer")
                                            }
                                        }
                                    }
                                }
                            }

                            // Non-punitive controls: Repeat, Skip, Finish Early
                            item {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            onRepeat()
                                            ttsSpeaker.speak(turn.question, session.language)
                                        },
                                        label = { Text("Repeat") },
                                        leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                    FilterChip(
                                        selected = false,
                                        onClick = onSkip,
                                        enabled = aiConsentGranted && !session.isLoading,
                                        label = { Text("Skip") },
                                        leadingIcon = { Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                    FilterChip(
                                        selected = false,
                                        onClick = onFinishEarly,
                                        label = { Text("Finish Early") },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                }
                            }
                        }
                    }

                    RoleSessionPhase.REFLECTION_FEEDBACK -> {
                        val fb = session.latestTurn?.feedback
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("role_play_feedback_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = VerifiedGreenFg)
                                        Text(
                                            text = if (fb?.evidenceSufficient == true) {
                                                "$effectiveShortBadge Feedback"
                                            } else {
                                                "Session Wrapped Up"
                                            },
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (fb != null) {
                                        if (fb.whatWentWell.isNotBlank()) {
                                            FeedbackLine("What you did well", fb.whatWentWell)
                                        }
                                        if (fb.priorityImprovement.isNotBlank()) {
                                            FeedbackLine("One priority improvement", fb.priorityImprovement)
                                        }
                                        if (fb.exampleBetterResponse.isNotBlank()) {
                                            Surface(
                                                color = BilingualBlueBg.copy(alpha = 0.7f),
                                                shape = RoundedCornerShape(14.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(12.dp)) {
                                                    Text(
                                                        "Example you can try",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = BilingualBlueFg
                                                    )
                                                    Text(fb.exampleBetterResponse, style = MaterialTheme.typography.bodyMedium, color = BilingualBlueFg)
                                                }
                                            }
                                        }
                                        if (fb.nextPractice.isNotBlank()) {
                                            FeedbackLine("Next short practice", fb.nextPractice)
                                        }
                                        if (fb.encouragement.isNotBlank()) {
                                            Surface(
                                                color = VerifiedGreenBg.copy(alpha = 0.7f),
                                                shape = RoundedCornerShape(14.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = fb.encouragement,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = VerifiedGreenFg,
                                                    modifier = Modifier.padding(12.dp)
                                                )
                                            }
                                        }
                                        if (fb.evidenceNote.isNotBlank()) {
                                            Text(
                                                text = "Evidence note: ${fb.evidenceNote}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (fb.offlineChallenge.isNotBlank()) {
                                            Surface(
                                                color = PracticeCoralBg.copy(alpha = 0.72f),
                                                shape = RoundedCornerShape(16.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(14.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Icon(Icons.Rounded.FamilyRestroom, contentDescription = null, tint = PracticeCoralFg)
                                                        Text(
                                                            "Optional Off-Screen Challenge",
                                                            style = MaterialTheme.typography.titleSmall,
                                                            color = PracticeCoralFg,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                    }
                                                    Text(fb.offlineChallenge, style = MaterialTheme.typography.bodyMedium)
                                                }
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        if (nextRecommendedRole != null && onStartNextRole != null) {
                                            OutlinedButton(
                                                onClick = { onStartNextRole(nextRecommendedRole) },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 50.dp)
                                            ) {
                                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    "Try ${RemoteAppConfigPolicy.effectiveShortBadge(nextRecommendedRole, remoteSnapshot.roles[nextRecommendedRole])}"
                                                )
                                            }
                                        }
                                        Button(
                                            onClick = onBack,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 50.dp)
                                                .testTag("role_play_finish_home_button")
                                        ) {
                                            Text("Back to Home")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    RoleSessionPhase.SAFETY_PAUSE -> {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.HealthAndSafety,
                                            contentDescription = "Trusted adult support",
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.size(28.dp)
                                        )
                                        Text(
                                            text = "Talk to a Trusted Adult",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                    Text(
                                        text = liveSessionState.safetyMessage?.takeIf {
                                            liveEnabledForThisRole && liveSessionState.roleId == session.roleId && it.isNotBlank()
                                        } ?: SpeakingCoachConstants.SAFETY_SUPPORT_MESSAGE,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Button(
                                        onClick = onBack,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
                                    ) {
                                        Text("Close Practice")
                                    }
                                }
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}

@Composable
private fun FeedbackLine(label: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        Text(text = body, style = MaterialTheme.typography.bodyMedium)
    }
}
