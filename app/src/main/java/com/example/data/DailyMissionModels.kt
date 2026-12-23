package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import org.json.JSONArray
import org.json.JSONObject

object MeebaMissionConstants {
    val LEARNING_ACADEMIES = listOf(
        "Storytelling Academy",
        "Everyday Voice Lab",
        "Curious Questions Studio",
        "Bilingual Bridge Academy",
        "Debate & Dialogue Forum"
    )

    val DIFFICULTIES = listOf(
        "Gentle",
        "Balanced",
        "Stretch"
    )

    val TARGET_SKILLS = listOf(
        "Story Sequencing",
        "Active Listening",
        "Clear Explanation",
        "Cause & Effect",
        "Asking Questions",
        "Opinion with Example",
        "Bilingual Bridging",
        "Audience Awareness"
    )

    fun ageBandForAge(age: Int): String = when {
        age <= 6 -> "4-6"
        age <= 9 -> "7-9"
        age <= 12 -> "10-12"
        age <= 15 -> "13-15"
        else -> "16-18"
    }

    fun defaultAgeForBand(ageBand: String): Int = when (ageBand) {
        "4-6" -> 5
        "7-9" -> 8
        "10-12" -> 11
        "13-15" -> 14
        "16-18" -> 17
        else -> 8
    }
}

data class ApprovedActivity(
    val id: String,
    val rubricId: String,
    val ageBand: String,
    val levelCode: String,
    val title: String,
    val academyFit: List<String>,
    val targetSkill: String,
    val maxDurationMinutes: Int,
    val safeTopicScope: String,
    val screenFreeStyle: String
)

