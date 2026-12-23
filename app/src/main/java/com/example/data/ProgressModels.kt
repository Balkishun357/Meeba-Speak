package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import org.json.JSONArray
import org.json.JSONObject

object ProgressConstants {
    val TREND_STATUSES = listOf(
        "IMPROVING",
        "STEADY",
        "NEEDS_PRACTICE",
        "PARTICIPATION_ONLY",
        "INSUFFICIENT_EVIDENCE",
        "CONTRADICTORY"
    )

    fun trendLabel(raw: String): String = when (raw.uppercase()) {
        "IMPROVING" -> "Improving"
        "STEADY" -> "Steady"
        "NEEDS_PRACTICE" -> "Needs practice"
        "PARTICIPATION_ONLY" -> "Participation only"
        "CONTRADICTORY" -> "Mixed evidence"
        else -> "Insufficient evidence"
    }

    val EVIDENCE_QUALITY_RATINGS = listOf("STRONG", "MODERATE", "LIMITED", "INSUFFICIENT")
}

data class ProgressHistoryInput(
    val learner: LearnerProfile,
    val reports: List<IntelligenceReport>,
    val evaluations: List<SpeechEvaluation>,
    val evidenceEntries: List<EvidenceEntry>,
    val missions: List<DailyMission>,
    val coachSessionCount: Int,
    val teacherObservationsAuthorized: Boolean,
    val teacherObservationsText: String
) {
    val previousReports: List<IntelligenceReport>
        get() = if (reports.size > 1) reports.drop(1) else emptyList()

    val currentReport: IntelligenceReport?
        get() = reports.firstOrNull()

    val completedMissions: List<DailyMission>
        get() = missions.filter { it.completed }

    val parentObservations: List<EvidenceEntry>
        get() = evidenceEntries.filter { it.sourceType == EvidenceSourceType.PARENT_OBSERVATION.value }

    val activityEvidence: List<EvidenceEntry>
        get() = evidenceEntries.filter { it.sourceType == EvidenceSourceType.ACTIVITY_EVIDENCE.value }

    val verifiedEvaluations: List<SpeechEvaluation>
        get() = evaluations.filter { it.hasVerifiedSufficientEvidence() }

    val distinctRubricIds: Set<String>
        get() = verifiedEvaluations.mapNotNull { it.rubricId.takeIf(String::isNotBlank) }.toSet()

    val distinctDifficulties: Set<String>
        get() = completedMissions.mapNotNull { it.difficulty.takeIf(String::isNotBlank) }.toSet()

    val hasRubricOrDifficultyChange: Boolean
        get() = distinctRubricIds.size > 1 || distinctDifficulties.size > 1

    /**
     * True only when at least 2 verified (non-INSUFFICIENT) speech evaluations share
     * the same non-blank rubricId and ageBand. Report count alone never proves comparability.
     */
    val hasComparableEvidence: Boolean
        get() {
            val byRubric = verifiedEvaluations
                .filter { it.rubricId.isNotBlank() }
                .groupBy { it.rubricId to it.ageBand }
            return byRubric.any { (_, group) -> group.size >= 2 }
        }

    val totalParticipationCount: Int
        get() = completedMissions.size + coachSessionCount
}

data class ProgressOverallSummary(
    val summaryText: String = "",
    val baselineComparison: String = "",
    val participationVsMastery: String = "",
    val parentReportPlainLanguage: String = ""
)

data class SkillTrendItem(
    val skill: String = "",
    val trendStatus: String = "INSUFFICIENT_EVIDENCE",
    val comparableEvidence: Boolean = false,
    val rubricOrDifficultyNote: String = "",
    val evidenceSummary: String = ""
)

data class ProgressEvidenceQuality(
    val overallRating: String = "LIMITED",
    val comparableRubricCount: Int = 0,
    val rubricOrDifficultyChanges: String = "",
    val participationCount: Int = 0,
    val verifiedMasteryObservations: Int = 0,
    val insufficientOrContradictoryNotes: List<String> = emptyList(),
    val teacherObservationsAuthorized: Boolean = false
)

data class ProgressPracticePriority(
    val skill: String = "",
    val reason: String = "",
    val nextObjective: String = "",
    val groundedIn: String = ""
)

data class ProgressRecommendedActivity(
    val title: String = "",
    val focusSkill: String = "",
    val languageMode: String = "Bilingual Hindi-English",
    val duration: String = "10 minutes",
    val activityType: String = "Offline speaking practice",
    val parentTip: String = ""
)

