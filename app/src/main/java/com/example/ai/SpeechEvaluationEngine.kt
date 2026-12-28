package com.example.ai

import android.util.Log
import com.example.data.ActivityCriteriaSelector
import com.example.data.ChildSafetyGuard
import com.example.data.FeedbackAcademyStage
import com.example.data.SafetyAction
import com.example.data.SafetyCheckRequest
import com.example.data.SafetySourceType
import com.example.data.SpeakingFeedbackLanguageHelper
import com.example.data.SpeechEvaluationRequest
import com.example.data.SpeechEvaluationValidator
import com.example.data.ValidatedSpeechEvaluationPayload
import com.example.diagnostics.AiRetryAndFailoverExecutor
import com.example.diagnostics.ErrorOriginContext
import com.example.diagnostics.MeebaDiagnosticException
import com.example.diagnostics.MeebaErrorReporter
import com.example.diagnostics.TypedSpeechPipelineException
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException

private const val TAG = "SpeechEvalEngine"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

data class SpeechEvaluationGenResult(
    val validated: ValidatedSpeechEvaluationPayload,
    val modelUsed: String,
    val redactedRequest: SpeechEvaluationRequest
)

class SpeechEvaluationEngine {

    private val systemInstructionText = """
        SYSTEM ROLE:
        You are the Speech Evaluation & Coaching Feedback Engine of Meeba Speak.
        Evaluate the submitted speech strictly using the supplied activity objective, age-specific academy stage, relevant criteria, and actual transcript.

        CORE RESPONSIBILITIES:
        1. Populate the 8-dimension rubric `scores`, `evidence`, `strengths`, `improvement_targets`, and `evaluation_quality` for parent/teacher records.
        2. Populate `structured_feedback` with rich, warm, specific, personalised feedback grounded in what the child ACTUALLY said — NEVER return only "Done" or generic boilerplate.

        RULES:
        - Evaluate ONLY criteria relevant to the assigned activity and supported by real evidence.
        - Preserve the child's actual language:
          * English speech -> English `structured_feedback`
          * Hindi speech (Devanagari) -> natural Hindi (Devanagari) `structured_feedback` (DO NOT translate to English)
          * Hinglish speech -> natural Hinglish `structured_feedback` matching the child's mix
        - Adapt vocabulary, sentence length, and depth to the child's academy stage:
          * Little Speakers (4–6): very simple, playful, short sentences, ONE tiny suggestion.
          * Young Speakers (7–10): friendly explanations, clear concrete example, simple next step.
          * Confident Communicators (11–14): specific feedback on structure, clarity, fluency, and expression.
          * Future Leaders (15–18): detailed analytical feedback on delivery, reasoning, audience engagement, and persuasion.
        - Do NOT penalise Indian accents, Hindi-English code-switching, regional language influence, age-appropriate vocabulary limitations, or natural pauses/hesitation.
        - Do NOT infer intelligence, personality, psychological confidence, or emotional state.
        - Do NOT diagnose speech or developmental disorders.
        - Distinguish possible transcript/ASR errors from actual speech errors (source: POSSIBLE_TRANSCRIPT_ARTIFACT).
        - If audio features are UNAVAILABLE, speech_clarity and fluency_and_pauses MUST have status "INSUFFICIENT_EVIDENCE" and score null.
        - If the transcript is too short, empty, or lacks enough substance to evaluate fairly, set `structured_feedback.evaluation_status` to `"insufficient_evidence"`, explain honestly why in `evidence_summary`, invite the child to try again in `next_practice`, and do NOT manufacture scores or fake praise.
        - Give AT MOST TWO actionable `improvement_targets` and ONE priority `improvement_area` in `structured_feedback`.
        - Never fabricate quotes, audio features, or things the child did not say.
        - Output strictly raw JSON matching the schema.
    """.trimIndent()

    private fun scoreItemSchema(desc: String): Schema = Schema.obj(
        description = desc,
        properties = mapOf(
            "status" to Schema.string(description = "SCORED or INSUFFICIENT_EVIDENCE"),
            "score" to Schema.integer(description = "1 (Emerging), 2 (Growing), 3 (Steady), or 4 (Strong); null if INSUFFICIENT_EVIDENCE", nullable = true),
            "rationale" to Schema.string(description = "Short, evidence-grounded, supportive note")
        )
    )

