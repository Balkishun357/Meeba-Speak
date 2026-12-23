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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.DailyMission
import com.example.data.DailyMissionRequest
import com.example.data.LearnerProfile
import com.example.data.MeebaConstants
import com.example.data.MeebaCurriculum
import com.example.data.MeebaMissionConstants
import com.example.ui.components.EditorialBadge
import com.example.ui.components.InlineErrorBanner
import com.example.ui.components.SectionHeader
import com.example.ui.theme.BilingualBlueBg
import com.example.ui.theme.BilingualBlueFg
import com.example.ui.theme.PracticeCoralBg
import com.example.ui.theme.PracticeCoralFg
import com.example.ui.theme.SoftLavenderBg
import com.example.ui.theme.SoftLavenderFg
import com.example.ui.theme.VerifiedGreenBg
import com.example.ui.theme.VerifiedGreenFg
import com.example.viewmodel.MissionGenState
import com.example.viewmodel.UiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DailyMissionScreen(
    learnersState: UiState<List<LearnerProfile>>,
    selectedLearnerId: String?,
    missionsState: UiState<List<DailyMission>>,
    missionGenState: MissionGenState,
    onSelectLearner: (String) -> Unit,
    onAddLearner: () -> Unit,
    onDesignMission: (LearnerProfile, DailyMissionRequest) -> Unit,
    onToggleCompleted: (DailyMission) -> Unit,
    onOpenMission: (DailyMission) -> Unit
) {
    val learners = (learnersState as? UiState.Success)?.data ?: emptyList()
    val activeLearner = learners.firstOrNull { it.id == selectedLearnerId } ?: learners.firstOrNull()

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
                    eyebrow = "Approved Curriculum",
                    title = "Daily Missions"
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
                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RocketLaunch,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Text(
                                text = "Add a learner first",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = "Then create short, playful speaking missions matched to their age and interests.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = onAddLearner,
                                shape = RoundedCornerShape(100.dp),
                                modifier = Modifier.height(48.dp).testTag("missions_add_learner_button")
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
                            val selected = learner.id == activeLearner.id
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectLearner(learner.id) },
                                label = { Text(learner.displayName) },
                                shape = RoundedCornerShape(100.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier.testTag("mission_learner_chip_${learner.id}")
                            )
                        }
                    }
                }

                item {
                    MissionBuilderCard(
                        learner = activeLearner,
                        missionGenState = missionGenState,
                        onDesign = { request -> onDesignMission(activeLearner, request) }
                    )
                }

                item {
                    SectionHeader(
                        eyebrow = "Saved for ${activeLearner.displayName}",
                        title = "Mission History"
                    )
                }

                when (missionsState) {
                    is UiState.Loading -> item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    is UiState.Error -> item {
                        InlineErrorBanner(message = missionsState.message)
                    }
                    is UiState.Success -> {
                        val missions = missionsState.data
                        if (missions.isEmpty()) {
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.large,
                                    color = MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Text(
                                        text = "No missions yet. Tap Design Mission to craft a screen-light speaking challenge!",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(18.dp)
                                    )
                                }
                            }
                        } else {
                            items(missions, key = { it.id }) { mission ->
                                SavedMissionCard(
                                    mission = mission,
                                    onToggleCompleted = { onToggleCompleted(mission) },
                                    onOpen = { onOpenMission(mission) }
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
private fun MissionBuilderCard(
    learner: LearnerProfile,
    missionGenState: MissionGenState,
    onDesign: (DailyMissionRequest) -> Unit
) {
    var childAge by remember(learner.id) {
        mutableIntStateOf(MeebaMissionConstants.defaultAgeForBand(learner.ageBand))
    }
    val derivedBand = MeebaMissionConstants.ageBandForAge(childAge)
    val bandInfo = MeebaCurriculum.bandFor(derivedBand)
    val levelOptions = bandInfo.levels.map { "${it.first} · ${it.second}" }

    var academy by remember(learner.id) {
        mutableStateOf(MeebaMissionConstants.LEARNING_ACADEMIES.first())
    }
    var selectedLevel by remember(learner.id, derivedBand) {
        val prefill = levelOptions.firstOrNull {
            learner.latestRecommendedLevel.isNotBlank() && it.startsWith(learner.latestRecommendedLevel)
        }
        mutableStateOf(prefill ?: levelOptions.first())
    }
    var language by remember(learner.id) {
        mutableStateOf(learner.preferredLanguage)
    }
    var targetSkill by remember(learner.id) {
        mutableStateOf(MeebaMissionConstants.TARGET_SKILLS.first())
    }
    var difficulty by remember(learner.id) {
        mutableStateOf("Balanced")
    }
    var previousPerf by remember(learner.id) {
        mutableStateOf(learner.baselineSummary.take(160))
    }
    var selectedInterests by remember(learner.id) {
        mutableStateOf(
            if (learner.interests.isNotEmpty()) learner.interests.take(4).toSet()
            else setOf("Stories")
        )
    }

    LaunchedEffect(derivedBand) {
        if (levelOptions.none { it == selectedLevel }) {
            selectedLevel = levelOptions.first()
        }
    }

    val isRunning = missionGenState is MissionGenState.Running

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
            // Age stepper + Age band pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Child age", style = MaterialTheme.typography.titleSmall)
                    EditorialBadge(
                        text = "Ages $derivedBand · ${bandInfo.stageName}",
                        backgroundColor = SoftLavenderBg,
                        contentColor = SoftLavenderFg,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = { if (childAge > 4) childAge-- },
                        enabled = childAge > 4 && !isRunning,
                        modifier = Modifier.testTag("mission_age_minus")
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Decrease age")
                    }
                    Text(
                        text = "$childAge",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    IconButton(
                        onClick = { if (childAge < 18) childAge++ },
                        enabled = childAge < 18 && !isRunning,
                        modifier = Modifier.testTag("mission_age_plus")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Increase age")
                    }
                }
            }

            // Learning Academy
            ChipGroupField(
                label = "Academy",
                options = MeebaMissionConstants.LEARNING_ACADEMIES,
                selected = academy,
                onSelect = { academy = it }
            )

            // Learning Level (aligned to age band)
            ChipGroupField(
                label = "Level",
                options = bandInfo.levels.map { it.first },
                selected = selectedLevel.substringBefore(" ·"),
                onSelect = { code ->
                    selectedLevel = levelOptions.firstOrNull { it.startsWith(code) } ?: code
                }
            )

            // Language
            ChipGroupField(
                label = "Language",
                options = MeebaConstants.PREFERRED_LANGUAGES,
                selected = language,
                onSelect = { language = it }
            )

            // Target Skill
            ChipGroupField(
                label = "Target skill",
                options = MeebaMissionConstants.TARGET_SKILLS,
                selected = targetSkill,
                onSelect = { targetSkill = it }
            )

            // Difficulty
            ChipGroupField(
                label = "Difficulty",
                options = MeebaMissionConstants.DIFFICULTIES,
                selected = difficulty,
                onSelect = { difficulty = it }
            )

            // Child Interests (multi-select)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Interests", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val pool = (learner.interests + MeebaConstants.SUGGESTED_INTERESTS).distinct().take(10)
                    pool.forEach { interest ->
                        val picked = interest in selectedInterests
                        FilterChip(
                            selected = picked,
                            onClick = {
                                selectedInterests = if (picked && selectedInterests.size > 1) {
                                    selectedInterests - interest
                                } else {
                                    selectedInterests + interest
                                }
                            },
                            label = { Text(interest) },
                            shape = RoundedCornerShape(100.dp)
                        )
                    }
                }
            }

            // Optional Previous Performance note
            OutlinedTextField(
                value = previousPerf,
                onValueChange = { previousPerf = it.take(300) },
                label = { Text("Recent win / note (optional)") },
                placeholder = { Text("e.g., Shared 2 steps calmly at dinner") },
                minLines = 1,
                maxLines = 2,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("mission_prev_perf_input")
            )

            if (missionGenState is MissionGenState.Failed) {
                InlineErrorBanner(message = missionGenState.message)
            }

            if (missionGenState is MissionGenState.Running) {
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
                            text = missionGenState.statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            Button(
                onClick = {
                    onDesign(
                        DailyMissionRequest(
                            childAge = childAge,
                            learningAcademy = academy,
                            learningLevel = selectedLevel,
                            preferredLanguage = language,
                            targetSkill = targetSkill,
                            previousPerformance = previousPerf.trim(),
                            activityDifficulty = difficulty,
                            childInterests = selectedInterests.toList()
                        )
                    )
                },
                enabled = !isRunning,
                shape = RoundedCornerShape(100.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("design_mission_button")
            ) {
                Icon(Icons.Rounded.RocketLaunch, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isRunning) "Designing…" else stringResource(R.string.design_mission),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipGroupField(
    label: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    label = { Text(option, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    shape = RoundedCornerShape(100.dp)
                )
            }
        }
    }
}

@Composable
private fun SavedMissionCard(
    mission: DailyMission,
    onToggleCompleted: () -> Unit,
    onOpen: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onOpen)
            .testTag("mission_card_${mission.id}"),
        shape = MaterialTheme.shapes.large,
        color = if (mission.completed) VerifiedGreenBg.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IconButton(
                onClick = onToggleCompleted,
                modifier = Modifier.testTag("mission_toggle_${mission.id}")
            ) {
                Icon(
                    imageVector = if (mission.completed) Icons.Rounded.CheckCircle else Icons.Outlined.CheckCircle,
                    contentDescription = if (mission.completed) "Completed" else "Mark completed",
                    tint = if (mission.completed) VerifiedGreenFg else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = mission.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EditorialBadge(
                        text = mission.rubricId,
                        backgroundColor = BilingualBlueBg,
                        contentColor = BilingualBlueFg,
                        leadingIcon = Icons.Rounded.Flag
                    )
                    EditorialBadge(
                        text = mission.duration,
                        backgroundColor = PracticeCoralBg,
                        contentColor = PracticeCoralFg,
                        leadingIcon = Icons.Outlined.Timer
                    )
                }
                Text(
                    text = mission.objective,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                contentDescription = "Open mission",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
