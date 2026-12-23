package com.example.data

/**
 * Generates a calm, non-overloading Weekly Learning Plan (Phase 7E)
 * combining Daily Voice Journey, Story World, optional offline challenges,
 * and a privacy-safe parent progress summary with practical home tips.
 */
data class WeeklyDayPlan(
    val weekday: WeekdaySlot,
    val primaryRole: AIRoleId,
    val focusGoal: String,
    val estimatedMinutes: Int,
    val optional: Boolean = false
)

data class Phase7WeeklyPlan(
    val primarySkillGoal: String,
    val targetSkillDomain: SkillDomainId,
    val recommendedRoles: List<AIRoleId>,
    val dailySchedule: List<WeeklyDayPlan>,
    val featuredStoryId: String,
    val featuredStoryTitle: String,
    val presentationChallenge: String,
    val optionalOfflineActivities: List<String>,
    val weeklyReflectionPrompt: String,
    val parentSummary: String,
    val homeSupportTips: List<String>,
    val noBacklogNote: String = "Missed a day? Simply start fresh today — zero backlog or streak loss."
)

object WeeklyLearningPlanGenerator {

    fun generate(
        learner: LearnerProfile,
        passport: CommunicationGrowthPassport,
        unifiedReport: UnifiedProgressReport,
        storyCatalog: StoryWorldCatalog
    ): Phase7WeeklyPlan {
        val stage = CurriculumStageConfig.stageForBand(learner.ageBand)
        val duration = DailyVoiceJourneyCoordinator.durationTargetFor(stage)
        val targetDomain = unifiedReport.weeklyPlan.targetSkillDomain
        val needsExtraSupport = unifiedReport.overallTransferStatus == RoleTransferStatus.SINGLE_CONTEXT_ONLY

        val dayPlans = WeekdaySlot.entries.map { slot ->
            val assignment = DailyVoiceJourneyCoordinator.assignRoleForDay(
                stage = stage,
                weekday = slot,
                priorityWeakDomain = targetDomain,
                needsRepeatedSkillPractice = needsExtraSupport && slot == WeekdaySlot.WEDNESDAY,
                recentRolesUsed = unifiedReport.recentRolesUsed
            )
            WeeklyDayPlan(
                weekday = slot,
                primaryRole = assignment.primaryRole,
                focusGoal = assignment.themeTitle,
                estimatedMinutes = if (slot == WeekdaySlot.SUNDAY) 5 else duration.minMinutes,
                optional = slot == WeekdaySlot.SUNDAY
            )
        }

        val stageStories = StoryWorldRepository.storiesForStage(storyCatalog, stage)
        val featuredStory = stageStories.firstOrNull { it.storyId !in passport.storiesExploredIds }
            ?: stageStories.firstOrNull()
        val storyId = featuredStory?.storyId ?: "story_little_bird"
        val storyTitle = featuredStory?.title ?: "The Little Bird Who Learned to Fly"

        val recommendedRoles = dayPlans.map { it.primaryRole }.distinct()
        val presentationChallenge = when (stage) {
            CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS ->
                "Share 2 happy lines from \"$storyTitle\" with someone you trust at home."
            CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS ->
                "Retell \"$storyTitle\" in 3 steps (Beginning, Middle, End) to AI Audience or family."
            CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS ->
                "Give a 60-second explanation of one idea from \"$storyTitle\" with a clear example."
            CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS ->
                "Present a structured 90-second talk or pitch and answer one follow-up question."
        }

        val offlineList = listOfNotNull(
            featuredStory?.offlineChallenge,
            ClassroomChallengeEngine.suggestOfflinePrompt(stage, targetDomain.label, targetDomain)
        ).distinct()

        val parentSummary = buildString {
            append("${learner.displayName} is practising at ${passport.currentLevel.code} (${passport.currentLevel.title}) ")
            append("in ${stage.title} (${duration.label} flexible goal). ")
            append("This week: ${unifiedReport.weeklyActiveSessionsCount} session(s), ")
            append("${passport.storiesExploredIds.size} story(s) explored, ")
            append("${passport.classroomChallengesConfirmed} real-world challenge(s) confirmed. ")
            append("Role Transfer: ${passport.transferReport.overallStatus.label}.")
        }

        val homeTips = listOf(
            "Ask one curious 'how' or 'why' question after dinner — pause and let them finish without interrupting.",
            "Celebrate effort and clear ideas rather than correcting every tiny grammar slip.",
            "Log a quick Home or Classroom observation in Parent Hub whenever they share a story off-screen."
        )

        return Phase7WeeklyPlan(
            primarySkillGoal = unifiedReport.persistentImprovementGoal,
            targetSkillDomain = targetDomain,
            recommendedRoles = recommendedRoles,
            dailySchedule = dayPlans,
            featuredStoryId = storyId,
            featuredStoryTitle = storyTitle,
            presentationChallenge = presentationChallenge,
            optionalOfflineActivities = offlineList,
            weeklyReflectionPrompt = "Which moment this week felt easiest to talk about, and what is one tiny thing you want to try next week?",
            parentSummary = parentSummary,
            homeSupportTips = homeTips
        )
    }
}
