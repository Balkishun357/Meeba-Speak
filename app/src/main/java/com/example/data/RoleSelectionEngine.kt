package com.example.data

/**
 * Selects the best next AI learning role and optional supporting role based on:
 * - learner canonical age stage
 * - current target skill / development priority
 * - recently practised roles (prevents monotonous repetition)
 * - topic & rotation continuity
 */
data class RoleRecommendation(
    val primaryRole: AIRoleId,
    val supportingRole: AIRoleId?,
    val targetSkillDomain: SkillDomainId,
    val reason: String
)

object RoleSelectionEngine {

    /**
     * Picks the best age-appropriate role for the learner's current need while rotating away
     * from the most recently used roles.
     */
    fun selectRole(
        stage: CurriculumStageConfig.CurriculumStage,
        targetSkill: SkillDomainId? = null,
        recentRolesUsed: List<AIRoleId> = emptyList(),
        topicHint: String = "",
        preferredRole: AIRoleId? = null
    ): RoleRecommendation {
        val profile = AIRoleRegistry.stageProfile(stage)
        val allowedDefs = AIRoleRegistry.rolesForStage(stage)
        val inferredSkill = targetSkill ?: inferSkillForTopic(topicHint, stage)

        // Honour explicit preference ONLY if developmentally allowed for this stage.
        if (preferredRole != null && AIRoleRegistry.isRoleAvailableForStage(preferredRole, stage)) {
            val support = pickSupportingRole(preferredRole, allowedDefs, inferredSkill, recentRolesUsed)
            return RoleRecommendation(
                primaryRole = preferredRole,
                supportingRole = support,
                targetSkillDomain = inferredSkill,
                reason = "Selected ${AIRoleRegistry.roleById(preferredRole).title} for ${inferredSkill.label} practice."
            )
        }

        val lastRole = recentRolesUsed.firstOrNull()
        val recentCounts = recentRolesUsed.take(6).groupingBy { it }.eachCount()

        val scored = allowedDefs.map { role ->
            var score = 0
            if (inferredSkill in role.primarySkillDomains) score += 30
            if (topicMatchesRole(topicHint, role)) score += 15
            if (role.id == lastRole) score -= 25
            score -= (recentCounts[role.id] ?: 0) * 8
            // Gentle nudge along canonical progression order when tied
            val orderIdx = profile.roleProgressionOrder.indexOf(role.id)
            if (orderIdx >= 0) score += (profile.roleProgressionOrder.size - orderIdx)
            role to score
        }.sortedByDescending { it.second }

        val primary = scored.first().first
        val support = pickSupportingRole(primary.id, allowedDefs, inferredSkill, recentRolesUsed)

        val reason = buildString {
            append("Chosen for ${profile.academyDisplayName} to practise ${inferredSkill.label}")
            if (primary.id != lastRole && lastRole != null) {
                append(" while rotating from ${AIRoleRegistry.roleById(lastRole).id.shortBadge}")
            }
            append(".")
        }

        return RoleRecommendation(
            primaryRole = primary.id,
            supportingRole = support,
            targetSkillDomain = inferredSkill,
            reason = reason
        )
    }

