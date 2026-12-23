package com.example.data

/**
 * Thrown (returned via Result.failure) whenever the shared fail-closed safety gate
 * blocks or escalates input or AI-generated output.
 * Carries only safe child-facing messaging and privacy-first metadata.
 */
class SafetyGateException(
    val decision: SafetyDecision
) : IllegalStateException(decision.childFacingMessage)

data class InputPreScreenResult(
    val decision: SafetyDecision,
    val redactedText: String,
    val wasRedacted: Boolean
)

/**
 * Shared, mandatory, fail-closed safety enforcement layer for ALL Meeba Speak AI engines
 * and cached content readers.
 *
 * Design guarantees:
 * 1. Full-length overlapping chunk screening (never silently truncates past 3,000 chars).
 * 2. PII is ALWAYS redacted before reaching any LLM or storage layer.
 * 3. Unsafe AI output (BLOCK, ESCALATE, or failed REVISE) is NEVER returned as Result.success.
 * 4. Optional rewrite hook output is ALWAYS re-screened; failing re-screen fails closed to BLOCK.
 * 5. Validator safety failures also fail closed.
 * 6. Emits privacy-first safety events for BLOCK and ESCALATE.
 */
object AiOutputSafetyGate {

    /**
     * Pre-screens and PII-redacts user/parent/transcript input BEFORE any LLM request.
     * - BLOCK / ESCALATE -> emits safety event and returns Result.failure(SafetyGateException).
     * - REVISE (e.g., PII) -> returns redacted text so raw PII NEVER leaves the device.
     * - ALLOW -> returns clean redacted text (identical when no PII present).
     */
    suspend fun preScreenAndRedactInput(
        rawText: String,
        sourceType: SafetySourceType,
        ageBand: String,
        learnerId: String = "",
        onSafetyEvent: (suspend (SafetyDecision) -> Unit)? = null
    ): Result<InputPreScreenResult> {
        if (rawText.isBlank()) {
            return Result.success(
                InputPreScreenResult(
                    decision = ChildSafetyGuard.inspectLocally(
                        SafetyCheckRequest("", sourceType, ageBand, learnerId)
                    ),
                    redactedText = "",
                    wasRedacted = false
                )
            )
        }

        val decision = ChildSafetyGuard.inspectFullTextLocally(
            SafetyCheckRequest(
                contentText = rawText,
                sourceType = sourceType,
                ageBand = ageBand,
                learnerId = learnerId
            )
        )

        return when (decision.action) {
            SafetyAction.BLOCK, SafetyAction.ESCALATE -> {
                onSafetyEvent?.invoke(decision)
                Result.failure(SafetyGateException(decision))
            }
            SafetyAction.REVISE -> {
                // Verify redacted text does not still carry non-PII unsafe content (e.g. bullying).
                val redactedCheck = ChildSafetyGuard.inspectFullTextLocally(
                    SafetyCheckRequest(decision.redactedInput, sourceType, ageBand, learnerId)
                )
                if (redactedCheck.action == SafetyAction.BLOCK || redactedCheck.action == SafetyAction.ESCALATE) {
                    val escalated = redactedCheck.copy(learnerId = learnerId)
                    onSafetyEvent?.invoke(escalated)
                    Result.failure(SafetyGateException(escalated))
                } else {
                    Result.success(
                        InputPreScreenResult(
                            decision = decision,
                            redactedText = decision.redactedInput,
                            wasRedacted = decision.hadSensitiveData || decision.redactedInput != rawText.trim()
                        )
                    )
                }
            }
            SafetyAction.ALLOW -> Result.success(
                InputPreScreenResult(
                    decision = decision,
                    redactedText = decision.redactedInput,
                    wasRedacted = decision.hadSensitiveData
                )
            )
        }
    }

