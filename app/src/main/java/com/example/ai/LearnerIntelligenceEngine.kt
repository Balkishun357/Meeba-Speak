package com.example.ai

import android.util.Log
import com.example.data.EvidenceEntry
import com.example.data.IntelligenceReport
import com.example.data.LearnerProfile
import com.example.data.LearnerReportValidator
import com.example.data.MeebaCurriculum
import com.example.data.ValidatedReportPayload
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

private const val TAG = "LearnerIntelEngine"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

data class EngineGenerationResult(
    val validated: ValidatedReportPayload,
    val modelUsed: String
)

class LearnerIntelligenceEngine {

    private val systemInstructionText = """
        SYSTEM ROLE:
        You are the Learner Intelligence Engine of Meeba Speak.
        Your task is to understand the communication development needs of a child aged 4–18.

        OBJECTIVES:
        1. Identify demonstrated communication strengths grounded strictly in provided observations.
        2. Identify skills that need more practice with age-appropriate learning objectives.
        3. Explicitly separate observed evidence from assumptions.
        4. Recommend age-appropriate learning objectives aligned with the provided curriculum band.
        5. Never diagnose psychological, developmental, or speech disorders.
        6. Never label a child as weak, poor, unintelligent, slow, lazy, or shy based on AI interpretation.

        RULES:
        - Compare progress ONLY with this child's own previous evidence or baseline.
        - Never compare siblings, classmates, or other children.
        - Missing evidence must remain explicitly marked as unknown in evidence_gaps (status: "unknown").
        - Never assume confidence from speaking volume or loudness.
        - Respect Hindi-English bilingual communication and natural code-switching as a valid strength.
        - Use ONLY the level codes belonging to the learner's provided age-specific curriculum band.
        - Keep every phrase calm, supportive, concrete, and evidence-grounded.
        - Do not invent facts that are absent from the provided profile, baseline, activity evidence, or parent observations.
    """.trimIndent()