@Keep
@IgnoreExtraProperties
data class ProgressReport(
    @DocumentId val id: String = "",
    val userId: String = "",
    val learnerId: String = "",
    val ageBandUsed: String = "7-9",
    val assessmentsAnalyzedCount: Long = 0L,
    val evaluationsAnalyzedCount: Long = 0L,
    val completedActivitiesCount: Long = 0L,
    val parentObservationsCount: Long = 0L,
    val teacherObservationsIncluded: Boolean = false,
    val overallLearningSummary: Map<String, Any> = emptyMap(),
    val skillTrends: List<Map<String, Any>> = emptyList(),
    val evidenceQuality: Map<String, Any> = emptyMap(),
    val strengths: List<String> = emptyList(),
    val practicePriorities: List<Map<String, Any>> = emptyList(),
    val recommendedActivities: List<Map<String, Any>> = emptyList(),
    val guardrailPassed: Boolean = false,
    val guardrailChecks: List<String> = emptyList(),
    val modelUsed: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedSummary(): ProgressOverallSummary = ProgressOverallSummary(
        summaryText = (overallLearningSummary["summaryText"] as? String).orEmpty(),
        baselineComparison = (overallLearningSummary["baselineComparison"] as? String).orEmpty(),
        participationVsMastery = (overallLearningSummary["participationVsMastery"] as? String).orEmpty(),
        parentReportPlainLanguage = (overallLearningSummary["parentReportPlainLanguage"] as? String).orEmpty()
    )

    fun parsedSkillTrends(): List<SkillTrendItem> = skillTrends.map { m ->
        SkillTrendItem(
            skill = (m["skill"] as? String).orEmpty(),
            trendStatus = (m["trendStatus"] as? String).orEmpty().ifBlank { "INSUFFICIENT_EVIDENCE" },
            comparableEvidence = (m["comparableEvidence"] as? Boolean) ?: false,
            rubricOrDifficultyNote = (m["rubricOrDifficultyNote"] as? String).orEmpty(),
            evidenceSummary = (m["evidenceSummary"] as? String).orEmpty()
        )
    }

    fun parsedEvidenceQuality(): ProgressEvidenceQuality {
        val rawNotes = evidenceQuality["insufficientOrContradictoryNotes"] as? List<*>
        return ProgressEvidenceQuality(
            overallRating = (evidenceQuality["overallRating"] as? String).orEmpty().ifBlank { "LIMITED" },
            comparableRubricCount = (evidenceQuality["comparableRubricCount"] as? Number)?.toInt() ?: 0,
            rubricOrDifficultyChanges = (evidenceQuality["rubricOrDifficultyChanges"] as? String).orEmpty(),
            participationCount = (evidenceQuality["participationCount"] as? Number)?.toInt() ?: 0,
            verifiedMasteryObservations = (evidenceQuality["verifiedMasteryObservations"] as? Number)?.toInt() ?: 0,
            insufficientOrContradictoryNotes = rawNotes?.mapNotNull { it as? String } ?: emptyList(),
            teacherObservationsAuthorized = (evidenceQuality["teacherObservationsAuthorized"] as? Boolean) ?: false
        )
    }

    fun parsedPracticePriorities(): List<ProgressPracticePriority> = practicePriorities.map { m ->
        ProgressPracticePriority(
            skill = (m["skill"] as? String).orEmpty(),
            reason = (m["reason"] as? String).orEmpty(),
            nextObjective = (m["nextObjective"] as? String).orEmpty(),
            groundedIn = (m["groundedIn"] as? String).orEmpty()
        )
    }

    fun parsedRecommendedActivities(): List<ProgressRecommendedActivity> = recommendedActivities.map { m ->
        ProgressRecommendedActivity(
            title = (m["title"] as? String).orEmpty(),
            focusSkill = (m["focusSkill"] as? String).orEmpty(),
            languageMode = (m["languageMode"] as? String).orEmpty(),
            duration = (m["duration"] as? String).orEmpty(),
            activityType = (m["activityType"] as? String).orEmpty(),
            parentTip = (m["parentTip"] as? String).orEmpty()
        )
    }

    /**
     * Exact canonical JSON contract for the Progress Intelligence Engine:
     * overall_learning_summary, skill_trends, evidence_quality,
     * strengths, practice_priorities, recommended_activities.
     */
    fun toCanonicalJsonString(): String {
        val s = parsedSummary()
        val summaryObj = JSONObject().apply {
            put("summary_text", s.summaryText)
            put("baseline_comparison", s.baselineComparison)
            put("participation_vs_mastery", s.participationVsMastery)
            put("parent_report_plain_language", s.parentReportPlainLanguage)
        }
        val trendsArr = JSONArray().apply {
            parsedSkillTrends().forEach { t ->
                put(JSONObject().apply {
                    put("skill", t.skill)
                    put("trend_status", t.trendStatus)
                    put("comparable_evidence", t.comparableEvidence)
                    put("rubric_or_difficulty_note", t.rubricOrDifficultyNote)
                    put("evidence_summary", t.evidenceSummary)
                })
            }
        }
        val q = parsedEvidenceQuality()
        val qualityObj = JSONObject().apply {
            put("overall_rating", q.overallRating)
            put("comparable_rubric_count", q.comparableRubricCount)
            put("rubric_or_difficulty_changes", q.rubricOrDifficultyChanges)
            put("participation_count", q.participationCount)
            put("verified_mastery_observations", q.verifiedMasteryObservations)
            put("insufficient_or_contradictory_notes", JSONArray(q.insufficientOrContradictoryNotes))
            put("teacher_observations_authorized", q.teacherObservationsAuthorized)
        }
        val prioritiesArr = JSONArray().apply {
            parsedPracticePriorities().forEach { p ->
                put(JSONObject().apply {
                    put("skill", p.skill)
                    put("reason", p.reason)
                    put("next_objective", p.nextObjective)
                    put("grounded_in", p.groundedIn)
                })
            }
        }
        val activitiesArr = JSONArray().apply {
            parsedRecommendedActivities().forEach { a ->
                put(JSONObject().apply {
                    put("title", a.title)
                    put("focus_skill", a.focusSkill)
                    put("language_mode", a.languageMode)
                    put("duration", a.duration)
                    put("activity_type", a.activityType)
                    put("parent_tip", a.parentTip)
                })
            }
        }
        return JSONObject().apply {
            put("overall_learning_summary", summaryObj)
            put("skill_trends", trendsArr)
            put("evidence_quality", qualityObj)
            put("strengths", JSONArray(strengths))
            put("practice_priorities", prioritiesArr)
            put("recommended_activities", activitiesArr)
        }.toString(2)
    }
}
