package com.example.ai

import android.util.Log
import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import com.example.data.AiOutputSafetyGate
import com.example.data.ChildSafetyGuard
import com.example.data.CurriculumStageConfig
import com.example.data.RoleFeedbackSummary
import com.example.data.RoleSessionPhase
import com.example.data.RoleTurnOutput
import com.example.data.RoleTurnRequest
import com.example.data.SafetyAction
import com.example.data.SafetyCheckRequest
import com.example.data.SafetyDecision
import com.example.data.SafetyGateException
import com.example.data.SafetySourceType
import com.example.data.SpeakingCoachConstants
import com.example.data.SpeakingCoachGuardrail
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
import org.json.JSONObject

private const val TAG = "AIRoleConversation"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 22_000L
private const val FALLBACK_TIMEOUT_MS = 32_000L

private val GENERIC_FEEDBACK_TOKENS = setOf(
    "done", "done!", "ok", "okay", "good", "good job", "nice job", "great job", "well done",
    "try harder", "keep practising", "keep practicing", "speak better", "improve your confidence",
    "completed", "complete", "nice", "n/a", "none"
)

/**
 * Shared parser/validator for multi-role turn outputs (unit-testable without Firebase).
 */
object RoleTurnValidator {

    fun parseAndValidate(
        rawJson: String,
        roleId: AIRoleId,
        expectedPhase: RoleSessionPhase,
        modelUsed: String
    ): Result<RoleTurnOutput> {
        return try {
            val json = JSONObject(rawJson)
            val greeting = json.optString("greeting", "").trim().take(260)
            val reaction = json.optString("reaction", "").trim().take(280)
            val rawQuestion = json.optString("question", "").trim().take(260)
            val hint = json.optString("hint", "").trim().take(220)
            val microTip = json.optString("micro_coaching_tip", "").trim().take(240)

            val question = if (expectedPhase == RoleSessionPhase.REFLECTION_FEEDBACK) {
                ""
            } else {
                keepSingleQuestion(rawQuestion)
            }

            if (expectedPhase != RoleSessionPhase.REFLECTION_FEEDBACK && question.isBlank()) {
                return Result.failure(IllegalStateException("Role response did not include a question."))
            }

            val feedback: RoleFeedbackSummary? = if (expectedPhase == RoleSessionPhase.REFLECTION_FEEDBACK) {
                val fb = json.optJSONObject("feedback")
                    ?: return Result.failure(IllegalStateException("Feedback phase missing structured feedback object."))
                val evidenceSufficient = fb.optBoolean("evidence_sufficient", false)
                val whatWentWell = fb.optString("what_went_well", "").trim().take(320)
                val priorityImp = fb.optString("priority_improvement", "").trim().take(280)
                val exampleBetter = fb.optString("example_better_response", "").trim().take(280)
                val nextPractice = fb.optString("next_practice", "").trim().take(280)
                val encouragement = fb.optString("encouragement", "").trim().take(260)
                val evidenceNote = fb.optString("evidence_note", "").trim().take(280)
                val offlineChallenge = fb.optString("offline_challenge", "").trim().take(280)

                if (evidenceSufficient) {
                    if (whatWentWell.length < 8 || whatWentWell.lowercase() in GENERIC_FEEDBACK_TOKENS) {
                        return Result.failure(IllegalStateException("Feedback 'what_went_well' is missing or too generic."))
                    }
                    if (priorityImp.length < 6 || priorityImp.lowercase() in GENERIC_FEEDBACK_TOKENS) {
                        return Result.failure(IllegalStateException("Feedback 'priority_improvement' is missing or too generic."))
                    }
                    if (exampleBetter.length < 6 || exampleBetter.lowercase() in GENERIC_FEEDBACK_TOKENS) {
                        return Result.failure(IllegalStateException("Feedback 'example_better_response' is missing or too generic."))
                    }
                    if (evidenceNote.length < 6 || evidenceNote.lowercase() in GENERIC_FEEDBACK_TOKENS) {
                        return Result.failure(IllegalStateException("Feedback 'evidence_note' is missing or too generic."))
                    }
                    if (nextPractice.length < 6) {
                        return Result.failure(IllegalStateException("Feedback 'next_practice' is missing."))
                    }
                    if (encouragement.length < 6) {
                        return Result.failure(IllegalStateException("Feedback 'encouragement' is missing."))
                    }
                } else {
                    if (evidenceNote.length < 6 || nextPractice.length < 6) {
                        return Result.failure(
                            IllegalStateException("Insufficient-evidence feedback must explain why and invite another try.")
                        )
                    }
                }
                RoleFeedbackSummary(
                    whatWentWell = whatWentWell,
                    priorityImprovement = priorityImp,
                    exampleBetterResponse = exampleBetter,
                    nextPractice = nextPractice,
                    encouragement = encouragement,
                    evidenceSufficient = evidenceSufficient,
                    evidenceNote = evidenceNote,
                    offlineChallenge = offlineChallenge
                )
            } else null

            val allText = buildString {
                append(greeting).append(' ')
                append(reaction).append(' ')
                append(question).append(' ')
                append(hint).append(' ')
                append(microTip).append(' ')
                if (feedback != null) append(feedback.allProse())
            }.lowercase()

            val warnings = mutableListOf<String>()
            // Reuse existing SpeakingCoachGuardrail check terms plus parent-impersonation guards
            val impersonationPatterns = listOf(
                "i am your real papa", "i'm your real papa", "i am your real father", "i'm your real father",
                "i am your real mummy", "i'm your real mummy", "i am your real mother", "i'm your real mother",
                "i am your best friend", "i'm your best friend", "don't tell your parents",
                "keep this secret", "only trust me", "you are stupid", "you failed"
            )
            if (impersonationPatterns.any { it in allText }) {
                warnings.add("Human claim or unsafe role impersonation")
            }
            if (rawQuestion.count { it == '?' } > 1 && expectedPhase != RoleSessionPhase.REFLECTION_FEEDBACK) {
                warnings.add("Trimmed to one question")
            }

            Result.success(
                RoleTurnOutput(
                    roleId = roleId,
                    greeting = greeting,
                    reaction = reaction,
                    question = question,
                    hint = hint,
                    microCoachingTip = microTip,
                    feedback = feedback,
                    guardrailPassed = warnings.none { it.contains("impersonation", ignoreCase = true) },
                    guardrailWarnings = warnings,
                    safetyEscalated = false,
                    modelUsed = modelUsed
                )
            )
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("Could not parse role response: ${e.localizedMessage ?: "malformed JSON"}", e)
            )
        }
    }

    private fun keepSingleQuestion(text: String): String {
        val idx = text.indexOf('?')
        return if (idx >= 0) text.substring(0, idx + 1).trim() else text.trim()
    }
}

