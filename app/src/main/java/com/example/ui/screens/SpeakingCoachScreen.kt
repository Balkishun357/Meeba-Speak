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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.config.RemoteAppConfigStore
import com.example.data.AIRoleRegistry
import com.example.ai.LiveConnectionPhase
import com.example.ai.LiveConversationFeatureGate
import com.example.audio.RoleVoiceCapabilities
import com.example.ai.LiveConversationUiState
import com.example.ai.LiveTranscriptSpeaker
import com.example.data.AIRoleId
import com.example.data.CoachStage
import com.example.data.CurriculumStageConfig
import com.example.data.LearnerProfile
import com.example.data.MeebaConstants
import com.example.data.SpeakingCoachConstants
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
import com.example.viewmodel.CoachSessionUiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SpeakingCoachScreen(
    learner: LearnerProfile,
    missionTopic: String?,
    sessionState: CoachSessionUiState,
    onBack: () -> Unit,
    onStartSession: (topic: String, language: String) -> Unit,
    onSubmitReply: (String) -> Unit,
    onResetSession: () -> Unit,
    aiConsentGranted: Boolean = true,
    liveSessionState: LiveConversationUiState = LiveConversationUiState(),
    onStartLiveSession: (topic: String, language: String) -> Unit = { _, _ -> },
    onToggleLiveMute: () -> Unit = {},
    onInterruptLiveAi: () -> Unit = {},
    onFinishLiveSession: () -> Unit = {},
    onStopLiveOnBackground: () -> Unit = {},
    onSwitchFromLiveToText: () -> Unit = onStopLiveOnBackground,
    onOpenParentSafety: () -> Unit = {},
    livePlaybackMonitor: com.example.avatar.PlaybackAudioMonitor? = null
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val remoteSnapshot by RemoteAppConfigStore.snapshotFlow.collectAsStateWithLifecycle()
    val coachRoleDef = remember(remoteSnapshot) { AIRoleRegistry.roleById(AIRoleId.COACH) }

    var selectedTopic by remember(learner.id, missionTopic) {
        mutableStateOf(missionTopic?.takeIf { it.isNotBlank() } ?: SpeakingCoachConstants.SUGGESTED_TOPICS.first())
    }
    var selectedLanguage by remember(learner.id, learner.preferredLanguage) {
        mutableStateOf(learner.preferredLanguage)
    }
    var childReply by remember(sessionState.stage) { mutableStateOf("") }
    var showHint by remember(sessionState.stage) { mutableStateOf(false) }
    var micPermissionError by remember { mutableStateOf<String?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            micPermissionError = null
            onStartLiveSession(selectedTopic, selectedLanguage)
        } else {
            micPermissionError =
                "Microphone permission wasn't allowed — you can use the 2-Question Text Warm-Up below."
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                onStopLiveOnBackground()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            onStopLiveOnBackground()
        }
    }

    LaunchedEffect(aiConsentGranted) {
        if (!aiConsentGranted) {
            onStopLiveOnBackground()
        }
    }

    val liveEnabledForCoach = remember {
        RoleVoiceCapabilities.reportForRole(AIRoleId.COACH, ttsReady = true).nativeRealtimeAvailable
    }
    val liveCoachActive = liveEnabledForCoach && liveSessionState.roleId == AIRoleId.COACH && liveSessionState.isActive
    val effectiveStage = if (liveEnabledForCoach &&
        liveSessionState.roleId == AIRoleId.COACH &&
        liveSessionState.phase == LiveConnectionPhase.SAFETY_PAUSE
    ) {
        CoachStage.SAFETY_PAUSE
    } else {
        sessionState.stage
    }

    val progress = when {
        liveCoachActive -> 0.5f
        effectiveStage == CoachStage.READY -> 0f
        effectiveStage == CoachStage.GREETING_QUESTION -> 0.33f
        effectiveStage == CoachStage.FOLLOW_UP -> 0.66f
        else -> 1f
    }

    val stageSpec = MeebaAgeTheme.rememberSpec(CurriculumStageConfig.stageForBand(learner.ageBand))

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Speaking Helper", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("coach_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = stageSpec.screenBackground
                )
            )
        },
        containerColor = stageSpec.screenBackground
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Transparent AI Identity & Short-Session notice
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = SoftLavenderBg.copy(alpha = 0.7f)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = SoftLavenderFg,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = SpeakingCoachConstants.AI_IDENTITY_NOTE,
                                style = MaterialTheme.typography.bodySmall,
                                color = SoftLavenderFg
                            )
                        }
                    }
                }

                // Parental consent pause banner if AI consent is not granted
                if (!aiConsentGranted) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth().testTag("coach_consent_paused_banner"),
                            shape = MaterialTheme.shapes.medium,
                            color = UnknownAmberBg
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Parental AI consent required",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = UnknownAmberFg,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Live voice and AI helper sessions are paused until a parent enables AI consent.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = UnknownAmberFg
                                    )
                                }
                                TextButton(
                                    onClick = onOpenParentSafety,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Parent")
                                }
                            }
                        }
                    }
                }

                // Step progress bar
                if (effectiveStage != CoachStage.READY || liveCoachActive) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (liveCoachActive) {
                                        "Live voice practice (Preview)"
                                    } else {
                                        "Short practice · ${effectiveStage.label}"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                Text(
                                    text = "Ages ${learner.ageBand}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(100.dp))
                            )
                        }
                    }
                }

                // Privacy warning banner if child accidentally typed or spoke PII
                if (sessionState.privacyRedacted || liveSessionState.privacyRedacted) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = UnknownAmberBg
                        ) {
                            Text(
                                text = SpeakingCoachConstants.PRIVACY_REMINDER,
                                style = MaterialTheme.typography.bodySmall,
                                color = UnknownAmberFg,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                val combinedError = sessionState.errorMessage
                    ?: liveSessionState.errorMessage.takeIf {
                        effectiveStage == CoachStage.READY &&
                            liveSessionState.roleId == AIRoleId.COACH &&
                            !liveCoachActive
                    }
                    ?: micPermissionError
                if (combinedError != null) {
                    item { InlineErrorBanner(message = combinedError) }
                }

                when (effectiveStage) {
                    CoachStage.READY -> {
                        if (liveCoachActive) {
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth().testTag("coach_live_active_card"),
                                    shape = MaterialTheme.shapes.extraLarge,
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    tonalElevation = 2.dp
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            val phaseBadge = when (liveSessionState.phase) {
                                                LiveConnectionPhase.CONNECTING -> "Connecting…"
                                                LiveConnectionPhase.AI_SPEAKING -> "Coach Speaking…"
                                                LiveConnectionPhase.LISTENING -> if (liveSessionState.isMicMuted) "Mic Muted" else "Listening…"
                                                LiveConnectionPhase.PAUSED -> "Paused"
                                                else -> "Live Preview"
                                            }
                                            EditorialBadge(
                                                text = phaseBadge,
                                                backgroundColor = BilingualBlueBg,
                                                contentColor = BilingualBlueFg
                                            )
                                            val mins = liveSessionState.elapsedSeconds / 60
                                            val secs = liveSessionState.elapsedSeconds % 60
                                            Text(
                                                text = "%d:%02d / 8:00".format(mins, secs),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        Text(
                                            text = liveSessionState.topic.ifBlank { selectedTopic },
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold
                                        )

                                        // Shared Meeba AI Coach v2 (meeba_coach_v2.glb), gated by CoachAvatarFeatureGate
                                        com.example.avatarv2.CoachV2RoleSlot(
                                            roleId = AIRoleId.COACH,
                                            liveState = liveSessionState,
                                            aiConsentGranted = aiConsentGranted,
                                            playbackMonitor = livePlaybackMonitor,
                                            isLiveActive = true,
                                            heroHeight = 244.dp
                                        )

                                        Surface(
                                            shape = MaterialTheme.shapes.medium,
                                            color = SoftLavenderBg.copy(alpha = 0.65f),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = LiveConversationFeatureGate.LIVE_AUDIO_SAFETY_DISCLOSURE,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = SoftLavenderFg,
                                                modifier = Modifier.padding(10.dp)
                                            )
                                        }

                                        if (!liveSessionState.goAwayWarning.isNullOrBlank()) {
                                            Surface(
                                                shape = MaterialTheme.shapes.medium,
                                                color = UnknownAmberBg,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = liveSessionState.goAwayWarning,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = UnknownAmberFg,
                                                    modifier = Modifier.padding(10.dp)
                                                )
                                            }
                                        }

                                        // Microphone signal meter
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (liveSessionState.isMicMuted) Icons.Rounded.MicOff else Icons.Rounded.GraphicEq,
                                                contentDescription = if (liveSessionState.isMicMuted) "Microphone muted" else "Microphone active",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            LinearProgressIndicator(
                                                progress = { if (liveSessionState.isMicMuted) 0f else liveSessionState.micLevel.coerceIn(0f, 1f) },
                                                modifier = Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(100.dp))
                                            )
                                        }

                                        // Redacted rolling captions
                                        Surface(
                                            shape = MaterialTheme.shapes.large,
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            modifier = Modifier.fillMaxWidth().testTag("coach_live_captions_box")
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(14.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = "Live Captions (${liveSessionState.language})",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.secondary
                                                )
                                                if (liveSessionState.transcriptLines.isEmpty() &&
                                                    liveSessionState.partialChildTranscript.isBlank() &&
                                                    liveSessionState.partialAiTranscript.isBlank()
                                                ) {
                                                    Text(
                                                        text = if (liveSessionState.phase == LiveConnectionPhase.CONNECTING) {
                                                            "Setting up your voice coach…"
                                                        } else {
                                                            "Speak clearly when you are ready — live captions will appear here."
                                                        },
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                liveSessionState.transcriptLines.takeLast(6).forEach { line ->
                                                    val prefix = when (line.speaker) {
                                                        LiveTranscriptSpeaker.CHILD -> "You: "
                                                        LiveTranscriptSpeaker.AI_ROLE -> "Coach: "
                                                        LiveTranscriptSpeaker.SYSTEM -> ""
                                                    }
                                                    Text(
                                                        text = "$prefix${line.text}",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = if (line.speaker == LiveTranscriptSpeaker.AI_ROLE) {
                                                            MaterialTheme.colorScheme.primary
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurface
                                                        }
                                                    )
                                                }
                                                if (liveSessionState.partialAiTranscript.isNotBlank()) {
                                                    Text(
                                                        text = "Coach: ${liveSessionState.partialAiTranscript}…",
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
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = onToggleLiveMute,
                                                shape = RoundedCornerShape(100.dp),
                                                modifier = Modifier.weight(1f).heightIn(min = 50.dp).testTag("coach_live_mute_button")
                                            ) {
                                                Icon(
                                                    imageVector = if (liveSessionState.isMicMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(if (liveSessionState.isMicMuted) "Unmute" else "Mute Mic")
                                            }
                                            OutlinedButton(
                                                onClick = onInterruptLiveAi,
                                                enabled = liveSessionState.phase == LiveConnectionPhase.AI_SPEAKING,
                                                shape = RoundedCornerShape(100.dp),
                                                modifier = Modifier.weight(1f).heightIn(min = 50.dp).testTag("coach_live_interrupt_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PanTool,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text("Interrupt")
                                            }
                                        }

                                        Button(
                                            onClick = onFinishLiveSession,
                                            shape = RoundedCornerShape(100.dp),
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("coach_live_finish_button")
                                        ) {
                                            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text("Finish & Get Reflection", style = MaterialTheme.typography.titleMedium)
                                        }

                                        TextButton(
                                            onClick = {
                                                onSwitchFromLiveToText()
                                                onStartSession(selectedTopic, selectedLanguage)
                                            },
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("coach_live_fallback_button")
                                        ) {
                                            Text("Switch to 2-Question Text Warm-Up")
                                        }
                                    }
                                }
                            }
                        } else {
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.extraLarge,
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    tonalElevation = 1.dp
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        // Show Meeba AI Coach v2 before Live Voice starts (gated by CoachAvatarFeatureGate)
                                        com.example.avatarv2.CoachV2RoleSlot(
                                            roleId = AIRoleId.COACH,
                                            liveState = liveSessionState,
                                            aiConsentGranted = aiConsentGranted,
                                            playbackMonitor = livePlaybackMonitor,
                                            isLiveActive = false,
                                            heroHeight = 256.dp
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(46.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    Icons.Rounded.RecordVoiceOver,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                            Column {
                                                Text(
                                                    text = coachRoleDef.title,
                                                    style = MaterialTheme.typography.titleLarge
                                                )
                                                Text(
                                                    text = coachRoleDef.tagline,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }

                                        Text("Pick a topic", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            val pool = listOfNotNull(missionTopic?.takeIf { it.isNotBlank() }) +
                                                SpeakingCoachConstants.SUGGESTED_TOPICS
                                            pool.distinct().forEach { topic ->
                                                FilterChip(
                                                    selected = selectedTopic == topic,
                                                    onClick = { selectedTopic = topic },
                                                    label = { Text(topic) },
                                                    shape = RoundedCornerShape(100.dp)
                                                )
                                            }
                                        }

                                        Text("Language", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            MeebaConstants.PREFERRED_LANGUAGES.forEach { lang ->
                                                FilterChip(
                                                    selected = selectedLanguage == lang,
                                                    onClick = { selectedLanguage = lang },
                                                    label = { Text(lang) },
                                                    shape = RoundedCornerShape(100.dp)
                                                )
                                            }
                                        }

                                        if (liveEnabledForCoach) {
                                            Surface(
                                                shape = MaterialTheme.shapes.medium,
                                                color = BilingualBlueBg.copy(alpha = 0.6f),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = LiveConversationFeatureGate.LIVE_AUDIO_SAFETY_DISCLOSURE,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = BilingualBlueFg,
                                                    modifier = Modifier.padding(10.dp)
                                                )
                                            }

                                            Button(
                                                onClick = {
                                                    val hasMic = ContextCompat.checkSelfPermission(
                                                        context,
                                                        Manifest.permission.RECORD_AUDIO
                                                    ) == PackageManager.PERMISSION_GRANTED
                                                    if (hasMic) {
                                                        micPermissionError = null
                                                        onStartLiveSession(selectedTopic, selectedLanguage)
                                                    } else {
                                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                                    }
                                                },
                                                enabled = aiConsentGranted && !sessionState.isLoading,
                                                shape = RoundedCornerShape(100.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 54.dp)
                                                    .testTag("coach_start_live_button")
                                            ) {
                                                Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Text("Start Live Voice Coach (Preview)", style = MaterialTheme.typography.titleMedium)
                                            }
                                        }

                                        OutlinedButton(
                                            onClick = { onStartSession(selectedTopic, selectedLanguage) },
                                            enabled = aiConsentGranted && !sessionState.isLoading,
                                            shape = RoundedCornerShape(100.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .testTag("coach_start_button")
                                        ) {
                                            if (sessionState.isLoading) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(20.dp),
                                                    strokeWidth = 2.dp
                                                )
                                            } else {
                                                Text("Use 2-Question Text Warm-Up", style = MaterialTheme.typography.titleMedium)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    CoachStage.GREETING_QUESTION, CoachStage.FOLLOW_UP -> {
                        val activeTurn = sessionState.currentTurn
                        if (activeTurn != null) {
                            if (activeTurn.greeting.isNotBlank() || activeTurn.encouragement.isNotBlank()) {
                                item {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = MaterialTheme.shapes.large,
                                        color = VerifiedGreenBg.copy(alpha = 0.65f)
                                    ) {
                                        Text(
                                            text = activeTurn.encouragement.ifBlank { activeTurn.greeting },
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = VerifiedGreenFg,
                                            modifier = Modifier.padding(16.dp)
                                        )
                                    }
                                }
                            }

                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.extraLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        EditorialBadge(
                                            text = if (sessionState.stage == CoachStage.GREETING_QUESTION) "Question 1 of 2" else "Question 2 of 2",
                                            backgroundColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f),
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        )
                                        Text(
                                            text = activeTurn.question,
                                            style = MaterialTheme.typography.headlineSmall
                                        )
                                        Text(
                                            text = "Take your time to think. Answer in your own words!",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                        )
                                    }
                                }
                            }

                            if (activeTurn.hint.isNotBlank()) {
                                item {
                                    if (!showHint) {
                                        OutlinedButton(
                                            onClick = { showHint = true },
                                            shape = RoundedCornerShape(100.dp),
                                            modifier = Modifier.height(48.dp).testTag("coach_show_hint_button")
                                        ) {
                                            Icon(Icons.Rounded.Lightbulb, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Need a hint?")
                                        }
                                    } else {
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = MaterialTheme.shapes.medium,
                                            color = UnknownAmberBg.copy(alpha = 0.75f)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(14.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(Icons.Rounded.Lightbulb, contentDescription = null, tint = UnknownAmberFg)
                                                Text(
                                                    text = activeTurn.hint,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = UnknownAmberFg
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                OutlinedTextField(
                                    value = childReply,
                                    onValueChange = { childReply = it.take(500) },
                                    label = { Text("Your answer (Hindi or English)") },
                                    placeholder = { Text("Say it out loud first, then type a short note…") },
                                    minLines = 2,
                                    maxLines = 4,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("coach_reply_input")
                                )
                            }

                            item {
                                Button(
                                    onClick = { onSubmitReply(childReply.trim()) },
                                    enabled = !sessionState.isLoading,
                                    shape = RoundedCornerShape(100.dp),
                                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("coach_send_reply_button")
                                ) {
                                    if (sessionState.isLoading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (childReply.isBlank()) "Skip & Continue" else "Share Answer",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                    }
                                }
                            }
                        }
                    }

                    CoachStage.CLOSURE -> {
                        val turn = sessionState.currentTurn
                        if (turn != null) {
                            if (turn.encouragement.isNotBlank()) {
                                item {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = MaterialTheme.shapes.large,
                                        color = VerifiedGreenBg.copy(alpha = 0.65f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(16.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = VerifiedGreenFg)
                                            Text(turn.encouragement, style = MaterialTheme.typography.bodyLarge, color = VerifiedGreenFg)
                                        }
                                    }
                                }
                            }
                            if (turn.practiceSuggestion.isNotBlank()) {
                                item {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = MaterialTheme.shapes.extraLarge,
                                        color = PracticeCoralBg.copy(alpha = 0.7f)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(18.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(Icons.Rounded.FamilyRestroom, contentDescription = null, tint = PracticeCoralFg)
                                                Text("Try Off-Screen Next", style = MaterialTheme.typography.titleMedium, color = PracticeCoralFg)
                                            }
                                            Text(turn.practiceSuggestion, style = MaterialTheme.typography.bodyLarge)
                                        }
                                    }
                                }
                            }
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.large,
                                    color = BilingualBlueBg.copy(alpha = 0.65f)
                                ) {
                                    Text(
                                        text = turn.closure.ifBlank { "Nice short practice! Share your ideas with family, friends, or your teacher." },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = BilingualBlueFg,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            }
                            item {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(
                                        onClick = onResetSession,
                                        shape = RoundedCornerShape(100.dp),
                                        modifier = Modifier.weight(1f).height(50.dp)
                                    ) {
                                        Text("New Topic")
                                    }
                                    Button(
                                        onClick = onBack,
                                        shape = RoundedCornerShape(100.dp),
                                        modifier = Modifier.weight(1f).height(50.dp).testTag("coach_done_button")
                                    ) {
                                        Text("All Done")
                                    }
                                }
                            }
                        }
                    }

                    CoachStage.SAFETY_PAUSE -> {
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth().testTag("coach_safety_pause_card"),
                                shape = MaterialTheme.shapes.extraLarge,
                                color = MaterialTheme.colorScheme.errorContainer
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
                                            contentDescription = "Safety support",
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
                                        text = liveSessionState.safetyMessage?.takeIf { it.isNotBlank() }
                                            ?: SpeakingCoachConstants.SAFETY_SUPPORT_MESSAGE,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Button(
                                        onClick = onBack,
                                        shape = RoundedCornerShape(100.dp),
                                        modifier = Modifier.fillMaxWidth().height(50.dp)
                                    ) {
                                        Text("Close Practice")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
