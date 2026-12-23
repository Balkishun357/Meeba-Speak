package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ApprovedCurriculumCatalog
import com.example.data.AudioFeaturesInput
import com.example.data.DailyMission
import com.example.data.EvidenceEntry
import com.example.data.LearnerProfile
import com.example.data.MeebaConstants
import com.example.data.MeebaMissionConstants
import com.example.data.SpeechEvaluation
import com.example.data.SpeechEvaluationConstants
import com.example.data.SpeechEvaluationRequest
import com.example.ui.components.EditorialBadge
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
import com.example.viewmodel.EvalRunState
import com.example.viewmodel.UiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpeechEvaluationScreen(
    learnersState: UiState<List<LearnerProfile>>,
    selectedLearnerId: String?,
    evidenceState: UiState<List<EvidenceEntry>>,
    evaluationsState: UiState<List<SpeechEvaluation>>,
    evalRunState: EvalRunState,
    prefillMission: DailyMission?,
    onSelectLearner: (String) -> Unit,
    onAddLearner: () -> Unit,
    onClearPrefill: () -> Unit,
    onEvaluate: (LearnerProfile, SpeechEvaluationRequest) -> Unit,
    onOpenEvaluation: (SpeechEvaluation) -> Unit
) {
    val learners = (learnersState as? UiState.Success)?.data ?: emptyList()
    val activeLearner = learners.firstOrNull { it.id == selectedLearnerId } ?: learners.firstOrNull()
    val evidenceList = (evidenceState as? UiState.Success)?.data ?: emptyList()

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                SectionHeader(
                    eyebrow = "Evidence-Only Rubric",
                    title = "Speech Evaluation"
                )
            }

            if (learners.isEmpty() && learnersState is UiState.Success) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.tertiaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Text("Add a learner first", style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = "Then evaluate a transcript fairly against their age rubric — without penalising accents or short speech.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = onAddLearner,
                                shape = RoundedCornerShape(100.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text(stringResource(R.string.add_learner))
                            }
                        }
                    }
                }
            } else if (activeLearner != null) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(learners, key = { it.id }) { learner ->
                            FilterChip(
                                selected = learner.id == activeLearner.id,
                                onClick = {
                                    onClearPrefill()
                                    onSelectLearner(learner.id)
                                },
                                label = { Text(learner.displayName) },
                                shape = RoundedCornerShape(100.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }
                }

                item {
                    EvaluationBuilderCard(
                        learner = activeLearner,
                        recentEvidence = evidenceList,
                        prefillMission = prefillMission?.takeIf { it.learnerId == activeLearner.id },
                        evalRunState = evalRunState,
                        onClearPrefill = onClearPrefill,
                        onEvaluate = { req -> onEvaluate(activeLearner, req) }
                    )
                }

                item {
                    SectionHeader(
                        eyebrow = "Saved for ${activeLearner.displayName}",
                        title = "Evaluation History"
                    )
                }

                when (evaluationsState) {
                    is UiState.Loading -> item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    is UiState.Error -> item {
                        InlineErrorBanner(message = evaluationsState.message)
                    }
                    is UiState.Success -> {
                        val evals = evaluationsState.data
                        if (evals.isEmpty()) {
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.large,
                                    color = MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Text(
                                        text = "No speech evaluations yet. Paste a transcript above — missing audio features stay honestly marked as insufficient evidence.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(18.dp)
                                    )
                                }
                            }
                        } else {
                            items(evals, key = { it.id }) { ev ->
                                SavedEvaluationCard(
                                    evaluation = ev,
                                    onOpen = { onOpenEvaluation(ev) }
                                )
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
private fun EvaluationBuilderCard(
    learner: LearnerProfile,
    recentEvidence: List<EvidenceEntry>,
    prefillMission: DailyMission?,
    evalRunState: EvalRunState,
    onClearPrefill: () -> Unit,
    onEvaluate: (SpeechEvaluationRequest) -> Unit
) {
    val bandRubrics = remember(learner.ageBand) {
        ApprovedCurriculumCatalog.activitiesForAgeBand(learner.ageBand)
    }

    var rubricId by remember(learner.id, prefillMission?.id) {
        mutableStateOf(prefillMission?.rubricId ?: bandRubrics.firstOrNull()?.rubricId.orEmpty())
    }
    var targetSkill by remember(learner.id, prefillMission?.id) {
        mutableStateOf(prefillMission?.targetSkill ?: MeebaMissionConstants.TARGET_SKILLS.first())
    }
    var language by remember(learner.id, prefillMission?.id) {
        mutableStateOf(prefillMission?.language ?: learner.preferredLanguage)
    }
    var instructions by remember(learner.id, prefillMission?.id) {
        mutableStateOf(prefillMission?.instructions.orEmpty())
    }
    var transcript by remember(learner.id, prefillMission?.id) { mutableStateOf("") }

    var includeAudioFeatures by remember { mutableStateOf(false) }
    var durationSecText by remember { mutableStateOf("") }
    var wordCountText by remember { mutableStateOf("") }
    var pauseCountText by remember { mutableStateOf("") }
    var avgPauseMsText by remember { mutableStateOf("") }
    var clarityNote by remember { mutableStateOf(SpeechEvaluationConstants.AUDIO_CLARITY_NOTES.first()) }

    val previousEvidenceSummary = remember(recentEvidence) {
        recentEvidence.take(3).joinToString(" | ") { "${it.title}: ${it.observedFact.take(120)}" }
    }

    val isRunning = evalRunState is EvalRunState.Running

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (prefillMission != null) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = VerifiedGreenBg.copy(alpha = 0.7f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Linked mission: ${prefillMission.title}",
                            style = MaterialTheme.typography.labelMedium,
                            color = VerifiedGreenFg,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Clear",
                            style = MaterialTheme.typography.labelSmall,
                            color = VerifiedGreenFg,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onClearPrefill)
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Rubric selector (age-band aligned)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Rubric (Ages ${learner.ageBand})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    bandRubrics.forEach { act ->
                        FilterChip(
                            selected = rubricId == act.rubricId,
                            onClick = { rubricId = act.rubricId },
                            label = { Text("${act.rubricId} · ${act.levelCode}") },
                            shape = RoundedCornerShape(100.dp)
                        )
                    }
                }
            }

            // Target skill
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Target skill", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MeebaMissionConstants.TARGET_SKILLS.forEach { skill ->
                        FilterChip(
                            selected = targetSkill == skill,
                            onClick = { targetSkill = skill },
                            label = { Text(skill) },
                            shape = RoundedCornerShape(100.dp)
                        )
                    }
                }
            }

            // Language
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Language", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MeebaConstants.PREFERRED_LANGUAGES.forEach { lang ->
                        FilterChip(
                            selected = language == lang,
                            onClick = { language = lang },
                            label = { Text(lang) },
                            shape = RoundedCornerShape(100.dp)
                        )
                    }
                }
            }

            OutlinedTextField(
                value = instructions,
                onValueChange = { instructions = it.take(1500) },
                label = { Text("Activity instructions") },
                placeholder = { Text("e.g., Tell a 3-step story about your favorite game") },
                minLines = 2,
                maxLines = 3,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("eval_instructions_input")
            )

            OutlinedTextField(
                value = transcript,
                onValueChange = { transcript = it.take(3000) },
                label = { Text("Transcript (leave blank to flag missing)") },
                placeholder = { Text("Paste the child's spoken words here (Hindi-English mix welcome)") },
                minLines = 3,
                maxLines = 6,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("eval_transcript_input")
            )

            // Optional Extracted Audio Features toggle
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Extracted audio features", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (includeAudioFeatures) "Optional real metrics supplied" else "Unavailable — clarity & pauses stay un-scored",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = includeAudioFeatures,
                            onCheckedChange = { includeAudioFeatures = it },
                            modifier = Modifier.testTag("eval_audio_switch")
                        )
                    }

                    if (includeAudioFeatures) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = durationSecText,
                                onValueChange = { durationSecText = it.filter(Char::isDigit).take(4) },
                                label = { Text("Sec") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = wordCountText,
                                onValueChange = { wordCountText = it.filter(Char::isDigit).take(4) },
                                label = { Text("Words") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = pauseCountText,
                                onValueChange = { pauseCountText = it.filter(Char::isDigit).take(3) },
                                label = { Text("Pauses") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = avgPauseMsText,
                            onValueChange = { avgPauseMsText = it.filter(Char::isDigit).take(5) },
                            label = { Text("Avg pause (ms, optional)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            SpeechEvaluationConstants.AUDIO_CLARITY_NOTES.forEach { note ->
                                FilterChip(
                                    selected = clarityNote == note,
                                    onClick = { clarityNote = note },
                                    label = { Text(note) },
                                    shape = RoundedCornerShape(100.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (evalRunState is EvalRunState.Failed) {
                InlineErrorBanner(message = evalRunState.message)
            }

            if (evalRunState is EvalRunState.Running) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = evalRunState.statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            Button(
                onClick = {
                    val audio = AudioFeaturesInput(
                        available = includeAudioFeatures,
                        durationSeconds = durationSecText.toIntOrNull(),
                        wordCount = wordCountText.toIntOrNull(),
                        pauseCount = pauseCountText.toIntOrNull(),
                        avgPauseMs = avgPauseMsText.toIntOrNull(),
                        clarityNote = clarityNote
                    )
                    val safeRubric = rubricId.ifBlank { bandRubrics.firstOrNull()?.rubricId ?: "RUB-SB-01" }
                    onEvaluate(
                        SpeechEvaluationRequest(
                            ageBand = learner.ageBand,
                            targetSkill = targetSkill,
                            language = language,
                            activityInstructions = instructions.trim(),
                            transcript = transcript.trim(),
                            audioFeatures = audio,
                            rubricId = safeRubric,
                            rubricCriteria = SpeechEvaluationConstants.rubricCriteriaFor(safeRubric, learner.ageBand),
                            previousEvidenceSummary = previousEvidenceSummary,
                            missionId = prefillMission?.id
                        )
                    )
                },
                enabled = !isRunning,
                shape = RoundedCornerShape(100.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("run_speech_evaluation_button")
            ) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isRunning) "Evaluating…" else stringResource(R.string.run_evaluation),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}

@Composable
private fun SavedEvaluationCard(
    evaluation: SpeechEvaluation,
    onOpen: () -> Unit
) {
    val q = remember(evaluation.id) { evaluation.parsedQuality() }
    val scoredCount = remember(evaluation.id) { evaluation.parsedScores().count { it.status == "SCORED" } }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onOpen)
            .testTag("evaluation_card_${evaluation.id}"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "${evaluation.targetSkill} · ${formatTimestamp(evaluation.createdAt)}",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EditorialBadge(
                        text = evaluation.rubricId,
                        backgroundColor = BilingualBlueBg,
                        contentColor = BilingualBlueFg,
                        leadingIcon = Icons.Rounded.Flag
                    )
                    EditorialBadge(
                        text = "$scoredCount/8 scored",
                        backgroundColor = if (q.evidenceSufficiency == "SUFFICIENT") VerifiedGreenBg else UnknownAmberBg,
                        contentColor = if (q.evidenceSufficiency == "SUFFICIENT") VerifiedGreenFg else UnknownAmberFg
                    )
                    if (evaluation.guardrailPassed) {
                        EditorialBadge(
                            text = "Safe",
                            backgroundColor = PracticeCoralBg,
                            contentColor = PracticeCoralFg,
                            leadingIcon = Icons.Rounded.Verified
                        )
                    }
                }
                Text(
                    text = evaluation.transcriptPreview.ifBlank { "No transcript supplied — marked insufficient evidence." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                contentDescription = "Open evaluation",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
