package com.example.data

import java.util.Calendar

enum class AdaptiveDifficulty(val label: String, val labelHindi: String, val hintPolicy: String) {
    GENTLE("Gentle", "आसान", "Extra hints, shorter turns, warm pacing"),
    BALANCED("Balanced", "संतुलित", "Clear structure, optional hints"),
    STRETCH("Stretch", "चुनौती", "Follow-up reasoning, shorter prep, real-world twist")
}

data class ScheduledDailyMission(
    val id: String,
    val title: String,
    val titleHindi: String,
    val learningObjective: String,
    val primarySkillDomain: SkillDomainId,
    val selectedRole: AIRoleId,
    val supportingRole: AIRoleId?,
    val difficulty: AdaptiveDifficulty,
    val instructions: String,
    val conversationPrompts: List<String>,
    val speakingTask: String,
    val successCriteria: String,
    val durationMinutes: Int,
    val offlineChallenge: String,
    val completionRule: String,
    val adaptationRationale: String,
    val storyIdSuggestion: String? = null,
    val stage: CurriculumStageConfig.CurriculumStage,
    val language: String
) {
    fun toChildMissionPlan(): ChildMissionPlan {
        val isHindi = language.trim().equals("Hindi", ignoreCase = true)
        val isBilingual = language.contains("bilingual", ignoreCase = true) ||
            language.contains("hinglish", ignoreCase = true)
        val modeledExample = when {
            isHindi -> "उदाहरण: पहले मुख्य बात बताएँ, फिर एक छोटा कारण जोड़ें, और अंत में एक साफ़ वाक्य बोलें।"
            isBilingual -> "Example: Pehle main idea bolo, phir 'kyunki' se ek reason do, aur last mein short closing line add karo."
            stage == CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS ->
                "Example: \"I like this because it is fun!\""
            stage == CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS ->
                "Example: \"First I saw it, then something funny happened because…\""
            stage == CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS ->
                "Example: \"My main point is…, for example…, so overall…\""
            else ->
                "Example: \"Here is my core claim, one concrete example supporting it, and the takeaway for listeners.\""
        }
        val structureSteps = when {
            isHindi -> listOf("शुरुआत", "कारण या उदाहरण", "समापन")
            isBilingual -> listOf("Opening / शुरुआत", "Reason / कारण", "Closing / समापन")
            else -> listOf("Opening", "Reason / Example", "Closing")
        }
        return ChildMissionPlan(
            id = id,
            title = title,
            titleHindi = titleHindi,
            academy = "${selectedRole.shortBadge} • ${difficulty.label}",
            targetSkill = primarySkillDomain.label,
            language = language,
            estimatedMinutes = durationMinutes,
            rubricId = CurriculumStageConfig.rubricIdForStorageBand(stage.id, primarySkillDomain.label),
            objective = learningObjective,
            whyItMatters = adaptationRationale,
            instructions = instructions,
            instructionsHindi = if (titleHindi.isNotBlank()) {
                "$titleHindi: ${selectedRole.displayNameHindi} के साथ शांत होकर एक छोटी बात अपने शब्दों में बोलें।"
            } else "",
            exampleText = modeledExample,
            prepChecklist = listOf(
                "Take one calm breath",
                "Speak naturally in Hindi, English, or Hinglish",
                "Pause, skip, or finish early anytime"
            ),
            sampleStructure = structureSteps,
            guidingQuestions = conversationPrompts,
            celebrationNote = "Nice speaking effort with ${selectedRole.shortBadge}!",
            nextActivityHint = supportingRole?.let {
                "Try the same objective next with ${it.shortBadge}, or try the offline challenge."
            } ?: offlineChallenge,
            stage = stage
        )
    }
}

/**
 * Adaptive Daily Mission Scheduler (Phase 7).
 * Selects difficulty, primary/supporting role, story tie-in, and duration dynamically
 * without inferring mastery from completion alone or creating missed-day backlog.
 */
object AdaptiveMissionScheduler {

