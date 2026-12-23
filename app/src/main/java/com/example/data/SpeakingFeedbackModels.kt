package com.example.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Distinct, honest lifecycle states for speaking evaluation & feedback.
 * Never collapses failure or insufficient evidence into a generic "Done".
 */
enum class SpeakingEvaluationStatus(val wireValue: String) {
    PROCESSING("processing"),
    EVALUATED("evaluated"),
    INSUFFICIENT_EVIDENCE("insufficient_evidence"),
    TRANSCRIPTION_FAILED("transcription_failed"),
    EVALUATION_FAILED("evaluation_failed");

    companion object {
        fun fromRaw(raw: String?): SpeakingEvaluationStatus? = when (raw?.trim()?.lowercase()) {
            "processing" -> PROCESSING
            "evaluated" -> EVALUATED
            "insufficient_evidence" -> INSUFFICIENT_EVIDENCE
            "transcription_failed" -> TRANSCRIPTION_FAILED
            "evaluation_failed" -> EVALUATION_FAILED
            else -> null
        }
    }
}

/**
 * Four Meeba Speak product stages controlling feedback tone, length, vocabulary,
 * and whether rubric details/scores are shown.
 */
enum class FeedbackAcademyStage(
    val displayRange: String,
    val academyName: String,
    val styleGuidance: String,
    val showNumericRubric: Boolean
) {
    LITTLE_SPEAKERS(
        displayRange = "4–6",
        academyName = "Little Speakers",
        styleGuidance = "Use very simple words and short playful sentences (max 12 words each). Celebrate warmly and give ONE tiny, fun suggestion. Avoid complex terms or scores.",
        showNumericRubric = false
    ),
    YOUNG_SPEAKERS(
        displayRange = "7–10",
        academyName = "Young Speakers",
        styleGuidance = "Use friendly, encouraging explanations, a concrete child-friendly example, and one simple next practice step. Avoid complex numerical scores or jargon.",
        showNumericRubric = false
    ),
    CONFIDENT_COMMUNICATORS(
        displayRange = "11–14",
        academyName = "Confident Communicators",
        styleGuidance = "Give specific, constructive feedback on structure, clarity, fluency, and expression with a practical example and focused follow-up task.",
        showNumericRubric = true
    ),
    FUTURE_LEADERS(
        displayRange = "15–18",
        academyName = "Future Leaders",
        styleGuidance = "Give detailed, analytical, respectful feedback on delivery, reasoning, audience engagement, and persuasion with a sharp model phrasing and challenging next practice.",
        showNumericRubric = true
    );

    companion object {
        fun forAgeBand(ageBand: String): FeedbackAcademyStage = when (CurriculumStageConfig.stageForBand(ageBand)) {
            CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS -> LITTLE_SPEAKERS
            CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS -> YOUNG_SPEAKERS
            CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS -> CONFIDENT_COMMUNICATORS
            CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS -> FUTURE_LEADERS
        }

        fun forNumericAge(age: Int): FeedbackAcademyStage = when (CurriculumStageConfig.stageForAge(age)) {
            CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS -> LITTLE_SPEAKERS
            CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS -> YOUNG_SPEAKERS
            CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS -> CONFIDENT_COMMUNICATORS
            CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS -> FUTURE_LEADERS
        }
    }
}

data class RelevantCriterionFeedback(
    val criterionKey: String,
    val criterionLabel: String,
    val status: String, // "SCORED" or "INSUFFICIENT_EVIDENCE"
    val score: Int? = null,
    val rationale: String = ""
)

/**
 * Validated, typed structured feedback contract returned by the Speaking Evaluation pipeline
 * and rendered directly by SpeakingFeedbackScreen.
 */
