package com.example.data

/**
 * Daily Multi-Role Mission orchestration, Role Rotation continuity, and Weekly Learning Plan.
 *
 * Guarantees:
 * - ONE primary learning objective per mission (no overload).
 * - Roles rotate across the SAME learning objective with NON-REPEATING questions.
 * - Never forces mid-answer role switching.
 * - Pause, skip, repeat, or finish early with zero punishment.
 * - Offline challenges are safe, optional, and parent-appropriate.
 */
data class MultiRoleMission(
    val id: String,
    val title: String,
    val titleHindi: String,
    val topic: String,
    val curriculumLevel: CurriculumLevelId,
    val learningObjective: String,
    val targetSkillDomain: SkillDomainId,
    val primaryRole: AIRoleId,
    val supportingRole: AIRoleId?,
    val scenario: String,
    val prompts: List<String>,
    val speakingTask: String,
    val successCriteria: String,
    val offlineChallenge: String,
    val estimatedMinutes: Int,
    val completionRequirements: String,
    val stage: CurriculumStageConfig.CurriculumStage,
    val selectionRationale: String,
    val language: String,
    val rubricId: String,
    val sourceMissionId: String? = null
) {
    /** Converts seamlessly into the existing ChildMissionPlan for MissionPlayer / SpeakingStudio. */
    fun toChildMissionPlan(): ChildMissionPlan = ChildMissionPlan(
        id = id,
        title = title,
        titleHindi = titleHindi,
        academy = "${AIRoleRegistry.roleById(primaryRole).id.shortBadge} • ${curriculumLevel.title}",
        targetSkill = targetSkillDomain.label,
        language = language,
        estimatedMinutes = estimatedMinutes,
        rubricId = rubricId,
        sourceMissionId = sourceMissionId,
        objective = learningObjective,
        whyItMatters = selectionRationale,
        instructions = scenario,
        instructionsHindi = titleHindi,
        exampleText = prompts.firstOrNull().orEmpty(),
        prepChecklist = listOf(
            "Find a quiet spot",
            "Take one calm breath",
            "Remember you can pause, skip, or retry anytime"
        ),
        sampleStructure = listOf("Start / शुरुआत", "Main idea / मुख्य बात", "Wrap up / समापन"),
        guidingQuestions = prompts,
        celebrationNote = "Nice effort completing your ${AIRoleRegistry.roleById(primaryRole).id.shortBadge} practice!",
        nextActivityHint = supportingRole?.let {
            "Try the same idea next with ${AIRoleRegistry.roleById(it).id.shortBadge}, or try the offline challenge!"
        } ?: offlineChallenge,
        stage = stage
    )
}

data class RoleRotationStep(
    val stepNumber: Int,
    val roleId: AIRoleId?, // null represents the safe optional real-world offline challenge
    val label: String,
    val contextDescription: String,
    val uniqueQuestion: String,
    val completed: Boolean = false
)

data class RoleRotationPlan(
    val topic: String,
    val learningObjective: String,
    val targetSkillDomain: SkillDomainId,
    val stage: CurriculumStageConfig.CurriculumStage,
    val steps: List<RoleRotationStep>
)

data class WeeklyLearningPlan(
    val weekFocusObjective: String,
    val targetSkillDomain: SkillDomainId,
    val currentLevel: CurriculumLevelId,
    val rotationPlan: RoleRotationPlan,
    val weeklyChallengeTitle: String,
    val weeklyChallengePrompt: String,
    val recommendedFamilyParticipation: String,
    val estimatedTotalMinutes: Int
)

object MultiRoleMissionCoordinator {

    private data class TopicTemplate(
        val topic: String,
        val title: String,
        val titleHindi: String,
        val objective: String,
        val skillDomain: SkillDomainId,
        val scenario: String,
        val speakingTask: String,
        val offlineChallenge: String,
        val roleQuestions: Map<AIRoleId, String>,
        val stages: Set<CurriculumStageConfig.CurriculumStage>
    )

