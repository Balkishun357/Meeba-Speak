package com.example.data

import androidx.annotation.DrawableRes
import com.example.R

/**
 * Three strictly separated speaking evidence categories required by Meeba Speak
 * Foundation Curriculum (Batch 1: Weeks 1–4).
 *
 * CRITICAL PEDAGOGICAL RULE:
 * Completing a lesson or delivering an Imitation/Guided response NEVER automatically grants mastery.
 */
enum class PracticeEvidenceTier(
    val code: String,
    val childLabel: String,
    val childLabelHindi: String,
    val educatorDefinition: String
) {
    IMITATION(
        code = "imitation",
        childLabel = "Listen & Repeat",
        childLabelHindi = "सुनकर दोहराएँ",
        educatorDefinition = "Child repeats a spoken model after hearing a demonstration."
    ),
    GUIDED(
        code = "guided",
        childLabel = "Guided Practice",
        childLabelHindi = "मदद के साथ अभ्यास",
        educatorDefinition = "Child responds using gentle cues, prompts, or sentence starters."
    ),
    INDEPENDENT(
        code = "independent",
        childLabel = "On My Own",
        childLabelHindi = "अपने आप बोलें",
        educatorDefinition = "Child creates and delivers their own response without scaffolding."
    )
}

/**
 * Aligned trilingual prompt bundle preserving the exact same learning objective across
 * English, Hindi (Devanagari), and Hinglish without penalising natural code-switching.
 */
data class TrilingualPromptSet(
    val english: String,
    val hindi: String,
    val hinglish: String
)

data class FoundationLesson(
    val lessonId: String,
    val academyStage: CurriculumStageConfig.CurriculumStage,
    val weekNumber: Int,
    val lessonNumberInWeek: Int,
    val weekTitle: String,
    val weekTitleHindi: String,
    val title: String,
    val titleHindi: String,
    val objective: String,
    val targetSkillDomain: SkillDomainId,
    val targetSkillLabel: String,
    val estimatedMinutes: Int,
    val demonstrationOrIntro: TrilingualPromptSet,
    val coachOpening: TrilingualPromptSet,
    val listenAndRepeatModel: TrilingualPromptSet,
    val guidedPracticePrompts: List<TrilingualPromptSet>,
    val followUpQuestions: List<TrilingualPromptSet>,
    val listeningPassage: TrilingualPromptSet? = null,
    val independentChallenge: TrilingualPromptSet,
    val speakingStructureSteps: List<String>,
    val evaluationCriteria: List<String>,
    val correctiveCoachingRule: String,
    val safetyNotes: List<String>,
    val parentOfflineActivity: String,
    val nonMasteryRule: String,
    val pictureDrawableKey: String? = null,
    val isWeeklyReviewOrShowcase: Boolean = false
)

data class FoundationWeekSummary(
    val academyStage: CurriculumStageConfig.CurriculumStage,
    val weekNumber: Int,
    val themeTitle: String,
    val themeTitleHindi: String,
    val milestoneNote: String,
    val completionIsNotMasteryNote: String
)

data class Batch1StageSummary(
    val academyStage: CurriculumStageConfig.CurriculumStage,
    val sessionDurationLabel: String,
    val weeksCovered: IntRange,
    val totalLessons: Int,
    val targetOutcomes: List<String>,
    val nonMasteryDisclaimer: String
)

/**
 * Unified 24-Week Meeba Speak Foundation Programme — Content Batch 1: Weeks 1–4.
 *
 * Covers:
 * - Section A: Little Speakers (Ages 4–6, 5–8 min) — LS-01 to LS-20
 * - Section B: Young Speakers (Ages 7–10, 10–15 min) — YS-01 to YS-20
 * - Section C: Common Language, AI Coaching, Evidence Separation, and Child Safety Rules
 */
object FoundationCurriculumBatch1 {
    const val PROGRAMME_NAME = "Meeba Speak 24-Week Foundation Programme"
    const val BATCH_NUMBER = 1
    const val WEEKS_COVERED = "Weeks 1–4"

    val COMMON_COACHING_RULES: List<String> = listOf(
        "Correct only what helps the current learning objective; give at most 1–2 improvement suggestions at a time.",
        "Never interrupt every pause — allow child thinking time and invite gently.",
        "Never shame, compare children, or count natural pauses/accent variation as defects.",
        "Accept age-appropriate short answers (e.g., single-word name or age in Little Speakers) and gently model a full sentence without demanding forced drills.",
        "Adapt Hindi gender grammar naturally (e.g., लड़का/लड़की, करता/करती, पसंद है) to fit the child naturally.",
        "Progress through Imitation (repeats model) -> Guided (with prompts) -> Independent (own response).",
        "Never award mastery merely for completing a lesson or Week 4; insufficient/inaudible audio yields INSUFFICIENT_EVIDENCE, never a guessed score."
    )

