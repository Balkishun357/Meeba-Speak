package com.example.data

/**
 * Eight specialised AI learning roles for Meeba Speak's multi-role communication ecosystem.
 *
 * IMPORTANT: Every role is an explicitly disclosed simulated AI learning experience —
 * never a real parent, friend, teacher, or replacement for real human relationships.
 */
enum class AIRoleId(
    val code: String,
    val displayName: String,
    val displayNameHindi: String,
    val shortBadge: String,
    val simulationLabel: String
) {
    COACH(
        code = "COACH",
        displayName = "AI Public Speaking Coach",
        displayNameHindi = "AI बोलने के कोच",
        shortBadge = "Coach",
        simulationLabel = "AI Learning Coach Simulation"
    ),
    PAPA_LISTENER(
        code = "PAPA_LISTENER",
        displayName = "Papa (Listener Sim)",
        displayNameHindi = "पापा (श्रोता अभ्यास)",
        shortBadge = "Papa Sim",
        simulationLabel = "AI Role-Play • Supportive Family Listener Simulation (Not your real parent)"
    ),
    MUMMY_QUESTIONER(
        code = "MUMMY_QUESTIONER",
        displayName = "Mummy (Questioner Sim)",
        displayNameHindi = "मम्मी (सवाल अभ्यास)",
        shortBadge = "Mummy Sim",
        simulationLabel = "AI Role-Play • Curious Family Questioner Simulation (Not your real parent)"
    ),
    FRIEND(
        code = "FRIEND",
        displayName = "AI Friend",
        displayNameHindi = "AI दोस्त (अभ्यास)",
        shortBadge = "AI Friend",
        simulationLabel = "AI Role-Play • Conversation Partner Simulation (Not a real friend)"
    ),
    TEACHER(
        code = "TEACHER",
        displayName = "AI Teacher",
        displayNameHindi = "AI शिक्षक (अभ्यास)",
        shortBadge = "AI Teacher",
        simulationLabel = "AI Role-Play • Concept Explainer Simulation (Not a real teacher or tutor)"
    ),
    INTERVIEWER(
        code = "INTERVIEWER",
        displayName = "AI Interviewer",
        displayNameHindi = "AI साक्षात्कारकर्ता",
        shortBadge = "Interviewer",
        simulationLabel = "AI Role-Play • Interview Practice Simulation"
    ),
    AUDIENCE(
        code = "AUDIENCE",
        displayName = "AI Audience",
        displayNameHindi = "AI श्रोता मंच",
        shortBadge = "Audience",
        simulationLabel = "AI Role-Play • Supportive Stage Audience Simulation"
    ),
    DEBATE_PARTNER(
        code = "DEBATE_PARTNER",
        displayName = "AI Debate Partner",
        displayNameHindi = "AI वाद-विवाद साथी",
        shortBadge = "Debate",
        simulationLabel = "AI Role-Play • Respectful Reasoning Partner Simulation"
    ),
    STORYTELLING_COACH(
        code = "STORYTELLING_COACH",
        displayName = "Storytelling Coach",
        displayNameHindi = "कहानी कोच (अभ्यास)",
        shortBadge = "Story Coach",
        simulationLabel = "AI Role-Play • Storytelling & Retelling Coach Simulation"
    );

    companion object {
        fun fromCode(raw: String?): AIRoleId? =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) }
    }
}

/**
 * Ten canonical Meeba Speak communication skill domains (S01–S10).
 * Each activity/role targets ONLY relevant domains — never all 10 at once.
 */
