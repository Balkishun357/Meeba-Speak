package com.example.ai

import android.util.Log
import com.example.data.ApprovedCurriculumCatalog
import com.example.data.CurriculumStageConfig
import com.example.data.DailyMissionRequest
import com.example.data.DailyMissionValidator
import com.example.data.MeebaCurriculum
import com.example.data.SpeakingFeedbackLanguageHelper
import com.example.data.ValidatedDailyMissionPayload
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

private const val TAG = "DailyMissionEngine"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

data class MissionGenerationResult(
    val validated: ValidatedDailyMissionPayload,
    val modelUsed: String
)

class DailyMissionDesignerEngine {

    private val systemInstructionText = """
        SYSTEM ROLE:
        You are the Daily Mission Designer for Meeba Speak.
        Create a personalised speaking mission using an approved curriculum activity.

        RULES:
        1. Use age-appropriate vocabulary and instructions.
        2. Give a clear and achievable speaking task.
        3. Include 3–5 guiding questions when suitable.
        4. Give one measurable learning target.
        5. Include a practical speaking challenge.
        6. Avoid excessive screen time (keep short, 5–15 minutes, mostly off-screen speaking).
        7. Do not require memorisation.
        8. Do not introduce adult, violent, sexual, or unsafe themes.
        9. Do not shame the child for mistakes — celebrate effort and curiosity.
        10. Respect the approved curriculum and learning objectives.

        HARD BOUNDARY:
        - Select EXACTLY ONE approved rubric_id from the provided Approved Curriculum Activities list for this child's age band.
        - Never invent an activity, rubric_id, or theme outside the approved age and content safety boundaries.
        - Respect Hindi-English bilingual expression naturally when requested.
        - Output strictly raw JSON matching the schema.
    """.trimIndent()