object ApprovedCurriculumCatalog {
    val activities: List<ApprovedActivity> = listOf(
        // Ages 4–6 (Early Explorers)
        ApprovedActivity(
            id = "ACT-EE-01",
            rubricId = "RUB-EE-01",
            ageBand = "4-6",
            levelCode = "EE-1",
            title = "Find & Name Treasure Walk",
            academyFit = listOf("Everyday Voice Lab", "Bilingual Bridge Academy"),
            targetSkill = "Clear Explanation",
            maxDurationMinutes = 6,
            safeTopicScope = "Everyday household objects, colors, toys, nature items",
            screenFreeStyle = "Move around the room, pick 2 favorite objects, then talk away from the screen"
        ),
        ApprovedActivity(
            id = "ACT-EE-02",
            rubricId = "RUB-EE-02",
            ageBand = "4-6",
            levelCode = "EE-2",
            title = "First–Then Picture Story",
            academyFit = listOf("Storytelling Academy", "Curious Questions Studio"),
            targetSkill = "Story Sequencing",
            maxDurationMinutes = 7,
            safeTopicScope = "Playful animals, family routines, snacks, park adventures",
            screenFreeStyle = "Draw 2 quick doodles on paper and tell the story out loud"
        ),
        ApprovedActivity(
            id = "ACT-EE-03",
            rubricId = "RUB-EE-03",
            ageBand = "4-6",
            levelCode = "EE-3",
            title = "Echo & Add Bilingual Rhyme",
            academyFit = listOf("Bilingual Bridge Academy", "Everyday Voice Lab"),
            targetSkill = "Bilingual Bridging",
            maxDurationMinutes = 8,
            safeTopicScope = "Friendly greetings, weather, songs, favorite foods",
            screenFreeStyle = "Playful call-and-response speaking game with no reading or memorising"
        ),

        // Ages 7–9 (Story Builders)
        ApprovedActivity(
            id = "ACT-SB-01",
            rubricId = "RUB-SB-01",
            ageBand = "7-9",
            levelCode = "SB-1",
            title = "Three-Step Day Reporter",
            academyFit = listOf("Everyday Voice Lab", "Storytelling Academy"),
            targetSkill = "Clear Explanation",
            maxDurationMinutes = 8,
            safeTopicScope = "School day highlights, games, hobbies, family moments",
            screenFreeStyle = "Speak aloud using beginning, middle, and end while looking at a listener"
        ),
        ApprovedActivity(
            id = "ACT-SB-02",
            rubricId = "RUB-SB-02",
            ageBand = "7-9",
            levelCode = "SB-2",
            title = "Two-Language Mini-Storyteller",
            academyFit = listOf("Storytelling Academy", "Bilingual Bridge Academy"),
            targetSkill = "Story Sequencing",
            maxDurationMinutes = 10,
            safeTopicScope = "Imaginary journeys, cricket, drawing, nature, friendly helpers",
            screenFreeStyle = "Use paper sticky notes or sketches as gentle reminders — zero memorisation"
        ),
        ApprovedActivity(
            id = "ACT-SB-03",
            rubricId = "RUB-SB-03",
            ageBand = "7-9",
            levelCode = "SB-3",
            title = "Because / Kyunki Wonder Lab",
            academyFit = listOf("Curious Questions Studio", "Bilingual Bridge Academy"),
            targetSkill = "Cause & Effect",
            maxDurationMinutes = 10,
            safeTopicScope = "Simple science curiosity, weather, cooking, plants, space",
            screenFreeStyle = "Observe one real object nearby and explain why it works"
        ),

        // Ages 10–12 (Clear Voices)
        ApprovedActivity(
            id = "ACT-CV-01",
            rubricId = "RUB-CV-01",
            ageBand = "10-12",
            levelCode = "CV-1",
            title = "60-Second Topic Guide",
            academyFit = listOf("Everyday Voice Lab", "Curious Questions Studio"),
            targetSkill = "Clear Explanation",
            maxDurationMinutes = 10,
            safeTopicScope = "Hobbies, books, science facts, sports, art projects",
            screenFreeStyle = "Jot 3 keywords on paper and share a relaxed 1-minute guide"
        ),
        ApprovedActivity(
            id = "ACT-CV-02",
            rubricId = "RUB-CV-02",
            ageBand = "10-12",
            levelCode = "CV-2",
            title = "Curious Interviewer Turn-Taking",
            academyFit = listOf("Curious Questions Studio", "Debate & Dialogue Forum"),
            targetSkill = "Asking Questions",
            maxDurationMinutes = 12,
            safeTopicScope = "Everyday skills, favorite recipes, family stories, school clubs",
            screenFreeStyle = "Real conversation practice with a family member or peer"
        ),
        ApprovedActivity(
            id = "ACT-CV-03",
            rubricId = "RUB-CV-03",
            ageBand = "10-12",
            levelCode = "CV-3",
            title = "One-Point, One-Example Pitch",
            academyFit = listOf("Debate & Dialogue Forum", "Storytelling Academy"),
            targetSkill = "Opinion with Example",
            maxDurationMinutes = 12,
            safeTopicScope = "School life, community spaces, eco-friendly habits, books",
            screenFreeStyle = "Plan on paper and present to one listener in preferred language"
        ),

        // Ages 13–15 (Structured Thinkers)
        ApprovedActivity(
            id = "ACT-ST-01",
            rubricId = "RUB-ST-01",
            ageBand = "13-15",
            levelCode = "ST-1",
            title = "Claim–Reason–Example Briefing",
            academyFit = listOf("Debate & Dialogue Forum", "Everyday Voice Lab"),
            targetSkill = "Opinion with Example",
            maxDurationMinutes = 12,
            safeTopicScope = "Technology balance, study habits, sports, environment, arts",
            screenFreeStyle = "Outline 3 bullet cues on paper and speak freely without a script"
        ),
        ApprovedActivity(
            id = "ACT-ST-02",
            rubricId = "RUB-ST-02",
            ageBand = "13-15",
            levelCode = "ST-2",
            title = "Two-Viewpoint Listening Lab",
            academyFit = listOf("Debate & Dialogue Forum", "Curious Questions Studio"),
            targetSkill = "Active Listening",
            maxDurationMinutes = 14,
            safeTopicScope = "Community choices, learning styles, teamwork, innovation",
            screenFreeStyle = "Reflect on two respectful viewpoints aloud with a listener"
        ),
        ApprovedActivity(
            id = "ACT-ST-03",
            rubricId = "RUB-ST-03",
            ageBand = "13-15",
            levelCode = "ST-3",
            title = "Switch-Tone Audience Challenge",
            academyFit = listOf("Bilingual Bridge Academy", "Storytelling Academy"),
            targetSkill = "Audience Awareness",
            maxDurationMinutes = 12,
            safeTopicScope = "Explaining an interest to a younger child vs. a teacher",
            screenFreeStyle = "Deliver two short spoken versions off-screen with natural language switching"
        ),

        // Ages 16–18 (Confident Communicators)
        ApprovedActivity(
            id = "ACT-CC-01",
            rubricId = "RUB-CC-01",
            ageBand = "16-18",
            levelCode = "CC-1",
            title = "90-Second Idea Synthesis",
            academyFit = listOf("Everyday Voice Lab", "Curious Questions Studio"),
            targetSkill = "Clear Explanation",
            maxDurationMinutes = 15,
            safeTopicScope = "Projects, science articles, civic ideas, history, career curiosity",
            screenFreeStyle = "Distill key takeaways from notes into a calm spoken summary"
        ),
        ApprovedActivity(
            id = "ACT-CC-02",
            rubricId = "RUB-CC-02",
            ageBand = "16-18",
            levelCode = "CC-2",
            title = "Empathetic Inquiry Roundtable",
            academyFit = listOf("Debate & Dialogue Forum", "Bilingual Bridge Academy"),
            targetSkill = "Active Listening",
            maxDurationMinutes = 15,
            safeTopicScope = "Collaboration, community design, media literacy, mentorship",
            screenFreeStyle = "Practice follow-up questioning and summarizing another person's view"
        ),
        ApprovedActivity(
            id = "ACT-CC-03",
            rubricId = "RUB-CC-03",
            ageBand = "16-18",
            levelCode = "CC-3",
            title = "Purposeful Story for Seminars",
            academyFit = listOf("Storytelling Academy", "Debate & Dialogue Forum"),
            targetSkill = "Audience Awareness",
            maxDurationMinutes = 15,
            safeTopicScope = "Personal learning milestones, community impact, academic interviews",
            screenFreeStyle = "Outline story beats on paper and speak conversationally off-screen"
        )
    )

