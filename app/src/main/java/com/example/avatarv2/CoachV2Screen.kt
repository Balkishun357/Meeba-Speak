package com.example.avatarv2

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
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
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FrontHand
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.ai.LiveConnectionPhase
import com.example.ai.LiveConversationUiState
import com.example.avatar.PlaybackAudioMonitor
import com.example.config.RemoteAppConfigPolicy
import com.example.config.RemoteAppConfigStore
import com.example.config.RemoteAvatarAssetCache
import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import com.example.data.LearnerProfile
import com.example.ui.theme.BerryError
import com.example.ui.theme.BerryErrorContainer
import com.example.ui.theme.BerryOnErrorContainer
import com.example.ui.theme.LagoonOnPrimary
import com.example.ui.theme.LagoonPrimary
import com.example.ui.theme.LagoonPrimaryContainer
import com.example.ui.theme.MutedInkOnSurfaceVariant
import com.example.ui.theme.SoftCocoaInk
import com.example.ui.theme.SoftOutlineVariant
import com.example.ui.theme.SurfaceLowestLight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Brand-new standalone AI Public Speaking Coach screen visually modeled on the
 * approved Meeba AI Coach reference layout:
 * - Large warm cream top 3D stage (`SurfaceView`) showing the textured 3D mentor
 *   head, swept hair, expressive eyes, teal polo with chest badge & welcoming hand.
 * - Rounded warm cream card rising right below with Meet Role progress, bilingual title,
 *   lavender TODAY'S OBJECTIVE card, Live Voice / Turn-Based CTAs, and 5 instant
 *   expression preview chips (`Idle`, `Smile`, `Speak`, `Think`, `Listen`).
 */
