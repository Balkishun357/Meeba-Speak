package com.example.ui.designsystem

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.data.CurriculumStageConfig.CurriculumStage
import com.example.ui.theme.DevanagariFontFamily
import com.example.ui.theme.FredokaFontFamily
import com.example.ui.theme.NunitoFontFamily
import com.example.ui.theme.PlusJakartaSansFontFamily

/**
 * Multilingual, age-adaptive typography helpers.
 * Automatically picks bundled Noto Sans Devanagari for Hindi / Devanagari strings
 * so matras and conjuncts render cleanly on every Android version.
 */
object MeebaTypography {

    private val DEVANAGARI_REGEX = Regex("[\\u0900-\\u097F]")

    fun containsDevanagari(text: String): Boolean = DEVANAGARI_REGEX.containsMatchIn(text)

    fun fontFamilyFor(text: String, preferredLatin: FontFamily): FontFamily =
        if (containsDevanagari(text)) DevanagariFontFamily else preferredLatin

    fun headingFontFor(stage: CurriculumStage, sampleText: String = ""): FontFamily {
        val latin = when (stage) {
            CurriculumStage.EARLY_EXPLORERS,
            CurriculumStage.YOUNG_STORYTELLERS -> FredokaFontFamily
            CurriculumStage.RISING_SPEAKERS,
            CurriculumStage.FUTURE_LEADERS -> PlusJakartaSansFontFamily
        }
        return fontFamilyFor(sampleText, latin)
    }

    fun bodyFontFor(stage: CurriculumStage, sampleText: String = ""): FontFamily {
        val latin = when (stage) {
            CurriculumStage.EARLY_EXPLORERS,
            CurriculumStage.YOUNG_STORYTELLERS -> NunitoFontFamily
            CurriculumStage.RISING_SPEAKERS,
            CurriculumStage.FUTURE_LEADERS -> PlusJakartaSansFontFamily
        }
        return fontFamilyFor(sampleText, latin)
    }

    fun mainHeading(stage: CurriculumStage, text: String = ""): TextStyle = when (stage) {
        CurriculumStage.EARLY_EXPLORERS -> TextStyle(
            fontFamily = headingFontFor(stage, text),
            fontWeight = FontWeight.SemiBold,
            fontSize = 28.sp,
            lineHeight = 34.sp
        )
        CurriculumStage.YOUNG_STORYTELLERS -> TextStyle(
            fontFamily = headingFontFor(stage, text),
            fontWeight = FontWeight.SemiBold,
            fontSize = 25.sp,
            lineHeight = 31.sp
        )
        CurriculumStage.RISING_SPEAKERS -> TextStyle(
            fontFamily = headingFontFor(stage, text),
            fontWeight = FontWeight.Bold,
            fontSize = 23.sp,
            lineHeight = 29.sp
        )
        CurriculumStage.FUTURE_LEADERS -> TextStyle(
            fontFamily = headingFontFor(stage, text),
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            lineHeight = 28.sp
        )
    }

    fun cardHeading(stage: CurriculumStage, text: String = ""): TextStyle = when (stage) {
        CurriculumStage.EARLY_EXPLORERS -> TextStyle(
            fontFamily = headingFontFor(stage, text),
            fontWeight = FontWeight.SemiBold,
            fontSize = 22.sp,
            lineHeight = 28.sp
        )
        CurriculumStage.YOUNG_STORYTELLERS -> TextStyle(
            fontFamily = headingFontFor(stage, text),
            fontWeight = FontWeight.SemiBold,
            fontSize = 19.sp,
            lineHeight = 25.sp
        )
        CurriculumStage.RISING_SPEAKERS,
        CurriculumStage.FUTURE_LEADERS -> TextStyle(
            fontFamily = headingFontFor(stage, text),
            fontWeight = FontWeight.SemiBold,
            fontSize = 17.sp,
            lineHeight = 23.sp
        )
    }

    fun body(stage: CurriculumStage, text: String = ""): TextStyle = when (stage) {
        CurriculumStage.EARLY_EXPLORERS -> TextStyle(
            fontFamily = bodyFontFor(stage, text),
            fontWeight = FontWeight.Medium,
            fontSize = 18.sp,
            lineHeight = 25.sp
        )
        CurriculumStage.YOUNG_STORYTELLERS -> TextStyle(
            fontFamily = bodyFontFor(stage, text),
            fontWeight = FontWeight.Medium,
            fontSize = 16.sp,
            lineHeight = 22.sp
        )
        CurriculumStage.RISING_SPEAKERS,
        CurriculumStage.FUTURE_LEADERS -> TextStyle(
            fontFamily = bodyFontFor(stage, text),
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 21.sp
        )
    }

    fun button(stage: CurriculumStage, text: String = ""): TextStyle = when (stage) {
        CurriculumStage.EARLY_EXPLORERS -> TextStyle(
            fontFamily = headingFontFor(stage, text),
            fontWeight = FontWeight.SemiBold,
            fontSize = 19.sp,
            lineHeight = 24.sp
        )
        CurriculumStage.YOUNG_STORYTELLERS -> TextStyle(
            fontFamily = bodyFontFor(stage, text),
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            lineHeight = 22.sp
        )
        CurriculumStage.RISING_SPEAKERS,
        CurriculumStage.FUTURE_LEADERS -> TextStyle(
            fontFamily = bodyFontFor(stage, text),
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            lineHeight = 20.sp
        )
    }

    fun supporting(stage: CurriculumStage, text: String = ""): TextStyle = when (stage) {
        CurriculumStage.EARLY_EXPLORERS -> TextStyle(
            fontFamily = bodyFontFor(stage, text),
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            lineHeight = 19.sp
        )
        CurriculumStage.YOUNG_STORYTELLERS -> TextStyle(
            fontFamily = bodyFontFor(stage, text),
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            lineHeight = 18.sp
        )
        CurriculumStage.RISING_SPEAKERS,
        CurriculumStage.FUTURE_LEADERS -> TextStyle(
            fontFamily = bodyFontFor(stage, text),
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
    }

    /**
     * Compact navigation bar/rail label so 5 tabs fit cleanly on 360dp phones
     * even for Little Speakers without forcing 14sp ellipsis truncation.
     */
    fun navLabel(stage: CurriculumStage, text: String = ""): TextStyle = when (stage) {
        CurriculumStage.EARLY_EXPLORERS,
        CurriculumStage.YOUNG_STORYTELLERS -> TextStyle(
            fontFamily = bodyFontFor(stage, text),
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.5.sp,
            lineHeight = 14.sp
        )
        CurriculumStage.RISING_SPEAKERS,
        CurriculumStage.FUTURE_LEADERS -> TextStyle(
            fontFamily = bodyFontFor(stage, text),
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 14.sp
        )
    }
}
