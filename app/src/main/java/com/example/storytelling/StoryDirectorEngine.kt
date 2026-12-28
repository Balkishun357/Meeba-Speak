package com.example.storytelling

import android.util.Log
import com.example.data.AiOutputSafetyGate
import com.example.data.CurriculumStageConfig
import com.example.data.SafetyDecision
import com.example.data.StoryRecord
import com.example.diagnostics.AiRetryAndFailoverExecutor
import com.example.diagnostics.ErrorOriginContext
import com.example.diagnostics.MeebaDiagnosticException
import com.example.diagnostics.MeebaErrorReporter
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val DIRECTOR_TAG = "StoryDirectorEngine"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 30_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
internal const val MAX_COALESCED_CHUNK_CHARS = 900
private const val MIN_AI_WORD_RETENTION_RATIO = 0.85

/**
 * Intermediate Story Director layer converting raw story text into emotionally
 * directed, scene-aware narration segments with consistent multi-character voice assignments.
 *
 * Guarantees:
 * - Reuses existing Firebase AI Logic (`gemini-4-hydrogen` + `gemini-3.5-flash-lite` failover)
 *   only when explicit guardian AI consent is granted.
 * - Routes every AI-directed script through `AiOutputSafetyGate.enforceOutput`.
 * - Falls back cleanly and deterministically when offline, unconsented, or in tests.
 * - Enforces gentle calming caps in Bedtime Mode (no suspense spikes, no shouting).
 */
class StoryDirectorEngine {