    fun schedule(
        learner: LearnerProfile,
        currentLevel: CurriculumLevelId,
        missions: List<DailyMission>,
        evaluations: List<SpeechEvaluation>,
        coachSessions: List<CoachSession>,
        evidenceEntries: List<EvidenceEntry>,
        storyInterests: List<String> = learner.interests,
        availableMinutes: Int? = null,
        frustrationReported: Boolean = false,
        weekday: WeekdaySlot = WeekdaySlot.fromCalendarDay(Calendar.getInstance().get(Calendar.DAY_OF_WEEK))
    ): ScheduledDailyMission {
        val stage = CurriculumStageConfig.stageForBand(learner.ageBand)
        val durationTarget = DailyVoiceJourneyCoordinator.durationTargetFor(stage)

        val recentEvals = evaluations.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }.take(3)
        val lowScoreCount = recentEvals.count { eval ->
            val scored = eval.parsedScores().mapNotNull { it.score }
            scored.isNotEmpty() && scored.average() < 2.2
        }
        val strongScoreCount = recentEvals.count { eval ->
            val scored = eval.parsedScores().mapNotNull { it.score }
            scored.size >= 2 && scored.average() >= 3.2
        }

        val difficulty = when {
            frustrationReported -> AdaptiveDifficulty.GENTLE
            lowScoreCount >= 2 -> AdaptiveDifficulty.GENTLE
            strongScoreCount >= 2 && evaluations.size >= 3 -> AdaptiveDifficulty.STRETCH
            stage == CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS -> AdaptiveDifficulty.GENTLE
            else -> AdaptiveDifficulty.BALANCED
        }

        val priorityWeakText = evaluations
            .flatMap { it.parsedImprovements() }
            .map { it.targetSkill.trim() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key
        val priorityWeakDomain = priorityWeakText?.let { SkillDomainId.fromSkillText(it).first() }
        val needsRepeatedPractice = lowScoreCount >= 1 || frustrationReported

        val recentRoles = coachSessions
            .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            .map { AIRoleRegistry.decodeRoleFromCoachSession(it) }

        val journey = DailyVoiceJourneyCoordinator.buildDailyJourney(
            learner = learner,
            weekday = weekday,
            priorityWeakDomain = priorityWeakDomain,
            needsRepeatedSkillPractice = needsRepeatedPractice,
            recentRolesUsed = recentRoles,
            availableMinutes = availableMinutes
        )

        val primaryRole = journey.roleAssignment.primaryRole
        val roleDef = AIRoleRegistry.roleById(primaryRole)
        val primarySkill = journey.roleAssignment.focusDomain

        val baseDuration = when {
            frustrationReported -> durationTarget.minMinutes.coerceAtMost(6)
            availableMinutes != null -> availableMinutes.coerceIn(4, durationTarget.maxMinutes)
            else -> durationTarget.minMinutes
        }

        val recentCompletedTitles = missions
            .filter { it.completed }
            .sortedByDescending { (it.updatedAt ?: it.createdAt)?.toDate()?.time ?: 0L }
            .take(5)
            .map { it.title.lowercase() }
        val candidateTopics = (storyInterests.filter { it.isNotBlank() } + roleDef.starterTopics).distinct()
        val interestHook = candidateTopics.firstOrNull { topic ->
            recentCompletedTitles.none { title -> title.contains(topic.lowercase()) }
        } ?: roleDef.starterTopics.first()

        val title = when (difficulty) {
            AdaptiveDifficulty.GENTLE -> "Gentle Voice Warm-up: $interestHook"
            AdaptiveDifficulty.BALANCED -> "${primaryRole.shortBadge} Mission: $interestHook"
            AdaptiveDifficulty.STRETCH -> "Level ${currentLevel.code} Challenge: $interestHook"
        }

        val prompts = buildPrompts(primaryRole, interestHook, difficulty, stage, learner.preferredLanguage)
        val offline = ClassroomChallengeEngine.suggestOfflinePrompt(stage, interestHook, primarySkill)

        val rationale = buildString {
            append(journey.roleAssignment.rationale)
            append(" ")
            when {
                frustrationReported -> append("Shortened to a lower-pressure $baseDuration-min Gentle option.")
                difficulty == AdaptiveDifficulty.GENTLE -> append("Adjusted to Gentle with extra hints so practice stays calm.")
                difficulty == AdaptiveDifficulty.STRETCH -> append("Stepped up to Stretch after consistent verified speaking scores.")
                else -> append("Matched to ${stage.title} (${durationTarget.label} flexible goal).")
            }
        }

        return ScheduledDailyMission(
            id = "adaptive_${weekday.name.lowercase()}_${primaryRole.code.lowercase()}_${difficulty.name.lowercase()}",
            title = title,
            titleHindi = "${primaryRole.displayNameHindi} • ${difficulty.labelHindi} अभ्यास",
            learningObjective = when (difficulty) {
                AdaptiveDifficulty.GENTLE -> "Share 1–2 short spoken sentences about $interestHook with zero rush."
                AdaptiveDifficulty.BALANCED -> roleDef.learningObjective
                AdaptiveDifficulty.STRETCH -> "Deliver a clear structured point with an example and handle one follow-up on $interestHook."
            },
            primarySkillDomain = primarySkill,
            selectedRole = primaryRole,
            supportingRole = journey.roleAssignment.supportingRole,
            difficulty = difficulty,
            instructions = "Listen to one prompt, take a breath, and speak naturally with ${primaryRole.shortBadge}. ${difficulty.hintPolicy}.",
            conversationPrompts = prompts,
            speakingTask = when (difficulty) {
                AdaptiveDifficulty.GENTLE -> "Speak 2 short sentences about $interestHook."
                AdaptiveDifficulty.BALANCED -> "Speak 3–4 connected sentences with one 'because / kyunki' reason."
                AdaptiveDifficulty.STRETCH -> "Give a 45–60 second mini-explanation with an opening, example, and closing."
            },
            successCriteria = "At least one clear spoken turn aligned to ${primarySkill.label} (completion alone never grants mastery).",
            durationMinutes = baseDuration,
            offlineChallenge = offline,
            completionRule = "Complete one spoken turn or stop early safely — no penalty, no backlog.",
            adaptationRationale = rationale,
            storyIdSuggestion = if (primaryRole == AIRoleId.STORYTELLING_COACH || weekday == WeekdaySlot.THURSDAY) {
                "story_little_bird"
            } else if (primaryRole == AIRoleId.TEACHER || interestHook.contains("water", ignoreCase = true)) {
                "story_water_cycle"
            } else null,
            stage = stage,
            language = learner.preferredLanguage
        )
    }

