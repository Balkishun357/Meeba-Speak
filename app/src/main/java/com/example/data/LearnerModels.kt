package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import org.json.JSONArray
import org.json.JSONObject

object MeebaConstants {
    val AGE_BANDS = listOf("4-6", "7-9", "10-12", "13-15", "16-18")

    val PREFERRED_LANGUAGES = listOf(
        "Bilingual Hindi-English",
        "English",
        "Hindi"
    )

    val EVIDENCE_LANGUAGES = listOf(
        "Mixed / Code-Switched",
        "English",
        "Hindi"
    )

    val EVIDENCE_CONTEXTS = listOf(
        "Home",
        "Classroom",
        "Storytelling",
        "Small Group",
        "Presentation",
        "Everyday Conversation"
    )

    val SUGGESTED_INTERESTS = listOf(
        "Stories",
        "Science",
        "Cricket",
        "Art & Drawing",
        "Music",
        "Nature",
        "Space",
        "Coding",
        "Debate",
        "Cinema",
        "Cooking",
        "History"
    )
}

enum class EvidenceSourceType(val value: String, val label: String) {
    ACTIVITY_EVIDENCE("ACTIVITY_EVIDENCE", "Activity Evidence"),
    PARENT_OBSERVATION("PARENT_OBSERVATION", "Parent Observation");

    companion object {
        fun fromRaw(raw: String?): EvidenceSourceType =
            entries.firstOrNull { it.value == raw } ?: ACTIVITY_EVIDENCE
    }
}

@Keep
@IgnoreExtraProperties
data class LearnerProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val ageBand: String = "7-9",
    val grade: String = "",
    val preferredLanguage: String = "Bilingual Hindi-English",
    val bilingualBalanceNote: String = "",
    val interests: List<String> = emptyList(),
    val baselineSummary: String = "",
    val baselineContexts: String = "",
    val baselineListeningNote: String = "",
    val baselineComfortNote: String = "",
    val evidenceCount: Long = 0L,
    val reportCount: Long = 0L,
    val latestRecommendedLevel: String = "",
    val latestLearnerStage: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EvidenceEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val learnerId: String = "",
    val sourceType: String = EvidenceSourceType.ACTIVITY_EVIDENCE.value,
    val title: String = "",
    val context: String = "",
    val languageUsed: String = "Mixed / Code-Switched",
    val observedFact: String = "",
    val parentNote: String = "",
    val activityDateLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class DemonstratedSkill(
    val skill: String = "",
    val evidence: String = "",
    val context: String = "",
    val languageNoted: String = "",
    val verificationStatus: String = "OBSERVED"
)

data class PracticeTarget(
    val objective: String = "",
    val groundedIn: String = "",
    val bilingualActivity: String = "",
    val timeframe: String = ""
)

data class EvidenceGap(
    val area: String = "",
    val unknownDetail: String = "",
    val suggestedObservation: String = ""
)

data class NextAssessmentPlan(
    val focusAreas: List<String> = emptyList(),
    val suggestedActivity: String = "",
    val timeframe: String = "",
    val languageMode: String = ""
)

