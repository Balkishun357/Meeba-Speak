package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import org.json.JSONArray
import org.json.JSONObject

object SpeechEvaluationConstants {
    val EVALUATION_DIMENSIONS = listOf(
        "task_completion" to "Task completion",
        "speech_clarity" to "Speech clarity",
        "sentence_formation" to "Sentence formation",
        "fluency_and_pauses" to "Fluency and pauses",
        "vocabulary" to "Vocabulary",
        "speech_organisation" to "Speech organisation",
        "relevance_of_ideas" to "Relevance of ideas",
        "age_appropriate_objectives" to "Age-appropriate objectives"
    )

    val SCORE_LABELS = mapOf(
        1 to "Emerging",
        2 to "Growing",
        3 to "Steady",
        4 to "Strong"
    )

    val EVIDENCE_SOURCES = listOf(
        "TRANSCRIPT",
        "AUDIO_FEATURE",
        "POSSIBLE_TRANSCRIPT_ARTIFACT",
        "INSUFFICIENT_EVIDENCE"
    )

    val AUDIO_CLARITY_NOTES = listOf(
        "Not provided",
        "Clear recording",
        "Some background noise",
        "Soft volume (do not penalise)",
        "Low quality / muffled"
    )

    fun rubricCriteriaFor(rubricId: String, ageBand: String): String {
        val activity = ApprovedCurriculumCatalog.findByRubricId(rubricId)
            ?: ApprovedCurriculumCatalog.activitiesForAgeBand(ageBand).firstOrNull()
        val band = MeebaCurriculum.bandFor(ageBand)
        val actLine = if (activity != null) {
            "Rubric ${activity.rubricId} (${activity.title}, Level ${activity.levelCode}, Skill: ${activity.targetSkill}, Scope: ${activity.safeTopicScope})"
        } else {
            "Age band ${band.ageBand} (${band.stageName}) general communication rubric"
        }
        return "$actLine. Focus: ${band.coreFocus.joinToString("; ")}. Bilingual note: ${band.bilingualGuidance}"
    }
}

data class AudioFeaturesInput(
    val available: Boolean = false,
    val durationSeconds: Int? = null,
    val wordCount: Int? = null,
    val pauseCount: Int? = null,
    val avgPauseMs: Int? = null,
    val clarityNote: String = "Not provided"
) {
    fun hasAnyMetric(): Boolean =
        available && (durationSeconds != null || wordCount != null || pauseCount != null || avgPauseMs != null ||
            (clarityNote.isNotBlank() && clarityNote != "Not provided"))

    /**
     * True only when real acoustic, pause, or clarity observations exist —
     * prevents duration/word-count-only inputs from unlocking speech_clarity scoring.
     */
    fun hasAcousticOrClarityMetric(): Boolean =
        available && (pauseCount != null || avgPauseMs != null ||
            (clarityNote.isNotBlank() && clarityNote != "Not provided"))

    fun toSummaryText(): String {
        if (!hasAnyMetric()) return "UNAVAILABLE (no extracted audio features provided)"
        val parts = mutableListOf<String>()
        durationSeconds?.let { parts.add("duration=${it}s") }
        wordCount?.let { parts.add("words=$it") }
        if (durationSeconds != null && durationSeconds > 0 && wordCount != null) {
            val wpm = (wordCount * 60) / durationSeconds
            parts.add("approx_rate=${wpm} WPM")
        }
        pauseCount?.let { parts.add("pauses=$it") }
        avgPauseMs?.let { parts.add("avg_pause=${it}ms") }
        if (clarityNote.isNotBlank() && clarityNote != "Not provided") {
            parts.add("audio_note=$clarityNote")
        }
        return parts.joinToString(", ")
    }

    fun toFirestoreMap(): Map<String, Any> {
        if (!hasAnyMetric()) return mapOf("available" to false, "summary" to "UNAVAILABLE")
        return buildMap {
            put("available", true)
            durationSeconds?.let { put("durationSeconds", it.toLong()) }
            wordCount?.let { put("wordCount", it.toLong()) }
            pauseCount?.let { put("pauseCount", it.toLong()) }
            avgPauseMs?.let { put("avgPauseMs", it.toLong()) }
            if (clarityNote.isNotBlank()) put("clarityNote", clarityNote.take(100))
            put("summary", toSummaryText().take(300))
        }
    }
}