    private fun buildPrompts(
        role: AIRoleId,
        topic: String,
        difficulty: AdaptiveDifficulty,
        stage: CurriculumStageConfig.CurriculumStage,
        preferredLanguage: String
    ): List<String> {
        val isHindi = preferredLanguage.trim().equals("Hindi", ignoreCase = true)
        val isBilingual = preferredLanguage.contains("bilingual", ignoreCase = true) ||
            preferredLanguage.contains("hinglish", ignoreCase = true)
        if (isHindi) {
            return when (stage) {
                CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS -> listOf(
                    "$topic में आपको सबसे अच्छी बात क्या लगती है?",
                    "इसके बारे में एक छोटा वाक्य बोलकर बताएँ।"
                )
                CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS -> listOf(
                    "$topic के बारे में अपनी पहली लाइन साफ़ बोलें।",
                    "'क्योंकि' जोड़कर एक कारण या उदाहरण बताएँ।",
                    "अंत में एक छोटी समापन लाइन जोड़ें।"
                )
                else -> listOf(
                    "$topic पर अपना मुख्य विचार एक वाक्य में रखें।",
                    "एक ठोस उदाहरण देकर अपनी बात समझाएँ।",
                    "${role.displayNameHindi} के एक संभावित सवाल का शांत उत्तर सोचें।"
                )
            }
        }
        if (isBilingual) {
            return when (stage) {
                CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS -> listOf(
                    "$topic ke baare mein ek happy cheez batao!",
                    "Ek chhota detail aur share karo."
                )
                CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS -> listOf(
                    "First line bolo: $topic ke baare mein kya special hai?",
                    "'Because' ya 'kyunki' se ek reason ya example add karo.",
                    "End mein apni closing line ${role.shortBadge} ko sunao."
                )
                else -> listOf(
                    "$topic par ek crisp opening line se start karo.",
                    "Ek real-life example dekar apna point support karo.",
                    "Ek polite follow-up 'why' question ka calm answer do."
                )
            }
        }
        return when (stage) {
            CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS -> listOf(
                "What is one fun thing about $topic?",
                "Can you tell one tiny colour, sound, or feeling about it?"
            )
            CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS -> when (difficulty) {
                AdaptiveDifficulty.GENTLE -> listOf(
                    "What is one thing you like about $topic?",
                    "Tell one short moment or detail about it."
                )
                else -> listOf(
                    "Start with one clear sentence about $topic.",
                    "Add one 'because' reason or short example.",
                    "Finish with one closing thought for ${role.shortBadge}."
                )
            }
            CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS -> listOf(
                "Open by stating your main idea about $topic clearly.",
                "Back it up with one concrete example from daily life.",
                "Prepare a calm answer to one 'why' or 'what if' follow-up."
            )
            CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS -> listOf(
                "Frame why $topic matters to your listener in one sharp opening line.",
                "Support your stance with a balanced example or observation.",
                "Close with a memorable takeaway or address one respectful counterpoint."
            )
        }
    }
}
