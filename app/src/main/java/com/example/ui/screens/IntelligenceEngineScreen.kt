package com.example.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.EvidenceEntry
import com.example.data.IntelligenceReport
import com.example.data.LearnerProfile
import com.example.data.MeebaCurriculum
import com.example.ui.components.EditorialBadge
import com.example.ui.components.InlineErrorBanner
import com.example.ui.components.SectionHeader
import com.example.ui.theme.UnknownAmberBg
import com.example.ui.theme.UnknownAmberFg
import com.example.ui.theme.VerifiedGreenBg
import com.example.ui.theme.VerifiedGreenFg
import com.example.viewmodel.EngineRunState
import com.example.viewmodel.UiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IntelligenceEngineScreen(
    learnersState: UiState<List<LearnerProfile>>,
    selectedLearnerId: String?,
    evidenceState: UiState<List<EvidenceEntry>>,
    reportsState: UiState<List<IntelligenceReport>>,
    engineState: EngineRunState,
    onSelectLearner: (String) -> Unit,
    onAddLearner: () -> Unit,
    onRunEngine: (LearnerProfile, List<EvidenceEntry>, IntelligenceReport?) -> Unit,
    onOpenReport: (IntelligenceReport) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(142.dp)
                        .clip(RoundedCornerShape(28.dp))
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_engine_banner_1797655560653),
                        contentDescription = "Colorful wave banner",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.42f))
                            .padding(20.dp),
                        contentAlignment = Alignment.BottomStart
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Growth Check-In",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Text(
                                text = "Kind, fact-based snapshot · Ages 4–18",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.94f)
                            )
                        }
                    }
                }
            }

            when (learnersState) {
                is UiState.Loading -> {
                    item {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                }
                is UiState.Error -> {
                    item { InlineErrorBanner(message = learnersState.message) }
                }
                is UiState.Success -> {
                    val learners = learnersState.data
                    if (learners.isEmpty()) {
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(26.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Column(
                                    modifier = Modifier.padding(22.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text("Add a learner first", style = MaterialTheme.typography.titleLarge)
                                    Text(
                                        "Create a profile to generate a cheerful, fact-based snapshot.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(onClick = onAddLearner, shape = RoundedCornerShape(100.dp)) {
                                        Text(stringResource(R.string.add_learner))
                                    }
                                }
                            }
                        }
                    } else {
                        val activeLearner = learners.firstOrNull { it.id == selectedLearnerId } ?: learners.first()
                        val evidenceList = (evidenceState as? UiState.Success)?.data ?: emptyList()
                        val latestReport = (reportsState as? UiState.Success)?.data?.firstOrNull()
                        val band = MeebaCurriculum.bandFor(activeLearner.ageBand)

                        item {
                            SectionHeader(eyebrow = "Step 1", title = "Pick a Learner")
                            Spacer(modifier = Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                learners.forEach { l ->
                                    val selected = l.id == activeLearner.id
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectLearner(l.id) },
                                        shape = RoundedCornerShape(100.dp),
                                        label = { Text("${l.displayName} · ${l.ageBand}") },
                                        leadingIcon = if (selected) {
                                            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                        } else null,
                                        modifier = Modifier.testTag("engine_select_learner_${l.id}")
                                    )
                                }
                            }
                        }

                        item {
                            SectionHeader(eyebrow = "Step 2", title = "What We Have")
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                shadowElevation = 2.dp
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    ReadinessRow(
                                        label = "Stage & Band",
                                        value = "${band.stageName} (${band.ageBand})",
                                        present = true
                                    )
                                    ReadinessRow(
                                        label = "Language",
                                        value = activeLearner.preferredLanguage,
                                        present = true
                                    )
                                    ReadinessRow(
                                        label = "Interests",
                                        value = if (activeLearner.interests.isNotEmpty()) "${activeLearner.interests.size} added" else "Unknown",
                                        present = activeLearner.interests.isNotEmpty()
                                    )
                                    ReadinessRow(
                                        label = "Baseline Note",
                                        value = if (activeLearner.baselineSummary.isNotBlank()) "Added" else "Unknown",
                                        present = activeLearner.baselineSummary.isNotBlank()
                                    )
                                    ReadinessRow(
                                        label = "Activity Notes",
                                        value = evidenceList.count { it.sourceType == "ACTIVITY_EVIDENCE" }.let { if (it > 0) "$it logged" else "Unknown" },
                                        present = evidenceList.any { it.sourceType == "ACTIVITY_EVIDENCE" }
                                    )
                                    ReadinessRow(
                                        label = "Parent Notes",
                                        value = evidenceList.count { it.sourceType == "PARENT_OBSERVATION" }.let { if (it > 0) "$it logged" else "Unknown" },
                                        present = evidenceList.any { it.sourceType == "PARENT_OBSERVATION" }
                                    )
                                    ReadinessRow(
                                        label = "Prior Snapshot",
                                        value = latestReport?.recommendedLevel ?: "First one!",
                                        present = latestReport != null
                                    )
                                }
                            }
                        }

                        item {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                EditorialBadge(
                                    text = "No Diagnosis",
                                    backgroundColor = VerifiedGreenBg,
                                    contentColor = VerifiedGreenFg,
                                    leadingIcon = Icons.Rounded.Verified
                                )
                                EditorialBadge(
                                    text = "No Labels",
                                    backgroundColor = VerifiedGreenBg,
                                    contentColor = VerifiedGreenFg,
                                    leadingIcon = Icons.Rounded.Verified
                                )
                                EditorialBadge(
                                    text = "Self-Only",
                                    backgroundColor = VerifiedGreenBg,
                                    contentColor = VerifiedGreenFg,
                                    leadingIcon = Icons.Rounded.Verified
                                )
                                EditorialBadge(
                                    text = "Validated JSON",
                                    backgroundColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }

                        item {
                            val isRunning = engineState is EngineRunState.Running
                            Button(
                                onClick = { onRunEngine(activeLearner, evidenceList, latestReport) },
                                enabled = !isRunning,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp)
                                    .testTag("run_intelligence_engine_button"),
                                shape = RoundedCornerShape(100.dp)
                            ) {
                                if (isRunning) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text("Creating snapshot…")
                                } else {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.run_engine), style = MaterialTheme.typography.titleSmall)
                                }
                            }
                        }

                        when (engineState) {
                            is EngineRunState.Running -> {
                                item {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(20.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text(
                                                text = engineState.statusMessage,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                            LinearProgressIndicator(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(100.dp))
                                            )
                                        }
                                    }
                                }
                            }
                            is EngineRunState.Failed -> {
                                item {
                                    InlineErrorBanner(
                                        message = engineState.message,
                                        onRetry = { onRunEngine(activeLearner, evidenceList, latestReport) }
                                    )
                                }
                            }
                            is EngineRunState.Completed -> {
                                item {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(22.dp),
                                        color = VerifiedGreenBg
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text(
                                                text = "Snapshot ready!",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = VerifiedGreenFg
                                            )
                                            Text(
                                                text = "${engineState.report.recommendedLevel} · ${engineState.report.learnerStage}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = VerifiedGreenFg
                                            )
                                            Button(
                                                onClick = { onOpenReport(engineState.report) },
                                                shape = RoundedCornerShape(100.dp)
                                            ) {
                                                Text("View Snapshot")
                                            }
                                        }
                                    }
                                }
                            }
                            EngineRunState.Idle -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadinessRow(
    label: String,
    value: String,
    present: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = if (present) Icons.Outlined.CheckCircle else Icons.Outlined.HelpOutline,
            contentDescription = null,
            tint = if (present) VerifiedGreenFg else UnknownAmberFg,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        EditorialBadge(
            text = value,
            backgroundColor = if (present) VerifiedGreenBg else UnknownAmberBg,
            contentColor = if (present) VerifiedGreenFg else UnknownAmberFg
        )
    }
}