data class StructuredSpeakingFeedback(
    val completionStatus: String,
    val activityTitle: String,
    val positiveFeedback: String,
    val strengths: List<String>,
    val improvementArea: String,
    val improvementExplanation: String,
    val exampleBetterResponse: String,
    val nextPractice: String,
    val encouragement: String,
    val evidenceSummary: String,
    val evaluationStatus: SpeakingEvaluationStatus,
    val academyStage: FeedbackAcademyStage = FeedbackAcademyStage.YOUNG_SPEAKERS,
    val languageUsed: String = "English",
    val audioObservationNote: String = "",
    val transcriptPreviewSafe: String = "",
    val relevantCriteria: List<RelevantCriterionFeedback> = emptyList(),
    val savedToCloud: Boolean = true,
    val evaluationId: String = "",
    val modelUsed: String = ""
) {
    /** Concatenates all user-facing prose for ChildSafetyGuard / AiOutputSafetyGate screening. */
    fun allProseForSafetyScreening(): String = buildString {
        append(completionStatus).append(' ')
        append(activityTitle).append(' ')
        append(positiveFeedback).append(' ')
        strengths.forEach { append(it).append(' ') }
        append(improvementArea).append(' ')
        append(improvementExplanation).append(' ')
        append(exampleBetterResponse).append(' ')
        append(nextPractice).append(' ')
        append(encouragement).append(' ')
        append(evidenceSummary)
    }.trim()
}

/**
 * Selects ONLY the evaluation criteria relevant to the assigned activity and age stage.
 * Never evaluates every possible criterion for every activity.
 */
object ActivityCriteriaSelector {
    val ALL_CRITERIA = listOf(
        "Relevance to topic",
        "Sentence clarity",
        "Vocabulary",
        "Fluency and continuity",
        "Story structure",
        "Organisation of ideas",
        "Expression",
        "Reasoning",
        "Audience engagement",
        "Task completion"
    )

    fun relevantCriteriaFor(
        targetSkill: String,
        activityTitle: String,
        activityInstructions: String,
        stage: FeedbackAcademyStage
    ): List<String> {
        val text = "$targetSkill $activityTitle $activityInstructions".lowercase()
        val selected = linkedSetOf<String>()
        selected.add("Relevance to topic")
        selected.add("Task completion")

        when {
            listOf("story", "tale", "narrat", "sequenc", "beginning", "ending", "kahani").any { it in text } -> {
                selected.add("Story structure")
                selected.add("Expression")
                if (stage != FeedbackAcademyStage.LITTLE_SPEAKERS) {
                    selected.add("Sentence clarity")
                }
            }
            listOf("opinion", "persua", "debate", "argu", "why", "reason", "convince").any { it in text } -> {
                selected.add("Reasoning")
                selected.add("Organisation of ideas")
                if (stage == FeedbackAcademyStage.FUTURE_LEADERS || stage == FeedbackAcademyStage.CONFIDENT_COMMUNICATORS) {
                    selected.add("Audience engagement")
                }
            }
            listOf("explain", "describe", "introduce", "show", "animal", "favourite", "favorite", "detail").any { it in text } -> {
                selected.add("Sentence clarity")
                selected.add("Vocabulary")
                if (stage == FeedbackAcademyStage.CONFIDENT_COMMUNICATORS || stage == FeedbackAcademyStage.FUTURE_LEADERS) {
                    selected.add("Organisation of ideas")
                }
            }
            listOf("present", "speech", "talk", "audience", "pitch").any { it in text } -> {
                selected.add("Organisation of ideas")
                selected.add("Audience engagement")
                selected.add("Fluency and continuity")
                selected.add("Expression")
            }
            else -> {
                selected.add("Sentence clarity")
                if (stage == FeedbackAcademyStage.LITTLE_SPEAKERS) {
                    selected.add("Expression")
                } else {
                    selected.add("Vocabulary")
                    selected.add("Organisation of ideas")
                }
            }
        }
        return selected.take(if (stage == FeedbackAcademyStage.LITTLE_SPEAKERS) 4 else 6)
    }

    /** Maps the 8 stored rubric dimensions down to the ones most relevant to the activity. */
    fun relevantDimensionKeysFor(
        targetSkill: String,
        activityTitle: String,
        activityInstructions: String,
        stage: FeedbackAcademyStage
    ): Set<String> {
        val criteria = relevantCriteriaFor(targetSkill, activityTitle, activityInstructions, stage)
        val keys = linkedSetOf("task_completion", "relevance_of_ideas")
        if ("Story structure" in criteria || "Organisation of ideas" in criteria) keys.add("speech_organisation")
        if ("Sentence clarity" in criteria || "Reasoning" in criteria) keys.add("sentence_formation")
        if ("Vocabulary" in criteria) keys.add("vocabulary")
        if ("Fluency and continuity" in criteria) keys.add("fluency_and_pauses")
        if ("Expression" in criteria || "Audience engagement" in criteria) keys.add("age_appropriate_objectives")
        return keys
    }
}

