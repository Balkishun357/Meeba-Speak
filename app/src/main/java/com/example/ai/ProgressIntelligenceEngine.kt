package com.example.ai

import android.util.Log
import com.example.data.ProgressHistoryInput
import com.example.data.ProgressReportValidator
import com.example.data.ValidatedProgressReportPayload
import com.example.diagnostics.AiRetryAndFailoverExecutor
import com.example.diagnostics.ErrorOriginContext
import com.example.diagnostics.MeebaDiagnosticException
import com.example.diagnostics.MeebaErrorReporter
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException

private const val TAG = "ProgressIntelEngine"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

data class ProgressGenResult(
    val validated: ValidatedProgressReportPayload,
    val modelUsed: String
)

class ProgressIntelligenceEngine {

    private val systemInstructionText = """
        SYSTEM ROLE:
        You are the Progress Intelligence Engine of Meeba Speak.
        Analyse a child's verified learning history over time.

        OBJECTIVES:
        1. Identify consistent improvements ONLY where comparable evidence exists across time.
        2. Identify skills requiring additional practice.
        3. Explicitly distinguish participation (completing missions/coach sessions) from skill mastery (verified assessment evidence).
        4. Identify insufficient or contradictory evidence honestly.
        5. Recommend the next age-appropriate learning objectives.
        6. Generate a warm, clear, understandable parent report in plain language.

        STRICT RULES:
        - Use ONLY the available evidence provided in the prompt. Never fabricate dates, scores, quotes, or progress.
        - Compare the child ONLY against their own baseline and prior records — never peers, siblings, or averages.
        - Explicitly account for changes in rubrics (rubric_id), age bands, and activity difficulty across time.
        - Do NOT set trend_status to "IMPROVING" unless comparable evidence exists (for example, 2+ matched rubric evaluations or 2+ longitudinal snapshots). Otherwise use "STEADY", "PARTICIPATION_ONLY", "NEEDS_PRACTICE", "CONTRADICTORY", or "INSUFFICIENT_EVIDENCE".
        - Do NOT make medical, developmental, or psychological conclusions.
        - Do NOT predict future success, IQ, or intelligence.
        - Respect Hindi-English bilingual code-switching naturally.
        - Output strictly raw JSON matching the provided schema.
    """.trimIndent()

