package com.example.avatar

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.ai.LiveConversationUiState
import com.example.data.AIRoleId
import kotlinx.coroutines.delay

/**
 * Self-contained shared 3D Meeba Coach Avatar slot embedded inside the existing Live active card on
 * [com.example.ui.screens.RolePlaySessionScreen] and [com.example.ui.screens.SpeakingCoachScreen].
 *
 * Guarantees:
 * - Gated by `CoachAvatarFeatureGate` (`BuildConfig.ENABLE_AI_COACH_3D_AVATAR_POC` — debug `true`,
 *   release `false` until the Firebase Remote Config flag `enable_coach_3d_avatar` is turned on).
 * - Renders the same Meeba Coach 3D GLB avatar for every role where Live is enabled.
 * - Never opens a microphone or AudioTrack — reads ONLY [PlaybackAudioMonitor] output progress.
 * - Defaults to `initialStaticPoseOnly = false` so real-time lip-sync runs by default; retains a
 *   one-tap Debug QA toggle to switch into static 3D check mode.
 * - If parent consent is inactive, Filament fails, or the user picks Simple View, shows a clearly
 *   labelled static 2D Meeba mascot fallback (never an empty area).
 * - Displays structured runtime diagnostics strictly in Debug builds (`if (BuildConfig.DEBUG)`).
 */