@Composable
fun CoachV2Screen(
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
    topic: String = "My School"
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val remoteSnapshot by RemoteAppConfigStore.snapshotFlow.collectAsStateWithLifecycle()

    var activeMode by remember { mutableStateOf(CoachV2Mode.SMILE) }
    var diag by remember { mutableStateOf(CoachV2Diagnostics()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var micDenied by remember { mutableStateOf<String?>(null) }
    var frame by remember { mutableStateOf(CoachV2Frame()) }

    val coachRemoteConfig = remoteSnapshot.roles[AIRoleId.COACH]
    val coachRoleDef = remember(remoteSnapshot) { AIRoleRegistry.roleById(AIRoleId.COACH) }
    val coachAvatarBehavior = remember(coachRemoteConfig?.avatarCustomization) {
        RemoteAppConfigPolicy.effectiveRoleCustomization(coachRemoteConfig)
    }
    val bundledAssetPath = remember(coachRemoteConfig?.avatarAssetKey) {
        CoachV2Spec.assetPathForRole(AIRoleId.COACH, coachRemoteConfig?.avatarAssetKey)
    }
    val resolvedAsset = remember(remoteSnapshot) {
        RemoteAppConfigPolicy.resolveAvatarAsset(
            roleConfig = coachRemoteConfig,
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
            RemoteAvatarAssetCache.buildCacheKey(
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
            RemoteAvatarAssetCache.peekCachedGlb(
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
    var replacementState by remember {
        val persistedLastWorking = RemoteAvatarAssetCache
            .getLastWorkingCachedGlb(context, AIRoleId.COACH.code)?.absolutePath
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
    var lastCommittedLoadedPath by remember { mutableStateOf("") }

    LaunchedEffect(
        wantsCustom,
        requestKey,
        bundledAssetPath,
        cachedCustomPath,
        resolvedAsset.expectedSizeBytes,
        resolvedAsset.shouldApplyGlbOverrides
    ) {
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
            "[coach_screen] role=COACH useCustom=$wantsCustom " +
                "hasUrl=${!resolvedAsset.httpsUrl.isNullOrBlank()} " +
                "shaPresent=${!resolvedAsset.expectedSha256.isNullOrBlank()} " +
                "v=${resolvedAsset.avatarVersion.orEmpty()} tag=${resolvedAsset.avatarReleaseTag.orEmpty()} " +
                "cached=${cachedCustomPath != null} applyOverrides=${resolvedAsset.shouldApplyGlbOverrides}"
        )
        if (!wantsCustom || requestKey == null) {
            withContext(Dispatchers.IO) {
                RemoteAvatarAssetCache.recordBundledActive(context, AIRoleId.COACH.code)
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
        val result = RemoteAvatarAssetCache.getOrFetchVerifiedGlbWithResult(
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
                "[coach_screen] role=COACH custom GLB verified & staged (fromCache=${result.fromCache}, bytes=${result.file.length()})"
            )
            replacementState = replacementState.onDownloadSucceeded(
                requestKey = requestKey,
                verifiedLocalPath = result.file.absolutePath,
                overrides = overrides
            )
        } else {
            Log.w(
                CoachV2Spec.LOG_TAG,
                "[coach_screen] role=COACH custom GLB unavailable (${result.failureReason}); preserving ${replacementState.activePath}"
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
        val isCustom = RemoteAvatarAssetCache.isLocalCachedAvatarPath(loaded)
        val previousWorking = replacementState.lastWorkingCustomPath
        lastCommittedLoadedPath = loaded
        replacementState = replacementState.onFilamentLoaded(
            loadedPath = loaded,
            isCustomLocalPath = isCustom
        )
        withContext(Dispatchers.IO) {
            if (isCustom) {
                RemoteAvatarAssetCache.recordModelLoaded(
                    context = context,
                    roleIdCode = AIRoleId.COACH.code,
                    activeFilePath = loaded,
                    previousWorkingFilePath = previousWorking
                )
                RemoteAvatarAssetCache.pruneSupersededFiles(
                    context = context,
                    extraProtectedPathsOrNames = setOfNotNull(loaded, previousWorking)
                )
            } else if (!wantsCustom) {
                RemoteAvatarAssetCache.recordBundledActive(context, AIRoleId.COACH.code)
            }
        }
    }

    val tracker = remember { CoachV2AudioVisemeTracker() }
    val animator = remember { CoachV2Animator() }
    val isLive = liveSessionState.isActive

    LaunchedEffect(isLive) {
        if (isLive) activeMode = CoachV2Mode.AUTO
    }

    DisposableEffect(livePlaybackMonitor) {
        tracker.attach(livePlaybackMonitor)
        onDispose { tracker.detach() }
    }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && isLive) onStopLiveOnBackground()
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    BackHandler {
        if (isLive) onStopLiveOnBackground()
        onBack()
    }

    LaunchedEffect(activeMode, liveSessionState.phase, aiConsentGranted, coachAvatarBehavior) {
        animator.reset()
        val startNs = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val sec = ((now - startNs) / 1_000_000_000.0).toFloat()
            val snap = tracker.sampleAtPlaybackHead()
            frame = animator.step(
                elapsedSec = sec,
                mode = activeMode,
                phase = liveSessionState.phase,
                audio = snap.slice,
                isTrackPlaying = snap.isTrackPlaying,
                wasInterrupted = snap.wasInterrupted,
                consentGranted = aiConsentGranted,
                playbackHeadFrame = snap.playbackHeadFrame,
                behavior = coachAvatarBehavior
            )
            delay(RemoteAppConfigStore.effectiveAvatarFrameIntervalMs())
        }
    }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            micDenied = null
            activeMode = CoachV2Mode.AUTO
            onStartLiveSession(topic, learner.preferredLanguage)
        } else {
            micDenied = "Microphone permission is needed for Live Voice conversation."
        }
    }

    fun startLive() {
        if (!aiConsentGranted) {
            onOpenParentSafety()
            return
        }
        val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (ok) {
            micDenied = null
            activeMode = CoachV2Mode.AUTO
            onStartLiveSession(topic, learner.preferredLanguage)
        } else {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color(0xFFFBF0E1),
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Fixed Non-Scrolling 3D Character Hero Stage matching approved reference backdrop
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(336.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFFFCF4E8), Color(0xFFF6E4CE))
                        )
                    )
                    .testTag("coach_v2_hero_stage")
            ) {
                CoachV2AvatarSurface(
                    frame = frame,
                    assetPath = effectiveAssetPath,
                    fallbackAssetPath = surfaceFallbackPath,
                    glbOverrides = effectiveGlbOverrides,
                    pendingAssetPath = replacementState.pendingCandidatePath,
                    pendingGlbOverrides = replacementState.pendingCandidateOverrides,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("coach_v2_surface"),
                    onDiagnostics = { d ->
                        diag = d
                        if (!d.error.isNullOrBlank()) errorMsg = d.error
                    },
                    onReplacementLoadResult = { candidatePath, success, reason ->
                        if (success) {
                            errorMsg = null
                        } else {
                            replacementState = replacementState.onFilamentReplacementFailed(
                                candidatePath = candidatePath,
                                requestKey = replacementState.pendingCandidateRequestKey,
                                bundledAssetPath = bundledAssetPath,
                                reason = reason
                            )
                        }
                    },
                    onError = { errorMsg = it }
                )

                // Minimal top back button overlaid gracefully
                IconButton(
                    onClick = {
                        if (isLive) onStopLiveOnBackground()
                        onBack()
                    },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .background(SurfaceLowestLight.copy(alpha = 0.78f), CircleShape)
                        .testTag("coach_v2_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = SoftCocoaInk)
                }

                // State indicator pill (top-right)
                Surface(
                    color = if (errorMsg != null) BerryErrorContainer else SurfaceLowestLight.copy(alpha = 0.90f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, if (errorMsg != null) BerryError.copy(alpha = 0.45f) else SoftOutlineVariant),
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
                                        errorMsg != null -> BerryError
                                        frame.state == CoachV2State.SPEAKING -> LagoonPrimary
                                        frame.state == CoachV2State.THINKING -> Color(0xFF443188)
                                        else -> Color(0xFF1F9D5C)
                                    }
                                )
                        )
                        Text(
                            text = when {
                                errorMsg != null -> "3D Error"
                                isFetchingCustom -> "Loading 3D…"
                                else -> frame.state.displayLabel
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (errorMsg != null) BerryOnErrorContainer else SoftCocoaInk
                        )
                    }
                }

                // Honest error banner when native Filament fails (no fake image fallback!)
                val err = errorMsg
                if (err != null) {
                    Surface(
                        color = BerryErrorContainer.copy(alpha = 0.96f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, BerryError.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(20.dp)
                            .testTag("coach_v2_error_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = "3D error", tint = BerryError)
                            Text("3D Renderer Unavailable", fontWeight = FontWeight.Bold, color = BerryOnErrorContainer)
                            Text(
                                err,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = BerryOnErrorContainer,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Overlapping Rounded Warm Cream Sheet matching approved reference layout!
            Surface(
                color = Color(0xFFFFFBF4),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 316.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Meet Role progress row
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "$topic • Meet Role",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFD66A2E)
                            )
                            Text(
                                if (isLive) formatMmSs(liveSessionState.elapsedSeconds) + " / 8:00" else "6 min",
                                style = MaterialTheme.typography.labelMedium,
                                color = MutedInkOnSurfaceVariant
                            )
                        }
                        val prog = if (isLive) (liveSessionState.elapsedSeconds.toFloat() / CoachV2Spec.MAX_SESSION_SECONDS).coerceIn(0.06f, 1f) else 0.16f
                        LinearProgressIndicator(
                            progress = { prog },
                            color = LagoonPrimary,
                            trackColor = Color(0xFFF6DFCF),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(50))
                        )
                    }

                    // Title block matching approved reference
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(LagoonPrimaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.RecordVoiceOver,
                                contentDescription = null,
                                tint = LagoonPrimary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Column {
                            Text(
                                coachRoleDef.title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = SoftCocoaInk
                            )
                            Text(
                                RemoteAppConfigPolicy.effectiveDisplayNameHindi(AIRoleId.COACH, coachRemoteConfig),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = LagoonPrimary
                            )
                        }
                    }

                    Text(
                        coachRoleDef.tagline,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SoftCocoaInk.copy(alpha = 0.85f)
                    )

                    // Instant 5-state visual verification chips (Idle, Smile, Speak, Think, Listen)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(CoachV2Mode.IDLE, CoachV2Mode.SMILE, CoachV2Mode.SPEAK, CoachV2Mode.THINK, CoachV2Mode.LISTEN).forEach { m ->
                            FilterChip(
                                selected = activeMode == m,
                                onClick = { activeMode = m },
                                label = { Text(m.label) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("coach_v2_mode_${m.name.lowercase()}")
                            )
                        }
                    }

                    if (!isLive) {
                        // Soft lavender TODAY'S OBJECTIVE card matching reference
                        Surface(
                            color = Color(0xFFDEE4FF),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    "TODAY'S OBJECTIVE",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF1F3B82)
                                )
                                Text(
                                    "Explain what makes your school day interesting using clear details.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF13265A)
                                )
                            }
                        }

                        Text(
                            "Take your time. You can pause, skip a question, repeat, or finish early anytime.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedInkOnSurfaceVariant
                        )

                        if (micDenied != null) {
                            Surface(color = BerryErrorContainer, shape = RoundedCornerShape(12.dp)) {
                                Text(micDenied.orEmpty(), color = BerryOnErrorContainer, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                            }
                        }

                        Button(
                            onClick = { startLive() },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(containerColor = LagoonPrimary, contentColor = LagoonOnPrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .testTag("coach_v2_start_live_button")
                        ) {
                            Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (aiConsentGranted) "Start Live Voice (Preview)" else "Parent Consent Required",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        OutlinedButton(
                            onClick = onSwitchToTurnBased,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.2.dp, SoftOutlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("coach_v2_turn_based_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = SoftCocoaInk, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Start Turn-Based / Text Practice", color = SoftCocoaInk, style = MaterialTheme.typography.titleSmall)
                        }
                    } else {
                        // Active Live Voice controls with same 3D coach remaining visible above!
                        Surface(
                            color = Color(0xFFF6EFE5),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = LagoonPrimary)
                                    LinearProgressIndicator(
                                        progress = { maxOf(liveSessionState.micLevel, frame.rmsEnergy * 4.5f).coerceIn(0.04f, 1f) },
                                        color = LagoonPrimary,
                                        trackColor = SurfaceLowestLight,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(50))
                                    )
                                }
                                Surface(color = SurfaceLowestLight, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                                    val caption = liveSessionState.partialAiTranscript.ifBlank {
                                        liveSessionState.partialChildTranscript.ifBlank {
                                            liveSessionState.transcriptLines.lastOrNull()?.text ?: "Say hello to Meeba Coach!"
                                        }
                                    }
                                    Text(caption, color = LagoonPrimary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(
                                        onClick = onToggleLiveMute,
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("coach_v2_mute_button")
                                    ) {
                                        Icon(if (liveSessionState.isMicMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (liveSessionState.isMicMuted) "Unmute" else "Mute")
                                    }
                                    OutlinedButton(
                                        onClick = onInterruptLiveAi,
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("coach_v2_interrupt_button")
                                    ) {
                                        Icon(Icons.Rounded.FrontHand, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Interrupt")
                                    }
                                }
                                Button(
                                    onClick = onFinishLiveSession,
                                    shape = RoundedCornerShape(50),
                                    colors = ButtonDefaults.buttonColors(containerColor = LagoonPrimary, contentColor = LagoonOnPrimary),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("coach_v2_finish_button")
                                ) {
                                    Text("Finish & Get Feedback", fontWeight = FontWeight.Bold)
                                }
                                TextButton(onClick = onSwitchToTurnBased, modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) {
                                    Text("Switch to Turn-Based / Text Practice", color = LagoonPrimary)
                                }
                            }
                        }
                    }

                    // Compact debug-only technical footer (never shown to children in Release!)
                    if (BuildConfig.DEBUG) {
                        Surface(
                            color = Color(0xFFF3ECE2),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("coach_v2_debug_footer")
                        ) {
                            val isCustomLoaded = diag.loadedAssetPath.isNotBlank() &&
                                RemoteAvatarAssetCache.isLocalCachedAvatarPath(diag.loadedAssetPath)
                            val sourceLabel = when {
                                isCustomLoaded -> "CUSTOM"
                                isFetchingCustom -> "FETCHING"
                                else -> "BUNDLED"
                            }
                            val fbReason = customFetchFallbackReason ?: diag.fallbackReason
                            Text(
                                text = "DEV v2/$sourceLabel • GLB=${if (diag.assetLoaded) "${diag.assetBytes / 1024}KB" else "loading"} " +
                                    "• tex=${diag.embeddedTextureCount} • morphMeshes=${diag.morphEntityCount} " +
                                    "• ${diag.framesRendered}f (${"%.1f".format(diag.fps)} fps) • surf=${diag.surfaceSize} " +
                                    "• sync=${if (frame.isLiveLipSyncActive) "LIVE" else activeMode.name}" +
                                    (fbReason?.let { " • fb=$it" } ?: ""),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MutedInkOnSurfaceVariant,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                }
                }
            }
        }
    }
}

private fun formatMmSs(totalSeconds: Int): String {
    val s = totalSeconds.coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}
