package com.example.data

/**
 * Distinct assessment contexts tracked by the Role Transfer Assessment Engine.
 * Explicitly separates conversational AI practice from public presentation AI and real-world observations.
 */
enum class TransferContextChannel(val label: String, val isRealWorld: Boolean) {
    AI_FRIEND("AI Friend (Conversational)", false),
    AI_TEACHER("AI Teacher (Explaining)", false),
    AI_INTERVIEWER("AI Interviewer (Spontaneous)", false),
    AI_AUDIENCE("AI Audience (Presentation)", false),
    SPEAKING_STUDIO("Speaking Studio (Rubric)", false),
    PARENT_OBSERVATION("Parent Observation (Real World)", true),
    TEACHER_OBSERVATION("Teacher Observation (Real World)", true)
}

data class RoleTransferDomainAssessment(
    val domain: SkillDomainId,
    val objectiveKey: String,
    val observationsByChannel: Map<TransferContextChannel, Int>,
    val status: RoleTransferStatus,
    val conversationalReady: Boolean,
    val presentationReady: Boolean,
    val gapExplanation: String,
    val consistentMasteryVerified: Boolean
)

data class RoleTransferAssessmentReport(
    val domainAssessments: List<RoleTransferDomainAssessment>,
    val overallStatus: RoleTransferStatus,
    val comparableObservationsCount: Int,
    val methodologyNote: String
)

/**
 * Compares sufficiently similar learning objectives across AI roles, Speaking Studio,
 * and parent/teacher observations.
 *
 * Guarantees:
 * - Recognises that explaining to AI Friend != presenting to AI Audience.
 * - Requires repeated evidence before declaring consistent mastery.
 * - Does NOT emit a universal confidence score or infer psychological traits.
 */
object RoleTransferAssessmentEngine {