/**
 * Detects spoken/preferred language without translating Hindi into English,
 * and provides localized UI labels for English, Hindi (Devanagari), and Hinglish.
 */
object SpeakingFeedbackLanguageHelper {

    private val devanagariRegex = Regex("[\\u0900-\\u097F]")
    private val latinWordRegex = Regex("[A-Za-z]{2,}")
    private val hinglishMarkers = setOf(
        "mera", "meri", "mere", "mujhe", "main", "mein", "hum", "hoon", "hun", "hai", "hain", "tha", "thi",
        "bahut", "bohot", "bahot", "acha", "accha", "acchha", "kyunki", "isliye", "lekin", "aur", "phir", "fir",
        "nahi", "nahin", "kya", "kaise", "pasand", "dost", "ghar", "school", "kahani", "bolna", "raha", "rahi",
        "karna", "karta", "karti", "wala", "wali", "bhi", "toh", "liye", "apna", "ek", "naam", "thoda", "pehle",
        "aakhir", "lagta", "jab", "tab", "yeh", "woh", "ko", "se", "ka", "ki", "ke"
    )

    fun resolveFeedbackLanguage(transcript: String, preferredLanguage: String): String {
        val hasDevanagari = devanagariRegex.containsMatchIn(transcript)
        val latinWords = latinWordRegex.findAll(transcript.lowercase()).map { it.value }.toList()
        val hasSubstantialLatin = latinWords.size >= 2
        val hinglishHits = latinWords.count { it in hinglishMarkers }
        val prefersHindi = preferredLanguage.trim().equals("Hindi", ignoreCase = true)
        val prefersBilingual = preferredLanguage.contains("bilingual", ignoreCase = true) ||
            preferredLanguage.contains("hinglish", ignoreCase = true)

        val romanizedHindiDominant = prefersHindi && hinglishHits >= 1 && (latinWords.size - hinglishHits) <= 1

        return when {
            hasDevanagari && hasSubstantialLatin -> "Hinglish"
            hasDevanagari -> "Hindi"
            romanizedHindiDominant -> "Hindi"
            hinglishHits >= 2 && latinWords.size >= 3 -> "Hinglish"
            hinglishHits >= 1 && prefersBilingual -> "Hinglish"
            prefersHindi && transcript.isBlank() -> "Hindi"
            prefersBilingual && transcript.isBlank() -> "Hinglish"
            preferredLanguage.contains("Hinglish", ignoreCase = true) -> "Hinglish"
            else -> "English"
        }
    }

    data class LocalizedFeedbackLabels(
        val completionHeading: String,
        val strengthsTitle: String,
        val improvementTitle: String,
        val exampleTitle: String,
        val nextPracticeTitle: String,
        val evidenceTitle: String,
        val rubricTitle: String,
        val continueButton: String,
        val backHomeButton: String,
        val tryAgainButton: String,
        val insufficientTitle: String,
        val notSavedCloudBadge: String
    )

