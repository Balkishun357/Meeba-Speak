package com.example.data

/**
 * Progressive real-world speaking ladder ("Speak in Real Life").
 * Never forces public speaking before the child feels ready.
 */
enum class SpeakingLadderStep(
    val order: Int,
    val label: String,
    val labelHindi: String,
    val description: String
) {
    INDEPENDENT(1, "Speak Alone", "अकेले बोलें", "Practise softly in your own room first."),
    WITH_AI(2, "Practise with AI", "AI के साथ अभ्यास", "Try 2 calm turns with a simulated AI role."),
    TRUSTED_FAMILY(3, "Trusted Family", "परिवार के साथ", "Share the idea with a parent or grandparent."),
    ONE_CLASSMATE(4, "One Classmate", "एक सहपाठी", "Explain one key point to one friend at school."),
    SMALL_GROUP(5, "Small Group", "छोटा समूह", "Share your opinion or story with 2–4 classmates."),
    CLASS_PRESENTATION(6, "Class Talk", "कक्षा प्रस्तुति", "Present a short structured talk when ready.")
}

data class ClassroomChallenge(
    val id: String,
    val title: String,
    val topic: String,
    val targetLadderStep: SpeakingLadderStep,
    val talkingPoints: List<String>,
    val privacyChecklist: List<String>,
    val ageAppropriateNote: String,
    val confirmedCompleted: Boolean = false,
    val confirmationSource: String? = null
)

/**
 * Real-World Classroom Mission Engine ("Speak in Real Life" & "Tomorrow's Classroom Mission").
 *
 * Guarantees:
 * - Zero photos, personal info, or recordings of classmates/other people required.
 * - NEVER marks an offline challenge completed without valid parent or teacher evidence.
 */
object ClassroomChallengeEngine {

    const val CHALLENGE_TAG_PREFIX = "[Classroom Mission]"

    private val mandatoryPrivacyChecklist = listOf(
        "No photos or videos of classmates or other people required.",
        "No personal phone numbers, addresses, or private school details shared.",
        "No recording of other people needed — a parent or teacher can simply confirm."
    )

    fun suggestOfflinePrompt(
        stage: CurriculumStageConfig.CurriculumStage,
        topic: String,
        skill: SkillDomainId
    ): String = when (stage) {
        CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS ->
            "Share 2 happy sentences about $topic with a parent, grandparent, or trusted adult at home."
        CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS ->
            "Tomorrow's optional challenge: tell one classmate or family member one cool fact about $topic."
        CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS ->
            "Tomorrow's optional challenge: explain $topic to one classmate in 3 clear steps and practise ${skill.label}."
        CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS ->
            "Optional real-world challenge: share a 60-second structured take on $topic with a mentor, classmate, or small group."
    }

    fun buildTomorrowMission(
        learner: LearnerProfile,
        topic: String,
        recommendedStep: SpeakingLadderStep = SpeakingLadderStep.TRUSTED_FAMILY,
        talkingPoints: List<String> = emptyList(),
        evidenceEntries: List<EvidenceEntry> = emptyList()
    ): ClassroomChallenge {
        val stage = CurriculumStageConfig.stageForBand(learner.ageBand)
        val safeStep = when (stage) {
            CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS ->
                if (recommendedStep.order > SpeakingLadderStep.TRUSTED_FAMILY.order) SpeakingLadderStep.TRUSTED_FAMILY else recommendedStep
            CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS ->
                if (recommendedStep.order > SpeakingLadderStep.ONE_CLASSMATE.order) SpeakingLadderStep.ONE_CLASSMATE else recommendedStep
            else -> recommendedStep
        }

        val points = if (talkingPoints.isNotEmpty()) {
            talkingPoints.take(3)
        } else {
            listOf(
                "One simple fact or main idea about $topic.",
                "Why it matters or how it works in everyday life.",
                "One friendly question to ask your listener."
            )
        }

        val matchingEvidence = evidenceEntries.firstOrNull { entry ->
            entry.title.contains(CHALLENGE_TAG_PREFIX, ignoreCase = true) &&
                entry.title.contains(topic, ignoreCase = true) &&
                (entry.sourceType == EvidenceSourceType.PARENT_OBSERVATION.value ||
                    entry.context.equals("Classroom", ignoreCase = true))
        }

        return ClassroomChallenge(
            id = "classroom_${topic.lowercase().replace(Regex("[^a-z0-9]+"), "_").take(24)}",
            title = "Tomorrow's Classroom Mission",
            topic = topic,
            targetLadderStep = safeStep,
            talkingPoints = points,
            privacyChecklist = mandatoryPrivacyChecklist,
            ageAppropriateNote = "Optional for ${stage.title} (${stage.displayRange}) — never forced before readiness.",
            confirmedCompleted = matchingEvidence != null,
            confirmationSource = matchingEvidence?.let {
                if (it.context.equals("Classroom", ignoreCase = true)) "Confirmed classroom note" else "Confirmed by parent observation"
            }
        )
    }

    /**
     * Suggests the learner's current step along the 6-step ladder based strictly on verified evidence.
     */
    fun currentLadderStep(
        coachSessions: List<CoachSession>,
        evidenceEntries: List<EvidenceEntry>
    ): SpeakingLadderStep {
        val parentHome = evidenceEntries.any {
            it.sourceType == EvidenceSourceType.PARENT_OBSERVATION.value &&
                it.context.equals("Home", ignoreCase = true)
        }
        val classroomSmall = evidenceEntries.any {
            it.context.equals("Classroom", ignoreCase = true) &&
                it.observedFact.contains("group", ignoreCase = true)
        }
        val classroomPresentation = evidenceEntries.any {
            it.context.equals("Presentation", ignoreCase = true) ||
                it.observedFact.contains("presented to class", ignoreCase = true)
        }
        val classroomOne = evidenceEntries.any {
            it.context.equals("Classroom", ignoreCase = true)
        }
        return when {
            classroomPresentation -> SpeakingLadderStep.CLASS_PRESENTATION
            classroomSmall -> SpeakingLadderStep.SMALL_GROUP
            classroomOne -> SpeakingLadderStep.ONE_CLASSMATE
            parentHome -> SpeakingLadderStep.TRUSTED_FAMILY
            coachSessions.isNotEmpty() -> SpeakingLadderStep.WITH_AI
            else -> SpeakingLadderStep.INDEPENDENT
        }
    }

    fun formatEvidenceTitle(topic: String): String =
        "$CHALLENGE_TAG_PREFIX ${topic.trim().ifBlank { "Speaking Challenge" }}".take(100)
}