    private val templates: List<TopicTemplate> = listOf(
        TopicTemplate(
            topic = "My School",
            title = "My School, Four Ways",
            titleHindi = "मेरा स्कूल — अलग-अलग अंदाज़ में",
            objective = "Explain what makes your school day interesting using clear details.",
            skillDomain = SkillDomainId.S01_SPEAKING_FUNDAMENTALS,
            scenario = "Talk about one favourite part of school (a class, break time, or activity) — never share private school contact details or full address.",
            speakingTask = "Share 2–4 clear sentences about your favourite school moment and one reason you enjoy it.",
            offlineChallenge = "Share your favourite school moment from this week with a trusted family member.",
            roleQuestions = mapOf(
                AIRoleId.COACH to "What is one thing at school you want to describe clearly today?",
                AIRoleId.PAPA_LISTENER to "Tell me about one happy moment from your school day.",
                AIRoleId.MUMMY_QUESTIONER to "Why is that part of school your favourite?",
                AIRoleId.FRIEND to "If I visited your break time, which fun game would we play first?",
                AIRoleId.TEACHER to "How would you explain your favourite school subject to a younger kid?",
                AIRoleId.INTERVIEWER to "What unexpected activity makes your school special compared to others?",
                AIRoleId.AUDIENCE to "Can you give a 30-second mini-talk introducing the best part of school?",
                AIRoleId.DEBATE_PARTNER to "Should schools spend more time on projects than written tests, and why?"
            ),
            stages = CurriculumStageConfig.CurriculumStage.entries.toSet()
        ),
        TopicTemplate(
            topic = "A Memorable Rainy Day",
            title = "Rainy Day Story",
            titleHindi = "बारिश के दिन की कहानी",
            objective = "Sequence a short personal or imagined story with a clear beginning, middle, and ending.",
            skillDomain = SkillDomainId.S05_STORYTELLING,
            scenario = "Picture clouds gathering, a puddle or paper boat, and what happened at the end.",
            speakingTask = "Tell a short 3-part story using linking words like First, Then, and Finally.",
            offlineChallenge = "Retell your rainy-day story over chai or dinner to someone in your family.",
            roleQuestions = mapOf(
                AIRoleId.COACH to "What are the three short steps of your rainy-day story?",
                AIRoleId.PAPA_LISTENER to "What happened right after the first raindrops started?",
                AIRoleId.MUMMY_QUESTIONER to "How did everyone stay happy or solve a tiny surprise in the rain?",
                AIRoleId.FRIEND to "What snack or game makes a rainy afternoon the most fun for you?",
                AIRoleId.TEACHER to "How would you explain why rain clouds form in two simple sentences?",
                AIRoleId.INTERVIEWER to "If you had to film one scene from your rainy day, which scene would it be?",
                AIRoleId.AUDIENCE to "Open your story with one exciting line so your listeners lean in!",
                AIRoleId.DEBATE_PARTNER to "Do rainy days help creativity more than sunny days? Give one example."
            ),
            stages = CurriculumStageConfig.CurriculumStage.entries.toSet()
        ),
        TopicTemplate(
            topic = "My Favourite Hobby",
            title = "Explain What You Love",
            titleHindi = "अपना पसंदीदा शौक समझाओ",
            objective = "Organise an everyday explanation into Idea → How it works → Why it matters.",
            skillDomain = SkillDomainId.S06_THINKING,
            scenario = "Pick one hobby you enjoy — cricket, drawing, music, reading, cooking, or coding.",
            speakingTask = "Explain your hobby so someone who has never tried it can picture it clearly.",
            offlineChallenge = "Teach one tiny tip from your hobby to a parent or sibling.",
            roleQuestions = mapOf(
                AIRoleId.COACH to "What is the main skill or joy inside your hobby?",
                AIRoleId.PAPA_LISTENER to "What do you enjoy most when you spend time on it?",
                AIRoleId.MUMMY_QUESTIONER to "How did you learn to get better at it step by step?",
                AIRoleId.FRIEND to "If we tried your hobby together for 10 minutes, where would we start?",
                AIRoleId.TEACHER to "What are the two most important steps a beginner should know?",
                AIRoleId.INTERVIEWER to "Tell me about one tricky moment in your hobby and how you handled it.",
                AIRoleId.AUDIENCE to "Close your mini-talk by inviting your audience to try one simple step.",
                AIRoleId.DEBATE_PARTNER to "Is it better to practise one hobby deeply or try many different ones?"
            ),
            stages = CurriculumStageConfig.CurriculumStage.entries.toSet()
        ),
        TopicTemplate(
            topic = "Protecting Clean Water",
            title = "Ideas That Help Everyone",
            titleHindi = "साफ़ पानी — सबकी ज़िम्मेदारी",
            objective = "Share a clear viewpoint supported by one practical real-life example.",
            skillDomain = SkillDomainId.S09_PERSUASION,
            scenario = "Think about small everyday ways families and students can save water.",
            speakingTask = "State one simple idea to save water and explain why it works.",
            offlineChallenge = "Spot one easy water-saving habit at home and discuss it with a parent.",
            roleQuestions = mapOf(
                AIRoleId.COACH to "What is your single clearest message about saving water?",
                AIRoleId.FRIEND to "What small water habit have you noticed people forgetting at home?",
                AIRoleId.TEACHER to "How would you explain why clean water matters to younger students?",
                AIRoleId.INTERVIEWER to "If you led a 5-minute school campaign, what action would you pick first?",
                AIRoleId.AUDIENCE to "Give a crisp opening, one example, and a memorable closing line on saving water.",
                AIRoleId.DEBATE_PARTNER to "Should saving water rely more on personal habits or better rules and technology?"
            ),
            stages = setOf(
                CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS,
                CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS,
                CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS
            )
        ),
        TopicTemplate(
            topic = "Introduce Yourself",
            title = "Calm Self-Introduction",
            titleHindi = "अपना शांत परिचय",
            objective = "Introduce yourself clearly with your name, one interest, and one fun fact (no private details).",
            skillDomain = SkillDomainId.S08_PUBLIC_SPEAKING,
            scenario = "Imagine meeting a new group at school or a club. Share safe, friendly highlights only — no address, phone, or passwords.",
            speakingTask = "Deliver a crisp 20–40 second self-introduction with a friendly opening and closing.",
            offlineChallenge = "Practise your short self-introduction in front of a trusted family member.",
            roleQuestions = mapOf(
                AIRoleId.COACH to "What two safe things would you like listeners to remember about you?",
                AIRoleId.PAPA_LISTENER to "What makes you smile when you meet someone new?",
                AIRoleId.MUMMY_QUESTIONER to "Why did you pick that interest to share first?",
                AIRoleId.FRIEND to "Hey, nice to meet you — what do you like doing in free time?",
                AIRoleId.TEACHER to "How could you make your opening line sound clear and welcoming?",
                AIRoleId.INTERVIEWER to "Could you introduce yourself in 30 seconds and mention one thing you want to learn?",
                AIRoleId.AUDIENCE to "Welcome to the stage — share your introduction and end with a thank you!",
                AIRoleId.DEBATE_PARTNER to "Should introductions focus more on achievements or on what you are curious about?"
            ),
            stages = CurriculumStageConfig.CurriculumStage.entries.toSet()
        )
    )

