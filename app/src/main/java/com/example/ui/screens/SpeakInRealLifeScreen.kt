package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ClassroomChallengeEngine
import com.example.data.CoachSession
import com.example.data.CurriculumStageConfig
import com.example.data.EvidenceEntry
import com.example.data.LearnerProfile
import com.example.data.SpeakingLadderStep
import com.example.ui.designsystem.MeebaAgeTheme
import com.example.ui.theme.BilingualBlueBg
import com.example.ui.theme.BilingualBlueFg
import com.example.ui.theme.VerifiedGreenBg
import com.example.ui.theme.VerifiedGreenFg

/**
 * "Speak in Real Life" & "Tomorrow's Classroom Mission" screen (Phase 7C).
 *
 * Guarantees:
 * - Shows progressive 6-step speaking ladder (never forces public speaking before readiness).
 * - Requires zero photos, personal info, or recordings of classmates.
 * - Offline challenges are NEVER marked completed until a parent/teacher confirms.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeakInRealLifeScreen(
    learner: LearnerProfile,
    topic: String,
    coachSessions: List<CoachSession>,
    evidenceEntries: List<EvidenceEntry>,
    isSaving: Boolean = false,
    onBack: () -> Unit,
    onConfirmOfflineChallenge: (contextLabel: String, note: String) -> Unit
) {
    BackHandler(onBack = onBack)

    val currentStep = remember(coachSessions, evidenceEntries) {
        ClassroomChallengeEngine.currentLadderStep(coachSessions, evidenceEntries)
    }
    val mission = remember(learner.ageBand, topic, currentStep, evidenceEntries) {
        ClassroomChallengeEngine.buildTomorrowMission(
            learner = learner,
            topic = topic,
            recommendedStep = SpeakingLadderStep.entries
                .firstOrNull { it.order >= currentStep.order }
                ?: SpeakingLadderStep.TRUSTED_FAMILY,
            evidenceEntries = evidenceEntries
        )
    }

    var selectedContext by remember { mutableStateOf("Home") }
    var observationNote by remember { mutableStateOf("") }

    val stageSpec = MeebaAgeTheme.rememberSpec(CurriculumStageConfig.stageForBand(learner.ageBand))

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Speak in Real Life",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Optional classroom & family challenges",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("real_life_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = stageSpec.screenBackground)
            )
        },
        containerColor = stageSpec.screenBackground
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
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Image(
                        painter = painterResource(R.drawable.img_story_classroom_talk_1797675527154),
                        contentDescription = "Students sharing a poster together in class",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(175.dp)
                            .clip(RoundedCornerShape(22.dp))
                    )
                }

                // Tomorrow's Classroom Mission card
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tomorrow_classroom_mission_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = mission.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "Topic: ${mission.topic}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = mission.ageAppropriateNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            mission.talkingPoints.forEachIndexed { idx, pt ->
                                Text(
                                    text = "${idx + 1}. $pt",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            if (mission.confirmedCompleted) {
                                Surface(color = VerifiedGreenBg, shape = RoundedCornerShape(12.dp)) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = VerifiedGreenFg, modifier = Modifier.size(18.dp))
                                        Text(
                                            text = mission.confirmationSource ?: "Confirmed",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = VerifiedGreenFg,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = "Not yet confirmed — stays pending until a parent or teacher logs completion.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Privacy rules card
                item {
                    Surface(
                        color = BilingualBlueBg.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("classroom_privacy_checklist")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Shield, contentDescription = null, tint = BilingualBlueFg, modifier = Modifier.size(18.dp))
                                Text("Privacy-Safe Rules", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = BilingualBlueFg)
                            }
                            mission.privacyChecklist.forEach { rule ->
                                Text("• $rule", style = MaterialTheme.typography.bodySmall, color = BilingualBlueFg)
                            }
                        }
                    }
                }

                // 6-step progressive speaking ladder
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Progressive Speaking Ladder",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            SpeakingLadderStep.entries.forEach { step ->
                                val reached = step.order <= currentStep.order
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (reached) VerifiedGreenBg else MaterialTheme.colorScheme.surfaceVariant
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (reached) {
                                            Icon(Icons.Rounded.CheckCircle, contentDescription = "Reached", tint = VerifiedGreenFg, modifier = Modifier.size(18.dp))
                                        } else {
                                            Text("${step.order}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${step.label} • ${step.labelHindi}",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = step.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Parent/Teacher honest confirmation form
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("confirm_offline_challenge_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Parent / Teacher Confirmation",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Did ${learner.displayName} share this offline? Add a brief observation without names or photos of other kids.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("Home", "Classroom", "Presentation").forEach { ctx ->
                                    FilterChip(
                                        selected = selectedContext == ctx,
                                        onClick = { selectedContext = ctx },
                                        label = { Text(ctx) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = observationNote,
                                onValueChange = { observationNote = it.take(260) },
                                label = { Text("Brief real-world observation") },
                                placeholder = { Text("e.g., Explained 2 steps clearly to a cousin at dinner.") },
                                minLines = 2,
                                maxLines = 3,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("offline_observation_input")
                            )
                            Button(
                                onClick = {
                                    if (observationNote.trim().length >= 5) {
                                        onConfirmOfflineChallenge(selectedContext, observationNote.trim())
                                        observationNote = ""
                                    }
                                },
                                enabled = !isSaving && observationNote.trim().length >= 5,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .testTag("confirm_offline_challenge_button")
                            ) {
                                Text(if (isSaving) "Saving…" else "Save Verified Observation")
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}
