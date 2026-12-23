package com.example.data

import java.util.Calendar

/**
 * Core 5-step Daily Voice Journey cycle for Meeba Speak Phase 7.
 * Children move naturally from listening to real-world sharing — with zero streak anxiety
 * and zero requirement to talk to every AI role on the same day.
 */
enum class JourneyStepType(
    val order: Int,
    val label: String,
    val labelHindi: String,
    val shortPrompt: String
) {
    LISTEN(1, "Listen", "सुनें", "Hear a short prompt or story"),
    THINK(2, "Think", "सोचें", "Pick your main idea"),
    SPEAK(3, "Speak", "बोलें", "Say it out loud in your own words"),
    EXPLAIN(4, "Explain", "समझाएँ", "Give one clear reason or example"),
    SHARE(5, "Share", "साझा करें", "Try an optional real-world moment");
}

enum class WeekdaySlot(val calendarDay: Int, val label: String, val labelHindi: String, val defaultRole: AIRoleId, val defaultFocus: SkillDomainId, val defaultGoal: String) {
    MONDAY(Calendar.MONDAY, "Mon", "सोम", AIRoleId.COACH, SkillDomainId.S01_SPEAKING_FUNDAMENTALS, "Speaking fundamentals"),
    TUESDAY(Calendar.TUESDAY, "Tue", "मंगल", AIRoleId.FRIEND, SkillDomainId.S07_CONVERSATION, "Natural conversation & turn-taking"),
    WEDNESDAY(Calendar.WEDNESDAY, "Wed", "बुध", AIRoleId.TEACHER, SkillDomainId.S06_THINKING, "Explain something learned"),
    THURSDAY(Calendar.THURSDAY, "Thu", "गुरु", AIRoleId.PAPA_LISTENER, SkillDomainId.S05_STORYTELLING, "Storytelling & elaboration"),
    FRIDAY(Calendar.FRIDAY, "Fri", "शुक्र", AIRoleId.INTERVIEWER, SkillDomainId.S06_THINKING, "Spontaneous thinking & answers"),
    SATURDAY(Calendar.SATURDAY, "Sat", "शनि", AIRoleId.AUDIENCE, SkillDomainId.S08_PUBLIC_SPEAKING, "Speech & presentation"),
    SUNDAY(Calendar.SUNDAY, "Sun", "रवि", AIRoleId.STORYTELLING_COACH, SkillDomainId.S05_STORYTELLING, "Optional family challenge & weekly reflection");

    companion object {
        fun fromCalendarDay(day: Int): WeekdaySlot =
            entries.firstOrNull { it.calendarDay == day } ?: MONDAY
    }
}

data class DailyDurationTarget(
    val stage: CurriculumStageConfig.CurriculumStage,
    val minMinutes: Int,
    val maxMinutes: Int,
    val label: String,
    val flexibilityNote: String
)

data class JourneyStepPlan(
    val type: JourneyStepType,
    val roleId: AIRoleId?, // null for non-AI steps (e.g. THINK or real-world SHARE)
    val instruction: String,
    val instructionHindi: String,
    val estimatedMinutes: Int,
    val optional: Boolean = false
)

data class DailyRoleAssignment(
    val weekday: WeekdaySlot,
    val primaryRole: AIRoleId,
    val supportingRole: AIRoleId?,
    val focusDomain: SkillDomainId,
    val themeTitle: String,
    val adaptedForSkillNeed: Boolean,
    val rationale: String
)

data class DailyVoiceJourney(
    val dateLabel: String,
    val stage: CurriculumStageConfig.CurriculumStage,
    val durationTarget: DailyDurationTarget,
    val roleAssignment: DailyRoleAssignment,
    val steps: List<JourneyStepPlan>,
    val isOptionalReflectionDay: Boolean,
    val completionRule: String,
    val pauseAndSkipNote: String = "Pause, skip, repeat, or finish early anytime — zero penalty, zero missed-day backlog."
)

/**
 * Coordinates the LISTEN -> THINK -> SPEAK -> EXPLAIN -> SHARE daily communication habit
 * and intelligent (non-mechanical) weekly role rotation across all 9 AI learning roles.
 */
object DailyVoiceJourneyCoordinator {

    fun durationTargetFor(stage: CurriculumStageConfig.CurriculumStage): DailyDurationTarget = when (stage) {
        CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS -> DailyDurationTarget(
            stage = stage,
            minMinutes = 5,
            maxMinutes = 8,
            label = "5–8 min",
            flexibilityNote = "Short, playful recommendation — stop early anytime."
        )
        CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS -> DailyDurationTarget(
            stage = stage,
            minMinutes = 10,
            maxMinutes = 15,
            label = "10–15 min",
            flexibilityNote = "Flexible target — pick one primary role each day."
        )
        CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS -> DailyDurationTarget(
            stage = stage,
            minMinutes = 15,
            maxMinutes = 20,
            label = "15–20 min",
            flexibilityNote = "Flexible target focused on quality speaking, not screen time."
        )
        CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS -> DailyDurationTarget(
            stage = stage,
            minMinutes = 20,
            maxMinutes = 25,
            label = "20–25 min",
            flexibilityNote = "Flexible target — never required to visit every AI role daily."
        )
    }