    val COMMON_SAFETY_RULES: List<String> = listOf(
        "Never request precise home address, street, phone number, school name, or private personal IDs.",
        "Never claim AI is a real parent, human friend, or teacher, and never encourage emotional dependency or secrets.",
        "Never provide psychological or medical diagnosis or infer personality/intelligence.",
        "Parent-controlled consent governs AI processing and recording."
    )

    val allLessons: List<FoundationLesson> by lazy {
        LittleSpeakersBatch1Lessons.lessons + YoungSpeakersBatch1Lessons.lessons
    }

    val allWeekSummaries: List<FoundationWeekSummary> by lazy {
        LittleSpeakersBatch1Lessons.weekSummaries + YoungSpeakersBatch1Lessons.weekSummaries
    }

    fun supportsStage(stage: CurriculumStageConfig.CurriculumStage): Boolean =
        stage == CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS ||
            stage == CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS

    fun lessonsForStage(stage: CurriculumStageConfig.CurriculumStage): List<FoundationLesson> =
        allLessons.filter { it.academyStage == stage }

    fun lessonsForStageAndWeek(
        stage: CurriculumStageConfig.CurriculumStage,
        weekNumber: Int
    ): List<FoundationLesson> =
        allLessons.filter { it.academyStage == stage && it.weekNumber == weekNumber }

    fun lessonById(lessonId: String): FoundationLesson? =
        allLessons.firstOrNull { it.lessonId.equals(lessonId.trim(), ignoreCase = true) }

    fun weekSummariesForStage(stage: CurriculumStageConfig.CurriculumStage): List<FoundationWeekSummary> =
        allWeekSummaries.filter { it.academyStage == stage }

    fun weekSummary(stage: CurriculumStageConfig.CurriculumStage, weekNumber: Int): FoundationWeekSummary? =
        allWeekSummaries.firstOrNull { it.academyStage == stage && it.weekNumber == weekNumber }

    fun stageOutcomeSummary(stage: CurriculumStageConfig.CurriculumStage): Batch1StageSummary? = when (stage) {
        CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS -> Batch1StageSummary(
            academyStage = stage,
            sessionDurationLabel = "5–8 min",
            weeksCovered = 1..4,
            totalLessons = 20,
            targetOutcomes = listOf(
                "Target opportunity: Greet and share name/age clearly",
                "Target opportunity: Name familiar objects, colours, animals, foods, and simple feelings",
                "Target opportunity: Express likes/dislikes and respond to simple Who/What/Where questions"
            ),
            nonMasteryDisclaimer = "Completion shows practice participation, not automatic mastery — real-world and independent checks still apply."
        )
        CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS -> Batch1StageSummary(
            academyStage = stage,
            sessionDurationLabel = "10–15 min",
            weeksCovered = 1..4,
            totalLessons = 20,
            targetOutcomes = listOf(
                "Target opportunity: Introduce self smoothly in 3–5 clear sentences",
                "Target opportunity: Describe people, objects, animals, places, and pictures using simple steps",
                "Target opportunity: Express opinions with 'because/kyunki', ask good questions, and answer in complete sentences"
            ),
            nonMasteryDisclaimer = "Completing Weeks 1–4 builds practice evidence across Imitation, Guided, and Independent steps — mastery is never auto-awarded by finishing."
        )
        else -> null
    }

    @DrawableRes
    fun resolvePictureDrawable(pictureDrawableKey: String?): Int? = when (pictureDrawableKey) {
        "little_park_bird" -> R.drawable.img_story_little_bird_1797675498334
        "young_classroom_park" -> R.drawable.img_story_classroom_talk_1797675527154
        else -> null
    }

