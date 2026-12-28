package com.example.avatarv2

import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.ai.LiveConnectionPhase
import com.example.ai.LiveConversationUiState
import com.example.avatar.CoachAvatarFeatureGate
import com.example.avatar.PlaybackAudioMonitor
import com.example.data.AIRoleId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Shared 3D Meeba AI Coach v2 slot embedded across AI role screens (`RolePlaySessionScreen`
 * and `SpeakingCoachScreen`), rendered both BEFORE Live Voice starts (Meet Role / Ready) and
 * DURING active Live Voice conversations.
 *
 * Uses the newer textured/rigged `avatar_v2/meeba_coach_v2.glb` asset (4 embedded PNG textures,
 * 38 bones, 30 morph targets, 6 clips) through Filament `TextureView` for crisp rounded clipping
 * inside scrollable cards. Keeps:
 * - [CoachAvatarFeatureGate] (`BuildConfig.ENABLE_AI_COACH_3D_AVATAR_POC` OR Firebase Remote Config
 *   flag `enable_coach_3d_avatar`).
 * - Parent AI consent check + manual "Simple View" toggle.
 * - Automatic static 2D Meeba mascot fallback if Filament fails on any device (never an empty box).
 * - Strictly read-only playback-head audio tracking via [PlaybackAudioMonitor].
 */