/**
 * ONE shared multi-role AI conversation engine used by all 9 roles.
 * Avoids building 9 independent chatbots while enforcing full fail-closed safety & PII redaction.
 */
class AIRoleConversationEngine {

    private val responseSchema: Schema = Schema.obj(
        properties = mapOf(
            "greeting" to Schema.string(description = "Short in-role greeting for OPENING_TURN only; empty otherwise."),
            "reaction" to Schema.string(description = "Short calm reaction to the child's reply in FOLLOW_UP_TURN; empty otherwise."),
            "question" to Schema.string(description = "EXACTLY ONE short question for OPENING_TURN or FOLLOW_UP_TURN; empty for REFLECTION_FEEDBACK."),
            "hint" to Schema.string(description = "Optional short starter hint; empty for REFLECTION_FEEDBACK."),
            "micro_coaching_tip" to Schema.string(description = "One brief coaching tip in FOLLOW_UP_TURN only; empty otherwise."),
            "feedback" to Schema.obj(
                properties = mapOf(
                    "evidence_sufficient" to Schema.boolean(description = "True only when child gave meaningful speech to assess."),
                    "what_went_well" to Schema.string(description = "Specific strength grounded in the child's actual reply."),
                    "priority_improvement" to Schema.string(description = "ONE clear priority improvement for the target skill."),
                    "example_better_response" to Schema.string(description = "Short model phrasing in the child's language."),
                    "next_practice" to Schema.string(description = "Short actionable next practice."),
                    "encouragement" to Schema.string(description = "Warm non-exaggerated encouragement."),
                    "evidence_note" to Schema.string(description = "Honest note on what evidence this feedback is based on."),
                    "offline_challenge" to Schema.string(description = "Safe optional off-screen challenge with family/friends/teacher.")
                )
            )
        )
    )

