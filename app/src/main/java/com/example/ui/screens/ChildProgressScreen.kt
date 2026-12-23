package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ChildFeedbackMapper
import com.example.data.CoachSession
import com.example.data.CommunicationGrowthPassport
import com.example.data.CurriculumStageConfig
import com.example.data.DailyMission
import com.example.data.LearnerProfile
import com.example.data.SpeechEvaluation
import com.example.data.UnifiedProgressReport
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.ui.designsystem.MeebaAgeTheme
import com.example.ui.designsystem.MeebaDesignTokens
import com.example.ui.designsystem.MeebaIllustrationSticker
import com.example.ui.designsystem.MeebaMascotPose
import com.example.ui.designsystem.MeebaPrimaryButton
import com.example.ui.designsystem.MeebaProgressCard
import com.example.ui.designsystem.MeebaSectionHeader
import com.example.ui.designsystem.MeebaStickerBadge
import com.example.ui.designsystem.MeebaStickerKind
import com.example.ui.designsystem.MeebaTypography

/**
 * Age-adaptive visual growth dashboard preserving evidence-based honesty:
 * never invents improvement, never ranks children against one another,
 * and never treats insufficient evidence as poor performance.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChildProgressScreen(
    learner: LearnerProfile,
    missions: List<DailyMission>,
    evaluations: List<SpeechEvaluation>,
    coachSessions: List<CoachSession>,
    onStartNextMission: () -> Unit,
    unifiedReport: UnifiedProgressReport? = null,
    passport: CommunicationGrowthPassport? = null
) {
    val stage = CurriculumStageConfig.stageForBand(learner.ageBand)
    val stageSpec = MeebaAgeTheme.rememberSpec(stage)
    val isLittle = stageSpec.isLittleSpeaker
    val snapshot = remember(learner.id, missions, evaluations, coachSessions) {
        ChildFeedbackMapper.buildProgressSnapshot(learner, missions, evaluations, coachSessions)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(stageSpec.screenBackground),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(stageSpec.sectionSpacing - 2.dp)
        ) {
            // Section 1 — My Speaking Journey Header + Illustrated Journey Banner
            item(key = "progress_header") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = if (isLittle) MeebaDesignTokens.Lavender else MeebaDesignTokens.SoftBlueSoft,
                        shape = RoundedCornerShape(100.dp)
                    ) {
                        Text(
                            text = "${stage.title} • Ages ${stage.displayRange}",
                            style = MeebaTypography.supporting(stage, stage.title),
                            color = if (isLittle) MeebaDesignTokens.PlayfulPurpleDeep else MeebaDesignTokens.SoftBlueDeep,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = if (isLittle) "My Speaking Journey" else "${learner.displayName}'s Speaking Journey",
                        style = MeebaTypography.mainHeading(stage),
                        color = MeebaDesignTokens.MainText
                    )
                    Text(
                        text = if (isLittle) "Every time you speak, you grow!" else "Compared only to your own journey — never anyone else.",
                        style = MeebaTypography.body(stage),
                        color = MeebaDesignTokens.MutedText
                    )
                }
            }

            if (stageSpec.isPlayfulChildMode) {
                item(key = "progress_journey_banner") {
                    Surface(
                        shape = RoundedCornerShape(stageSpec.heroCornerRadius),
                        color = Color.Transparent,
                        border = BorderStroke(1.5.dp, stageSpec.cardBorder),
                        shadowElevation = 3.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(MeebaDesignTokens.SunshineYellowSoft, MeebaDesignTokens.SoftWhite)
                                    )
                                )
                                .padding(10.dp)
                        ) {
                            Image(
                                painter = painterResource(
                                    MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.CELEBRATING)
                                ),
                                contentDescription = "Meeba mascot along a speaking journey path",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (isLittle) 180.dp else 156.dp)
                                    .clip(RoundedCornerShape(stageSpec.heroCornerRadius - 6.dp))
                            )
                        }
                    }
                }
            }

            // Activity snapshot tiles
            item(key = "progress_stats") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MeebaProgressCard(
                        value = "${snapshot.completedMissions}",
                        label = "Missions",
                        sticker = MeebaStickerKind.STAGE,
                        stageSpec = stageSpec,
                        modifier = Modifier.weight(1f)
                    )
                    MeebaProgressCard(
                        value = "${snapshot.completedRecordings}",
                        label = "Recordings",
                        sticker = MeebaStickerKind.MICROPHONE,
                        stageSpec = stageSpec,
                        modifier = Modifier.weight(1f)
                    )
                    MeebaProgressCard(
                        value = "${snapshot.weeklyActiveDays}/7",
                        label = "Days active",
                        sticker = MeebaStickerKind.STAR,
                        stageSpec = stageSpec,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Evidence Honesty Card (crucial distinction: insufficient evidence != poor performance)
            item(key = "progress_honesty") {
                val needsMoreEvidence = snapshot.insufficientEvidenceCount > 0 || snapshot.completedRecordings < 2
                Surface(
                    color = if (needsMoreEvidence) MeebaDesignTokens.SoftBlueSoft else MeebaDesignTokens.MintSoft,
                    shape = RoundedCornerShape(stageSpec.cardCornerRadius),
                    border = BorderStroke(
                        1.dp,
                        if (needsMoreEvidence) MeebaDesignTokens.SoftBlue else MeebaDesignTokens.MeebaTeal.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(stageSpec.cardPadding),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = if (needsMoreEvidence) MeebaDesignTokens.SoftBlueDeep else MeebaDesignTokens.MintDeep,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (isLittle) "How We Celebrate Growth" else "Honest Baseline Check",
                                style = MeebaTypography.supporting(stage).copy(fontWeight = FontWeight.Bold),
                                color = MeebaDesignTokens.MainText
                            )
                            Text(
                                text = snapshot.baselineHonestyNote,
                                style = MeebaTypography.supporting(stage),
                                color = MeebaDesignTokens.MainText
                            )
                            if (snapshot.insufficientEvidenceCount > 0) {
                                Text(
                                    text = "${snapshot.insufficientEvidenceCount} clip(s) were short or quiet — that simply means we need more speech to see your growth, never a low mark.",
                                    style = MeebaTypography.supporting(stage),
                                    color = MeebaDesignTokens.MutedText
                                )
                            }
                        }
                    }
                }
            }

            // Detailed Role Transfer (kept right after Baseline Check for Young Speakers+)
            if (unifiedReport != null && !isLittle) {
                item(key = "progress_role_transfer") {
                    Surface(
                        color = stageSpec.cardBackground,
                        shape = RoundedCornerShape(stageSpec.cardCornerRadius),
                        border = BorderStroke(1.dp, stageSpec.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("progress_role_transfer_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(stageSpec.cardPadding),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Role Transfer & Level",
                                style = MeebaTypography.cardHeading(stage).copy(
                                    fontSize = MeebaTypography.body(stage).fontSize * 1.02f
                                ),
                                color = MeebaDesignTokens.MainText
                            )
                            Text(
                                text = "${unifiedReport.curriculumStatus.progressNote} • ${unifiedReport.overallTransferStatus.label}",
                                style = MeebaTypography.supporting(stage).copy(fontWeight = FontWeight.Bold),
                                color = stageSpec.accentPrimary
                            )
                            Text(
                                text = unifiedReport.overallTransferStatus.description,
                                style = MeebaTypography.supporting(stage),
                                color = MeebaDesignTokens.MutedText
                            )
                            unifiedReport.evidenceCountsByContext.forEach { (ctx, count) ->
                                Surface(
                                    color = MeebaDesignTokens.SurfaceMuted.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(ctx.label, style = MeebaTypography.supporting(stage), color = MeebaDesignTokens.MainText)
                                        Surface(
                                            color = if (count > 0) MeebaDesignTokens.MintSoft else MeebaDesignTokens.SoftWhite,
                                            shape = RoundedCornerShape(100.dp)
                                        ) {
                                            Text(
                                                text = "$count",
                                                style = MeebaTypography.supporting(stage).copy(fontWeight = FontWeight.Bold),
                                                color = if (count > 0) MeebaDesignTokens.MintDeep else stageSpec.accentHighlight,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            if (unifiedReport.curriculumStatus.evidenceShortfall != null) {
                                Text(
                                    text = unifiedReport.curriculumStatus.evidenceShortfall,
                                    style = MeebaTypography.supporting(stage),
                                    color = MeebaDesignTokens.WarmCoralDeep
                                )
                            }
                        }
                    }
                }
            }

            // Weekly visual progress bar
            item(key = "progress_weekly_bar") {
                Surface(
                    color = stageSpec.cardBackground,
                    shape = RoundedCornerShape(stageSpec.cardCornerRadius),
                    border = BorderStroke(1.dp, stageSpec.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(stageSpec.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Weekly Participation",
                                style = MeebaTypography.cardHeading(stage).copy(
                                    fontSize = MeebaTypography.body(stage).fontSize * 1.02f
                                ),
                                color = MeebaDesignTokens.MainText
                            )
                            Text(
                                text = "${snapshot.weeklyActiveDays} of 7 days",
                                style = MeebaTypography.supporting(stage).copy(fontWeight = FontWeight.Bold),
                                color = stageSpec.accentPrimary
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (snapshot.weeklyActiveDays / 7f).coerceIn(0f, 1f) },
                            color = stageSpec.accentPrimary,
                            trackColor = MeebaDesignTokens.SurfaceMuted,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(100.dp))
                        )
                    }
                }
            }

            // Section 2 — Skills I Practised
            item(key = "progress_skills") {
                Surface(
                    color = stageSpec.cardBackground,
                    shape = RoundedCornerShape(stageSpec.cardCornerRadius),
                    border = BorderStroke(1.dp, stageSpec.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(stageSpec.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MeebaSectionHeader(
                            title = if (isLittle) "My Speaking Skills" else "Skills I Practised",
                            stageSpec = stageSpec
                        )
                        if (snapshot.skillsPractised.isEmpty()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                MeebaStickerBadge(
                                    kind = MeebaStickerKind.SPARK,
                                    size = 44.dp,
                                    circular = true
                                )
                                Text(
                                    text = "Complete your first speaking mission to light up your skills here.",
                                    style = MeebaTypography.supporting(stage),
                                    color = MeebaDesignTokens.MutedText
                                )
                            }
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                snapshot.skillsPractised.forEach { skill ->
                                    AssistChip(
                                        onClick = {},
                                        label = {
                                            Text(
                                                text = skill,
                                                style = MeebaTypography.supporting(stage, skill)
                                            )
                                        },
                                        colors = AssistChipDefaults.assistChipColors(
                                            containerColor = MeebaDesignTokens.MintSoft,
                                            labelColor = MeebaDesignTokens.MintDeep
                                        ),
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = MeebaDesignTokens.MintDeep,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (passport != null && !isLittle) {
                item(key = "progress_passport") {
                    Surface(
                        color = stageSpec.cardBackground,
                        shape = RoundedCornerShape(stageSpec.cardCornerRadius),
                        border = BorderStroke(1.dp, stageSpec.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("progress_growth_passport_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(stageSpec.cardPadding),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Communication Growth Passport",
                                style = MeebaTypography.cardHeading(stage).copy(
                                    fontSize = MeebaTypography.body(stage).fontSize * 1.02f
                                ),
                                color = MeebaDesignTokens.MainText
                            )
                            Text(
                                text = "${passport.currentLevel.code} • ${passport.currentLevel.title} • Ladder: ${passport.currentLadderStep.label}",
                                style = MeebaTypography.supporting(stage).copy(fontWeight = FontWeight.Bold),
                                color = stageSpec.accentHighlight
                            )
                            Text(
                                text = "A. Practice: ${passport.missionsCompleted} mission(s) • ${passport.roleSessionsCompleted} role session(s)",
                                style = MeebaTypography.supporting(stage)
                            )
                            Text(
                                text = "B. Speaking: ${passport.verifiedStudioAssessments} verified Studio assessment(s)",
                                style = MeebaTypography.supporting(stage)
                            )
                            Text(
                                text = "C. Storytelling: ${passport.storiesExploredIds.size} story(s) explored • ${passport.storytellingSessionsCount} retell/story session(s)",
                                style = MeebaTypography.supporting(stage)
                            )
                            Text(
                                text = "D. Real-World: ${passport.parentObservationsCount} parent note(s) • ${passport.classroomChallengesConfirmed} classroom confirmation(s)",
                                style = MeebaTypography.supporting(stage)
                            )
                            Text(
                                text = "E. Transfer: ${passport.transferReport.overallStatus.label}",
                                style = MeebaTypography.supporting(stage).copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = passport.honestyDisclaimer,
                                style = MeebaTypography.supporting(stage),
                                color = MeebaDesignTokens.MutedText
                            )
                        }
                    }
                }
            }

            // Strengths & Gentle Focus
            if (snapshot.strengthsHighlights.isNotEmpty() || snapshot.practiceFocus.isNotEmpty()) {
                item(key = "progress_strengths") {
                    Surface(
                        color = stageSpec.cardBackground,
                        shape = RoundedCornerShape(stageSpec.cardCornerRadius),
                        border = BorderStroke(1.dp, stageSpec.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(stageSpec.cardPadding),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (snapshot.strengthsHighlights.isNotEmpty()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    MeebaStickerBadge(kind = MeebaStickerKind.CELEBRATION, size = 36.dp, circular = true)
                                    Text(
                                        text = "What's Going Well",
                                        style = MeebaTypography.cardHeading(stage).copy(
                                            fontSize = MeebaTypography.body(stage).fontSize * 1.02f
                                        ),
                                        color = MeebaDesignTokens.MainText
                                    )
                                }
                                snapshot.strengthsHighlights.forEach { highlight ->
                                    Text("• $highlight", style = MeebaTypography.supporting(stage), color = MeebaDesignTokens.MainText)
                                }
                            }
                            if (snapshot.practiceFocus.isNotEmpty()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "Next Gentle Focus",
                                    style = MeebaTypography.supporting(stage).copy(fontWeight = FontWeight.Bold),
                                    color = MeebaDesignTokens.WarmCoralDeep
                                )
                                snapshot.practiceFocus.forEach { tip ->
                                    Text("• $tip", style = MeebaTypography.supporting(stage), color = MeebaDesignTokens.MainText)
                                }
                            }
                        }
                    }
                }
            }

            // Section 5 — My Next Speaking Goal
            item(key = "progress_next_goal") {
                Surface(
                    color = if (stageSpec.isPlayfulChildMode) MeebaDesignTokens.Lavender else MeebaDesignTokens.MeebaTealSoft,
                    shape = RoundedCornerShape(stageSpec.heroCornerRadius),
                    border = BorderStroke(1.5.dp, stageSpec.cardBorder),
                    shadowElevation = if (stageSpec.isPlayfulChildMode) 3.dp else 0.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(stageSpec.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (stageSpec.isPlayfulChildMode) {
                                MeebaIllustrationSticker(
                                    drawableRes = MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.THINKING),
                                    contentDescription = "Next speaking goal",
                                    size = if (isLittle) 56.dp else 48.dp,
                                    circular = true
                                )
                            } else {
                                MeebaStickerBadge(kind = MeebaStickerKind.STAGE, size = 44.dp, circular = true)
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (isLittle) "My Next Speaking Game" else "My Next Speaking Goal",
                                    style = MeebaTypography.supporting(stage).copy(fontWeight = FontWeight.Bold),
                                    color = stageSpec.accentHighlight
                                )
                                Text(
                                    text = snapshot.nextRecommendedTitle,
                                    style = MeebaTypography.cardHeading(stage, snapshot.nextRecommendedTitle),
                                    color = MeebaDesignTokens.MainText
                                )
                            }
                        }
                        MeebaPrimaryButton(
                            text = if (isLittle) "Start Speaking" else "Start Next Practice",
                            stageSpec = stageSpec,
                            onClick = onStartNextMission,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("progress_start_next")
                        )
                    }
                }
            }

            item(key = "progress_bottom_spacer") { Spacer(Modifier.height(20.dp)) }
        }
    }
}