    fun activitiesForAgeBand(ageBand: String): List<ApprovedActivity> =
        activities.filter { it.ageBand == ageBand }

    fun findByRubricId(rubricId: String): ApprovedActivity? =
        activities.firstOrNull { it.rubricId.equals(rubricId.trim(), ignoreCase = true) }

    fun isRubricValidForAgeBand(rubricId: String, ageBand: String): Boolean =
        activities.any {
            it.rubricId.equals(rubricId.trim(), ignoreCase = true) && it.ageBand == ageBand
        }
}

data class DailyMissionRequest(
    val childAge: Int,
    val learningAcademy: String,
    val learningLevel: String,
    val preferredLanguage: String,
    val targetSkill: String,
    val previousPerformance: String,
    val activityDifficulty: String,
    val childInterests: List<String>
) {
    val ageBand: String get() = MeebaMissionConstants.ageBandForAge(childAge)
}

@Keep
@IgnoreExtraProperties
data class DailyMission(
    @DocumentId val id: String = "",
    val userId: String = "",
    val learnerId: String = "",
    val childAge: Long = 8L,
    val ageBand: String = "7-9",
    val learningAcademy: String = "",
    val learningLevel: String = "",
    val targetSkill: String = "",
    val difficulty: String = "Balanced",
    val approvedActivityId: String = "",
    val title: String = "",
    val instructions: String = "",
    val objective: String = "",
    val guidingQuestions: List<String> = emptyList(),
    val duration: String = "",
    val language: String = "",
    val practiceTarget: String = "",
    val rubricId: String = "",
    val optionalParentActivity: String = "",
    val completionCriteria: String = "",
    val completed: Boolean = false,
    val safetyPassed: Boolean = false,
    val safetyChecks: List<String> = emptyList(),
    val modelUsed: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    /**
     * Exact canonical JSON contract required by Daily Mission Designer:
     * title, instructions, objective, guiding_questions, duration,
     * language, practice_target, rubric_id, optional_parent_activity,
     * completion_criteria.
     */
    fun toCanonicalJsonString(): String = JSONObject().apply {
        put("title", title)
        put("instructions", instructions)
        put("objective", objective)
        put("guiding_questions", JSONArray(guidingQuestions))
        put("duration", duration)
        put("language", language)
        put("practice_target", practiceTarget)
        put("rubric_id", rubricId)
        put("optional_parent_activity", optionalParentActivity)
        put("completion_criteria", completionCriteria)
    }.toString(2)
}