    private val responseSchema: Schema = Schema.obj(
        properties = mapOf(
            "scores" to Schema.obj(
                properties = mapOf(
                    "task_completion" to scoreItemSchema("Task completion score or insufficient evidence"),
                    "speech_clarity" to scoreItemSchema("Speech clarity — requires audio features, else INSUFFICIENT_EVIDENCE"),
                    "sentence_formation" to scoreItemSchema("Sentence formation grounded in transcript"),
                    "fluency_and_pauses" to scoreItemSchema("Fluency and pauses — requires audio features, else INSUFFICIENT_EVIDENCE"),
                    "vocabulary" to scoreItemSchema("Vocabulary accepting Hindi-English code-switching"),
                    "speech_organisation" to scoreItemSchema("Organisation of ideas"),
                    "relevance_of_ideas" to scoreItemSchema("Relevance to activity instructions"),
                    "age_appropriate_objectives" to scoreItemSchema("Alignment with age-specific rubric objectives")
                )
            ),
            "evidence" to Schema.array(
                description = "Observed quotes or audio features backing scores; never fabricate.",
                items = Schema.obj(
                    properties = mapOf(
                        "dimension" to Schema.string(),
                        "source" to Schema.string(description = "TRANSCRIPT, AUDIO_FEATURE, POSSIBLE_TRANSCRIPT_ARTIFACT, or INSUFFICIENT_EVIDENCE"),
                        "quote_or_feature" to Schema.string(description = "Exact quote from transcript or provided audio metric"),
                        "note" to Schema.string()
                    )
                )
            ),
            "strengths" to Schema.array(
                description = "Observed strengths grounded in real evidence only.",
                items = Schema.string()
            ),
            "improvement_targets" to Schema.array(
                description = "AT MOST 2 gentle, actionable improvement suggestions.",
                items = Schema.obj(
                    properties = mapOf(
                        "target_skill" to Schema.string(),
                        "action" to Schema.string(),
                        "grounded_in" to Schema.string()
                    )
                )
            ),
            "evaluation_quality" to Schema.obj(
                properties = mapOf(
                    "transcript_status" to Schema.string(description = "SUFFICIENT, SHORT, PARTIAL, or MISSING"),
                    "audio_features_status" to Schema.string(description = "AVAILABLE, PARTIAL, or UNAVAILABLE"),
                    "evidence_sufficiency" to Schema.string(description = "SUFFICIENT, PARTIAL, or INSUFFICIENT"),
                    "possible_transcript_errors" to Schema.string(description = "Note distinguishing ASR/transcription typos from speech errors"),
                    "missing_evidence_notes" to Schema.array(items = Schema.string()),
                    "rubric_id" to Schema.string(),
                    "guardrail_notes" to Schema.string()
                )
            ),
            "structured_feedback" to Schema.obj(
                description = "Personalised, age-adapted speaking feedback written in the child's spoken language (English, Hindi Devanagari, or Hinglish). Never return only 'Done'.",
                properties = mapOf(
                    "completion_status" to Schema.string(description = "Short warm status label matching the child's language, e.g., 'Speaking Mission Completed' or 'अभ्यास पूरा हुआ'"),
                    "activity_title" to Schema.string(description = "Title of the speaking activity evaluated"),
                    "positive_feedback" to Schema.string(description = "Personalised 1-2 sentence positive observation directly citing what the child actually shared"),
                    "strengths" to Schema.array(
                        description = "1 to 3 specific observations grounded in the child's transcript",
                        items = Schema.string()
                    ),
                    "improvement_area" to Schema.string(description = "ONE priority skill/improvement area for this activity"),
                    "improvement_explanation" to Schema.string(description = "Age-appropriate explanation of why and how this one change helps"),
                    "example_better_response" to Schema.string(description = "A concrete example sentence the child could say next time, building on THEIR own topic and language"),
                    "next_practice" to Schema.string(description = "One specific, fun follow-up speaking prompt the child can try right away"),
                    "encouragement" to Schema.string(description = "Warm closing encouragement without exaggerating or inferring personality/intelligence"),
                    "evidence_summary" to Schema.string(description = "Brief honest note stating what this feedback is based on (transcript phrases/topic/missing audio if any)"),
                    "evaluation_status" to Schema.string(description = "Strictly 'evaluated' or 'insufficient_evidence'")
                )
            )
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = this@SpeechEvaluationEngine.responseSchema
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

    suspend fun evaluateSpeech(
        request: SpeechEvaluationRequest,
        learnerName: String,
        learnerId: String = "",
        onProgressText: (String) -> Unit,
        onSafetyEvent: (suspend (com.example.data.SafetyDecision) -> Unit)? = null
    ): Result<SpeechEvaluationGenResult> {
        val transcriptCheck = com.example.data.AiOutputSafetyGate.preScreenAndRedactInput(
            rawText = request.transcript,
            sourceType = SafetySourceType.TRANSCRIPT,
            ageBand = request.ageBand,
            learnerId = learnerId,
            onSafetyEvent = onSafetyEvent
        )
        if (transcriptCheck.isFailure) return Result.failure(transcriptCheck.exceptionOrNull()!!)

        val actCheck = com.example.data.AiOutputSafetyGate.preScreenAndRedactInput(
            rawText = request.activityInstructions,
            sourceType = SafetySourceType.ACTIVITY_INSTRUCTIONS,
            ageBand = request.ageBand,
            learnerId = learnerId,
            onSafetyEvent = onSafetyEvent
        )
        if (actCheck.isFailure) return Result.failure(actCheck.exceptionOrNull()!!)

        val prevCheck = com.example.data.AiOutputSafetyGate.preScreenAndRedactInput(
            rawText = request.previousEvidenceSummary,
            sourceType = SafetySourceType.USER_INPUT,
            ageBand = request.ageBand,
            learnerId = learnerId,
            onSafetyEvent = onSafetyEvent
        )
        if (prevCheck.isFailure) return Result.failure(prevCheck.exceptionOrNull()!!)

        val redactedRequest = request.copy(
            transcript = transcriptCheck.getOrThrow().redactedText,
            activityInstructions = actCheck.getOrThrow().redactedText,
            previousEvidenceSummary = prevCheck.getOrThrow().redactedText
        )
        val prompt = buildPrompt(redactedRequest, learnerName)
        return try {
            val routing = RemoteEngineRoutingHelper.resolve("SpeechEvaluationEngine")
            if (!routing.enabled) {
                return Result.failure(IllegalStateException("Speech evaluation is temporarily paused for updates."))
            }
            val primaryLvl = RemoteEngineRoutingHelper.primaryThinkingLevel(routing)
            val fallbackLvl = RemoteEngineRoutingHelper.fallbackThinkingLevel(routing)
            val (usedModel, rawJson) = AiRetryAndFailoverExecutor.default.execute(
                component = "SpeechEvaluationEngine",
                operation = "evaluate",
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
                            onProgressText("Evaluating evidence carefully… (${buffer.length} chars)")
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
                            onProgressText("Evaluating evidence carefully… (${buffer.length} chars)")
                        }
                    }
                    buffer.toString()
                }
            )

            if (rawJson.isBlank()) {
                val err = TypedSpeechPipelineException(
                    isAssessment = true,
                    errorCode = "ASSESSMENT_EMPTY_RESPONSE",
                    message = "AI returned an empty evaluation."
                )
                val diag = MeebaErrorReporter.report(
                    err,
                    ErrorOriginContext("SpeechEvaluationEngine", "evaluate", sessionPhase = "PARSE", modelId = usedModel)
                )
                return Result.failure(MeebaDiagnosticException(diag, err))
            }

            val parsed = SpeechEvaluationValidator.parseAndValidate(
                rawJson = rawJson,
                request = redactedRequest,
                requireStructuredFeedback = true
            ).getOrElse { parseErr ->
                val typed = TypedSpeechPipelineException(
                    isAssessment = true,
                    errorCode = "ASSESSMENT_INVALID_OUTPUT",
                    message = parseErr.message ?: "Evaluation validation failed.",
                    cause = parseErr
                )
                val diag = MeebaErrorReporter.report(
                    typed,
                    ErrorOriginContext("SpeechEvaluationEngine", "evaluate", sessionPhase = "VALIDATE", modelId = usedModel)
                )
                return Result.failure(MeebaDiagnosticException(diag, typed))
            }

            val allOutputProse = buildString {
                parsed.scores.forEach { append(it.rationale).append(' ') }
                parsed.evidence.forEach { append(it.quoteOrFeature).append(' ').append(it.note).append(' ') }
                parsed.strengths.forEach { append(it).append(' ') }
                parsed.improvementTargets.forEach { append(it.targetSkill).append(' ').append(it.action).append(' ').append(it.groundedIn).append(' ') }
                append(parsed.evaluationQuality.possibleTranscriptErrors).append(' ')
                parsed.evaluationQuality.missingEvidenceNotes.forEach { append(it).append(' ') }
                append(parsed.evaluationQuality.guardrailNotes).append(' ')
                parsed.structuredFeedback?.let { append(it.allProseForSafetyScreening()) }
            }

            com.example.data.AiOutputSafetyGate.enforceOutput(
                payload = SpeechEvaluationGenResult(
                    validated = parsed.copy(
                        structuredFeedback = parsed.structuredFeedback?.copy(modelUsed = usedModel)
                    ),
                    modelUsed = usedModel,
                    redactedRequest = redactedRequest
                ),
                allOutputText = allOutputProse,
                ageBand = request.ageBand,
                learnerId = learnerId,
                validatorSafetyPassed = parsed.guardrailPassed,
                validatorSafetyIssues = parsed.flaggedIssues.filter {
                    it.startsWith("Diagnostic") || it.startsWith("Inference")
                },
                onSafetyEvent = onSafetyEvent
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val wrapped = if (e is MeebaDiagnosticException) e else {
                val diag = MeebaErrorReporter.report(
                    e,
                    ErrorOriginContext("SpeechEvaluationEngine", "evaluate", modelId = PRIMARY_MODEL)
                )
                MeebaDiagnosticException(diag, e)
            }
            Result.failure(wrapped)
        }
    }