    fun buildDailyMission(
        learner: LearnerProfile,
        currentLevel: CurriculumLevelId,
        recentRolesUsed: List<AIRoleId>,
        prioritySkillDomain: SkillDomainId? = null,
        completedCount: Int = 0,
        existingMissions: List<DailyMission> = emptyList()
    ): MultiRoleMission {
        val stage = CurriculumStageConfig.stageForBand(learner.ageBand)
        val stageProfile = AIRoleRegistry.stageProfile(stage)

        // Respect parent-created active daily mission if one exists and passed safety.
        val parentActive = existingMissions.firstOrNull { !it.completed && it.safetyPassed }
        if (parentActive != null) {
            val inferredDomain = SkillDomainId.fromSkillText(parentActive.targetSkill).first()
            val rolePick = RoleSelectionEngine.selectRole(
                stage = stage,
                targetSkill = inferredDomain,
                recentRolesUsed = recentRolesUsed,
                topicHint = parentActive.title
            )
            val duration = Regex("\\d+").find(parentActive.duration)?.value?.toIntOrNull()
                ?.coerceIn(stageProfile.minDurationMinutes, stageProfile.maxDurationMinutes)
                ?: stageProfile.minDurationMinutes
            return MultiRoleMission(
                id = "mr_parent_${parentActive.id}",
                title = parentActive.title.ifBlank { "Today's Mission" },
                titleHindi = "",
                topic = parentActive.title.ifBlank { "Daily Speaking" },
                curriculumLevel = currentLevel,
                learningObjective = parentActive.objective.ifBlank { "Practise one focused speaking skill clearly." },
                targetSkillDomain = inferredDomain,
                primaryRole = rolePick.primaryRole,
                supportingRole = rolePick.supportingRole,
                scenario = parentActive.instructions,
                prompts = parentActive.guidingQuestions.ifEmpty {
                    listOf("What is the main idea you want to share?", "Can you add one short example?")
                },
                speakingTask = parentActive.practiceTarget.ifBlank { "Share a short response in your own words." },
                successCriteria = parentActive.completionCriteria.ifBlank { "Share at least one clear thought related to the prompt." },
                offlineChallenge = parentActive.optionalParentActivity.ifBlank {
                    stageProfile.offlineChallengeExamples.first()
                },
                estimatedMinutes = duration,
                completionRequirements = "Complete the turn-by-turn practice or Studio clip — pause or skip anytime.",
                stage = stage,
                selectionRationale = "Parent-assigned mission paired with ${AIRoleRegistry.roleById(rolePick.primaryRole).id.shortBadge}.",
                language = parentActive.language.ifBlank { learner.preferredLanguage },
                rubricId = CurriculumStageConfig.rubricIdForStorageBand(learner.ageBand, parentActive.targetSkill, parentActive.rubricId),
                sourceMissionId = parentActive.id
            )
        }

        val matchingTemplates = templates.filter { stage in it.stages }
        val pool = matchingTemplates.ifEmpty { templates }
        val interestHint = learner.interests.firstOrNull()?.lowercase().orEmpty()
        val interestMatch = if (interestHint.isNotBlank()) {
            pool.firstOrNull {
                it.topic.lowercase().contains(interestHint) ||
                    it.scenario.lowercase().contains(interestHint)
            }
        } else null
        val skillMatch = if (prioritySkillDomain != null) {
            pool.firstOrNull { it.skillDomain == prioritySkillDomain }
        } else null
        val seed = (completedCount + learner.displayName.length) % pool.size
        val picked = skillMatch ?: interestMatch ?: pool[seed]

        val roleRec = RoleSelectionEngine.selectRole(
            stage = stage,
            targetSkill = prioritySkillDomain ?: picked.skillDomain,
            recentRolesUsed = recentRolesUsed,
            topicHint = picked.topic
        )
        val primaryDef = AIRoleRegistry.roleById(roleRec.primaryRole)
        val primaryQuestion = picked.roleQuestions[roleRec.primaryRole]
            ?: "Tell me one interesting thought about ${picked.topic}."
        val supportQuestion = roleRec.supportingRole?.let { picked.roleQuestions[it] }
        val prompts = listOfNotNull(primaryQuestion, supportQuestion?.takeIf { it != primaryQuestion })

        return MultiRoleMission(
            id = "mr_${stage.id}_${picked.topic.lowercase().replace(Regex("[^a-z0-9]+"), "_")}_${roleRec.primaryRole.code.lowercase()}",
            title = picked.title,
            titleHindi = picked.titleHindi,
            topic = picked.topic,
            curriculumLevel = currentLevel,
            learningObjective = picked.objective,
            targetSkillDomain = roleRec.targetSkillDomain,
            primaryRole = roleRec.primaryRole,
            supportingRole = roleRec.supportingRole,
            scenario = picked.scenario,
            prompts = prompts,
            speakingTask = picked.speakingTask,
            successCriteria = "Share 1–2 clear thoughts on \"${picked.topic}\" aligned to ${roleRec.targetSkillDomain.label}.",
            offlineChallenge = picked.offlineChallenge,
            estimatedMinutes = primaryDef.defaultDurationMinutes.coerceIn(
                stageProfile.minDurationMinutes,
                stageProfile.maxDurationMinutes
            ),
            completionRequirements = "Try ${primaryDef.minQuestions} short turns with ${primaryDef.id.shortBadge} or record in Studio. You can pause, skip, or finish early anytime.",
            stage = stage,
            selectionRationale = roleRec.reason,
            language = learner.preferredLanguage,
            rubricId = CurriculumStageConfig.rubricIdForStorageBand(learner.ageBand, roleRec.targetSkillDomain.label)
        )
    }

