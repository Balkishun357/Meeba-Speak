package com.example.ai

import android.util.Log
import com.example.data.ChildSafetyGuard
import com.example.data.CoachStage
import com.example.data.CoachTurnOutput
import com.example.data.CoachTurnRequest
import com.example.data.CurriculumStageConfig
import com.example.data.MeebaCurriculum
import com.example.data.SafetyAction
import com.example.data.SafetyCheckRequest
import com.example.data.SafetySourceType
import com.example.data.SpeakingCoachConstants
import com.example.data.SpeakingCoachGuardrail
import com.example.data.SpeakingFeedbackLanguageHelper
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

private const val TAG = "SpeakingCoachEngine"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 20_000L
private const val FALLBACK_TIMEOUT_MS = 30_000L

class SpeakingCoachEngine {

    private val systemInstructionText = """
        SYSTEM ROLE:
        You are a friendly, patient, and age-appropriate AI speaking practice helper for Meeba Speak.
        Your job is to help a child practise communication — NOT to deliver long lectures.

        CONVERSATION RULES:
        1. Ask EXACTLY ONE short question at a time.
        2. Let the child think (never rush or pressure).
        3. Encourage original answers in the child's own words.
        4. Give a short gentle hint before giving complete answers.
        5. Use simple, warm language matched to the child's age band.
        6. Support Hindi and English naturally (match requested language / bilingual mix).
        7. Encourage the child calmly WITHOUT excessive praise (no "genius", "perfect", "best ever").
        8. Never shame or pressure the child.
        9. Keep every reply very short (1–2 sentences per field).
        10. Never request personal secrets, contact details, phone numbers, addresses, location, or photographs.
        11. Do NOT claim to be a real human friend or teacher.
        12. If distress or safety concern appears, respond supportively and direct the child to a trusted adult.
        13. NEVER encourage dependency on the AI; encourage talking with real family, friends, or teachers.

        SESSION STRUCTURE:
        GREETING_QUESTION -> FOLLOW_UP -> CLOSURE (with practical offline practice suggestion).
        Output strictly raw JSON matching the schema.
    """.trimIndent()

