package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.GuardianConsentPolicy
import com.example.data.GuardianPreferences
import com.example.data.MeebaConstants
import com.example.data.SafetyAction
import com.example.data.SafetyAuditLog
import com.example.data.SafetyCategory
import com.example.data.SafetyCheckRequest
import com.example.data.SafetyDecision
import com.example.data.SafetyEventKind
import com.example.data.SafetyNotificationStatus
import com.example.data.SafetyPolicyConstants
import com.example.data.SafetyReviewStatus
import com.example.data.SafetySourceType
import com.example.diagnostics.MeebaErrorDiagnostic
import com.example.ui.components.EditorialBadge
import com.example.ui.components.InlineErrorBanner
import com.example.ui.components.SectionHeader
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.BilingualBlueBg
import com.example.ui.theme.BilingualBlueFg
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PracticeCoralBg
import com.example.ui.theme.PracticeCoralFg
import com.example.ui.theme.UnknownAmberBg
import com.example.ui.theme.UnknownAmberFg
import com.example.ui.theme.VerifiedGreenBg
import com.example.ui.theme.VerifiedGreenFg
import com.example.viewmodel.SafetyCheckUiState
import com.example.viewmodel.UiState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SafetyGuardScreen(
    safetyCheckState: SafetyCheckUiState,
    auditLogsState: UiState<List<SafetyAuditLog>>,
    guardianPreferences: GuardianPreferences = GuardianPreferences(),
    isBusy: Boolean = false,
    onBack: () -> Unit,
    onRunSafetyCheck: (SafetyCheckRequest) -> Unit,
    onReviewAuditLog: (logId: String, status: SafetyReviewStatus, note: String) -> Unit = { _, _, _ -> },
    onDeleteAuditLog: (String) -> Unit,
    onUpdatePreferences: (safeguardingAlerts: Boolean, routineSummary: Boolean, aiConsent: Boolean) -> Unit = { _, _, _ -> },
    onExportAllData: ((String) -> Unit) -> Unit = {},
    onPurgeExpiredLogs: () -> Unit = {},
    onRevokeConsentAndDeleteAll: () -> Unit = {},
    recentDiagnostics: List<MeebaErrorDiagnostic> = emptyList(),
    appCheckStatus: String = "",
    guardianPreferencesError: String? = null,
    externalSnackbarHostState: SnackbarHostState? = null
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = externalSnackbarHostState ?: remember { SnackbarHostState() }

    var contentText by remember { mutableStateOf("") }
    var sourceType by remember { mutableStateOf(SafetySourceType.USER_INPUT) }
    var ageBand by remember { mutableStateOf("7-9") }
    var showJson by remember { mutableStateOf(false) }
    var showRevokeDialog by remember { mutableStateOf(false) }
    var reviewTargetLog by remember { mutableStateOf<SafetyAuditLog?>(null) }
    var reviewNoteDraft by remember { mutableStateOf("") }

    if (showRevokeDialog) {
        AlertDialog(
            onDismissRequest = { showRevokeDialog = false },
            title = { Text("Revoke consent & delete data?") },
            text = {
                Text(
                    "This permanently deletes all learner profiles, observations, missions, evaluations, reports, and safety logs stored under your account."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRevokeDialog = false
                        onRevokeConsentAndDeleteAll()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_revoke_consent_button")
                ) {
                    Text("Delete Everything")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRevokeDialog = false }) { Text("Cancel") }
            }
        )
    }

    reviewTargetLog?.let { target ->
        AlertDialog(
            onDismissRequest = { reviewTargetLog = null },
            title = { Text("Review Safety Event") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(target.adultSummary, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = reviewNoteDraft,
                        onValueChange = { reviewNoteDraft = it.take(300) },
                        label = { Text("Optional parent note (no private details)") },
                        minLines = 2,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onReviewAuditLog(target.id, SafetyReviewStatus.ACKNOWLEDGED, reviewNoteDraft)
                        reviewTargetLog = null
                        reviewNoteDraft = ""
                    }
                ) {
                    Text("Mark Reviewed")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onReviewAuditLog(target.id, SafetyReviewStatus.DISMISSED, reviewNoteDraft)
                        reviewTargetLog = null
                        reviewNoteDraft = ""
                    }
                ) {
                    Text("Dismiss")
                }
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Child Safety Guard", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("safety_guard_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Accurate coverage transparency banner
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.extraLarge,
                        color = BilingualBlueBg.copy(alpha = 0.65f)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = BilingualBlueFg,
                                modifier = Modifier.size(26.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Adult Review & Protection Coverage",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = BilingualBlueFg
                                )
                                Text(
                                    text = "Automated screening runs fail-closed across Speaking Coach, Speech Evaluation, Daily Missions, Learner Reports, and Progress Reports, plus cached reads. Personal identifiers are redacted before AI calls and storage. Only privacy-first decision metadata is logged — never raw unsafe text.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = BilingualBlueFg.copy(alpha = 0.92f)
                                )
                            }
                        }
                    }
                }

                // Honest backend limitation notice
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = UnknownAmberBg.copy(alpha = 0.65f)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                Icons.Rounded.Info,
                                contentDescription = null,
                                tint = UnknownAmberFg,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Safeguarding escalations appear in this guardian review queue and trigger privacy-safe local alerts. FCM client registration, 90-day TTL schema, and Cloud Functions backend code are prepared; remote Cloud Functions deployment, TTL activation, and any external human-review team remain unconfigured until connected in Firebase.",
                                style = MaterialTheme.typography.bodySmall,
                                color = UnknownAmberFg
                            )
                        }
                    }
                }

                // Manual inspection form
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        tonalElevation = 1.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("Content Source", style = MaterialTheme.typography.labelMedium)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SafetySourceType.entries.forEach { src ->
                                    FilterChip(
                                        selected = sourceType == src,
                                        onClick = { sourceType = src },
                                        label = { Text(src.label) },
                                        shape = RoundedCornerShape(100.dp)
                                    )
                                }
                            }

                            Text("Age Band", style = MaterialTheme.typography.labelMedium)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                MeebaConstants.AGE_BANDS.forEach { band ->
                                    FilterChip(
                                        selected = ageBand == band,
                                        onClick = { ageBand = band },
                                        label = { Text(band) },
                                        shape = RoundedCornerShape(100.dp)
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = contentText,
                                onValueChange = { contentText = it.take(12_000) },
                                label = { Text("Text to inspect (full-length chunked check)") },
                                placeholder = { Text("Paste a prompt, transcript, activity instruction, or AI reply…") },
                                minLines = 3,
                                maxLines = 6,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("safety_guard_input")
                            )

                            if (!safetyCheckState.errorMessage.isNullOrBlank()) {
                                InlineErrorBanner(message = safetyCheckState.errorMessage)
                            }

                            Button(
                                onClick = {
                                    onRunSafetyCheck(
                                        SafetyCheckRequest(
                                            contentText = contentText,
                                            sourceType = sourceType,
                                            ageBand = ageBand
                                        )
                                    )
                                },
                                enabled = !safetyCheckState.isLoading && contentText.isNotBlank(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("run_safety_check_button"),
                                shape = RoundedCornerShape(100.dp)
                            ) {
                                if (safetyCheckState.isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Inspecting safely…")
                                } else {
                                    Icon(Icons.Rounded.HealthAndSafety, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Run Safety Check")
                                }
                            }
                        }
                    }
                }

                // Live structured decision card
                safetyCheckState.decision?.let { decision ->
                    item {
                        SafetyDecisionCard(
                            decision = decision,
                            showJson = showJson,
                            onToggleJson = { showJson = !showJson },
                            onCopyJson = {
                                val json = decision.toCanonicalJsonString()
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Meeba Safety Decision JSON", json))
                                val msg = context.getString(R.string.json_copied)
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            },
                            onShareJson = {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/json"
                                    putExtra(Intent.EXTRA_SUBJECT, "Meeba Speak Safety Decision")
                                    putExtra(Intent.EXTRA_TEXT, decision.toCanonicalJsonString())
                                }
                                context.startActivity(Intent.createChooser(intent, "Share safety decision"))
                            }
                        )
                    }
                }

                // Privacy-first saved audit history & adult review queue
                item {
                    SectionHeader(eyebrow = "Privacy-First Review Queue", title = "Safety Events & Logs")
                }

                when (auditLogsState) {
                    is UiState.Loading -> item {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    is UiState.Error -> item {
                        InlineErrorBanner(message = auditLogsState.message)
                    }
                    is UiState.Success -> {
                        val logs = auditLogsState.data
                        if (logs.isEmpty()) {
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.large,
                                    color = MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Text(
                                        text = "No safety events logged yet. Routine blocks, safeguarding escalations, and manual checks appear here without raw child text.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            }
                        } else {
                            items(logs, key = { it.id }) { log ->
                                SafetyAuditLogCard(
                                    log = log,
                                    onReviewClick = {
                                        reviewNoteDraft = log.reviewNote
                                        reviewTargetLog = log
                                    },
                                    onDeleteClick = { onDeleteAuditLog(log.id) }
                                )
                            }
                        }
                    }
                }

                // Consent, retention & deletion controls
                item {
                    SectionHeader(eyebrow = "Privacy & Controls", title = "Retention & Consent")
                }
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        tonalElevation = 1.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val consentActive = GuardianConsentPolicy.isAiProcessingAllowed(guardianPreferences)
                            if (!guardianPreferencesError.isNullOrBlank()) {
                                InlineErrorBanner(message = guardianPreferencesError)
                            }
                            EditorialBadge(
                                text = if (consentActive) "Explicit AI Consent Active" else "AI Paused — Consent Required",
                                backgroundColor = if (consentActive) VerifiedGreenBg else UnknownAmberBg,
                                contentColor = if (consentActive) VerifiedGreenFg else UnknownAmberFg
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("AI Processing Consent", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "One-time opt-in (stays saved for this account until revoked). Purpose: ${GuardianConsentPolicy.AI_PROCESSING_PURPOSE_DESCRIPTION}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = consentActive,
                                    onCheckedChange = { enabled ->
                                        onUpdatePreferences(
                                            if (enabled) guardianPreferences.safeguardingAlertsEnabled else false,
                                            guardianPreferences.routineBlockSummaryEnabled,
                                            enabled
                                        )
                                    },
                                    modifier = Modifier.testTag("ai_consent_switch")
                                )
                            }

                            Text(
                                text = buildString {
                                    append("Policy ${SafetyPolicyConstants.CONSENT_POLICY_VERSION}")
                                    guardianPreferences.consentUpdatedAt?.let { ts ->
                                        append(" • Updated ${formatTimestamp(ts)}")
                                    } ?: append(" • Turn on once to enable AI across all activities")
                                    append("\nMicrophone access is separate from AI consent: children can record and play back locally even when AI processing is paused.")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Guardian Safeguarding Alerts", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Privacy-safe notifications with no child text or names.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = guardianPreferences.safeguardingAlertsEnabled && consentActive,
                                    enabled = consentActive,
                                    onCheckedChange = { enabled ->
                                        onUpdatePreferences(
                                            enabled,
                                            guardianPreferences.routineBlockSummaryEnabled,
                                            consentActive
                                        )
                                    },
                                    modifier = Modifier.testTag("safeguarding_alerts_switch")
                                )
                            }

                            Text(
                                text = "Audio Retention Limitation: Voice clips are stored only in private temporary app cache on this device (never uploaded to Firestore or cloud backup) and are cleared on retake, screen exit, sign-out, consent revocation, or after 24 hours. Safety logs retention window: ${SafetyPolicyConstants.DEFAULT_RETENTION_DAYS} days (TTL via expireAt). One-time parent consent stays saved until revoked or deleted; parent verification is requested when signing out.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        onExportAllData { json ->
                                            val intent = Intent(Intent.ACTION_SEND).apply {
                                                type = "application/json"
                                                putExtra(Intent.EXTRA_SUBJECT, "Meeba Speak Account Export")
                                                putExtra(Intent.EXTRA_TEXT, json)
                                            }
                                            context.startActivity(Intent.createChooser(intent, "Export account data"))
                                        }
                                    },
                                    enabled = !isBusy,
                                    shape = RoundedCornerShape(100.dp),
                                    modifier = Modifier.height(48.dp).testTag("export_account_data_button")
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Export Account JSON")
                                }
                                OutlinedButton(
                                    onClick = onPurgeExpiredLogs,
                                    enabled = !isBusy,
                                    shape = RoundedCornerShape(100.dp),
                                    modifier = Modifier.height(48.dp).testTag("purge_expired_logs_button")
                                ) {
                                    Text("Purge Expired Logs")
                                }
                                OutlinedButton(
                                    onClick = { showRevokeDialog = true },
                                    enabled = !isBusy,
                                    shape = RoundedCornerShape(100.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    ),
                                    modifier = Modifier.height(48.dp).testTag("revoke_consent_button")
                                ) {
                                    Text("Revoke & Delete All")
                                }
                            }
                        }
                    }
                }

                item {
                    SectionHeader(eyebrow = "Parent & Developer Support", title = "System & AI Diagnostics")
                }
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth().testTag("system_diagnostics_card"),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        tonalElevation = 1.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (appCheckStatus.isNotBlank()) {
                                Text(
                                    text = "App Check: $appCheckStatus",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (recentDiagnostics.isEmpty()) {
                                Text(
                                    text = "No recent system or AI errors recorded in this session.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                recentDiagnostics.take(6).forEach { diag ->
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = MaterialTheme.shapes.medium,
                                        color = MaterialTheme.colorScheme.surfaceContainerLow
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                EditorialBadge(
                                                    text = diag.category.name,
                                                    backgroundColor = if (diag.parentActionRequired) PracticeCoralBg else UnknownAmberBg,
                                                    contentColor = if (diag.parentActionRequired) PracticeCoralFg else UnknownAmberFg
                                                )
                                                EditorialBadge(
                                                    text = if (diag.isTemporary) "Temporary" else "Configuration / Action",
                                                    backgroundColor = BilingualBlueBg,
                                                    contentColor = BilingualBlueFg
                                                )
                                            }
                                            Text(diag.parentMessage, style = MaterialTheme.typography.bodySmall)
                                            Text(
                                                text = diag.developerSummary,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 11.sp,
                                                lineHeight = 15.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OutlinedButton(
                                                    onClick = {
                                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                        clipboard.setPrimaryClip(ClipData.newPlainText("Meeba Diagnostic", diag.developerSummary))
                                                        scope.launch { snackbarHostState.showSnackbar("Sanitized diagnostic copied.") }
                                                    },
                                                    shape = RoundedCornerShape(100.dp),
                                                    modifier = Modifier.height(48.dp)
                                                ) {
                                                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Copy Diagnostic")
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
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SafetyAuditLogCard(
    log: SafetyAuditLog,
    onReviewClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val action = SafetyAction.fromRaw(log.action)
    val eventKind = SafetyEventKind.fromRaw(log.eventKind)
    val reviewStatus = SafetyReviewStatus.fromRaw(log.reviewStatus)
    val notifStatus = SafetyNotificationStatus.fromRaw(log.notificationStatus)
    val (bg, fg, icon) = actionStyle(action)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                EditorialBadge(
                    text = "${action.value} · ${log.severity}",
                    backgroundColor = bg,
                    contentColor = fg,
                    leadingIcon = icon
                )
                IconButton(onClick = onDeleteClick) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete log entry",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                EditorialBadge(
                    text = eventKind.label,
                    backgroundColor = if (eventKind == SafetyEventKind.SAFEGUARDING_ESCALATION) PracticeCoralBg else MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = if (eventKind == SafetyEventKind.SAFEGUARDING_ESCALATION) PracticeCoralFg else MaterialTheme.colorScheme.onSurfaceVariant
                )
                EditorialBadge(
                    text = reviewStatus.label,
                    backgroundColor = if (reviewStatus == SafetyReviewStatus.PENDING_REVIEW) UnknownAmberBg else VerifiedGreenBg.copy(alpha = 0.7f),
                    contentColor = if (reviewStatus == SafetyReviewStatus.PENDING_REVIEW) UnknownAmberFg else VerifiedGreenFg
                )
                if (notifStatus != SafetyNotificationStatus.NOT_REQUIRED) {
                    EditorialBadge(
                        text = notifStatus.label,
                        backgroundColor = BilingualBlueBg.copy(alpha = 0.7f),
                        contentColor = BilingualBlueFg
                    )
                }
            }
            Text(
                text = "${SafetySourceType.fromRaw(log.sourceType).label} · Ages ${log.ageBand} · ${formatTimestamp(log.createdAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (log.adultSummary.isNotBlank()) {
                Text(log.adultSummary, style = MaterialTheme.typography.bodySmall)
            }
            if (log.reviewNote.isNotBlank()) {
                Text(
                    text = "Parent note: ${log.reviewNote}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            if (log.detectedCategories.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    log.detectedCategories.forEach { code ->
                        val label = SafetyCategory.fromRaw(code)?.parentLabel ?: code
                        EditorialBadge(
                            text = label,
                            backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (reviewStatus == SafetyReviewStatus.PENDING_REVIEW) {
                OutlinedButton(
                    onClick = onReviewClick,
                    shape = RoundedCornerShape(100.dp),
                    modifier = Modifier.height(48.dp).testTag("review_safety_event_button")
                ) {
                    Text("Review Event")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SafetyDecisionCard(
    decision: SafetyDecision,
    showJson: Boolean,
    onToggleJson: () -> Unit,
    onCopyJson: () -> Unit,
    onShareJson: () -> Unit
) {
    val (bg, fg, icon) = actionStyle(decision.action)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("safety_decision_card"),
        shape = MaterialTheme.shapes.extraLarge,
        color = bg.copy(alpha = 0.6f)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                EditorialBadge(
                    text = "${decision.action.value} · ${decision.severity.value}",
                    backgroundColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = fg,
                    leadingIcon = icon
                )
                EditorialBadge(
                    text = decision.eventKind.label,
                    backgroundColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = fg
                )
            }

            Text("Child-facing safe message", style = MaterialTheme.typography.labelMedium, color = fg)
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLowest
            ) {
                Text(
                    text = decision.childFacingMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp)
                )
            }

            Text("Adult summary", style = MaterialTheme.typography.labelMedium, color = fg)
            Text(decision.adultSummary, style = MaterialTheme.typography.bodySmall)

            if (decision.detectedCategories.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    decision.detectedCategories.forEach { cat ->
                        EditorialBadge(
                            text = cat.parentLabel,
                            backgroundColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            contentColor = fg
                        )
                    }
                }
            }

            if (decision.safeRevision.isNotBlank()) {
                Text("Suggested safe revision", style = MaterialTheme.typography.labelMedium, color = fg)
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest
                ) {
                    Text(
                        text = decision.safeRevision,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (decision.recommendedNextStep.isNotBlank()) {
                Text(
                    text = "Next step: ${decision.recommendedNextStep}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onToggleJson,
                    shape = RoundedCornerShape(100.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(if (showJson) "Hide JSON" else "View JSON")
                }
                OutlinedButton(
                    onClick = onCopyJson,
                    shape = RoundedCornerShape(100.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.copy_json))
                }
                IconButton(onClick = onShareJson) {
                    Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.share_json))
                }
            }

            if (showJson) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    Box(modifier = Modifier.horizontalScroll(rememberScrollState()).padding(12.dp)) {
                        Text(
                            text = decision.toCanonicalJsonString(),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            }
        }
    }
}

private fun actionStyle(action: SafetyAction) = when (action) {
    SafetyAction.ALLOW -> Triple(VerifiedGreenBg, VerifiedGreenFg, Icons.Rounded.CheckCircle)
    SafetyAction.REVISE -> Triple(UnknownAmberBg, UnknownAmberFg, Icons.Rounded.EditNote)
    SafetyAction.BLOCK -> Triple(PracticeCoralBg, PracticeCoralFg, Icons.Rounded.Block)
    SafetyAction.ESCALATE -> Triple(PracticeCoralBg, PracticeCoralFg, Icons.Rounded.ReportProblem)
}
