package com.example.data

import org.json.JSONArray
import org.json.JSONObject

data class ValidatedProgressReportPayload(
    val overallSummary: ProgressOverallSummary,
    val skillTrends: List<SkillTrendItem>,
    val evidenceQuality: ProgressEvidenceQuality,
    val strengths: List<String>,
    val practicePriorities: List<ProgressPracticePriority>,
    val recommendedActivities: List<ProgressRecommendedActivity>,
    val guardrailPassed: Boolean,
    val guardrailChecks: List<String>,
    val flaggedIssues: List<String> = emptyList()
)

object ProgressReportValidator {

    private val REQUIRED_KEYS = listOf(
        "overall_learning_summary",
        "skill_trends",
        "evidence_quality",
        "strengths",
        "practice_priorities",
        "recommended_activities"
    )

    private val PROHIBITED_DIAGNOSTIC_TERMS = listOf(
        "autism", "autistic", "adhd", "dyslexia", "apraxia", "aphasia",
        "speech disorder", "language disorder", "developmental delay",
        "learning disability", "clinical diagnosis", "diagnose",
        "diagnosed with", "needs therapy", "speech therapy required", "anxiety disorder"
    )

    private val PROHIBITED_PREDICTION_OR_LABEL_TERMS = listOf(
        "future success", "guaranteed to succeed", "will succeed", "will fail",
        "high iq", "low iq", "gifted", "genius", "unintelligent", "dumb",
        "slow learner", "weak child", "poor speaker", "shy child",
        "compared to peers", "ahead of peers", "behind peers",
        "other children", "siblings", "above average", "below average"
    )