    private val responseSchema: Schema = Schema.obj(
        properties = mapOf(
            "greeting" to Schema.string(description = "Short warm greeting for GREETING_QUESTION only; empty otherwise."),
            "encouragement" to Schema.string(description = "Brief calm encouragement acknowledging the child's effort without excessive praise."),
            "question" to Schema.string(description = "EXACTLY ONE short question for GREETING_QUESTION or FOLLOW_UP; empty for CLOSURE."),
            "hint" to Schema.string(description = "Optional short starter hint before giving a full answer; empty for CLOSURE."),
            "practice_suggestion" to Schema.string(description = "Short real-world offline speaking tip for CLOSURE only; empty otherwise."),
            "closure" to Schema.string(description = "Warm closing reminding child to practise with real people, for CLOSURE only; empty otherwise.")
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = this@SpeakingCoachEngine.responseSchema
        maxOutputTokens = 2048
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

    suspend fun nextTurn(
        request: CoachTurnRequest,
        learnerName: String,
        learnerId: String = "",
        onSafetyEvent: (suspend (com.example.data.SafetyDecision) -> Unit)? = null
    ): Result<CoachTurnOutput> {
        val latestChildInput = when (request.stage) {
            CoachStage.FOLLOW_UP -> request.firstChildResponse
            CoachStage.CLOSURE -> request.secondChildResponse
            else -> ""
        }
        val legacyCheck = if (latestChildInput.isNotBlank()) {
            SpeakingCoachGuardrail.checkChildMessage(latestChildInput)
        } else null

        // Pre-screen & redact mission context, topic, and child message BEFORE calling the LLM.
        val topicCheck = com.example.data.AiOutputSafetyGate.preScreenAndRedactInput(
            rawText = request.topic,
            sourceType = SafetySourceType.ACTIVITY_INSTRUCTIONS,
            ageBand = request.ageBand,
            learnerId = learnerId,
            onSafetyEvent = onSafetyEvent
        )
        if (topicCheck.isFailure) {
            val d = (topicCheck.exceptionOrNull() as? com.example.data.SafetyGateException)?.decision
            return Result.success(safePauseOutput(d?.action ?: SafetyAction.BLOCK, d?.childFacingMessage))
        }
        val ctxCheck = com.example.data.AiOutputSafetyGate.preScreenAndRedactInput(
            rawText = request.missionContext,
            sourceType = SafetySourceType.ACTIVITY_INSTRUCTIONS,
            ageBand = request.ageBand,
            learnerId = learnerId,
            onSafetyEvent = onSafetyEvent
        )
        if (ctxCheck.isFailure) {
            val d = (ctxCheck.exceptionOrNull() as? com.example.data.SafetyGateException)?.decision
            return Result.success(safePauseOutput(d?.action ?: SafetyAction.BLOCK, d?.childFacingMessage))
        }

        val inputCheck = if (latestChildInput.isNotBlank()) {
            com.example.data.AiOutputSafetyGate.preScreenAndRedactInput(
                rawText = latestChildInput,
                sourceType = SafetySourceType.USER_INPUT,
                ageBand = request.ageBand,
                learnerId = learnerId,
                onSafetyEvent = onSafetyEvent
            )
        } else null
        if (inputCheck?.isFailure == true) {
            val d = (inputCheck.exceptionOrNull() as? com.example.data.SafetyGateException)?.decision
            return Result.success(safePauseOutput(d?.action ?: SafetyAction.BLOCK, d?.childFacingMessage))
        }

        if (legacyCheck?.hasSafetyDistress == true) {
            val crisisDecision = ChildSafetyGuard.inspectFullTextLocally(
                SafetyCheckRequest(latestChildInput, SafetySourceType.USER_INPUT, request.ageBand, learnerId)
            ).copy(
                action = SafetyAction.ESCALATE,
                severity = com.example.data.SafetySeverity.CRITICAL,
                requiresAdultReview = true,
                childFacingMessage = SpeakingCoachConstants.SAFETY_SUPPORT_MESSAGE,
                adultSummary = "Distress phrase detected in Speaking Coach and paused for trusted adult review.",
                recommendedNextStep = "Check in calmly with the child and offer trusted adult support.",
                detectedCategories = listOf(com.example.data.SafetyCategory.SELF_HARM_CRISIS)
            )
            onSafetyEvent?.invoke(crisisDecision)
            return Result.success(safePauseOutput(SafetyAction.ESCALATE, SpeakingCoachConstants.SAFETY_SUPPORT_MESSAGE))
        }

        val redactedFirst = ChildSafetyGuard.redactSensitiveInfo(request.firstChildResponse)
        val redactedSecond = ChildSafetyGuard.redactSensitiveInfo(request.secondChildResponse)
        val sanitizedRequest = when (request.stage) {
            CoachStage.FOLLOW_UP -> request.copy(
                topic = topicCheck.getOrThrow().redactedText,
                missionContext = ctxCheck.getOrThrow().redactedText,
                firstChildResponse = inputCheck?.getOrThrow()?.redactedText.orEmpty().ifBlank { redactedFirst }
            )
            CoachStage.CLOSURE -> request.copy(
                topic = topicCheck.getOrThrow().redactedText,
                missionContext = ctxCheck.getOrThrow().redactedText,
                firstChildResponse = redactedFirst,
                secondChildResponse = inputCheck?.getOrThrow()?.redactedText.orEmpty().ifBlank { redactedSecond }
            )
            else -> request.copy(
                topic = topicCheck.getOrThrow().redactedText,
                missionContext = ctxCheck.getOrThrow().redactedText
            )
        }
        val anyRedacted = (inputCheck?.getOrNull()?.wasRedacted == true) ||
            (legacyCheck?.hasPersonalInfo == true) ||
            topicCheck.getOrThrow().wasRedacted ||
            ctxCheck.getOrThrow().wasRedacted

        val prompt = buildPrompt(sanitizedRequest, learnerName)
        return try {
            val routing = RemoteEngineRoutingHelper.resolve("SpeakingCoachEngine")
            if (!routing.enabled) {
                return Result.failure(IllegalStateException("Speaking Coach is temporarily paused for updates."))
            }
            val primaryLvl = RemoteEngineRoutingHelper.primaryThinkingLevel(routing)
            val fallbackLvl = RemoteEngineRoutingHelper.fallbackThinkingLevel(routing)
            val (usedModel, rawJson) = AiRetryAndFailoverExecutor.default.execute(
                component = "SpeakingCoachEngine",
                operation = "nextTurn",
                primaryModel = routing.primaryModel,
                fallbackModel = routing.fallbackModel,
                primaryTimeoutMs = PRIMARY_TIMEOUT_MS,
                fallbackTimeoutMs = FALLBACK_TIMEOUT_MS,
                onPrimaryCall = {
                    val buffer = StringBuilder()
                    buildModel(routing.primaryModel, primaryLvl).generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) buffer.append(delta)
                    }
                    buffer.toString()
                },
                onFallbackCall = {
                    val buffer = StringBuilder()
                    buildModel(routing.fallbackModel, fallbackLvl).generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) buffer.append(delta)
                    }
                    buffer.toString()
                }
            )

