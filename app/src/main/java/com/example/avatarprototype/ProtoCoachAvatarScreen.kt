package com.example.avatarprototype

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FrontHand
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.R
import com.example.ai.LiveConnectionPhase
import com.example.ai.LiveConversationUiState
import com.example.avatar.PlaybackAudioMonitor
import com.example.data.LearnerProfile
import com.example.ui.theme.BerryError
import com.example.ui.theme.BerryErrorContainer
import com.example.ui.theme.BerryOnErrorContainer
import com.example.ui.theme.LagoonOnPrimary
import com.example.ui.theme.LagoonOnPrimaryContainer
import com.example.ui.theme.LagoonPrimary
import com.example.ui.theme.LagoonPrimaryContainer
import com.example.ui.theme.MutedInkOnSurfaceVariant
import com.example.ui.theme.SoftCocoaInk
import com.example.ui.theme.SoftLavenderBg
import com.example.ui.theme.SoftLavenderFg
import com.example.ui.theme.SoftOutlineVariant
import com.example.ui.theme.SunlitCreamBackground
import com.example.ui.theme.SurfaceContainerLight
import com.example.ui.theme.SurfaceLowestLight
import com.example.ui.theme.VerifiedGreenBg
import com.example.ui.theme.VerifiedGreenFg
import kotlinx.coroutines.delay

/**
 * Isolated standalone AI Coach 3D Avatar Prototype screen.
 *
 * Layout:
 * 1. Compact top bar (Back, title, AI pill).
 * 2. Fixed, NON-SCROLLING top hero stage (320.dp) hosting the fresh native Filament `SurfaceView`
 *    so the same 3D AI Coach remains visibly mounted before AND during Live Conversation.
 * 3. Scrollable sheet below with Meet Role progress, AI disclosure, Objective card,
 *    Start Live Voice / Turn-Based Practice buttons (or live controls + captions when active),
 *    and DEBUG-ONLY QA preview chips + technical diagnostics card.
 */
