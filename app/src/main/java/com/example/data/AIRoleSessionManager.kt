package com.example.data

/**
 * Pure, unit-testable lifecycle coordinator for multi-role AI sessions.
 *
 * Guarantees:
 * - Supports pause, resume, skip, repeat, and finish-early with ZERO punishment.
 * - Never switches roles mid-answer.
 * - Produces Firestore-compatible CoachSession payloads respecting deployed firestore.rules limits.
 */
data class PersistableRoleSessionPayload(
    val learnerId: String,
    val ageBand: String,
    val language: String,
    val encodedTopic: String,
    val finalStage: CoachStage,
    val firstQuestion: String,
    val followUpQuestion: String,
    val practiceSuggestion: String,
    val closureMessage: String,
    val safetyEscalated: Boolean,
    val guardrailPassed: Boolean,
    val encodedModelUsed: String
)

object AIRoleSessionManager {

    fun beginSession(
        roleId: AIRoleId,
        topic: String,
        learningObjective: String,
        targetSkillDomain: SkillDomainId,
        language: String,
        transportMode: VoiceTransportMode = VoiceTransportMode.TEXT_ONLY,
        missionContext: String = ""
    ): RoleSessionSnapshot {
        val def = AIRoleRegistry.roleById(roleId)
        return RoleSessionSnapshot(
            roleId = roleId,
            topic = topic.trim().ifBlank { def.starterTopics.first() },
            learningObjective = learningObjective.ifBlank { def.learningObjective },
            targetSkillDomain = targetSkillDomain,
            phase = RoleSessionPhase.INTRO,
            language = language.ifBlank { "Bilingual Hindi-English" },
            transportMode = transportMode,
            evidenceContextType = def.evidenceContextType,
            missionContext = missionContext.trim()
        )
    }

    fun pause(snapshot: RoleSessionSnapshot): RoleSessionSnapshot {
        if (snapshot.phase == RoleSessionPhase.PAUSED || snapshot.phase == RoleSessionPhase.SAFETY_PAUSE) {
            return snapshot
        }
        return snapshot.copy(
            pausedFromPhase = snapshot.phase,
            phase = RoleSessionPhase.PAUSED,
            isLoading = false
        )
    }

    fun resume(snapshot: RoleSessionSnapshot): RoleSessionSnapshot {
        if (snapshot.phase != RoleSessionPhase.PAUSED) return snapshot
        return snapshot.copy(
            phase = snapshot.pausedFromPhase ?: RoleSessionPhase.OPENING_TURN,
            pausedFromPhase = null
        )
    }

    fun markRepeated(snapshot: RoleSessionSnapshot): RoleSessionSnapshot =
        snapshot.copy(repeatedCount = snapshot.repeatedCount + 1, errorMessage = null)

    fun markSkipped(snapshot: RoleSessionSnapshot): RoleSessionSnapshot =
        snapshot.copy(skippedCount = snapshot.skippedCount + 1, errorMessage = null)

    fun finishEarly(snapshot: RoleSessionSnapshot): RoleSessionSnapshot {
        val def = AIRoleRegistry.roleById(snapshot.roleId)
        val existingFb = snapshot.latestTurn?.feedback
        val earlyFeedback = existingFb ?: RoleFeedbackSummary(
            whatWentWell = "You listened to the prompt and chose your own pace today.",
            priorityImprovement = "",
            exampleBetterResponse = "",
            nextPractice = "Come back to ${def.id.shortBadge} whenever you feel ready — there is no penalty for stopping early.",
            encouragement = "Stopping early is always okay. Practice works best when you feel calm.",
            evidenceSufficient = false,
            evidenceNote = "Session ended early before full evaluation evidence was gathered.",
            offlineChallenge = ""
        )
        return snapshot.copy(
            phase = RoleSessionPhase.REFLECTION_FEEDBACK,
            finishedEarly = true,
            isLoading = false,
            latestTurn = (snapshot.latestTurn ?: RoleTurnOutput(roleId = snapshot.roleId)).copy(
                feedback = earlyFeedback
            )
        )
    }

