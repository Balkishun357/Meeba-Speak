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
import com.example.data.SpeechEvaluation
import com.example.data.SpeechEvaluationConstants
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
fun EvaluationDetailScreen(
    learnerName: String,
    evaluation: SpeechEvaluation,
    onBack: () -> Unit,
    onDeleteEvaluation: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val canonicalJson = remember(evaluation.id) { evaluation.toCanonicalJsonString() }
    val scores = remember(evaluation.id) { evaluation.parsedScores() }
    val evidence = remember(evaluation.id) { evaluation.parsedEvidence() }
    val improvements = remember(evaluation.id) { evaluation.parsedImprovements() }
    val quality = remember(evaluation.id) { evaluation.parsedQuality() }

    if (showDeleteConfirm) {
        ConfirmDeleteDialog(
            title = "Remove this evaluation?",
            body = "Deleting this speech evaluation removes it from ${learnerName}'s evidence history.",
            confirmLabel = "Remove",
            onDismiss = { showDeleteConfirm = false },
            onConfirm = {
                showDeleteConfirm = false
                onDeleteEvaluation()
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("$learnerName · Evaluation", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("eval_detail_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { shareEvalJson(context, learnerName, canonicalJson) },
                        modifier = Modifier.testTag("share_eval_json_action")
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.share_json))
                    }
                    IconButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.testTag("delete_eval_action")
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete evaluation")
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
                    Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Summary") })
                    Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("JSON") })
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
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "AGES ${evaluation.ageBand} · ${evaluation.language.uppercase()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                    )
                                    Text(evaluation.targetSkill, style = MaterialTheme.typography.headlineMedium)
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        EditorialBadge(
                                            text = evaluation.rubricId,
                                            backgroundColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f),
                                            contentColor = MaterialTheme.colorScheme.onPrimary,
                                            leadingIcon = Icons.Rounded.Flag
                                        )
                                        EditorialBadge(
                                            text = "Audio: ${quality.audioFeaturesStatus}",
                                            backgroundColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f),
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        )
                                        EditorialBadge(
                                            text = "Evidence: ${quality.evidenceSufficiency}",
                                            backgroundColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f),
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            GuardrailStatusBanner(
                                passed = evaluation.guardrailPassed,
                                checksCount = evaluation.guardrailChecks.size
                            )
                            if (evaluation.guardrailChecks.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    evaluation.guardrailChecks.forEach { check ->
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
                            SectionHeader(eyebrow = "8 Dimensions", title = "Scores & Gaps")
                        }
                        items(scores.size) { index ->
                            val s = scores[index]
                            val isScored = s.status == "SCORED" && s.score != null
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.medium,
                                color = if (isScored) MaterialTheme.colorScheme.surfaceContainerLowest else UnknownAmberBg.copy(alpha = 0.55f),
                                tonalElevation = if (isScored) 1.dp else 0.dp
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
                                        Text(s.dimensionLabel, style = MaterialTheme.typography.titleSmall)
                                        if (isScored) {
                                            val label = SpeechEvaluationConstants.SCORE_LABELS[s.score] ?: ""
                                            EditorialBadge(
                                                text = "${s.score}/4 · $label",
                                                backgroundColor = VerifiedGreenBg,
                                                contentColor = VerifiedGreenFg
                                            )
                                        } else {
                                            EditorialBadge(
                                                text = "Insufficient evidence",
                                                backgroundColor = UnknownAmberBg,
                                                contentColor = UnknownAmberFg,
                                                leadingIcon = Icons.Rounded.HelpOutline
                                            )
                                        }
                                    }
                                    if (s.rationale.isNotBlank()) {
                                        Text(
                                            text = s.rationale,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        if (evaluation.strengths.isNotEmpty()) {
                            item {
                                SectionHeader(eyebrow = "Noticed", title = "Strengths")
                            }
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
                                        evaluation.strengths.forEach { st ->
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.Top
                                            ) {
                                                Icon(
                                                    Icons.Rounded.CheckCircle,
                                                    contentDescription = null,
                                                    tint = VerifiedGreenFg,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(st, style = MaterialTheme.typography.bodyMedium)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (improvements.isNotEmpty()) {
                            item {
                                SectionHeader(eyebrow = "Max 2 Focus Steps", title = "Next Improvements")
                            }
                            items(improvements.size) { index ->
                                val imp = improvements[index]
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.large,
                                    color = PracticeCoralBg.copy(alpha = 0.6f)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Lightbulb,
                                                contentDescription = null,
                                                tint = PracticeCoralFg,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(imp.targetSkill, style = MaterialTheme.typography.titleSmall, color = PracticeCoralFg)
                                        }
                                        Text(imp.action, style = MaterialTheme.typography.bodyMedium)
                                        if (imp.groundedIn.isNotBlank()) {
                                            Text(
                                                text = "Grounded in: ${imp.groundedIn}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (evidence.isNotEmpty()) {
                            item {
                                SectionHeader(eyebrow = "Observed Citations", title = "Evidence Log")
                            }
                            items(evidence.size) { index ->
                                val ev = evidence[index]
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.medium,
                                    color = BilingualBlueBg.copy(alpha = 0.5f)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        EditorialBadge(
                                            text = "${ev.source} · ${ev.dimension}",
                                            backgroundColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                            contentColor = BilingualBlueFg
                                        )
                                        if (ev.quoteOrFeature.isNotBlank()) {
                                            Text("\"${ev.quoteOrFeature}\"", style = MaterialTheme.typography.bodyMedium)
                                        }
                                        if (ev.note.isNotBlank()) {
                                            Text(
                                                text = ev.note,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            SectionHeader(eyebrow = "Quality Audit", title = "Evaluation Quality")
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
                                        text = "Transcript: ${quality.transcriptStatus} · Audio: ${quality.audioFeaturesStatus}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = SoftLavenderFg
                                    )
                                    if (quality.possibleTranscriptErrors.isNotBlank()) {
                                        Text("Transcript vs. speech note: ${quality.possibleTranscriptErrors}", style = MaterialTheme.typography.bodySmall)
                                    }
                                    quality.missingEvidenceNotes.forEach { note ->
                                        Text("• $note", style = MaterialTheme.typography.bodySmall)
                                    }
                                    if (quality.guardrailNotes.isNotBlank()) {
                                        Text(
                                            text = quality.guardrailNotes,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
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
                                        clipboard.setPrimaryClip(ClipData.newPlainText("Meeba Speech Eval JSON", canonicalJson))
                                        val msg = context.getString(R.string.json_copied)
                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                    },
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("copy_eval_json_button"),
                                    shape = RoundedCornerShape(100.dp)
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.copy_json))
                                }
                                OutlinedButton(
                                    onClick = { shareEvalJson(context, learnerName, canonicalJson) },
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

private fun shareEvalJson(context: Context, learnerName: String, json: String) {
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "application/json"
        putExtra(Intent.EXTRA_SUBJECT, "Meeba Speak Speech Evaluation — $learnerName")
        putExtra(Intent.EXTRA_TEXT, json)
    }
    context.startActivity(Intent.createChooser(shareIntent, "Share evaluation JSON"))
}