    fun evaluate(
        coachSessions: List<CoachSession>,
        evaluations: List<SpeechEvaluation>,
        evidenceEntries: List<EvidenceEntry>
    ): RoleTransferAssessmentReport {
        val validSessions = coachSessions.filter {
            !it.safetyEscalated &&
                it.finalStage == CoachStage.CLOSURE.value &&
                !AIRoleRegistry.isEarlyOrInsufficientSession(it)
        }
        val channelMapByDomain = SkillDomainId.entries.associateWith { mutableMapOf<TransferContextChannel, Int>() }
        var totalComparable = 0

        validSessions.forEach { session ->
            val role = AIRoleRegistry.decodeRoleFromCoachSession(session)
            val channel = when (role) {
                AIRoleId.TEACHER -> TransferContextChannel.AI_TEACHER
                AIRoleId.INTERVIEWER -> TransferContextChannel.AI_INTERVIEWER
                AIRoleId.AUDIENCE -> TransferContextChannel.AI_AUDIENCE
                AIRoleId.FRIEND,
                AIRoleId.COACH,
                AIRoleId.PAPA_LISTENER,
                AIRoleId.MUMMY_QUESTIONER,
                AIRoleId.DEBATE_PARTNER,
                AIRoleId.STORYTELLING_COACH -> TransferContextChannel.AI_FRIEND
            }
            val domains = (AIRoleRegistry.roleById(role).primarySkillDomains + SkillDomainId.fromSkillText(session.topic)).toSet()
            domains.forEach { d ->
                val map = channelMapByDomain.getValue(d)
                map[channel] = (map[channel] ?: 0) + 1
            }
            totalComparable++
        }

        evaluations.forEach { eval ->
            if (!eval.hasVerifiedSufficientEvidence()) return@forEach
            val domains = SkillDomainId.fromSkillText(eval.targetSkill)
            domains.forEach { d ->
                val map = channelMapByDomain.getValue(d)
                map[TransferContextChannel.SPEAKING_STUDIO] =
                    (map[TransferContextChannel.SPEAKING_STUDIO] ?: 0) + 1
            }
            totalComparable++
        }

        evidenceEntries.forEach { entry ->
            val isExplicitTeacher = entry.title.contains("[Teacher]", ignoreCase = true)
            val isParentObserved = entry.sourceType == EvidenceSourceType.PARENT_OBSERVATION.value
            val isClassroom = isExplicitTeacher ||
                (isParentObserved && entry.context.equals("Classroom", ignoreCase = true))
            val isRealWorld = isParentObserved || isExplicitTeacher
            if (!isRealWorld) return@forEach
            val channel = if (isClassroom) {
                TransferContextChannel.TEACHER_OBSERVATION
            } else {
                TransferContextChannel.PARENT_OBSERVATION
            }
            val domains = SkillDomainId.fromSkillText("${entry.title} ${entry.context} ${entry.observedFact}")
            domains.forEach { d ->
                val map = channelMapByDomain.getValue(d)
                map[channel] = (map[channel] ?: 0) + 1
            }
            totalComparable++
        }

        val assessments = SkillDomainId.entries.map { domain ->
            val counts = channelMapByDomain.getValue(domain)
            val conv = (counts[TransferContextChannel.AI_FRIEND] ?: 0) +
                (counts[TransferContextChannel.AI_TEACHER] ?: 0) +
                (counts[TransferContextChannel.AI_INTERVIEWER] ?: 0)
            val presentation = (counts[TransferContextChannel.AI_AUDIENCE] ?: 0)
            val studio = (counts[TransferContextChannel.SPEAKING_STUDIO] ?: 0)
            val realWorld = (counts[TransferContextChannel.PARENT_OBSERVATION] ?: 0) +
                (counts[TransferContextChannel.TEACHER_OBSERVATION] ?: 0)
            val total = counts.values.sum()
            val distinctChannels = counts.count { it.value > 0 }

            val status = when {
                total == 0 -> RoleTransferStatus.INSUFFICIENT_EVIDENCE
                realWorld > 0 && (conv + presentation + studio) > 0 -> RoleTransferStatus.REAL_WORLD_VERIFIED
                distinctChannels >= 2 -> RoleTransferStatus.TRANSFERRED_AI_CONTEXTS
                else -> RoleTransferStatus.SINGLE_CONTEXT_ONLY
            }

            // Explicit rule: consistent mastery requires repeated evidence across 2+ AI contexts AND real-world check.
            val consistentMastery = realWorld >= 1 && (conv + presentation + studio) >= 2

            val gap = when {
                total == 0 -> "No verified evidence yet for ${domain.label}."
                conv > 0 && presentation == 0 && realWorld == 0 ->
                    "Practised conversationally, not yet demonstrated to AI Audience or in a real-world check."
                presentation > 0 && realWorld == 0 ->
                    "Practised with AI Audience — confirm with one real-world parent or classroom observation."
                realWorld > 0 && (conv + presentation + studio) == 0 ->
                    "Real-world note recorded; add AI or Studio rubric practice for comparison."
                consistentMastery -> "Repeated evidence verified across AI and real-world contexts."
                else -> "Needs one more comparable context to confirm consistent transfer."
            }

            RoleTransferDomainAssessment(
                domain = domain,
                objectiveKey = domain.code,
                observationsByChannel = counts.toMap(),
                status = status,
                conversationalReady = conv >= 1,
                presentationReady = presentation >= 1,
                gapExplanation = gap,
                consistentMasteryVerified = consistentMastery
            )
        }

        val overall = when {
            assessments.any { it.status == RoleTransferStatus.REAL_WORLD_VERIFIED } -> RoleTransferStatus.REAL_WORLD_VERIFIED
            assessments.any { it.status == RoleTransferStatus.TRANSFERRED_AI_CONTEXTS } -> RoleTransferStatus.TRANSFERRED_AI_CONTEXTS
            totalComparable > 0 -> RoleTransferStatus.SINGLE_CONTEXT_ONLY
            else -> RoleTransferStatus.INSUFFICIENT_EVIDENCE
        }

        return RoleTransferAssessmentReport(
            domainAssessments = assessments,
            overallStatus = overall,
            comparableObservationsCount = totalComparable,
            methodologyNote = "Compares matching skill objectives across AI Friend, AI Teacher, AI Interviewer, AI Audience, Speaking Studio, and parent/teacher observations. No universal confidence score or personality label is generated."
        )
    }
}
