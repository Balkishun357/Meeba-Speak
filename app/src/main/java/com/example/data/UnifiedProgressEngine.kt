package com.example.data

/**
 * Role Transfer status measures whether a learner demonstrates a communication skill
 * across DIFFERENT contexts — never treating one AI conversation as real-world mastery.
 */
enum class RoleTransferStatus(val label: String, val description: String) {
    INSUFFICIENT_EVIDENCE(
        label = "Insufficient evidence",
        description = "Not enough verified speaking evidence yet to evaluate transfer."
    ),
    SINGLE_CONTEXT_ONLY(
        label = "One context only",
        description = "Seen in a single practice context; needs a second role or real-world check."
    ),
    TRANSFERRED_AI_CONTEXTS(
        label = "Transferring across AI roles",
        description = "Demonstrated across 2+ different AI roles or simulations."
    ),
    REAL_WORLD_VERIFIED(
        label = "Verified across AI & real world",
        description = "Supported by both AI practice and parent-observed real-world evidence."
    )
}

data class SkillTransferRecord(
    val domain: SkillDomainId,
    val evidenceCountsByContext: Map<EvidenceContextType, Int>,
    val rolesPractised: Set<AIRoleId>,
    val transferStatus: RoleTransferStatus,
    val verifiedCount: Int,
    val masteryLabel: String
)

data class UnifiedProgressReport(
    val stage: CurriculumStageConfig.CurriculumStage,
    val curriculumStatus: CurriculumLevelStatus,
    val activitiesCompleted: Int,
    val roleSessionsCompleted: Int,
    val estimatedSpeakingMinutes: Int,
    val evidenceCountsByContext: Map<EvidenceContextType, Int>,
    val rolesPractised: List<AIRoleId>,
    val rolesPractisedCounts: Map<AIRoleId, Int>,
    val recentRolesUsed: List<AIRoleId>,
    val skillTransferRecords: List<SkillTransferRecord>,
    val overallTransferStatus: RoleTransferStatus,
    val persistentImprovementGoal: String,
    val offlineChallengesCompletedOrAssigned: Int,
    val parentObservationsCount: Int,
    val weeklyActiveSessionsCount: Int,
    val weeklyPlan: WeeklyLearningPlan,
    val parentSummaryPlainLanguage: String,
    val honestyNote: String
)

/**
 * Unified Progress Intelligence & Role Transfer Engine across all 10 skill domains (S01–S10).
 *
 * Guarantees:
 * - Strictly separates 4 evidence source types (AI Conversation, AI Audience Simulation,
 *   Formal Studio Assessment, Parent-Observed Real-World).
 * - Does NOT treat single-role success as proof of real-world public-speaking mastery.
 * - Requires repeated, comparable evidence before unlocking higher curriculum levels.
 * - Does NOT infer personality, intelligence, psychological confidence, or hidden emotions.
 * - Exposes NO raw child conversation transcripts in parent-facing summaries.
 */
object UnifiedProgressEngine {

    private const val SEVEN_DAYS_MS = 7L * 24L * 60L * 60L * 1000L

