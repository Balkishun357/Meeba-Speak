package com.example.ui.designsystem

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Reusable Meeba Speak Child UI components aligned to MeebaAgeVisualSpec.
 * All interactive elements keep >= 48dp touch targets and clear contentDescriptions.
 */

@Composable
fun MeebaMascotHeader(
    learnerName: String,
    stageSpec: MeebaAgeVisualSpec,
    ageRangeLabel: String,
    onOpenParentHub: () -> Unit,
    modifier: Modifier = Modifier,
    greetingOverride: String? = null,
    subtitleHook: String? = null
) {
    val greeting = greetingOverride ?: when {
        stageSpec.isMatureMode -> "Welcome back, $learnerName"
        else -> "Hi, $learnerName!"
    }
    val headerBrush = if (stageSpec.isPlayfulChildMode) {
        Brush.horizontalGradient(
            listOf(
                if (stageSpec.isLittleSpeaker) MeebaDesignTokens.Lavender else MeebaDesignTokens.SoftBlueSoft,
                MeebaDesignTokens.SoftWhite
            )
        )
    } else {
        Brush.horizontalGradient(listOf(stageSpec.cardBackground, stageSpec.cardBackground))
    }

    Surface(
        shape = RoundedCornerShape(stageSpec.cardCornerRadius),
        color = Color.Transparent,
        border = BorderStroke(if (stageSpec.isPlayfulChildMode) 1.5.dp else 1.dp, stageSpec.cardBorder),
        shadowElevation = if (stageSpec.isPlayfulChildMode) 3.dp else 0.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerBrush)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = when {
                    stageSpec.isLittleSpeaker -> MeebaDesignTokens.Lavender
                    stageSpec.isYoungSpeaker -> MeebaDesignTokens.SoftBlueSoft
                    else -> MeebaDesignTokens.MeebaTealSoft
                },
                border = BorderStroke(
                    width = if (stageSpec.isPlayfulChildMode) 3.dp else 1.5.dp,
                    color = MeebaDesignTokens.SoftWhite
                ),
                shadowElevation = if (stageSpec.isPlayfulChildMode) 4.dp else 0.dp,
                modifier = Modifier.size(stageSpec.avatarSize)
            ) {
                Image(
                    painter = painterResource(stageSpec.mascotDrawableRes),
                    contentDescription = "$learnerName Meeba mascot avatar",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.clip(CircleShape)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = greeting,
                    style = MeebaTypography.mainHeading(stageSpec.stage, greeting),
                    color = MeebaDesignTokens.MainText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(
                    color = if (stageSpec.isLittleSpeaker) MeebaDesignTokens.SoftWhite.copy(alpha = 0.9f)
                    else if (stageSpec.isYoungSpeaker) MeebaDesignTokens.SoftWhite.copy(alpha = 0.9f)
                    else MeebaDesignTokens.SurfaceMuted,
                    shape = RoundedCornerShape(100.dp)
                ) {
                    Text(
                        text = "${stageSpec.displayTitle} • Ages $ageRangeLabel",
                        style = MeebaTypography.supporting(stageSpec.stage, stageSpec.displayTitle),
                        color = if (stageSpec.isLittleSpeaker) MeebaDesignTokens.PlayfulPurpleDeep
                        else if (stageSpec.isYoungSpeaker) MeebaDesignTokens.SoftBlueDeep
                        else MeebaDesignTokens.MutedText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                if (!subtitleHook.isNullOrBlank()) {
                    Text(
                        text = subtitleHook,
                        style = MeebaTypography.supporting(stageSpec.stage, subtitleHook).copy(fontWeight = FontWeight.SemiBold),
                        color = MeebaDesignTokens.MutedText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Surface(
                onClick = onOpenParentHub,
                shape = CircleShape,
                color = MeebaDesignTokens.SoftWhite,
                border = BorderStroke(1.5.dp, stageSpec.cardBorder),
                shadowElevation = if (stageSpec.isPlayfulChildMode) 3.dp else 0.dp,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("open_parent_hub_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = "Open Parent Hub",
                        tint = stageSpec.accentHighlight,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun MeebaPrimaryButton(
    text: String,
    stageSpec: MeebaAgeVisualSpec,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = Icons.Rounded.PlayArrow,
    containerColor: Color = stageSpec.accentPrimary,
    contentColor: Color = MeebaDesignTokens.SoftWhite,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(if (stageSpec.isPlayfulChildMode) 100.dp else 16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = MeebaDesignTokens.DisabledSurface,
            disabledContentColor = MeebaDesignTokens.DisabledText
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        modifier = modifier.heightIn(min = stageSpec.buttonHeight)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                modifier = Modifier.size(if (stageSpec.isLittleSpeaker) 24.dp else 20.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MeebaTypography.button(stageSpec.stage, text),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun MeebaSectionHeader(
    title: String,
    stageSpec: MeebaAgeVisualSpec,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MeebaTypography.cardHeading(stageSpec.stage, title),
                color = MeebaDesignTokens.MainText
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MeebaTypography.supporting(stageSpec.stage, subtitle),
                    color = MeebaDesignTokens.MutedText
                )
            }
        }
        if (actionLabel != null && onActionClick != null) {
            TextButton(
                onClick = onActionClick,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = actionLabel,
                    style = MeebaTypography.supporting(stageSpec.stage, actionLabel),
                    color = stageSpec.accentHighlight,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun MeebaMissionHeroCard(
    badgeLabel: String,
    title: String,
    instruction: String,
    targetSkill: String,
    estimatedMinutes: Int,
    ctaLabel: String,
    stageSpec: MeebaAgeVisualSpec,
    @DrawableRes heroImageRes: Int?,
    onStartMission: () -> Unit,
    onOpenMic: (() -> Unit)? = null,
    progressFraction: Float? = null,
    modifier: Modifier = Modifier
) {
    val cardBrush = if (stageSpec.isPlayfulChildMode) {
        Brush.verticalGradient(
            listOf(
                MeebaDesignTokens.SoftWhite,
                if (stageSpec.isLittleSpeaker) MeebaDesignTokens.Lavender else MeebaDesignTokens.SoftBlueSoft
            )
        )
    } else {
        Brush.verticalGradient(listOf(MeebaDesignTokens.MatureCard, MeebaDesignTokens.MatureCard))
    }

    Surface(
        shape = RoundedCornerShape(stageSpec.heroCornerRadius),
        color = Color.Transparent,
        border = BorderStroke(if (stageSpec.isPlayfulChildMode) 1.5.dp else 1.dp, stageSpec.cardBorder),
        shadowElevation = if (stageSpec.isPlayfulChildMode) 3.dp else 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("today_mission_card")
    ) {
        Column(
            modifier = Modifier
                .background(cardBrush)
                .padding(stageSpec.cardPadding),
            verticalArrangement = Arrangement.spacedBy(if (stageSpec.isLittleSpeaker) 14.dp else 12.dp)
        ) {
            if (heroImageRes != null && stageSpec.heroImageHeight > 0.dp) {
                Image(
                    painter = painterResource(heroImageRes),
                    contentDescription = "Today's speaking mission",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(stageSpec.heroImageHeight)
                        .clip(RoundedCornerShape(stageSpec.heroCornerRadius - 8.dp))
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = stageSpec.accentHighlight,
                    shape = RoundedCornerShape(100.dp)
                ) {
                    Text(
                        text = badgeLabel,
                        style = MeebaTypography.supporting(stageSpec.stage, badgeLabel),
                        color = MeebaDesignTokens.SoftWhite,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Surface(
                    color = MeebaDesignTokens.SunshineYellowSoft,
                    shape = RoundedCornerShape(100.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MeebaDesignTokens.SunshineYellowDeep,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "$estimatedMinutes min",
                            style = MeebaTypography.supporting(stageSpec.stage),
                            color = MeebaDesignTokens.SunshineYellowDeep,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = title,
                    style = MeebaTypography.cardHeading(stageSpec.stage, title),
                    color = MeebaDesignTokens.MainText
                )
                Text(
                    text = instruction,
                    style = MeebaTypography.body(stageSpec.stage, instruction),
                    color = MeebaDesignTokens.MutedText,
                    maxLines = if (stageSpec.isLittleSpeaker) 2 else 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (targetSkill.isNotBlank() && !stageSpec.isLittleSpeaker) {
                    Surface(
                        color = MeebaDesignTokens.MeebaTealSoft,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "Skill: $targetSkill",
                            style = MeebaTypography.supporting(stageSpec.stage, targetSkill),
                            color = MeebaDesignTokens.MeebaTealDeep,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            if (progressFraction != null) {
                LinearProgressIndicator(
                    progress = { progressFraction.coerceIn(0f, 1f) },
                    color = stageSpec.accentPrimary,
                    trackColor = MeebaDesignTokens.SoftWhite,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(100.dp))
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MeebaPrimaryButton(
                    text = ctaLabel,
                    stageSpec = stageSpec,
                    onClick = onStartMission,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("start_today_mission_button")
                )
                if (onOpenMic != null && !stageSpec.isLittleSpeaker) {
                    OutlinedButton(
                        onClick = onOpenMic,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.5.dp, stageSpec.accentPrimary),
                        modifier = Modifier
                            .heightIn(min = stageSpec.buttonHeight)
                            .testTag("quick_mic_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = "Open Speaking Studio",
                            tint = stageSpec.accentPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MeebaSpeakingActionCard(
    title: String,
    subtitle: String,
    sticker: MeebaStickerKind,
    backgroundColor: Color,
    stageSpec: MeebaAgeVisualSpec,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes thumbnailRes: Int? = null
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(stageSpec.cardCornerRadius),
        color = backgroundColor,
        border = BorderStroke(1.5.dp, MeebaDesignTokens.SoftWhite),
        shadowElevation = if (stageSpec.isPlayfulChildMode) 3.dp else 1.dp,
        modifier = modifier.heightIn(min = if (stageSpec.isLittleSpeaker) 124.dp else 108.dp)
    ) {
        Column(
            modifier = Modifier.padding(if (stageSpec.isLittleSpeaker) 16.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (thumbnailRes != null && stageSpec.isPlayfulChildMode) {
                    MeebaIllustrationSticker(
                        drawableRes = thumbnailRes,
                        contentDescription = title,
                        size = if (stageSpec.isLittleSpeaker) 52.dp else 44.dp
                    )
                } else {
                    MeebaStickerBadge(
                        kind = sticker,
                        size = if (stageSpec.isLittleSpeaker) 50.dp else 42.dp
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MeebaTypography.supporting(stageSpec.stage, title).copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = if (stageSpec.isLittleSpeaker) MeebaTypography.body(stageSpec.stage).fontSize * 0.92f
                        else MeebaTypography.body(stageSpec.stage).fontSize * 0.94f
                    ),
                    color = MeebaDesignTokens.MainText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MeebaTypography.supporting(stageSpec.stage, subtitle),
                    color = MeebaDesignTokens.MutedText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun MeebaSkillCard(
    title: String,
    description: String,
    sticker: MeebaStickerKind,
    stageSpec: MeebaAgeVisualSpec,
    ctaLabel: String,
    enabled: Boolean,
    badgeLabel: String? = null,
    progressFraction: Float? = null,
    cardColor: Color = stageSpec.cardBackground,
    borderTint: Color = stageSpec.cardBorder,
    accentTint: Color = stageSpec.accentPrimary,
    @DrawableRes thumbnailRes: Int? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(stageSpec.cardCornerRadius),
        color = if (enabled) cardColor else MeebaDesignTokens.SurfaceMuted,
        border = BorderStroke(if (enabled && stageSpec.isPlayfulChildMode) 1.5.dp else 1.dp, borderTint),
        shadowElevation = if (enabled && stageSpec.isPlayfulChildMode) 3.dp else 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.78f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(stageSpec.cardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (thumbnailRes != null && stageSpec.isPlayfulChildMode) {
                MeebaIllustrationSticker(
                    drawableRes = thumbnailRes,
                    contentDescription = title,
                    size = if (stageSpec.isLittleSpeaker) 62.dp else 54.dp,
                    circular = true
                )
            } else {
                MeebaStickerBadge(
                    kind = sticker,
                    size = if (stageSpec.isLittleSpeaker) 58.dp else 50.dp,
                    enabled = enabled
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!badgeLabel.isNullOrBlank()) {
                    Surface(
                        color = if (enabled) MeebaDesignTokens.SoftWhite.copy(alpha = 0.85f) else MeebaDesignTokens.DisabledSurface,
                        shape = RoundedCornerShape(100.dp)
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MeebaTypography.supporting(stageSpec.stage, badgeLabel),
                            color = if (enabled) accentTint else MeebaDesignTokens.MutedText,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = title,
                    style = MeebaTypography.cardHeading(stageSpec.stage, title).copy(
                        fontSize = if (stageSpec.isLittleSpeaker)
                            MeebaTypography.cardHeading(stageSpec.stage).fontSize * 0.88f
                        else MeebaTypography.cardHeading(stageSpec.stage).fontSize * 0.90f
                    ),
                    color = MeebaDesignTokens.MainText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = description,
                    style = MeebaTypography.supporting(stageSpec.stage, description),
                    color = MeebaDesignTokens.MutedText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (progressFraction != null) {
                    Spacer(Modifier.height(2.dp))
                    LinearProgressIndicator(
                        progress = { progressFraction.coerceIn(0f, 1f) },
                        color = accentTint,
                        trackColor = MeebaDesignTokens.SoftWhite.copy(alpha = 0.8f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(100.dp))
                    )
                }
                if (enabled) {
                    Text(
                        text = ctaLabel,
                        style = MeebaTypography.supporting(stageSpec.stage, ctaLabel),
                        color = accentTint,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun MeebaProgressCard(
    value: String,
    label: String,
    sticker: MeebaStickerKind,
    stageSpec: MeebaAgeVisualSpec,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = stageSpec.cardBackground,
        shape = RoundedCornerShape(stageSpec.cardCornerRadius),
        border = BorderStroke(1.dp, stageSpec.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MeebaStickerBadge(
                kind = sticker,
                size = if (stageSpec.isLittleSpeaker) 44.dp else 38.dp,
                circular = true
            )
            Text(
                text = value,
                style = MeebaTypography.cardHeading(stageSpec.stage, value),
                color = MeebaDesignTokens.MainText
            )
            Text(
                text = label,
                style = MeebaTypography.supporting(stageSpec.stage, label),
                color = MeebaDesignTokens.MutedText,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun MeebaRewardBadge(
    title: String,
    subtitle: String,
    progressLabel: String,
    sticker: MeebaStickerKind,
    unlocked: Boolean,
    stageSpec: MeebaAgeVisualSpec,
    modifier: Modifier = Modifier,
    @DrawableRes stickerDrawableRes: Int? = null
) {
    val cardBrush = if (unlocked) {
        if (stageSpec.isPlayfulChildMode) {
            Brush.horizontalGradient(listOf(MeebaDesignTokens.SunshineYellowSoft, sticker.bgTop))
        } else {
            Brush.horizontalGradient(listOf(MeebaDesignTokens.MeebaTealSoft, MeebaDesignTokens.SoftWhite))
        }
    } else {
        Brush.horizontalGradient(listOf(stageSpec.cardBackground, stageSpec.cardBackground))
    }

    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(stageSpec.cardCornerRadius),
        border = BorderStroke(
            width = if (unlocked) 2.dp else 1.dp,
            color = if (unlocked) MeebaDesignTokens.SunshineYellow else stageSpec.cardBorder
        ),
        shadowElevation = if (unlocked && stageSpec.isPlayfulChildMode) 4.dp else 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (unlocked) 1f else 0.86f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(cardBrush)
                .padding(stageSpec.cardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (unlocked && stickerDrawableRes != null && stageSpec.isPlayfulChildMode) {
                MeebaIllustrationSticker(
                    drawableRes = stickerDrawableRes,
                    contentDescription = title,
                    size = if (stageSpec.isLittleSpeaker) 60.dp else 52.dp,
                    circular = true,
                    borderColor = MeebaDesignTokens.SunshineYellow
                )
            } else {
                MeebaStickerBadge(
                    kind = sticker,
                    size = if (stageSpec.isLittleSpeaker) 58.dp else 50.dp,
                    circular = true,
                    enabled = unlocked,
                    contentDescription = title
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = MeebaTypography.cardHeading(stageSpec.stage, title).copy(
                        fontSize = MeebaTypography.body(stageSpec.stage).fontSize * 1.02f
                    ),
                    color = MeebaDesignTokens.MainText
                )
                Text(
                    text = subtitle,
                    style = MeebaTypography.supporting(stageSpec.stage, subtitle),
                    color = MeebaDesignTokens.MutedText
                )
            }
            if (unlocked) {
                Surface(
                    color = MeebaDesignTokens.MintSoft,
                    shape = RoundedCornerShape(100.dp),
                    border = BorderStroke(1.dp, MeebaDesignTokens.SoftWhite)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Unlocked",
                        tint = MeebaDesignTokens.MintDeep,
                        modifier = Modifier
                            .padding(6.dp)
                            .size(22.dp)
                    )
                }
            } else {
                Surface(
                    color = MeebaDesignTokens.SurfaceMuted,
                    shape = RoundedCornerShape(100.dp)
                ) {
                    Text(
                        text = progressLabel,
                        style = MeebaTypography.supporting(stageSpec.stage, progressLabel),
                        color = MeebaDesignTokens.MutedText,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}
