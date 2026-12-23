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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.TrendingUp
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ProgressConstants
import com.example.data.ProgressReport
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.EditorialBadge
import com.example.ui.components.GuardrailStatusBanner
import com.example.ui.components.SectionHeader
import com.example.ui.theme.BilingualBlueBg
import com.example.ui.theme.BilingualBlueFg
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PracticeCoralBg
import com.example.ui.theme.PracticeCoralFg
import com.example.ui.theme.SoftLavenderBg
import com.example.ui.theme.SoftLavenderFg
import com.example.ui.theme.UnknownAmberBg
import com.example.ui.theme.UnknownAmberFg
import com.example.ui.theme.VerifiedGreenBg
import com.example.ui.theme.VerifiedGreenFg
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProgressDetailScreen(
    learnerName: String,
    report: ProgressReport,
    onBack: () -> Unit,
    onDeleteReport: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val canonicalJson = remember(report.id) { report.toCanonicalJsonString() }
    val summary = remember(report.id) { report.parsedSummary() }
    val trends = remember(report.id) { report.parsedSkillTrends() }
    val quality = remember(report.id) { report.parsedEvidenceQuality() }
    val priorities = remember(report.id) { report.parsedPracticePriorities() }
    val activities = remember(report.id) { report.parsedRecommendedActivities() }

    if (showDeleteConfirm) {
        ConfirmDeleteDialog(
            title = "Remove this progress report?",
            body = "Deleting this report removes it from ${learnerName}'s saved history.",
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
                title = { Text("$learnerName · Progress", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("progress_detail_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { shareProgressJson(context, learnerName, canonicalJson) },
                        modifier = Modifier.testTag("share_progress_json_action")
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.share_json))
                    }
                    IconButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.testTag("delete_progress_action")
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete progress report")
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
            modifier = Modifier.fillMaxSize().padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = MaterialTheme.colorScheme.background
                ) {
                    Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Parent Report") })
                    Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("JSON") })
                }

                if (selectedTab == 0) {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Hero Parent Summary
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.extraLarge,
                                color = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "PARENT REPORT · AGES ${report.ageBandUsed}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                    )
                                    Text(
                                        text = summary.parentReportPlainLanguage,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        EditorialBadge(
                                            text = "Evidence: ${quality.overallRating}",
                                            backgroundColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f),
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        )
                                        EditorialBadge(
                                            text = "${quality.participationCount} activities",
                                            backgroundColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f),
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        )
                                        EditorialBadge(
                                            text = "${quality.verifiedMasteryObservations} verified notes",
                                            backgroundColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f),
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        )
                                    }
                                }
                            }
                        }

                        // Guardrails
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

                        // Overall Learning Summary & Participation vs Mastery
                        item {
                            SectionHeader(eyebrow = "Own Baseline", title = "Learning Summary")
                            Spacer(modifier = Modifier.height(6.dp))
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
                                    Text(summary.summaryText, style = MaterialTheme.typography.bodyMedium)
                                    if (summary.baselineComparison.isNotBlank()) {
                                        Surface(
                                            shape = MaterialTheme.shapes.medium,
                                            color = BilingualBlueBg.copy(alpha = 0.55f)
                                        ) {
                                            Column(Modifier.padding(12.dp)) {
                                                Text("Compared to own baseline", style = MaterialTheme.typography.labelMedium, color = BilingualBlueFg)
                                                Text(summary.baselineComparison, style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                    }
                                    if (summary.participationVsMastery.isNotBlank()) {
                                        Surface(
                                            shape = MaterialTheme.shapes.medium,
                                            color = UnknownAmberBg.copy(alpha = 0.55f)
                                        ) {
                                            Column(Modifier.padding(12.dp)) {
                                                Text("Participation vs. mastery", style = MaterialTheme.typography.labelMedium, color = UnknownAmberFg)
                                                Text(summary.participationVsMastery, style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Skill Trends
                        if (trends.isNotEmpty()) {
                            item { SectionHeader(eyebrow = "Over Time", title = "Skill Trends") }
                            items(trends.size) { index ->
                                val t = trends[index]
                                val (bg, fg, icon) = when (t.trendStatus) {
                                    "IMPROVING" -> Triple(VerifiedGreenBg, VerifiedGreenFg, Icons.Rounded.TrendingUp)
                                    "STEADY" -> Triple(BilingualBlueBg, BilingualBlueFg, Icons.Rounded.CheckCircle)
                                    "NEEDS_PRACTICE" -> Triple(PracticeCoralBg, PracticeCoralFg, Icons.Rounded.Flag)
                                    "PARTICIPATION_ONLY" -> Triple(SoftLavenderBg, SoftLavenderFg, Icons.Rounded.RocketLaunch)
                                    else -> Triple(UnknownAmberBg, UnknownAmberFg, Icons.Rounded.HelpOutline)
                                }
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
                                            Text(t.skill, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                            EditorialBadge(
                                                text = ProgressConstants.trendLabel(t.trendStatus),
                                                backgroundColor = bg,
                                                contentColor = fg,
                                                leadingIcon = icon
                                            )
                                        }
                                        if (t.evidenceSummary.isNotBlank()) {
                                            Text(t.evidenceSummary, style = MaterialTheme.typography.bodySmall)
                                        }
                                        if (t.rubricOrDifficultyNote.isNotBlank()) {
                                            Text(
                                                text = "Context: ${t.rubricOrDifficultyNote}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Strengths
                        if (report.strengths.isNotEmpty()) {
                            item { SectionHeader(eyebrow = "Verified", title = "Strengths") }
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.large,
                                    color = VerifiedGreenBg.copy(alpha = 0.5f)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        report.strengths.forEach { s ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = VerifiedGreenFg, modifier = Modifier.size(18.dp))
                                                Text(s, style = MaterialTheme.typography.bodyMedium)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Practice Priorities
                        if (priorities.isNotEmpty()) {
                            item { SectionHeader(eyebrow = "Next Objectives", title = "Practice Priorities") }
                            items(priorities.size) { index ->
                                val p = priorities[index]
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.large,
                                    color = PracticeCoralBg.copy(alpha = 0.6f)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Icon(Icons.Rounded.Lightbulb, contentDescription = null, tint = PracticeCoralFg, modifier = Modifier.size(18.dp))
                                            Text(p.skill, style = MaterialTheme.typography.titleSmall, color = PracticeCoralFg)
                                        }
                                        Text(p.nextObjective, style = MaterialTheme.typography.bodyMedium)
                                        if (p.reason.isNotBlank()) {
                                            Text(p.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }

                        // Recommended Activities
                        if (activities.isNotEmpty()) {
                            item { SectionHeader(eyebrow = "Low Screen-Time", title = "Recommended Activities") }
                            items(activities.size) { index ->
                                val a = activities[index]
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.large,
                                    color = BilingualBlueBg.copy(alpha = 0.45f)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(a.title, style = MaterialTheme.typography.titleSmall, color = BilingualBlueFg)
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (a.focusSkill.isNotBlank()) {
                                                EditorialBadge(a.focusSkill, MaterialTheme.colorScheme.surfaceContainerLowest, BilingualBlueFg)
                                            }
                                            if (a.duration.isNotBlank()) {
                                                EditorialBadge(a.duration, MaterialTheme.colorScheme.surfaceContainerLowest, MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            if (a.languageMode.isNotBlank()) {
                                                EditorialBadge(a.languageMode, MaterialTheme.colorScheme.surfaceContainerLowest, MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        if (a.parentTip.isNotBlank()) {
                                            Text("Parent tip: ${a.parentTip}", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }

                        // Evidence Quality Audit
                        item {
                            SectionHeader(eyebrow = "Transparency", title = "Evidence Quality")
                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.medium,
                                color = SoftLavenderBg.copy(alpha = 0.6f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Rating: ${quality.overallRating} · Rubrics: ${quality.comparableRubricCount} · Teacher notes: ${if (quality.teacherObservationsAuthorized) "Authorised" else "Not included"}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = SoftLavenderFg
                                    )
                                    if (quality.rubricOrDifficultyChanges.isNotBlank()) {
                                        Text("Rubric/difficulty changes: ${quality.rubricOrDifficultyChanges}", style = MaterialTheme.typography.bodySmall)
                                    }
                                    quality.insufficientOrContradictoryNotes.forEach { note ->
                                        Text("• $note", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(24.dp))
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
                                        clipboard.setPrimaryClip(ClipData.newPlainText("Meeba Progress Report JSON", canonicalJson))
                                        val msg = context.getString(R.string.json_copied)
                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                    },
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("copy_progress_json_button"),
                                    shape = RoundedCornerShape(100.dp)
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.copy_json))
                                }
                                OutlinedButton(
                                    onClick = { shareProgressJson(context, learnerName, canonicalJson) },
                                    modifier = Modifier.weight(1f).height(48.dp),
                                    shape = RoundedCornerShape(100.dp)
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

private fun shareProgressJson(context: Context, learnerName: String, json: String) {
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "application/json"
        putExtra(Intent.EXTRA_SUBJECT, "Meeba Speak Progress Report — $learnerName")
        putExtra(Intent.EXTRA_TEXT, json)
    }
    context.startActivity(Intent.createChooser(shareIntent, "Share progress report JSON"))
}