data class SpeechEvaluationRequest(
    val ageBand: String,
    val targetSkill: String,
    val language: String,
    val activityInstructions: String,
    val transcript: String,
    val audioFeatures: AudioFeaturesInput,
    val rubricId: String,
    val rubricCriteria: String,
    val previousEvidenceSummary: String,
    val missionId: String? = null,
    val activityTitle: String = "",
    val foundationLessonId: String? = null,
    val evidenceTier: PracticeEvidenceTier = PracticeEvidenceTier.INDEPENDENT
)

data class DimensionScore(
    val dimensionKey: String = "",
    val dimensionLabel: String = "",
    val status: String = "INSUFFICIENT_EVIDENCE", // "SCORED" or "INSUFFICIENT_EVIDENCE"
    val score: Int? = null, // 1..4 when SCORED, null otherwise
    val rationale: String = ""
)

data class EvaluationEvidenceItem(
    val dimension: String = "",
    val source: String = "TRANSCRIPT",
    val quoteOrFeature: String = "",
    val note: String = ""
)

data class EvaluationImprovementTarget(
    val targetSkill: String = "",
    val action: String = "",
    val groundedIn: String = ""
)

data class EvaluationQualityInfo(
    val transcriptStatus: String = "UNKNOWN",
    val audioFeaturesStatus: String = "UNAVAILABLE",
    val evidenceSufficiency: String = "INSUFFICIENT",
    val possibleTranscriptErrors: String = "",
    val missingEvidenceNotes: List<String> = emptyList(),
    val rubricId: String = "",
    val guardrailNotes: String = ""
)

