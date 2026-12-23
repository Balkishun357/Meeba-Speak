package com.example.data

/**
 * Centralized, versioned curriculum stage configuration for Meeba Speak.
 *
 * Product canonical stages (4 age-adaptive learning experiences):
 * - 4-6: Early Explorers (5-8 min, voice-first, large icons, gentle play)
 * - 7-10: Young Storytellers (10-15 min, playful missions, story worlds)
 * - 11-14: Rising Speakers (15-20 min, structured skills, teen-friendly)
 * - 15-18: Future Leaders (20-30 min, mature minimal, presentation/dialogue)
 *
 * Firestore Compatibility Note:
 * Existing Firestore documents and deployed `firestore.rules` enforce the legacy
 * 5-band enum: ['4-6', '7-9', '10-12', '13-15', '16-18'].
 * This module maps losslessly between the 4 product stages and those legacy persisted
 * values without weakening security rules or rewriting existing learner ages/history.
 */
object CurriculumStageConfig {
    const val STAGE_VERSION = "2026-12-v2"

    enum class CurriculumStage(
        val id: String,
        val displayRange: String,
        val title: String,
        val titleHindi: String,
        val durationLabel: String,
        val minDurationMin: Int,
        val maxDurationMin: Int,
        val uiStyleSummary: String,
        val welcomeHookEnglish: String,
        val welcomeHookHindi: String,
        val missionCtaLabel: String,
        val defaultDifficulty: String,
        val focusSkills: List<String>,
        val maxWordsHint: Int
    ) {
        EARLY_EXPLORERS(
            id = "4-6",
            displayRange = "4–6",
            title = "Little Speakers",
            titleHindi = "नन्हे वक्ता",
            durationLabel = "5–8 min",
            minDurationMin = 5,
            maxDurationMin = 8,
            uiStyleSummary = "Playful mascot, big buttons, picture-led speaking, minimal reading load",
            welcomeHookEnglish = "Ready to use your voice today?",
            welcomeHookHindi = "चलो आज बोलने का मज़ेदार खेल खेलें!",
            missionCtaLabel = "Start Speaking",
            defaultDifficulty = "Gentle",
            focusSkills = listOf("First Words", "Describe a Picture", "My Favourite Thing"),
            maxWordsHint = 40
        ),
        YOUNG_STORYTELLERS(
            id = "7-10",
            displayRange = "7–10",
            title = "Young Speakers",
            titleHindi = "युवा वक्ता",
            durationLabel = "10–15 min",
            minDurationMin = 10,
            maxDurationMin = 15,
            uiStyleSummary = "Structured speaking cards, skill categories, clear hints, achievement badges",
            welcomeHookEnglish = "Ready to build your speaking skills today?",
            welcomeHookHindi = "आज अपने बोलने का कौशल निखारने के लिए तैयार?",
            missionCtaLabel = "Start Mission",
            defaultDifficulty = "Balanced",
            focusSkills = listOf("Speak Clearly", "Show & Tell", "Tell a Story", "Express Opinion"),
            maxWordsHint = 90
        ),
        RISING_SPEAKERS(
            id = "11-14",
            displayRange = "11–14",
            title = "Confident Communicators",
            titleHindi = "आत्मविश्वासी वक्ता",
            durationLabel = "15–20 min",
            minDurationMin = 15,
            maxDurationMin = 20,
            uiStyleSummary = "Clean structured workspace, real-world topics, skill focus chips",
            welcomeHookEnglish = "Sharpen your voice with today's challenge.",
            welcomeHookHindi = "आज के अभ्यास से अपनी बात और साफ़ रखें।",
            missionCtaLabel = "Begin Session",
            defaultDifficulty = "Balanced",
            focusSkills = listOf("Structured Ideas", "Opinion with Example", "Asking Questions", "Audience Awareness"),
            maxWordsHint = 160
        ),
        FUTURE_LEADERS(
            id = "15-18",
            displayRange = "15–18",
            title = "Future Leaders",
            titleHindi = "कल के वक्ता",
            durationLabel = "20–25 min",
            minDurationMin = 20,
            maxDurationMin = 25,
            uiStyleSummary = "Mature minimal layout, reflective speaking, presentation & dialogue readiness",
            welcomeHookEnglish = "Step up to the mic. Shape your argument clearly.",
            welcomeHookHindi = "अपने विचार आत्मविश्वास और स्पष्टता से रखें।",
            missionCtaLabel = "Open Studio Brief",
            defaultDifficulty = "Stretch",
            focusSkills = listOf("Persuasive Framing", "Active Listening", "Presentation Flow", "Balanced Dialogue"),
            maxWordsHint = 260
        )
    }

