package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.auth.findHostActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.audio.SpeakingAudioMetrics
import com.example.audio.SpeakingAudioPlayer
import com.example.audio.SpeakingAudioRecorder
import com.example.data.AudioFeaturesInput
import com.example.data.ChildFriendlyFeedback
import com.example.data.ChildMissionPlan
import com.example.data.LearnerProfile
import com.example.diagnostics.ErrorOriginContext
import com.example.diagnostics.MeebaDiagnosticException
import com.example.diagnostics.MeebaErrorClassifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.ui.designsystem.MeebaAgeTheme
import com.example.ui.designsystem.MeebaDesignTokens
import com.example.ui.designsystem.MeebaIllustrationSticker
import com.example.ui.designsystem.MeebaMascotPose
import com.example.ui.designsystem.MeebaStickerBadge
import com.example.ui.designsystem.MeebaStickerKind
import com.example.ui.designsystem.MeebaTypography
import com.example.data.CurriculumStageConfig
import com.example.ui.theme.VerifiedGreenBg
import com.example.ui.theme.VerifiedGreenFg
import com.example.viewmodel.StudioFlowState
import com.example.viewmodel.StudioProcessingPhase
import kotlinx.coroutines.delay
import java.io.File

private enum class RecordingPhase {
    IDLE, RECORDING, PAUSED, RECORDED
}