    fun labelsFor(language: String): LocalizedFeedbackLabels = when (language.trim().lowercase()) {
        "hindi" -> LocalizedFeedbackLabels(
            completionHeading = "बोलने का अभ्यास पूरा हुआ",
            strengthsTitle = "आपने क्या अच्छा किया",
            improvementTitle = "सुधार करने के लिए एक बात",
            exampleTitle = "इसे ऐसे भी कह सकते हैं",
            nextPracticeTitle = "अगली बार यह कोशिश करें",
            evidenceTitle = "यह फीडबैक किस पर आधारित है",
            rubricTitle = "इस गतिविधि के मुख्य कौशल",
            continueButton = "अभ्यास जारी रखें",
            backHomeButton = "होम पर जाएँ",
            tryAgainButton = "फिर से कोशिश करें",
            insufficientTitle = "थोड़ी और आवाज़ की ज़रूरत है",
            notSavedCloudBadge = "अभी क्लाउड में सेव नहीं हुआ"
        )
        "hinglish" -> LocalizedFeedbackLabels(
            completionHeading = "Practice complete — shabash!",
            strengthsTitle = "Aapne kya achha kiya",
            improvementTitle = "Ek cheez jo better ho sakti hai",
            exampleTitle = "Ise aise bhi bol sakte ho",
            nextPracticeTitle = "Ab yeh try karo",
            evidenceTitle = "Yeh feedback kis par based hai",
            rubricTitle = "Is activity ke key skills",
            continueButton = "Continue Practising",
            backHomeButton = "Back to Home",
            tryAgainButton = "Phir se try karo",
            insufficientTitle = "Thoda aur bol kar try karo",
            notSavedCloudBadge = "Not saved to cloud yet"
        )
        else -> LocalizedFeedbackLabels(
            completionHeading = "Speaking feedback",
            strengthsTitle = "What you did well",
            improvementTitle = "One thing to improve",
            exampleTitle = "Example of how to improve",
            nextPracticeTitle = "Try this next",
            evidenceTitle = "What this feedback is based on",
            rubricTitle = "Activity rubric details",
            continueButton = "Continue practising",
            backHomeButton = "Back to Home",
            tryAgainButton = "Try again",
            insufficientTitle = "We need a little more speech",
            notSavedCloudBadge = "Not saved to cloud yet"
        )
    }

    fun languagePromptInstruction(resolvedLanguage: String): String = when (resolvedLanguage.lowercase()) {
        "hindi" -> "IMPORTANT LANGUAGE RULE: The child spoke in Hindi (Devanagari). Write EVERY field inside structured_feedback in natural, warm Hindi using Devanagari script. Do NOT translate Hindi to English."
        "hinglish" -> "IMPORTANT LANGUAGE RULE: The child spoke in Hinglish (Hindi-English mix). Write structured_feedback in warm, natural Hinglish that mirrors the child's bilingual style. Accept code-switching as a strength."
        else -> "IMPORTANT LANGUAGE RULE: The child spoke in English. Write structured_feedback in clear, encouraging English suitable for Indian children."
    }
}

/**
 * Strict parser & validator for StructuredSpeakingFeedback.
 * - Rejects missing required fields, malformed JSON, or bare generic "Done" responses.
 * - Preserves Devanagari Unicode cleanly.
 * - Blocks diagnostic/shaming language and fabricated scores for insufficient evidence.
 */
object SpeakingFeedbackValidator {

    private val REQUIRED_EVALUATED_KEYS = listOf(
        "completion_status",
        "activity_title",
        "positive_feedback",
        "strengths",
        "improvement_area",
        "improvement_explanation",
        "example_better_response",
        "next_practice",
        "encouragement",
        "evidence_summary",
        "evaluation_status"
    )

    private val GENERIC_USELESS_VALUES = setOf(
        "done", "done!", "ok", "okay", "completed", "complete", "finished", "good", "good job",
        "nice job", "great job", "well done", "try harder", "keep practising", "keep practicing",
        "speak better", "improve your confidence", "n/a", "none"
    )

    private val technicalStripRegex = Regex(
        """(\bRUB-[A-Z0-9-]+\b|\bINSUFFICIENT_EVIDENCE\b|\bPOSSIBLE_TRANSCRIPT_ARTIFACT\b|\bAUDIO_FEATURE\b|\bSCORED\b|\{[^{}]*\})""",
        RegexOption.IGNORE_CASE
    )

    fun sanitizeChildText(raw: String): String = raw
        .replace(technicalStripRegex, "")
        .replace(Regex("\\s{2,}"), " ")
        .trim()

