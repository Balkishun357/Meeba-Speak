package com.example.data

/**
 * Shared state and data models for Meeba Speak's multi-role AI conversation sessions.
 * All 8 roles reuse these same models rather than separate chatbot stacks.
 */
enum class RoleSessionPhase(val stepNumber: Int, val label: String) {
    INTRO(0, "Meet Role"),
    OPENING_TURN(1, "Turn 1"),
    FOLLOW_UP_TURN(2, "Turn 2"),
    REFLECTION_FEEDBACK(3, "Feedback"),
    PAUSED(1, "Paused"),
    SAFETY_PAUSE(3, "Trusted Adult Support")
}

/**
 * Honest voice transport classification.
 * Sequential recording/transcription/TTS must NEVER be labelled as real-time speech-to-speech.
 */
enum class VoiceTransportMode(
    val displayLabel: String,
    val isNativeRealtime: Boolean
) {
    TEXT_ONLY("Text Turn-by-Turn", isNativeRealtime = false),
    TURN_BASED_VOICE("Guided Voice (Record & Reply — not real-time live audio)", isNativeRealtime = false),
    GEMINI_LIVE_PREVIEW("Live Voice Conversation (Preview — pending device verification)", isNativeRealtime = true)
}

data class RoleTurnRequest(
    val roleId: AIRoleId,
    val phase: RoleSessionPhase,
    val ageBand: String,
    val preferredLanguage: String,
    val topic: String,
    val learningObjective: String,
    val targetSkillDomain: SkillDomainId,
    val missionContext: String = "",
    val priorQuestions: List<String> = emptyList(),
    val childResponses: List<String> = emptyList()
)

data class RoleFeedbackSummary(
    val whatWentWell: String = "",
    val priorityImprovement: String = "",
    val exampleBetterResponse: String = "",
    val nextPractice: String = "",
    val encouragement: String = "",
    val evidenceSufficient: Boolean = false,
    val evidenceNote: String = "",
    val offlineChallenge: String = ""
) {
    fun allProse(): String = listOf(
        whatWentWell,
        priorityImprovement,
        exampleBetterResponse,
        nextPractice,
        encouragement,
        evidenceNote,
        offlineChallenge
    ).joinToString(" ").trim()
}

data class RoleTurnOutput(
    val roleId: AIRoleId,
    val greeting: String = "",
    val reaction: String = "",
    val question: String = "",
    val hint: String = "",
    val microCoachingTip: String = "",
    val feedback: RoleFeedbackSummary? = null,
    val guardrailPassed: Boolean = true,
    val guardrailWarnings: List<String> = emptyList(),
    val safetyEscalated: Boolean = false,
    val privacyRedacted: Boolean = false,
    val modelUsed: String = ""
)

data class RoleSessionSnapshot(
    val roleId: AIRoleId,
    val topic: String,
    val learningObjective: String,
    val targetSkillDomain: SkillDomainId,
    val phase: RoleSessionPhase,
    val language: String,
    val transportMode: VoiceTransportMode = VoiceTransportMode.TEXT_ONLY,
    val questionsAsked: List<String> = emptyList(),
    val childRepliesCount: Int = 0,
    val latestTurn: RoleTurnOutput? = null,
    val pausedFromPhase: RoleSessionPhase? = null,
    val skippedCount: Int = 0,
    val repeatedCount: Int = 0,
    val finishedEarly: Boolean = false,
    val privacyRedacted: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val evidenceContextType: EvidenceContextType = EvidenceContextType.AI_CONVERSATION,
    val sessionStartedAtMs: Long = System.currentTimeMillis(),
    val missionContext: String = ""
)