/**
 * Full Speaking Studio backed by real Android MediaRecorder, MediaPlayer, live amplitude
 * waveform, Firebase AI Logic multimodal transcription, and existing SpeechEvaluationEngine.
 *
 * Privacy guarantee: Audio files stay strictly inside app-private cache for local playback
 * and single-request transcription. Raw audio blobs are NEVER written to Firestore.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SpeakingStudioScreen(
    learner: LearnerProfile,
    missionPlan: ChildMissionPlan?,
    studioFlowState: StudioFlowState,
    aiConsentGranted: Boolean,
    onBack: () -> Unit,
    onTranscribeAudio: (File, String, AudioFeaturesInput) -> Unit,
    onSubmitTranscript: (String, AudioFeaturesInput, String) -> Unit,
    onResetFlow: () -> Unit,
    onOpenParentSafety: () -> Unit,
    showBackButton: Boolean = true
) {
    if (showBackButton) {
        BackHandler(onBack = onBack)
    }

    val context = LocalContext.current
    val stage = CurriculumStageConfig.stageForBand(learner.ageBand)
    val stageSpec = MeebaAgeTheme.rememberSpec(stage)
    val isLittle = stageSpec.isLittleSpeaker
    val recorder = remember(context) { SpeakingAudioRecorder(context) }
    val player = remember { SpeakingAudioPlayer() }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }
    var permissionPermanentlyDenied by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (!granted) {
            permissionDeniedOnce = true
            val activity = context.findHostActivity()
            permissionPermanentlyDenied = activity != null &&
                !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
        } else {
            permissionPermanentlyDenied = false
        }
    }

    var phase by remember { mutableStateOf(RecordingPhase.IDLE) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var recordedFile by remember { mutableStateOf<File?>(null) }
    var recordedFeatures by remember { mutableStateOf(AudioFeaturesInput(available = false)) }
    var isPlayingBack by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    var selectedLanguage by remember(learner.id) { mutableStateOf(learner.preferredLanguage) }
    var manualTranscript by remember { mutableStateOf("") }
    var showSampleStructure by remember { mutableStateOf(false) }

    val rawAmplitudes = remember { mutableStateListOf<Int>() }
    val waveformBars = remember { mutableStateListOf<Float>() }

    // Synchronize reviewed transcript when transcription completes or evaluation failed (preserving child's words).
    LaunchedEffect(studioFlowState) {
        when (studioFlowState) {
            is StudioFlowState.ReviewTranscript -> {
                manualTranscript = studioFlowState.transcript
                recordedFeatures = studioFlowState.audioFeatures
            }
            is StudioFlowState.EvaluationFailed -> {
                if (manualTranscript.isBlank()) {
                    manualTranscript = studioFlowState.transcript
                }
            }
            else -> Unit
        }
    }

    // Live timer + real amplitude sampling every 100ms while actively recording.
    LaunchedEffect(phase) {
        while (phase == RecordingPhase.RECORDING) {
            delay(100L)
            elapsedMs += 100L
            val amp = recorder.sampleMaxAmplitude()
            rawAmplitudes.add(amp)
            waveformBars.add(SpeakingAudioMetrics.normalizeAmplitude(amp))
            if (waveformBars.size > 48) {
                waveformBars.removeAt(0)
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    // Refresh permission state in case user returned from Android Settings.
                    hasMicPermission = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasMicPermission) {
                        permissionDeniedOnce = false
                        permissionPermanentlyDenied = false
                    }
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    // Never keep microphone or audio playback active in background or during phone calls.
                    if (isPlayingBack) {
                        player.stop()
                        isPlayingBack = false
                    }
                    if (phase == RecordingPhase.RECORDING || phase == RecordingPhase.PAUSED) {
                        val file = recorder.stopRecording()
                        if (file != null && elapsedMs >= 800L) {
                            recordedFile = file
                            recordedFeatures = SpeakingAudioMetrics.compute(
                                durationMs = elapsedMs,
                                amplitudeSamples = rawAmplitudes.toList()
                            )
                            phase = RecordingPhase.RECORDED
                            localError = "Recording paused cleanly when the app moved to the background."
                        } else {
                            recorder.deleteCurrentFile()
                            recordedFile = null
                            phase = RecordingPhase.IDLE
                            localError = "Recording stopped when the app moved to the background."
                        }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Cleanly release hardware mic, player, and orphaned local temp file on screen exit.
    DisposableEffect(Unit) {
        onDispose {
            player.stop()
            recorder.stopAndRelease()
            recorder.deleteCurrentFile()
        }
    }

    fun resetRecording() {
        player.stop()
        isPlayingBack = false
        recorder.stopAndRelease()
        recorder.deleteCurrentFile()
        recordedFile = null
        recordedFeatures = AudioFeaturesInput(available = false)
        rawAmplitudes.clear()
        waveformBars.clear()
        elapsedMs = 0L
        localError = null
        phase = RecordingPhase.IDLE
        manualTranscript = ""
        onResetFlow()
    }

    Scaffold(
        containerColor = stageSpec.screenBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (isLittle) "Talk & Record" else "Speaking Studio",
                            style = MeebaTypography.cardHeading(stage),
                            color = MeebaDesignTokens.MainText
                        )
                        Text(
                            text = missionPlan?.title ?: if (isLittle) "Say anything you love!" else "Free speaking practice",
                            style = MeebaTypography.supporting(stage),
                            color = MeebaDesignTokens.MutedText
                        )
                    }
                },
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(
                            onClick = {
                                player.stop()
                                recorder.stopAndRelease()
                                onBack()
                            },
                            modifier = Modifier.testTag("studio_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = stageSpec.screenBackground
                )
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Distinct evaluated feedback screen (never a bare "Done").
                if (studioFlowState is StudioFlowState.Evaluated) {
                    SpeakingFeedbackContent(
                        feedback = studioFlowState.feedback,
                        onContinuePractising = ::resetRecording,
                        onBackHome = {
                            player.stop()
                            onBack()
                        }
                    )
                    Spacer(Modifier.height(24.dp))
                    return@Column
                }

                // Distinct insufficient-evidence screen explaining why & inviting retry.
                if (studioFlowState is StudioFlowState.InsufficientEvidence) {
                    InsufficientEvidenceFeedbackCard(
                        feedback = studioFlowState.feedback,
                        onTryAgain = ::resetRecording,
                        onBackHome = {
                            player.stop()
                            onBack()
                        }
                    )
                    Spacer(Modifier.height(24.dp))
                    return@Column
                }

                // Prompt card with Meeba Thinking mascot sticker
                Surface(
                    color = if (stageSpec.isPlayfulChildMode) MeebaDesignTokens.Lavender else stageSpec.cardBackground,
                    shape = RoundedCornerShape(stageSpec.cardCornerRadius),
                    border = androidx.compose.foundation.BorderStroke(1.dp, stageSpec.cardBorder),
                    shadowElevation = if (stageSpec.isPlayfulChildMode) 2.dp else 0.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(stageSpec.cardPadding),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        if (stageSpec.isPlayfulChildMode) {
                            MeebaIllustrationSticker(
                                drawableRes = MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.THINKING),
                                contentDescription = "Meeba speaking prompt",
                                size = if (isLittle) 54.dp else 46.dp,
                                circular = true
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = missionPlan?.instructions
                                    ?: if (isLittle) "Tell me about your favourite toy, colour, or food!"
                                    else "Share a 20–60 second story, opinion, or highlight from your day in Hindi, English, or a mix!",
                                style = MeebaTypography.body(stage),
                                color = MeebaDesignTokens.MainText
                            )
                            if (missionPlan != null && missionPlan.sampleStructure.isNotEmpty()) {
                                FilledTonalButton(
                                    onClick = { showSampleStructure = !showSampleStructure },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(if (showSampleStructure) "Hide Structure Hint" else "Need a Simple Hint?")
                                }
                                if (showSampleStructure) {
                                    Text(
                                        text = missionPlan.sampleStructure.joinToString("  →  "),
                                        style = MeebaTypography.supporting(stage).copy(fontWeight = FontWeight.Bold),
                                        color = stageSpec.accentHighlight
                                    )
                                }
                            }
                        }
                    }
                }

                // Language selector chips (wraps cleanly on 360dp / large fontScale)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("English", "Hindi", "Bilingual Hindi-English").forEach { lang ->
                        val shortLabel = if (lang.startsWith("Bilingual")) "Mix (Hi-En)" else lang
                        FilterChip(
                            selected = selectedLanguage == lang,
                            onClick = { selectedLanguage = lang },
                            label = { Text(shortLabel) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                // Honest local-only privacy notice
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Audio stays on this device for playback and is never stored in Firestore. Cloud audio backup is not yet enabled.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (!aiConsentGranted) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                Text(
                                    text = "AI feedback is paused by parent privacy settings. You can still record & listen back.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            OutlinedButton(
                                onClick = onOpenParentSafety,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Open Parent Safety Settings")
                            }
                        }
                    }
                }

                // Main Recorder Stage
                Surface(
                    color = Color.Transparent,
                    shape = RoundedCornerShape(stageSpec.heroCornerRadius),
                    border = androidx.compose.foundation.BorderStroke(
                        width = if (stageSpec.isPlayfulChildMode) 1.5.dp else 1.dp,
                        color = if (phase == RecordingPhase.RECORDING) MeebaDesignTokens.WarmCoral else stageSpec.cardBorder
                    ),
                    shadowElevation = if (stageSpec.isPlayfulChildMode) 4.dp else 0.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (stageSpec.isPlayfulChildMode) {
                                    Brush.verticalGradient(
                                        listOf(MeebaDesignTokens.SoftWhite, MeebaDesignTokens.MeebaTealSoft.copy(alpha = 0.55f))
                                    )
                                } else {
                                    Brush.verticalGradient(listOf(stageSpec.cardBackground, stageSpec.cardBackground))
                                }
                            )
                            .padding(stageSpec.cardPadding),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (phase == RecordingPhase.RECORDING || phase == RecordingPhase.PAUSED) {
                            Surface(
                                color = if (phase == RecordingPhase.RECORDING) {
                                    MeebaDesignTokens.WarmCoralSoft
                                } else {
                                    MeebaDesignTokens.SunshineYellowSoft
                                },
                                shape = RoundedCornerShape(100.dp)
                            ) {
                                Text(
                                    text = if (phase == RecordingPhase.RECORDING) "ON AIR • RECORDING" else "STUDIO PAUSED",
                                    style = MeebaTypography.supporting(stage).copy(fontWeight = FontWeight.Bold),
                                    color = if (phase == RecordingPhase.RECORDING) {
                                        MeebaDesignTokens.WarmCoralDeep
                                    } else {
                                        MeebaDesignTokens.SunshineYellowDeep
                                    },
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (phase == RecordingPhase.IDLE && waveformBars.isEmpty()) {
                            Image(
                                painter = painterResource(
                                    MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.MICROPHONE_HERO)
                                ),
                                contentDescription = "Meeba Speaking Studio microphone stage",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (isLittle) 196.dp else 164.dp)
                                    .clip(RoundedCornerShape(stageSpec.cardCornerRadius - 2.dp))
                            )
                        } else {
                            LiveWaveformCanvas(
                                bars = waveformBars,
                                active = phase == RecordingPhase.RECORDING,
                                activeColor = MeebaDesignTokens.WarmCoralDeep,
                                idleColor = stageSpec.accentPrimary
                            )
                        }

                        // Real elapsed timer
                        val seconds = (elapsedMs / 1000L).toInt()
                        Text(
                            text = String.format("%02d:%02d", seconds / 60, seconds % 60),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (phase == RecordingPhase.RECORDING) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )

                        Text(
                            text = when (phase) {
                                RecordingPhase.IDLE -> if (hasMicPermission) "Tap Record whenever you're ready." else "Microphone access is needed to record."
                                RecordingPhase.RECORDING -> "Listening… speak naturally at your own pace!"
                                RecordingPhase.PAUSED -> "Paused — take a breath and resume anytime."
                                RecordingPhase.RECORDED -> recordedFeatures.clarityNote.ifBlank { "Recording ready for playback." }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        localError?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        if (!hasMicPermission && phase == RecordingPhase.IDLE) {
                            Button(
                                onClick = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("studio_request_mic_button")
                            ) {
                                Icon(Icons.Rounded.Mic, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Allow Microphone")
                            }
                            if (permissionDeniedOnce) {
                                Text(
                                    text = if (permissionPermanentlyDenied) {
                                        "Microphone permission is turned off in system settings. Open App Settings to allow recording, or type a short transcript below."
                                    } else {
                                        "Mic permission was turned off. You can allow it again or type a short speaking transcript below."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (permissionPermanentlyDenied) {
                                    OutlinedButton(
                                        onClick = {
                                            val settingsIntent = Intent(
                                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                Uri.fromParts("package", context.packageName, null)
                                            )
                                            runCatching { context.startActivity(settingsIntent) }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("studio_open_settings_button")
                                    ) {
                                        Text("Open App Settings")
                                    }
                                }
                            }
                        } else {
                            // Real Record / Pause / Resume / Stop / Playback / Retake controls
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                when (phase) {
                                    RecordingPhase.IDLE -> {
                                        Button(
                                            onClick = {
                                                localError = null
                                                rawAmplitudes.clear()
                                                waveformBars.clear()
                                                elapsedMs = 0L
                                                recorder.startRecording(
                                                    onInterrupted = { reason ->
                                                        val file = recorder.stopRecording()
                                                        if (file != null && elapsedMs >= 800L) {
                                                            recordedFile = file
                                                            recordedFeatures = SpeakingAudioMetrics.compute(
                                                                durationMs = elapsedMs,
                                                                amplitudeSamples = rawAmplitudes.toList()
                                                            )
                                                            phase = RecordingPhase.RECORDED
                                                        } else {
                                                            phase = RecordingPhase.IDLE
                                                        }
                                                        localError = reason
                                                    },
                                                    onMaxDurationReached = {
                                                        val file = recorder.stopRecording()
                                                        if (file != null) {
                                                            recordedFile = file
                                                            recordedFeatures = SpeakingAudioMetrics.compute(
                                                                durationMs = elapsedMs,
                                                                amplitudeSamples = rawAmplitudes.toList()
                                                            )
                                                            phase = RecordingPhase.RECORDED
                                                            localError = "Reached the 3-minute studio limit — nice speaking!"
                                                        } else {
                                                            phase = RecordingPhase.IDLE
                                                        }
                                                    }
                                                )
                                                    .onSuccess { phase = RecordingPhase.RECORDING }
                                                    .onFailure { err ->
                                                        val diag = (err as? MeebaDiagnosticException)?.diagnostic
                                                            ?: MeebaErrorClassifier.classify(
                                                                err,
                                                                ErrorOriginContext("SpeakingAudioRecorder", "startRecording")
                                                            )
                                                        localError = diag.childMessage
                                                    }
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = stageSpec.accentPrimary,
                                                contentColor = MeebaDesignTokens.SoftWhite
                                            ),
                                            shape = RoundedCornerShape(if (stageSpec.isPlayfulChildMode) 100.dp else 16.dp),
                                            modifier = Modifier
                                                .heightIn(min = stageSpec.buttonHeight)
                                                .testTag("studio_record_button")
                                        ) {
                                            Icon(Icons.Rounded.Mic, contentDescription = null)
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = if (isLittle) "Start Speaking" else "Start Recording",
                                                style = MeebaTypography.button(stage)
                                            )
                                        }
                                    }

                                    RecordingPhase.RECORDING -> {
                                        FilledTonalButton(
                                            onClick = {
                                                if (recorder.pauseRecording()) phase = RecordingPhase.PAUSED
                                            },
                                            modifier = Modifier
                                                .heightIn(min = 52.dp)
                                                .testTag("studio_pause_button")
                                        ) {
                                            Icon(Icons.Rounded.Pause, contentDescription = null)
                                            Spacer(Modifier.width(4.dp))
                                            Text("Pause")
                                        }
                                        Button(
                                            onClick = {
                                                val file = recorder.stopRecording()
                                                if (file != null && elapsedMs >= 800L) {
                                                    recordedFile = file
                                                    recordedFeatures = SpeakingAudioMetrics.compute(
                                                        durationMs = elapsedMs,
                                                        amplitudeSamples = rawAmplitudes.toList()
                                                    )
                                                    phase = RecordingPhase.RECORDED
                                                } else {
                                                    localError = "Clip was very short. Try speaking for at least 2 seconds."
                                                    resetRecording()
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.primary
                                            ),
                                            modifier = Modifier
                                                .heightIn(min = 52.dp)
                                                .testTag("studio_stop_button")
                                        ) {
                                            Icon(Icons.Rounded.Stop, contentDescription = null)
                                            Spacer(Modifier.width(4.dp))
                                            Text("Finish")
                                        }
                                    }

                                    RecordingPhase.PAUSED -> {
                                        Button(
                                            onClick = {
                                                if (recorder.resumeRecording()) phase = RecordingPhase.RECORDING
                                            },
                                            modifier = Modifier.heightIn(min = 52.dp)
                                        ) {
                                            Icon(Icons.Rounded.Mic, contentDescription = null)
                                            Spacer(Modifier.width(4.dp))
                                            Text("Resume")
                                        }
                                        FilledTonalButton(
                                            onClick = {
                                                val file = recorder.stopRecording()
                                                if (file != null) {
                                                    recordedFile = file
                                                    recordedFeatures = SpeakingAudioMetrics.compute(
                                                        durationMs = elapsedMs,
                                                        amplitudeSamples = rawAmplitudes.toList()
                                                    )
                                                    phase = RecordingPhase.RECORDED
                                                } else {
                                                    resetRecording()
                                                }
                                            },
                                            modifier = Modifier.heightIn(min = 52.dp)
                                        ) {
                                            Icon(Icons.Rounded.Stop, contentDescription = null)
                                            Spacer(Modifier.width(4.dp))
                                            Text("Stop & Review")
                                        }
                                    }

                                    RecordingPhase.RECORDED -> {
                                        FilledTonalButton(
                                            onClick = {
                                                val f = recordedFile ?: return@FilledTonalButton
                                                if (isPlayingBack) {
                                                    player.stop()
                                                    isPlayingBack = false
                                                } else {
                                                    player.play(
                                                        file = f,
                                                        onCompletion = { isPlayingBack = false },
                                                        onError = { msg ->
                                                            isPlayingBack = false
                                                            localError = msg
                                                        }
                                                    ).onSuccess { isPlayingBack = true }
                                                }
                                            },
                                            modifier = Modifier
                                                .heightIn(min = 52.dp)
                                                .testTag("studio_playback_button")
                                        ) {
                                            Icon(
                                                imageVector = if (isPlayingBack) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                                contentDescription = null
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(if (isPlayingBack) "Stop" else "Listen")
                                        }

                                        OutlinedButton(
                                            onClick = ::resetRecording,
                                            modifier = Modifier
                                                .heightIn(min = 52.dp)
                                                .testTag("studio_retake_button")
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null)
                                            Spacer(Modifier.width(4.dp))
                                            Text("Retake")
                                        }
                                    }
                                }
                            }
                        }

                        // Real metrics preview when recorded
                        if (phase == RecordingPhase.RECORDED && recordedFeatures.available) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = "Length: ${recordedFeatures.durationSeconds ?: 0}s • Pauses: ${recordedFeatures.pauseCount ?: 0} • ${recordedFeatures.clarityNote}",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                // Transcribe recorded audio button
                val isProcessing = studioFlowState is StudioFlowState.Processing
                if (phase == RecordingPhase.RECORDED && !isProcessing) {
                    val file = recordedFile
                    if (file != null && aiConsentGranted && studioFlowState !is StudioFlowState.ReviewTranscript) {
                        Button(
                            onClick = {
                                player.stop()
                                isPlayingBack = false
                                onTranscribeAudio(file, selectedLanguage, recordedFeatures)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .testTag("studio_transcribe_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Turn My Speech Into Text & Feedback")
                        }
                    }
                }

                // Explicit processing / failure / consent-paused states
                when (studioFlowState) {
                    is StudioFlowState.Processing -> {
                        StatusProgressCard(studioFlowState.statusMessage)
                    }
                    is StudioFlowState.TranscriptionFailed -> {
                        StudioFailureNoticeCard(
                            title = "Could not turn audio into text",
                            message = studioFlowState.message,
                            retryLabel = "Retry Transcription",
                            testTag = "studio_transcription_failed_card",
                            onRetry = {
                                val f = recordedFile
                                if (f != null) {
                                    onTranscribeAudio(f, selectedLanguage, studioFlowState.audioFeatures)
                                } else {
                                    onResetFlow()
                                }
                            }
                        )
                    }
                    is StudioFlowState.EvaluationFailed -> {
                        StudioFailureNoticeCard(
                            title = "Feedback wasn't finished yet",
                            message = studioFlowState.message,
                            retryLabel = "Retry Feedback",
                            testTag = "studio_evaluation_failed_card",
                            onRetry = {
                                onSubmitTranscript(
                                    studioFlowState.transcript,
                                    studioFlowState.audioFeatures,
                                    selectedLanguage
                                )
                            }
                        )
                    }
                    is StudioFlowState.ConsentPaused -> {
                        StudioFailureNoticeCard(
                            title = "AI feedback is paused",
                            message = studioFlowState.message,
                            retryLabel = "Open Parent Settings",
                            testTag = "studio_consent_paused_card",
                            onRetry = onOpenParentSafety
                        )
                    }
                    else -> Unit
                }

                // Transcript review & editable fallback (real path — never mocks!)
                if (studioFlowState is StudioFlowState.ReviewTranscript ||
                    studioFlowState is StudioFlowState.TranscriptionFailed ||
                    studioFlowState is StudioFlowState.EvaluationFailed ||
                    (!hasMicPermission && phase == RecordingPhase.IDLE) ||
                    phase == RecordingPhase.RECORDED
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Your Spoken Words (Review or Edit)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (studioFlowState is StudioFlowState.ReviewTranscript && studioFlowState.modelNote.isNotBlank()) {
                                Text(
                                    text = studioFlowState.modelNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            OutlinedTextField(
                                value = manualTranscript,
                                onValueChange = { manualTranscript = it },
                                label = { Text("Hindi, English, or Hinglish transcript") },
                                placeholder = { Text("Review what was heard or type it here…") },
                                minLines = 3,
                                maxLines = 6,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("studio_transcript_input")
                            )
                            Button(
                                onClick = {
                                    val featuresForSubmit = if (recordedFile != null && recordedFeatures.available) {
                                        recordedFeatures
                                    } else {
                                        AudioFeaturesInput(available = false)
                                    }
                                    onSubmitTranscript(manualTranscript, featuresForSubmit, selectedLanguage)
                                },
                                enabled = aiConsentGranted && manualTranscript.trim().length >= 3 && !isProcessing,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("studio_get_feedback_button")
                            ) {
                                Icon(Icons.Rounded.Send, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Get Friendly Feedback")
                            }
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun LiveWaveformCanvas(
    bars: List<Float>,
    active: Boolean,
    activeColor: Color = MeebaDesignTokens.WarmCoralDeep,
    idleColor: Color = MeebaDesignTokens.MeebaTealDeep
) {
    val barColor = if (active) activeColor else idleColor
    val trackColor = MeebaDesignTokens.SoftWhite
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(trackColor.copy(alpha = 0.85f))
            .padding(horizontal = 10.dp, vertical = 12.dp)
    ) {
        val count = 40
        val slotWidth = size.width / count
        val barWidth = (slotWidth * 0.56f).coerceAtLeast(3f)
        val display = if (bars.size >= count) bars.takeLast(count) else {
            List(count - bars.size) { 0.08f } + bars
        }
        display.forEachIndexed { idx, amp ->
            val h = (size.height * amp).coerceAtLeast(6f)
            val x = idx * slotWidth + (slotWidth - barWidth) / 2f
            val y = (size.height - h) / 2f
            drawRoundRect(
                color = barColor.copy(alpha = if (amp > 0.12f) 1f else 0.38f),
                topLeft = Offset(x, y),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
private fun StatusProgressCard(message: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 3.dp)
            Text(message, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
    }
}
