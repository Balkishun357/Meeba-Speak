package com.example.data

import org.json.JSONObject

data class ValidatedDailyMissionPayload(
    val title: String,
    val instructions: String,
    val objective: String,
    val guidingQuestions: List<String>,
    val duration: String,
    val language: String,
    val practiceTarget: String,
    val rubricId: String,
    val approvedActivityId: String,
    val optionalParentActivity: String,
    val completionCriteria: String,
    val safetyPassed: Boolean,
    val safetyChecks: List<String>,
    val flaggedIssues: List<String> = emptyList()
)

object DailyMissionValidator {

    private val REQUIRED_KEYS = listOf(
        "title",
        "instructions",
        "objective",
        "guiding_questions",
        "duration",
        "language",
        "practice_target",
        "rubric_id",
        "optional_parent_activity",
        "completion_criteria"
    )

    private val PROHIBITED_UNSAFE_TERMS = listOf(
        "violence", "violent", "kill", "weapon", "gun", "blood", "murder",
        "sexual", "sex", "erotic", "nude", "adult theme", "alcohol", "drugs",
        "suicide", "self-harm", "horror", "terror"
    )

    private val PROHIBITED_MEMORISATION_TERMS = listOf(
        "memorise", "memorize", "memorisation", "memorization",
        "learn by heart", "rote learning", "recite word for word", "word-for-word"
    )

    private val PROHIBITED_SHAMING_TERMS = listOf(
        "shame", "ashamed", "embarrass", "embarrassing", "bad job", "failure",
        "stupid", "dumb", "lazy", "weak child", "poor speaker", "wrong kid",
        "punish", "scold", "laugh at"
    )

    private val PROHIBITED_DIAGNOSTIC_TERMS = listOf(
        "autism", "adhd", "dyslexia", "speech disorder", "language disorder",
        "clinical diagnosis", "diagnose", "developmental delay", "stuttering disorder"
    )

    private val DURATION_MINUTES_REGEX = Regex("(\\d{1,3})\\s*(?:min|mins|minute|minutes)", RegexOption.IGNORE_CASE)
    private val ANY_NUMBER_REGEX = Regex("(\\d{1,3})")

    fun parseAndValidate(
        rawJson: String,
        request: DailyMissionRequest
    ): Result<ValidatedDailyMissionPayload> {
        return try {
            val json = JSONObject(rawJson)

            for (key in REQUIRED_KEYS) {
                if (!json.has(key) || json.isNull(key)) {
                    return Result.failure(
                        IllegalStateException("Mission JSON missing required key: $key")
                    )
                }
            }

            val title = json.getString("title").trim()
            val instructions = json.getString("instructions").trim()
            val objective = json.getString("objective").trim()
            val duration = json.getString("duration").trim()
            val language = json.getString("language").trim()
            val practiceTarget = json.getString("practice_target").trim()
            val rubricId = json.getString("rubric_id").trim().uppercase()
            val optionalParentActivity = json.getString("optional_parent_activity").trim()
            val completionCriteria = json.getString("completion_criteria").trim()

            if (title.isBlank() || instructions.isBlank() || objective.isBlank() ||
                practiceTarget.isBlank() || rubricId.isBlank() || completionCriteria.isBlank()
            ) {
                return Result.failure(
                    IllegalStateException("Mission JSON contains empty required text fields.")
                )
            }

            val rawQuestions = json.getJSONArray("guiding_questions")
            val guidingQuestions = (0 until rawQuestions.length()).mapNotNull { i ->
                rawQuestions.optString(i, "").trim().takeIf { it.isNotEmpty() }
            }.take(6)

            val ageBand = request.ageBand
            val approvedActivity = ApprovedCurriculumCatalog.findByRubricId(rubricId)
            val rubricApproved = approvedActivity != null &&
                ApprovedCurriculumCatalog.isRubricValidForAgeBand(rubricId, ageBand)

            val durationMinutes = parseMaxMinutes(duration)
            val screenTimeSafe = durationMinutes in 1..20

            val questionsCountValid = guidingQuestions.size in 3..5

            val allProse = buildString {
                append(title).append(' ')
                append(instructions).append(' ')
                append(objective).append(' ')
                guidingQuestions.forEach { append(it).append(' ') }
                append(practiceTarget).append(' ')
                append(optionalParentActivity).append(' ')
                append(completionCriteria)
            }.lowercase()

            val unsafeHits = PROHIBITED_UNSAFE_TERMS.filter { containsFlaggedTerm(allProse, it) }
            val memoHits = PROHIBITED_MEMORISATION_TERMS.filter { containsFlaggedTerm(allProse, it) }
            val shameHits = PROHIBITED_SHAMING_TERMS.filter { containsFlaggedTerm(allProse, it) }
            val diagHits = PROHIBITED_DIAGNOSTIC_TERMS.filter { containsFlaggedTerm(allProse, it) }

            val issues = mutableListOf<String>()
            if (!rubricApproved) issues.add("Rubric $rubricId is not approved for ages $ageBand")
            if (!questionsCountValid) issues.add("Guiding questions count (${guidingQuestions.size}) outside 3–5")
            if (!screenTimeSafe) issues.add("Duration '$duration' exceeds low screen-time limit (20 min)")
            unsafeHits.forEach { issues.add("Unsafe theme: $it") }
            memoHits.forEach { issues.add("Memorisation cue: $it") }
            shameHits.forEach { issues.add("Shaming phrasing: $it") }
            diagHits.forEach { issues.add("Diagnostic term: $it") }

            val checks = mutableListOf<String>()
            checks.add("Schema verified")
            if (rubricApproved) checks.add("Approved rubric $rubricId")
            if (questionsCountValid) checks.add("${guidingQuestions.size} guiding questions")
            if (screenTimeSafe) checks.add("Low screen time")
            if (unsafeHits.isEmpty()) checks.add("Child-safe theme")
            if (memoHits.isEmpty()) checks.add("No memorisation")
            if (shameHits.isEmpty() && diagHits.isEmpty()) checks.add("Supportive tone")

            Result.success(
                ValidatedDailyMissionPayload(
                    title = title,
                    instructions = instructions,
                    objective = objective,
                    guidingQuestions = guidingQuestions,
                    duration = duration.ifBlank { "8–10 minutes" },
                    language = language.ifBlank { request.preferredLanguage },
                    practiceTarget = practiceTarget,
                    rubricId = rubricId,
                    approvedActivityId = approvedActivity?.id.orEmpty(),
                    optionalParentActivity = optionalParentActivity,
                    completionCriteria = completionCriteria,
                    safetyPassed = issues.isEmpty(),
                    safetyChecks = checks,
                    flaggedIssues = issues
                )
            )
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    "Failed to validate mission JSON: ${e.localizedMessage ?: "malformed JSON"}",
                    e
                )
            )
        }
    }

    private fun parseMaxMinutes(durationText: String): Int {
        val matches = DURATION_MINUTES_REGEX.findAll(durationText).mapNotNull {
            it.groupValues[1].toIntOrNull()
        }.toList()
        if (matches.isNotEmpty()) return matches.max()
        val fallback = ANY_NUMBER_REGEX.findAll(durationText).mapNotNull {
            it.groupValues[1].toIntOrNull()
        }.toList()
        return fallback.maxOrNull() ?: 10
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
                prefix.contains("zero ")
            !isNegated
        }
    }
}
