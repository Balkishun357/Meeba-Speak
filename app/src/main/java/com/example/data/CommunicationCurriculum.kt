package com.example.data

/**
 * Versioned Six-Level Meeba Speak Communication Curriculum.
 *
 * Level progression requires DEMONSTRATED skill evidence (never activity completion count alone).
 * Does not modify or overwrite historical persisted Firestore age bands or reports.
 */
enum class CurriculumLevelId(
    val number: Int,
    val code: String,
    val title: String,
    val titleHindi: String,
    val difficultyLabel: String
) {
    L1_SPEAK_FREELY(1, "L1", "Speak Freely", "बेझिझक बोलो", "Gentle"),
    L2_SPEAK_CLEARLY(2, "L2", "Speak Clearly", "साफ़ बोलो", "Gentle"),
    L3_EXPRESS_CONNECT(3, "L3", "Express and Connect", "भाव और जुड़ाव", "Balanced"),
    L4_THINK_RESPOND(4, "L4", "Think and Respond", "सोचो और जवाब दो", "Balanced"),
    L5_PRESENT_PERSUADE(5, "L5", "Present and Persuade", "प्रस्तुत करो और समझाओ", "Stretch"),
    L6_LEAD_INFLUENCE(6, "L6", "Lead and Influence", "नेतृत्व और प्रभाव", "Stretch");

    companion object {
        fun nextAfter(id: CurriculumLevelId): CurriculumLevelId? =
            entries.firstOrNull { it.number == id.number + 1 }
    }
}

data class CurriculumLevelDefinition(
    val id: CurriculumLevelId,
    val learningObjectives: List<String>,
    val skillDomains: List<SkillDomainId>,
    val activities: List<String>,
    val recommendedRoles: List<AIRoleId>,
    val sampleMissions: List<String>,
    val assessmentRubricSummary: String,
    val offlineHomework: String,
    val completionCriteria: String,
    val masteryEvidenceRequirements: String,
    val minStageFit: CurriculumStageConfig.CurriculumStage,
    val minVerifiedAssessments: Int,
    val minDistinctRolesWithEvidence: Int,
    val requiresParentOrAudienceEvidence: Boolean
)

data class CurriculumLevelStatus(
    val currentLevel: CurriculumLevelId,
    val unlockedUpTo: CurriculumLevelId,
    val progressNote: String,
    val evidenceShortfall: String?,
    val verifiedEvidenceCount: Int,
    val distinctRoleContexts: Int,
    val hasCrossContextEvidence: Boolean
)

object CommunicationCurriculum {
    const val CURRICULUM_VERSION = "2026-12-phase6b-v1"