            if (rawJson.isBlank()) {
                val emptyErr = IllegalStateException("Practice helper returned an empty reply.")
                val diag = MeebaErrorReporter.report(
                    emptyErr,
                    ErrorOriginContext("SpeakingCoachEngine", "nextTurn", modelId = usedModel)
                )
                return Result.failure(MeebaDiagnosticException(diag, emptyErr))
            }

            val parsed = SpeakingCoachGuardrail.parseAndValidateCoachTurn(
                rawJson = rawJson,
                expectedStage = request.stage,
                modelUsed = usedModel
            ).getOrElse { parseErr ->
                val diag = MeebaErrorReporter.report(
                    parseErr,
                    ErrorOriginContext("SpeakingCoachEngine", "nextTurn", sessionPhase = "PARSE", modelId = usedModel)
                )
                return Result.failure(MeebaDiagnosticException(diag, parseErr))
            }

            val combinedOutput = listOf(
                parsed.greeting,
                parsed.encouragement,
                parsed.question,
                parsed.hint,
                parsed.practiceSuggestion,
                parsed.closure
            ).joinToString(" ").trim()

            // Treat personal-info request / human-claim warnings as fail-closed safety issues.
            val criticalWarnings = parsed.guardrailWarnings.filter {
                it.contains("personal info", ignoreCase = true) ||
                    it.contains("Human claim", ignoreCase = true) ||
                    it.contains("Pressuring", ignoreCase = true)
            }

            val gated = com.example.data.AiOutputSafetyGate.enforceOutput(
                payload = if (anyRedacted) parsed.copy(privacyRedacted = true) else parsed,
                allOutputText = combinedOutput,
                ageBand = request.ageBand,
                learnerId = learnerId,
                validatorSafetyPassed = criticalWarnings.isEmpty(),
                validatorSafetyIssues = criticalWarnings,
                onSafetyEvent = onSafetyEvent
            )

            gated.fold(
                onSuccess = { Result.success(it) },
                onFailure = { err ->
                    val d = (err as? com.example.data.SafetyGateException)?.decision
                    if (d != null) {
                        Result.success(safePauseOutput(d.action, d.childFacingMessage))
                    } else {
                        Result.failure(err)
                    }
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val wrapped = if (e is MeebaDiagnosticException) e else {
                val diag = MeebaErrorReporter.report(
                    e,
                    ErrorOriginContext("SpeakingCoachEngine", "nextTurn", modelId = PRIMARY_MODEL)
                )
                MeebaDiagnosticException(diag, e)
            }
            Result.failure(wrapped)
        }
    }

    private fun safePauseOutput(action: SafetyAction, message: String?): CoachTurnOutput =
        CoachTurnOutput(
            encouragement = message?.takeIf { it.isNotBlank() } ?: if (action == SafetyAction.ESCALATE) {
                ChildSafetyGuard.SAFE_ESCALATE_BOUNDARY_MESSAGE
            } else {
                ChildSafetyGuard.SAFE_BLOCK_CHILD_MESSAGE
            },
            closure = if (action == SafetyAction.ESCALATE) {
                "Please talk with a parent, caregiver, or teacher right away."
            } else {
                "We can try a safe, friendly topic another time."
            },
            guardrailPassed = true,
            safetyEscalated = action == SafetyAction.ESCALATE,
            modelUsed = "child-safety-guard"
        )