    fun parseStructuredFeedbackObject(
        obj: JSONObject,
        request: SpeechEvaluationRequest,
        scores: List<DimensionScore> = emptyList(),
        modelUsed: String = ""
    ): Result<StructuredSpeakingFeedback> {
        val rawStatus = obj.optString("evaluation_status", "").trim().lowercase()
        val parsedStatus = SpeakingEvaluationStatus.fromRaw(rawStatus)
            ?: return Result.failure(
                IllegalStateException("Feedback missing valid evaluation_status.")
            )

        if (parsedStatus != SpeakingEvaluationStatus.EVALUATED &&
            parsedStatus != SpeakingEvaluationStatus.INSUFFICIENT_EVIDENCE
        ) {
            return Result.failure(
                IllegalStateException("Unexpected model evaluation_status: $rawStatus")
            )
        }

        val stage = FeedbackAcademyStage.forAgeBand(request.ageBand)
        val resolvedLanguage = SpeakingFeedbackLanguageHelper.resolveFeedbackLanguage(
            transcript = request.transcript,
            preferredLanguage = request.language
        )

        val completionStatus = sanitizeChildText(obj.optString("completion_status", ""))
        val activityTitle = sanitizeChildText(obj.optString("activity_title", ""))
            .ifBlank { request.activityTitle.ifBlank { request.targetSkill } }
        val positiveFeedback = sanitizeChildText(obj.optString("positive_feedback", ""))
        val strengthsArr = obj.optJSONArray("strengths") ?: JSONArray()
        val strengths = (0 until strengthsArr.length())
            .mapNotNull { i -> sanitizeChildText(strengthsArr.optString(i, "")).takeIf { it.isNotEmpty() } }
            .distinct()
            .take(3)
        val improvementArea = sanitizeChildText(obj.optString("improvement_area", ""))
        val improvementExplanation = sanitizeChildText(obj.optString("improvement_explanation", ""))
        val exampleBetterResponse = sanitizeChildText(obj.optString("example_better_response", ""))
        val nextPractice = sanitizeChildText(obj.optString("next_practice", ""))
        val encouragement = sanitizeChildText(obj.optString("encouragement", ""))
        val evidenceSummary = sanitizeChildText(obj.optString("evidence_summary", ""))

        if (parsedStatus == SpeakingEvaluationStatus.EVALUATED) {
            // Require ALL structured fields so the model can never return a bare "Done".
            for (key in REQUIRED_EVALUATED_KEYS) {
                if (!obj.has(key) || obj.isNull(key)) {
                    return Result.failure(
                        IllegalStateException("Structured feedback missing required field: $key")
                    )
                }
            }
            if (positiveFeedback.length < 8 || positiveFeedback.lowercase() in GENERIC_USELESS_VALUES) {
                return Result.failure(
                    IllegalStateException("Structured feedback positive_feedback is too generic or empty.")
                )
            }
            if (strengths.isEmpty()) {
                return Result.failure(
                    IllegalStateException("Structured feedback must include 1–3 specific strengths.")
                )
            }
            if (improvementArea.length < 4 || improvementArea.lowercase() in GENERIC_USELESS_VALUES) {
                return Result.failure(
                    IllegalStateException("Structured feedback missing a specific improvement_area.")
                )
            }
            if (improvementExplanation.length < 6) {
                return Result.failure(
                    IllegalStateException("Structured feedback missing improvement_explanation.")
                )
            }
            if (exampleBetterResponse.length < 4) {
                return Result.failure(
                    IllegalStateException("Structured feedback missing example_better_response.")
                )
            }
            if (nextPractice.length < 6) {
                return Result.failure(
                    IllegalStateException("Structured feedback missing next_practice.")
                )
            }
            if (encouragement.length < 4) {
                return Result.failure(
                    IllegalStateException("Structured feedback missing encouragement.")
                )
            }
            if (evidenceSummary.length < 6) {
                return Result.failure(
                    IllegalStateException("Structured feedback missing evidence_summary.")
                )
            }
        } else {
            // INSUFFICIENT_EVIDENCE: must explain honestly why and invite retry; never invent scores.
            if (evidenceSummary.length < 6) {
                return Result.failure(
                    IllegalStateException("Insufficient-evidence response must explain why in evidence_summary.")
                )
            }
            if (nextPractice.length < 6) {
                return Result.failure(
                    IllegalStateException("Insufficient-evidence response must invite the child to try again in next_practice.")
                )
            }
        }

        val audioNote = buildAudioObservationNote(request.audioFeatures, resolvedLanguage)
        val relevantKeys = ActivityCriteriaSelector.relevantDimensionKeysFor(
            targetSkill = request.targetSkill,
            activityTitle = activityTitle,
            activityInstructions = request.activityInstructions,
            stage = stage
        )
        val criteriaFeedback = if (parsedStatus == SpeakingEvaluationStatus.EVALUATED && stage.showNumericRubric) {
            scores.filter { it.dimensionKey in relevantKeys }.map { s ->
                RelevantCriterionFeedback(
                    criterionKey = s.dimensionKey,
                    criterionLabel = s.dimensionLabel,
                    status = s.status,
                    score = if (s.status == "SCORED") s.score else null,
                    rationale = sanitizeChildText(s.rationale)
                )
            }
        } else {
            emptyList()
        }

        val safeFallbackTitle = if (parsedStatus == SpeakingEvaluationStatus.INSUFFICIENT_EVIDENCE) {
            SpeakingFeedbackLanguageHelper.labelsFor(resolvedLanguage).insufficientTitle
        } else {
            SpeakingFeedbackLanguageHelper.labelsFor(resolvedLanguage).completionHeading
        }

        return Result.success(
            StructuredSpeakingFeedback(
                completionStatus = completionStatus.ifBlank { safeFallbackTitle },
                activityTitle = activityTitle,
                positiveFeedback = positiveFeedback.ifBlank {
                    when (resolvedLanguage.lowercase()) {
                        "hindi" -> "आपने बोलने की कोशिश की — यही सबसे अच्छा पहला कदम है।"
                        "hinglish" -> "Aapne bolne ki koshish ki — yeh sabse achha pehla step hai."
                        else -> "Thank you for trying this speaking activity!"
                    }
                },
                strengths = strengths,
                improvementArea = improvementArea,
                improvementExplanation = improvementExplanation,
                exampleBetterResponse = exampleBetterResponse,
                nextPractice = nextPractice,
                encouragement = encouragement.ifBlank {
                    when (resolvedLanguage.lowercase()) {
                        "hindi" -> "धीरज रखें और फिर से अपनी आवाज़ में कोशिश करें!"
                        "hinglish" -> "No worries, phir se apni aawaaz mein try karo!"
                        else -> "Take your time and try again whenever you're ready!"
                    }
                },
                evidenceSummary = evidenceSummary,
                evaluationStatus = parsedStatus,
                academyStage = stage,
                languageUsed = resolvedLanguage,
                audioObservationNote = audioNote,
                transcriptPreviewSafe = ChildSafetyGuard.redactSensitiveInfo(request.transcript.trim()),
                relevantCriteria = criteriaFeedback,
                modelUsed = modelUsed
            )
        )
    }

