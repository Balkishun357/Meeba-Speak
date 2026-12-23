package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.FeedbackAcademyStage
import com.example.data.SpeakingEvaluationStatus
import com.example.data.SpeakingFeedbackLanguageHelper
import com.example.data.SpeechEvaluationConstants
import com.example.data.StructuredSpeakingFeedback
import com.example.ui.theme.BilingualBlueBg
import com.example.ui.theme.BilingualBlueFg
import com.example.ui.theme.UnknownAmberBg
import com.example.ui.theme.UnknownAmberFg
import com.example.ui.theme.VerifiedGreenBg
import com.example.ui.theme.VerifiedGreenFg

/**
 * Rich, age-adaptive Speaking Feedback screen rendering all 7 required sections:
 * 1. Completion status + academy stage + activity title
 * 2. Encouraging headline + personalised positive observation
 * 3. What you did well (1–3 grounded strengths)
 * 4. One thing to improve (area + age-appropriate explanation)
 * 5. Example of how to improve (grounded in child's topic & language)
 * 6. Try this next + closing encouragement
 * 7. Evidence note (+ rubric details for 11–18 only when sufficient evidence exists)
 * + Continue Practising button (never a bare "Done" screen).
 */
@Composable
fun SpeakingFeedbackContent(
    feedback: StructuredSpeakingFeedback,
    onContinuePractising: () -> Unit,
    onBackHome: () -> Unit
) {
    val labels = SpeakingFeedbackLanguageHelper.labelsFor(feedback.languageUsed)
    val isYounger = feedback.academyStage == FeedbackAcademyStage.LITTLE_SPEAKERS ||
        feedback.academyStage == FeedbackAcademyStage.YOUNG_SPEAKERS
    val isLittle = feedback.academyStage == FeedbackAcademyStage.LITTLE_SPEAKERS

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("speaking_feedback_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Completion status + Academy badge + Activity title + Cloud save honesty badge
        Card(
            colors = CardDefaults.cardColors(containerColor = VerifiedGreenBg),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("feedback_section_header")
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = VerifiedGreenFg.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(100.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = VerifiedGreenFg,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = feedback.completionStatus,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = VerifiedGreenFg
                            )
                        }
                    }
                    Surface(
                        color = BilingualBlueBg,
                        shape = RoundedCornerShape(100.dp)
                    ) {
                        Text(
                            text = "${feedback.academyStage.academyName} • ${feedback.academyStage.displayRange}",
                            style = MaterialTheme.typography.labelSmall,
                            color = BilingualBlueFg,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                if (!feedback.savedToCloud) {
                    Surface(
                        color = UnknownAmberBg,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("feedback_not_saved_badge")
                    ) {
                        Text(
                            text = labels.notSavedCloudBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = UnknownAmberFg,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                // 2. Encouraging headline + positive feedback grounded in actual transcript
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (isYounger) {
                        Image(
                            painter = painterResource(R.drawable.img_story_star_mission_1797668702194),
                            contentDescription = "Speaking star celebration",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(if (isLittle) 72.dp else 62.dp)
                                .clip(RoundedCornerShape(16.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(VerifiedGreenFg.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = VerifiedGreenFg,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = feedback.activityTitle,
                            style = MaterialTheme.typography.labelLarge,
                            color = VerifiedGreenFg.copy(alpha = 0.85f)
                        )
                        Text(
                            text = feedback.positiveFeedback,
                            style = if (isLittle) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = VerifiedGreenFg
                        )
                    }
                }
            }
        }

        // 3. What you did well (1–3 grounded strengths)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("feedback_section_strengths")
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Star, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = labels.strengthsTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                feedback.strengths.forEach { strength ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = VerifiedGreenFg,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp)
                        )
                        Text(
                            text = strength,
                            style = if (isLittle) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        // 4. One thing to improve (area + age-appropriate explanation)
        if (feedback.improvementArea.isNotBlank() || feedback.improvementExplanation.isNotBlank()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("feedback_section_improvement")
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Lightbulb, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                        Text(
                            text = labels.improvementTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    if (feedback.improvementArea.isNotBlank()) {
                        Text(
                            text = feedback.improvementArea,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    if (feedback.improvementExplanation.isNotBlank()) {
                        Text(
                            text = feedback.improvementExplanation,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.9f)
                        )
                    }
                }
            }
        }

        // 5. Example of how to improve
        if (feedback.exampleBetterResponse.isNotBlank()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = BilingualBlueBg.copy(alpha = 0.65f)),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("feedback_section_example")
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.FormatQuote, contentDescription = null, tint = BilingualBlueFg)
                        Text(
                            text = labels.exampleTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = BilingualBlueFg
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "“${feedback.exampleBetterResponse}”",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
        }

        // 6. Try this next + warm encouragement
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("feedback_section_next_practice")
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = labels.nextPracticeTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = feedback.nextPractice,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                if (feedback.encouragement.isNotBlank()) {
                    Text(
                        text = feedback.encouragement,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 7. Evidence summary + optional rubric details (11–18 ONLY when sufficient evidence exists)
        if (feedback.academyStage.showNumericRubric &&
            feedback.evaluationStatus == SpeakingEvaluationStatus.EVALUATED &&
            feedback.relevantCriteria.any { it.status == "SCORED" && it.score != null }
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("feedback_section_rubric")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = labels.rubricTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    feedback.relevantCriteria.filter { it.status == "SCORED" && it.score != null }.forEach { item ->
                        val bandLabel = SpeechEvaluationConstants.SCORE_LABELS[item.score] ?: "Growing"
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.criterionLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Surface(
                                    color = BilingualBlueBg,
                                    shape = RoundedCornerShape(100.dp)
                                ) {
                                    Text(
                                        text = "$bandLabel (${item.score}/4)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = BilingualBlueFg,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            if (item.rationale.isNotBlank()) {
                                Text(
                                    text = item.rationale,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Evidence honesty footnote
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = labels.evidenceTitle,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (feedback.evidenceSummary.isNotBlank()) {
                        Text(
                            text = feedback.evidenceSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (feedback.audioObservationNote.isNotBlank()) {
                        Text(
                            text = feedback.audioObservationNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Actions: Continue Practising + Back to Home (never a bare "Done" button)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onContinuePractising,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .testTag("feedback_continue_practising_button")
            ) {
                Icon(Icons.Rounded.Mic, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(labels.continueButton)
            }
            OutlinedButton(
                onClick = onBackHome,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("feedback_back_home_button")
            ) {
                Text(labels.backHomeButton)
            }
        }
    }
}

/**
 * Honest insufficient-evidence screen explaining why feedback wasn't scored
 * and inviting the child to try again.
 */
@Composable
fun InsufficientEvidenceFeedbackCard(
    feedback: StructuredSpeakingFeedback,
    onTryAgain: () -> Unit,
    onBackHome: () -> Unit
) {
    val labels = SpeakingFeedbackLanguageHelper.labelsFor(feedback.languageUsed)
    Card(
        colors = CardDefaults.cardColors(containerColor = UnknownAmberBg),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("feedback_insufficient_evidence_card")
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Hearing,
                    contentDescription = null,
                    tint = UnknownAmberFg,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = feedback.completionStatus.ifBlank { labels.insufficientTitle },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = UnknownAmberFg
                )
            }
            Text(
                text = feedback.evidenceSummary,
                style = MaterialTheme.typography.bodyLarge,
                color = UnknownAmberFg
            )
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = feedback.nextPractice,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(14.dp)
                )
            }
            if (feedback.encouragement.isNotBlank()) {
                Text(
                    text = feedback.encouragement,
                    style = MaterialTheme.typography.bodySmall,
                    color = UnknownAmberFg
                )
            }
            Spacer(Modifier.height(2.dp))
            Button(
                onClick = onTryAgain,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("insufficient_try_again_button")
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(labels.tryAgainButton)
            }
            OutlinedButton(
                onClick = onBackHome,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(labels.backHomeButton)
            }
        }
    }
}

/**
 * Honest error card for transcription_failed or evaluation_failed.
 * Never displays "Done" or claims feedback completed when a step failed.
 */
@Composable
fun StudioFailureNoticeCard(
    title: String,
    message: String,
    retryLabel: String,
    onRetry: () -> Unit,
    testTag: String
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            OutlinedButton(
                onClick = onRetry,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("${testTag}_retry_button")
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(retryLabel)
            }
        }
    }
}
