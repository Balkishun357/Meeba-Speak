package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Diversity3
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.audio.RoleTtsSpeaker
import com.example.data.ChildMissionPlan
import com.example.data.CurriculumStageConfig
import com.example.data.LearnerProfile
import com.example.data.PracticeEvidenceTier
import com.example.data.TrilingualPromptSet
import com.example.ui.designsystem.MeebaAgeTheme
import com.example.ui.designsystem.MeebaTypography

private enum class MissionLangMode(val chipLabel: String, val ttsLanguage: String) {
    ENGLISH("English", "English"),
    HINDI("हिंदी", "Hindi"),
    HINGLISH("Hinglish", "Hinglish")
}

private fun TrilingualPromptSet.forMode(mode: MissionLangMode): String = when (mode) {
    MissionLangMode.ENGLISH -> english
    MissionLangMode.HINDI -> hindi
    MissionLangMode.HINGLISH -> hinglish.ifBlank { english }
}

/**
 * Interactive Daily Mission Delivery Player.
 * Step progression:
 *  0: Welcome & Mission Title + Objective + Why it matters
 *  1: Instructions (English / हिंदी / Hinglish), Picture Prompt, Listening Passage, 3-tier practice flow
 *  2: Calm Preparation Checklist + Guiding Questions + Home Practice Idea
 *  3: Speak Now -> launches Speaking Studio (or Speaking Coach)
 * No missed-day penalties, easy pause / continue-later / retry.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChildMissionPlayerScreen(
    learner: LearnerProfile,
    plan: ChildMissionPlan,
    onBack: () -> Unit,
    onOpenSpeakingStudio: (ChildMissionPlan) -> Unit,
    onOpenSpeakingCoach: (ChildMissionPlan) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val ttsSpeaker = remember(context) { RoleTtsSpeaker(context) }

    DisposableEffect(lifecycleOwner, ttsSpeaker) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                ttsSpeaker.stop()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            ttsSpeaker.shutdown()
        }
    }

    BackHandler {
        ttsSpeaker.stop()
        onBack()
    }

    var step by remember(plan.id) { mutableIntStateOf(0) }
    var langMode by remember(plan.id) {
        mutableStateOf(
            when {
                plan.instructionsHinglish.isNotBlank() &&
                    learner.preferredLanguage.contains("Hinglish", ignoreCase = true) -> MissionLangMode.HINGLISH
                learner.preferredLanguage.contains("Hindi", ignoreCase = true) -> MissionLangMode.HINDI
                else -> MissionLangMode.ENGLISH
            }
        )
    }
    var selectedEvidenceTier by remember(plan.id) { mutableStateOf(plan.evidenceTier) }
    val showHindi = langMode == MissionLangMode.HINDI

    LaunchedEffect(step) {
        ttsSpeaker.stop()
    }

    val isEarly = plan.stage == CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS
    val isTeen = plan.stage == CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS ||
        plan.stage == CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS
    val stageSpec = MeebaAgeTheme.rememberSpec(plan.stage)
    val totalSteps = 4
    val progress = (step + 1).toFloat() / totalSteps.toFloat()
    val effectivePlan = remember(plan, selectedEvidenceTier) {
        plan.copy(evidenceTier = selectedEvidenceTier)
    }

    Scaffold(
        containerColor = stageSpec.screenBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = plan.academy,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Step ${step + 1} of $totalSteps • ${plan.estimatedMinutes} min",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            ttsSpeaker.stop()
                            onBack()
                        },
                        modifier = Modifier.testTag("mission_player_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Pause and go back"
                        )
                    }
                },
                actions = {
                    if (plan.instructionsHindi.isNotBlank()) {
                        FilledTonalButton(
                            onClick = {
                                langMode = if (showHindi) MissionLangMode.ENGLISH else MissionLangMode.HINDI
                            },
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .heightIn(min = 48.dp)
                                .testTag("mission_lang_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Translate,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            val toggleLabel = if (showHindi) "English" else "हिंदी"
                            Text(
                                text = toggleLabel,
                                style = MeebaTypography.supporting(plan.stage, toggleLabel)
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
                    .padding(horizontal = 20.dp)
            ) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Spacer(Modifier.height(16.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    AnimatedContent(targetState = step, label = "mission_step") { currentStep ->
                        when (currentStep) {
                            0 -> MissionIntroStep(plan, isEarly, isTeen, showHindi)
                            1 -> MissionInstructionsStep(
                                plan = plan,
                                isEarly = isEarly,
                                langMode = langMode,
                                onSelectLangMode = { langMode = it },
                                onSpeakText = { text, language -> ttsSpeaker.speak(text, language) }
                            )
                            2 -> MissionPrepStep(plan, isEarly)
                            else -> MissionReadyStep(
                                plan = effectivePlan,
                                learnerName = learner.displayName,
                                selectedTier = selectedEvidenceTier,
                                onSelectTier = { selectedEvidenceTier = it },
                                onOpenStudio = { onOpenSpeakingStudio(effectivePlan) },
                                onOpenCoach = { onOpenSpeakingCoach(effectivePlan) }
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                // Bottom step controls (pause/continue-later always gentle)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (step > 0) {
                        OutlinedButton(
                            onClick = { step-- },
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .testTag("mission_prev_step")
                        ) {
                            Text("Back")
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                ttsSpeaker.stop()
                                onBack()
                            },
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .testTag("mission_pause_later")
                        ) {
                            Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Later")
                        }
                    }

                    if (step < totalSteps - 1) {
                        Button(
                            onClick = { step++ },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                                .testTag("mission_next_step"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Text(if (step == 2) "Ready to Speak" else "Next")
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null)
                        }
                    } else {
                        Button(
                            onClick = {
                                ttsSpeaker.stop()
                                onOpenSpeakingStudio(effectivePlan)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 54.dp)
                                .testTag("mission_launch_studio"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary
                            )
                        ) {
                            Icon(Icons.Rounded.Mic, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Open Speaking Studio")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MissionIntroStep(
    plan: ChildMissionPlan,
    isEarly: Boolean,
    isTeen: Boolean,
    showHindi: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (!isTeen) {
            Image(
                painter = painterResource(R.drawable.img_story_star_mission_1797668702194),
                contentDescription = "Today's speaking mission illustration",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isEarly) 210.dp else 175.dp)
                    .clip(RoundedCornerShape(24.dp))
            )
        }

        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "${plan.estimatedMinutes} min • ${plan.targetSkill}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        Text(
            text = if (showHindi && plan.titleHindi.isNotBlank()) plan.titleHindi else plan.title,
            style = if (isEarly) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Your Goal Today",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = plan.objective,
                    style = MaterialTheme.typography.bodyLarge
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Why It Matters",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = plan.whyItMatters,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MissionInstructionsStep(
    plan: ChildMissionPlan,
    isEarly: Boolean,
    langMode: MissionLangMode,
    onSelectLangMode: (MissionLangMode) -> Unit,
    onSpeakText: (String, String) -> Unit
) {
    val activeInstruction = when (langMode) {
        MissionLangMode.ENGLISH -> plan.instructions
        MissionLangMode.HINDI -> plan.instructionsHindi.ifBlank { plan.instructions }
        MissionLangMode.HINGLISH -> plan.instructionsHinglish.ifBlank { plan.instructions }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = if (isEarly) "How We Play" else "Your Speaking Prompt",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        if (plan.instructionsHinglish.isNotBlank()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MissionLangMode.entries.forEach { mode ->
                    val tag = when (mode) {
                        MissionLangMode.ENGLISH -> "mission_lang_chip_english"
                        MissionLangMode.HINDI -> "mission_lang_chip_hindi"
                        MissionLangMode.HINGLISH -> "mission_lang_chip_hinglish"
                    }
                    FilterChip(
                        selected = langMode == mode,
                        onClick = { onSelectLangMode(mode) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag(tag),
                        label = {
                            Text(
                                text = mode.chipLabel,
                                style = MeebaTypography.supporting(plan.stage, mode.chipLabel)
                            )
                        }
                    )
                }
            }
        }

        plan.pictureResId?.let { pictureRes ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mission_picture_prompt")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Image(
                        painter = painterResource(pictureRes),
                        contentDescription = "Picture to describe for speaking practice",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (isEarly) 200.dp else 180.dp)
                            .clip(RoundedCornerShape(16.dp))
                    )
                    Text(
                        text = if (isEarly) "Look at this picture and tell what you see!" else "Describe what is happening in this picture step by step.",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        plan.listeningPassage?.let { passage ->
            val passageText = passage.forMode(langMode)
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mission_listening_passage")
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Listen Carefully",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = passageText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    FilledTonalButton(
                        onClick = { onSpeakText(passageText, langMode.ttsLanguage) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("mission_hear_passage_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Hear Passage")
                    }
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
            shape = RoundedCornerShape(22.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = activeInstruction,
                    style = if (isEarly) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge
                )
                if (plan.instructionsHindi.isNotBlank() && langMode == MissionLangMode.HINDI) {
                    Text(
                        text = plan.instructions,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        val modelPrompt = plan.listenAndRepeatModel
        if (modelPrompt != null || plan.guidedPrompts.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "3-Step Speaking Path",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )

                    if (modelPrompt != null) {
                        val modelText = modelPrompt.forMode(langMode)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "1. ${PracticeEvidenceTier.IMITATION.childLabel} (${PracticeEvidenceTier.IMITATION.childLabelHindi})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = "“$modelText”",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            FilledTonalButton(
                                onClick = { onSpeakText(modelText, langMode.ttsLanguage) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("mission_hear_model_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Hear Model Line")
                            }
                        }
                    }

                    if (plan.guidedPrompts.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "2. ${PracticeEvidenceTier.GUIDED.childLabel} (${PracticeEvidenceTier.GUIDED.childLabelHindi})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            plan.guidedPrompts.forEach { cue ->
                                Text(
                                    text = "• ${cue.forMode(langMode)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Text(
                        text = "3. ${PracticeEvidenceTier.INDEPENDENT.childLabel} (${PracticeEvidenceTier.INDEPENDENT.childLabelHindi}) — say it in your own natural words!",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lightbulb,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = "Sample Answer Spark",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = "“${plan.exampleText}”",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Simple Speaking Pattern",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                plan.sampleStructure.forEachIndexed { idx, part ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(part, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun MissionPrepStep(
    plan: ChildMissionPlan,
    isEarly: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = if (isEarly) "Warm Up First" else "Quick 30-Second Prep",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Use Hindi, English, or a mix of both — take your time, natural pauses are always okay.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                plan.prepChecklist.forEach { tip ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(tip, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }

        if (plan.guidingQuestions.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Questions to Spark Ideas",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    plan.guidingQuestions.forEach { q ->
                        Text(
                            text = "• $q",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }
        }

        if (plan.parentOfflineActivity.isNotBlank()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mission_parent_offline_card")
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Diversity3,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = "Try Together at Home",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    Text(
                        text = plan.parentOfflineActivity,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MissionReadyStep(
    plan: ChildMissionPlan,
    learnerName: String,
    selectedTier: PracticeEvidenceTier,
    onSelectTier: (PracticeEvidenceTier) -> Unit,
    onOpenStudio: () -> Unit,
    onOpenCoach: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
    ) {
        Image(
            painter = painterResource(R.drawable.img_speaking_studio_mic_1797668702028),
            contentDescription = "Speaking Studio microphone",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(RoundedCornerShape(24.dp))
        )
        Text(
            text = "You've got this, $learnerName!",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Record your response in Speaking Studio to hear yourself back and get friendly encouragement.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (plan.foundationLessonId != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "How are you practising today?",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PracticeEvidenceTier.entries.forEach { tier ->
                            FilterChip(
                                selected = selectedTier == tier,
                                onClick = { onSelectTier(tier) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("mission_tier_chip_${tier.code}"),
                                label = { Text(tier.childLabel) }
                            )
                        }
                    }
                    Text(
                        text = selectedTier.educatorDefinition,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (plan.masteryPolicyNote.isNotBlank()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.4f)),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mission_mastery_policy_note")
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = plan.masteryPolicyNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Text(
                        text = "Prefer chatting one question at a time?",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = "Warm up first with our gentle Speaking Coach before recording.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(
                    onClick = onOpenCoach,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("mission_try_coach")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Warm Up with Speaking Coach")
                }
            }
        }
    }
}