@Composable
fun CoachV2RoleSlot(
    roleId: AIRoleId,
    liveState: LiveConversationUiState,
    aiConsentGranted: Boolean,
    playbackMonitor: PlaybackAudioMonitor?,
    isLiveActive: Boolean,
    modifier: Modifier = Modifier,
    heroHeight: Dp = 248.dp,
    showPreviewModeChips: Boolean = !isLiveActive,
    pocFlagOverride: Boolean = CoachAvatarFeatureGate.ENABLE_AI_COACH_3D_AVATAR_POC,
    remoteFlagOverride: Boolean? = null,
    rendererOverride: (@Composable (CoachV2Frame, () -> Unit) -> Unit)? = null
) {
    val observedRemoteFlag by CoachAvatarFeatureGate.remoteAvatarFlagFlow.collectAsStateWithLifecycle()
    val remoteSnapshot by com.example.config.RemoteAppConfigStore.snapshotFlow.collectAsStateWithLifecycle()
    val effectiveRemoteFlag = remoteFlagOverride ?: observedRemoteFlag
    val context = androidx.compose.ui.platform.LocalContext.current

    if (!CoachAvatarFeatureGate.isAvatarFeatureEnabled(
            pocFlagOverride = pocFlagOverride,
            remoteFlagOverride = effectiveRemoteFlag
        )
    ) {
        return
    }
    if (!CoachAvatarFeatureGate.isAvatarEnabledForRole(
            roleId = roleId,
            pocFlagOverride = pocFlagOverride,
            remoteFlagOverride = effectiveRemoteFlag
        )
    ) {
        return
    }

    var simpleViewEnabled by remember { mutableStateOf(false) }
    var activeMode by remember { mutableStateOf(if (isLiveActive) CoachV2Mode.AUTO else CoachV2Mode.SMILE) }
    var diag by remember { mutableStateOf(CoachV2Diagnostics()) }
    var rendererError by remember { mutableStateOf<String?>(null) }
    var frame by remember { mutableStateOf(CoachV2Frame()) }

    val tracker = remember { CoachV2AudioVisemeTracker() }
    val animator = remember { CoachV2Animator() }

    LaunchedEffect(isLiveActive) {
        activeMode = if (isLiveActive) CoachV2Mode.AUTO else CoachV2Mode.SMILE
    }

    DisposableEffect(playbackMonitor, aiConsentGranted, isLiveActive) {
        if (aiConsentGranted && isLiveActive && playbackMonitor != null) {
            tracker.attach(playbackMonitor)
        } else {
            tracker.detach()
        }
        onDispose { tracker.detach() }
    }

    val show3D = aiConsentGranted && !simpleViewEnabled && rendererError == null

    val roleRemoteConfig = remoteSnapshot.roles[roleId]
    val bundledAssetPath = remember(roleId, roleRemoteConfig?.avatarAssetKey) {
        CoachV2Spec.assetPathForRole(roleId, roleRemoteConfig?.avatarAssetKey)
    }
    val resolvedAsset = remember(roleId, remoteSnapshot) {
        com.example.config.RemoteAppConfigPolicy.resolveAvatarAsset(
            roleConfig = roleRemoteConfig,
            flags = remoteSnapshot.featureFlags
        )
    }
    val wantsCustom = resolvedAsset.useCustomUrl && !resolvedAsset.httpsUrl.isNullOrBlank()
    val requestKey = remember(
        wantsCustom,
        resolvedAsset.httpsUrl,
        resolvedAsset.expectedSha256,
        resolvedAsset.avatarVersion,
        resolvedAsset.avatarReleaseTag
    ) {
        if (wantsCustom) {
            com.example.config.RemoteAvatarAssetCache.buildCacheKey(
                httpsUrl = resolvedAsset.httpsUrl!!,
                expectedSha256 = resolvedAsset.expectedSha256,
                avatarVersion = resolvedAsset.avatarVersion,
                avatarReleaseTag = resolvedAsset.avatarReleaseTag
            )
        } else {
            null
        }
    }
    val cachedCustomPath = remember(requestKey, resolvedAsset.httpsUrl, resolvedAsset.expectedSha256, resolvedAsset.avatarVersion, resolvedAsset.avatarReleaseTag) {
        if (wantsCustom) {
            com.example.config.RemoteAvatarAssetCache.peekCachedGlb(
                context = context,
                httpsUrl = resolvedAsset.httpsUrl!!,
                expectedSha256 = resolvedAsset.expectedSha256,
                avatarVersion = resolvedAsset.avatarVersion,
                avatarReleaseTag = resolvedAsset.avatarReleaseTag
            )?.absolutePath
        } else {
            null
        }
    }
    var replacementState by remember(roleId) {
        val persistedLastWorking = com.example.config.RemoteAvatarAssetCache
            .getLastWorkingCachedGlb(context, roleId.code)?.absolutePath
        mutableStateOf(
            com.example.config.AvatarReplacementState.initial(
                bundledAssetPath = bundledAssetPath,
                wantsCustom = wantsCustom,
                cachedTargetPath = cachedCustomPath,
                lastWorkingCustomPath = persistedLastWorking
            )
        )
    }
    val effectiveAssetPath = replacementState.activePath
    val effectiveGlbOverrides = if (resolvedAsset.shouldApplyGlbOverrides) resolvedAsset.glbOverrides else null
    val surfaceFallbackPath = replacementState.lastWorkingCustomPath
        ?.takeIf { it != effectiveAssetPath }
        ?: bundledAssetPath
    val isFetchingCustom = replacementState.isFetching
    val customFetchFallbackReason = replacementState.fallbackReason
    var lastCommittedLoadedPath by remember(roleId) { mutableStateOf("") }

    LaunchedEffect(
        show3D,
        roleId,
        wantsCustom,
        requestKey,
        bundledAssetPath,
        cachedCustomPath,
        resolvedAsset.expectedSizeBytes,
        resolvedAsset.shouldApplyGlbOverrides
    ) {
        if (!show3D || rendererOverride != null) return@LaunchedEffect
        val overrides = if (resolvedAsset.shouldApplyGlbOverrides) resolvedAsset.glbOverrides else null
        replacementState = replacementState.onConfigResolved(
            bundledAssetPath = bundledAssetPath,
            wantsCustom = wantsCustom,
            requestKey = requestKey,
            cachedPath = cachedCustomPath,
            overrides = overrides
        )
        Log.i(
            CoachV2Spec.LOG_TAG,
            "[slot] role=${roleId.code} useCustom=$wantsCustom " +
                "hasUrl=${!resolvedAsset.httpsUrl.isNullOrBlank()} " +
                "shaPresent=${!resolvedAsset.expectedSha256.isNullOrBlank()} " +
                "v=${resolvedAsset.avatarVersion.orEmpty()} tag=${resolvedAsset.avatarReleaseTag.orEmpty()} " +
                "cached=${cachedCustomPath != null} applyOverrides=${resolvedAsset.shouldApplyGlbOverrides}"
        )
        if (!wantsCustom || requestKey == null) {
            withContext(Dispatchers.IO) {
                com.example.config.RemoteAvatarAssetCache.recordBundledActive(context, roleId.code)
            }
            return@LaunchedEffect
        }
        if (cachedCustomPath != null && (cachedCustomPath == replacementState.activePath || cachedCustomPath == replacementState.pendingCandidatePath)) {
            return@LaunchedEffect
        }
        if (requestKey == replacementState.failedRequestKey) {
            return@LaunchedEffect
        }
        replacementState = replacementState.onDownloadStarted(requestKey)
        val result = com.example.config.RemoteAvatarAssetCache.getOrFetchVerifiedGlbWithResult(
            context = context,
            httpsUrl = resolvedAsset.httpsUrl!!,
            expectedSha256 = resolvedAsset.expectedSha256,
            expectedSizeBytes = resolvedAsset.expectedSizeBytes,
            avatarVersion = resolvedAsset.avatarVersion,
            avatarReleaseTag = resolvedAsset.avatarReleaseTag
        )
        if (result.file != null) {
            Log.i(
                CoachV2Spec.LOG_TAG,
                "[slot] role=${roleId.code} custom GLB verified & staged (fromCache=${result.fromCache}, bytes=${result.file.length()})"
            )
            replacementState = replacementState.onDownloadSucceeded(
                requestKey = requestKey,
                verifiedLocalPath = result.file.absolutePath,
                overrides = overrides
            )
        } else {
            Log.w(
                CoachV2Spec.LOG_TAG,
                "[slot] role=${roleId.code} custom GLB unavailable (${result.failureReason}); preserving ${replacementState.activePath}"
            )
            replacementState = replacementState.onDownloadFailed(
                requestKey = requestKey,
                bundledAssetPath = bundledAssetPath,
                reason = result.failureReason
            )
        }
    }

    LaunchedEffect(diag.loadedAssetPath, diag.assetLoaded, diag.error) {
        val loaded = diag.loadedAssetPath
        if (!diag.assetLoaded || loaded.isBlank() || loaded == lastCommittedLoadedPath) return@LaunchedEffect
        val isCustom = com.example.config.RemoteAvatarAssetCache.isLocalCachedAvatarPath(loaded)
        val previousWorking = replacementState.lastWorkingCustomPath
        lastCommittedLoadedPath = loaded
        replacementState = replacementState.onFilamentLoaded(
            loadedPath = loaded,
            isCustomLocalPath = isCustom
        )
        withContext(Dispatchers.IO) {
            if (isCustom) {
                com.example.config.RemoteAvatarAssetCache.recordModelLoaded(
                    context = context,
                    roleIdCode = roleId.code,
                    activeFilePath = loaded,
                    previousWorkingFilePath = previousWorking
                )
                com.example.config.RemoteAvatarAssetCache.pruneSupersededFiles(
                    context = context,
                    extraProtectedPathsOrNames = setOfNotNull(loaded, previousWorking)
                )
            } else if (!wantsCustom) {
                com.example.config.RemoteAvatarAssetCache.recordBundledActive(context, roleId.code)
            }
        }
    }

    val avatarBehavior = remember(roleRemoteConfig?.avatarCustomization) {
        com.example.config.RemoteAppConfigPolicy.effectiveRoleCustomization(roleRemoteConfig)
    }

    LaunchedEffect(show3D, activeMode, liveState.phase, aiConsentGranted, isLiveActive, avatarBehavior) {
        animator.reset()
        if (!show3D) {
            val fallbackState = if (!aiConsentGranted) CoachV2State.DISCONNECTED else CoachV2State.IDLE
            frame = CoachV2Frame(state = fallbackState)
            return@LaunchedEffect
        }
        val startNs = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val elapsedSec = ((now - startNs) / 1_000_000_000.0).toFloat()
            val snap = if (isLiveActive) tracker.sampleAtPlaybackHead() else null
            frame = animator.step(
                elapsedSec = elapsedSec,
                mode = if (isLiveActive) CoachV2Mode.AUTO else activeMode,
                phase = if (isLiveActive) liveState.phase else LiveConnectionPhase.IDLE,
                audio = snap?.slice ?: CoachV2AudioSlice.SILENCE,
                isTrackPlaying = snap?.isTrackPlaying ?: false,
                wasInterrupted = snap?.wasInterrupted ?: false,
                consentGranted = aiConsentGranted,
                playbackHeadFrame = snap?.playbackHeadFrame ?: 0L,
                behavior = avatarBehavior
            )
            delay(com.example.config.RemoteAppConfigStore.effectiveAvatarFrameIntervalMs())
        }
    }

    val fallbackDrawableRes = when (frame.state) {
        CoachV2State.THINKING -> R.drawable.meeba_mascot_thinking_1797685454889
        CoachV2State.SMILING -> R.drawable.meeba_mascot_celebrating_1797685454544
        else -> R.drawable.meeba_mascot_listening_1797685455598
    }

    val avatarTitle = if (roleId == AIRoleId.COACH) "AI Coach" else "Meeba Coach"

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("coach_avatar_slot"),
        shape = RoundedCornerShape(22.dp),
        color = Color(0xFFFBF0E1),
        border = BorderStroke(1.dp, Color(0xFFEAD9C3))
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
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
                    Text(
                        text = if (show3D) {
                            "$avatarTitle • ${frame.state.displayLabel}"
                        } else {
                            "$avatarTitle • Static 2D Fallback"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (rendererError == null && aiConsentGranted) {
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
                        .height(heroHeight)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xFFFCF4E8), Color(0xFFF6E4CE))
                            )
                        )
                        .testTag("coach_avatar_3d_container")
                ) {
                    if (rendererOverride != null) {
                        rendererOverride(frame) {
                            rendererError = "3D renderer unavailable on this device."
                        }
                    } else {
                        CoachV2AvatarSurface(
                            frame = frame,
                            assetPath = effectiveAssetPath,
                            fallbackAssetPath = surfaceFallbackPath,
                            glbOverrides = effectiveGlbOverrides,
                            pendingAssetPath = replacementState.pendingCandidatePath,
                            pendingGlbOverrides = replacementState.pendingCandidateOverrides,
                            useTextureView = true,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("coach_v2_role_surface"),
                            onDiagnostics = { d ->
                                diag = d
                                if (!d.error.isNullOrBlank()) rendererError = d.error
                            },
                            onReplacementLoadResult = { candidatePath, success, reason ->
                                if (success) {
                                    rendererError = null
                                } else {
                                    replacementState = replacementState.onFilamentReplacementFailed(
                                        candidatePath = candidatePath,
                                        requestKey = replacementState.pendingCandidateRequestKey,
                                        bundledAssetPath = bundledAssetPath,
                                        reason = reason
                                    )
                                }
                            },
                            onError = { rendererError = it }
                        )
                    }

                    // Minimal state dot pill overlaid cleanly over TextureView
                    Surface(
                        color = Color.White.copy(alpha = 0.88f),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when (frame.state) {
                                            CoachV2State.SPEAKING -> MaterialTheme.colorScheme.primary
                                            CoachV2State.THINKING -> Color(0xFF443188)
                                            else -> Color(0xFF1F9D5C)
                                        }
                                    )
                            )
                            Text(
                                text = when {
                                    isFetchingCustom -> "Loading 3D…"
                                    isLiveActive && frame.isLiveLipSyncActive -> "Live 3D"
                                    else -> "3D"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                if (showPreviewModeChips && !isLiveActive) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            CoachV2Mode.IDLE,
                            CoachV2Mode.SMILE,
                            CoachV2Mode.SPEAK,
                            CoachV2Mode.THINK,
                            CoachV2Mode.LISTEN
                        ).forEach { mode ->
                            FilterChip(
                                selected = activeMode == mode,
                                onClick = { activeMode = mode },
                                label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("coach_v2_role_mode_${mode.name.lowercase()}")
                            )
                        }
                    }
                }
            } else {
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
                            .height((heroHeight - 24.dp).coerceAtLeast(180.dp))
                            .clip(RoundedCornerShape(16.dp))
                            .testTag("coach_avatar_static_2d_image")
                    )
                    Text(
                        text = when {
                            !aiConsentGranted -> "Static 2D image — AI Coach paused until parent consent is active."
                            rendererError != null -> "Static 2D Coach Fallback (Not Talking Avatar) — 3D view unavailable on this device."
                            else -> "Static 2D Coach Fallback (Not Talking Avatar) — live audio & captions continue normally."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            if (BuildConfig.DEBUG) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFF2E6D5),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("coach_avatar_diagnostic_banner")
                ) {
                    val isCustomLoaded = diag.loadedAssetPath.isNotBlank() &&
                        com.example.config.RemoteAvatarAssetCache.isLocalCachedAvatarPath(diag.loadedAssetPath)
                    val sourceLabel = when {
                        isCustomLoaded -> "CUSTOM"
                        isFetchingCustom -> "FETCHING"
                        else -> "BUNDLED"
                    }
                    val rigNote = if (bundledAssetPath == CoachV2Spec.COACH_MESHY_ASSET_PATH) {
                        "meshy-body"
                    } else {
                        "v2-morphs"
                    }
                    val fbReason = customFetchFallbackReason ?: diag.fallbackReason
                    Text(
                        text = "$sourceLabel/$rigNote ${roleId.name} • GLB=${if (diag.assetLoaded) "${diag.assetBytes / 1024}KB" else if (rendererError != null) "ERR" else "init"} " +
                            "• tex=${diag.embeddedTextureCount} • ${diag.framesRendered}f (${"%.1f".format(diag.fps)} fps)" +
                            (fbReason?.let { " • fb=$it" } ?: "") +
                            (rendererError?.let { " • $it" } ?: ""),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}