    /**
     * Resolves today's primary + optional supporting role using the weekly rhythm,
     * age-gating, AND adaptive override when a learner needs extra skill practice.
     */
    fun assignRoleForDay(
        stage: CurriculumStageConfig.CurriculumStage,
        weekday: WeekdaySlot,
        priorityWeakDomain: SkillDomainId? = null,
        needsRepeatedSkillPractice: Boolean = false,
        recentRolesUsed: List<AIRoleId> = emptyList()
    ): DailyRoleAssignment {
        val allowed = AIRoleRegistry.stageProfile(stage).availableRoles

        // Adaptive override: do NOT mechanically rotate away if learner needs extra support on one skill.
        if (needsRepeatedSkillPractice && priorityWeakDomain != null && weekday != WeekdaySlot.SUNDAY) {
            val skillRole = bestRoleForDomain(priorityWeakDomain, allowed, recentRolesUsed)
            val support = pickSupportingRole(skillRole, stage, allowed)
            return DailyRoleAssignment(
                weekday = weekday,
                primaryRole = skillRole,
                supportingRole = support,
                focusDomain = priorityWeakDomain,
                themeTitle = "Extra Practice: ${priorityWeakDomain.label}",
                adaptedForSkillNeed = true,
                rationale = "Staying with ${AIRoleRegistry.roleById(skillRole).id.shortBadge} today for extra gentle practice on ${priorityWeakDomain.label} instead of switching mechanically."
            )
        }

        // Default rhythm adapted to stage age-gating
        val preferred = if (weekday == WeekdaySlot.THURSDAY && recentRolesUsed.firstOrNull() == AIRoleId.PAPA_LISTENER) {
            AIRoleId.MUMMY_QUESTIONER
        } else {
            weekday.defaultRole
        }

        val resolvedPrimary = when {
            preferred in allowed -> preferred
            weekday == WeekdaySlot.WEDNESDAY -> listOf(AIRoleId.MUMMY_QUESTIONER, AIRoleId.STORYTELLING_COACH, AIRoleId.COACH).first { it in allowed }
            weekday == WeekdaySlot.FRIDAY -> listOf(AIRoleId.MUMMY_QUESTIONER, AIRoleId.FRIEND, AIRoleId.COACH).first { it in allowed }
            weekday == WeekdaySlot.SATURDAY -> listOf(AIRoleId.PAPA_LISTENER, AIRoleId.STORYTELLING_COACH, AIRoleId.COACH).first { it in allowed }
            weekday == WeekdaySlot.THURSDAY -> listOf(AIRoleId.STORYTELLING_COACH, AIRoleId.FRIEND, AIRoleId.COACH).first { it in allowed }
            else -> AIRoleId.COACH
        }

        val supporting = if (weekday == WeekdaySlot.SUNDAY) null else pickSupportingRole(resolvedPrimary, stage, allowed)

        val focusDomain = if (priorityWeakDomain != null && priorityWeakDomain in AIRoleRegistry.roleById(resolvedPrimary).primarySkillDomains) {
            priorityWeakDomain
        } else {
            weekday.defaultFocus
        }

        val rationale = if (resolvedPrimary != weekday.defaultRole && preferred != AIRoleId.MUMMY_QUESTIONER) {
            "Age-adapted from ${weekday.defaultRole.shortBadge} to ${resolvedPrimary.shortBadge} for ${stage.title} (${stage.displayRange})."
        } else {
            "${weekday.label} focus: ${weekday.defaultGoal} with ${resolvedPrimary.shortBadge}."
        }

        return DailyRoleAssignment(
            weekday = weekday,
            primaryRole = resolvedPrimary,
            supportingRole = supporting,
            focusDomain = focusDomain,
            themeTitle = weekday.defaultGoal,
            adaptedForSkillNeed = false,
            rationale = rationale
        )
    }