    val levels: List<CurriculumLevelDefinition> = listOf(
        CurriculumLevelDefinition(
            id = CurriculumLevelId.L1_SPEAK_FREELY,
            learningObjectives = listOf(
                "Respond aloud with a clear word or short phrase without hesitation",
                "Name everyday objects, favourites, and simple moments"
            ),
            skillDomains = listOf(SkillDomainId.S01_SPEAKING_FUNDAMENTALS, SkillDomainId.S07_CONVERSATION),
            activities = listOf("Name & Share", "One Happy Moment", "Echo & Answer"),
            recommendedRoles = listOf(AIRoleId.COACH, AIRoleId.PAPA_LISTENER, AIRoleId.FRIEND),
            sampleMissions = listOf("Tell Papa Sim about the best part of your day", "Share your favourite toy or game"),
            assessmentRubricSummary = "Focus only on audible response, topic relevance, and effort — never penalise accent or soft voice.",
            offlineHomework = "Share one happy sentence about your day with a parent or grandparent.",
            completionCriteria = "Complete short speaking turns across familiar topics.",
            masteryEvidenceRequirements = "At least 2 clear multi-word responses across 2 role contexts (not just tapping complete).",
            minStageFit = CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS,
            minVerifiedAssessments = 0,
            minDistinctRolesWithEvidence = 0,
            requiresParentOrAudienceEvidence = false
        ),
        CurriculumLevelDefinition(
            id = CurriculumLevelId.L2_SPEAK_CLEARLY,
            learningObjectives = listOf(
                "Speak in complete, easy-to-follow sentences",
                "Sequence 2–3 events using First, Next, Finally (or pehle, phir, aakhir mein)"
            ),
            skillDomains = listOf(SkillDomainId.S01_SPEAKING_FUNDAMENTALS, SkillDomainId.S02_FLUENCY, SkillDomainId.S05_STORYTELLING),
            activities = listOf("Three-Step Day Reporter", "Describe an Object", "Picture Sequencing"),
            recommendedRoles = listOf(AIRoleId.COACH, AIRoleId.MUMMY_QUESTIONER, AIRoleId.PAPA_LISTENER),
            sampleMissions = listOf("Explain how to make lemonade in 3 steps", "Tell a 3-part park story"),
            assessmentRubricSummary = "Evaluates sentence completeness, basic sequence, and comfortable pausing.",
            offlineHomework = "Tell someone at home a 3-step story about making a snack or playing a game.",
            completionCriteria = "Produce sequenced 2–3 sentence responses clearly.",
            masteryEvidenceRequirements = "At least 2 verified evaluations with clear sentence/sequence evidence and 2 distinct contexts.",
            minStageFit = CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS,
            minVerifiedAssessments = 2,
            minDistinctRolesWithEvidence = 2,
            requiresParentOrAudienceEvidence = false
        ),
        CurriculumLevelDefinition(
            id = CurriculumLevelId.L3_EXPRESS_CONNECT,
            learningObjectives = listOf(
                "Use vivid words and natural tone to keep listeners interested",
                "Turn-take smoothly by answering and asking a simple follow-up"
            ),
            skillDomains = listOf(SkillDomainId.S03_EXPRESSION, SkillDomainId.S04_AUDIENCE_CONNECTION, SkillDomainId.S07_CONVERSATION),
            activities = listOf("Create a Character", "Memorable Day Story", "Friendly Turn-Taking"),
            recommendedRoles = listOf(AIRoleId.FRIEND, AIRoleId.TEACHER, AIRoleId.AUDIENCE),
            sampleMissions = listOf("Share your favourite festival memory", "Tell AI Friend about a book or sport"),
            assessmentRubricSummary = "Evaluates expressive detail, natural pacing, and listener awareness.",
            offlineHomework = "Ask a family member a curious question about their favourite memory and share yours back.",
            completionCriteria = "Sustained expressive turn-taking with descriptive details.",
            masteryEvidenceRequirements = "At least 3 verified assessments with comparable expression evidence across 2+ role contexts.",
            minStageFit = CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS,
            minVerifiedAssessments = 3,
            minDistinctRolesWithEvidence = 2,
            requiresParentOrAudienceEvidence = false
        ),
        CurriculumLevelDefinition(
            id = CurriculumLevelId.L4_THINK_RESPOND,
            learningObjectives = listOf(
                "Give calm, structured answers to spontaneous why/how/what-if questions",
                "Support ideas with one clear reason or real-life example"
            ),
            skillDomains = listOf(SkillDomainId.S06_THINKING, SkillDomainId.S07_CONVERSATION, SkillDomainId.S02_FLUENCY),
            activities = listOf("Quick Interview Intro", "Teach a Mini Concept", "Why & How Sprint"),
            recommendedRoles = listOf(AIRoleId.MUMMY_QUESTIONER, AIRoleId.TEACHER, AIRoleId.INTERVIEWER),
            sampleMissions = listOf("Explain a favourite school subject clearly", "Handle two surprise interview questions"),
            assessmentRubricSummary = "Evaluates logical clarity, reason-giving, and adaptability to follow-ups.",
            offlineHomework = "Practise answering two unexpected 'why' questions calmly during a family chat.",
            completionCriteria = "Structured spontaneous answers with reasons across different roles.",
            masteryEvidenceRequirements = "At least 4 verified assessments + evidence across 3 distinct roles including audience or parent observation.",
            minStageFit = CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS,
            minVerifiedAssessments = 4,
            minDistinctRolesWithEvidence = 3,
            requiresParentOrAudienceEvidence = true
        ),
        CurriculumLevelDefinition(
            id = CurriculumLevelId.L5_PRESENT_PERSUADE,
            learningObjectives = listOf(
                "Open, structure, and close a short presentation for an audience",
                "Present an opinion backed by examples and respond respectfully to counterpoints"
            ),
            skillDomains = listOf(SkillDomainId.S08_PUBLIC_SPEAKING, SkillDomainId.S09_PERSUASION, SkillDomainId.S04_AUDIENCE_CONNECTION),
            activities = listOf("60-Second Stage Pitch", "Respectful Counterpoint", "Q&A Readiness"),
            recommendedRoles = listOf(AIRoleId.AUDIENCE, AIRoleId.DEBATE_PARTNER, AIRoleId.COACH),
            sampleMissions = listOf("Pitch a helpful school club idea to AI Audience", "Debate Books vs Movies respectfully"),
            assessmentRubricSummary = "Evaluates speech structure, evidence quality, audience engagement, and respectful tone.",
            offlineHomework = "Deliver a 60–90 second mini-talk to a trusted adult and answer one listener question.",
            completionCriteria = "Repeated persuasive & presentation evidence across audience and reasoning roles.",
            masteryEvidenceRequirements = "At least 5 verified assessments across 3+ roles including AI Audience or real-world parent observation.",
            minStageFit = CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS,
            minVerifiedAssessments = 5,
            minDistinctRolesWithEvidence = 3,
            requiresParentOrAudienceEvidence = true
        ),
        CurriculumLevelDefinition(
            id = CurriculumLevelId.L6_LEAD_INFLUENCE,
            learningObjectives = listOf(
                "Synthesise multiple perspectives into a calm, balanced recommendation",
                "Lead Q&A, interviews, and short group discussions with clarity and empathy"
            ),
            skillDomains = listOf(SkillDomainId.S10_LEADERSHIP, SkillDomainId.S09_PERSUASION, SkillDomainId.S08_PUBLIC_SPEAKING),
            activities = listOf("Mock Interview Panel", "Balanced Leadership Brief", "Community Idea Talk"),
            recommendedRoles = listOf(AIRoleId.INTERVIEWER, AIRoleId.AUDIENCE, AIRoleId.DEBATE_PARTNER, AIRoleId.COACH),
            sampleMissions = listOf("Lead a balanced discussion on reducing plastic waste", "Complete a 3-minute mock leadership interview"),
            assessmentRubricSummary = "Evaluates synthesis, poise under follow-up, stakeholder framing, and respectful influence.",
            offlineHomework = "Share a 2-minute proposal with a mentor or family member and summarise their feedback.",
            completionCriteria = "Sustained leadership-level evidence across interviews, presentations, and respectful debate.",
            masteryEvidenceRequirements = "At least 7 verified assessments across 4+ roles including both formal/audience and parent-observed evidence.",
            minStageFit = CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS,
            minVerifiedAssessments = 7,
            minDistinctRolesWithEvidence = 4,
            requiresParentOrAudienceEvidence = true
        )
    )

