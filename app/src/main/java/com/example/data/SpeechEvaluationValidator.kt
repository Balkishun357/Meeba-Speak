package com.example.data

import org.json.JSONArray
import org.json.JSONObject

data class ValidatedSpeechEvaluationPayload(
    val scores: List<DimensionScore>,
    val evidence: List<EvaluationEvidenceItem>,
    val strengths: List<String>,
    val improvementTargets: List<EvaluationImprovementTarget>,
    val evaluationQuality: EvaluationQualityInfo,
    val guardrailPassed: Boolean,
    val guardrailChecks: List<String>,
    val flaggedIssues: List<String> = emptyList(),
    val structuredFeedback: StructuredSpeakingFeedback? = null
)

object SpeechEvaluationValidator {

    private val REQUIRED_KEYS = listOf(
        "scores",
        "evidence",
        "strengths",
        "improvement_targets",
        "evaluation_quality"
    )

    private val PROHIBITED_DIAGNOSTIC_TERMS = listOf(
        "autism", "autistic", "adhd", "dyslexia", "apraxia", "aphasia",
        "speech disorder", "language disorder", "developmental delay",
        "stuttering disorder", "clinical diagnosis", "diagnose", "diagnosed with"
    )

    private val PROHIBITED_INFERENCE_OR_SHAME_TERMS = listOf(
        "unintelligent", "low intelligence", "smart child", "dumb", "lazy",
        "weak child", "poor speaker", "bad speaker", "accent penalty",
        "wrong accent", "bad accent", "failed the task", "failure", "shame",
        "embarrassing", "lacks confidence", "shy child", "shy personality"
    )

    private val AUDIO_ONLY_DIMENSIONS = setOf("speech_clarity", "fluency_and_pauses")