enum class SkillDomainId(
    val code: String,
    val label: String,
    val labelHindi: String,
    val description: String
) {
    S01_SPEAKING_FUNDAMENTALS(
        code = "S01",
        label = "Speaking Fundamentals",
        labelHindi = "बोलने की बुनियाद",
        description = "Clear audible voice, basic phrasing, and completing a spoken thought."
    ),
    S02_FLUENCY(
        code = "S02",
        label = "Fluency",
        labelHindi = "प्रवाह",
        description = "Smooth continuity, comfortable pacing, and natural pauses between ideas."
    ),
    S03_EXPRESSION(
        code = "S03",
        label = "Expression",
        labelHindi = "अभिव्यक्ति",
        description = "Engaging word choice, energy, and conveying meaning clearly."
    ),
    S04_AUDIENCE_CONNECTION(
        code = "S04",
        label = "Audience Connection",
        labelHindi = "श्रोता से जुड़ाव",
        description = "Adapting tone and examples so a listener can follow easily."
    ),
    S05_STORYTELLING(
        code = "S05",
        label = "Storytelling",
        labelHindi = "कहानी कहना",
        description = "Sequencing beginning, middle, and ending with vivid details."
    ),
    S06_THINKING(
        code = "S06",
        label = "Thinking",
        labelHindi = "सोच और तर्क",
        description = "Organising ideas, cause-and-effect, and responding thoughtfully to questions."
    ),
    S07_CONVERSATION(
        code = "S07",
        label = "Conversation",
        labelHindi = "बातचीत कौशल",
        description = "Turn-taking, active listening, answering follow-ups, and asking questions."
    ),
    S08_PUBLIC_SPEAKING(
        code = "S08",
        label = "Public Speaking",
        labelHindi = "सार्वजनिक वक्तृता",
        description = "Structured openings, key points, and clear closings for a group."
    ),
    S09_PERSUASION(
        code = "S09",
        label = "Persuasion",
        labelHindi = "प्रभावशाली तर्क",
        description = "Stating a viewpoint supported by reasons, examples, and respectful counterpoints."
    ),
    S10_LEADERSHIP(
        code = "S10",
        label = "Leadership",
        labelHindi = "नेतृत्व संवाद",
        description = "Facilitating discussion, balancing perspectives, and motivating shared action."
    );

    companion object {
        fun fromSkillText(raw: String): Set<SkillDomainId> {
            val lower = raw.lowercase()
            val hits = linkedSetOf<SkillDomainId>()
            if (anyMatch(lower, "clear", "naming", "fundamental", "describe", "vocabulary", "pronounc", "sentence")) {
                hits.add(S01_SPEAKING_FUNDAMENTALS)
            }
            if (anyMatch(lower, "fluency", "pace", "pause", "rhythm", "smooth", "continuity", "bilingual")) {
                hits.add(S02_FLUENCY)
            }
            if (anyMatch(lower, "express", "tone", "vivid", "energy", "feeling", "character")) {
                hits.add(S03_EXPRESSION)
            }
            if (anyMatch(lower, "audience", "listener", "engage", "hook", "connect")) {
                hits.add(S04_AUDIENCE_CONNECTION)
            }
            if (anyMatch(lower, "story", "sequenc", "narrat", "beginning", "ending", "tale", "kahani")) {
                hits.add(S05_STORYTELLING)
            }
            if (anyMatch(lower, "think", "cause", "effect", "reason", "spontaneous", "impromptu", "organis", "structure", "relevance")) {
                hits.add(S06_THINKING)
            }
            if (anyMatch(lower, "convers", "listen", "question", "turn", "dialogue", "interview", "day")) {
                hits.add(S07_CONVERSATION)
            }
            if (anyMatch(lower, "public", "present", "speech", "stage", "talk", "introduction")) {
                hits.add(S08_PUBLIC_SPEAKING)
            }
            if (anyMatch(lower, "persua", "opinion", "debate", "argument", "counter", "convince", "example")) {
                hits.add(S09_PERSUASION)
            }
            if (anyMatch(lower, "lead", "facilitat", "empathy", "group", "civic", "seminar", "influence")) {
                hits.add(S10_LEADERSHIP)
            }
            return if (hits.isEmpty()) setOf(S01_SPEAKING_FUNDAMENTALS) else hits
        }

        private fun anyMatch(text: String, vararg terms: String): Boolean =
            terms.any { it in text }
    }
}

/**
 * Distinct evidence source categories so a single AI chat is NEVER treated as proof
 * of real-world public-speaking mastery.
 */
enum class EvidenceContextType(val code: String, val label: String) {
    AI_CONVERSATION("AI_CONVERSATION", "AI Role-Play Conversation"),
    AI_AUDIENCE_SIMULATION("AI_AUDIENCE_SIMULATION", "AI Audience Simulation"),
    FORMAL_STUDIO_ASSESSMENT("FORMAL_STUDIO_ASSESSMENT", "Formal Speaking Studio Assessment"),
    PARENT_OBSERVED_REAL_WORLD("PARENT_OBSERVED_REAL_WORLD", "Parent-Observed Real-World Evidence")
}

/**
 * Pedagogical, safety, and conversational blueprint for one AI learning role.
 */
data class AIRoleDefinition(
    val id: AIRoleId,
    val title: String,
    val tagline: String,
    val personality: String,
    val pedagogicalResponsibility: String,
    val learningObjective: String,
    val conversationStrategy: String,
    val questionStrategy: String,
    val feedbackStrategy: String,
    val safetyConstraints: List<String>,
    val assessmentEvidenceRequirements: String,
    val primarySkillDomains: List<SkillDomainId>,
    val evidenceContextType: EvidenceContextType,
    val recommendedStages: Set<CurriculumStageConfig.CurriculumStage>,
    val minQuestions: Int,
    val maxQuestions: Int,
    val defaultDurationMinutes: Int,
    val iconKey: String,
    val starterTopics: List<String>
)

/**
 * Age-adaptive role configuration for each of the four canonical Meeba Speak academies.
 */
data class StageRoleProfile(
    val stage: CurriculumStageConfig.CurriculumStage,
    val academyDisplayName: String,
    val availableRoles: List<AIRoleId>,
    val coreStarterRoles: List<AIRoleId>,
    val minDurationMinutes: Int,
    val maxDurationMinutes: Int,
    val questionCountRange: IntRange,
    val vocabularyGuidance: String,
    val speakingObjectives: List<String>,
    val assessmentCriteriaFocus: List<String>,
    val roleProgressionOrder: List<AIRoleId>,
    val offlineChallengeExamples: List<String>
)