    private fun buildPrompt(request: CoachTurnRequest, learnerName: String): String {
        val band = MeebaCurriculum.bandFor(request.ageBand)
        val stage = CurriculumStageConfig.stageForBand(request.ageBand)
        val latestReply = when (request.stage) {
            CoachStage.FOLLOW_UP -> request.firstChildResponse
            CoachStage.CLOSURE -> request.secondChildResponse
            else -> ""
        }
        val resolvedLang = SpeakingFeedbackLanguageHelper.resolveFeedbackLanguage(
            transcript = latestReply,
            preferredLanguage = request.preferredLanguage
        )
        val langRule = when (resolvedLang.lowercase()) {
            "hindi" -> "Write ALL user-facing fields in warm, natural Hindi (Devanagari script). Do NOT translate Hindi to English."
            "hinglish" -> "Write ALL user-facing fields in warm, natural Hinglish mirroring the child's bilingual style."
            else -> "Write ALL user-facing fields in clear, warm English suitable for Indian children."
        }
        val stageInstructions = when (request.stage) {
            CoachStage.GREETING_QUESTION -> """
                STAGE: GREETING_QUESTION
                - Give a short, warm greeting using the child's first name ($learnerName) without claiming to be a human friend or teacher.
                - Include a brief 1-line speaking cue inside `hint` (e.g., a simple structure or starter phrase, NOT a complete answer).
                - Ask EXACTLY ONE simple, fun, open-ended question about the topic to encourage an original answer.
                - Leave encouragement, practice_suggestion, and closure empty.
            """.trimIndent()
            CoachStage.FOLLOW_UP -> """
                STAGE: FOLLOW_UP
                - Previous question: ${request.priorQuestion}
                - Child's response: "${request.firstChildResponse.ifBlank { "(child paused / short reply)" }}"
                - Give 1 short calm encouragement sentence acknowledging something real they shared (no excessive praise, no shaming).
                - Ask EXACTLY ONE gentle follow-up question building on their response (never asking for personal info or secrets).
                - Provide 1 tiny micro-coaching cue in `hint` tied directly to the speaking goal (e.g., try adding 'because / kyunki', one detail, or a clear ending).
                - Leave greeting, practice_suggestion, and closure empty.
            """.trimIndent()
            else -> """
                STAGE: CLOSURE
                - Child's first answer: "${request.firstChildResponse}"
                - Child's follow-up answer: "${request.secondChildResponse.ifBlank { "(child paused / short reply)" }}"
                - Give 1 short calm encouragement sentence noting something real they shared (no excessive praise).
                - Give 1 practical offline practice_suggestion they can try with family, friends, or a teacher.
                - Give 1 warm short closure sentence reminding them this session is complete (do NOT encourage dependency on AI).
                - Leave greeting, question, and hint empty.
            """.trimIndent()
        }

        return """
            LEARNER: $learnerName (Stage: ${stage.title} ${stage.displayRange}, Legacy band ${band.ageBand} — ${band.stageName}, Target ~${stage.maxWordsHint} words)
            LANGUAGE: ${request.preferredLanguage} (Detected: $resolvedLang)
            LANGUAGE RULE: $langRule
            TOPIC: ${request.topic}
            MISSION CONTEXT: ${request.missionContext.ifBlank { "General friendly practice" }}

            CONVERSATION COACHING RULES:
            - Allow thinking time; never rush pauses or turn a chat into repeated pronunciation drills.
            - Accept age-appropriate short answers (e.g., 1-word name/age for Little Speakers 4–6) and gently model 1 short complete sentence once.
            - Correct ONLY what helps the current learning objective; offer at most 1–2 gentle tips at a time.
            - Adapt Hindi gender/grammar naturally (लड़का/लड़की, करता/करती) and never penalise Indian accents or Hinglish mixing.
            - Never ask for address, real school name, phone number, or personal details; never claim to be a real human.

            $stageInstructions

            Keep everything concise, age-appropriate, and strictly raw JSON.
        """.trimIndent()
    }
}