    /**
     * Converts any Batch 1 Foundation lesson into an interactive [ChildMissionPlan]
     * so children can listen, warm up, view picture prompts, practise in Speaking Studio,
     * or chat with the Speaking Coach without touching backend schemas.
     */
    fun toChildMissionPlan(
        lesson: FoundationLesson,
        learner: LearnerProfile
    ): ChildMissionPlan {
        val stage = lesson.academyStage
        val rubricId = CurriculumStageConfig.rubricIdForStorageBand(
            rawBand = learner.ageBand,
            targetSkill = lesson.targetSkillLabel
        )
        val prepTips = if (stage == CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS) {
            listOf(
                "Take one happy breath and sit comfortably",
                "First listen & repeat the short line, then try in your own words",
                "Speak in English, हिंदी, or Hinglish — all are welcome!"
            )
        } else {
            listOf(
                "Pause for 3 seconds to pick your main idea before speaking",
                "Use the 3–4 simple structure cues (no memorising)",
                "Speak naturally in English, हिंदी, or Hinglish"
            )
        }

        val combinedHindi = buildString {
            lesson.listeningPassage?.let {
                append(it.hindi).append("\n\n")
            }
            append(lesson.demonstrationOrIntro.hindi)
            append("\n\nअपने आप बोलें: ")
            append(lesson.independentChallenge.hindi)
        }
        val combinedEnglish = buildString {
            lesson.listeningPassage?.let {
                append("Listen carefully: ").append(it.english).append("\n\n")
            }
            append(lesson.demonstrationOrIntro.english)
            append("\n\nYour turn: ")
            append(lesson.independentChallenge.english)
        }
        val combinedHinglish = buildString {
            lesson.listeningPassage?.let {
                append("Dhyan se suno: ").append(it.hinglish).append("\n\n")
            }
            append(lesson.demonstrationOrIntro.hinglish)
            append("\n\nApni baari: ")
            append(lesson.independentChallenge.hinglish)
        }

        return ChildMissionPlan(
            id = "foundation_${lesson.lessonId.lowercase()}",
            title = "${lesson.lessonId}: ${lesson.title}",
            titleHindi = lesson.titleHindi,
            academy = "${stage.title} • Week ${lesson.weekNumber}",
            targetSkill = lesson.targetSkillLabel,
            language = learner.preferredLanguage,
            estimatedMinutes = lesson.estimatedMinutes.coerceIn(stage.minDurationMin, stage.maxDurationMin),
            rubricId = rubricId,
            sourceMissionId = null,
            objective = lesson.objective,
            whyItMatters = "${lesson.weekTitle} (${lesson.weekTitleHindi}) — builds real everyday speaking step by step.",
            instructions = combinedEnglish,
            instructionsHindi = combinedHindi,
            exampleText = lesson.listenAndRepeatModel.english,
            prepChecklist = prepTips,
            sampleStructure = lesson.speakingStructureSteps,
            guidingQuestions = lesson.followUpQuestions.map { it.english },
            celebrationNote = "Shabash, ${learner.displayName}! Every try helps your voice grow clearer.",
            nextActivityHint = lesson.parentOfflineActivity,
            stage = stage,
            foundationLessonId = lesson.lessonId,
            evidenceTier = PracticeEvidenceTier.INDEPENDENT,
            pictureResId = resolvePictureDrawable(lesson.pictureDrawableKey),
            instructionsHinglish = combinedHinglish,
            listenAndRepeatModel = lesson.listenAndRepeatModel,
            guidedPrompts = lesson.guidedPracticePrompts,
            listeningPassage = lesson.listeningPassage,
            parentOfflineActivity = lesson.parentOfflineActivity,
            masteryPolicyNote = lesson.nonMasteryRule
        )
    }

    /**
     * Builds concise pedagogical + safety context passed to Speaking Coach / Live Coach
     * when a learner opens a Batch 1 lesson with Coach.
     */
    fun toCoachMissionContext(lesson: FoundationLesson): String = buildString {
        append("Batch 1 Foundation Lesson ${lesson.lessonId} (${lesson.academyStage.title}, Week ${lesson.weekNumber}: ${lesson.weekTitle}). ")
        append("Objective: ${lesson.objective}. ")
        append("Model: \"${lesson.listenAndRepeatModel.english}\" / \"${lesson.listenAndRepeatModel.hindi}\". ")
        append("Coaching rule: ${lesson.correctiveCoachingRule} ")
        append("Allow thinking time, give at most 1-2 gentle tips, accept code-switching & accents without penalty, adapt Hindi gender naturally. ")
        if (lesson.safetyNotes.isNotEmpty()) {
            append("Safety: ${lesson.safetyNotes.joinToString("; ")}. ")
        }
        append("Mastery note: ${lesson.nonMasteryRule}")
    }

    /**
     * Checks whether a specific lesson's mastery rule (e.g., LS-01 independent response on
     * 2 separate occasions) has verified sufficient independent evidence.
     */
    fun hasMetLessonMasteryRule(
        lessonId: String,
        verifiedIndependentEvaluations: List<SpeechEvaluation>
    ): Boolean {
        val matching = verifiedIndependentEvaluations.filter { eval ->
            eval.hasVerifiedSufficientEvidence() &&
                (eval.missionId.contains(lessonId, ignoreCase = true) ||
                    eval.rubricId.contains(lessonId, ignoreCase = true) ||
                    eval.activityInstructions.contains(lessonId, ignoreCase = true)) &&
                !eval.evaluationQuality["evidenceTier"]?.toString().equals(PracticeEvidenceTier.IMITATION.code, ignoreCase = true) &&
                !eval.evaluationQuality["evidenceTier"]?.toString().equals(PracticeEvidenceTier.GUIDED.code, ignoreCase = true)
        }
        // Lesson completion on a single attempt NEVER grants mastery; require >= 2 distinct occasions.
        val distinctDaysOrIds = matching.map { e ->
            val ts = e.createdAt?.toDate()?.time
            if (ts != null) "d:${ts / (24L * 60L * 60L * 1000L)}" else "id:${e.id}"
        }.distinct()
        return matching.size >= 2 && distinctDaysOrIds.size >= 2
    }
}