    fun buildAudioObservationNote(audio: AudioFeaturesInput, language: String): String = when (language.lowercase()) {
        "hindi" -> when {
            !audio.hasAnyMetric() -> "यह फीडबैक आपके बोले गए शब्दों पर आधारित है (इस बार आवाज़ की रफ़्तार मापी नहीं गई)।"
            audio.clarityNote.contains("Soft volume", ignoreCase = true) -> "आपकी आवाज़ धीमी थी — धीरे बोलने पर कोई अंक नहीं काटे जाते!"
            else -> "आपके शब्दों के साथ रिकॉर्डिंग की लंबाई और विराम देखे गए।"
        }
        "hinglish" -> when {
            !audio.hasAnyMetric() -> "Yeh feedback aapke bole hue words par based hai (is baar pace measure nahi hua)."
            audio.clarityNote.contains("Soft volume", ignoreCase = true) -> "Aapki aawaaz soft thi — dheere bolne ke liye koi penalty nahi hai!"
            else -> "Aapke words ke saath recording length aur pauses dekhe gaye."
        }
        else -> when {
            !audio.hasAnyMetric() -> "Feedback is based on your spoken words (voice pace wasn't measured this time)."
            audio.clarityNote.contains("Soft volume", ignoreCase = true) -> "Your voice was soft — we never penalise speaking gently."
            else -> "Based on your spoken words, recording length, and natural pauses."
        }
    }