    private val responseSchema: Schema = Schema.obj(
        properties = mapOf(
            "learner_stage" to Schema.string(
                description = "Stage name matching the age-specific curriculum band (e.g., Story Builders)"
            ),
            "demonstrated_skills" to Schema.array(
                description = "Observed communication strengths strictly backed by supplied evidence. Empty if no evidence yet.",
                items = Schema.obj(
                    properties = mapOf(
                        "skill" to Schema.string(description = "Specific communication skill observed"),
                        "evidence" to Schema.string(description = "Exact observed fact or quote supporting this skill"),
                        "context" to Schema.string(description = "Setting where it was observed"),
                        "language_noted" to Schema.string(description = "English, Hindi, or Mixed / Code-Switched"),
                        "verification_status" to Schema.string(description = "Strictly OBSERVED or BASELINE_REPORTED")
                    )
                )
            ),
            "practice_targets" to Schema.array(
                description = "1 to 4 supportive, age-appropriate learning objectives for more practice.",
                items = Schema.obj(
                    properties = mapOf(
                        "objective" to Schema.string(description = "Clear, age-appropriate learning objective"),
                        "grounded_in" to Schema.string(description = "Which observation or curriculum milestone supports this target"),
                        "bilingual_activity" to Schema.string(description = "Concrete activity honoring preferred Hindi/English language"),
                        "timeframe" to Schema.string(description = "Suggested timeframe such as Next 2-3 weeks")
                    )
                )
            ),
            "evidence_gaps" to Schema.array(
                description = "Areas with missing or insufficient evidence that must remain unknown.",
                items = Schema.obj(
                    properties = mapOf(
                        "area" to Schema.string(description = "Communication dimension lacking observation"),
                        "status" to Schema.string(description = "Must be unknown"),
                        "unknown_detail" to Schema.string(description = "What remains unknown without assuming weakness"),
                        "suggested_observation" to Schema.string(description = "Gentle observation prompt to gather real evidence")
                    )
                )
            ),
            "recommended_level" to Schema.obj(
                description = "Recommended curriculum level using the exact code from the provided age band.",
                properties = mapOf(
                    "code" to Schema.string(description = "Curriculum level code such as EE-1, SB-2, CV-1, ST-2, or CC-1"),
                    "label" to Schema.string(description = "Level label from the curriculum band"),
                    "age_band" to Schema.string(description = "Learner age band"),
                    "rationale" to Schema.string(description = "Self-referenced rationale without comparing to other children")
                )
            ),
            "next_assessment" to Schema.obj(
                description = "Suggested next lightweight assessment plan.",
                properties = mapOf(
                    "focus_areas" to Schema.array(items = Schema.string()),
                    "suggested_activity" to Schema.string(description = "Playful or reflective activity tailored to interests"),
                    "timeframe" to Schema.string(description = "Recommended window before checking progress again"),
                    "language_mode" to Schema.string(description = "Language framing respecting bilingual choice")
                )
            ),
            "self_comparison_note" to Schema.string(
                description = "Comparison strictly with this child's own earlier evidence, or baseline note if first report."
            ),
            "assumptions_avoided_note" to Schema.string(
                description = "Explicit note confirming observed evidence was separated from assumptions and volume was not equated with confidence."
            )
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = this@LearnerIntelligenceEngine.responseSchema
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

    suspend fun analyzeLearner(
        learner: LearnerProfile,
        evidence: List<EvidenceEntry>,
        previousReport: IntelligenceReport?,
        onProgressText: (String) -> Unit,
        onSafetyEvent: (suspend (com.example.data.SafetyDecision) -> Unit)? = null
    ): Result<EngineGenerationResult> {
        val baselineText = listOf(
            learner.baselineSummary,
            learner.baselineContexts,
            learner.baselineListeningNote,
            learner.baselineComfortNote,
            learner.bilingualBalanceNote
        ).joinToString(" ")
        val baselineCheck = com.example.data.AiOutputSafetyGate.preScreenAndRedactInput(
            rawText = baselineText,
            sourceType = com.example.data.SafetySourceType.USER_INPUT,
            ageBand = learner.ageBand,
            learnerId = learner.id,
            onSafetyEvent = onSafetyEvent
        )
        if (baselineCheck.isFailure) return Result.failure(baselineCheck.exceptionOrNull()!!)

        val redactedLearner = learner.copy(
            baselineSummary = com.example.data.ChildSafetyGuard.redactSensitiveInfo(learner.baselineSummary),
            baselineContexts = com.example.data.ChildSafetyGuard.redactSensitiveInfo(learner.baselineContexts),
            baselineListeningNote = com.example.data.ChildSafetyGuard.redactSensitiveInfo(learner.baselineListeningNote),
            baselineComfortNote = com.example.data.ChildSafetyGuard.redactSensitiveInfo(learner.baselineComfortNote),
            bilingualBalanceNote = com.example.data.ChildSafetyGuard.redactSensitiveInfo(learner.bilingualBalanceNote)
        )

        val redactedEvidence = mutableListOf<EvidenceEntry>()
        for (entry in evidence) {
            val evText = "${entry.title} ${entry.observedFact} ${entry.parentNote}"
            val check = com.example.data.AiOutputSafetyGate.preScreenAndRedactInput(
                rawText = evText,
                sourceType = com.example.data.SafetySourceType.USER_INPUT,
                ageBand = learner.ageBand,
                learnerId = learner.id,
                onSafetyEvent = onSafetyEvent
            )
            if (check.isFailure) return Result.failure(check.exceptionOrNull()!!)
            redactedEvidence.add(
                entry.copy(
                    title = com.example.data.ChildSafetyGuard.redactSensitiveInfo(entry.title),
                    observedFact = com.example.data.ChildSafetyGuard.redactSensitiveInfo(entry.observedFact),
                    parentNote = com.example.data.ChildSafetyGuard.redactSensitiveInfo(entry.parentNote)
                )
            )
        }

        val prompt = buildPrompt(redactedLearner, redactedEvidence, previousReport)
        return try {
            val routing = RemoteEngineRoutingHelper.resolve("LearnerIntelligenceEngine")
            if (!routing.enabled) {
                return Result.failure(IllegalStateException("Learner intelligence is temporarily paused for updates."))
            }
            val primaryLvl = RemoteEngineRoutingHelper.primaryThinkingLevel(routing)
            val fallbackLvl = RemoteEngineRoutingHelper.fallbackThinkingLevel(routing)
            val (usedModel, rawJson) = AiRetryAndFailoverExecutor.default.execute(
                component = "LearnerIntelligenceEngine",
                operation = "analyze",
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
                            onProgressText("Synthesizing evidence-based assessment… (${buffer.length} chars)")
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
                            onProgressText("Synthesizing evidence-based assessment… (${buffer.length} chars)")
                        }
                    }
                    buffer.toString()
                }
            )

            if (rawJson.isBlank()) {
                val emptyErr = IllegalStateException("AI returned an empty response.")
                val diag = MeebaErrorReporter.report(
                    emptyErr,
                    ErrorOriginContext("LearnerIntelligenceEngine", "analyze", modelId = usedModel)
                )
                return Result.failure(MeebaDiagnosticException(diag, emptyErr))
            }

            val parsed = LearnerReportValidator.parseAndValidate(
                rawJson = rawJson,
                ageBand = learner.ageBand,
                preferredLanguage = learner.preferredLanguage
            ).getOrElse { parseErr ->
                val diag = MeebaErrorReporter.report(
                    parseErr,
                    ErrorOriginContext("LearnerIntelligenceEngine", "analyze", sessionPhase = "PARSE", modelId = usedModel)
                )
                return Result.failure(MeebaDiagnosticException(diag, parseErr))
            }

            val allOutputProse = buildString {
                append(parsed.learnerStage).append(' ')
                append(parsed.recommendedLevelLabel).append(' ')
                append(parsed.recommendedLevelRationale).append(' ')
                append(parsed.selfComparisonNote).append(' ')
                append(parsed.assumptionsAvoidedNote).append(' ')
                parsed.demonstratedSkills.forEach { append(it.skill).append(' ').append(it.evidence).append(' ') }
                parsed.practiceTargets.forEach { append(it.objective).append(' ').append(it.groundedIn).append(' ').append(it.bilingualActivity).append(' ') }
                parsed.evidenceGaps.forEach { append(it.area).append(' ').append(it.unknownDetail).append(' ').append(it.suggestedObservation).append(' ') }
                append(parsed.nextAssessment.suggestedActivity)
            }

            com.example.data.AiOutputSafetyGate.enforceOutput(
                payload = EngineGenerationResult(validated = parsed, modelUsed = usedModel),
                allOutputText = allOutputProse,
                ageBand = learner.ageBand,
                learnerId = learner.id,
                validatorSafetyPassed = parsed.flaggedTerms.isEmpty(),
                validatorSafetyIssues = parsed.flaggedTerms,
                onSafetyEvent = onSafetyEvent
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val wrapped = if (e is MeebaDiagnosticException) e else {
                val diag = MeebaErrorReporter.report(
                    e,
                    ErrorOriginContext("LearnerIntelligenceEngine", "analyze", modelId = PRIMARY_MODEL)
                )
                MeebaDiagnosticException(diag, e)
            }
            Result.failure(wrapped)
        }
    }