    val LEGACY_FIRESTORE_BANDS = setOf("4-6", "7-9", "10-12", "13-15", "16-18")

    /**
     * Lossless mapping from any legacy Firestore band ('4-6', '7-9', '10-12', '13-15', '16-18')
     * or canonical stage id ('4-6', '7-10', '11-14', '15-18') to the 4 canonical stages.
     */
    fun stageForBand(rawBand: String): CurriculumStage = when (rawBand.trim()) {
        "4-6" -> CurriculumStage.EARLY_EXPLORERS
        "7-9", "7-10" -> CurriculumStage.YOUNG_STORYTELLERS
        "10-12", "11-14", "13-15" -> CurriculumStage.RISING_SPEAKERS
        "15-18", "16-18" -> CurriculumStage.FUTURE_LEADERS
        else -> CurriculumStage.YOUNG_STORYTELLERS
    }

    /**
     * Maps a numeric age directly to the canonical 4-stage curriculum.
     */
    fun stageForAge(age: Int): CurriculumStage = when {
        age <= 6 -> CurriculumStage.EARLY_EXPLORERS
        age <= 10 -> CurriculumStage.YOUNG_STORYTELLERS
        age <= 14 -> CurriculumStage.RISING_SPEAKERS
        else -> CurriculumStage.FUTURE_LEADERS
    }

    /**
     * Maps a canonical stage back to a value accepted by existing deployed `firestore.rules`
     * without requiring a destructive migration or weakening schema rules.
     */
    fun safeStorageBandFor(existingOrRawBand: String): String {
        val trimmed = existingOrRawBand.trim()
        if (trimmed in LEGACY_FIRESTORE_BANDS) return trimmed
        return when (stageForBand(trimmed)) {
            CurriculumStage.EARLY_EXPLORERS -> "4-6"
            CurriculumStage.YOUNG_STORYTELLERS -> "7-9"
            CurriculumStage.RISING_SPEAKERS -> "10-12"
            CurriculumStage.FUTURE_LEADERS -> "16-18"
        }
    }

    /**
     * Explains when a legacy band bridges two canonical stages (for transparent parent reporting).
     * Existing Firestore records store only the legacy band and no numeric age, so we do NOT
     * silently migrate or fabricate learner ages.
     */
    fun legacyCompatibilityNote(rawBand: String): String? = when (rawBand.trim()) {
        "7-9" -> "Stored as legacy band 7–9; mapped to Young Speakers (7–10) curriculum."
        "10-12" -> "Stored as legacy band 10–12 (overlaps age 10 in 7–10 vs 11–12 in 11–14); currently mapped to Confident Communicators (11–14) without altering historical records."
        "13-15" -> "Stored as legacy band 13–15 (overlaps age 15 in 15–18 vs 13–14 in 11–14); currently mapped to Confident Communicators (11–14) without altering historical records."
        "16-18" -> "Stored as legacy band 16–18; mapped to Future Leaders (15–18) curriculum."
        else -> null
    }

    /** True when a legacy storage band spans across a canonical product stage boundary (ages 10 or 15). */
    fun hasStageBoundaryOverlap(rawBand: String): Boolean = rawBand.trim() in setOf("10-12", "13-15")

    /**
     * Selects an ApprovedCurriculumCatalog rubricId that strictly matches the learner's
     * persisted storage ageBand (never evaluates a 16-18 teen against a 4-6 rubric).
     */
    fun rubricIdForStorageBand(rawBand: String, targetSkill: String, requestedRubricId: String = ""): String {
        val storageBand = safeStorageBandFor(rawBand)
        if (requestedRubricId.isNotBlank() &&
            ApprovedCurriculumCatalog.isRubricValidForAgeBand(requestedRubricId, storageBand)
        ) {
            return requestedRubricId
        }
        val matchingBandActivities = ApprovedCurriculumCatalog.activitiesForAgeBand(storageBand)
        val exactSkill = matchingBandActivities.firstOrNull {
            it.targetSkill.equals(targetSkill.trim(), ignoreCase = true)
        }
        return exactSkill?.rubricId
            ?: matchingBandActivities.firstOrNull()?.rubricId
            ?: "RUB-SB-01"
    }
}