    fun buildDailyJourney(
        learner: LearnerProfile,
        weekday: WeekdaySlot = WeekdaySlot.fromCalendarDay(Calendar.getInstance().get(Calendar.DAY_OF_WEEK)),
        priorityWeakDomain: SkillDomainId? = null,
        needsRepeatedSkillPractice: Boolean = false,
        recentRolesUsed: List<AIRoleId> = emptyList(),
        availableMinutes: Int? = null,
        dateLabel: String = "Today"
    ): DailyVoiceJourney {
        val stage = CurriculumStageConfig.stageForBand(learner.ageBand)
        val target = durationTargetFor(stage)
        val assignment = assignRoleForDay(
            stage = stage,
            weekday = weekday,
            priorityWeakDomain = priorityWeakDomain,
            needsRepeatedSkillPractice = needsRepeatedSkillPractice,
            recentRolesUsed = recentRolesUsed
        )

        val budget = (availableMinutes ?: target.minMinutes).coerceIn(4, target.maxMinutes)
        val listenMin = if (budget <= 6) 1 else 2
        val speakMin = ((budget - listenMin) / 2).coerceAtLeast(2)
        val explainMin = (budget - listenMin - speakMin).coerceAtLeast(1)

        val isSunday = weekday == WeekdaySlot.SUNDAY
        val steps = listOf(
            JourneyStepPlan(
                type = JourneyStepType.LISTEN,
                roleId = assignment.primaryRole,
                instruction = "Hear one short prompt or story snippet.",
                instructionHindi = "एक छोटी बात या कहानी ध्यान से सुनें।",
                estimatedMinutes = listenMin
            ),
            JourneyStepPlan(
                type = JourneyStepType.THINK,
                roleId = null,
                instruction = "Take 10 calm seconds to pick your main idea.",
                instructionHindi = "10 सेकंड शांत सोचें — मुख्य बात चुनें।",
                estimatedMinutes = 1
            ),
            JourneyStepPlan(
                type = JourneyStepType.SPEAK,
                roleId = assignment.primaryRole,
                instruction = "Speak naturally with ${assignment.primaryRole.shortBadge} in English, Hindi, or Hinglish.",
                instructionHindi = "${assignment.primaryRole.displayNameHindi} के साथ अपने शब्दों में बोलें।",
                estimatedMinutes = speakMin
            ),
            JourneyStepPlan(
                type = JourneyStepType.EXPLAIN,
                roleId = assignment.supportingRole ?: assignment.primaryRole,
                instruction = "Add one clear 'because / kyunki' reason or example.",
                instructionHindi = "एक साफ़ कारण या उदाहरण जोड़ें।",
                estimatedMinutes = explainMin,
                optional = budget <= 6
            ),
            JourneyStepPlan(
                type = JourneyStepType.SHARE,
                roleId = null,
                instruction = if (isSunday) "Optional weekly reflection & family speaking moment."
                else "Optional: share one idea aloud with a trusted person today.",
                instructionHindi = "वैकल्पिक: परिवार के किसी भरोसेमंद सदस्य या दोस्त के साथ एक बात साझा करें।",
                estimatedMinutes = 2,
                optional = true
            )
        )

        return DailyVoiceJourney(
            dateLabel = dateLabel,
            stage = stage,
            durationTarget = target,
            roleAssignment = assignment,
            steps = steps,
            isOptionalReflectionDay = isSunday,
            completionRule = "Complete at least one spoken turn — you can pause, skip, or finish early anytime without penalty."
        )
    }

    private fun bestRoleForDomain(
        domain: SkillDomainId,
        allowed: List<AIRoleId>,
        recentRolesUsed: List<AIRoleId>
    ): AIRoleId {
        val candidates = allowed.filter { domain in AIRoleRegistry.roleById(it).primarySkillDomains }
        if (candidates.isEmpty()) return AIRoleId.COACH
        return candidates.firstOrNull { it !in recentRolesUsed.take(1) } ?: candidates.first()
    }

    private fun pickSupportingRole(
        primary: AIRoleId,
        stage: CurriculumStageConfig.CurriculumStage,
        allowed: List<AIRoleId>
    ): AIRoleId? {
        if (stage == CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS) {
            // Keep sessions light for 4–6; only pair occasionally with a warm listener/story coach.
            return listOf(AIRoleId.PAPA_LISTENER, AIRoleId.STORYTELLING_COACH)
                .firstOrNull { it in allowed && it != primary }
        }
        val preferredPair = when (primary) {
            AIRoleId.COACH -> AIRoleId.FRIEND
            AIRoleId.STORYTELLING_COACH -> AIRoleId.AUDIENCE
            AIRoleId.TEACHER -> AIRoleId.FRIEND
            AIRoleId.FRIEND -> AIRoleId.MUMMY_QUESTIONER
            AIRoleId.PAPA_LISTENER -> AIRoleId.MUMMY_QUESTIONER
            AIRoleId.MUMMY_QUESTIONER -> AIRoleId.PAPA_LISTENER
            AIRoleId.INTERVIEWER -> AIRoleId.COACH
            AIRoleId.AUDIENCE -> AIRoleId.COACH
            AIRoleId.DEBATE_PARTNER -> AIRoleId.INTERVIEWER
        }
        return preferredPair.takeIf { it in allowed && it != primary }
    }
}
