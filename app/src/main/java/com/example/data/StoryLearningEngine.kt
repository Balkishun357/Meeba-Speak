package com.example.data

/**
 * Five learning modes transforming passive listening into spoken expression.
 * Listening alone NEVER marks a story activity complete.
 */
enum class StoryLearningMode(
    val order: Int,
    val label: String,
    val labelHindi: String,
    val requiresSpeaking: Boolean
) {
    LISTEN(1, "Listen", "सुनें", false),
    UNDERSTAND(2, "Understand", "समझें", false),
    RETELL(3, "Retell", "अपने शब्दों में सुनाएँ", true),
    DISCUSS(4, "Discuss", "AI के साथ चर्चा", true),
    PRESENT(5, "Present", "श्रोताओं के सामने सुनाएँ", true)
}

data class StoryProgressState(
    val storyId: String,
    val completedModes: Set<StoryLearningMode> = emptySet(),
    val rolesDiscussed: Set<AIRoleId> = emptySet(),
    val offlineChallengeShared: Boolean = false
) {
    /** Listening alone is NEVER complete; at least one spoken mode is required. */
    val isSpeakingActivityComplete: Boolean
        get() = completedModes.any { it.requiresSpeaking }

    val completionLabel: String
        get() = when {
            completedModes.size >= 4 && isSpeakingActivityComplete -> "Story Mastered (Multi-Mode)"
            isSpeakingActivityComplete -> "Spoken Expression Done"
            StoryLearningMode.UNDERSTAND in completedModes -> "Ready to Speak & Retell"
            StoryLearningMode.LISTEN in completedModes -> "Listened — Now Retell to Complete!"
            else -> "Not started"
        }
}

data class LearnExplainTeachStep(
    val stepNumber: Int,
    val phaseLabel: String, // Learn, Explain, Teach, Present, Offline
    val roleId: AIRoleId?,
    val instruction: String
)

/**
 * Orchestrates Story World speaking flows and the Learn → Explain → Teach instructional method,
 * reusing the existing multi-role AI engine (ZERO duplicate AI stacks).
 */
object StoryLearningEngine {

    fun markModeCompleted(state: StoryProgressState, mode: StoryLearningMode, roleUsed: AIRoleId? = null): StoryProgressState =
        state.copy(
            completedModes = state.completedModes + mode,
            rolesDiscussed = if (roleUsed != null) state.rolesDiscussed + roleUsed else state.rolesDiscussed
        )

    fun roleLaunchForMode(
        story: StoryRecord,
        mode: StoryLearningMode,
        stage: CurriculumStageConfig.CurriculumStage
    ): Triple<AIRoleId, String, SkillDomainId> {
        val allowed = AIRoleRegistry.stageProfile(stage).availableRoles
        val preferredTemplate = when (mode) {
            StoryLearningMode.RETELL -> story.roleActivityTemplates.firstOrNull { it.roleId == AIRoleId.STORYTELLING_COACH }
            StoryLearningMode.PRESENT -> story.roleActivityTemplates.firstOrNull { it.roleId == AIRoleId.AUDIENCE }
            StoryLearningMode.DISCUSS -> story.roleActivityTemplates.firstOrNull {
                it.roleId in listOf(AIRoleId.FRIEND, AIRoleId.TEACHER, AIRoleId.INTERVIEWER, AIRoleId.MUMMY_QUESTIONER) &&
                    it.roleId in allowed
            }
            else -> null
        }
        val role = when {
            preferredTemplate != null && preferredTemplate.roleId in allowed -> preferredTemplate.roleId
            mode == StoryLearningMode.PRESENT && AIRoleId.AUDIENCE in allowed -> AIRoleId.AUDIENCE
            mode == StoryLearningMode.RETELL && AIRoleId.STORYTELLING_COACH in allowed -> AIRoleId.STORYTELLING_COACH
            AIRoleId.FRIEND in allowed -> AIRoleId.FRIEND
            else -> AIRoleId.COACH
        }
        val objective = preferredTemplate?.prompt
            ?: story.retellingPrompts.firstOrNull()
            ?: story.learningObjectives.firstOrNull()
            ?: "Share ${story.title} clearly in your own words."
        val domain = when (mode) {
            StoryLearningMode.RETELL -> SkillDomainId.S05_STORYTELLING
            StoryLearningMode.PRESENT -> SkillDomainId.S08_PUBLIC_SPEAKING
            StoryLearningMode.DISCUSS -> SkillDomainId.S07_CONVERSATION
            else -> SkillDomainId.S01_SPEAKING_FUNDAMENTALS
        }
        return Triple(role, objective, domain)
    }

    /**
     * Generates the non-repeating Learn → Explain → Teach sequence for concepts
     * like the Water Cycle or Plant Care, keeping Meeba Speak focused on communication.
     */
    fun buildLearnExplainTeachPlan(
        story: StoryRecord,
        stage: CurriculumStageConfig.CurriculumStage
    ): List<LearnExplainTeachStep> {
        val allowed = AIRoleRegistry.stageProfile(stage).availableRoles
        val teacherRole = if (AIRoleId.TEACHER in allowed) AIRoleId.TEACHER else AIRoleId.MUMMY_QUESTIONER
        val friendRole = if (AIRoleId.FRIEND in allowed) AIRoleId.FRIEND else AIRoleId.PAPA_LISTENER
        val interviewerRole = if (AIRoleId.INTERVIEWER in allowed) AIRoleId.INTERVIEWER else AIRoleId.COACH
        val audienceRole = if (AIRoleId.AUDIENCE in allowed) AIRoleId.AUDIENCE else AIRoleId.STORYTELLING_COACH

        return listOf(
            LearnExplainTeachStep(1, "Learn", null, "Listen to the short story explanation of ${story.title}."),
            LearnExplainTeachStep(2, "Check", teacherRole, "Check your key points aloud with ${teacherRole.shortBadge}."),
            LearnExplainTeachStep(3, "Explain", friendRole, "Explain it simply in everyday words to ${friendRole.shortBadge}."),
            LearnExplainTeachStep(4, "Question", interviewerRole, "Answer one 'why' question calmly with ${interviewerRole.shortBadge}."),
            LearnExplainTeachStep(5, "Teach / Present", audienceRole, "Share a short mini-talk with ${audienceRole.shortBadge}."),
            LearnExplainTeachStep(6, "Offline", null, story.offlineChallenge.ifBlank { "Teach one simple part to a trusted family member or classmate." })
        )
    }

    /**
     * Encodes a story completion note safely inside existing CoachSession / EvidenceEntry schemas
     * without requiring Firestore rule modifications.
     */
    fun encodeStoryTag(story: StoryRecord, mode: StoryLearningMode): String =
        "[Story:${story.storyId}|${mode.name}] ${story.title}".take(120)

    fun extractCompletedStoryIds(coachSessions: List<CoachSession>, evidenceEntries: List<EvidenceEntry>): Set<String> {
        val regex = Regex("\\[Story:([a-z0-9_]+)\\|")
        val ids = mutableSetOf<String>()
        coachSessions.forEach { s ->
            regex.find(s.topic)?.groupValues?.getOrNull(1)?.let(ids::add)
        }
        evidenceEntries.forEach { e ->
            regex.find(e.title)?.groupValues?.getOrNull(1)?.let(ids::add)
        }
        return ids
    }
}
