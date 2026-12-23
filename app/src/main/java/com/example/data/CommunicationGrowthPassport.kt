package com.example.data

/**
 * Longitudinal Communication Growth Passport (Phase 7).
 * Strictly separates all 5 evidence pillars:
 * A. Practice  B. Speaking  C. Storytelling  D. Real-World  E. Transfer
 * Reuses UnifiedProgressEngine — never creates a competing progress system.
 */
data class CommunicationGrowthPassport(
    val learnerName: String,
    val stage: CurriculumStageConfig.CurriculumStage,
    val currentLevel: CurriculumLevelId,
    // A. Practice Evidence
    val missionsCompleted: Int,
    val rolesPractised: List<AIRoleId>,
    val roleSessionsCompleted: Int,
    // B. Speaking Evidence (NO raw child transcripts stored here)
    val verifiedStudioAssessments: Int,
    val observedRubricHighlights: List<String>,
    // C. Storytelling Evidence
    val storiesExploredIds: Set<String>,
    val storytellingSessionsCount: Int,
    val storyComprehensionOrRetellReadyCount: Int,
    // D. Real-World Evidence
    val parentObservationsCount: Int,
    val teacherOrClassroomNotesCount: Int,
    val classroomChallengesConfirmed: Int,
    val currentLadderStep: SpeakingLadderStep,
    // E. Transfer Evidence
    val transferReport: RoleTransferAssessmentReport,
    val honestyDisclaimer: String
)

object CommunicationGrowthPassportBuilder {

    fun build(
        learner: LearnerProfile,
        missions: List<DailyMission>,
        evaluations: List<SpeechEvaluation>,
        coachSessions: List<CoachSession>,
        evidenceEntries: List<EvidenceEntry>,
        unifiedReport: UnifiedProgressReport
    ): CommunicationGrowthPassport {
        val stage = CurriculumStageConfig.stageForBand(learner.ageBand)

        // B. Verified rubric highlights only (never raw transcripts!)
        val rubricHighlights = evaluations
            .flatMap { it.parsedScores() }
            .filter { it.status == "SCORED" && it.score != null && it.score >= 3 }
            .map { "${it.dimensionLabel} (${it.score}/4)" }
            .distinct()
            .take(5)

        // C. Storytelling evidence (exclude safety-escalated, non-CLOSURE, and early-exit sessions)
        val validStorySessions = coachSessions.filter { session ->
            !session.safetyEscalated &&
                session.finalStage == CoachStage.CLOSURE.value &&
                !AIRoleRegistry.isEarlyOrInsufficientSession(session) &&
                (AIRoleRegistry.decodeRoleFromCoachSession(session) == AIRoleId.STORYTELLING_COACH ||
                    session.topic.contains("[Story:", ignoreCase = true))
        }
        val storiesIds = StoryLearningEngine.extractCompletedStoryIds(validStorySessions, evidenceEntries)
        val storySessions = validStorySessions.size

        // D. Real-world evidence (strictly separate parent vs teacher/classroom)
        val classroomNotes = evidenceEntries.filter {
            (it.sourceType == EvidenceSourceType.PARENT_OBSERVATION.value &&
                it.context.equals("Classroom", ignoreCase = true)) ||
                it.title.contains(ClassroomChallengeEngine.CHALLENGE_TAG_PREFIX, ignoreCase = true) ||
                it.title.contains("[Teacher]", ignoreCase = true)
        }
        val parentNotes = evidenceEntries.filter {
            it.sourceType == EvidenceSourceType.PARENT_OBSERVATION.value &&
                !it.context.equals("Classroom", ignoreCase = true) &&
                !it.title.contains(ClassroomChallengeEngine.CHALLENGE_TAG_PREFIX, ignoreCase = true)
        }
        val confirmedChallenges = classroomNotes.size
        val ladderStep = ClassroomChallengeEngine.currentLadderStep(
            coachSessions.filter { !it.safetyEscalated && !AIRoleRegistry.isEarlyOrInsufficientSession(it) },
            evidenceEntries
        )

        // E. Role Transfer report
        val transferReport = RoleTransferAssessmentEngine.evaluate(
            coachSessions = coachSessions,
            evaluations = evaluations,
            evidenceEntries = evidenceEntries
        )

        return CommunicationGrowthPassport(
            learnerName = learner.displayName,
            stage = stage,
            currentLevel = unifiedReport.curriculumStatus.currentLevel,
            missionsCompleted = missions.count { it.completed },
            rolesPractised = unifiedReport.rolesPractised,
            roleSessionsCompleted = unifiedReport.roleSessionsCompleted,
            verifiedStudioAssessments = evaluations.count { it.hasVerifiedSufficientEvidence() },
            observedRubricHighlights = rubricHighlights,
            storiesExploredIds = storiesIds,
            storytellingSessionsCount = storySessions,
            storyComprehensionOrRetellReadyCount = maxOf(storySessions, storiesIds.size),
            parentObservationsCount = parentNotes.size,
            teacherOrClassroomNotesCount = classroomNotes.size,
            classroomChallengesConfirmed = confirmedChallenges,
            currentLadderStep = ladderStep,
            transferReport = transferReport,
            honestyDisclaimer = "AI role-play, formal Studio rubrics, parent observations, and classroom notes are kept strictly separate. AI practice alone never counts as proof of real-world mastery."
        )
    }
}
