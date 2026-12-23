package com.example.data

import android.content.Context
import com.example.R
import com.example.diagnostics.ErrorOriginContext
import com.example.diagnostics.MeebaErrorReporter
import org.json.JSONArray
import org.json.JSONObject

enum class StoryCategory(val code: String, val label: String, val labelHindi: String) {
    ANIMAL_ADVENTURES("ANIMAL_ADVENTURES", "Animals", "जानवर"),
    MORAL_VALUES("MORAL_VALUES", "Values", "नैतिक मूल्य"),
    SCIENCE_DISCOVERY("SCIENCE_DISCOVERY", "Science", "विज्ञान"),
    NATURE_ENVIRONMENT("NATURE_ENVIRONMENT", "Nature", "प्रकृति"),
    INDIAN_FOLKTALES("INDIAN_FOLKTALES", "Folk Tales", "लोककथाएँ"),
    INSPIRING_PERSONALITIES("INSPIRING_PERSONALITIES", "Innovators", "प्रेरक लोग"),
    IMAGINATION_FANTASY("IMAGINATION_FANTASY", "Imagination", "कल्पना"),
    SCHOOL_EVERYDAY("SCHOOL_EVERYDAY", "School Life", "स्कूल जीवन"),
    LEADERSHIP_PROBLEM_SOLVING("LEADERSHIP_PROBLEM_SOLVING", "Leadership", "नेतृत्व");

    companion object {
        fun fromCode(raw: String): StoryCategory =
            entries.firstOrNull { it.code.equals(raw.trim(), ignoreCase = true) } ?: ANIMAL_ADVENTURES
    }
}

data class StoryQuestion(val question: String, val questionHindi: String, val answerHint: String)

data class StoryRoleTemplate(val roleId: AIRoleId, val prompt: String)

data class StoryScene(
    val sceneId: String,
    val sceneOrder: Int,
    val title: String,
    val titleHindi: String,
    val characters: List<String>,
    val emotion: String,
    val narrationDirection: String,
    val illustrationAsset: String?,
    val textEn: String,
    val textHi: String,
    val textHinglish: String
) {
    fun textForLanguage(language: String): String {
        val lower = language.lowercase()
        return when {
            "hinglish" in lower -> textHinglish
            "hindi" in lower && "english" !in lower -> textHi
            "bilingual" in lower -> listOf(textEn, textHi).filter { it.isNotBlank() }.joinToString("\n\n")
            else -> textEn
        }
    }
}

/**
 * Structured, versioned Story World record loaded from assets/story_world_catalog.json.
 * Never stored as hardcoded UI strings.
 */