    /**
     * Builds an intelligent multi-role rotation sequence around ONE shared topic and objective.
     * Guarantees zero duplicate questions across roles and concludes with a safe offline challenge.
     */
    fun buildRoleRotationPlan(
        stage: CurriculumStageConfig.CurriculumStage,
        topic: String = "My School",
        targetSkillDomain: SkillDomainId? = null,
        completedRoles: Set<AIRoleId> = emptySet(),
        maxAiRoles: Int = 4
    ): RoleRotationPlan {
        val matchedTemplate = templates.firstOrNull {
            it.topic.equals(topic.trim(), ignoreCase = true) && stage in it.stages
        } ?: templates.firstOrNull { stage in it.stages } ?: templates.first()

        val resolvedSkill = targetSkillDomain ?: matchedTemplate.skillDomain
        val roleSequence = RoleSelectionEngine.buildRotationSequence(
            stage = stage,
            topic = matchedTemplate.topic,
            targetSkill = resolvedSkill,
            maxRoles = maxAiRoles
        )

        val usedQuestions = mutableSetOf<String>()
        val steps = mutableListOf<RoleRotationStep>()

        roleSequence.forEachIndexed { idx, roleId ->
            val roleDef = AIRoleRegistry.roleById(roleId)
            val candidate = matchedTemplate.roleQuestions[roleId]
                ?: "From your ${roleDef.id.shortBadge} angle, what is one clear point about ${matchedTemplate.topic}?"
            val uniqueQ = if (usedQuestions.add(candidate.lowercase())) {
                candidate
            } else {
                val alt = "Using a fresh example for ${roleDef.id.shortBadge}, what stands out most about ${matchedTemplate.topic}?"
                usedQuestions.add(alt.lowercase())
                alt
            }
            steps.add(
                RoleRotationStep(
                    stepNumber = idx + 1,
                    roleId = roleId,
                    label = roleDef.id.shortBadge,
                    contextDescription = roleDef.tagline,
                    uniqueQuestion = uniqueQ,
                    completed = roleId in completedRoles
                )
            )
        }

        // Final safe, optional real-world offline challenge
        steps.add(
            RoleRotationStep(
                stepNumber = steps.size + 1,
                roleId = null,
                label = "Offline Challenge",
                contextDescription = "Real-world family practice (optional)",
                uniqueQuestion = matchedTemplate.offlineChallenge,
                completed = false
            )
        )

        return RoleRotationPlan(
            topic = matchedTemplate.topic,
            learningObjective = matchedTemplate.objective,
            targetSkillDomain = resolvedSkill,
            stage = stage,
            steps = steps
        )
    }