    fun analyze(
        learner: LearnerProfile,
        missions: List<DailyMission>,
        evaluations: List<SpeechEvaluation>,
        coachSessions: List<CoachSession>,
        evidenceEntries: List<EvidenceEntry>,
        nowMillis: Long = System.currentTimeMillis()
    ): UnifiedProgressReport {
        val stage = CurriculumStageConfig.stageForBand(learner.ageBand)

        val validRoleSessions = coachSessions.filter {
            !it.safetyEscalated &&
                it.finalStage == CoachStage.CLOSURE.value &&
                !AIRoleRegistry.isEarlyOrInsufficientSession(it)
        }
        val rolesWithCounts = mutableMapOf<AIRoleId, Int>()
        val recentRoles = mutableListOf<AIRoleId>()
        val completedRolesThisWeek = mutableSetOf<AIRoleId>()
        val rolesWithEvidence = mutableSetOf<AIRoleId>()

        val domainContexts = SkillDomainId.entries.associateWith { mutableMapOf<EvidenceContextType, Int>() }
        val domainRoles = SkillDomainId.entries.associateWith { mutableSetOf<AIRoleId>() }

        var aiConvCount = 0
        var aiAudienceCount = 0
        var formalStudioCount = 0
        var parentRealWorldCount = 0
        var verifiedEvalCount = 0
        var weeklyCount = 0
        var estimatedMinutes = 0

        // 1. Classify AI role sessions (separating AI Audience Simulation from AI Conversations).
        validRoleSessions
            .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            .forEach { session ->
                val roleId = AIRoleRegistry.decodeRoleFromCoachSession(session)
                val roleDef = AIRoleRegistry.roleById(roleId)
                rolesWithCounts[roleId] = (rolesWithCounts[roleId] ?: 0) + 1
                recentRoles.add(roleId)
                rolesWithEvidence.add(roleId)
                estimatedMinutes += roleDef.defaultDurationMinutes

                val ts = session.createdAt?.toDate()?.time
                if (ts != null && nowMillis - ts <= SEVEN_DAYS_MS) {
                    weeklyCount++
                    completedRolesThisWeek.add(roleId)
                }

                val ctx = roleDef.evidenceContextType
                if (ctx == EvidenceContextType.AI_AUDIENCE_SIMULATION) aiAudienceCount++ else aiConvCount++

                val domainHits = (roleDef.primarySkillDomains + SkillDomainId.fromSkillText(session.topic)).toSet()
                domainHits.forEach { d ->
                    val map = domainContexts.getValue(d)
                    map[ctx] = (map[ctx] ?: 0) + 1
                    domainRoles.getValue(d).add(roleId)
                }
            }

        // 2. Classify Formal Speaking Studio Assessments (only SUFFICIENT evidence counts toward mastery).
        evaluations.forEach { eval ->
            val isVerified = eval.hasVerifiedSufficientEvidence()
            val ts = eval.createdAt?.toDate()?.time
            if (isVerified && ts != null && nowMillis - ts <= SEVEN_DAYS_MS) weeklyCount++

            if (isVerified) {
                estimatedMinutes += 4
                verifiedEvalCount++
                formalStudioCount++
                val domains = SkillDomainId.fromSkillText(eval.targetSkill)
                domains.forEach { d ->
                    val map = domainContexts.getValue(d)
                    map[EvidenceContextType.FORMAL_STUDIO_ASSESSMENT] =
                        (map[EvidenceContextType.FORMAL_STUDIO_ASSESSMENT] ?: 0) + 1
                }
            }
        }

        // 3. Classify Parent-Observed Real-World Evidence strictly by sourceType (never conflate ACTIVITY_EVIDENCE).
        val parentObs = evidenceEntries.filter {
            it.sourceType == EvidenceSourceType.PARENT_OBSERVATION.value
        }
        parentObs.forEach { entry ->
            parentRealWorldCount++
            val ts = entry.createdAt?.toDate()?.time
            if (ts != null && nowMillis - ts <= SEVEN_DAYS_MS) weeklyCount++
            val domains = SkillDomainId.fromSkillText("${entry.title} ${entry.context} ${entry.observedFact}")
            domains.forEach { d ->
                val map = domainContexts.getValue(d)
                map[EvidenceContextType.PARENT_OBSERVED_REAL_WORLD] =
                    (map[EvidenceContextType.PARENT_OBSERVED_REAL_WORLD] ?: 0) + 1
            }
        }

        val completedMissions = missions.filter { it.completed }
        completedMissions.forEach { m ->
            val ts = (m.updatedAt ?: m.createdAt)?.toDate()?.time
            if (ts != null && nowMillis - ts <= SEVEN_DAYS_MS) weeklyCount++
            estimatedMinutes += Regex("\\d+").find(m.duration)?.value?.toIntOrNull() ?: 6
        }

        val contextTotals = linkedMapOf(
            EvidenceContextType.AI_CONVERSATION to aiConvCount,
            EvidenceContextType.AI_AUDIENCE_SIMULATION to aiAudienceCount,
            EvidenceContextType.FORMAL_STUDIO_ASSESSMENT to formalStudioCount,
            EvidenceContextType.PARENT_OBSERVED_REAL_WORLD to parentRealWorldCount
        )

        val transferRecords = SkillDomainId.entries.map { domain ->
            val map = domainContexts.getValue(domain)
            val roles = domainRoles.getValue(domain)
            val total = map.values.sum()
            val hasAi = (map[EvidenceContextType.AI_CONVERSATION] ?: 0) > 0 ||
                (map[EvidenceContextType.AI_AUDIENCE_SIMULATION] ?: 0) > 0 ||
                (map[EvidenceContextType.FORMAL_STUDIO_ASSESSMENT] ?: 0) > 0
            val hasParent = (map[EvidenceContextType.PARENT_OBSERVED_REAL_WORLD] ?: 0) > 0
            val distinctContextCount = map.count { it.value > 0 }
            val status = when {
                total == 0 -> RoleTransferStatus.INSUFFICIENT_EVIDENCE
                hasAi && hasParent -> RoleTransferStatus.REAL_WORLD_VERIFIED
                roles.size >= 2 || distinctContextCount >= 2 -> RoleTransferStatus.TRANSFERRED_AI_CONTEXTS
                else -> RoleTransferStatus.SINGLE_CONTEXT_ONLY
            }
            val masteryLabel = when (status) {
                RoleTransferStatus.INSUFFICIENT_EVIDENCE -> "Not yet observed"
                RoleTransferStatus.SINGLE_CONTEXT_ONLY -> "Emerging (1 context)"
                RoleTransferStatus.TRANSFERRED_AI_CONTEXTS -> "Developing (multi-role)"
                RoleTransferStatus.REAL_WORLD_VERIFIED -> "Demonstrated (AI + real world)"
            }
            SkillTransferRecord(
                domain = domain,
                evidenceCountsByContext = map.toMap(),
                rolesPractised = roles.toSet(),
                transferStatus = status,
                verifiedCount = total,
                masteryLabel = masteryLabel
            )
        }

        val overallTransfer = when {
            transferRecords.any { it.transferStatus == RoleTransferStatus.REAL_WORLD_VERIFIED } ->
                RoleTransferStatus.REAL_WORLD_VERIFIED
            transferRecords.any { it.transferStatus == RoleTransferStatus.TRANSFERRED_AI_CONTEXTS } ->
                RoleTransferStatus.TRANSFERRED_AI_CONTEXTS
            aiConvCount + aiAudienceCount + formalStudioCount + parentRealWorldCount > 0 ->
                RoleTransferStatus.SINGLE_CONTEXT_ONLY
            else -> RoleTransferStatus.INSUFFICIENT_EVIDENCE
        }

        val curriculumStatus = CommunicationCurriculum.evaluateLevelStatus(
            stage = stage,
            verifiedAssessmentCount = verifiedEvalCount,
            distinctRolesWithEvidence = rolesWithEvidence,
            hasAudienceOrParentEvidence = aiAudienceCount > 0 || parentRealWorldCount > 0
        )

        // Identify persistent improvement focus safely (observed from evaluations, never personality traits).
        val topImprovementText = evaluations
            .flatMap { it.parsedImprovements() }
            .map { it.targetSkill.trim() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key
        val focusDomain = if (!topImprovementText.isNullOrBlank()) {
            SkillDomainId.fromSkillText(topImprovementText).first()
        } else {
            val allowedDomains = CommunicationCurriculum.levelById(curriculumStatus.currentLevel).skillDomains
            transferRecords
                .filter { it.domain in allowedDomains }
                .minByOrNull { it.verifiedCount }
                ?.domain
                ?: SkillDomainId.S01_SPEAKING_FUNDAMENTALS
        }

        val persistentGoal = topImprovementText?.let { "Consistent focus: $it" }
            ?: "Build evidence in ${focusDomain.label} across two different role contexts."

        val weeklyPlan = MultiRoleMissionCoordinator.buildWeeklyPlan(
            learner = learner,
            currentLevel = curriculumStatus.currentLevel,
            focusSkill = focusDomain,
            completedRolesThisWeek = completedRolesThisWeek
        )

        val parentSummary = buildString {
            append("${learner.displayName} is practising at ${curriculumStatus.currentLevel.code} (${curriculumStatus.currentLevel.title}). ")
            append("Completed ${validRoleSessions.size} role session(s), $verifiedEvalCount verified Studio assessment(s), ")
            append("and $parentRealWorldCount parent-observed real-world note(s). ")
            append("Role Transfer: ${overallTransfer.label}. ")
            if (curriculumStatus.evidenceShortfall != null) {
                append(curriculumStatus.evidenceShortfall)
            }
        }

        val completedMissionIds = completedMissions.mapNotNull { it.id.takeIf(String::isNotBlank) }.toSet()
        val standaloneVerifiedEvalCount = evaluations.count {
            it.hasVerifiedSufficientEvidence() && (it.missionId.isBlank() || it.missionId !in completedMissionIds)
        }

        return UnifiedProgressReport(
            stage = stage,
            curriculumStatus = curriculumStatus,
            activitiesCompleted = completedMissions.size + standaloneVerifiedEvalCount + validRoleSessions.size,
            roleSessionsCompleted = validRoleSessions.size,
            estimatedSpeakingMinutes = estimatedMinutes,
            evidenceCountsByContext = contextTotals,
            rolesPractised = rolesWithCounts.keys.toList(),
            rolesPractisedCounts = rolesWithCounts.toMap(),
            recentRolesUsed = recentRoles.distinct().take(6),
            skillTransferRecords = transferRecords,
            overallTransferStatus = overallTransfer,
            persistentImprovementGoal = persistentGoal,
            offlineChallengesCompletedOrAssigned = missions.count { it.optionalParentActivity.isNotBlank() },
            parentObservationsCount = parentRealWorldCount,
            weeklyActiveSessionsCount = weeklyCount,
            weeklyPlan = weeklyPlan,
            parentSummaryPlainLanguage = parentSummary,
            honestyNote = "Evidence separates AI practice from parent-observed real-world speaking. " +
                "Single AI conversations never count as proof of real-world public-speaking mastery."
        )
    }
}