@Composable
fun ProtoCoachAvatarScreen(
    learner: LearnerProfile,
    liveSessionState: LiveConversationUiState,
    aiConsentGranted: Boolean,
    livePlaybackMonitor: PlaybackAudioMonitor?,
    onBack: () -> Unit,
    onStartLiveSession: (topic: String, language: String) -> Unit,
    onToggleLiveMute: () -> Unit,
    onInterruptLiveAi: () -> Unit,
    onFinishLiveSession: () -> Unit,
    onStopLiveOnBackground: () -> Unit,
    onSwitchToTurnBased: () -> Unit,
    onOpenParentSafety: () -> Unit,
    modifier: Modifier = Modifier,
    topic: String = "My School",
    stageSubtitle: String = "S01 • Speaking Fundamentals",
    learningObjective: String = "Share two favourite things about your school with a warm voice and clear sentences."
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Default to STATIC_IDLE before Live starts so Phase 2 static rendering proof is immediately visible.
    var previewMode by remember { mutableStateOf(ProtoPreviewMode.STATIC_IDLE) }
    var diagSnapshot by remember { mutableStateOf(ProtoDiagnosticSnapshot()) }
    var latestError by remember { mutableStateOf<String?>(null) }
    var permissionDeniedMsg by remember { mutableStateOf<String?>(null) }
    var currentFrame by remember { mutableStateOf(ProtoFrame()) }
    var elapsedAnimSec by remember { mutableFloatStateOf(0f) }

    val tracker = remember { ProtoAudioLipSyncTracker() }
    val animator = remember { ProtoAvatarAnimator() }

    val isLiveActive = liveSessionState.isActive

    // Auto-switch from static proof to live lip-sync once Live Voice starts.
    LaunchedEffect(isLiveActive) {
        if (isLiveActive && previewMode == ProtoPreviewMode.STATIC_IDLE) {
            previewMode = ProtoPreviewMode.LIVE_AUTO
        }
    }

    // Attach read-only PlaybackAudioMonitor (never opens a microphone or plays audio).
    DisposableEffect(livePlaybackMonitor) {
        tracker.attach(livePlaybackMonitor)
        onDispose {
            tracker.detach()
        }
    }

    // Stop Live cleanly if backgrounded.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && isLiveActive) {
                onStopLiveOnBackground()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    BackHandler {
        if (isLiveActive) onStopLiveOnBackground()
        onBack()
    }

    // Drive deterministic animation frame loop at ~30 fps when not strictly static.
    LaunchedEffect(previewMode, liveSessionState.phase, aiConsentGranted, isLiveActive) {
        animator.reset()
        if (previewMode == ProtoPreviewMode.STATIC_IDLE && !isLiveActive) {
            currentFrame = ProtoFrame(
                state = ProtoAnimState.STATIC_IDLE,
                blendshapes = ProtoBlendshapes(mouthSmile = 0.18f),
                pose = ProtoPose(clipName = ProtoPose.CLIP_IDLE_LISTEN),
                isLiveLipSyncActive = false
            )
            return@LaunchedEffect
        }
        val startNanos = withFrameNanos { it }
        while (true) {
            val nowNanos = withFrameNanos { it }
            val sec = ((nowNanos - startNanos) / 1_000_000_000.0).toFloat()
            elapsedAnimSec = sec
            val audioSnap = tracker.sampleAtCurrentPlaybackHead()
            currentFrame = animator.step(
                elapsedSec = sec,
                phase = liveSessionState.phase,
                audio = audioSnap.features,
                isTrackPlaying = audioSnap.isTrackPlaying,
                wasInterrupted = audioSnap.wasInterrupted,
                consentGranted = aiConsentGranted,
                playbackHeadFrame = audioSnap.playbackHeadFrame,
                bufferedMs = audioSnap.bufferedMs,
                previewMode = previewMode
            )
            delay(ProtoAvatarAssetSpec.TARGET_FRAME_INTERVAL_MS)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionDeniedMsg = null
            previewMode = ProtoPreviewMode.LIVE_AUTO
            onStartLiveSession(topic, learner.preferredLanguage)
        } else {
            permissionDeniedMsg = "Microphone permission is needed to start Live Voice conversation."
        }
    }

    fun requestLiveStart() {
        if (!aiConsentGranted) {
            onOpenParentSafety()
            return
        }
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            permissionDeniedMsg = null
            previewMode = ProtoPreviewMode.LIVE_AUTO
            onStartLiveSession(topic, learner.preferredLanguage)
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val heroWarmBg = Color(0xFFFFF7EC)
    val effectiveStaticOnly = previewMode == ProtoPreviewMode.STATIC_IDLE && !isLiveActive

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = SunlitCreamBackground,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // 1. Compact Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (isLiveActive) onStopLiveOnBackground()
                        onBack()
                    },
                    modifier = Modifier.testTag("proto_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = SoftCocoaInk
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.proto_coach_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = SoftCocoaInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stageSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedInkOnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    color = SoftLavenderBg,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.padding(end = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = SoftLavenderFg,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "AI 3D",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = SoftLavenderFg
                        )
                    }
                }
            }

            // 2. Fixed NON-SCROLLING 3D Hero Stage (SurfaceView stays mounted before & during Live)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(312.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(heroWarmBg, Color(0xFFFDF0DF))
                        )
                    )
                    .testTag("proto_avatar_hero_stage")
            ) {
                ProtoCoachAvatarSurface(
                    frame = currentFrame,
                    staticOnly = effectiveStaticOnly,
                    audioObserverConnected = livePlaybackMonitor != null,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("proto_avatar_surface"),
                    onDiagnosticUpdate = { snap ->
                        diagSnapshot = snap
                        if (!snap.renderError.isNullOrBlank()) {
                            latestError = snap.renderError
                        }
                    },
                    onError = { err ->
                        latestError = err
                    }
                )

                // Top-right crisp state badge
                Surface(
                    color = if (latestError != null) BerryErrorContainer else SurfaceLowestLight.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(
                        1.dp,
                        if (latestError != null) BerryError.copy(alpha = 0.4f) else SoftOutlineVariant
                    ),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        latestError != null -> BerryError
                                        currentFrame.state == ProtoAnimState.SPEAKING -> LagoonPrimary
                                        currentFrame.state == ProtoAnimState.THINKING -> SoftLavenderFg
                                        else -> Color(0xFF1F9D5C)
                                    }
                                )
                        )
                        Text(
                            text = if (latestError != null) "3D Error" else currentFrame.state.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (latestError != null) BerryOnErrorContainer else SoftCocoaInk
                        )
                    }
                }

                // Honest error banner when native Filament cannot initialize — NEVER fakes a working 3D avatar!
                val errText = latestError
                if (errText != null) {
                    Surface(
                        color = BerryErrorContainer.copy(alpha = 0.96f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, BerryError.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(20.dp)
                            .widthIn(max = 420.dp)
                            .testTag("proto_avatar_error_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = "3D renderer error",
                                tint = BerryError,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = stringResource(R.string.proto_renderer_unavailable),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = BerryOnErrorContainer
                            )
                            Text(
                                text = errText,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = BerryOnErrorContainer,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 3. Scrollable Content Area Below Fixed Hero
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .widthIn(max = 600.dp)
                    .align(Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Meet Role Header & Progress Bar
                val progressFraction = if (isLiveActive) {
                    (liveSessionState.elapsedSeconds.toFloat() / ProtoAvatarAssetSpec.MAX_SESSION_SECONDS)
                        .coerceIn(0.05f, 1f)
                } else {
                    0.38f
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$topic • Meet Role",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFD66A2E)
                        )
                        Text(
                            text = if (isLiveActive) {
                                formatMmSs(liveSessionState.elapsedSeconds) + " / 8:00"
                            } else {
                                "6 min"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MutedInkOnSurfaceVariant
                        )
                    }
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        color = LagoonPrimary,
                        trackColor = LagoonPrimaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(50))
                    )
                }

                // AI Disclosure Card
                Surface(
                    color = SoftLavenderBg,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = SoftLavenderFg,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(20.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "AI Learning Coach Simulation",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = SoftLavenderFg
                            )
                            Text(
                                text = "Independent 3D prototype. Live lip-sync uses read-only acoustic energy/band estimation across English, Hindi & Hinglish (not phoneme-perfect).",
                                style = MaterialTheme.typography.bodySmall,
                                color = SoftLavenderFg.copy(alpha = 0.88f)
                            )
                        }
                    }
                }

                if (!isLiveActive) {
                    // Objective Card (Pre-Live)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceLowestLight),
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, SoftOutlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("proto_objective_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    color = LagoonPrimaryContainer,
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Text(
                                        text = "Objective",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = LagoonOnPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                                Text(
                                    text = learner.preferredLanguage,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MutedInkOnSurfaceVariant
                                )
                            }
                            Text(
                                text = topic,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = SoftCocoaInk
                            )
                            Text(
                                text = learningObjective,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MutedInkOnSurfaceVariant
                            )
                        }
                    }

                    if (permissionDeniedMsg != null) {
                        Surface(
                            color = BerryErrorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = permissionDeniedMsg.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = BerryOnErrorContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    // Primary Start Live Voice CTA
                    Button(
                        onClick = { requestLiveStart() },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LagoonPrimary,
                            contentColor = LagoonOnPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .testTag("proto_start_live_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (aiConsentGranted) stringResource(R.string.proto_start_live_voice)
                            else "Parent Consent Required",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Secondary Turn-Based Practice CTA
                    OutlinedButton(
                        onClick = onSwitchToTurnBased,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.2.dp, LagoonPrimary.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("proto_turn_based_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChatBubbleOutline,
                            contentDescription = null,
                            tint = LagoonPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.proto_turn_based_practice),
                            style = MaterialTheme.typography.titleSmall,
                            color = LagoonPrimary
                        )
                    }
                } else {
                    // Active Live Voice Controls (same 3D hero remains mounted above!)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceContainerLight),
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = when (liveSessionState.phase) {
                                        LiveConnectionPhase.AI_SPEAKING -> LagoonPrimaryContainer
                                        LiveConnectionPhase.LISTENING -> VerifiedGreenBg
                                        else -> SoftLavenderBg
                                    },
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Text(
                                        text = when (liveSessionState.phase) {
                                            LiveConnectionPhase.AI_SPEAKING -> "AI Speaking..."
                                            LiveConnectionPhase.LISTENING -> "Listening..."
                                            LiveConnectionPhase.CONNECTING -> "Connecting..."
                                            LiveConnectionPhase.PAUSED -> "Paused"
                                            else -> liveSessionState.phase.name
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = when (liveSessionState.phase) {
                                            LiveConnectionPhase.AI_SPEAKING -> LagoonOnPrimaryContainer
                                            LiveConnectionPhase.LISTENING -> VerifiedGreenFg
                                            else -> SoftLavenderFg
                                        },
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                                Text(
                                    text = "${formatMmSs(liveSessionState.elapsedSeconds)} / 8:00",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = SoftCocoaInk
                                )
                            }

                            // Audio level indicator
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = "Audio level",
                                    tint = LagoonPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                                val barVal = maxOf(
                                    liveSessionState.micLevel,
                                    (currentFrame.rmsEnergy * 4.5f).coerceIn(0f, 1f)
                                )
                                LinearProgressIndicator(
                                    progress = { barVal.coerceIn(0.03f, 1f) },
                                    color = LagoonPrimary,
                                    trackColor = SurfaceLowestLight,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                            }

                            // Live Captions
                            Surface(
                                color = SurfaceLowestLight,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Live Captions",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color(0xFFD66A2E)
                                    )
                                    val caption = liveSessionState.partialAiTranscript.ifBlank {
                                        liveSessionState.partialChildTranscript.ifBlank {
                                            liveSessionState.transcriptLines.lastOrNull()?.text
                                                ?: "Say hello to your AI Coach!"
                                        }
                                    }
                                    Text(
                                        text = caption,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = LagoonPrimary
                                    )
                                }
                            }

                            // Mute + Interrupt buttons
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onToggleLiveMute,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("proto_mute_button")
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
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("proto_interrupt_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FrontHand,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Interrupt")
                                }
                            }

                            Button(
                                onClick = onFinishLiveSession,
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = LagoonPrimary,
                                    contentColor = LagoonOnPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .testTag("proto_finish_live_button")
                            ) {
                                Text("Finish & Get Feedback", fontWeight = FontWeight.Bold)
                            }

                            TextButton(
                                onClick = onSwitchToTurnBased,
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("Switch to Turn-Based / Text Practice", color = LagoonPrimary)
                            }
                        }
                    }
                }

                // DEBUG-ONLY QA preview bar & technical diagnostics panel (strictly stripped in Release!)
                if (BuildConfig.DEBUG) {
                    ProtoDebugDiagnosticsSection(
                        previewMode = previewMode,
                        onSelectPreviewMode = { previewMode = it },
                        diag = diagSnapshot,
                        frame = currentFrame,
                        audioObserverConnected = livePlaybackMonitor != null,
                        liveElapsedSeconds = liveSessionState.elapsedSeconds,
                        latestError = latestError
                    )
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ProtoDebugDiagnosticsSection(
    previewMode: ProtoPreviewMode,
    onSelectPreviewMode: (ProtoPreviewMode) -> Unit,
    diag: ProtoDiagnosticSnapshot,
    frame: ProtoFrame,
    audioObserverConnected: Boolean,
    liveElapsedSeconds: Int,
    latestError: String?
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceContainerLight),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, SoftOutlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("proto_debug_diagnostics")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "QA Controls (Debug Only • tag: ${ProtoAvatarLogger.TAG})",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = SoftCocoaInk
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ProtoPreviewMode.entries.forEach { mode ->
                    FilterChip(
                        selected = previewMode == mode,
                        onClick = { onSelectPreviewMode(mode) },
                        label = { Text(mode.label) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("proto_qa_${mode.name.lowercase()}")
                    )
                }
            }

            Surface(
                color = SurfaceLowestLight,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    DiagRow("Asset loaded", if (diag.assetLoaded) "YES (${diag.assetBytes}B, ${diag.renderableCount} ren, ${diag.morphEntityCount} morph)" else "NO")
                    DiagRow("Renderer init", if (diag.rendererInitialized) "YES" else "NO")
                    DiagRow("Surface ready", if (diag.surfaceReady) "YES (${diag.surfaceWidthPx}x${diag.surfaceHeightPx})" else "NO")
                    DiagRow("Anim state", "${frame.state.label} (static=${diag.staticPoseOnly})")
                    DiagRow("Audio observer", if (audioObserverConnected) "CONNECTED (read-only)" else "NONE")
                    DiagRow("Live lip-sync", if (frame.isLiveLipSyncActive) "ACTIVE" else "INACTIVE")
                    DiagRow("Frames / FPS", "${diag.framesRendered} frames • %.1f fps".format(diag.fps))
                    DiagRow("Jaw / RMS", "%.2f / %.3f • head=${frame.playbackHeadFrame}".format(frame.blendshapes.jawOpen, frame.rmsEnergy))
                    DiagRow("8-min timer", "${formatMmSs(liveElapsedSeconds)} / 8:00")
                    DiagRow("Clips", diag.clipsLoaded.joinToString(", ").ifBlank { "none" })
                    DiagRow("Bounds", diag.modelBounds)
                    DiagRow(
                        "Render error",
                        latestError ?: diag.renderError ?: "None",
                        isError = !latestError.isNullOrBlank() || diag.hasError
                    )
                }
            }
        }
    }
}

@Composable
private fun DiagRow(label: String, value: String, isError: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MutedInkOnSurfaceVariant
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = if (isError) BerryError else SoftCocoaInk,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatMmSs(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return "%d:%02d".format(mins, secs)
}