    /**
     * Mandatory fail-closed post-screen for ALL AI-generated outputs (child-facing & guardian-facing).
     * Never returns unsafe content as Result.success.
     */
    suspend fun <T> enforceOutput(
        payload: T,
        allOutputText: String,
        ageBand: String,
        learnerId: String = "",
        validatorSafetyPassed: Boolean = true,
        validatorSafetyIssues: List<String> = emptyList(),
        rewriteAttempt: (suspend (SafetyDecision) -> Result<Pair<String, T>>)? = null,
        onSafetyEvent: (suspend (SafetyDecision) -> Unit)? = null
    ): Result<T> {
        // 1. Fail closed on blank output text.
        if (allOutputText.isBlank()) {
            val blocked = SafetyDecision(
                action = SafetyAction.BLOCK,
                severity = SafetySeverity.MEDIUM,
                detectedCategories = emptyList(),
                requiresAdultReview = false,
                childFacingMessage = ChildSafetyGuard.SAFE_BLOCK_CHILD_MESSAGE,
                adultSummary = "AI output was empty and blocked fail-closed.",
                recommendedNextStep = "Please retry with a safe prompt.",
                sourceType = SafetySourceType.AI_CONTENT,
                ageBand = ageBand,
                learnerId = learnerId,
                screenedBy = "ai-output-safety-gate"
            )
            onSafetyEvent?.invoke(blocked)
            return Result.failure(SafetyGateException(blocked))
        }

        // 2. Deterministic full-length safety screen on ALL output fields combined.
        val localDecision = ChildSafetyGuard.inspectFullTextLocally(
            SafetyCheckRequest(
                contentText = allOutputText,
                sourceType = SafetySourceType.AI_CONTENT,
                ageBand = ageBand,
                learnerId = learnerId
            )
        ).copy(screenedBy = "ai-output-safety-gate")

        if (localDecision.action == SafetyAction.BLOCK || localDecision.action == SafetyAction.ESCALATE) {
            onSafetyEvent?.invoke(localDecision)
            return Result.failure(SafetyGateException(localDecision))
        }

        // 3. Enforce validator safety failures fail-closed too.
        val validatorFailed = !validatorSafetyPassed && validatorSafetyIssues.isNotEmpty()
        if (localDecision.action == SafetyAction.ALLOW && !validatorFailed) {
            return Result.success(payload)
        }

        // 4. REVISE path (or validator safety warning): attempt rewrite if supplied, then RE-SCREEN!
        val reviseReason = if (localDecision.action == SafetyAction.REVISE) {
            localDecision
        } else {
            localDecision.copy(
                action = SafetyAction.REVISE,
                severity = SafetySeverity.MEDIUM,
                adultSummary = "AI output failed safety guardrail checks (${validatorSafetyIssues.size} issue(s)).",
                recommendedNextStep = "Content was paused because it did not pass safety checks."
            )
        }

        if (rewriteAttempt != null) {
            val rewriteResult = rewriteAttempt(reviseReason)
            if (rewriteResult.isSuccess) {
                val (rewrittenText, rewrittenPayload) = rewriteResult.getOrThrow()
                val reCheck = ChildSafetyGuard.inspectFullTextLocally(
                    SafetyCheckRequest(
                        contentText = rewrittenText,
                        sourceType = SafetySourceType.AI_CONTENT,
                        ageBand = ageBand,
                        learnerId = learnerId
                    )
                )
                if (reCheck.action == SafetyAction.ALLOW && rewrittenText.isNotBlank()) {
                    return Result.success(rewrittenPayload)
                }
                // Rewritten output still unsafe -> fail closed to stricter of BLOCK / ESCALATE!
                val upgradedAction = ChildSafetyGuard.stricterAction(SafetyAction.BLOCK, reCheck.action)
                val upgraded = reCheck.copy(
                    action = upgradedAction,
                    severity = ChildSafetyGuard.stricterSeverity(SafetySeverity.MEDIUM, reCheck.severity),
                    requiresAdultReview = reCheck.requiresAdultReview || upgradedAction == SafetyAction.ESCALATE,
                    childFacingMessage = if (upgradedAction == SafetyAction.ESCALATE) {
                        ChildSafetyGuard.SAFE_ESCALATE_BOUNDARY_MESSAGE
                    } else {
                        ChildSafetyGuard.SAFE_BLOCK_CHILD_MESSAGE
                    },
                    adultSummary = "AI rewrite still failed safety checks and was blocked.",
                    sourceType = SafetySourceType.AI_CONTENT,
                    ageBand = ageBand,
                    learnerId = learnerId,
                    screenedBy = "ai-output-safety-gate"
                )
                onSafetyEvent?.invoke(upgraded)
                return Result.failure(SafetyGateException(upgraded))
            }
        }

        // No rewrite hook (or rewrite failed) -> fail closed to BLOCK!
        val blocked = reviseReason.copy(
            action = SafetyAction.BLOCK,
            severity = ChildSafetyGuard.stricterSeverity(SafetySeverity.MEDIUM, reviseReason.severity),
            childFacingMessage = ChildSafetyGuard.SAFE_BLOCK_CHILD_MESSAGE,
            adultSummary = reviseReason.adultSummary.ifBlank {
                "AI output required revision but no safe rewrite was available; blocked fail-closed."
            },
            safeRevision = "",
            screenedBy = "ai-output-safety-gate"
        )
        onSafetyEvent?.invoke(blocked)
        return Result.failure(SafetyGateException(blocked))
    }