    private val directorSchema: Schema = Schema.obj(
        properties = mapOf(
            "director_notes" to Schema.string(description = "Brief 1-sentence storytelling direction summary."),
            "segments" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "scene_number" to Schema.integer(description = "1-based scene number."),
                        "speaker_name" to Schema.string(description = "Narrator or character name."),
                        "speaker_type" to Schema.string(description = "NARRATOR or CHARACTER."),
                        "text" to Schema.string(description = "Exact story line to narrate; preserve original language."),
                        "emotion" to Schema.string(
                            description = "One of: WARM_OPENING, NARRATION, CURIOUS, HAPPY, WONDER, SUSPENSE, FUNNY, GENTLE_SAD, ACTION, CALM_LESSON, WARM_ENDING, BEDTIME_SOOTHING."
                        ),
                        "energy" to Schema.double(description = "0.15 to 0.85"),
                        "pace_multiplier" to Schema.double(description = "0.78 to 1.12"),
                        "emphasis_words" to Schema.array(items = Schema.string(description = "Word to emphasize softly.")),
                        "pause_before_ms" to Schema.integer(description = "Milliseconds pause before segment (0-250)."),
                        "pause_after_ms" to Schema.integer(description = "Milliseconds pause after segment (200-800)."),
                        "direction_note" to Schema.string(description = "Short actor/narrator delivery hint.")
                    )
                )
            )
        )
    )

    private val primaryModel: GenerativeModel by lazy {
        buildModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackModel: GenerativeModel by lazy {
        buildModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    private fun buildModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = directorSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            },
            systemInstruction = content {
                text(
                    "You are the Story Director for Meeba Speak, a safe children's storytelling app in India (ages 4–18). " +
                        "Convert the provided story into smooth, continuous narration segments preserving EVERY word and strictly locking to the requested language " +
                        "(English, Hindi Devanagari, or Hinglish). Group consecutive narrator sentences in the same scene into flowing paragraph segments (up to 900 characters each) " +
                        "instead of splitting every sentence separately. Only separate quoted character dialogue for distinct character voices. " +
                        "Use WARM_OPENING ONLY for the very first segment; use NARRATION or contextual emotions for continuing lines. " +
                        "NEVER invent repeated scene introductions or boilerplate transitions like 'Once upon a time', 'In the next part', or 'Now let us see what happens next'. " +
                        "Keep pauses light and natural (pause_before_ms 0–150, pause_after_ms 240–650) with no stacked silences. " +
                        "Never truncate the ending, never add scary content, shouting, quizzes, or external references. Return strict JSON only."
                )
            }
        )

    /**
     * Generates a directed script via Gemini when [aiConsentGranted] is true,
     * falling back safely to [directDeterministically] on revocation, offline, or failure.
     */
    suspend fun directWithAiOrFallback(
        story: StoryRecord,
        language: String,
        narratorId: NarratorPersonalityId,
        ageBand: String,
        bedtimeMode: Boolean = false,
        aiConsentGranted: Boolean = false,
        onSafetyEvent: (suspend (SafetyDecision) -> Unit)? = null
    ): DirectedStoryScript {
        if (!aiConsentGranted) {
            return directDeterministically(story, language, narratorId, ageBand, bedtimeMode)
        }

        val storyText = story.textForLanguage(language)
        if (storyText.isBlank()) {
            return directDeterministically(story, language, narratorId, ageBand, bedtimeMode)
        }

        val inputCheck = AiOutputSafetyGate.preScreenAndRedactInput(
            rawText = storyText,
            sourceType = com.example.data.SafetySourceType.ACTIVITY_INSTRUCTIONS,
            ageBand = ageBand,
            onSafetyEvent = onSafetyEvent
        )
        if (inputCheck.isFailure) {
            return directDeterministically(story, language, narratorId, ageBand, bedtimeMode)
        }

        val prompt = buildString {
            appendLine("Story title: ${story.title}")
            appendLine("Category: ${story.category.label}")
            appendLine("Language: $language")
            appendLine("Narrator persona: ${narratorId.displayName} (${narratorId.shortTagline})")
            appendLine("Child age band: $ageBand")
            appendLine("Bedtime mode: $bedtimeMode (if true, clamp energy <= 0.35, no suspense/action spikes, soothing pauses)")
            appendLine("Known characters: ${story.characters.joinToString(", ").ifBlank { "Narrator only" }}")
            appendLine("Story text:")
            appendLine(inputCheck.getOrThrow().redactedText)
        }

        val rawJson = try {
            val routing = com.example.config.RemoteAppConfigStore.resolveEngine("StoryDirectorEngine")
            if (!routing.enabled) {
                return directDeterministically(story, language, narratorId, ageBand, bedtimeMode)
            }
            val primaryLvl = com.example.ai.RemoteEngineRoutingHelper.primaryThinkingLevel(routing)
            val fallbackLvl = com.example.ai.RemoteEngineRoutingHelper.fallbackThinkingLevel(routing)
            val (_, json) = AiRetryAndFailoverExecutor.default.execute(
                component = "StoryDirectorEngine",
                operation = "directWithAi",
                primaryModel = routing.primaryModel,
                fallbackModel = routing.fallbackModel,
                primaryTimeoutMs = PRIMARY_TIMEOUT_MS,
                fallbackTimeoutMs = FALLBACK_TIMEOUT_MS,
                onPrimaryCall = { collectStream(buildModel(routing.primaryModel, primaryLvl), prompt) },
                onFallbackCall = { collectStream(buildModel(routing.fallbackModel, fallbackLvl), prompt) }
            )
            json
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Exception) {
            if (err !is MeebaDiagnosticException) {
                MeebaErrorReporter.report(
                    err,
                    ErrorOriginContext("StoryDirectorEngine", "directWithAi", modelId = PRIMARY_MODEL)
                )
            }
            Log.w(DIRECTOR_TAG, "AI director unavailable; falling back deterministically (${err.javaClass.simpleName})")
            return directDeterministically(story, language, narratorId, ageBand, bedtimeMode)
        }

        val parsed = runCatching {
            parseAiDirectorJson(
                jsonText = rawJson,
                story = story,
                language = language,
                narratorId = narratorId,
                ageBand = ageBand,
                bedtimeMode = bedtimeMode
            )
        }.onFailure { err ->
            Log.w(DIRECTOR_TAG, "AI director JSON parse/completeness check failed; using deterministic script (${err.message})")
        }.getOrNull() ?: return directDeterministically(story, language, narratorId, ageBand, bedtimeMode)

        val combinedText = parsed.segments.joinToString("\n") { it.text }
        val safetyResult = AiOutputSafetyGate.enforceOutput(
            payload = parsed,
            allOutputText = combinedText,
            ageBand = ageBand,
            onSafetyEvent = onSafetyEvent
        )
        return safetyResult.getOrElse {
            directDeterministically(story, language, narratorId, ageBand, bedtimeMode)
        }
    }

    private suspend fun collectStream(model: GenerativeModel, prompt: String): String {
        val sb = StringBuilder()
        model.generateContentStream(content { text(prompt) }).collect { chunk ->
            chunk.text?.let(sb::append)
        }
        return sb.toString().trim()
    }

    private fun parseAiDirectorJson(
        jsonText: String,
        story: StoryRecord,
        language: String,
        narratorId: NarratorPersonalityId,
        ageBand: String,
        bedtimeMode: Boolean
    ): DirectedStoryScript {
        val root = JSONObject(jsonText)
        val arr = root.optJSONArray("segments") ?: JSONArray()
        require(arr.length() > 0) { "Empty segments array" }

        val cast = buildCharacterCast(story.characters, narratorId)
        val castMap = cast.associateBy { it.characterName.lowercase() }
        val primaryIllustration = story.illustrationAssets.firstOrNull()
        val rawStory = story.textForLanguage(language)
        var cursor = 0

        val segments = buildList<NarrationSegment> {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val text = obj.optString("text").trim()
                if (text.isBlank()) continue
                val speakerType = if (obj.optString("speaker_type").equals("CHARACTER", ignoreCase = true)) {
                    SpeakerType.CHARACTER
                } else {
                    SpeakerType.NARRATOR
                }
                val rawSpeaker = obj.optString("speaker_name").trim()
                val resolvedCharacter = if (speakerType == SpeakerType.CHARACTER) {
                    matchCharacter(rawSpeaker, cast, castMap)
                } else null
                val rawEmotion = StoryEmotion.fromName(obj.optString("emotion")).let { emo ->
                    if (i > 0 && emo == StoryEmotion.WARM_OPENING) StoryEmotion.NARRATION else emo
                }
                val emotion = rawEmotion.resolveForBedtime(bedtimeMode)
                val rawEnergy = obj.optDouble("energy", emotion.defaultEnergy.toDouble()).toFloat()
                val energy = if (bedtimeMode) min(rawEnergy, 0.34f).coerceIn(0.15f, 0.34f)
                else rawEnergy.coerceIn(0.20f, 0.85f)
                val rawPace = obj.optDouble("pace_multiplier", narratorId.defaultPaceMultiplier.toDouble()).toFloat()
                val pace = applyAgePace(rawPace, ageBand, bedtimeMode)
                val pauseBefore = obj.optLong("pause_before_ms", emotion.defaultPauseBeforeMs)
                    .let { if (i == 0) min(it, 200L) else min(it, 180L) }
                    .coerceIn(0L, 250L)
                val pauseAfter = obj.optLong("pause_after_ms", emotion.defaultPauseAfterMs)
                    .let { if (bedtimeMode) max(it, 650L) else it }
                    .coerceIn(200L, if (bedtimeMode) 1100L else 720L)
                val emphasis = buildList {
                    val eArr = obj.optJSONArray("emphasis_words")
                    if (eArr != null) {
                        for (j in 0 until min(4, eArr.length())) {
                            val w = eArr.optString(j).trim()
                            if (w.isNotBlank()) add(w)
                        }
                    }
                }
                val probe = text.take(28).trim()
                val foundOffset = if (probe.isNotBlank()) {
                    rawStory.indexOf(probe, cursor).takeIf { it >= 0 }
                        ?: rawStory.indexOf(probe.take(14), cursor).takeIf { it >= 0 }
                        ?: cursor
                } else cursor
                val endOffset = (foundOffset + text.length).coerceAtMost(rawStory.length.coerceAtLeast(foundOffset))
                cursor = endOffset

                add(
                    NarrationSegment(
                        segmentIndex = size,
                        sceneNumber = obj.optInt("scene_number", 1).coerceAtLeast(1),
                        speakerName = resolvedCharacter?.characterName
                            ?: if (speakerType == SpeakerType.NARRATOR) narratorId.displayName else rawSpeaker.ifBlank { "Character" },
                        speakerType = speakerType,
                        characterArchetype = resolvedCharacter?.archetype ?: CharacterArchetype.NARRATOR,
                        text = text,
                        emotion = emotion,
                        energyLevel = energy,
                        paceMultiplier = pace,
                        emphasisWords = emphasis,
                        pauseBeforeMs = pauseBefore,
                        pauseAfterMs = pauseAfter,
                        transitionCue = if (i > 0 && obj.optInt("scene_number", 1) > (lastOrNull()?.sceneNumber ?: 1)) "soft_scene_shift" else null,
                        illustrationAssetKey = story.illustrationAssets.getOrNull(
                            (obj.optInt("scene_number", 1) - 1).coerceIn(0, max(0, story.illustrationAssets.size - 1))
                        ) ?: primaryIllustration,
                        directionNote = obj.optString("direction_note").ifBlank { emotion.directorPromptCue },
                        startCharOffset = foundOffset,
                        endCharOffset = endOffset
                    )
                )
            }
        }
        require(segments.isNotEmpty()) { "No valid segments parsed" }

        // Guard against silent LLM truncation or dropped story paragraphs
        val sourceWordCount = countWords(rawStory)
        val parsedWordCount = countWords(segments.joinToString(" ") { it.text })
        if (sourceWordCount >= 40) {
            val ratio = parsedWordCount.toDouble() / sourceWordCount.toDouble()
            require(ratio >= MIN_AI_WORD_RETENTION_RATIO) {
                "AI director truncated story ($parsedWordCount/$sourceWordCount words, ${(ratio * 100).roundToInt()}%)"
            }
        }

        val coalescedSegments = coalesceAdjacentNarratorSegments(segments, bedtimeMode)

        return DirectedStoryScript(
            storyId = story.storyId,
            contentVersion = story.contentVersion,
            language = language,
            narratorId = narratorId,
            ageBand = ageBand,
            bedtimeMode = bedtimeMode,
            scriptSource = ScriptSource.AI_DIRECTOR,
            safetyPassed = true,
            segments = coalescedSegments,
            characterCast = cast,
            estimatedDurationSeconds = estimateDurationSeconds(coalescedSegments),
            directorNotes = root.optString("director_notes")
                .ifBlank { "Directed for ${narratorId.displayName} (${if (bedtimeMode) "Bedtime calm" else "Continuous expressive story"})." }
        )
    }

    /**
     * Deterministic, offline-safe Story Director parser.
     * Splits English, Hindi (Devanagari danda `।`), and Hinglish stories into scene-aware
     * narrator and quoted character dialogue segments with consistent character voice profiles.
     */
    fun directDeterministically(
        story: StoryRecord,
        language: String,
        narratorId: NarratorPersonalityId,
        ageBand: String,
        bedtimeMode: Boolean = false
    ): DirectedStoryScript {
        if (story.scenes.isNotEmpty()) {
            return directFromStructuredScenes(story, language, narratorId, ageBand, bedtimeMode)
        }
        val rawText = story.textForLanguage(language).trim()
        val cast = buildCharacterCast(story.characters, narratorId)
        val castMap = cast.associateBy { it.characterName.lowercase() }
        val rawUnits = coalesceNarrationUnits(splitIntoNarrationAndDialogue(rawText))
        val totalUnits = rawUnits.size.coerceAtLeast(1)

        var currentScene = 1
        val segments = buildList<NarrationSegment> {
            rawUnits.forEachIndexed { idx, unit ->
                val isFirst = idx == 0
                val isLast = idx == totalUnits - 1
                val prevSpeaker = lastOrNull()?.speakerName
                val speakerProfile = if (unit.isDialogue) {
                    inferSpeakerFromContext(
                        contextBefore = unit.contextBefore,
                        dialogueText = unit.text,
                        cast = cast,
                        castMap = castMap,
                        previousSpeaker = prevSpeaker
                    )
                } else null

                if (idx > 0 && isSceneTransition(unit.text)) {
                    currentScene += 1
                }

                val inferredEmotion = inferEmotion(
                    text = unit.text,
                    isFirst = isFirst,
                    isLast = isLast,
                    isDialogue = unit.isDialogue
                )
                val emotion = inferredEmotion.resolveForBedtime(bedtimeMode)
                val rawEnergy = when {
                    unit.isDialogue -> (emotion.defaultEnergy + 0.04f).coerceAtMost(speakerProfile?.energyCap ?: 0.78f)
                    else -> (emotion.defaultEnergy * 0.7f + narratorId.defaultEnergyLevel * 0.3f)
                }
                val energy = if (bedtimeMode) min(rawEnergy, 0.34f).coerceIn(0.16f, 0.34f)
                else rawEnergy.coerceIn(0.24f, 0.82f)

                val pace = applyAgePace(narratorId.defaultPaceMultiplier, ageBand, bedtimeMode)
                val pauseBefore = if (isFirst) 120L else 0L
                val pauseAfter = if (isLast) (if (bedtimeMode) 950L else 680L) else {
                    val base = if (unit.isDialogue) 260L else emotion.defaultPauseAfterMs
                    if (bedtimeMode) max(base, 650L) else base.coerceIn(220L, 480L)
                }

                add(
                    NarrationSegment(
                        segmentIndex = idx,
                        sceneNumber = currentScene,
                        speakerName = if (unit.isDialogue) {
                            speakerProfile?.characterName ?: cast.firstOrNull()?.characterName ?: "Character"
                        } else narratorId.displayName,
                        speakerType = if (unit.isDialogue) SpeakerType.CHARACTER else SpeakerType.NARRATOR,
                        characterArchetype = speakerProfile?.archetype ?: CharacterArchetype.NARRATOR,
                        text = unit.text,
                        emotion = emotion,
                        energyLevel = energy,
                        paceMultiplier = pace,
                        emphasisWords = extractEmphasisWords(unit.text),
                        pauseBeforeMs = pauseBefore,
                        pauseAfterMs = pauseAfter,
                        transitionCue = if (idx > 0 && isSceneTransition(unit.text)) "gentle_scene_pause" else null,
                        illustrationAssetKey = story.illustrationAssets.getOrNull(
                            (currentScene - 1).coerceIn(0, max(0, story.illustrationAssets.size - 1))
                        ),
                        directionNote = when {
                            bedtimeMode -> "Gentle soothing bedtime tone, soft steady breath."
                            unit.isDialogue -> speakerProfile?.voiceNote ?: "Gentle distinct character voice."
                            else -> emotion.directorPromptCue
                        },
                        startCharOffset = unit.startOffset,
                        endCharOffset = unit.endOffset
                    )
                )
            }
        }

        val safeSegments = if (segments.isEmpty() && rawText.isNotBlank()) {
            listOf(
                NarrationSegment(
                    segmentIndex = 0,
                    sceneNumber = 1,
                    speakerName = narratorId.displayName,
                    speakerType = SpeakerType.NARRATOR,
                    characterArchetype = CharacterArchetype.NARRATOR,
                    text = rawText,
                    emotion = if (bedtimeMode) StoryEmotion.BEDTIME_SOOTHING else StoryEmotion.WARM_OPENING,
                    energyLevel = if (bedtimeMode) 0.24f else narratorId.defaultEnergyLevel,
                    paceMultiplier = applyAgePace(narratorId.defaultPaceMultiplier, ageBand, bedtimeMode),
                    emphasisWords = extractEmphasisWords(rawText),
                    pauseBeforeMs = 200L,
                    pauseAfterMs = 700L,
                    illustrationAssetKey = story.illustrationAssets.firstOrNull(),
                    directionNote = "Single-segment fallback."
                )
            )
        } else segments

        return DirectedStoryScript(
            storyId = story.storyId,
            contentVersion = story.contentVersion,
            language = language,
            narratorId = narratorId,
            ageBand = ageBand,
            bedtimeMode = bedtimeMode,
            scriptSource = ScriptSource.DETERMINISTIC_PARSER,
            safetyPassed = true,
            segments = safeSegments,
            characterCast = cast,
            estimatedDurationSeconds = estimateDurationSeconds(safeSegments),
            directorNotes = if (bedtimeMode) {
                "Bedtime calm direction applied: low energy, no sudden volume spikes, soothing pauses."
            } else {
                "Structured local parser for ${narratorId.displayName}: ${safeSegments.size} segments, " +
                    "${safeSegments.count { it.speakerType == SpeakerType.CHARACTER }} dialogue turn(s)."
            }
        )
    }

    private fun directFromStructuredScenes(
        story: StoryRecord,
        language: String,
        narratorId: NarratorPersonalityId,
        ageBand: String,
        bedtimeMode: Boolean
    ): DirectedStoryScript {
        val isHindi = language.contains("Hindi", true) && !language.contains("English", true)
        val cast = buildCharacterCast(story.characters, narratorId)
        val castMap = cast.associateBy { it.characterName.lowercase() }
        val sortedScenes = story.scenes.sortedBy { it.sceneOrder }

        var sceneBaseOffset = 0
        val segments = buildList<NarrationSegment> {
            sortedScenes.forEachIndexed { sceneIdx, scene ->
                val sceneText = scene.textForLanguage(language).trim()
                if (sceneText.isBlank()) return@forEachIndexed
                val sceneTitle = if (isHindi && scene.titleHindi.isNotBlank()) scene.titleHindi else scene.title
                val sceneBaseEmotion = StoryEmotion.fromName(scene.emotion).let { emo ->
                    if (sceneIdx > 0 && emo == StoryEmotion.WARM_OPENING) StoryEmotion.NARRATION else emo
                }
                val units = coalesceNarrationUnits(splitIntoNarrationAndDialogue(sceneText))
                units.forEachIndexed { unitIdx, unit ->
                    val isStoryFirst = sceneIdx == 0 && unitIdx == 0
                    val isStoryLast = sceneIdx == sortedScenes.lastIndex && unitIdx == units.lastIndex
                    val prevSpeaker = lastOrNull()?.speakerName
                    val speakerProfile = if (unit.isDialogue) {
                        inferSpeakerFromContext(
                            contextBefore = unit.contextBefore,
                            dialogueText = unit.text,
                            cast = cast,
                            castMap = castMap,
                            previousSpeaker = prevSpeaker
                        )
                    } else null

                    val inferred = if (unit.isDialogue) {
                        inferEmotion(unit.text, isFirst = false, isLast = false, isDialogue = true)
                    } else if (isStoryFirst) {
                        sceneBaseEmotion
                    } else if (sceneBaseEmotion == StoryEmotion.WARM_OPENING) {
                        StoryEmotion.NARRATION
                    } else {
                        sceneBaseEmotion
                    }
                    val emotion = inferred.resolveForBedtime(bedtimeMode)
                    val rawEnergy = when {
                        unit.isDialogue -> (emotion.defaultEnergy + 0.04f).coerceAtMost(speakerProfile?.energyCap ?: 0.78f)
                        else -> (emotion.defaultEnergy * 0.7f + narratorId.defaultEnergyLevel * 0.3f)
                    }
                    val energy = if (bedtimeMode) min(rawEnergy, 0.34f).coerceIn(0.16f, 0.34f)
                    else rawEnergy.coerceIn(0.24f, 0.82f)
                    val pace = applyAgePace(narratorId.defaultPaceMultiplier, ageBand, bedtimeMode)
                    val pauseBefore = if (isStoryFirst) 120L else 0L
                    val pauseAfter = when {
                        isStoryLast -> if (bedtimeMode) 950L else 700L
                        unitIdx == units.lastIndex -> if (bedtimeMode) 750L else 480L
                        unit.isDialogue -> if (bedtimeMode) 650L else 280L
                        else -> if (bedtimeMode) 650L else emotion.defaultPauseAfterMs.coerceIn(220L, 420L)
                    }

                    add(
                        NarrationSegment(
                            segmentIndex = size,
                            sceneNumber = scene.sceneOrder,
                            speakerName = if (unit.isDialogue) {
                                speakerProfile?.characterName ?: cast.firstOrNull()?.characterName ?: "Character"
                            } else narratorId.displayName,
                            speakerType = if (unit.isDialogue) SpeakerType.CHARACTER else SpeakerType.NARRATOR,
                            characterArchetype = speakerProfile?.archetype ?: CharacterArchetype.NARRATOR,
                            text = unit.text,
                            emotion = emotion,
                            energyLevel = energy,
                            paceMultiplier = pace,
                            emphasisWords = extractEmphasisWords(unit.text),
                            pauseBeforeMs = pauseBefore,
                            pauseAfterMs = pauseAfter,
                            transitionCue = if (unitIdx == 0 && sceneIdx > 0) "scene_transition" else null,
                            illustrationAssetKey = scene.illustrationAsset ?: story.illustrationAssets.firstOrNull(),
                            directionNote = when {
                                bedtimeMode -> "Gentle soothing bedtime tone for scene: $sceneTitle"
                                unit.isDialogue -> speakerProfile?.voiceNote ?: scene.narrationDirection
                                else -> scene.narrationDirection.ifBlank { emotion.directorPromptCue }
                            },
                            startCharOffset = sceneBaseOffset + unit.startOffset,
                            endCharOffset = sceneBaseOffset + unit.endOffset,
                            sceneTitle = sceneTitle
                        )
                    )
                }
                // Account for "\n\n" separator used by StoryRecord.textForLanguage()
                sceneBaseOffset += sceneText.length + 2
            }
        }

        return DirectedStoryScript(
            storyId = story.storyId,
            contentVersion = story.contentVersion,
            language = language,
            narratorId = narratorId,
            ageBand = ageBand,
            bedtimeMode = bedtimeMode,
            scriptSource = ScriptSource.DETERMINISTIC_PARSER,
            safetyPassed = true,
            segments = segments,
            characterCast = cast,
            estimatedDurationSeconds = estimateDurationSeconds(segments),
            directorNotes = if (bedtimeMode) {
                "Structured ${sortedScenes.size}-scene Bedtime Calm script for ${narratorId.displayName} (low energy, smooth flow, no sudden spikes)."
            } else {
                "Structured ${sortedScenes.size}-scene continuous script for ${narratorId.displayName}: ${segments.size} segments, " +
                    "${segments.count { it.speakerType == SpeakerType.CHARACTER }} dialogue turn(s)."
            }
        )
    }

    private data class RawUnit(
        val text: String,
        val isDialogue: Boolean,
        val contextBefore: String,
        val startOffset: Int,
        val endOffset: Int
    )

    private fun splitIntoNarrationAndDialogue(rawText: String): List<RawUnit> {
        if (rawText.isBlank()) return emptyList()
        val result = mutableListOf<RawUnit>()
        val sentenceRegex = Regex("[^.!?।\\n]+(?:[.!?।]+|$)")

        fun emitNarrationSpan(span: String, baseOffset: Int) {
            sentenceRegex.findAll(span).forEach { match ->
                val sentence = match.value.trim().trimStart(',', ':', '—', '-', ' ')
                if (sentence.length >= 2) {
                    result += RawUnit(
                        text = sentence,
                        isDialogue = false,
                        contextBefore = result.lastOrNull()?.text.orEmpty(),
                        startOffset = baseOffset + match.range.first,
                        endOffset = (baseOffset + match.range.last + 1).coerceAtMost(rawText.length)
                    )
                }
            }
        }

        // Scan rawText once so multi-sentence dialogue ('Wait. Who is there?') stays intact
        // and intra-word apostrophes (Piku's, Ma'am, don't) never start or end a dialogue span.
        var cursor = 0
        var i = 0
        while (i < rawText.length) {
            val ch = rawText[i]
            val prevIsWord = i > 0 && rawText[i - 1].isLetterOrDigit()
            val isOpeningQuote = when (ch) {
                '“', '‘', '"' -> !prevIsWord
                '\'' -> !prevIsWord
                else -> false
            }
            if (!isOpeningQuote) {
                i++
                continue
            }
            val expectedClosing = when (ch) {
                '“' -> '”'
                '‘' -> '’'
                else -> ch
            }
            var j = i + 1
            var foundClose = -1
            while (j < rawText.length) {
                val c = rawText[j]
                if (c == expectedClosing) {
                    val nextIsWord = j + 1 < rawText.length && rawText[j + 1].isLetterOrDigit()
                    // Ignore apostrophes inside words such as "Ma'am" or "don't"
                    if (ch == '\'' && nextIsWord) {
                        j++
                        continue
                    }
                    foundClose = j
                    break
                }
                j++
            }
            if (foundClose != -1 && (foundClose - i - 1) >= 3) {
                val narrationBefore = rawText.substring(cursor, i).trim().trimEnd(',', ':', '—', '-')
                if (narrationBefore.isNotBlank()) {
                    emitNarrationSpan(narrationBefore, cursor)
                }
                val dialogue = rawText.substring(i + 1, foundClose).trim()
                if (dialogue.isNotBlank()) {
                    val leadIn = narrationBefore.ifBlank { result.lastOrNull()?.text.orEmpty() }
                    result += RawUnit(
                        text = dialogue,
                        isDialogue = true,
                        contextBefore = leadIn,
                        startOffset = i,
                        endOffset = (foundClose + 1).coerceAtMost(rawText.length)
                    )
                }
                cursor = foundClose + 1
                i = cursor
            } else {
                i++
            }
        }
        if (cursor < rawText.length) {
            emitNarrationSpan(rawText.substring(cursor), cursor)
        }
        return result
    }

    /**
     * Merges consecutive narrator sentences into smooth paragraph/beat chunks up to [maxChunkChars]
     * (safely below the Cloud Function TTS cap of 1200 chars), eliminating per-sentence TTS resets
     * while preserving distinct character dialogue turns.
     */
    private fun coalesceNarrationUnits(
        units: List<RawUnit>,
        maxChunkChars: Int = MAX_COALESCED_CHUNK_CHARS
    ): List<RawUnit> {
        if (units.size <= 1) return units
        val merged = mutableListOf<RawUnit>()
        for (unit in units) {
            val prev = merged.lastOrNull()
            val canMerge = prev != null &&
                !prev.isDialogue &&
                !unit.isDialogue &&
                !isSceneTransition(unit.text) &&
                (prev.text.length + 1 + unit.text.length) <= maxChunkChars
            if (canMerge) {
                merged[merged.lastIndex] = prev.copy(
                    text = "${prev.text} ${unit.text}".trim(),
                    endOffset = max(prev.endOffset, unit.endOffset)
                )
            } else {
                merged += unit
            }
        }
        return merged
    }

    private fun coalesceAdjacentNarratorSegments(
        segments: List<NarrationSegment>,
        bedtimeMode: Boolean,
        maxChunkChars: Int = MAX_COALESCED_CHUNK_CHARS
    ): List<NarrationSegment> {
        if (segments.size <= 1) return segments
        val merged = mutableListOf<NarrationSegment>()
        for (seg in segments) {
            val prev = merged.lastOrNull()
            val canMerge = prev != null &&
                prev.speakerType == SpeakerType.NARRATOR &&
                seg.speakerType == SpeakerType.NARRATOR &&
                prev.sceneNumber == seg.sceneNumber &&
                (prev.text.length + 1 + seg.text.length) <= maxChunkChars
            if (canMerge) {
                merged[merged.lastIndex] = prev.copy(
                    text = "${prev.text} ${seg.text}".trim(),
                    endCharOffset = max(prev.endCharOffset, seg.endCharOffset),
                    emphasisWords = (prev.emphasisWords + seg.emphasisWords).distinctBy { it.lowercase() }.take(4),
                    pauseAfterMs = if (bedtimeMode) max(seg.pauseAfterMs, 650L) else seg.pauseAfterMs
                )
            } else {
                merged += seg.copy(segmentIndex = merged.size)
            }
        }
        return merged.mapIndexed { idx, seg ->
            seg.copy(
                segmentIndex = idx,
                pauseBeforeMs = if (idx == 0) seg.pauseBeforeMs.coerceAtMost(160L) else 0L
            )
        }
    }

    private fun countWords(text: String): Int =
        text.trim().split(Regex("\\s+")).count { it.isNotBlank() }

    internal fun buildCharacterCast(
        characters: List<String>,
        narratorId: NarratorPersonalityId
    ): List<CharacterVoiceProfile> {
        // Assign distinct prebuilt voices per character consistently across the whole story
        val usedVoices = mutableSetOf(narratorId.geminiPrebuiltVoice)
        val fallbackPool = listOf("Zephyr", "Leda", "Puck", "Charon", "Kore", "Aoede")
        return characters.distinct().map { rawName ->
            val archetype = classifyArchetype(rawName)
            val chosenVoice = if (archetype.geminiVoiceName !in usedVoices) {
                archetype.geminiVoiceName
            } else {
                fallbackPool.firstOrNull { it !in usedVoices } ?: archetype.geminiVoiceName
            }
            usedVoices += chosenVoice
            CharacterVoiceProfile(
                characterName = rawName,
                archetype = archetype,
                geminiVoiceName = chosenVoice,
                sarvamVoiceHint = archetype.sarvamVoiceHint,
                voiceNote = "${archetype.label} voice — ${archetype.voiceDirectionHint}",
                energyCap = if (archetype == CharacterArchetype.LION) 0.65f else 0.78f
            )
        }
    }

    private fun classifyArchetype(name: String): CharacterArchetype {
        val lower = name.lowercase()
        return when {
            "sparrow" in lower || "bird" in lower || "peacock" in lower || "crow" in lower || "चिड़िया" in lower || "मोर" in lower || "कौवा" in lower || "mittu" in lower -> CharacterArchetype.BIRD
            "rabbit" in lower || "bunny" in lower || "खरगोश" in lower -> CharacterArchetype.RABBIT
            "lion" in lower || "tiger" in lower || "शेर" in lower -> CharacterArchetype.LION
            "mama" in lower || "mother" in lower || "father" in lower || "grandfather" in lower || "dadi" in lower || "nani" in lower || "दादी" in lower || "postman" in lower -> CharacterArchetype.ELDER
            "teacher" in lower || "mentor" in lower || "शिक्षिका" in lower -> CharacterArchetype.TEACHER
            "sprite" in lower || "cloud" in lower || "raindrop" in lower || "sunny" in lower || "seedling" in lower -> CharacterArchetype.NATURE_SPRITE
            "cat" in lower || "बिल्ली" in lower || "moti" in lower || "neighbour" in lower || "classmate" in lower || "team" in lower || "club" in lower || "reader" in lower -> CharacterArchetype.FRIEND
            else -> CharacterArchetype.CHILD
        }
    }

    private fun matchCharacter(
        speakerName: String,
        cast: List<CharacterVoiceProfile>,
        castMap: Map<String, CharacterVoiceProfile>
    ): CharacterVoiceProfile? {
        if (speakerName.isBlank()) return null
        val lower = speakerName.lowercase()
        castMap[lower]?.let { return it }
        return cast.firstOrNull { profile ->
            val firstWord = profile.characterName.lowercase().substringBefore(" ")
            lower.contains(firstWord) || profile.characterName.lowercase().contains(lower)
        }
    }

    private fun inferSpeakerFromContext(
        contextBefore: String,
        dialogueText: String,
        cast: List<CharacterVoiceProfile>,
        castMap: Map<String, CharacterVoiceProfile>,
        previousSpeaker: String?
    ): CharacterVoiceProfile? {
        if (cast.isEmpty()) return null
        val ctx = contextBefore.lowercase()
        // Pick the character mentioned closest to the opening quote (handles "Neelu talked. Golu asked, '...'")
        val closestMatch = cast.mapNotNull { profile ->
            val full = profile.characterName.lowercase()
            val first = full.substringBefore(" ")
            val idxFull = ctx.lastIndexOf(full)
            val idxFirst = if (first.length >= 3) ctx.lastIndexOf(first) else -1
            val bestIdx = maxOf(idxFull, idxFirst)
            if (bestIdx >= 0) bestIdx to profile else null
        }.maxByOrNull { it.first }?.second
        if (closestMatch != null) return closestMatch

        // Common Hindi/English attributions
        if ("teacher" in ctx || "शिक्षिका" in ctx) {
            cast.firstOrNull { it.archetype == CharacterArchetype.TEACHER }?.let { return it }
        }
        if ("mama" in ctx || "grandfather" in ctx || "dad" in ctx || "dadi" in ctx) {
            cast.firstOrNull { it.archetype == CharacterArchetype.ELDER }?.let { return it }
        }
        // Fallback: alternate consistently if previous line had another speaker
        if (previousSpeaker != null) {
            cast.firstOrNull { it.characterName != previousSpeaker && it.characterName in dialogueText }?.let { return it }
        }
        return cast.firstOrNull()
    }

    private fun isSceneTransition(text: String): Boolean {
        val lower = text.trim().lowercase()
        val prefixOnly = listOf("soon ", "high in the", "above the")
        if (prefixOnly.any { lower.startsWith(it) }) return true
        return listOf(
            "the next day", "one day", "one evening", "that evening", "on the third morning",
            "two months later", "from that evening",
            "अगले दिन", "एक दिन", "एक शाम", "तीसरी सुबह", "दो महीने बाद", "उस दिन",
            "ek din", "ek shaam", "agle din", "teesri morning", "two months baad"
        ).any { lower.startsWith(it) }
    }

    internal fun inferEmotion(
        text: String,
        isFirst: Boolean,
        isLast: Boolean,
        isDialogue: Boolean
    ): StoryEmotion {
        val lower = text.lowercase()
        return when {
            isFirst -> StoryEmotion.WARM_OPENING
            isLast && listOf("realised", "realized", "proving", "learned", "learnt", "सीखा", "समझा", "samjha", "trust", "heard").any { it in lower } ->
                StoryEmotion.CALM_LESSON
            isLast -> StoryEmotion.WARM_ENDING
            listOf("!", "soared", "joyfully", "clapped", "bright", "ख़ुशी", "खुश", "awesome").any { it in lower } ->
                StoryEmotion.HAPPY
            listOf("?", "pucha", "पूछा", "asked", "wonder", "noticed", "curious").any { it in lower } ->
                StoryEmotion.CURIOUS
            listOf("shimmer", "rainbow", "cloud", "magic", "silver", "floated", "sky", "बादलों", "चमकते", "आकाश", "star").any { it in lower } ->
                StoryEmotion.WONDER
            listOf("flutter", "nervous", "घबरा", "tempting", "clashed", "disagreement", "quietly", "paused").any { it in lower } ->
                StoryEmotion.SUSPENSE
            listOf("funny", "laugh", "laughter", "smile", "मुस्कुरा", "हँसी").any { it in lower } ->
                StoryEmotion.FUNNY
            listOf("hungry", "difficult", "sad", "miss", "दिक्कत").any { it in lower } ->
                StoryEmotion.GENTLE_SAD
            listOf("flap", "swooped", "ran", "jumped", "कूद", "फड़फड़ा", "planted").any { it in lower } ->
                StoryEmotion.ACTION
            isDialogue -> StoryEmotion.CURIOUS
            else -> StoryEmotion.NARRATION
        }
    }

    private fun applyAgePace(basePace: Float, ageBand: String, bedtimeMode: Boolean): Float {
        val stage = CurriculumStageConfig.stageForBand(ageBand)
        val stageFactor = when (stage) {
            CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS -> 0.90f
            CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS -> 0.96f
            CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS -> 1.00f
            CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS -> 1.04f
        }
        val combined = basePace * stageFactor
        return if (bedtimeMode) min(combined, 0.86f).coerceIn(0.75f, 0.86f)
        else combined.coerceIn(0.78f, 1.12f)
    }

    private fun extractEmphasisWords(text: String): List<String> {
        val stop = setOf(
            "the", "and", "that", "with", "from", "into", "when", "they", "their", "this", "have",
            "were", "said", "about", "there", "would", "could", "एक", "और", "था", "थी", "में", "पर", "के", "की", "को", "से", "ने"
        )
        return text
            .split(Regex("[\\s,.;:!?।\"'“”‘’—-]+"))
            .map { it.trim() }
            .filter { it.length >= 5 && it.lowercase() !in stop }
            .distinctBy { it.lowercase() }
            .take(3)
    }

    private fun estimateDurationSeconds(segments: List<NarrationSegment>): Int {
        val words = segments.sumOf { it.text.split(Regex("\\s+")).count { w -> w.isNotBlank() } }
        val avgPace = segments.map { it.paceMultiplier }.average().takeIf { !it.isNaN() } ?: 0.95
        val speechSeconds = (words / (2.2 * avgPace))
        val pauseSeconds = segments.sumOf { it.pauseBeforeMs + it.pauseAfterMs } / 1000.0
        return max(3, (speechSeconds + pauseSeconds).roundToInt())
    }
}