    fun buildWeeklyPlan(
        learner: LearnerProfile,
        currentLevel: CurriculumLevelId,
        focusSkill: SkillDomainId,
        completedRolesThisWeek: Set<AIRoleId>,
        topicOverride: String? = null
    ): WeeklyLearningPlan {
        val stage = CurriculumStageConfig.stageForBand(learner.ageBand)
        val levelDef = CommunicationCurriculum.levelById(currentLevel)
        val stageProfile = AIRoleRegistry.stageProfile(stage)
        val chosenTopic = topicOverride?.takeIf { it.isNotBlank() }
            ?: templates.firstOrNull { stage in it.stages && it.skillDomain == focusSkill }?.topic
            ?: templates.firstOrNull { stage in it.stages }?.topic
            ?: "My School"

        val rotation = buildRoleRotationPlan(
            stage = stage,
            topic = chosenTopic,
            targetSkillDomain = focusSkill,
            completedRoles = completedRolesThisWeek,
            maxAiRoles = if (stage == CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS) 3 else 4
        )
        val totalMin = rotation.steps.filter { it.roleId != null }
            .sumOf { AIRoleRegistry.roleById(it.roleId!!).defaultDurationMinutes }
            .coerceAtMost(stageProfile.maxDurationMinutes * 4)

        return WeeklyLearningPlan(
            weekFocusObjective = rotation.learningObjective,
            targetSkillDomain = focusSkill,
            currentLevel = currentLevel,
            rotationPlan = rotation,
            weeklyChallengeTitle = "Weekly Speaking Showcase: ${rotation.topic}",
            weeklyChallengePrompt = "Practise \"${rotation.topic}\" with at least 2 roles, then share your favourite sentence with a trusted family member.",
            recommendedFamilyParticipation = levelDef.offlineHomework,
            estimatedTotalMinutes = totalMin
        )
    }
}