    private fun buildPrompt(
        learner: LearnerProfile,
        evidence: List<EvidenceEntry>,
        previousReport: IntelligenceReport?
    ): String {
        val band = MeebaCurriculum.bandFor(learner.ageBand)
        val levelsText = band.levels.joinToString("\n") { (code, label) -> "- $code: $label" }

        val activityEvidence = evidence.filter { it.sourceType == "ACTIVITY_EVIDENCE" }
        val parentObservations = evidence.filter { it.sourceType == "PARENT_OBSERVATION" }

        val activitySection = if (activityEvidence.isEmpty()) {
            "UNKNOWN (no activity evidence logged yet — keep relevant skills unknown in evidence_gaps)."
        } else {
            activityEvidence.take(15).joinToString("\n") { entry ->
                val datePart = entry.activityDateLabel.takeIf { it.isNotBlank() }?.let { " [$it]" }.orEmpty()
                "- ${entry.title}$datePart | Context: ${entry.context} | Language: ${entry.languageUsed} | Observed Fact: ${entry.observedFact}"
            }
        }

        val parentSection = if (parentObservations.isEmpty()) {
            "UNKNOWN (no parent observations logged yet — do not assume home behaviors)."
        } else {
            parentObservations.take(15).joinToString("\n") { entry ->
                val datePart = entry.activityDateLabel.takeIf { it.isNotBlank() }?.let { " [$it]" }.orEmpty()
                val extra = entry.parentNote.takeIf { it.isNotBlank() }?.let { " | Extra context: $it" }.orEmpty()
                "- ${entry.title}$datePart | Context: ${entry.context} | Language: ${entry.languageUsed} | Observed Fact: ${entry.observedFact}$extra"
            }
        }

        val previousSection = if (previousReport == null) {
            "NONE (this is the first Learner Intelligence report for this learner; establish an honest baseline)."
        } else {
            val prevSkills = previousReport.parsedSkills().joinToString("; ") { it.skill }.ifBlank { "none recorded" }
            val prevTargets = previousReport.parsedPracticeTargets().joinToString("; ") { it.objective }.ifBlank { "none recorded" }
            """
            Previous Stage: ${previousReport.learnerStage}
            Previous Level: ${previousReport.recommendedLevel} (${previousReport.recommendedLevelLabel})
            Previous Demonstrated Skills: $prevSkills
            Previous Practice Targets: $prevTargets
            Evidence Count at Prior Report: ${previousReport.evidenceCountUsed}
            """.trimIndent()
        }

        return """
            Analyze this learner's communication profile strictly using the provided evidence.

            LEARNER PROFILE:
            - Name/Label: ${learner.displayName}
            - Age band: ${learner.ageBand}
            - Grade: ${learner.grade}
            - Preferred language: ${learner.preferredLanguage}
            - Bilingual balance note: ${learner.bilingualBalanceNote.ifBlank { "UNKNOWN" }}
            - Interests: ${learner.interests.joinToString(", ").ifBlank { "UNKNOWN" }}

            BASELINE ASSESSMENT:
            - Observed baseline summary: ${learner.baselineSummary.ifBlank { "UNKNOWN" }}
            - Baseline contexts: ${learner.baselineContexts.ifBlank { "UNKNOWN" }}
            - Listening observations: ${learner.baselineListeningNote.ifBlank { "UNKNOWN" }}
            - Speaking comfort contexts: ${learner.baselineComfortNote.ifBlank { "UNKNOWN" }}

            PREVIOUS ACTIVITY EVIDENCE:
            $activitySection

            PARENT OBSERVATIONS:
            $parentSection

            OWN PREVIOUS REPORT (FOR SELF-COMPARISON ONLY):
            $previousSection

            AGE-SPECIFIC CURRICULUM BAND (${band.ageBand} — ${band.stageName}):
            Available level codes (MUST pick exactly one code from this list):
            $levelsText
            Core focus:
            ${band.coreFocus.joinToString("\n") { "- $it" }}
            Bilingual guidance: ${band.bilingualGuidance}

            IMPORTANT:
            - Keep any missing context or skill dimension explicitly listed under evidence_gaps with status "unknown".
            - Clearly distinguish observed facts from assumptions in assumptions_avoided_note.
            - Tailor practice_targets and next_assessment to the learner's real interests and preferred language.
            - Output raw JSON matching the schema.
        """.trimIndent()
    }
}
