package com.example.ui.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Cohesive pastel sticker emblems (no emoji) representing public speaking concepts
 * and achievement milestones across Little Speakers and Young Speakers screens.
 */
enum class MeebaStickerKind(
    val icon: ImageVector,
    val bgTop: Color,
    val bgBottom: Color,
    val tint: Color,
    val ring: Color
) {
    MICROPHONE(
        icon = Icons.Rounded.Mic,
        bgTop = Color(0xFFDDF9F5),
        bgBottom = Color(0xFFB7EEE6),
        tint = MeebaDesignTokens.MeebaTealDeep,
        ring = Color(0xFFFFFFFF)
    ),
    SPEECH_BUBBLE(
        icon = Icons.Rounded.ChatBubble,
        bgTop = Color(0xFFF6F1FF),
        bgBottom = Color(0xFFE4D8FF),
        tint = MeebaDesignTokens.PlayfulPurpleDeep,
        ring = Color(0xFFFFFFFF)
    ),
    STAR(
        icon = Icons.Rounded.Star,
        bgTop = Color(0xFFFFF8DC),
        bgBottom = Color(0xFFFFE59D),
        tint = MeebaDesignTokens.SunshineYellowDeep,
        ring = Color(0xFFFFFFFF)
    ),
    TROPHY(
        icon = Icons.Rounded.EmojiEvents,
        bgTop = Color(0xFFFFF5D4),
        bgBottom = Color(0xFFFFDE85),
        tint = MeebaDesignTokens.SunshineYellowDeep,
        ring = Color(0xFFFFFFFF)
    ),
    AUDIENCE(
        icon = Icons.Rounded.Groups,
        bgTop = Color(0xFFECF6FF),
        bgBottom = Color(0xFFCEE6FA),
        tint = MeebaDesignTokens.SoftBlueDeep,
        ring = Color(0xFFFFFFFF)
    ),
    BOOK(
        icon = Icons.Rounded.AutoStories,
        bgTop = Color(0xFFF3EEFF),
        bgBottom = Color(0xFFE0D4FF),
        tint = MeebaDesignTokens.PlayfulPurpleDeep,
        ring = Color(0xFFFFFFFF)
    ),
    LIGHTBULB(
        icon = Icons.Rounded.Lightbulb,
        bgTop = Color(0xFFFFF7DD),
        bgBottom = Color(0xFFFFE8A6),
        tint = MeebaDesignTokens.SunshineYellowDeep,
        ring = Color(0xFFFFFFFF)
    ),
    THINKING(
        icon = Icons.Rounded.Psychology,
        bgTop = Color(0xFFECF6FF),
        bgBottom = Color(0xFFD0E9FD),
        tint = MeebaDesignTokens.SoftBlueDeep,
        ring = Color(0xFFFFFFFF)
    ),
    CELEBRATION(
        icon = Icons.Rounded.Celebration,
        bgTop = Color(0xFFFFF0E7),
        bgBottom = Color(0xFFFFD6BE),
        tint = MeebaDesignTokens.WarmCoralDeep,
        ring = Color(0xFFFFFFFF)
    ),
    STAGE(
        icon = Icons.Rounded.Campaign,
        bgTop = Color(0xFFFFEFE6),
        bgBottom = Color(0xFFFFD5BC),
        tint = MeebaDesignTokens.WarmCoralDeep,
        ring = Color(0xFFFFFFFF)
    ),
    CONVERSATION(
        icon = Icons.Rounded.Forum,
        bgTop = Color(0xFFE1F8F5),
        bgBottom = Color(0xFFBEF0E9),
        tint = MeebaDesignTokens.MeebaTealDeep,
        ring = Color(0xFFFFFFFF)
    ),
    EXPRESSION(
        icon = Icons.Rounded.RecordVoiceOver,
        bgTop = Color(0xFFFFF0E8),
        bgBottom = Color(0xFFFFD7C2),
        tint = MeebaDesignTokens.WarmCoralDeep,
        ring = Color(0xFFFFFFFF)
    ),
    BILINGUAL(
        icon = Icons.Rounded.Translate,
        bgTop = Color(0xFFEDF6FF),
        bgBottom = Color(0xFFCEE7FD),
        tint = MeebaDesignTokens.SoftBlueDeep,
        ring = Color(0xFFFFFFFF)
    ),
    SPARK(
        icon = Icons.Rounded.AutoAwesome,
        bgTop = Color(0xFFF6F0FF),
        bgBottom = Color(0xFFE3D5FF),
        tint = MeebaDesignTokens.PlayfulPurpleDeep,
        ring = Color(0xFFFFFFFF)
    )
}

@Composable
fun MeebaStickerBadge(
    kind: MeebaStickerKind,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    circular: Boolean = false,
    contentDescription: String? = null,
    enabled: Boolean = true
) {
    val shape = if (circular) CircleShape else RoundedCornerShape(size * 0.34f)
    val bgBrush = if (enabled) {
        Brush.verticalGradient(listOf(kind.bgTop, kind.bgBottom))
    } else {
        Brush.verticalGradient(listOf(MeebaDesignTokens.DisabledSurface, MeebaDesignTokens.DisabledSurface))
    }
    val iconTint = if (enabled) kind.tint else MeebaDesignTokens.DisabledText
    Surface(
        modifier = modifier.size(size),
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(2.5.dp, if (enabled) kind.ring else Color.Transparent),
        shadowElevation = if (enabled) 4.dp else 0.dp
    ) {
        Box(
            modifier = Modifier
                .clip(shape)
                .background(bgBrush),
            contentAlignment = Alignment.Center
        ) {
            if (enabled) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = size * 0.08f)
                        .size(width = size * 0.56f, height = size * 0.16f)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.52f))
                )
            }
            Icon(
                imageVector = kind.icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier
                    .padding(size * 0.22f)
                    .size(size * 0.50f)
            )
        }
    }
}

@Composable
fun MeebaIllustrationSticker(
    @androidx.annotation.DrawableRes drawableRes: Int,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    circular: Boolean = false,
    borderColor: Color = MeebaDesignTokens.SoftWhite,
    shadowElevation: Dp = 4.dp
) {
    val shape = if (circular) CircleShape else RoundedCornerShape(size * 0.28f)
    Surface(
        modifier = modifier.size(size),
        shape = shape,
        color = MeebaDesignTokens.SoftWhite,
        border = BorderStroke(2.5.dp, borderColor),
        shadowElevation = shadowElevation
    ) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(drawableRes),
            contentDescription = contentDescription,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.clip(shape)
        )
    }
}