    private fun buildPrompt(request: SpeechEvaluationRequest, learnerName: String): String {
        val transcriptSection = if (request.transcript.isBlank()) {
            "MISSING (no transcript provided — mark transcript-based dimensions as INSUFFICIENT_EVIDENCE and score null)."
        } else {
            "\"\"\"\n${request.transcript.trim()}\n\"\"\""
        }

        val audioSection = request.audioFeatures.toSummaryText()

        val stage = FeedbackAcademyStage.forAgeBand(request.ageBand)
        val activityTitle = request.activityTitle.ifBlank { request.targetSkill.ifBlank { "Speaking Practice" } }
        val relevantCriteria = ActivityCriteriaSelector.relevantCriteriaFor(
            targetSkill = request.targetSkill,
            activityTitle = activityTitle,
            activityInstructions = request.activityInstructions,
            stage = stage
        )
        val resolvedLang = SpeakingFeedbackLanguageHelper.resolveFeedbackLanguage(
            transcript = request.transcript,
            preferredLanguage = request.language
        )
        val langRule = SpeakingFeedbackLanguageHelper.languagePromptInstruction(resolvedLang)

        return """
            Evaluate the submitted speech strictly using ONLY the evidence supplied below.

            INPUT:
            - Learner name: $learnerName
            - Academy stage: ${stage.academyName} (Ages ${stage.displayRange}, stored band ${request.ageBand})
            - Feedback style guidance: ${stage.styleGuidance}
            - Activity title: $activityTitle
            - Target skill: ${request.targetSkill}
            - Practice evidence category: ${request.evidenceTier.code.uppercase()} (${request.evidenceTier.educatorDefinition})
            - Foundation lesson ID: ${request.foundationLessonId ?: "GENERAL"}
            - Relevant criteria for THIS activity ONLY: ${relevantCriteria.joinToString(", ")}
            - Language preference: ${request.language}
            - Detected response language: $resolvedLang
            - Activity instructions: ${request.activityInstructions.ifBlank { "UNKNOWN (not provided)" }}
            - Rubric: ${request.rubricId} — ${request.rubricCriteria}
            - Previous evidence (self-reference only): ${request.previousEvidenceSummary.ifBlank { "NONE" }}
            - Extracted audio features: $audioSection

            TRANSCRIPT:
            $transcriptSection

            $langRule

            CRITICAL EVALUATION RULES:
            1. Accept Indian accents, Hindi-English code-switching, regional language influence, age-appropriate vocabulary, and natural pauses without penalty. Adapt Hindi gender endings naturally.
            2. Do NOT infer intelligence, personality, psychological confidence, or emotional state, and do NOT diagnose disorders.
            3. Evaluate ONLY the relevant criteria listed above; do not force unrelated criteria.
            4. If audio features are UNAVAILABLE, set speech_clarity and fluency_and_pauses to status "INSUFFICIENT_EVIDENCE" and score null.
            5. If transcript is MISSING or too short/unclear to evaluate fairly, set `structured_feedback.evaluation_status` to "insufficient_evidence", explain why in `evidence_summary`, invite the child to retry in `next_practice`, and mark unsupported rubric dimensions "INSUFFICIENT_EVIDENCE" with score null. Exception for Little Speakers (4–6) intro tasks (`LS-01`/`LS-02`): a clear single-word name/age is acceptable for `task_completion`, paired with a gentle full-sentence model in `example_better_response` — never mark lesson completion as automatic mastery.
            6. Distinguish possible transcript/ASR errors (especially Hindi/Hinglish transliteration, spelling, or homophone artifacts) from actual speech errors (use source "POSSIBLE_TRANSCRIPT_ARTIFACT") and never penalise them.
            7. In `structured_feedback`, populate ALL 11 fields meaningfully using the child's real transcript. Never return "Done" or generic filler.
            8. Give 1–3 specific `strengths`, AT MOST 2 `improvement_targets` (ONE priority `improvement_area`), a clear `improvement_explanation`, a concrete stage-matched `example_better_response` building on the child's own topic (approx. <= 12 words for Little Speakers, 1 concise sentence for Young Speakers, 1–2 crisp sentences for teens), and an actionable `next_practice`.
            9. Copy exact short phrases when citing evidence — NEVER invent anything the child did not say.
            10. Output raw JSON only matching the schema.
        """.trimIndent()
    }
}