    /** Builds an honest insufficient-evidence feedback object when transcript is genuinely too short locally. */
    fun buildLocalInsufficientEvidence(
        request: SpeechEvaluationRequest,
        reason: String
    ): StructuredSpeakingFeedback {
        val lang = SpeakingFeedbackLanguageHelper.resolveFeedbackLanguage(request.transcript, request.language)
        val stage = FeedbackAcademyStage.forAgeBand(request.ageBand)
        val labels = SpeakingFeedbackLanguageHelper.labelsFor(lang)
        val nextPrompt = when (lang.lowercase()) {
            "hindi" -> "शांत जगह में थोड़ा पास आकर 2–3 पूरे वाक्य बोलकर फिर से कोशिश करें।"
            "hinglish" -> "Shant jagah mein mic ke thoda paas 2–3 poore sentences bolkar phir se try karo."
            else -> "Try recording 2–3 short sentences in a quieter spot so we can give helpful feedback."
        }
        val enc = when (lang.lowercase()) {
            "hindi" -> "कोई बात नहीं! अगली कोशिश और आसान लगेगी।"
            "hinglish" -> "Koi baat nahi! Agli koshish aur easy lagegi."
            else -> "No worries at all — every try helps you warm up!"
        }
        return StructuredSpeakingFeedback(
            completionStatus = labels.insufficientTitle,
            activityTitle = request.activityTitle.ifBlank { request.targetSkill.ifBlank { "Speaking Practice" } },
            positiveFeedback = when (lang.lowercase()) {
                "hindi" -> "शुरू करने के लिए शाबाश।"
                "hinglish" -> "Start karne ke liye shabash."
                else -> "Thanks for stepping up to practise."
            },
            strengths = emptyList(),
            improvementArea = "",
            improvementExplanation = "",
            exampleBetterResponse = "",
            nextPractice = nextPrompt,
            encouragement = enc,
            evidenceSummary = reason,
            evaluationStatus = SpeakingEvaluationStatus.INSUFFICIENT_EVIDENCE,
            academyStage = stage,
            languageUsed = lang,
            audioObservationNote = buildAudioObservationNote(request.audioFeatures, lang),
            transcriptPreviewSafe = ChildSafetyGuard.redactSensitiveInfo(request.transcript.trim()),
            savedToCloud = false
        )
    }