@Keep
@IgnoreExtraProperties
data class SpeechEvaluation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val learnerId: String = "",
    val missionId: String = "",
    val ageBand: String = "7-9",
    val targetSkill: String = "",
    val language: String = "",
    val rubricId: String = "",
    val activityInstructions: String = "",
    val transcriptPreview: String = "",
    val audioFeaturesSummary: String = "UNAVAILABLE",
    val scores: List<Map<String, Any>> = emptyList(),
    val evidence: List<Map<String, Any>> = emptyList(),
    val strengths: List<String> = emptyList(),
    val improvementTargets: List<Map<String, Any>> = emptyList(),
    val evaluationQuality: Map<String, Any> = emptyMap(),
    val guardrailPassed: Boolean = false,
    val guardrailChecks: List<String> = emptyList(),
    val modelUsed: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedScores(): List<DimensionScore> = scores.map { m ->
        val rawScore = (m["score"] as? Number)?.toInt()
        DimensionScore(
            dimensionKey = (m["dimensionKey"] as? String).orEmpty(),
            dimensionLabel = (m["dimensionLabel"] as? String).orEmpty(),
            status = (m["status"] as? String).orEmpty().ifBlank { "INSUFFICIENT_EVIDENCE" },
            score = rawScore?.takeIf { it in 1..4 },
            rationale = (m["rationale"] as? String).orEmpty()
        )
    }

    fun parsedEvidence(): List<EvaluationEvidenceItem> = evidence.map { m ->
        EvaluationEvidenceItem(
            dimension = (m["dimension"] as? String).orEmpty(),
            source = (m["source"] as? String).orEmpty().ifBlank { "TRANSCRIPT" },
            quoteOrFeature = (m["quoteOrFeature"] as? String).orEmpty(),
            note = (m["note"] as? String).orEmpty()
        )
    }

    fun parsedImprovements(): List<EvaluationImprovementTarget> = improvementTargets.map { m ->
        EvaluationImprovementTarget(
            targetSkill = (m["targetSkill"] as? String).orEmpty(),
            action = (m["action"] as? String).orEmpty(),
            groundedIn = (m["groundedIn"] as? String).orEmpty()
        )
    }

    fun parsedQuality(): EvaluationQualityInfo {
        val rawMissing = evaluationQuality["missingEvidenceNotes"] as? List<*>
        return EvaluationQualityInfo(
            transcriptStatus = (evaluationQuality["transcriptStatus"] as? String).orEmpty().ifBlank { "UNKNOWN" },
            audioFeaturesStatus = (evaluationQuality["audioFeaturesStatus"] as? String).orEmpty().ifBlank { "UNAVAILABLE" },
            evidenceSufficiency = (evaluationQuality["evidenceSufficiency"] as? String).orEmpty().ifBlank { "INSUFFICIENT" },
            possibleTranscriptErrors = (evaluationQuality["possibleTranscriptErrors"] as? String).orEmpty(),
            missingEvidenceNotes = rawMissing?.mapNotNull { it as? String } ?: emptyList(),
            rubricId = (evaluationQuality["rubricId"] as? String).orEmpty().ifBlank { rubricId },
            guardrailNotes = (evaluationQuality["guardrailNotes"] as? String).orEmpty()
        )
    }

    /**
     * Single source of truth for whether an evaluation counts as verified mastery evidence.
     * Explicit INSUFFICIENT sufficiency always excludes an evaluation even if a stray score exists.
     */
    fun hasVerifiedSufficientEvidence(): Boolean {
        val sufficiency = parsedQuality().evidenceSufficiency.trim()
        if (sufficiency.equals("INSUFFICIENT", ignoreCase = true)) return false
        return sufficiency.equals("SUFFICIENT", ignoreCase = true) ||
            sufficiency.equals("ADEQUATE", ignoreCase = true) ||
            parsedScores().any { it.status == "SCORED" && it.score != null }
    }

    /**
     * Exact canonical JSON contract required by Speech Evaluation Engine:
     * scores, evidence, strengths, improvement_targets, evaluation_quality.
     */
    fun toCanonicalJsonString(): String {
        val scoresObj = JSONObject().apply {
            parsedScores().forEach { s ->
                put(s.dimensionKey, JSONObject().apply {
                    put("status", s.status)
                    put("score", s.score ?: JSONObject.NULL)
                    put("rationale", s.rationale)
                })
            }
        }
        val evidenceArr = JSONArray().apply {
            parsedEvidence().forEach { ev ->
                put(JSONObject().apply {
                    put("dimension", ev.dimension)
                    put("source", ev.source)
                    put("quote_or_feature", ev.quoteOrFeature)
                    put("note", ev.note)
                })
            }
        }
        val improvementsArr = JSONArray().apply {
            parsedImprovements().take(2).forEach { imp ->
                put(JSONObject().apply {
                    put("target_skill", imp.targetSkill)
                    put("action", imp.action)
                    put("grounded_in", imp.groundedIn)
                })
            }
        }
        val q = parsedQuality()
        val qualityObj = JSONObject().apply {
            put("transcript_status", q.transcriptStatus)
            put("audio_features_status", q.audioFeaturesStatus)
            put("evidence_sufficiency", q.evidenceSufficiency)
            put("possible_transcript_errors", q.possibleTranscriptErrors)
            put("missing_evidence_notes", JSONArray(q.missingEvidenceNotes))
            put("rubric_id", q.rubricId)
            put("guardrail_notes", q.guardrailNotes)
        }
        return JSONObject().apply {
            put("scores", scoresObj)
            put("evidence", evidenceArr)
            put("strengths", JSONArray(strengths))
            put("improvement_targets", improvementsArr)
            put("evaluation_quality", qualityObj)
        }.toString(2)
    }
}