    fun applyTurnResult(
        snapshot: RoleSessionSnapshot,
        requestedPhase: RoleSessionPhase,
        turn: RoleTurnOutput,
        childReplySubmitted: String? = null
    ): RoleSessionSnapshot {
        if (turn.safetyEscalated) {
            return snapshot.copy(
                phase = RoleSessionPhase.SAFETY_PAUSE,
                latestTurn = turn,
                privacyRedacted = snapshot.privacyRedacted || turn.privacyRedacted,
                isLoading = false,
                errorMessage = null
            )
        }
        val updatedQuestions = if (turn.question.isNotBlank() && turn.question !in snapshot.questionsAsked) {
            snapshot.questionsAsked + turn.question
        } else {
            snapshot.questionsAsked
        }
        val updatedReplies = if (childReplySubmitted != null) {
            snapshot.childRepliesCount + if (childReplySubmitted.isNotBlank()) 1 else 0
        } else {
            snapshot.childRepliesCount
        }
        return snapshot.copy(
            phase = requestedPhase,
            questionsAsked = updatedQuestions,
            childRepliesCount = updatedReplies,
            latestTurn = turn,
            privacyRedacted = snapshot.privacyRedacted || turn.privacyRedacted,
            isLoading = false,
            errorMessage = null
        )
    }

    fun nextPhaseAfter(current: RoleSessionPhase): RoleSessionPhase = when (current) {
        RoleSessionPhase.INTRO -> RoleSessionPhase.OPENING_TURN
        RoleSessionPhase.OPENING_TURN -> RoleSessionPhase.FOLLOW_UP_TURN
        RoleSessionPhase.FOLLOW_UP_TURN -> RoleSessionPhase.REFLECTION_FEEDBACK
        RoleSessionPhase.PAUSED -> RoleSessionPhase.OPENING_TURN
        RoleSessionPhase.REFLECTION_FEEDBACK, RoleSessionPhase.SAFETY_PAUSE -> current
    }

    /**
     * Converts a finished or safety-paused role session into a payload compatible with
     * deployed `firestore.rules` `coachSessions/{sessionId}` schema (zero schema edits needed).
     */
    fun toPersistableSummary(
        learner: LearnerProfile,
        snapshot: RoleSessionSnapshot
    ): PersistableRoleSessionPayload {
        val isSafety = snapshot.phase == RoleSessionPhase.SAFETY_PAUSE || snapshot.latestTurn?.safetyEscalated == true
        val fb = snapshot.latestTurn?.feedback
        val firstQ = if (isSafety) "" else snapshot.questionsAsked.getOrNull(0).orEmpty().take(300)
        val followQ = if (isSafety) "" else snapshot.questionsAsked.getOrNull(1).orEmpty().take(300)
        val suggestion = if (isSafety) "" else (
            fb?.offlineChallenge?.ifBlank { fb.nextPractice }
                ?: fb?.nextPractice
                ?: ""
            ).take(400)
        val closure = (
            fb?.encouragement?.ifBlank { fb.evidenceNote }
                ?: snapshot.latestTurn?.reaction
                ?: "Session completed at your own pace."
            ).take(400)

        val isEarlyOrInsufficient = !isSafety && (
            snapshot.finishedEarly ||
                (snapshot.childRepliesCount == 0 && fb?.evidenceSufficient != true) ||
                (fb != null && !fb.evidenceSufficient)
            )
        val baseModel = snapshot.latestTurn?.modelUsed.orEmpty().ifBlank { "gemini-4-hydrogen" }
        val taggedModel = if (isEarlyOrInsufficient) {
            val suffix = "|early"
            baseModel.take((100 - "role:${snapshot.roleId.code}|".length - suffix.length).coerceAtLeast(1)) + suffix
        } else {
            baseModel
        }

        return PersistableRoleSessionPayload(
            learnerId = learner.id,
            ageBand = CurriculumStageConfig.safeStorageBandFor(learner.ageBand),
            language = snapshot.language.take(120),
            encodedTopic = if (isSafety) {
                AIRoleRegistry.encodeTopic(snapshot.roleId, "Paused session")
            } else {
                AIRoleRegistry.encodeTopic(snapshot.roleId, snapshot.topic)
            },
            finalStage = if (isSafety) CoachStage.SAFETY_PAUSE else CoachStage.CLOSURE,
            firstQuestion = firstQ,
            followUpQuestion = followQ,
            practiceSuggestion = suggestion,
            closureMessage = closure,
            safetyEscalated = isSafety,
            guardrailPassed = snapshot.latestTurn?.guardrailPassed ?: true,
            encodedModelUsed = AIRoleRegistry.encodeModelUsed(snapshot.roleId, taggedModel)
        )
    }
}
