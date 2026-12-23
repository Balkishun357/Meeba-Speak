package com.example.data

import androidx.annotation.DrawableRes

/**
 * 10-step child-friendly Daily Mission delivery structure.
 * Supports pause, retry, and continue-later with ZERO missed-day backlogs or pressure streaks.
 */
data class ChildMissionPlan(
    val id: String,
    val title: String,
    val titleHindi: String,
    val academy: String,
    val targetSkill: String,
    val language: String,
    val estimatedMinutes: Int,
    val rubricId: String,
    val sourceMissionId: String? = null,
    // 10-part guided flow:
    val objective: String,
    val whyItMatters: String,
    val instructions: String,
    val instructionsHindi: String,
    val exampleText: String,
    val prepChecklist: List<String>,
    val sampleStructure: List<String>,
    val guidingQuestions: List<String>,
    val celebrationNote: String,
    val nextActivityHint: String,
    val stage: CurriculumStageConfig.CurriculumStage,
    // Optional Batch 1 Foundation Curriculum metadata & trilingual/picture extensions:
    val foundationLessonId: String? = null,
    val evidenceTier: PracticeEvidenceTier = PracticeEvidenceTier.INDEPENDENT,
    @DrawableRes val pictureResId: Int? = null,
    val instructionsHinglish: String = "",
    val listenAndRepeatModel: TrilingualPromptSet? = null,
    val guidedPrompts: List<TrilingualPromptSet> = emptyList(),
    val listeningPassage: TrilingualPromptSet? = null,
    val parentOfflineActivity: String = "",
    val masteryPolicyNote: String = ""
)

object ChildMissionSelector {

    /**
     * Automatically selects today's best safe mission for a child without requiring
     * any curriculum configuration form. Prefers:
     * 1. An active (incomplete) parent-created DailyMission if one is safe & ready.
     * 2. A fresh age-stage-matched Storytelling Academy activity rotating by completed count
     *    and personalised with learner interests where relevant.
     */
    fun selectTodayMission(
        learner: LearnerProfile,
        existingMissions: List<DailyMission>,
        completedEvaluationsCount: Int
    ): ChildMissionPlan {
        val stage = CurriculumStageConfig.stageForBand(learner.ageBand)
        val incomplete = existingMissions.firstOrNull {
            !it.completed && it.safetyPassed && CurriculumStageConfig.stageForBand(it.ageBand) == stage
        }
        if (incomplete != null) {
            return fromPersistedMission(incomplete, learner, stage)
        }

        val stageActivities = StorytellingAcademyCatalog.activitiesForStage(stage)
        val interestSeed = learner.interests.joinToString("").length
        val completedMissionsCount = existingMissions.count { it.completed }
        val index = (completedMissionsCount + completedEvaluationsCount + interestSeed) % stageActivities.size
        val picked = stageActivities[index]
        return fromStorytellingActivity(picked, learner, stage)
    }

    fun fromPersistedMission(
        mission: DailyMission,
        learner: LearnerProfile,
        stage: CurriculumStageConfig.CurriculumStage = CurriculumStageConfig.stageForBand(learner.ageBand)
    ): ChildMissionPlan {
        val parsedMinutes = Regex("\\d+").find(mission.duration)?.value?.toIntOrNull() ?: stage.minDurationMin
        val cleanMinutes = parsedMinutes.coerceIn(stage.minDurationMin, stage.maxDurationMin)
        val defaultExample = when (stage) {
            CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS ->
                "Start with one happy hello, tell 2 small things, and end with a smile!"
            CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS ->
                "First share your main idea, then tell one fun example or moment, and finish cleanly."
            CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS ->
                "Open with a clear point, support it with one concrete example, and wrap up in one crisp sentence."
            CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS ->
                "Frame the context in 10 seconds, present two balanced points, and close with your key takeaway."
        }
        return ChildMissionPlan(
            id = "mission_${mission.id}",
            title = mission.title.ifBlank { "Today's Speaking Mission" },
            titleHindi = "",
            academy = mission.learningAcademy.ifBlank { "Storytelling Academy" },
            targetSkill = mission.targetSkill.ifBlank { stage.focusSkills.first() },
            language = mission.language.ifBlank { learner.preferredLanguage },
            estimatedMinutes = cleanMinutes,
            rubricId = CurriculumStageConfig.rubricIdForStorageBand(
                rawBand = learner.ageBand,
                targetSkill = mission.targetSkill.ifBlank { stage.focusSkills.first() },
                requestedRubricId = mission.rubricId
            ),
            sourceMissionId = mission.id,
            objective = mission.objective.ifBlank { "Practice sharing your thoughts clearly at your own pace." },
            whyItMatters = "Every short speaking session builds calm, natural communication habits.",
            instructions = mission.instructions.ifBlank { "Share a short response on ${mission.title} in your own words." },
            instructionsHindi = "",
            exampleText = defaultExample,
            prepChecklist = listOf(
                "Find a cozy, quiet spot",
                "Take one slow breath",
                "Think of 2–3 key words first"
            ),
            sampleStructure = listOf("Start / शुरुआत", "Main idea / मुख्य बात", "Wrap up / समापन"),
            guidingQuestions = mission.guidingQuestions.ifEmpty {
                listOf("What is the main thing you want to share?", "Can you add one small example?")
            },
            celebrationNote = "Awesome effort completing your mission, ${learner.displayName}! Trying out loud matters most.",
            nextActivityHint = "Try a fresh story in the Storytelling Academy whenever you feel ready.",
            stage = stage
        )
    }

    fun fromStorytellingActivity(
        activity: StorytellingActivity,
        learner: LearnerProfile,
        stage: CurriculumStageConfig.CurriculumStage = CurriculumStageConfig.stageForBand(learner.ageBand)
    ): ChildMissionPlan {
        val interestSuffix = learner.interests.firstOrNull()?.takeIf { it.isNotBlank() }?.let {
            " (Feel free to include $it if you like!)"
        }.orEmpty()
        return ChildMissionPlan(
            id = activity.id,
            title = activity.title,
            titleHindi = activity.titleHindi,
            academy = "Storytelling Academy",
            targetSkill = activity.targetSkill,
            language = learner.preferredLanguage,
            estimatedMinutes = activity.estimatedMinutes.coerceAtMost(stage.maxDurationMin),
            rubricId = CurriculumStageConfig.rubricIdForStorageBand(
                rawBand = learner.ageBand,
                targetSkill = activity.targetSkill,
                requestedRubricId = activity.rubricId
            ),
            sourceMissionId = null,
            objective = activity.objective,
            whyItMatters = activity.whyItMatters,
            instructions = activity.instructions + interestSuffix,
            instructionsHindi = activity.instructionsHindi,
            exampleText = activity.examplePrompt,
            prepChecklist = activity.prepTips,
            sampleStructure = activity.sampleStructure,
            guidingQuestions = activity.guidingQuestions,
            celebrationNote = "Wonderful storytelling, ${learner.displayName}! Your voice deserves to be heard.",
            nextActivityHint = "Explore another story prompt or chat with the gentle Speaking Coach.",
            stage = stage
        )
    }
}