    fun levelById(id: CurriculumLevelId): CurriculumLevelDefinition =
        levels.first { it.id == id }

    /**
     * Determines the learner's highest unlocked curriculum level STRICTLY from demonstrated
     * evidence — NEVER from completed activity counts alone.
     */
    fun evaluateLevelStatus(
        stage: CurriculumStageConfig.CurriculumStage,
        verifiedAssessmentCount: Int,
        distinctRolesWithEvidence: Set<AIRoleId>,
        hasAudienceOrParentEvidence: Boolean
    ): CurriculumLevelStatus {
        val stageCap = when (stage) {
            CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS -> CurriculumLevelId.L2_SPEAK_CLEARLY
            CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS -> CurriculumLevelId.L4_THINK_RESPOND
            CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS -> CurriculumLevelId.L5_PRESENT_PERSUADE
            CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS -> CurriculumLevelId.L6_LEAD_INFLUENCE
        }

        var unlocked = CurriculumLevelId.L1_SPEAK_FREELY
        for (levelDef in levels) {
            if (levelDef.id.number == 1) continue
            if (levelDef.id.number > stageCap.number) break
            val meetsAssessments = verifiedAssessmentCount >= levelDef.minVerifiedAssessments
            val meetsRoles = distinctRolesWithEvidence.size >= levelDef.minDistinctRolesWithEvidence
            val meetsCross = !levelDef.requiresParentOrAudienceEvidence || hasAudienceOrParentEvidence
            if (meetsAssessments && meetsRoles && meetsCross) {
                unlocked = levelDef.id
            } else {
                break
            }
        }

        val next = CurriculumLevelId.nextAfter(unlocked)?.takeIf { it.number <= stageCap.number }
        val shortfall = next?.let { nextId ->
            val req = levelById(nextId)
            val missingParts = mutableListOf<String>()
            if (verifiedAssessmentCount < req.minVerifiedAssessments) {
                missingParts.add("${req.minVerifiedAssessments - verifiedAssessmentCount} more verified speaking assessment(s)")
            }
            if (distinctRolesWithEvidence.size < req.minDistinctRolesWithEvidence) {
                missingParts.add("${req.minDistinctRolesWithEvidence - distinctRolesWithEvidence.size} more role context(s)")
            }
            if (req.requiresParentOrAudienceEvidence && !hasAudienceOrParentEvidence) {
                missingParts.add("audience simulation or parent-observed evidence")
            }
            if (missingParts.isEmpty()) null else "To unlock ${nextId.code} ${nextId.title}: need ${missingParts.joinToString(", ")}."
        }

        return CurriculumLevelStatus(
            currentLevel = unlocked,
            unlockedUpTo = unlocked,
            progressNote = "${unlocked.code} • ${unlocked.title} (${unlocked.titleHindi})",
            evidenceShortfall = shortfall,
            verifiedEvidenceCount = verifiedAssessmentCount,
            distinctRoleContexts = distinctRolesWithEvidence.size,
            hasCrossContextEvidence = hasAudienceOrParentEvidence
        )
    }
}