@Composable
fun CoachAvatarSlot(
    roleId: AIRoleId,
    liveState: LiveConversationUiState,
    aiConsentGranted: Boolean,
    playbackMonitor: PlaybackAudioMonitor?,
    modifier: Modifier = Modifier,
    pocFlagOverride: Boolean = CoachAvatarFeatureGate.ENABLE_AI_COACH_3D_AVATAR_POC,
    remoteFlagOverride: Boolean? = null,
    initialStaticPoseOnly: Boolean = false,
    rendererOverride: (@Composable (AvatarAnimationFrame, () -> Unit) -> Unit)? = null
) {
    val observedRemoteFlag by CoachAvatarFeatureGate.remoteAvatarFlagFlow.collectAsStateWithLifecycle()
    val effectiveRemoteFlag = remoteFlagOverride ?: observedRemoteFlag

    val featureEnabled = CoachAvatarFeatureGate.isAvatarFeatureEnabled(
        pocFlagOverride = pocFlagOverride,
        remoteFlagOverride = effectiveRemoteFlag
    )
    if (!featureEnabled) {
        LaunchedEffect(roleId) {
            MeebaAvatarRuntimeLogger.snapshot(
                AvatarDiagnosticSnapshot(
                    state = AvatarDiagnosticState.FEATURE_DISABLED,
                    reason = "ENABLE_AI_COACH_3D_AVATAR_POC=false and remote flag=false",
                    displayMode = AvatarDisplayMode.RENDERER_UNAVAILABLE,
                    featureFlagEnabled = false,
                    roleId = roleId.name
                )
            )
        }
        return
    }
    if (!CoachAvatarFeatureGate.isAvatarEnabledForRole(
            roleId = roleId,
            pocFlagOverride = pocFlagOverride,
            remoteFlagOverride = effectiveRemoteFlag
        )
    ) {
        LaunchedEffect(roleId) {
            MeebaAvatarRuntimeLogger.snapshot(
                AvatarDiagnosticSnapshot(
                    state = AvatarDiagnosticState.ROLE_NOT_ELIGIBLE,
                    reason = "Live conversation is not enabled for ${roleId.name}",
                    displayMode = AvatarDisplayMode.RENDERER_UNAVAILABLE,
                    featureFlagEnabled = true,
                    roleId = roleId.name
                )
            )
        }
        return
    }

    var simpleViewEnabled by remember { mutableStateOf(false) }
    var staticPoseOnly by remember(initialStaticPoseOnly) { mutableStateOf(initialStaticPoseOnly) }
    var rendererFailureState by remember { mutableStateOf<AvatarDiagnosticState?>(null) }
    var rendererFailureReason by remember { mutableStateOf<String?>(null) }
    var containerWidthPx by remember { mutableIntStateOf(0) }
    var containerHeightPx by remember { mutableIntStateOf(0) }
    var frame by remember { mutableStateOf(AvatarAnimationFrame()) }
    var diagnostic by remember {
        mutableStateOf(
            AvatarDiagnosticSnapshot(
                state = AvatarDiagnosticState.SURFACE_NOT_READY,
                reason = "CoachAvatarSlot composed; initializing avatar",
                displayMode = if (initialStaticPoseOnly) AvatarDisplayMode.STATIC_3D else AvatarDisplayMode.LIVE_3D,
                featureFlagEnabled = featureEnabled,
                roleId = roleId.name
            )
        )
    }

    val lipSyncAnalyzer = remember { PlaybackSyncedAudioLipSyncAnalyzer() }
    val stateMapper = remember { AvatarStateMapper() }
    val sessionStartNanos = remember { System.nanoTime() }
    val latestLiveState by rememberUpdatedState(liveState)

    // Attach read-only playback observer only while slot is alive & consented.
    DisposableEffect(playbackMonitor, aiConsentGranted) {
        MeebaAvatarRuntimeLogger.info("slot", "CoachAvatarSlot mounted role=${roleId.name} consent=$aiConsentGranted")
        if (aiConsentGranted && playbackMonitor != null) {
            playbackMonitor.setPlaybackObserver(lipSyncAnalyzer)
        } else {
            playbackMonitor?.setPlaybackObserver(null)
            lipSyncAnalyzer.clear()
            stateMapper.reset()
        }
        onDispose {
            MeebaAvatarRuntimeLogger.info("slot", "CoachAvatarSlot disposed role=${roleId.name}")
            playbackMonitor?.setPlaybackObserver(null)
            lipSyncAnalyzer.clear()
            stateMapper.reset()
        }
    }

    // 30 fps pure-Kotlin frame pump synchronized strictly to AudioTrack playbackHeadPosition.
    LaunchedEffect(aiConsentGranted, simpleViewEnabled, rendererFailureReason, playbackMonitor) {
        if (!aiConsentGranted || simpleViewEnabled || rendererFailureReason != null) {
            frame = stateMapper.step(
                AvatarMapperInput(
                    phase = latestLiveState.phase,
                    isConsentGranted = aiConsentGranted,
                    isMicMuted = latestLiveState.isMicMuted,
                    micLevel = 0f,
                    speechFeatures = AudioSpeechFeatures.SILENCE,
                    isPlaybackAudioActive = false
                )
            ).copy(fallbackReason = rendererFailureReason)
            return@LaunchedEffect
        }

        var lastNanos = System.nanoTime()
        while (true) {
            val now = System.nanoTime()
            val curLive = latestLiveState
            val dtSec = ((now - lastNanos) / 1_000_000_000f).coerceIn(0.008f, 0.1f)
            val elapsedSec = ((now - sessionStartNanos) / 1_000_000_000f)
            lastNanos = now

            val trackPlaying = playbackMonitor?.isPlaybackCurrentlyActive() == true
            val headFrame = playbackMonitor?.currentPlaybackHeadFrame() ?: 0L
            val wasInterrupted = lipSyncAnalyzer.isRecentlyInterrupted(nowNanos = now)
            val features = lipSyncAnalyzer.sampleAtPlaybackHead(
                playbackHeadFrame = headFrame,
                isTrackPlaying = trackPlaying
            )
            val bufferedMs = if (trackPlaying) lipSyncAnalyzer.bufferedMillisAhead(headFrame) else 0L
            val isEncouraging = curLive.partialAiTranscript.containsAnyIgnoreCase(
                "great", "well done", "nice", "shabash", "wonderful", "proud"
            )

            frame = stateMapper.step(
                AvatarMapperInput(
                    phase = curLive.phase,
                    isConsentGranted = aiConsentGranted,
                    isMicMuted = curLive.isMicMuted,
                    micLevel = curLive.micLevel,
                    speechFeatures = features,
                    isPlaybackAudioActive = trackPlaying,
                    wasInterruptedRecently = wasInterrupted,
                    isEncouragingCue = isEncouraging,
                    syncBufferedMs = bufferedMs,
                    playbackHeadFrame = headFrame,
                    elapsedTimeSec = elapsedSec,
                    deltaTimeSec = dtSec
                )
            )
            delay(CoachAvatarFeatureGate.TARGET_FRAME_INTERVAL_MS)
        }
    }

    val show3D = aiConsentGranted && !simpleViewEnabled && rendererFailureReason == null

    val effectiveDiagnostic = remember(
        diagnostic,
        show3D,
        simpleViewEnabled,
        staticPoseOnly,
        rendererFailureState,
        rendererFailureReason,
        containerWidthPx,
        containerHeightPx,
        featureEnabled
    ) {
        when {
            !aiConsentGranted -> diagnostic.copy(
                state = AvatarDiagnosticState.FALLBACK_ACTIVE,
                reason = "Parent AI consent inactive",
                displayMode = AvatarDisplayMode.STATIC_2D_FALLBACK,
                featureFlagEnabled = featureEnabled,
                containerWidthPx = containerWidthPx,
                containerHeightPx = containerHeightPx
            )
            simpleViewEnabled -> diagnostic.copy(
                state = AvatarDiagnosticState.FALLBACK_ACTIVE,
                reason = "Simple View selected manually",
                displayMode = AvatarDisplayMode.STATIC_2D_FALLBACK,
                featureFlagEnabled = featureEnabled,
                containerWidthPx = containerWidthPx,
                containerHeightPx = containerHeightPx
            )
            rendererFailureReason != null -> diagnostic.copy(
                state = rendererFailureState ?: AvatarDiagnosticState.FALLBACK_ACTIVE,
                reason = rendererFailureReason ?: "3D renderer unavailable",
                displayMode = AvatarDisplayMode.STATIC_2D_FALLBACK,
                featureFlagEnabled = featureEnabled,
                containerWidthPx = containerWidthPx,
                containerHeightPx = containerHeightPx,
                lastError = rendererFailureReason
            )
            else -> diagnostic.copy(
                displayMode = if (staticPoseOnly) AvatarDisplayMode.STATIC_3D else AvatarDisplayMode.LIVE_3D,
                featureFlagEnabled = featureEnabled,
                containerWidthPx = containerWidthPx,
                containerHeightPx = containerHeightPx
            )
        }
    }

    val fallbackDrawableRes = when (frame.state) {
        AvatarAnimationState.THINKING -> R.drawable.meeba_mascot_thinking_1797685454889
        AvatarAnimationState.ENCOURAGING -> R.drawable.meeba_mascot_celebrating_1797685454544
        else -> R.drawable.meeba_mascot_listening_1797685455598
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("coach_avatar_slot"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (show3D) Icons.Rounded.ViewInAr else Icons.Rounded.RecordVoiceOver,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    val avatarTitle = if (roleId == AIRoleId.COACH) "AI Coach" else "Meeba Coach"
                    Text(
                        text = when {
                            show3D && staticPoseOnly -> "$avatarTitle • Static 3D Check"
                            show3D -> "$avatarTitle • ${frame.state.displayLabel}"
                            else -> "$avatarTitle • Static 2D Fallback"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (rendererFailureReason == null && aiConsentGranted) {
                    TextButton(
                        onClick = { simpleViewEnabled = !simpleViewEnabled },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("coach_avatar_toggle_simple_view")
                    ) {
                        Text(if (simpleViewEnabled) "Show 3D" else "Simple View")
                    }
                }
            }

            if (show3D) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .onSizeChanged { size ->
                            containerWidthPx = size.width
                            containerHeightPx = size.height
                            if (size.width <= 0 || size.height <= 0) {
                                diagnostic = diagnostic.copy(
                                    state = AvatarDiagnosticState.CONTAINER_SIZE_INVALID,
                                    reason = "Measured container size is ${size.width}x${size.height}",
                                    containerWidthPx = size.width,
                                    containerHeightPx = size.height
                                )
                            } else {
                                MeebaAvatarRuntimeLogger.info(
                                    "layout",
                                    "coach_avatar_3d_container size=${size.width}x${size.height}px"
                                )
                            }
                        }
                        .testTag("coach_avatar_3d_container")
                ) {
                    if (rendererOverride != null) {
                        rendererOverride(frame) {
                            rendererFailureState = AvatarDiagnosticState.FALLBACK_ACTIVE
                            rendererFailureReason = "3D renderer unavailable on this device."
                        }
                    } else {
                        CoachAvatar3DView(
                            frame = frame,
                            isActive = liveState.isActive && aiConsentGranted,
                            staticPoseOnly = staticPoseOnly,
                            roleIdLabel = roleId.name,
                            modifier = Modifier.fillMaxSize(),
                            onDiagnosticUpdate = { snap ->
                                diagnostic = snap.copy(
                                    containerWidthPx = containerWidthPx,
                                    containerHeightPx = containerHeightPx
                                )
                            },
                            onRendererFailed = { failState, reason ->
                                rendererFailureState = failState
                                rendererFailureReason = reason
                            }
                        )
                    }
                }
            } else {
                // Gate 2: Always display a visible static Meeba mascot fallback — never an empty card.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                        .testTag("coach_avatar_fallback_view"),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(
                        painter = painterResource(id = fallbackDrawableRes),
                        contentDescription = "Static 2D Meeba Coach mascot fallback illustration (not a talking avatar)",
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .testTag("coach_avatar_static_2d_image")
                    )
                    Text(
                        text = when {
                            !aiConsentGranted -> "Static 2D image — AI Coach paused until parent consent is active."
                            rendererFailureReason != null -> "Static 2D Coach Fallback (Not Talking Avatar) — 3D view unavailable on this device."
                            else -> "Static 2D Coach Fallback (Not Talking Avatar) — live audio & captions continue normally."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Debug/QA-only runtime diagnostic strip (completely compiled out in Release builds).
            if (BuildConfig.DEBUG) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("coach_avatar_diagnostic_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = effectiveDiagnostic.compactSummary(),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (show3D && rendererOverride == null) {
                            TextButton(
                                onClick = { staticPoseOnly = !staticPoseOnly },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("coach_avatar_mode_toggle")
                            ) {
                                Text(
                                    if (staticPoseOnly) "QA: Enable Live 3D Lip-Sync"
                                    else "QA: Switch to Static 3D Check"
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun String.containsAnyIgnoreCase(vararg words: String): Boolean =
    isNotBlank() && words.any { this.contains(it, ignoreCase = true) }
