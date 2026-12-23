package com.example.ui.designsystem

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CurriculumStageConfig.CurriculumStage

/**
 * Age-adaptive visual configuration so Little Speakers (4-6) and Young Speakers (7-10)
 * feel visibly distinct while Confident Communicators (11-14) and Future Leaders (15-18)
 * remain clean, modern, and mature.
 */
@Immutable
data class MeebaAgeVisualSpec(
    val stage: CurriculumStage,
    val displayTitle: String,
    val isPlayfulChildMode: Boolean,
    val isLittleSpeaker: Boolean,
    val isYoungSpeaker: Boolean,
    val isMatureMode: Boolean,
    val screenBackground: Color,
    val cardBackground: Color,
    val cardBorder: Color,
    val accentPrimary: Color,
    val accentPrimarySoft: Color,
    val accentHighlight: Color,
    val accentHighlightSoft: Color,
    val cardCornerRadius: Dp,
    val heroCornerRadius: Dp,
    val buttonHeight: Dp,
    val sectionSpacing: Dp,
    val cardPadding: Dp,
    val avatarSize: Dp,
    val heroImageHeight: Dp,
    @DrawableRes val mascotDrawableRes: Int
)

enum class MeebaMascotPose {
    GREETING,
    SPEAKING_STAGE,
    LISTENING,
    THINKING,
    CELEBRATING,
    MICROPHONE_HERO,
    CONVERSATION_ICON
}

object MeebaAgeTheme {
    @DrawableRes
    fun mascotFor(stage: CurriculumStage, pose: MeebaMascotPose): Int = when (pose) {
        MeebaMascotPose.GREETING -> when (stage) {
            CurriculumStage.EARLY_EXPLORERS -> R.drawable.img_mascot_little_speakers_1797682533895
            CurriculumStage.YOUNG_STORYTELLERS -> R.drawable.img_mascot_young_speakers_1797682536600
            CurriculumStage.RISING_SPEAKERS,
            CurriculumStage.FUTURE_LEADERS -> R.drawable.img_avatar_explorer_1797668700867
        }
        MeebaMascotPose.SPEAKING_STAGE -> R.drawable.img_meeba_speaking_hero_1797682536963
        MeebaMascotPose.LISTENING -> R.drawable.meeba_mascot_listening_1797685455598
        MeebaMascotPose.THINKING -> R.drawable.meeba_mascot_thinking_1797685454889
        MeebaMascotPose.CELEBRATING -> R.drawable.meeba_mascot_celebrating_1797685454544
        MeebaMascotPose.MICROPHONE_HERO -> R.drawable.meeba_microphone_hero_1797685455395
        MeebaMascotPose.CONVERSATION_ICON -> R.drawable.meeba_skill_conversation_1797685455273
    }

    fun specFor(stage: CurriculumStage): MeebaAgeVisualSpec = when (stage) {
        CurriculumStage.EARLY_EXPLORERS -> MeebaAgeVisualSpec(
            stage = stage,
            displayTitle = stage.title,
            isPlayfulChildMode = true,
            isLittleSpeaker = true,
            isYoungSpeaker = false,
            isMatureMode = false,
            screenBackground = MeebaDesignTokens.WarmBackground,
            cardBackground = MeebaDesignTokens.SoftWhite,
            cardBorder = MeebaDesignTokens.CardStroke,
            accentPrimary = MeebaDesignTokens.MeebaTeal,
            accentPrimarySoft = MeebaDesignTokens.MeebaTealSoft,
            accentHighlight = MeebaDesignTokens.PlayfulPurple,
            accentHighlightSoft = MeebaDesignTokens.Lavender,
            cardCornerRadius = 26.dp,
            heroCornerRadius = 28.dp,
            buttonHeight = 62.dp,
            sectionSpacing = 22.dp,
            cardPadding = 20.dp,
            avatarSize = 70.dp,
            heroImageHeight = 204.dp,
            mascotDrawableRes = R.drawable.img_mascot_little_speakers_1797682533895
        )
        CurriculumStage.YOUNG_STORYTELLERS -> MeebaAgeVisualSpec(
            stage = stage,
            displayTitle = stage.title,
            isPlayfulChildMode = true,
            isLittleSpeaker = false,
            isYoungSpeaker = true,
            isMatureMode = false,
            screenBackground = MeebaDesignTokens.WarmBackground,
            cardBackground = MeebaDesignTokens.SoftWhite,
            cardBorder = MeebaDesignTokens.CardStroke,
            accentPrimary = MeebaDesignTokens.MeebaTealDeep,
            accentPrimarySoft = MeebaDesignTokens.MeebaTealSoft,
            accentHighlight = MeebaDesignTokens.PlayfulPurple,
            accentHighlightSoft = MeebaDesignTokens.Lavender,
            cardCornerRadius = 22.dp,
            heroCornerRadius = 24.dp,
            buttonHeight = 56.dp,
            sectionSpacing = 18.dp,
            cardPadding = 16.dp,
            avatarSize = 58.dp,
            heroImageHeight = 174.dp,
            mascotDrawableRes = R.drawable.img_mascot_young_speakers_1797682536600
        )
        CurriculumStage.RISING_SPEAKERS -> MeebaAgeVisualSpec(
            stage = stage,
            displayTitle = stage.title,
            isPlayfulChildMode = false,
            isLittleSpeaker = false,
            isYoungSpeaker = false,
            isMatureMode = true,
            screenBackground = MeebaDesignTokens.MatureBackground,
            cardBackground = MeebaDesignTokens.MatureCard,
            cardBorder = MeebaDesignTokens.MatureBorder,
            accentPrimary = MeebaDesignTokens.MatureAccent,
            accentPrimarySoft = MeebaDesignTokens.MeebaTealSoft,
            accentHighlight = MeebaDesignTokens.PlayfulPurpleDeep,
            accentHighlightSoft = MeebaDesignTokens.Lavender,
            cardCornerRadius = 18.dp,
            heroCornerRadius = 20.dp,
            buttonHeight = 52.dp,
            sectionSpacing = 16.dp,
            cardPadding = 16.dp,
            avatarSize = 48.dp,
            heroImageHeight = 0.dp,
            mascotDrawableRes = R.drawable.img_avatar_explorer_1797668700867
        )
        CurriculumStage.FUTURE_LEADERS -> MeebaAgeVisualSpec(
            stage = stage,
            displayTitle = stage.title,
            isPlayfulChildMode = false,
            isLittleSpeaker = false,
            isYoungSpeaker = false,
            isMatureMode = true,
            screenBackground = MeebaDesignTokens.MatureBackground,
            cardBackground = MeebaDesignTokens.MatureCard,
            cardBorder = MeebaDesignTokens.MatureBorder,
            accentPrimary = MeebaDesignTokens.MatureAccent,
            accentPrimarySoft = MeebaDesignTokens.MeebaTealSoft,
            accentHighlight = MeebaDesignTokens.MainText,
            accentHighlightSoft = MeebaDesignTokens.SurfaceMuted,
            cardCornerRadius = 16.dp,
            heroCornerRadius = 18.dp,
            buttonHeight = 50.dp,
            sectionSpacing = 16.dp,
            cardPadding = 16.dp,
            avatarSize = 46.dp,
            heroImageHeight = 0.dp,
            mascotDrawableRes = R.drawable.img_avatar_explorer_1797668700867
        )
    }

    @Composable
    fun rememberSpec(stage: CurriculumStage): MeebaAgeVisualSpec = specFor(stage)
}