data class StoryRecord(
    val storyId: String,
    val title: String,
    val titleHindi: String,
    val description: String,
    val descriptionHindi: String,
    val ageMin: Int,
    val ageMax: Int,
    val supportedLanguages: List<String>,
    val category: StoryCategory,
    val difficulty: String,
    val estimatedDurationMinutes: Int,
    val narrationAsset: String,
    val illustrationAssets: List<String>,
    val storyContentEn: String,
    val storyContentHi: String,
    val storyContentHinglish: String,
    val characters: List<String>,
    val learningObjectives: List<String>,
    val communicationSkills: List<String>,
    val comprehensionQuestions: List<StoryQuestion>,
    val retellingPrompts: List<String>,
    val discussionPrompts: List<String> = emptyList(),
    val scenes: List<StoryScene> = emptyList(),
    val roleActivityTemplates: List<StoryRoleTemplate>,
    val offlineChallenge: String,
    val isLearnExplainTeach: Boolean,
    val contentVersion: String,
    val safetyReviewStatus: String
) {
    fun hasTextForLanguage(language: String): Boolean {
        val lower = language.lowercase()
        val raw = when {
            "hinglish" in lower -> storyContentHinglish.ifBlank { scenes.joinToString(" ") { it.textHinglish } }
            "hindi" in lower && "english" !in lower -> storyContentHi.ifBlank { scenes.joinToString(" ") { it.textHi } }
            "bilingual" in lower -> storyContentEn.ifBlank { storyContentHi }
            else -> storyContentEn.ifBlank { scenes.joinToString(" ") { it.textEn } }
        }
        return raw.isNotBlank()
    }

    fun textForLanguage(language: String): String {
        val lower = language.lowercase()
        val sceneCombined = if (scenes.isNotEmpty()) {
            scenes.sortedBy { it.sceneOrder }
                .map { it.textForLanguage(language).trim() }
                .filter { it.isNotBlank() }
                .joinToString("\n\n")
        } else ""
        return when {
            "hinglish" in lower -> sceneCombined.ifBlank { storyContentHinglish }
            "hindi" in lower && "english" !in lower -> sceneCombined.ifBlank { storyContentHi }
            "bilingual" in lower -> sceneCombined.ifBlank { listOf(storyContentEn, storyContentHi).filter { it.isNotBlank() }.joinToString("\n\n") }
            else -> sceneCombined.ifBlank { storyContentEn }
        }
    }

    fun isSuitableForStage(stage: CurriculumStageConfig.CurriculumStage): Boolean {
        val (minAge, maxAge) = when (stage) {
            CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS -> 4 to 6
            CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS -> 7 to 10
            CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS -> 11 to 14
            CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS -> 15 to 18
        }
        return ageMin <= maxAge && ageMax >= minAge
    }

    fun isSuitableForAge(age: Int): Boolean = age in ageMin..ageMax
}

data class StoryWorldCatalog(
    val version: String,
    val stories: List<StoryRecord>
)

object StoryWorldRepository {
    private const val ASSET_FILE = "story_world_catalog.json"

    @Volatile
    private var cached: StoryWorldCatalog? = null

