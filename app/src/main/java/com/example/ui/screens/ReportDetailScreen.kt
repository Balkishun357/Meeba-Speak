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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.IntelligenceReport
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.EditorialBadge
import com.example.ui.components.GuardrailStatusBanner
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReportDetailScreen(
    learnerName: String,
    report: IntelligenceReport,
    onBack: () -> Unit,
    onDeleteReport: () -> Unit,
    onNotify: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val canonicalJson = remember(report.id, report.learnerStage, report.recommendedLevel) {
        report.toCanonicalJsonString()
    }
    val skills = remember(report.id) { report.parsedSkills() }
    val targets = remember(report.id) { report.parsedPracticeTargets() }
    val gaps = remember(report.id) { report.parsedEvidenceGaps() }
    val next = remember(report.id) { report.parsedNextAssessment() }

    if (showDeleteConfirm) {
        ConfirmDeleteDialog(
            title = "Remove this report?",
            body = "Deleting this snapshot removes it from ${learnerName}'s longitudinal history.",
            confirmLabel = "Remove",
            onDismiss = { showDeleteConfirm = false },
            onConfirm = {
                showDeleteConfirm = false
                onDeleteReport()
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("$learnerName · Report", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("report_detail_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { shareJson(context, learnerName, canonicalJson) },
                        modifier = Modifier.testTag("share_json_action")
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.share_json))
                    }
                    IconButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.testTag("delete_report_action")
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete report")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = MaterialTheme.colorScheme.background
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Summary") }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("JSON") }
                    )
                }

                if (selectedTab == 0) {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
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
                                    Text(
                                        text = "AGES ${report.ageBandUsed} · ${formatTimestamp(report.createdAt).uppercase()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                    )
                                    Text(
                                        text = "${report.recommendedLevel} · ${report.learnerStage}",
                                        style = MaterialTheme.typography.headlineMedium
                                    )
                                    Text(
                                        text = report.recommendedLevelLabel,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.95f)
                                    )
                                    if (report.recommendedLevelRationale.isNotBlank()) {
                                        Text(
                                            text = report.recommendedLevelRationale,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            GuardrailStatusBanner(
                                passed = report.guardrailPassed,
                                checksCount = report.guardrailChecks.size
                            )
                            if (report.guardrailChecks.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    report.guardrailChecks.forEach { check ->
                                        EditorialBadge(
                                            text = check,
                                            backgroundColor = VerifiedGreenBg,
                                            contentColor = VerifiedGreenFg,
                                            leadingIcon = Icons.Rounded.Verified
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            SectionHeader(eyebrow = "Seen So Far", title = "Strengths")
                        }
                        if (skills.isEmpty()) {
                            item {
                                Text(
                                    text = "Add a quick note to start noticing strengths.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            items(skills.size) { index ->
                                val s = skills[index]
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    tonalElevation = 1.dp
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            EditorialBadge(
                                                text = s.verificationStatus,
                                                backgroundColor = VerifiedGreenBg,
                                                contentColor = VerifiedGreenFg
                                            )
                                            if (s.languageNoted.isNotBlank()) {
                                                EditorialBadge(
                                                    text = s.languageNoted,
                                                    backgroundColor = BilingualBlueBg,
                                                    contentColor = BilingualBlueFg
                                                )
                                            }
                                        }
                                        Text(s.skill, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = "Evidence: ${s.evidence}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (s.context.isNotBlank()) {
                                            Text(
                                                text = "Context: ${s.context}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            SectionHeader(eyebrow = "Grow Next", title = "Practice Goals")
                        }
                        items(targets.size) { index ->
                            val t = targets[index]
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                tonalElevation = 1.dp
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Rounded.Lightbulb,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        EditorialBadge(
                                            text = t.timeframe.ifBlank { "Next 2–4 weeks" },
                                            backgroundColor = PracticeCoralBg,
                                            contentColor = PracticeCoralFg
                                        )
                                    }
                                    Text(t.objective, style = MaterialTheme.typography.titleMedium)
                                    if (t.groundedIn.isNotBlank()) {
                                        Text(
                                            text = "Grounded in: ${t.groundedIn}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (t.bilingualActivity.isNotBlank()) {
                                        Surface(
                                            shape = MaterialTheme.shapes.small,
                                            color = MaterialTheme.colorScheme.surfaceContainerLow
                                        ) {
                                            Text(
                                                text = "Try: ${t.bilingualActivity}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.padding(12.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            SectionHeader(eyebrow = "Not Assumed", title = "Still Unknown")
                        }
                        items(gaps.size) { index ->
                            val g = gaps[index]
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.medium,
                                color = UnknownAmberBg.copy(alpha = 0.72f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Rounded.HelpOutline,
                                            contentDescription = null,
                                            tint = UnknownAmberFg,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "${g.area} · UNKNOWN",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = UnknownAmberFg
                                        )
                                    }
                                    Text(
                                        text = g.unknownDetail,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (g.suggestedObservation.isNotBlank()) {
                                        Text(
                                            text = "Next observation idea: ${g.suggestedObservation}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            SectionHeader(eyebrow = "Fair & Fact-Based", title = "Safety Notes")
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Rounded.AutoGraph,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text("Self-Comparison Note", style = MaterialTheme.typography.titleSmall)
                                    }
                                    Text(report.selfComparisonNote, style = MaterialTheme.typography.bodyMedium)
                                    Text("Assumptions Avoided", style = MaterialTheme.typography.titleSmall)
                                    Text(report.assumptionsAvoidedNote, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }

                        item {
                            SectionHeader(eyebrow = "Coming Up", title = "Next Check-In")
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (next.focusAreas.isNotEmpty()) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            next.focusAreas.forEach { area ->
                                                EditorialBadge(
                                                    text = area,
                                                    backgroundColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                                    contentColor = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                    Text(next.suggestedActivity, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = "Timeframe: ${next.timeframe} · Language mode: ${next.languageMode}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }

                        item {
                            Text(
                                text = stringResource(R.string.non_diagnostic_notice),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp, bottom = 24.dp)
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        clipboard.setPrimaryClip(ClipData.newPlainText("Meeba Speak JSON", canonicalJson))
                                        val msg = context.getString(R.string.json_copied)
                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                        onNotify(msg)
                                    },
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("copy_json_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.copy_json))
                                }
                                OutlinedButton(
                                    onClick = { shareJson(context, learnerName, canonicalJson) },
                                    modifier = Modifier.weight(1f).height(48.dp),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.share_json))
                                }
                            }
                        }
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surfaceContainerHighest
                            ) {
                                Box(modifier = Modifier.horizontalScroll(rememberScrollState()).padding(16.dp)) {
                                    Text(
                                        text = canonicalJson,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 12.sp,
                                        lineHeight = 18.sp,
                                        fontWeight = FontWeight.Normal,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun shareJson(context: Context, learnerName: String, json: String) {
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "application/json"
        putExtra(Intent.EXTRA_SUBJECT, "Meeba Speak Learner Intelligence Report — $learnerName")
        putExtra(Intent.EXTRA_TEXT, json)
    }
    context.startActivity(Intent.createChooser(shareIntent, "Share validated JSON"))
}
