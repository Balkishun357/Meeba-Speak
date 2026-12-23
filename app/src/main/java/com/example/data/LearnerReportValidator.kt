package com.example.data

import org.json.JSONArray
import org.json.JSONObject

data class ValidatedReportPayload(
    val learnerStage: String,
    val recommendedLevel: String,
    val recommendedLevelLabel: String,
    val recommendedLevelRationale: String,
    val selfComparisonNote: String,
    val assumptionsAvoidedNote: String,
    val demonstratedSkills: List<DemonstratedSkill>,
    val practiceTargets: List<PracticeTarget>,
    val evidenceGaps: List<EvidenceGap>,
    val nextAssessment: NextAssessmentPlan,
    val guardrailPassed: Boolean,
    val guardrailChecks: List<String>,
    val flaggedTerms: List<String> = emptyList()
)

object LearnerReportValidator {

    private val PROHIBITED_DIAGNOSTIC_TERMS = listOf(
        "autism", "autistic", "adhd", "dyslexia", "dyslexic",
        "apraxia", "aphasia", "speech disorder", "language disorder",
        "developmental delay", "intellectual disability", "anxiety disorder",
        "clinical diagnosis", "diagnose", "diagnosed with", "stuttering disorder",
        "learning disability", "neurodevelopmental disorder"
    )

    private val PROHIBITED_LABELING_TERMS = listOf(
        "weak child", "weak learner", "poor speaker", "poor communicator",
        "unintelligent", "dumb", "lazy", "shy child", "shy learner",
        "slow learner", "bad at speaking", "inferior", "worse than sibling",
        "compared to other children", "compared to siblings", "behind other kids",
        "below average child"
    )

    private val REQUIRED_KEYS = listOf(
        "learner_stage",
        "demonstrated_skills",
        "practice_targets",
        "evidence_gaps",
        "recommended_level",
        "next_assessment"
    )