    fun load(context: Context): StoryWorldCatalog {
        cached?.let { return it }
        val raw = runCatching {
            context.assets.open(ASSET_FILE).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.onFailure { err ->
            MeebaErrorReporter.report(
                err,
                ErrorOriginContext("StoryWorldRepository", "loadCatalogAsset")
            )
        }.getOrNull() ?: return StoryWorldCatalog("unavailable", emptyList())

        val parsed = runCatching { parseJson(raw) }.onFailure { err ->
            MeebaErrorReporter.report(
                err,
                ErrorOriginContext("StoryWorldRepository", "parseCatalogJson")
            )
        }.getOrElse { StoryWorldCatalog("unavailable", emptyList()) }

        if (parsed.stories.isNotEmpty()) cached = parsed
        return parsed
    }

    fun parseJson(jsonText: String): StoryWorldCatalog {
        val root = JSONObject(jsonText)
        val version = root.optString("catalog_version", "unknown")
        val arr = root.optJSONArray("stories") ?: JSONArray()
        val list = buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(parseStory(obj))
            }
        }
        return StoryWorldCatalog(version = version, stories = list)
    }

    private fun parseStory(obj: JSONObject): StoryRecord {
        val compArr = obj.optJSONArray("comprehension_questions") ?: JSONArray()
        val questions = buildList {
            for (i in 0 until compArr.length()) {
                val q = compArr.optJSONObject(i) ?: continue
                add(
                    StoryQuestion(
                        question = q.optString("q"),
                        questionHindi = q.optString("q_hi"),
                        answerHint = q.optString("answer_hint")
                    )
                )
            }
        }

        val tplArr = obj.optJSONArray("role_activity_templates") ?: JSONArray()
        val templates = buildList {
            for (i in 0 until tplArr.length()) {
                val t = tplArr.optJSONObject(i) ?: continue
                val id = AIRoleId.fromCode(t.optString("role_id")) ?: continue
                add(StoryRoleTemplate(id, t.optString("prompt")))
            }
        }

        val scenesArr = obj.optJSONArray("scenes") ?: JSONArray()
        val parsedScenes = buildList {
            for (i in 0 until scenesArr.length()) {
                val s = scenesArr.optJSONObject(i) ?: continue
                add(
                    StoryScene(
                        sceneId = s.optString("scene_id", "scene_${i + 1}"),
                        sceneOrder = s.optInt("scene_order", i + 1),
                        title = s.optString("title"),
                        titleHindi = s.optString("title_hi"),
                        characters = jsonStringList(s.optJSONArray("characters")),
                        emotion = s.optString("emotion", "WARM_OPENING"),
                        narrationDirection = s.optString("narration_direction"),
                        illustrationAsset = s.optString("illustration_asset").takeIf { it.isNotBlank() },
                        textEn = s.optString("text_en"),
                        textHi = s.optString("text_hi"),
                        textHinglish = s.optString("text_hinglish")
                    )
                )
            }
        }

        return StoryRecord(
            storyId = obj.optString("story_id"),
            title = obj.optString("title"),
            titleHindi = obj.optString("title_hi"),
            description = obj.optString("description"),
            descriptionHindi = obj.optString("description_hi"),
            ageMin = obj.optInt("age_min", 4),
            ageMax = obj.optInt("age_max", 18),
            supportedLanguages = obj.optString("language", "en").split(",").map { it.trim() }.filter { it.isNotBlank() },
            category = StoryCategory.fromCode(obj.optString("category")),
            difficulty = obj.optString("difficulty", "Balanced"),
            estimatedDurationMinutes = obj.optInt("estimated_duration", 8),
            narrationAsset = obj.optString("narration_asset"),
            illustrationAssets = jsonStringList(obj.optJSONArray("illustration_assets")),
            storyContentEn = obj.optString("story_content_en"),
            storyContentHi = obj.optString("story_content_hi"),
            storyContentHinglish = obj.optString("story_content_hinglish"),
            characters = jsonStringList(obj.optJSONArray("characters")),
            learningObjectives = jsonStringList(obj.optJSONArray("learning_objectives")),
            communicationSkills = jsonStringList(obj.optJSONArray("communication_skills")),
            comprehensionQuestions = questions,
            retellingPrompts = jsonStringList(obj.optJSONArray("retelling_prompts")),
            discussionPrompts = jsonStringList(obj.optJSONArray("discussion_prompts")),
            scenes = parsedScenes,
            roleActivityTemplates = templates,
            offlineChallenge = obj.optString("offline_challenge"),
            isLearnExplainTeach = obj.optBoolean("is_learn_explain_teach", false),
            contentVersion = obj.optString("content_version", "1.0"),
            safetyReviewStatus = obj.optString("safety_review_status", "PENDING")
        )
    }

    private fun jsonStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optString(i).trim()
                if (item.isNotBlank()) add(item)
            }
        }
    }

    fun storiesForStage(
        catalog: StoryWorldCatalog,
        stage: CurriculumStageConfig.CurriculumStage,
        category: StoryCategory? = null
    ): List<StoryRecord> = catalog.stories.filter { story ->
        story.safetyReviewStatus.startsWith("APPROVED") &&
            story.isSuitableForStage(stage) &&
            (category == null || story.category == category)
    }

    fun drawableResFor(assetKey: String?): Int = when (assetKey) {
        "img_story_little_bird_1797675498334" -> R.drawable.img_story_little_bird_1797675498334
        "img_story_water_cycle_1797675497225" -> R.drawable.img_story_water_cycle_1797675497225
        "img_story_indian_folktale_1797675500753" -> R.drawable.img_story_indian_folktale_1797675500753
        "img_story_nature_hero_1797675525863" -> R.drawable.img_story_nature_hero_1797675525863
        "img_story_classroom_talk_1797675527154" -> R.drawable.img_story_classroom_talk_1797675527154
        "img_story_star_mission_1797668702194" -> R.drawable.img_story_star_mission_1797668702194
        "img_engine_banner_1797655560653" -> R.drawable.img_engine_banner_1797655560653
        "img_child_speaking_hero_1797658241573" -> R.drawable.img_child_speaking_hero_1797658241573
        else -> R.drawable.img_story_star_mission_1797668702194
    }
}