    private val responseSchema: Schema = Schema.obj(
        properties = mapOf(
            "overall_learning_summary" to Schema.obj(
                properties = mapOf(
                    "summary_text" to Schema.string(description = "Evidence-grounded synthesis of verified learning history"),
                    "baseline_comparison" to Schema.string(description = "Comparison strictly against this child's own baseline"),
                    "participation_vs_mastery" to Schema.string(description = "Explicit distinction between activity participation and verified skill mastery"),
                    "parent_report_plain_language" to Schema.string(description = "Warm, jargon-free, supportive summary for parents")
                )
            ),
            "skill_trends" to Schema.array(
                description = "Observed skill trends across available evidence",
                items = Schema.obj(
                    properties = mapOf(
                        "skill" to Schema.string(),
                        "trend_status" to Schema.string(
                            description = "One of IMPROVING, STEADY, NEEDS_PRACTICE, PARTICIPATION_ONLY, INSUFFICIENT_EVIDENCE, CONTRADICTORY"
                        ),
                        "comparable_evidence" to Schema.boolean(
                            description = "True only when comparable rubric/baseline observations exist over time"
                        ),
                        "rubric_or_difficulty_note" to Schema.string(
                            description = "Note on rubric_id, age band, or difficulty changes affecting comparability"
                        ),
                        "evidence_summary" to Schema.string(
                            description = "Short factual summary grounded strictly in supplied records"
                        )
                    )
                )
            ),
            "evidence_quality" to Schema.obj(
                properties = mapOf(
                    "overall_rating" to Schema.string(description = "One of STRONG, MODERATE, LIMITED, INSUFFICIENT"),
                    "rubric_or_difficulty_changes" to Schema.string(
                        description = "Clear explanation of any rubric or difficulty changes across history"
                    ),
                    "insufficient_or_contradictory_notes" to Schema.array(
                        description = "Specific gaps, missing observations, or conflicting signals across sources",
                        items = Schema.string()
                    )
                )
            ),
            "strengths" to Schema.array(
                description = "Observed communication strengths strictly supported by evidence",
                items = Schema.string()
            ),
            "practice_priorities" to Schema.array(
                description = "Skills needing additional practice with next learning objectives",
                items = Schema.obj(
                    properties = mapOf(
                        "skill" to Schema.string(),
                        "reason" to Schema.string(),
                        "next_objective" to Schema.string(),
                        "grounded_in" to Schema.string()
                    )
                )
            ),
            "recommended_activities" to Schema.array(
                description = "Practical, low-screen-time, age-appropriate activities",
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(),
                        "focus_skill" to Schema.string(),
                        "language_mode" to Schema.string(),
                        "duration" to Schema.string(),
                        "activity_type" to Schema.string(),
                        "parent_tip" to Schema.string()
                    )
                )
            )
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = this@ProgressIntelligenceEngine.responseSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun buildModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = buildConfig(level),
            systemInstruction = content { text(systemInstructionText) }
        )

    private val primaryModel by lazy {
        // gemini-4-hydrogen rejects ThinkingLevel.MINIMAL with HTTP 400; use LOW.
        buildModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        buildModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    suspend fun analyzeProgress(
        input: ProgressHistoryInput,
        onProgressText: (String) -> Unit,
        onSafetyEvent: (suspend (com.example.data.SafetyDecision) -> Unit)? = null
    ): Result<ProgressGenResult> {
        val teacherCheck = if (input.teacherObservationsAuthorized && input.teacherObservationsText.isNotBlank()) {
            com.example.data.AiOutputSafetyGate.preScreenAndRedactInput(
                rawText = input.teacherObservationsText,
                sourceType = com.example.data.SafetySourceType.USER_INPUT,
                ageBand = input.learner.ageBand,
                learnerId = input.learner.id,
                onSafetyEvent = onSafetyEvent
            )
        } else null
        if (teacherCheck?.isFailure == true) return Result.failure(teacherCheck.exceptionOrNull()!!)

        val redactedEvidence = input.evidenceEntries.map { entry ->
            entry.copy(
                title = com.example.data.ChildSafetyGuard.redactSensitiveInfo(entry.title),
                observedFact = com.example.data.ChildSafetyGuard.redactSensitiveInfo(entry.observedFact),
                parentNote = com.example.data.ChildSafetyGuard.redactSensitiveInfo(entry.parentNote)
            )
        }
        val redactedInput = input.copy(
            learner = input.learner.copy(
                baselineSummary = com.example.data.ChildSafetyGuard.redactSensitiveInfo(input.learner.baselineSummary),
                bilingualBalanceNote = com.example.data.ChildSafetyGuard.redactSensitiveInfo(input.learner.bilingualBalanceNote)
            ),
            evidenceEntries = redactedEvidence,
            teacherObservationsText = teacherCheck?.getOrNull()?.redactedText.orEmpty()
        )

        val prompt = buildPrompt(redactedInput)
        return try {
            val routing = RemoteEngineRoutingHelper.resolve("ProgressIntelligenceEngine")
            if (!routing.enabled) {
                return Result.failure(IllegalStateException("Progress intelligence is temporarily paused for updates."))
            }
            val primaryLvl = RemoteEngineRoutingHelper.primaryThinkingLevel(routing)
            val fallbackLvl = RemoteEngineRoutingHelper.fallbackThinkingLevel(routing)
            val (usedModel, rawJson) = AiRetryAndFailoverExecutor.default.execute(
                component = "ProgressIntelligenceEngine",
                operation = "analyzeProgress",
                primaryModel = routing.primaryModel,
                fallbackModel = routing.fallbackModel,
                primaryTimeoutMs = PRIMARY_TIMEOUT_MS,
                fallbackTimeoutMs = FALLBACK_TIMEOUT_MS,
                onPrimaryCall = {
                    val buffer = StringBuilder()
                    buildModel(routing.primaryModel, primaryLvl).generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            buffer.append(delta)
                            onProgressText("Synthesizing verified history… (${buffer.length} chars)")
                        }
                    }
                    buffer.toString()
                },
                onFallbackCall = {
                    val buffer = StringBuilder()
                    buildModel(routing.fallbackModel, fallbackLvl).generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            buffer.append(delta)
                            onProgressText("Synthesizing verified history… (${buffer.length} chars)")
                        }
                    }
                    buffer.toString()
                }
            )

            if (rawJson.isBlank()) {
                val emptyErr = IllegalStateException("AI returned an empty progress report.")
                val diag = MeebaErrorReporter.report(
                    emptyErr,
                    ErrorOriginContext("ProgressIntelligenceEngine", "analyzeProgress", modelId = usedModel)
                )
                return Result.failure(MeebaDiagnosticException(diag, emptyErr))
            }

            val parsed = ProgressReportValidator.parseAndValidate(rawJson, redactedInput)
                .getOrElse { parseErr ->
                    val diag = MeebaErrorReporter.report(
                        parseErr,
                        ErrorOriginContext("ProgressIntelligenceEngine", "analyzeProgress", sessionPhase = "PARSE", modelId = usedModel)
                    )
                    return Result.failure(MeebaDiagnosticException(diag, parseErr))
                }

            val allOutputProse = buildString {
                append(parsed.overallSummary.summaryText).append(' ')
                append(parsed.overallSummary.baselineComparison).append(' ')
                append(parsed.overallSummary.participationVsMastery).append(' ')
                append(parsed.overallSummary.parentReportPlainLanguage).append(' ')
                parsed.skillTrends.forEach { append(it.skill).append(' ').append(it.evidenceSummary).append(' ') }
                append(parsed.evidenceQuality.rubricOrDifficultyChanges).append(' ')
                parsed.evidenceQuality.insufficientOrContradictoryNotes.forEach { append(it).append(' ') }
                parsed.strengths.forEach { append(it).append(' ') }
                parsed.practicePriorities.forEach { append(it.skill).append(' ').append(it.reason).append(' ').append(it.nextObjective).append(' ') }
                parsed.recommendedActivities.forEach { append(it.title).append(' ').append(it.parentTip).append(' ') }
            }

            val safetyIssues = parsed.flaggedIssues.filter {
                it.startsWith("Medical/psychological") || it.startsWith("Prediction/peer-comparison")
            }

            com.example.data.AiOutputSafetyGate.enforceOutput(
                payload = ProgressGenResult(validated = parsed, modelUsed = usedModel),
                allOutputText = allOutputProse,
                ageBand = input.learner.ageBand,
                learnerId = input.learner.id,
                validatorSafetyPassed = safetyIssues.isEmpty(),
                validatorSafetyIssues = safetyIssues,
                onSafetyEvent = onSafetyEvent
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val wrapped = if (e is MeebaDiagnosticException) e else {
                val diag = MeebaErrorReporter.report(
                    e,
                    ErrorOriginContext("ProgressIntelligenceEngine", "analyzeProgress", modelId = PRIMARY_MODEL)
                )
                MeebaDiagnosticException(diag, e)
            }
            Result.failure(wrapped)
        }
    }

    private fun buildPrompt(input: ProgressHistoryInput): String {
        val learner = input.learner
        val reportsText = if (input.reports.isEmpty()) {
            "NONE (no learner intelligence snapshots yet)."
        } else {
            input.reports.take(6).mapIndexed { idx, r ->
                val label = if (idx == 0) "CURRENT_SNAPSHOT" else "PREVIOUS_SNAPSHOT_${idx}"
                val skills = r.parsedSkills().joinToString("; ") { "${it.skill} (${it.verificationStatus})" }.ifBlank { "none" }
                val targets = r.parsedPracticeTargets().joinToString("; ") { it.objective }.ifBlank { "none" }
                "$label | AgeBand=${r.ageBandUsed} | Stage=${r.learnerStage} | Level=${r.recommendedLevel} | EvidenceUsed=${r.evidenceCountUsed} | Skills=[$skills] | Targets=[$targets]"
            }.joinToString("\n")
        }

        val evalsText = if (input.evaluations.isEmpty()) {
            "NONE (no speech evaluations recorded yet)."
        } else {
            input.evaluations.take(8).mapIndexed { idx, e ->
                val scored = e.parsedScores()
                    .joinToString(", ") { s ->
                        if (s.status == "SCORED" && s.score != null) "${s.dimensionKey}=${s.score}/4"
                        else "${s.dimensionKey}=INSUFFICIENT_EVIDENCE"
                    }
                "EVAL_${idx + 1} | AgeBand=${e.ageBand} | Rubric=${e.rubricId} | Skill=${e.targetSkill} | Lang=${e.language} | Sufficiency=${e.parsedQuality().evidenceSufficiency} | Scores=[$scored] | Strengths=[${e.strengths.joinToString("; ")}]"
            }.joinToString("\n")
        }

        val completedText = if (input.completedMissions.isEmpty() && input.coachSessionCount == 0) {
            "NONE (no completed missions or coach sessions yet)."
        } else {
            val mLines = input.completedMissions.take(10).joinToString("\n") { m ->
                "- Mission completed: ${m.title} | Skill=${m.targetSkill} | Difficulty=${m.difficulty} | Rubric=${m.rubricId} | Lang=${m.language}"
            }
            val coachLine = "- Short Speaking Coach warm-up sessions completed (participation only, no raw replies saved): ${input.coachSessionCount}"
            listOfNotNull(mLines.takeIf { it.isNotBlank() }, coachLine).joinToString("\n")
        }

        val activityEvText = if (input.activityEvidence.isEmpty()) {
            "NONE."
        } else {
            input.activityEvidence.take(10).joinToString("\n") {
                "- [${it.activityDateLabel.ifBlank { "Date unknown" }} | ${it.context} | ${it.languageUsed}] ${it.title}: ${it.observedFact}"
            }
        }

        val parentObsText = if (input.parentObservations.isEmpty()) {
            "NONE."
        } else {
            input.parentObservations.take(10).joinToString("\n") {
                "- [${it.activityDateLabel.ifBlank { "Date unknown" }} | ${it.context} | ${it.languageUsed}] ${it.title}: ${it.observedFact}"
            }
        }

        val teacherSection = if (input.teacherObservationsAuthorized && input.teacherObservationsText.isNotBlank()) {
            "AUTHORISED TEACHER OBSERVATIONS:\n${input.teacherObservationsText.trim().take(1500)}"
        } else {
            "TEACHER OBSERVATIONS: NOT AUTHORISED / NOT INCLUDED (do not invent or infer teacher input)."
        }

        return """
            Analyse this child's verified learning history strictly using ONLY the data below.

            LEARNER PROFILE & OWN BASELINE:
            - Name: ${learner.displayName}
            - Age band: ${learner.ageBand} | Grade: ${learner.grade}
            - Preferred language: ${learner.preferredLanguage}
            - Baseline summary: ${learner.baselineSummary.ifBlank { "UNKNOWN (no baseline text recorded)" }}
            - Bilingual context: ${learner.bilingualBalanceNote.ifBlank { "Not specified" }}

            COMPARABILITY METADATA:
            - Comparable evidence available for IMPROVING claims? ${if (input.hasComparableEvidence) "YES" else "NO (DO NOT mark any skill trend as IMPROVING)"}
            - Distinct rubrics used: ${input.distinctRubricIds.joinToString(", ").ifBlank { "None" }}
            - Distinct mission difficulties: ${input.distinctDifficulties.joinToString(", ").ifBlank { "None" }}
            - Rubric or difficulty changed across history? ${if (input.hasRubricOrDifficultyChange) "YES (explicitly explain in rubric_or_difficulty_changes)" else "NO"}
            - Total participation items (completed missions + coach sessions): ${input.totalParticipationCount}

            PREVIOUS & CURRENT ASSESSMENTS (SNAPSHOTS):
            $reportsText

            SKILL-LEVEL SPEECH EVALUATIONS:
            $evalsText

            COMPLETED ACTIVITIES (PARTICIPATION — NOT AUTOMATIC MASTERY):
            $completedText

            VERIFIED ACTIVITY EVIDENCE:
            $activityEvText

            PARENT OBSERVATIONS:
            $parentObsText

            $teacherSection

            CRITICAL INSTRUCTIONS:
            1. Compare strictly against ${learner.displayName}'s own baseline and prior records.
            2. Clearly distinguish participation (${input.totalParticipationCount} completed activities/sessions) from verified skill mastery.
            3. If comparable evidence is NO, do NOT use trend_status "IMPROVING" anywhere.
            4. If rubrics or difficulties changed, explicitly account for that in evidence_quality.rubric_or_difficulty_changes and skill_trends.
            5. Highlight any contradictory or insufficient signals honestly.
            6. Make parent_report_plain_language warm, concise, supportive, and easy for any parent to read.
            7. Never make medical/psychological conclusions, peer comparisons, or predictions about future success or intelligence.
            8. Output raw JSON only matching the schema.
        """.trimIndent()
    }
}
