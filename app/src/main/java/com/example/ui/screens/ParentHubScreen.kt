package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.CurriculumStageConfig
import com.example.data.LearnerProfile
import com.example.data.UnifiedProgressReport
import com.example.diagnostics.MeebaErrorDiagnostic

/**
 * Separate, authenticated Parent Supervision Hub.
 * Re-homes all 14 existing management, manual evaluation, progress intelligence,
 * curriculum guide, and safeguarding screens cleanly away from the Child Experience.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ParentHubScreen(
    userDisplayName: String?,
    learners: List<LearnerProfile>,
    activeLearner: LearnerProfile?,
    onBackToChildView: () -> Unit,
    onOpenLearners: () -> Unit,
    onOpenMissionDesigner: () -> Unit,
    onOpenManualEvaluation: () -> Unit,
    onOpenIntelligenceEngine: () -> Unit,
    onOpenProgressReports: () -> Unit,
    onOpenCurriculumGuide: () -> Unit,
    onOpenSafetyGuard: () -> Unit,
    onSignOut: () -> Unit,
    unifiedReport: UnifiedProgressReport? = null,
    weeklyPlan7: com.example.data.Phase7WeeklyPlan? = null,
    storiesExploredCount: Int = 0,
    classroomChallengesConfirmed: Int = 0,
    latestDiagnostic: MeebaErrorDiagnostic? = null
) {
    BackHandler(onBack = onBackToChildView)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Parent Hub",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = userDisplayName?.takeIf { it.isNotBlank() }?.let { "Guardian: $it" }
                                ?: "Supervision, reports & safety",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBackToChildView,
                        modifier = Modifier.testTag("parent_hub_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to Child View"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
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
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Button(
                        onClick = onBackToChildView,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("back_to_child_view_button")
                    ) {
                        Icon(Icons.Rounded.ChildCare, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Return to Child Experience")
                    }
                }

                if (latestDiagnostic != null && latestDiagnostic.parentActionRequired) {
                    item {
                        Card(
                            onClick = onOpenSafetyGuard,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("parent_action_diagnostic_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Parent Action Needed (${latestDiagnostic.category.name})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    text = latestDiagnostic.parentMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    text = "Tap to view details in Child Safety Guard • Ref ${latestDiagnostic.correlationId}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                }

                // Transparent compatibility notice when active learner uses a legacy band
                val compatNote = activeLearner?.let { CurriculumStageConfig.legacyCompatibilityNote(it.ageBand) }
                if (compatNote != null) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = compatNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }
                }

                // Phase 6E: Privacy-safe Multi-Role Weekly Learning Overview (NO raw child transcripts)
                if (unifiedReport != null && activeLearner != null) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("parent_multi_role_overview_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "${activeLearner.displayName}'s Weekly Learning Snapshot",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = unifiedReport.curriculumStatus.progressNote,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "This week: ${unifiedReport.weeklyActiveSessionsCount} session(s) • " +
                                        "Roles practised: ${unifiedReport.rolesPractised.joinToString(", ") { it.shortBadge }.ifBlank { "None yet" }}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "Role Transfer: ${unifiedReport.overallTransferStatus.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Focus goal: ${unifiedReport.persistentImprovementGoal}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Family participation: ${unifiedReport.weeklyPlan.recommendedFamilyParticipation}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (weeklyPlan7 != null) {
                                    Text(
                                        text = "Stories explored: $storiesExploredCount • Offline challenges confirmed: $classroomChallengesConfirmed",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "Home tip: ${weeklyPlan7.homeSupportTips.first()}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = weeklyPlan7.noBacklogNote,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    text = "No raw child conversation transcripts are shown here.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "Supervision & Learning Tools",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }

                item {
                    ParentToolRow(
                        title = "Learners & Profiles",
                        subtitle = "${learners.size} child profile(s), interests, bilingual notes & observations",
                        icon = Icons.Rounded.Groups,
                        tag = "parent_open_learners",
                        onClick = onOpenLearners
                    )
                }
                item {
                    ParentToolRow(
                        title = "Daily Mission Designer",
                        subtitle = "Create custom missions that appear on your child's Home screen",
                        icon = Icons.Rounded.RocketLaunch,
                        tag = "parent_open_missions",
                        onClick = onOpenMissionDesigner
                    )
                }
                item {
                    ParentToolRow(
                        title = "Manual Speech Evaluation",
                        subtitle = "Paste a transcript or observation for full 8-dimension rubric evaluation",
                        icon = Icons.Rounded.GraphicEq,
                        tag = "parent_open_eval",
                        onClick = onOpenManualEvaluation
                    )
                }
                item {
                    ParentToolRow(
                        title = "Growth Check-In (AI Snapshots)",
                        subtitle = "Baseline evidence analysis and non-diagnostic skill snapshots",
                        icon = Icons.Rounded.AutoAwesome,
                        tag = "parent_open_engine",
                        onClick = onOpenIntelligenceEngine
                    )
                }
                item {
                    ParentToolRow(
                        title = "Progress Intelligence Reports",
                        subtitle = "Compare verified history over time with rubric comparability notes",
                        icon = Icons.Rounded.TrendingUp,
                        tag = "parent_open_progress",
                        onClick = onOpenProgressReports
                    )
                }
                item {
                    ParentToolRow(
                        title = "Growth Guide & Curriculum",
                        subtitle = "Approved age bands, bilingual strategies & offline home tips",
                        icon = Icons.Rounded.MenuBook,
                        tag = "parent_open_guide",
                        onClick = onOpenCurriculumGuide
                    )
                }

                item {
                    Text(
                        text = "Safety, Privacy & Account",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                item {
                    ParentToolRow(
                        title = "Child Safety Guard & Consent",
                        subtitle = "Opt-in AI consent, cache-only audio policy, logs, export & deletion (Google re-auth required)",
                        icon = Icons.Rounded.Shield,
                        tag = "parent_open_safety",
                        onClick = onOpenSafetyGuard
                    )
                }
                item {
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("parent_sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Sign Out")
                    }
                }
                item {
                    Text(
                        text = "Cloud audio archival (Firebase Storage) is not yet configured; practice recordings remain strictly on this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}

@Composable
private fun ParentToolRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tag: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
