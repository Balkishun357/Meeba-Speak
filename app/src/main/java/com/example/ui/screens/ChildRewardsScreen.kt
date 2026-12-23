package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ChildFeedbackMapper
import com.example.data.ChildRewardBadge
import com.example.data.CoachSession
import com.example.data.CurriculumStageConfig
import com.example.data.DailyMission
import com.example.data.LearnerProfile
import com.example.data.SpeechEvaluation
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.ui.designsystem.MeebaAgeTheme
import com.example.ui.designsystem.MeebaDesignTokens
import com.example.ui.designsystem.MeebaIllustrationSticker
import com.example.ui.designsystem.MeebaMascotPose
import com.example.ui.designsystem.MeebaRewardBadge
import com.example.ui.designsystem.MeebaSectionHeader
import com.example.ui.designsystem.MeebaStickerBadge
import com.example.ui.designsystem.MeebaStickerKind
import com.example.ui.designsystem.MeebaTypography

/**
 * Effort, participation, and persistence achievement gallery.
 * NO public leaderboards, NO peer rankings, NO shaming broken streaks.
 */
@Composable
fun ChildRewardsScreen(
    learner: LearnerProfile,
    missions: List<DailyMission>,
    evaluations: List<SpeechEvaluation>,
    coachSessions: List<CoachSession>
) {
    val stage = CurriculumStageConfig.stageForBand(learner.ageBand)
    val stageSpec = MeebaAgeTheme.rememberSpec(stage)
    val isLittle = stageSpec.isLittleSpeaker
    val rewards = remember(learner.id, missions, evaluations, coachSessions) {
        ChildFeedbackMapper.buildRewardsSummary(learner, missions, evaluations, coachSessions)
    }
    val unlockProgress = if (rewards.badges.isNotEmpty()) {
        rewards.unlockedCount.toFloat() / rewards.badges.size.toFloat()
    } else 0f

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
            item(key = "rewards_header") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = MeebaDesignTokens.SunshineYellowSoft,
                        shape = RoundedCornerShape(100.dp)
                    ) {
                        Text(
                            text = "${stage.title} • Ages ${stage.displayRange}",
                            style = MeebaTypography.supporting(stage, stage.title),
                            color = MeebaDesignTokens.SunshineYellowDeep,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = if (isLittle) "My Stickers & Stars" else "${learner.displayName}'s Milestones",
                        style = MeebaTypography.mainHeading(stage),
                        color = MeebaDesignTokens.MainText
                    )
                    Text(
                        text = "Earned through curiosity and effort — never competing with anyone else.",
                        style = MeebaTypography.body(stage),
                        color = MeebaDesignTokens.MutedText
                    )
                }
            }

            // Celebration Trophy Banner (playful stages feature a warm layered 3D clay trophy frame)
            item(key = "rewards_banner") {
                Surface(
                    shape = RoundedCornerShape(stageSpec.heroCornerRadius),
                    color = Color.Transparent,
                    border = BorderStroke(1.5.dp, if (stageSpec.isPlayfulChildMode) MeebaDesignTokens.SunshineYellow else stageSpec.cardBorder),
                    shadowElevation = if (stageSpec.isPlayfulChildMode) 4.dp else 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (stageSpec.isPlayfulChildMode) {
                                    Brush.verticalGradient(listOf(MeebaDesignTokens.SunshineYellowSoft, MeebaDesignTokens.SoftWhite))
                                } else {
                                    Brush.verticalGradient(listOf(stageSpec.cardBackground, stageSpec.cardBackground))
                                }
                            )
                            .padding(if (stageSpec.isPlayfulChildMode) 10.dp else 0.dp)
                    ) {
                        Image(
                            painter = painterResource(
                                if (stageSpec.isPlayfulChildMode) R.drawable.img_meeba_celebration_trophy_1797682536894
                                else R.drawable.img_rewards_badge_shelf_1797668701051
                            ),
                            contentDescription = "Meeba speaking milestones and trophy shelf",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (isLittle) 192.dp else 168.dp)
                                .clip(RoundedCornerShape(stageSpec.heroCornerRadius - 4.dp))
                        )
                    }
                }
            }

            if (stageSpec.isPlayfulChildMode && rewards.unlockedCount > 0) {
                item(key = "rewards_celebration") {
                    AnimatedVisibility(
                        visible = true,
                        enter = fadeIn() + scaleIn(initialScale = 0.96f)
                    ) {
                        Surface(
                            color = MeebaDesignTokens.MintSoft,
                            shape = RoundedCornerShape(stageSpec.cardCornerRadius),
                            border = BorderStroke(1.5.dp, MeebaDesignTokens.MeebaTeal.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(stageSpec.cardPadding),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                MeebaIllustrationSticker(
                                    drawableRes = MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.CELEBRATING),
                                    contentDescription = "Meeba celebrating unlocked badge",
                                    size = 56.dp,
                                    circular = true,
                                    borderColor = MeebaDesignTokens.SunshineYellow
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Sticker Unlocked!",
                                        style = MeebaTypography.supporting(stage).copy(fontWeight = FontWeight.Bold),
                                        color = MeebaDesignTokens.MintDeep
                                    )
                                    Text(
                                        text = "You collected ${rewards.unlockedCount} sticker(s) for brave speaking!",
                                        style = MeebaTypography.supporting(stage),
                                        color = MeebaDesignTokens.MainText
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Stars & Milestones Summary Card
            item(key = "rewards_summary") {
                Surface(
                    color = if (stageSpec.isPlayfulChildMode) MeebaDesignTokens.SunshineYellowSoft else stageSpec.cardBackground,
                    shape = RoundedCornerShape(stageSpec.heroCornerRadius),
                    border = BorderStroke(
                        1.5.dp,
                        if (stageSpec.isPlayfulChildMode) MeebaDesignTokens.SunshineYellow else stageSpec.cardBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(stageSpec.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            MeebaStickerBadge(
                                kind = MeebaStickerKind.TROPHY,
                                size = if (isLittle) 62.dp else 54.dp,
                                circular = true,
                                contentDescription = "Practice stars trophy"
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "${rewards.totalStars} Practice Stars",
                                    style = MeebaTypography.cardHeading(stage),
                                    color = MeebaDesignTokens.MainText
                                )
                                Text(
                                    text = "${rewards.unlockedCount} of ${rewards.badges.size} badges unlocked",
                                    style = MeebaTypography.supporting(stage).copy(fontWeight = FontWeight.Bold),
                                    color = MeebaDesignTokens.SunshineYellowDeep
                                )
                                Text(
                                    text = rewards.encouragementMessage,
                                    style = MeebaTypography.supporting(stage),
                                    color = MeebaDesignTokens.MutedText
                                )
                            }
                        }
                        LinearProgressIndicator(
                            progress = { unlockProgress.coerceIn(0f, 1f) },
                            color = if (stageSpec.isPlayfulChildMode) MeebaDesignTokens.PlayfulPurple else stageSpec.accentPrimary,
                            trackColor = MeebaDesignTokens.SoftWhite,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(100.dp))
                        )
                    }
                }
            }

            item(key = "rewards_badges_header") {
                MeebaSectionHeader(
                    title = if (isLittle) "Speaking Badges" else "Achievement Badges",
                    subtitle = "Collect stickers for brave speaking and steady practice",
                    stageSpec = stageSpec
                )
            }

            items(rewards.badges, key = { it.id }) { badge ->
                MeebaRewardBadge(
                    title = badge.title,
                    subtitle = badge.subtitle,
                    progressLabel = badge.progressLabel,
                    sticker = stickerForBadge(badge),
                    unlocked = badge.unlocked,
                    stageSpec = stageSpec,
                    stickerDrawableRes = drawableForBadge(badge, stage)
                )
            }

            item(key = "rewards_bottom_spacer") { Spacer(Modifier.height(20.dp)) }
        }
    }
}

private fun stickerForBadge(badge: ChildRewardBadge): MeebaStickerKind = when (badge.iconKey) {
    "mic" -> MeebaStickerKind.MICROPHONE
    "book" -> MeebaStickerKind.BOOK
    "repeat" -> MeebaStickerKind.STAGE
    "bilingual" -> MeebaStickerKind.BILINGUAL
    "heart" -> MeebaStickerKind.CELEBRATION
    else -> MeebaStickerKind.STAR
}

private fun drawableForBadge(
    badge: ChildRewardBadge,
    stage: CurriculumStageConfig.CurriculumStage
): Int = when (badge.iconKey) {
    "mic" -> MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.MICROPHONE_HERO)
    "book" -> R.drawable.img_meeba_skills_banner_1797682536761
    "repeat" -> MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.SPEAKING_STAGE)
    "bilingual" -> MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.CONVERSATION_ICON)
    "heart" -> MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.LISTENING)
    else -> MeebaAgeTheme.mascotFor(stage, MeebaMascotPose.CELEBRATING)
}
