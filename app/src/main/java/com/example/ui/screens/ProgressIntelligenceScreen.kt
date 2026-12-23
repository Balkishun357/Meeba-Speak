package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.CoachSession
import com.example.data.DailyMission
import com.example.data.EvidenceEntry
import com.example.data.EvidenceSourceType
import com.example.data.IntelligenceReport
import com.example.data.LearnerProfile
import com.example.data.ProgressHistoryInput
import com.example.data.ProgressReport
import com.example.data.SpeechEvaluation
import com.example.ui.components.EditorialBadge
import com.example.ui.components.GuardrailStatusBanner
import com.example.ui.components.InlineErrorBanner
import com.example.ui.components.SectionHeader
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.BilingualBlueBg
import com.example.ui.theme.BilingualBlueFg
import com.example.ui.theme.PracticeCoralBg
import com.example.ui.theme.PracticeCoralFg
import com.example.ui.theme.UnknownAmberBg
import com.example.ui.theme.UnknownAmberFg
import com.example.ui.theme.VerifiedGreenBg
import com.example.ui.theme.VerifiedGreenFg
import com.example.viewmodel.ProgressRunState
import com.example.viewmodel.UiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProgressIntelligenceScreen(
    learner: LearnerProfile,
    reportsState: UiState<List<IntelligenceReport>>,
    evaluationsState: UiState<List<SpeechEvaluation>>,
    evidenceState: UiState<List<EvidenceEntry>>,
    missionsState: UiState<List<DailyMission>>,
    coachSessionsState: UiState<List<CoachSession>>,
    progressReportsState: UiState<List<ProgressReport>>,
    progressRunState: ProgressRunState,
    onBack: () -> Unit,
    onGenerateReport: (ProgressHistoryInput) -> Unit,
    onOpenProgressReport: (ProgressReport) -> Unit
) {
    BackHandler(onBack = onBack)

    val reports = (reportsState as? UiState.Success)?.data ?: emptyList()
    val evaluations = (evaluationsState as? UiState.Success)?.data ?: emptyList()
    val evidenceEntries = (evidenceState as? UiState.Success)?.data ?: emptyList()
    val missions = (missionsState as? UiState.Success)?.data ?: emptyList()
    val coachSessions = (coachSessionsState as? UiState.Success)?.data ?: emptyList()
    val completedMissionsCount = missions.count { it.completed }
    val parentObsCount = evidenceEntries.count { it.sourceType == EvidenceSourceType.PARENT_OBSERVATION.value }
    val activityEvCount = evidenceEntries.count { it.sourceType == EvidenceSourceType.ACTIVITY_EVIDENCE.value }

    var teacherAuthorized by remember { mutableStateOf(false) }
    var teacherNotes by remember { mutableStateOf("") }

    val historyInput = remember(
        learner,
        reports,
        evaluations,
        evidenceEntries,
        missions,
        coachSessions.size,
        teacherAuthorized,
        teacherNotes
    ) {
        ProgressHistoryInput(
            learner = learner,
            reports = reports,
            evaluations = evaluations,
            evidenceEntries = evidenceEntries,
            missions = missions,
            coachSessionCount = coachSessions.size,
            teacherObservationsAuthorized = teacherAuthorized,
            teacherObservationsText = teacherNotes
        )
    }

    val isRunning = progressRunState is ProgressRunState.Running

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("${learner.displayName} · Progress", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("progress_screen_back")) {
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
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.AutoGraph,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(26.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Progress Intelligence",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Own-baseline analysis for ages ${learner.ageBand} · never peers or diagnoses",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HistoryCountChip(
                                    label = "Snapshots",
                                    count = reports.size,
                                    bg = BilingualBlueBg,
                                    fg = BilingualBlueFg,
                                    modifier = Modifier.weight(1f)
                                )
                                HistoryCountChip(
                                    label = "Evaluations",
                                    count = evaluations.size,
                                    bg = VerifiedGreenBg,
                                    fg = VerifiedGreenFg,
                                    modifier = Modifier.weight(1f)
                                )
                                HistoryCountChip(
                                    label = "Activities",
                                    count = completedMissionsCount + coachSessions.size,
                                    bg = PracticeCoralBg,
                                    fg = PracticeCoralFg,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                EditorialBadge(
                                    text = "$parentObsCount parent notes",
                                    backgroundColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                EditorialBadge(
                                    text = "$activityEvCount activity notes",
                                    backgroundColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                EditorialBadge(
                                    text = if (historyInput.hasComparableEvidence) "Comparable history ready"
                                    else "Baseline stage (no trend claim)",
                                    backgroundColor = if (historyInput.hasComparableEvidence) VerifiedGreenBg else UnknownAmberBg,
                                    contentColor = if (historyInput.hasComparableEvidence) VerifiedGreenFg else UnknownAmberFg,
                                    leadingIcon = if (historyInput.hasComparableEvidence) Icons.Rounded.CheckCircle else Icons.Rounded.Info
                                )
                            }

                            if (historyInput.hasRubricOrDifficultyChange) {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = UnknownAmberBg.copy(alpha = 0.65f)
                                ) {
                                    Text(
                                        text = "Note: Multiple rubrics (${historyInput.distinctRubricIds.size}) or difficulty levels were used. The report will account for these changes carefully.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = UnknownAmberFg,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Opt-in authorised teacher observations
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text(
                                            text = "Authorised teacher observations",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = "Only included when you switch this on",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Switch(
                                    checked = teacherAuthorized,
                                    onCheckedChange = { teacherAuthorized = it },
                                    modifier = Modifier.testTag("teacher_obs_auth_switch")
                                )
                            }

                            if (teacherAuthorized) {
                                OutlinedTextField(
                                    value = teacherNotes,
                                    onValueChange = { teacherNotes = it.take(1500) },
                                    label = { Text("Authorised teacher note") },
                                    placeholder = { Text("e.g., Shared two ideas during reading circle in Hindi-English.") },
                                    minLines = 2,
                                    maxLines = 4,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("teacher_obs_input")
                                )
                            }
                        }
                    }
                }

                // Error / Running status
                if (progressRunState is ProgressRunState.Failed) {
                    item { InlineErrorBanner(message = progressRunState.message) }
                }

                item {
                    Button(
                        onClick = { onGenerateReport(historyInput) },
                        enabled = !isRunning,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("generate_progress_report_button"),
                        shape = RoundedCornerShape(100.dp)
                    ) {
                        if (isRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = (progressRunState as ProgressRunState.Running).statusMessage,
                                maxLines = 1
                            )
                        } else {
                            Icon(Icons.Rounded.AutoGraph, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Build Parent Progress Report")
                        }
                    }
                }

                item {
                    SectionHeader(eyebrow = "Saved History", title = "Progress Reports")
                }

                when (progressReportsState) {
                    is UiState.Loading -> item {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    is UiState.Error -> item {
                        InlineErrorBanner(message = progressReportsState.message)
                    }
                    is UiState.Success -> {
                        val list = progressReportsState.data
                        if (list.isEmpty()) {
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.large,
                                    color = MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text("No progress reports yet", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = "Tap Build Parent Progress Report above to turn ${learner.displayName}'s verified snapshots, evaluations, missions, and notes into an easy-to-read parent report.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            items(list, key = { it.id }) { report ->
                                val quality = report.parsedEvidenceQuality()
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MaterialTheme.shapes.large)
                                        .clickable { onOpenProgressReport(report) }
                                        .testTag("progress_report_card_${report.id}"),
                                    shape = MaterialTheme.shapes.large,
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    tonalElevation = 1.dp
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = formatTimestamp(report.createdAt),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                Text(
                                                    text = "${report.evaluationsAnalyzedCount} evals · ${report.completedActivitiesCount} activities · Evidence: ${quality.overallRating}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Icon(
                                                Icons.AutoMirrored.Rounded.ArrowForwardIos,
                                                contentDescription = "Open progress report",
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        val plain = report.parsedSummary().parentReportPlainLanguage
                                        if (plain.isNotBlank()) {
                                            Text(
                                                text = plain,
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 3
                                            )
                                        }
                                        GuardrailStatusBanner(
                                            passed = report.guardrailPassed,
                                            checksCount = report.guardrailChecks.size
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
}

@Composable
private fun HistoryCountChip(
    label: String,
    count: Int,
    bg: androidx.compose.ui.graphics.Color,
    fg: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = bg
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = fg
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = fg
            )
        }
    }
}