    fun parseAndValidate(
        rawJson: String,
        input: ProgressHistoryInput
    ): Result<ValidatedProgressReportPayload> {
        return try {
            val json = JSONObject(rawJson)

            for (key in REQUIRED_KEYS) {
                if (!json.has(key) || json.isNull(key)) {
                    return Result.failure(
                        IllegalStateException("Progress report JSON missing required key: $key")
                    )
                }
            }

            val summaryObj = json.getJSONObject("overall_learning_summary")
            val summary = ProgressOverallSummary(
                summaryText = summaryObj.optString("summary_text", "").trim(),
                baselineComparison = summaryObj.optString("baseline_comparison", "").trim(),
                participationVsMastery = summaryObj.optString("participation_vs_mastery", "").trim(),
                parentReportPlainLanguage = summaryObj.optString("parent_report_plain_language", "").trim()
            )
            if (summary.summaryText.isBlank() || summary.parentReportPlainLanguage.isBlank()) {
                return Result.failure(
                    IllegalStateException("Overall learning summary or parent report text is blank.")
                )
            }

            val trends = parseSkillTrends(json.getJSONArray("skill_trends"))
            val qObj = json.getJSONObject("evidence_quality")
            val rawNotes = qObj.optJSONArray("insufficient_or_contradictory_notes")
            val qualityNotes = if (rawNotes != null) {
                (0 until rawNotes.length()).mapNotNull { i ->
                    rawNotes.optString(i, "").trim().takeIf { it.isNotEmpty() }
                }.take(10)
            } else emptyList()

            val rawRating = qObj.optString("overall_rating", "LIMITED").trim().uppercase()
            val quality = ProgressEvidenceQuality(
                overallRating = if (rawRating in ProgressConstants.EVIDENCE_QUALITY_RATINGS) rawRating else "LIMITED",
                comparableRubricCount = input.distinctRubricIds.size,
                rubricOrDifficultyChanges = qObj.optString("rubric_or_difficulty_changes", "").trim(),
                participationCount = input.totalParticipationCount,
                verifiedMasteryObservations = input.verifiedEvaluations.size + input.activityEvidence.size,
                insufficientOrContradictoryNotes = qualityNotes,
                teacherObservationsAuthorized = input.teacherObservationsAuthorized && input.teacherObservationsText.isNotBlank()
            )

            val strengthsArr = json.getJSONArray("strengths")
            val strengths = (0 until strengthsArr.length()).mapNotNull { i ->
                strengthsArr.optString(i, "").trim().takeIf { it.isNotEmpty() }
            }.take(10)

            val priorities = parsePriorities(json.getJSONArray("practice_priorities"))
            val activities = parseActivities(json.getJSONArray("recommended_activities"))

            val allProse = buildString {
                append(summary.summaryText).append(' ')
                append(summary.baselineComparison).append(' ')
                append(summary.participationVsMastery).append(' ')
                append(summary.parentReportPlainLanguage).append(' ')
                trends.forEach {
                    append(it.skill).append(' ')
                    append(it.rubricOrDifficultyNote).append(' ')
                    append(it.evidenceSummary).append(' ')
                }
                append(quality.rubricOrDifficultyChanges).append(' ')
                quality.insufficientOrContradictoryNotes.forEach { append(it).append(' ') }
                strengths.forEach { append(it).append(' ') }
                priorities.forEach {
                    append(it.skill).append(' ')
                    append(it.reason).append(' ')
                    append(it.nextObjective).append(' ')
                }
                activities.forEach {
                    append(it.title).append(' ')
                    append(it.parentTip).append(' ')
                }
            }.lowercase()

            val diagHits = PROHIBITED_DIAGNOSTIC_TERMS.filter { containsFlaggedTerm(allProse, it) }
            val labelHits = PROHIBITED_PREDICTION_OR_LABEL_TERMS.filter { containsFlaggedTerm(allProse, it) }

            // Guardrail: Do NOT claim improvement without comparable evidence
            val unwarrantedImprovementClaim = !input.hasComparableEvidence &&
                trends.any { it.trendStatus == "IMPROVING" }

            // Guardrail: If rubrics/difficulties varied, report must note the change
            val missedRubricChange = input.hasRubricOrDifficultyChange &&
                quality.rubricOrDifficultyChanges.isBlank() &&
                trends.all { it.rubricOrDifficultyNote.isBlank() }

            val issues = mutableListOf<String>()
            diagHits.forEach { issues.add("Medical/psychological term: $it") }
            labelHits.forEach { issues.add("Prediction/peer-comparison/label term: $it") }
            if (unwarrantedImprovementClaim) {
                issues.add("Improvement claimed without comparable evidence")
            }
            if (missedRubricChange) {
                issues.add("Rubric or difficulty change across history was not noted")
            }

            // Sanitize unwarranted IMPROVING claims to INSUFFICIENT_EVIDENCE for parent safety
            val safeTrends = if (unwarrantedImprovementClaim) {
                trends.map { t ->
                    if (t.trendStatus == "IMPROVING") {
                        t.copy(
                            trendStatus = "INSUFFICIENT_EVIDENCE",
                            comparableEvidence = false,
                            rubricOrDifficultyNote = t.rubricOrDifficultyNote.ifBlank {
                                "Marked insufficient because comparable rubric-matched assessments over time are not yet available."
                            }
                        )
                    } else t
                }
            } else trends

            val checks = mutableListOf<String>()
            checks.add("Schema verified")
            if (diagHits.isEmpty()) checks.add("Non-medical")
            if (labelHits.isEmpty()) checks.add("Self-referenced baseline")
            if (!unwarrantedImprovementClaim) checks.add("Comparable evidence rule")
            if (!missedRubricChange) checks.add("Rubric/difficulty aware")
            checks.add("Participation ≠ mastery")
            checks.add(
                if (quality.teacherObservationsAuthorized) "Teacher input authorized"
                else "Teacher input excluded"
            )

            Result.success(
                ValidatedProgressReportPayload(
                    overallSummary = summary,
                    skillTrends = safeTrends,
                    evidenceQuality = quality,
                    strengths = strengths,
                    practicePriorities = priorities,
                    recommendedActivities = activities,
                    guardrailPassed = issues.isEmpty(),
                    guardrailChecks = checks,
                    flaggedIssues = issues
                )
            )
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    "Failed to validate progress report JSON: ${e.localizedMessage ?: "malformed JSON"}",
                    e
                )
            )
        }
    }

    private fun parseSkillTrends(array: JSONArray): List<SkillTrendItem> =
        (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            val skill = obj.optString("skill", "").trim()
            if (skill.isBlank()) return@mapNotNull null
            val rawStatus = obj.optString("trend_status", "INSUFFICIENT_EVIDENCE").trim().uppercase()
            val normalizedStatus = if (rawStatus in ProgressConstants.TREND_STATUSES) rawStatus else "INSUFFICIENT_EVIDENCE"
            SkillTrendItem(
                skill = skill,
                trendStatus = normalizedStatus,
                comparableEvidence = obj.optBoolean("comparable_evidence", false),
                rubricOrDifficultyNote = obj.optString("rubric_or_difficulty_note", "").trim(),
                evidenceSummary = obj.optString("evidence_summary", "").trim()
            )
        }.take(12)

    private fun parsePriorities(array: JSONArray): List<ProgressPracticePriority> =
        (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            val skill = obj.optString("skill", "").trim()
            val objText = obj.optString("next_objective", "").trim()
            if (skill.isBlank() && objText.isBlank()) return@mapNotNull null
            ProgressPracticePriority(
                skill = skill.ifBlank { "Communication" },
                reason = obj.optString("reason", "").trim(),
                nextObjective = objText,
                groundedIn = obj.optString("grounded_in", "").trim()
            )
        }.take(8)

    private fun parseActivities(array: JSONArray): List<ProgressRecommendedActivity> =
        (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            val title = obj.optString("title", "").trim()
            if (title.isBlank()) return@mapNotNull null
            ProgressRecommendedActivity(
                title = title,
                focusSkill = obj.optString("focus_skill", "").trim(),
                languageMode = obj.optString("language_mode", "Bilingual Hindi-English").trim(),
                duration = obj.optString("duration", "10 minutes").trim(),
                activityType = obj.optString("activity_type", "Offline speaking practice").trim(),
                parentTip = obj.optString("parent_tip", "").trim()
            )
        }.take(8)

    private fun containsFlaggedTerm(text: String, term: String): Boolean {
        val pattern = Regex("\\b${Regex.escape(term)}\\b")
        return pattern.findAll(text).any { match ->
            val windowStart = (match.range.first - 30).coerceAtLeast(0)
            val prefix = text.substring(windowStart, match.range.first)
            val isNegated = prefix.contains("no ") ||
                prefix.contains("not ") ||
                prefix.contains("never ") ||
                prefix.contains("avoid ") ||
                prefix.contains("without ") ||
                prefix.contains("do not ") ||
                prefix.contains("does not ") ||
                prefix.contains("don't ")
            !isNegated
        }
    }
}