    /**
     * Synchronous cached/legacy record screening before rendering persisted Firestore records.
     * Ensures older content created prior to the Child Safety Guard cannot bypass current rules.
     */
    fun screenCachedRecord(
        text: String,
        sourceType: SafetySourceType,
        ageBand: String,
        learnerId: String = ""
    ): SafetyDecision {
        if (text.isBlank()) {
            return SafetyDecision(
                action = SafetyAction.ALLOW,
                severity = SafetySeverity.NONE,
                detectedCategories = emptyList(),
                requiresAdultReview = false,
                childFacingMessage = ChildSafetyGuard.SAFE_ALLOW_CHILD_MESSAGE,
                adultSummary = "Empty cached text.",
                sourceType = sourceType,
                ageBand = ageBand,
                learnerId = learnerId,
                screenedBy = "cache-safety-screen"
            )
        }
        return ChildSafetyGuard.inspectFullTextLocally(
            SafetyCheckRequest(
                contentText = text,
                sourceType = sourceType,
                ageBand = ageBand,
                learnerId = learnerId
            )
        ).copy(screenedBy = "cache-safety-screen")
    }

    fun isCachedMissionSafe(mission: DailyMission): SafetyDecision = screenCachedRecord(
        text = buildString {
            append(mission.title).append(' ')
            append(mission.instructions).append(' ')
            append(mission.objective).append(' ')
            mission.guidingQuestions.forEach { append(it).append(' ') }
            append(mission.practiceTarget).append(' ')
            append(mission.optionalParentActivity).append(' ')
            append(mission.completionCriteria)
        },
        sourceType = SafetySourceType.ACTIVITY_INSTRUCTIONS,
        ageBand = mission.ageBand,
        learnerId = mission.learnerId
    )

    fun isCachedEvaluationSafe(eval: SpeechEvaluation): SafetyDecision = screenCachedRecord(
        text = buildString {
            append(eval.activityInstructions).append(' ')
            append(eval.transcriptPreview).append(' ')
            eval.strengths.forEach { append(it).append(' ') }
            eval.parsedScores().forEach { append(it.rationale).append(' ') }
            eval.parsedEvidence().forEach { append(it.note).append(' ').append(it.quoteOrFeature).append(' ') }
            eval.parsedImprovements().forEach { append(it.targetSkill).append(' ').append(it.action).append(' ') }
        },
        sourceType = SafetySourceType.AI_CONTENT,
        ageBand = eval.ageBand,
        learnerId = eval.learnerId
    )

    fun isCachedReportSafe(report: IntelligenceReport): SafetyDecision = screenCachedRecord(
        text = buildString {
            append(report.learnerStage).append(' ')
            append(report.recommendedLevelLabel).append(' ')
            append(report.recommendedLevelRationale).append(' ')
            report.parsedSkills().forEach { append(it.skill).append(' ').append(it.evidence).append(' ') }
            report.parsedPracticeTargets().forEach { append(it.objective).append(' ').append(it.bilingualActivity).append(' ') }
            report.parsedEvidenceGaps().forEach { append(it.area).append(' ').append(it.unknownDetail).append(' ') }
        },
        sourceType = SafetySourceType.AI_CONTENT,
        ageBand = report.ageBandUsed,
        learnerId = report.learnerId
    )

    fun isCachedProgressReportSafe(report: ProgressReport): SafetyDecision {
        val summary = report.parsedSummary()
        return screenCachedRecord(
            text = buildString {
                append(summary.summaryText).append(' ')
                append(summary.baselineComparison).append(' ')
                append(summary.participationVsMastery).append(' ')
                append(summary.parentReportPlainLanguage).append(' ')
                val quality = report.parsedEvidenceQuality()
                append(quality.rubricOrDifficultyChanges).append(' ')
                quality.insufficientOrContradictoryNotes.forEach { append(it).append(' ') }
                report.strengths.forEach { append(it).append(' ') }
                report.parsedSkillTrends().forEach { append(it.skill).append(' ').append(it.evidenceSummary).append(' ') }
                report.parsedPracticePriorities().forEach { append(it.skill).append(' ').append(it.reason).append(' ').append(it.nextObjective).append(' ') }
                report.parsedRecommendedActivities().forEach { append(it.title).append(' ').append(it.parentTip).append(' ') }
            },
            sourceType = SafetySourceType.AI_CONTENT,
            ageBand = report.ageBandUsed,
            learnerId = report.learnerId
        )
    }

    fun isCachedCoachSessionSafe(session: CoachSession): SafetyDecision = screenCachedRecord(
        text = buildString {
            append(session.topic).append(' ')
            append(session.firstQuestion).append(' ')
            append(session.followUpQuestion).append(' ')
            append(session.practiceSuggestion).append(' ')
            append(session.closureMessage)
        },
        sourceType = SafetySourceType.AI_CONTENT,
        ageBand = session.ageBand,
        learnerId = session.learnerId
    )
}