@Keep
@IgnoreExtraProperties
data class IntelligenceReport(
    @DocumentId val id: String = "",
    val userId: String = "",
    val learnerId: String = "",
    val learnerStage: String = "",
    val recommendedLevel: String = "",
    val recommendedLevelLabel: String = "",
    val recommendedLevelRationale: String = "",
    val ageBandUsed: String = "7-9",
    val evidenceCountUsed: Long = 0L,
    val previousReportId: String = "",
    val selfComparisonNote: String = "",
    val assumptionsAvoidedNote: String = "",
    val demonstratedSkills: List<Map<String, Any>> = emptyList(),
    val practiceTargets: List<Map<String, Any>> = emptyList(),
    val evidenceGaps: List<Map<String, Any>> = emptyList(),
    val nextAssessment: Map<String, Any> = emptyMap(),
    val guardrailPassed: Boolean = false,
    val guardrailChecks: List<String> = emptyList(),
    val modelUsed: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedSkills(): List<DemonstratedSkill> = demonstratedSkills.map { m ->
        DemonstratedSkill(
            skill = (m["skill"] as? String).orEmpty(),
            evidence = (m["evidence"] as? String).orEmpty(),
            context = (m["context"] as? String).orEmpty(),
            languageNoted = (m["languageNoted"] as? String).orEmpty(),
            verificationStatus = (m["verificationStatus"] as? String).orEmpty().ifBlank { "OBSERVED" }
        )
    }

    fun parsedPracticeTargets(): List<PracticeTarget> = practiceTargets.map { m ->
        PracticeTarget(
            objective = (m["objective"] as? String).orEmpty(),
            groundedIn = (m["groundedIn"] as? String).orEmpty(),
            bilingualActivity = (m["bilingualActivity"] as? String).orEmpty(),
            timeframe = (m["timeframe"] as? String).orEmpty()
        )
    }

    fun parsedEvidenceGaps(): List<EvidenceGap> = evidenceGaps.map { m ->
        EvidenceGap(
            area = (m["area"] as? String).orEmpty(),
            unknownDetail = (m["unknownDetail"] as? String).orEmpty(),
            suggestedObservation = (m["suggestedObservation"] as? String).orEmpty()
        )
    }

    fun parsedNextAssessment(): NextAssessmentPlan {
        val rawAreas = nextAssessment["focusAreas"] as? List<*>
        val areas = rawAreas?.mapNotNull { it as? String } ?: emptyList()
        return NextAssessmentPlan(
            focusAreas = areas,
            suggestedActivity = (nextAssessment["suggestedActivity"] as? String).orEmpty(),
            timeframe = (nextAssessment["timeframe"] as? String).orEmpty(),
            languageMode = (nextAssessment["languageMode"] as? String).orEmpty()
        )
    }

    /**
     * Produces the exact validated canonical JSON contract required by Meeba Speak:
     * learner_stage, demonstrated_skills, practice_targets, evidence_gaps,
     * recommended_level, next_assessment.
     */
    fun toCanonicalJsonString(): String {
        val skillsJson = JSONArray().apply {
            parsedSkills().forEach { s ->
                put(JSONObject().apply {
                    put("skill", s.skill)
                    put("evidence", s.evidence)
                    put("context", s.context)
                    put("language_noted", s.languageNoted)
                    put("verification_status", s.verificationStatus)
                })
            }
        }
        val targetsJson = JSONArray().apply {
            parsedPracticeTargets().forEach { t ->
                put(JSONObject().apply {
                    put("objective", t.objective)
                    put("grounded_in", t.groundedIn)
                    put("bilingual_activity", t.bilingualActivity)
                    put("timeframe", t.timeframe)
                })
            }
        }
        val gapsJson = JSONArray().apply {
            parsedEvidenceGaps().forEach { g ->
                put(JSONObject().apply {
                    put("area", g.area)
                    put("status", "unknown")
                    put("unknown_detail", g.unknownDetail)
                    put("suggested_observation", g.suggestedObservation)
                })
            }
        }
        val next = parsedNextAssessment()
        val nextJson = JSONObject().apply {
            put("focus_areas", JSONArray(next.focusAreas))
            put("suggested_activity", next.suggestedActivity)
            put("timeframe", next.timeframe)
            put("language_mode", next.languageMode)
        }
        return JSONObject().apply {
            put("learner_stage", learnerStage)
            put("demonstrated_skills", skillsJson)
            put("practice_targets", targetsJson)
            put("evidence_gaps", gapsJson)
            put("recommended_level", JSONObject().apply {
                put("code", recommendedLevel)
                put("label", recommendedLevelLabel)
                put("age_band", ageBandUsed)
                put("rationale", recommendedLevelRationale)
            })
            put("next_assessment", nextJson)
            put("self_comparison_note", selfComparisonNote)
            put("assumptions_avoided_note", assumptionsAvoidedNote)
            put("guardrail_verified", guardrailPassed)
        }.toString(2)
    }
}

data class CurriculumBand(
    val ageBand: String,
    val stageName: String,
    val levelPrefix: String,
    val levels: List<Pair<String, String>>,
    val coreFocus: List<String>,
    val bilingualGuidance: String,
    val sampleObservationPrompt: String
)