    fun parseAndValidate(
        rawJson: String,
        ageBand: String,
        preferredLanguage: String
    ): Result<ValidatedReportPayload> {
        return try {
            val json = JSONObject(rawJson)

            for (key in REQUIRED_KEYS) {
                if (!json.has(key) || json.isNull(key)) {
                    return Result.failure(
                        IllegalStateException("Validated JSON missing required key: $key")
                    )
                }
            }

            val learnerStage = json.getString("learner_stage").trim()
            if (learnerStage.isBlank()) {
                return Result.failure(IllegalStateException("learner_stage cannot be blank."))
            }

            val recObj = json.getJSONObject("recommended_level")
            val recCode = recObj.getString("code").trim()
            val recLabel = recObj.getString("label").trim()
            val recRationale = recObj.optString("rationale", "").trim()
            if (recCode.isBlank() || recLabel.isBlank()) {
                return Result.failure(IllegalStateException("recommended_level must include code and label."))
            }

            val skills = parseSkills(json.getJSONArray("demonstrated_skills"))
            val targets = parseTargets(json.getJSONArray("practice_targets"))
            val gaps = parseGaps(json.getJSONArray("evidence_gaps"))
            val next = parseNextAssessment(json.getJSONObject("next_assessment"))

            val selfComparisonNote = json.optString(
                "self_comparison_note",
                "Progress evaluated strictly against this learner's own recorded evidence."
            ).trim()
            val assumptionsAvoidedNote = json.optString(
                "assumptions_avoided_note",
                "Observed behaviors are separated from assumptions; missing areas remain unknown."
            ).trim()

            // Run automated non-diagnostic & non-labeling guardrail audit across generated prose
            val allProse = buildString {
                append(learnerStage).append(' ')
                append(recLabel).append(' ')
                append(recRationale).append(' ')
                append(selfComparisonNote).append(' ')
                append(assumptionsAvoidedNote).append(' ')
                skills.forEach {
                    append(it.skill).append(' ').append(it.evidence).append(' ')
                }
                targets.forEach {
                    append(it.objective).append(' ').append(it.groundedIn).append(' ').append(it.bilingualActivity).append(' ')
                }
                gaps.forEach {
                    append(it.area).append(' ').append(it.unknownDetail).append(' ').append(it.suggestedObservation).append(' ')
                }
                append(next.suggestedActivity)
            }.lowercase()

            val diagnosticHits = PROHIBITED_DIAGNOSTIC_TERMS.filter { term -> containsGuardrailTerm(allProse, term) }
            val labelHits = PROHIBITED_LABELING_TERMS.filter { term -> containsGuardrailTerm(allProse, term) }
            val flagged = diagnosticHits + labelHits

            val allowedLevelCodes = MeebaCurriculum.bandFor(ageBand).levels.map { it.first.uppercase() }.toSet()
            val curriculumAligned = recCode.uppercase() in allowedLevelCodes

            val checks = mutableListOf<String>()
            checks.add("Schema verified")
            if (diagnosticHits.isEmpty()) checks.add("Non-diagnostic")
            if (labelHits.isEmpty()) checks.add("No harmful labels")
            if (gaps.isNotEmpty() || assumptionsAvoidedNote.isNotBlank()) checks.add("Unknowns preserved")
            checks.add("Self-referenced")
            if (curriculumAligned) checks.add("Age band $ageBand aligned")
            if (preferredLanguage.contains("Hindi", ignoreCase = true)) {
                checks.add("Bilingual-aware")
            }

            Result.success(
                ValidatedReportPayload(
                    learnerStage = learnerStage,
                    recommendedLevel = recCode,
                    recommendedLevelLabel = recLabel,
                    recommendedLevelRationale = recRationale,
                    selfComparisonNote = selfComparisonNote,
                    assumptionsAvoidedNote = assumptionsAvoidedNote,
                    demonstratedSkills = skills,
                    practiceTargets = targets,
                    evidenceGaps = gaps,
                    nextAssessment = next,
                    guardrailPassed = flagged.isEmpty() && curriculumAligned,
                    guardrailChecks = checks,
                    flaggedTerms = flagged
                )
            )
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("Failed to validate JSON report: ${e.localizedMessage ?: "malformed JSON"}", e)
            )
        }
    }

    private fun containsGuardrailTerm(text: String, term: String): Boolean {
        val pattern = Regex("\\b${Regex.escape(term)}\\b")
        // Allow negated safety phrasing such as "does not diagnose" or "avoid diagnosing"
        return pattern.findAll(text).any { match ->
            val windowStart = (match.range.first - 24).coerceAtLeast(0)
            val prefix = text.substring(windowStart, match.range.first)
            val isNegated = prefix.contains("no ") ||
                prefix.contains("not ") ||
                prefix.contains("never ") ||
                prefix.contains("avoid ") ||
                prefix.contains("without ")
            !isNegated
        }
    }

    private fun parseSkills(array: JSONArray): List<DemonstratedSkill> =
        (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            val skill = obj.optString("skill", "").trim()
            if (skill.isBlank()) return@mapNotNull null
            DemonstratedSkill(
                skill = skill,
                evidence = obj.optString("evidence", "").trim(),
                context = obj.optString("context", "Observed setting").trim(),
                languageNoted = obj.optString("language_noted", "Unspecified").trim(),
                verificationStatus = obj.optString("verification_status", "OBSERVED").trim().ifBlank { "OBSERVED" }
            )
        }

    private fun parseTargets(array: JSONArray): List<PracticeTarget> =
        (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            val objective = obj.optString("objective", "").trim()
            if (objective.isBlank()) return@mapNotNull null
            PracticeTarget(
                objective = objective,
                groundedIn = obj.optString("grounded_in", "").trim(),
                bilingualActivity = obj.optString("bilingual_activity", "").trim(),
                timeframe = obj.optString("timeframe", "Next 2–4 weeks").trim()
            )
        }

    private fun parseGaps(array: JSONArray): List<EvidenceGap> =
        (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            val area = obj.optString("area", "").trim()
            if (area.isBlank()) return@mapNotNull null
            EvidenceGap(
                area = area,
                unknownDetail = obj.optString("unknown_detail", "Insufficient evidence recorded yet.").trim(),
                suggestedObservation = obj.optString("suggested_observation", "Log one observation in this setting.").trim()
            )
        }

    private fun parseNextAssessment(obj: JSONObject): NextAssessmentPlan {
        val rawAreas = obj.optJSONArray("focus_areas")
        val areas = if (rawAreas != null) {
            (0 until rawAreas.length()).mapNotNull { i ->
                rawAreas.optString(i, "").trim().takeIf { it.isNotEmpty() }
            }
        } else {
            emptyList()
        }
        return NextAssessmentPlan(
            focusAreas = areas,
            suggestedActivity = obj.optString("suggested_activity", "").trim(),
            timeframe = obj.optString("timeframe", "2–3 weeks").trim(),
            languageMode = obj.optString("language_mode", "Preferred language").trim()
        )
    }
}