    private val responseSchema: Schema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(
                description = "Short, cheerful, child-friendly mission title (4-8 words)"
            ),
            "instructions" to Schema.string(
                description = "Clear, achievable step-by-step speaking task including a practical off-screen challenge"
            ),
            "objective" to Schema.string(
                description = "One concise, age-appropriate learning objective aligned to the approved activity"
            ),
            "guiding_questions" to Schema.array(
                description = "3 to 5 friendly guiding questions to spark natural speaking without memorisation",
                items = Schema.string()
            ),
            "duration" to Schema.string(
                description = "Short screen-light duration such as 8 minutes or 10 minutes (max 15 minutes)"
            ),
            "language" to Schema.string(
                description = "Language framing honoring the child's preferred language"
            ),
            "practice_target" to Schema.string(
                description = "Exactly one measurable, encouraging learning target"
            ),
            "rubric_id" to Schema.string(
                description = "Exact approved rubric_id copied from the provided age-band catalog (e.g., RUB-SB-02)"
            ),
            "optional_parent_activity" to Schema.string(
                description = "Optional playful 2-3 minute parent/caregiver follow-up activity"
            ),
            "completion_criteria" to Schema.string(
                description = "Simple, positive, observable criteria showing the mission is complete without shaming mistakes"
            )
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = this@DailyMissionDesignerEngine.responseSchema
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
        // gemini-4-hydrogen requires ThinkingLevel.LOW (MINIMAL returns HTTP 400).
        buildModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        buildModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    suspend fun designMission(
        request: DailyMissionRequest,
        learnerName: String,
        learnerId: String = "",
        onProgressText: (String) -> Unit,
        onSafetyEvent: (suspend (com.example.data.SafetyDecision) -> Unit)? = null
    ): Result<MissionGenerationResult> {
        val perfCheck = com.example.data.AiOutputSafetyGate.preScreenAndRedactInput(
            rawText = request.previousPerformance,
            sourceType = com.example.data.SafetySourceType.USER_INPUT,
            ageBand = request.ageBand,
            learnerId = learnerId,
            onSafetyEvent = onSafetyEvent
        )
        if (perfCheck.isFailure) return Result.failure(perfCheck.exceptionOrNull()!!)

        val interestsRaw = request.childInterests.joinToString(", ")
        val interestsCheck = com.example.data.AiOutputSafetyGate.preScreenAndRedactInput(
            rawText = interestsRaw,
            sourceType = com.example.data.SafetySourceType.USER_INPUT,
            ageBand = request.ageBand,
            learnerId = learnerId,
            onSafetyEvent = onSafetyEvent
        )
        if (interestsCheck.isFailure) return Result.failure(interestsCheck.exceptionOrNull()!!)

        val redactedRequest = request.copy(
            previousPerformance = perfCheck.getOrThrow().redactedText,
            childInterests = interestsCheck.getOrThrow().redactedText
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        )

        val prompt = buildPrompt(redactedRequest, learnerName)
        return try {
            val routing = RemoteEngineRoutingHelper.resolve("DailyMissionDesignerEngine")
            if (!routing.enabled) {
                return Result.failure(IllegalStateException("Mission designer is temporarily paused for updates."))
            }
            val primaryLvl = RemoteEngineRoutingHelper.primaryThinkingLevel(routing)
            val fallbackLvl = RemoteEngineRoutingHelper.fallbackThinkingLevel(routing)
            val (usedModel, rawJson) = AiRetryAndFailoverExecutor.default.execute(
                component = "DailyMissionDesignerEngine",
                operation = "designMission",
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
                            onProgressText("Crafting today's speaking mission… (${buffer.length} chars)")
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
                            onProgressText("Crafting today's speaking mission… (${buffer.length} chars)")
                        }
                    }
                    buffer.toString()
                }
            )

            if (rawJson.isBlank()) {
                val emptyErr = IllegalStateException("AI returned an empty mission.")
                val diag = MeebaErrorReporter.report(
                    emptyErr,
                    ErrorOriginContext("DailyMissionDesignerEngine", "designMission", modelId = usedModel)
                )
                return Result.failure(MeebaDiagnosticException(diag, emptyErr))
            }

            val parsed = DailyMissionValidator.parseAndValidate(rawJson, redactedRequest)
                .getOrElse { parseErr ->
                    val diag = MeebaErrorReporter.report(
                        parseErr,
                        ErrorOriginContext("DailyMissionDesignerEngine", "designMission", sessionPhase = "PARSE", modelId = usedModel)
                    )
                    return Result.failure(MeebaDiagnosticException(diag, parseErr))
                }

            val allOutputProse = buildString {
                append(parsed.title).append(' ')
                append(parsed.instructions).append(' ')
                append(parsed.objective).append(' ')
                parsed.guidingQuestions.forEach { append(it).append(' ') }
                append(parsed.practiceTarget).append(' ')
                append(parsed.optionalParentActivity).append(' ')
                append(parsed.completionCriteria)
            }

            val safetyIssues = parsed.flaggedIssues.filter {
                it.startsWith("Unsafe theme") ||
                    it.startsWith("Shaming phrasing") ||
                    it.startsWith("Diagnostic term")
            }

            com.example.data.AiOutputSafetyGate.enforceOutput(
                payload = MissionGenerationResult(validated = parsed, modelUsed = usedModel),
                allOutputText = allOutputProse,
                ageBand = request.ageBand,
                learnerId = learnerId,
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
                    ErrorOriginContext("DailyMissionDesignerEngine", "designMission", modelId = PRIMARY_MODEL)
                )
                MeebaDiagnosticException(diag, e)
            }
            Result.failure(wrapped)
        }
    }

    private fun buildPrompt(request: DailyMissionRequest, learnerName: String): String {
        val band = MeebaCurriculum.bandFor(request.ageBand)
        val stage = CurriculumStageConfig.stageForBand(request.ageBand)
        val approved = ApprovedCurriculumCatalog.activitiesForAgeBand(request.ageBand)
        val resolvedLang = SpeakingFeedbackLanguageHelper.resolveFeedbackLanguage(
            transcript = "",
            preferredLanguage = request.preferredLanguage
        )
        val langRule = when (resolvedLang.lowercase()) {
            "hindi" -> "Write title, instructions, objective, guiding_questions, and completion_criteria in warm, natural Hindi (Devanagari script). Do NOT translate Hindi to English."
            "hinglish" -> "Write child-facing instructions and guiding_questions in warm, natural Hinglish mirroring everyday Indian bilingual speech."
            else -> "Write clearly in warm English suitable for Indian children."
        }

        val approvedListText = approved.joinToString("\n\n") { act ->
            """
            - rubric_id: ${act.rubricId} (Activity ${act.id} · Level ${act.levelCode})
              Title: ${act.title}
              Target Skill: ${act.targetSkill}
              Academy Fit: ${act.academyFit.joinToString(", ")}
              Max Duration: ${act.maxDurationMinutes} minutes
              Safe Topic Scope: ${act.safeTopicScope}
              Screen-Light Style: ${act.screenFreeStyle}
            """.trimIndent()
        }

        val interestsText = request.childInterests
            .filter { it.isNotBlank() }
            .joinToString(", ")
            .ifBlank { "everyday friendly topics" }

        return """
            Design ONE personalised daily speaking mission for this learner.

            INPUT:
            - Learner name: $learnerName
            - Child age: ${request.childAge} (Stage: ${stage.title} ${stage.displayRange}, Recommended session ${stage.durationLabel}, Approx. ${stage.maxWordsHint} words; legacy band ${request.ageBand} — ${band.stageName})
            - Learning academy: ${request.learningAcademy}
            - Learning level: ${request.learningLevel}
            - Preferred language: ${request.preferredLanguage} (Detected: $resolvedLang)
            - Target skill: ${request.targetSkill}
            - Previous performance: ${request.previousPerformance.ifBlank { "No prior note recorded — keep warm and approachable." }}
            - Activity difficulty: ${request.activityDifficulty}
            - Child interests: $interestsText

            APPROVED CURRICULUM ACTIVITIES (MUST select EXACTLY ONE rubric_id below):
            $approvedListText

            LANGUAGE RULE:
            $langRule

            OUTPUT CHECKLIST:
            - Pick the best matching rubric_id from the list above.
            - In `instructions`, start with a 1-line speaking technique cue and a short modeled starter phrase BEFORE the speaking task.
            - Include 3 to 5 friendly guiding_questions.
            - Keep duration concise (<= 15 minutes) and mostly off-screen.
            - Include a practical speaking challenge tailored to the learner's interests.
            - Give exactly one measurable practice_target.
            - Do NOT ask the child to memorise anything.
            - Do NOT use adult, violent, sexual, unsafe, or shaming themes.
            - Respect bilingual Hindi-English expression if selected (${band.bilingualGuidance}).
            - Output raw JSON only.
        """.trimIndent()
    }
}