object MeebaCurriculum {
    val bands: List<CurriculumBand> = listOf(
        CurriculumBand(
            ageBand = "4-6",
            stageName = "Early Explorers",
            levelPrefix = "EE",
            levels = listOf(
                "EE-1" to "Shared Listening & Pointed Naming",
                "EE-2" to "Two-Step Story Sequencing",
                "EE-3" to "Playful Bilingual Retelling"
            ),
            coreFocus = listOf(
                "Responding to everyday words and picture cues",
                "Expressing wants and favorite objects in short phrases",
                "Turn-taking in songs, rhymes, and story time"
            ),
            bilingualGuidance = "Mixing Hindi and English nouns inside one sentence is a natural bilingual bridge. Celebrate meaning first before modeling either language.",
            sampleObservationPrompt = "Describe one moment when the child pointed, reacted, or named something during play or story time."
        ),
        CurriculumBand(
            ageBand = "7-9",
            stageName = "Story Builders",
            levelPrefix = "SB",
            levels = listOf(
                "SB-1" to "Clear Daily Events & Description",
                "SB-2" to "Sequenced Bilingual Storytelling",
                "SB-3" to "Cause-and-Effect Explanation"
            ),
            coreFocus = listOf(
                "Organizing beginning, middle, and end in stories",
                "Explaining favorite games, crafts, or science ideas",
                "Asking follow-up questions with curiosity"
            ),
            bilingualGuidance = "Encourage parallel connectors (because / kyunki, then / phir) so reasoning carries smoothly across Hindi and English.",
            sampleObservationPrompt = "Note an actual phrase or sequence the child used when describing their day or a favorite topic."
        ),
        CurriculumBand(
            ageBand = "10-12",
            stageName = "Clear Voices",
            levelPrefix = "CV",
            levels = listOf(
                "CV-1" to "Structured Topic Explanation",
                "CV-2" to "Active Peer Dialogue & Summary",
                "CV-3" to "Evidence-Based Mini-Presentation"
            ),
            coreFocus = listOf(
                "Summarizing reading or videos in own words",
                "Supporting an opinion with one concrete example",
                "Listening actively and building on another speaker's point"
            ),
            bilingualGuidance = "Allow learners to rehearse complex ideas in their strongest home language first, then bridge key vocabulary into English or formal Hindi.",
            sampleObservationPrompt = "Record one example the child gave to support an idea in class or during family conversation."
        ),
        CurriculumBand(
            ageBand = "13-15",
            stageName = "Structured Thinkers",
            levelPrefix = "ST",
            levels = listOf(
                "ST-1" to "Claim-Reason-Example Expression",
                "ST-2" to "Perspective-Taking & Counterpoint",
                "ST-3" to "Audience-Aware Bilingual Delivery"
            ),
            coreFocus = listOf(
                "Structuring multi-part arguments calmly and clearly",
                "Distinguishing facts from personal assumptions",
                "Adapting tone between casual peers and formal presentations"
            ),
            bilingualGuidance = "Highlight code-switching as intentional rhetorical flexibility while coaching crisp transitions for academic presentations.",
            sampleObservationPrompt = "Log how the learner framed a point, responded to a question, or revised an explanation after listening."
        ),
        CurriculumBand(
            ageBand = "16-18",
            stageName = "Confident Communicators",
            levelPrefix = "CC",
            levels = listOf(
                "CC-1" to "Analytical Synthesis & Clarity",
                "CC-2" to "Persuasive & Empathetic Inquiry",
                "CC-3" to "Interview, Seminar & Civic Voice"
            ),
            coreFocus = listOf(
                "Synthesizing complex readings into concise briefings",
                "Leading respectful discussions across differing views",
                "Preparing clear narratives for interviews and projects"
            ),
            bilingualGuidance = "Honor bilingual fluency as a professional and civic strength—especially when translating nuance between communities and audiences.",
            sampleObservationPrompt = "Capture specific phrasing, structure, or reflective listening observed in a seminar, interview prep, or conversation."
        )
    )

    fun bandFor(ageBand: String): CurriculumBand =
        bands.firstOrNull { it.ageBand == ageBand } ?: bands[1]
}