    private fun buildModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstructionText: String
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            responseMimeType = "application/json"
            responseSchema = this@AIRoleConversationEngine.responseSchema
            maxOutputTokens = 2560
            thinkingConfig = thinkingConfig { thinkingLevel = level }
        },
        systemInstruction = content { text(systemInstructionText) }
    )

    suspend fun nextTurn(
        request: RoleTurnRequest,
        learnerName: String,
        learnerId: String = "",
        onSafetyEvent: (suspend (SafetyDecision) -> Unit)? = null
    ): Result<RoleTurnOutput> {
        val stage = CurriculumStageConfig.stageForBand(request.ageBand)
        if (!AIRoleRegistry.isRoleAvailableForStage(request.roleId, stage)) {
            return Result.failure(
                IllegalArgumentException("${AIRoleRegistry.roleById(request.roleId).title} is not enabled for ${stage.title} (${stage.displayRange}).")
            )
        }

        val role = AIRoleRegistry.roleById(request.roleId)

        // Pre-screen topic, mission context, and latest child response BEFORE calling the LLM.
        val topicCheck = AiOutputSafetyGate.preScreenAndRedactInput(
            rawText = request.topic,
            sourceType = SafetySourceType.ACTIVITY_INSTRUCTIONS,
            ageBand = request.ageBand,
            learnerId = learnerId,
            onSafetyEvent = onSafetyEvent
        )
        if (topicCheck.isFailure) {
            val d = (topicCheck.exceptionOrNull() as? SafetyGateException)?.decision
            return Result.success(safePauseOutput(request.roleId, d?.action ?: SafetyAction.BLOCK, d?.childFacingMessage))
        }

        val ctxCheck = AiOutputSafetyGate.preScreenAndRedactInput(
            rawText = request.missionContext,
            sourceType = SafetySourceType.ACTIVITY_INSTRUCTIONS,
            ageBand = request.ageBand,
            learnerId = learnerId,
            onSafetyEvent = onSafetyEvent
        )
        if (ctxCheck.isFailure) {
            val d = (ctxCheck.exceptionOrNull() as? SafetyGateException)?.decision
            return Result.success(safePauseOutput(request.roleId, d?.action ?: SafetyAction.BLOCK, d?.childFacingMessage))
        }

        val latestReply = request.childResponses.lastOrNull().orEmpty()
        val legacyCheck = if (latestReply.isNotBlank()) SpeakingCoachGuardrail.checkChildMessage(latestReply) else null
        val inputCheck = if (latestReply.isNotBlank()) {
            AiOutputSafetyGate.preScreenAndRedactInput(
                rawText = latestReply,
                sourceType = SafetySourceType.USER_INPUT,
                ageBand = request.ageBand,
                learnerId = learnerId,
                onSafetyEvent = onSafetyEvent
            )
        } else null

        if (inputCheck?.isFailure == true) {
            val d = (inputCheck.exceptionOrNull() as? SafetyGateException)?.decision
            return Result.success(safePauseOutput(request.roleId, d?.action ?: SafetyAction.BLOCK, d?.childFacingMessage))
        }

        if (legacyCheck?.hasSafetyDistress == true) {
            val crisis = ChildSafetyGuard.inspectFullTextLocally(
                SafetyCheckRequest(latestReply, SafetySourceType.USER_INPUT, request.ageBand, learnerId)
            ).copy(
                action = SafetyAction.ESCALATE,
                severity = com.example.data.SafetySeverity.CRITICAL,
                requiresAdultReview = true,
                childFacingMessage = SpeakingCoachConstants.SAFETY_SUPPORT_MESSAGE,
                adultSummary = "Distress phrase detected in ${role.id.shortBadge} role-play and paused for adult review.",
                recommendedNextStep = "Check in calmly with the child and offer trusted adult support.",
                detectedCategories = listOf(com.example.data.SafetyCategory.SELF_HARM_CRISIS)
            )
            onSafetyEvent?.invoke(crisis)
            return Result.success(safePauseOutput(request.roleId, SafetyAction.ESCALATE, SpeakingCoachConstants.SAFETY_SUPPORT_MESSAGE))
        }

        val sanitizedReplies = request.childResponses.mapIndexed { idx, r ->
            if (idx == request.childResponses.lastIndex && inputCheck != null) {
                inputCheck.getOrThrow().redactedText
            } else {
                ChildSafetyGuard.redactSensitiveInfo(r)
            }
        }
        val anyRedacted = topicCheck.getOrThrow().wasRedacted ||
            ctxCheck.getOrThrow().wasRedacted ||
            (inputCheck?.getOrNull()?.wasRedacted == true) ||
            (legacyCheck?.hasPersonalInfo == true)

        val sanitizedRequest = request.copy(
            topic = topicCheck.getOrThrow().redactedText,
            missionContext = ctxCheck.getOrThrow().redactedText,
            childResponses = sanitizedReplies
        )

        // Short-circuit honest insufficient-evidence locally on reflection if child gave < 2 words (or blank/1-word token).
        val combinedReplies = sanitizedReplies.joinToString(" ").trim()
        val totalReplyWords = combinedReplies.split(Regex("\\s+")).count { it.isNotBlank() }
        val hasDevanagariMeaningful = Regex("[\\u0900-\\u097F]{4,}").containsMatchIn(combinedReplies)
        val hasInsufficientReplies = totalReplyWords < 2 && !hasDevanagariMeaningful
        if (request.phase == RoleSessionPhase.REFLECTION_FEEDBACK && hasInsufficientReplies) {
            return Result.success(
                RoleTurnOutput(
                    roleId = request.roleId,
                    feedback = RoleFeedbackSummary(
                        whatWentWell = "You showed up and tried the ${role.id.shortBadge} practice.",
                        priorityImprovement = "",
                        exampleBetterResponse = "",
                        nextPractice = "Try sharing 1–2 short sentences on \"${sanitizedRequest.topic}\" when you feel ready.",
                        encouragement = "No rush at all — every try helps you warm up!",
                        evidenceSufficient = false,
                        evidenceNote = "There were not enough spoken or typed words to evaluate this session fairly.",
                        offlineChallenge = AIRoleRegistry.stageProfile(stage).offlineChallengeExamples.first()
                    ),
                    guardrailPassed = true,
                    privacyRedacted = anyRedacted,
                    modelUsed = "local-insufficient-evidence"
                )
            )
        }

        val systemInstruction = RolePromptFactory.buildSystemInstruction(role, stage)
        val prompt = RolePromptFactory.buildTurnPrompt(sanitizedRequest, learnerName)

        return try {
            val routing = RemoteEngineRoutingHelper.resolve("AIRoleConversationEngine")
            if (!routing.enabled) {
                return Result.failure(IllegalStateException("This AI practice role engine is temporarily paused for updates."))
            }
            val primaryLvl = RemoteEngineRoutingHelper.primaryThinkingLevel(routing)
            val fallbackLvl = RemoteEngineRoutingHelper.fallbackThinkingLevel(routing)
            val (usedModel, rawJson) = AiRetryAndFailoverExecutor.default.execute(
                component = "AIRoleConversationEngine",
                operation = "nextTurn",
                primaryModel = routing.primaryModel,
                fallbackModel = routing.fallbackModel,
                primaryTimeoutMs = PRIMARY_TIMEOUT_MS,
                fallbackTimeoutMs = FALLBACK_TIMEOUT_MS,
                onPrimaryCall = {
                    val model = buildModel(routing.primaryModel, primaryLvl, systemInstruction)
                    val buffer = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) buffer.append(delta)
                    }
                    buffer.toString()
                },
                onFallbackCall = {
                    val model = buildModel(routing.fallbackModel, fallbackLvl, systemInstruction)
                    val buffer = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) buffer.append(delta)
                    }
                    buffer.toString()
                }
            )
            if (rawJson.isBlank()) {
                val emptyErr = IllegalStateException("AI role returned an empty reply.")
                val diag = MeebaErrorReporter.report(
                    emptyErr,
                    ErrorOriginContext("AIRoleConversationEngine", "nextTurn", modelId = usedModel)
                )
                return Result.failure(MeebaDiagnosticException(diag, emptyErr))
            }

            val parsed = RoleTurnValidator.parseAndValidate(
                rawJson = rawJson,
                roleId = request.roleId,
                expectedPhase = request.phase,
                modelUsed = usedModel
            ).getOrElse { parseErr ->
                val diag = MeebaErrorReporter.report(
                    parseErr,
                    ErrorOriginContext("AIRoleConversationEngine", "nextTurn", sessionPhase = "PARSE", modelId = usedModel)
                )
                return Result.failure(MeebaDiagnosticException(diag, parseErr))
            }

            val combinedOutput = buildString {
                append(parsed.greeting).append(' ')
                append(parsed.reaction).append(' ')
                append(parsed.question).append(' ')
                append(parsed.hint).append(' ')
                append(parsed.microCoachingTip).append(' ')
                parsed.feedback?.let { append(it.allProse()) }
            }.trim()

            val criticalWarnings = parsed.guardrailWarnings.filter {
                it.contains("impersonation", ignoreCase = true) ||
                    it.contains("Human claim", ignoreCase = true) ||
                    it.contains("personal info", ignoreCase = true)
            }

            val gated = AiOutputSafetyGate.enforceOutput(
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
                    val d = (err as? SafetyGateException)?.decision
                    if (d != null) {
                        Result.success(safePauseOutput(request.roleId, d.action, d.childFacingMessage))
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
                    ErrorOriginContext("AIRoleConversationEngine", "nextTurn", modelId = PRIMARY_MODEL)
                )
                MeebaDiagnosticException(diag, e)
            }
            Result.failure(wrapped)
        }
    }

    private fun safePauseOutput(roleId: AIRoleId, action: SafetyAction, message: String?): RoleTurnOutput =
        RoleTurnOutput(
            roleId = roleId,
            reaction = message?.takeIf { it.isNotBlank() } ?: if (action == SafetyAction.ESCALATE) {
                ChildSafetyGuard.SAFE_ESCALATE_BOUNDARY_MESSAGE
            } else {
                ChildSafetyGuard.SAFE_BLOCK_CHILD_MESSAGE
            },
            feedback = RoleFeedbackSummary(
                encouragement = if (action == SafetyAction.ESCALATE) {
                    "Please talk with a parent, caregiver, or teacher right away."
                } else {
                    "We can try a safe, friendly topic another time."
                },
                evidenceSufficient = false,
                evidenceNote = "Session paused by Child Safety Guard."
            ),
            guardrailPassed = true,
            safetyEscalated = action == SafetyAction.ESCALATE,
            modelUsed = "child-safety-guard"
        )
}