    /**
     * Selects a multi-role rotation sequence for one shared topic & learning objective
     * so every role builds on the SAME objective from a different communication context.
     */
    fun buildRotationSequence(
        stage: CurriculumStageConfig.CurriculumStage,
        topic: String,
        targetSkill: SkillDomainId? = null,
        maxRoles: Int = 3
    ): List<AIRoleId> {
        val profile = AIRoleRegistry.stageProfile(stage)
        val allowed = profile.availableRoles
        val skill = targetSkill ?: inferSkillForTopic(topic, stage)
        val desiredTemplate = when (stage) {
            CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS -> listOf(
                AIRoleId.PAPA_LISTENER,
                AIRoleId.MUMMY_QUESTIONER,
                AIRoleId.FRIEND,
                AIRoleId.COACH
            )
            CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS -> listOf(
                AIRoleId.FRIEND,
                AIRoleId.TEACHER,
                AIRoleId.INTERVIEWER,
                AIRoleId.AUDIENCE
            )
            CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS -> when (skill) {
                SkillDomainId.S09_PERSUASION, SkillDomainId.S10_LEADERSHIP -> listOf(
                    AIRoleId.TEACHER,
                    AIRoleId.DEBATE_PARTNER,
                    AIRoleId.AUDIENCE
                )
                else -> listOf(
                    AIRoleId.FRIEND,
                    AIRoleId.TEACHER,
                    AIRoleId.INTERVIEWER,
                    AIRoleId.AUDIENCE
                )
            }
            CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS -> when (skill) {
                SkillDomainId.S09_PERSUASION -> listOf(
                    AIRoleId.COACH,
                    AIRoleId.DEBATE_PARTNER,
                    AIRoleId.AUDIENCE
                )
                else -> listOf(
                    AIRoleId.INTERVIEWER,
                    AIRoleId.AUDIENCE,
                    AIRoleId.DEBATE_PARTNER,
                    AIRoleId.COACH
                )
            }
        }
        return desiredTemplate.filter { it in allowed }.distinct().take(maxRoles.coerceIn(1, 4))
    }

    private fun pickSupportingRole(
        primary: AIRoleId,
        allowedDefs: List<AIRoleDefinition>,
        skill: SkillDomainId,
        recentRolesUsed: List<AIRoleId>
    ): AIRoleId? {
        return allowedDefs
            .filter { it.id != primary }
            .sortedByDescending { role ->
                var s = 0
                if (skill in role.primarySkillDomains) s += 15
                if (role.id == AIRoleId.AUDIENCE && primary != AIRoleId.AUDIENCE) s += 8
                if (role.id == AIRoleId.COACH) s += 4
                if (role.id == recentRolesUsed.firstOrNull()) s -= 5
                s
            }
            .firstOrNull()
            ?.id
    }

    private fun inferSkillForTopic(
        topic: String,
        stage: CurriculumStageConfig.CurriculumStage
    ): SkillDomainId {
        if (topic.isNotBlank()) {
            val hits = SkillDomainId.fromSkillText(topic)
            if (hits.isNotEmpty()) {
                val filtered = if (stage == CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS) {
                    hits.filter { it != SkillDomainId.S09_PERSUASION && it != SkillDomainId.S10_LEADERSHIP }
                } else {
                    hits.toList()
                }
                filtered.firstOrNull()?.let { return it }
            }
        }
        return when (stage) {
            CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS -> SkillDomainId.S01_SPEAKING_FUNDAMENTALS
            CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS -> SkillDomainId.S05_STORYTELLING
            CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS -> SkillDomainId.S06_THINKING
            CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS -> SkillDomainId.S08_PUBLIC_SPEAKING
        }
    }

    private fun topicMatchesRole(topic: String, role: AIRoleDefinition): Boolean {
        val lower = topic.lowercase()
        if (lower.isBlank()) return false
        return when (role.id) {
            AIRoleId.PAPA_LISTENER -> listOf("day", "home", "weekend", "family", "story").any { it in lower }
            AIRoleId.MUMMY_QUESTIONER -> listOf("why", "how", "curious", "food", "rain").any { it in lower }
            AIRoleId.FRIEND -> listOf("game", "school", "book", "cartoon", "play", "cricket").any { it in lower }
            AIRoleId.TEACHER -> listOf("subject", "science", "plant", "explain", "concept", "planet").any { it in lower }
            AIRoleId.INTERVIEWER -> listOf("interview", "introduc", "club", "goal", "about me").any { it in lower }
            AIRoleId.AUDIENCE -> listOf("present", "talk", "pitch", "speech", "stage", "show").any { it in lower }
            AIRoleId.DEBATE_PARTNER -> listOf("debate", "vs", "should", "argue", "opinion", "agree").any { it in lower }
            AIRoleId.COACH -> listOf("mission", "coach", "skill", "practice", "fluency").any { it in lower }
            AIRoleId.STORYTELLING_COACH -> listOf("story", "tale", "retell", "bird", "character", "kahani", "adventure").any { it in lower }
        }
    }
}