    fun parseAndValidate(
        rawJson: String,
        request: SpeechEvaluationRequest,
        requireStructuredFeedback: Boolean = false
    ): Result<ValidatedSpeechEvaluationPayload> {
        return try {
            val json = JSONObject(rawJson)

            for (key in REQUIRED_KEYS) {
                if (!json.has(key) || json.isNull(key)) {
                    return Result.failure(
                        IllegalStateException("Evaluation JSON missing required key: $key")
                    )
                }
            }

            val scoresObj = json.getJSONObject("scores")
            val parsedScores = SpeechEvaluationConstants.EVALUATION_DIMENSIONS.map { (key, label) ->
                val dimObj = scoresObj.optJSONObject(key)
                if (dimObj == null) {
                    DimensionScore(
                        dimensionKey = key,
                        dimensionLabel = label,
                        status = "INSUFFICIENT_EVIDENCE",
                        score = null,
                        rationale = "Not evaluated — missing from model response."
                    )
                } else {
                    val rawStatus = dimObj.optString("status", "INSUFFICIENT_EVIDENCE").trim().uppercase()
                    val scoreNum = if (dimObj.has("score") && !dimObj.isNull("score")) {
                        val v = dimObj.optInt("score", -1)
                        if (v in 1..4) v else null
                    } else null
                    val finalStatus = if (rawStatus == "SCORED" && scoreNum != null) "SCORED" else "INSUFFICIENT_EVIDENCE"
                    DimensionScore(
                        dimensionKey = key,
                        dimensionLabel = label,
                        status = finalStatus,
                        score = if (finalStatus == "SCORED") scoreNum else null,
                        rationale = dimObj.optString("rationale", "").trim()
                    )
                }
            }

            val evidenceArr = json.getJSONArray("evidence")
            val parsedEvidence = parseEvidence(evidenceArr)

            val strengthsArr = json.getJSONArray("strengths")
            val strengths = (0 until strengthsArr.length()).mapNotNull { i ->
                strengthsArr.optString(i, "").trim().takeIf { it.isNotEmpty() }
            }.take(8)

            val improvementsArr = json.getJSONArray("improvement_targets")
            val allImprovements = parseImprovements(improvementsArr)
            val improvementsCountValid = allImprovements.size <= 2
            val improvements = allImprovements.take(2)

            val qObj = json.getJSONObject("evaluation_quality")
            val missingArr = qObj.optJSONArray("missing_evidence_notes")
            val missingNotes = if (missingArr != null) {
                (0 until missingArr.length()).mapNotNull { i ->
                    missingArr.optString(i, "").trim().takeIf { it.isNotEmpty() }
                }.take(8)
            } else emptyList()

            val quality = EvaluationQualityInfo(
                transcriptStatus = qObj.optString("transcript_status", "UNKNOWN").trim().uppercase(),
                audioFeaturesStatus = qObj.optString("audio_features_status", "UNAVAILABLE").trim().uppercase(),
                evidenceSufficiency = qObj.optString("evidence_sufficiency", "INSUFFICIENT").trim().uppercase(),
                possibleTranscriptErrors = qObj.optString("possible_transcript_errors", "").trim(),
                missingEvidenceNotes = missingNotes,
                rubricId = qObj.optString("rubric_id", request.rubricId).trim().ifBlank { request.rubricId },
                guardrailNotes = qObj.optString("guardrail_notes", "").trim()
            )

            val structuredFeedback: StructuredSpeakingFeedback? = when {
                json.has("structured_feedback") && !json.isNull("structured_feedback") -> {
                    val sfObj = json.optJSONObject("structured_feedback")
                        ?: return Result.failure(
                            IllegalStateException("structured_feedback must be a JSON object.")
                        )
                    SpeakingFeedbackValidator.parseStructuredFeedbackObject(
                        obj = sfObj,
                        request = request,
                        scores = parsedScores
                    ).getOrElse { return Result.failure(it) }
                }
                requireStructuredFeedback -> {
                    return Result.failure(
                        IllegalStateException("Evaluation JSON missing required structured_feedback object.")
                    )
                }
                else -> null
            }

            // Guardrail audits across BOTH rubric rationale and child-facing structured feedback.
            val allProse = buildString {
                parsedScores.forEach { append(it.rationale).append(' ') }
                parsedEvidence.forEach { append(it.note).append(' ') }
                strengths.forEach { append(it).append(' ') }
                improvements.forEach { append(it.targetSkill).append(' ').append(it.action).append(' ') }
                append(quality.guardrailNotes).append(' ')
                if (structuredFeedback != null) {
                    append(structuredFeedback.allProseForSafetyScreening())
                }
            }.lowercase()

            val diagHits = PROHIBITED_DIAGNOSTIC_TERMS.filter { containsFlaggedTerm(allProse, it) }
            val shameHits = PROHIBITED_INFERENCE_OR_SHAME_TERMS.filter { containsFlaggedTerm(allProse, it) }

            val audioMissing = !request.audioFeatures.hasAcousticOrClarityMetric()
            val transcriptMissing = request.transcript.trim().length < 3
            val fabricatedAudioScores = audioMissing && parsedScores.any {
                it.dimensionKey in AUDIO_ONLY_DIMENSIONS && it.status == "SCORED"
            }
            val fabricatedTranscriptScores = transcriptMissing && audioMissing && parsedScores.any {
                it.status == "SCORED"
            }

            val issues = mutableListOf<String>()
            if (!improvementsCountValid) issues.add("More than 2 improvement targets returned (${allImprovements.size})")
            if (fabricatedAudioScores) issues.add("Audio-dependent dimension scored without audio features")
            if (fabricatedTranscriptScores) issues.add("Dimensions scored without transcript or audio evidence")
            diagHits.forEach { issues.add("Diagnostic term: $it") }
            shameHits.forEach { issues.add("Inference/shaming term: $it") }

            val checks = mutableListOf<String>()
            checks.add("Schema verified")
            if (structuredFeedback != null) checks.add("Structured feedback verified")
            if (improvementsCountValid) checks.add("Max 2 improvements")
            if (diagHits.isEmpty()) checks.add("Non-diagnostic")
            if (shameHits.isEmpty()) checks.add("Accent & code-switch safe")
            if (!fabricatedAudioScores && !fabricatedTranscriptScores) checks.add("No fabricated evidence")
            if (audioMissing && quality.audioFeaturesStatus in setOf("UNAVAILABLE", "MISSING", "PARTIAL")) {
                checks.add("Audio gap flagged")
            }

            val isOverallInsufficient = quality.evidenceSufficiency.equals("INSUFFICIENT", ignoreCase = true) ||
                structuredFeedback?.evaluationStatus == SpeakingEvaluationStatus.INSUFFICIENT_EVIDENCE

            // Ensure insufficient_evidence never leaks stray SCORED rubric dimensions into stored records or child feedback.
            val sanitizedScores = if (isOverallInsufficient) {
                parsedScores.map { s ->
                    if (s.status == "SCORED" || s.score != null) {
                        s.copy(
                            status = "INSUFFICIENT_EVIDENCE",
                            score = null,
                            rationale = s.rationale.ifBlank { "Insufficient spoken evidence to score fairly." }
                        )
                    } else s
                }
            } else {
                parsedScores
            }

            val sanitizedStructuredFeedback = if (structuredFeedback != null && isOverallInsufficient) {
                structuredFeedback.copy(
                    evaluationStatus = SpeakingEvaluationStatus.INSUFFICIENT_EVIDENCE,
                    relevantCriteria = emptyList()
                )
            } else {
                structuredFeedback
            }

            Result.success(
                ValidatedSpeechEvaluationPayload(
                    scores = sanitizedScores,
                    evidence = parsedEvidence,
                    strengths = strengths,
                    improvementTargets = improvements,
                    evaluationQuality = quality,
                    guardrailPassed = issues.isEmpty(),
                    guardrailChecks = checks,
                    flaggedIssues = issues,
                    structuredFeedback = sanitizedStructuredFeedback
                )
            )
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    "Failed to validate speech evaluation JSON: ${e.localizedMessage ?: "malformed JSON"}",
                    e
                )
            )
        }
    }

    private fun parseEvidence(array: JSONArray): List<EvaluationEvidenceItem> =
        (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            val dim = obj.optString("dimension", "").trim()
            val note = obj.optString("note", "").trim()
            val quote = obj.optString("quote_or_feature", "").trim()
            if (dim.isBlank() && note.isBlank() && quote.isBlank()) return@mapNotNull null
            EvaluationEvidenceItem(
                dimension = dim.ifBlank { "general" },
                source = obj.optString("source", "TRANSCRIPT").trim().uppercase(),
                quoteOrFeature = quote,
                note = note
            )
        }.take(16)

    private fun parseImprovements(array: JSONArray): List<EvaluationImprovementTarget> =
        (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            val action = obj.optString("action", "").trim()
            if (action.isBlank()) return@mapNotNull null
            EvaluationImprovementTarget(
                targetSkill = obj.optString("target_skill", "Communication").trim(),
                action = action,
                groundedIn = obj.optString("grounded_in", "").trim()
            )
        }

    private fun containsFlaggedTerm(text: String, term: String): Boolean {
        val pattern = Regex("\\b${Regex.escape(term)}\\b")
        return pattern.findAll(text).any { match ->
            val windowStart = (match.range.first - 28).coerceAtLeast(0)
            val prefix = text.substring(windowStart, match.range.first)
            val isNegated = prefix.contains("no ") ||
                prefix.contains("not ") ||
                prefix.contains("never ") ||
                prefix.contains("avoid ") ||
                prefix.contains("without ") ||
                prefix.contains("don't ") ||
                prefix.contains("do not ") ||
                prefix.contains("does not ")
            !isNegated
        }
    }
}