    /**
     * Reconstructs an honest StructuredSpeakingFeedback from a previously persisted Firestore SpeechEvaluation.
     * Never fabricates an example sentence that wasn't recorded.
     */
    fun fromSavedEvaluation(
        eval: SpeechEvaluation,
        activityTitleFallback: String = ""
    ): StructuredSpeakingFeedback {
        val quality = eval.parsedQuality()
        val parsedScores = eval.parsedScores()
        val scoredCount = parsedScores.count { it.status == "SCORED" && it.score != null }
        val insufficient = quality.evidenceSufficiency.equals("INSUFFICIENT", ignoreCase = true) || scoredCount == 0
        val stage = FeedbackAcademyStage.forAgeBand(eval.ageBand)
        val lang = SpeakingFeedbackLanguageHelper.resolveFeedbackLanguage(eval.transcriptPreview, eval.language)
        val labels = SpeakingFeedbackLanguageHelper.labelsFor(lang)
        val firstImp = eval.parsedImprovements().firstOrNull()
        val safeStrengths = eval.strengths.map(::sanitizeChildText).filter { it.isNotBlank() }.take(3)
        val relevantKeys = ActivityCriteriaSelector.relevantDimensionKeysFor(
            targetSkill = eval.targetSkill,
            activityTitle = activityTitleFallback,
            activityInstructions = eval.activityInstructions,
            stage = stage
        )
        val criteriaFeedback = if (!insufficient && stage.showNumericRubric) {
            parsedScores.filter { it.dimensionKey in relevantKeys }.map { s ->
                RelevantCriterionFeedback(
                    criterionKey = s.dimensionKey,
                    criterionLabel = s.dimensionLabel,
                    status = s.status,
                    score = if (s.status == "SCORED") s.score else null,
                    rationale = sanitizeChildText(s.rationale)
                )
            }
        } else {
            emptyList()
        }
        val fallbackPositive = when (lang.lowercase()) {
            "hindi" -> "इस बोलने के अभ्यास को पूरा करने के लिए शाबाश।"
            "hinglish" -> "Is speaking practice ko complete karne ke liye shabash."
            else -> "Thanks for completing this speaking practice."
        }
        val fallbackNext = when (lang.lowercase()) {
            "hindi" -> "इस विषय पर एक और छोटा अभ्यास करके देखें।"
            "hinglish" -> "Is topic par ek aur chhoti recording try karo."
            else -> "Try another short recording on this topic to practise further."
        }
        val fallbackEncouragement = when (lang.lowercase()) {
            "hindi" -> "अपनी गति से ऐसे ही अभ्यास करते रहें।"
            "hinglish" -> "Apne pace se aise hi practice karte raho."
            else -> "Keep practising at your own pace."
        }
        val fallbackEvidence = when (lang.lowercase()) {
            "hindi" -> if (insufficient) "सही फीडबैक के लिए इस क्लिप में पर्याप्त आवाज़ नहीं थी।"
                else "यह फीडबैक इस अभ्यास के सहेजे गए शब्दों पर आधारित है।"
            "hinglish" -> if (insufficient) "Fair feedback ke liye is clip mein kaafi spoken words nahi the."
                else "Yeh feedback is practice ke saved transcript par based hai."
            else -> if (insufficient) "There was not enough spoken evidence to evaluate this clip fairly."
                else "Grounded in the saved transcript from this practice session."
        }
        val fallbackAudioNote = when (lang.lowercase()) {
            "hindi" -> if (eval.audioFeaturesSummary.startsWith("UNAVAILABLE", true)) {
                "यह फीडबैक आपके बोले गए शब्दों पर केंद्रित है (आवाज़ की रफ़्तार मापी नहीं गई)।"
            } else {
                "आपके बोले गए शब्दों और रिकॉर्डिंग की जानकारी पर आधारित।"
            }
            "hinglish" -> if (eval.audioFeaturesSummary.startsWith("UNAVAILABLE", true)) {
                "Yeh feedback aapke bole hue words par focused hai (voice pace measure nahi hua)."
            } else {
                "Aapke words aur recording features par based."
            }
            else -> if (eval.audioFeaturesSummary.startsWith("UNAVAILABLE", true)) {
                "Feedback focused on your spoken words (voice pace wasn't measured)."
            } else {
                "Based on your spoken words and recording features."
            }
        }
        return StructuredSpeakingFeedback(
            completionStatus = if (insufficient) labels.insufficientTitle else labels.completionHeading,
            activityTitle = activityTitleFallback.ifBlank { eval.targetSkill.ifBlank { "Speaking Practice" } },
            positiveFeedback = safeStrengths.firstOrNull() ?: fallbackPositive,
            strengths = safeStrengths,
            improvementArea = sanitizeChildText(firstImp?.targetSkill.orEmpty()),
            improvementExplanation = sanitizeChildText(firstImp?.action.orEmpty()),
            exampleBetterResponse = "",
            nextPractice = sanitizeChildText(firstImp?.action.orEmpty()).ifBlank { fallbackNext },
            encouragement = fallbackEncouragement,
            evidenceSummary = sanitizeChildText(firstImp?.groundedIn.orEmpty().ifBlank { fallbackEvidence }),
            evaluationStatus = if (insufficient) SpeakingEvaluationStatus.INSUFFICIENT_EVIDENCE else SpeakingEvaluationStatus.EVALUATED,
            academyStage = stage,
            languageUsed = lang,
            audioObservationNote = fallbackAudioNote,
            transcriptPreviewSafe = ChildSafetyGuard.redactSensitiveInfo(eval.transcriptPreview),
            relevantCriteria = criteriaFeedback,
            savedToCloud = true,
            evaluationId = eval.id,
            modelUsed = eval.modelUsed
        )
    }
}
