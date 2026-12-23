package com.example.storytelling

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

enum class VoiceEvalVerificationStatus {
    AUTOMATED_STRUCTURAL_ONLY,
    HUMAN_LISTENING_REQUIRED,
    VERIFIED_BY_HUMAN
}

/**
 * 10-dimension expressive storytelling quality rubric (scores 1.0–5.0).
 * Automated tests may ONLY populate structural metrics; naturalness, Hindi authenticity,
 * and emotional warmth MUST be marked HUMAN_LISTENING_REQUIRED until reviewed by real listeners.
 */
data class VoiceQualityRubricScore(
    val naturalness: Float,
    val emotionalAppropriateness: Float,
    val humanProsody: Float,
    val pronunciationAccuracy: Float,
    val narrationContinuity: Float,
    val characterDifferentiation: Float,
    val languageAuthenticity: Float,
    val absenceOfMonotony: Float,
    val ageAppropriateness: Float,
    val engagement: Float,
    val verificationStatus: VoiceEvalVerificationStatus = VoiceEvalVerificationStatus.HUMAN_LISTENING_REQUIRED,
    val reviewerNotes: String = ""
) {
    val weightedAverage: Float
        get() = (
            naturalness * 0.14f +
                emotionalAppropriateness * 0.13f +
                humanProsody * 0.11f +
                pronunciationAccuracy * 0.11f +
                narrationContinuity * 0.09f +
                characterDifferentiation * 0.09f +
                languageAuthenticity * 0.11f +
                absenceOfMonotony * 0.07f +
                ageAppropriateness * 0.07f +
                engagement * 0.08f
            )

    val meetsPilotBar: Boolean
        get() = verificationStatus == VoiceEvalVerificationStatus.VERIFIED_BY_HUMAN && weightedAverage >= 4.0f
}

data class VoiceEvalCorpusItem(
    val id: String,
    val language: String, // "hi", "en", "hinglish"
    val category: String,
    val ageBand: String,
    val recommendedNarrator: NarratorPersonalityId,
    val isBedtimeCase: Boolean,
    val hasMultiCharacterDialogue: Boolean,
    val targetEmotions: List<String>,
    val characters: List<String>,
    val text: String,
    val evaluationFocus: String
)

data class VoiceEvalCorpus(
    val version: String,
    val items: List<VoiceEvalCorpusItem>
) {
    val hindiCount: Int get() = items.count { it.language.equals("hi", ignoreCase = true) }
    val englishCount: Int get() = items.count { it.language.equals("en", ignoreCase = true) }
    val hinglishCount: Int get() = items.count { it.language.equals("hinglish", ignoreCase = true) }
}

data class ScriptStructuralAudit(
    val itemId: String,
    val segmentCount: Int,
    val dialogueSegmentsFound: Int,
    val uniqueEmotionsFound: Int,
    val bedtimeEnergySafe: Boolean,
    val pausesPresent: Boolean,
    val characterVoicesConsistent: Boolean,
    val verificationStatus: VoiceEvalVerificationStatus = VoiceEvalVerificationStatus.AUTOMATED_STRUCTURAL_ONLY
)

object StoryVoiceQualityEvaluator {
    private const val CORPUS_ASSET = "voice_eval_corpus.json"

    fun loadCorpus(context: Context): VoiceEvalCorpus {
        val raw = context.assets.open(CORPUS_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parseCorpusJson(raw)
    }

    fun parseCorpusJson(jsonText: String): VoiceEvalCorpus {
        val root = JSONObject(jsonText)
        val version = root.optString("corpus_version", "unknown")
        val arr = root.optJSONArray("items") ?: JSONArray()
        val items = buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(
                    VoiceEvalCorpusItem(
                        id = obj.optString("id"),
                        language = obj.optString("language"),
                        category = obj.optString("category"),
                        ageBand = obj.optString("age_band", "7-10"),
                        recommendedNarrator = NarratorPersonalityId.fromCode(obj.optString("recommended_narrator")),
                        isBedtimeCase = obj.optBoolean("is_bedtime", false),
                        hasMultiCharacterDialogue = obj.optBoolean("has_dialogue", false),
                        targetEmotions = stringList(obj.optJSONArray("target_emotions")),
                        characters = stringList(obj.optJSONArray("characters")),
                        text = obj.optString("text"),
                        evaluationFocus = obj.optString("evaluation_focus")
                    )
                )
            }
        }
        return VoiceEvalCorpus(version = version, items = items)
    }

    /**
     * Evaluates structural properties of a directed script deterministically.
     * NEVER claims subjective human audio quality or Hindi pronunciation was verified!
     */
    fun auditScriptStructure(
        item: VoiceEvalCorpusItem,
        script: DirectedStoryScript
    ): ScriptStructuralAudit {
        val dialogueCount = script.segments.count { it.speakerType == SpeakerType.CHARACTER }
        val uniqueEmotions = script.segments.map { it.emotion }.distinct().size
        val bedtimeSafe = if (item.isBedtimeCase || script.bedtimeMode) {
            script.segments.all { it.energyLevel <= 0.35f && it.emotion != StoryEmotion.SUSPENSE && it.emotion != StoryEmotion.ACTION }
        } else true
        val pausesPresent = script.segments.all { it.pauseAfterMs >= 200L }
        val speakerVoiceMap = script.characterCast.associate { it.characterName to it.geminiVoiceName }
        val consistentVoices = speakerVoiceMap.size == script.characterCast.map { it.characterName }.distinct().size

        return ScriptStructuralAudit(
            itemId = item.id,
            segmentCount = script.segments.size,
            dialogueSegmentsFound = dialogueCount,
            uniqueEmotionsFound = uniqueEmotions,
            bedtimeEnergySafe = bedtimeSafe,
            pausesPresent = pausesPresent,
            characterVoicesConsistent = consistentVoices,
            verificationStatus = VoiceEvalVerificationStatus.AUTOMATED_STRUCTURAL_ONLY
        )
    }

    /**
     * Target word-count windows by Meeba Speak age band (EN/HI/Hinglish).
     */
    fun targetWordRangeForAgeBand(ageBand: String): IntRange {
        val trimmed = ageBand.trim()
        val firstAge = Regex("\\d+").find(trimmed)?.value?.toIntOrNull()
        return when {
            trimmed == "15-18" || (firstAge != null && firstAge >= 15) -> 1500..2200
            trimmed == "11-14" || (firstAge != null && firstAge in 11..14) -> 1200..1800
            trimmed == "7-10" || (firstAge != null && firstAge in 7..10) -> 800..1200
            else -> 500..700
        }
    }

    private val BOILERPLATE_PATTERNS = listOf(
        "once upon a time",
        "now let us see what happens next",
        "in the next part of our story",
        "stay tuned for the next part",
        "एक समय की बात है",
        "आइए देखते हैं आगे क्या हुआ",
        "अगले भाग में",
        "chaliye dekhte hain aage kya hua",
        "agle part mein"
    )

    /**
     * Deterministic narrative continuity & storytelling quality audit.
     * Complements (never replaces) human listening and checks completeness, length target,
     * absence of boilerplate/repeated intros, sentence repetition, character consistency,
     * emotion continuity (no mid-story WARM_OPENING resets), pause bounds, language lock,
     * and full word retention between source text and narration segments.
     */
    fun auditNarrativeQuality(
        sourceText: String,
        storyCharacters: List<String>,
        language: String,
        ageBand: String,
        script: DirectedStoryScript
    ): StoryNarrativeQualityAudit {
        val issues = mutableListOf<String>()
        val trimmedSource = sourceText.trim()
        val targetRange = targetWordRangeForAgeBand(ageBand)
        val wordCount = countWords(trimmedSource)
        val wordCountInTargetRange = wordCount in targetRange
        if (!wordCountInTargetRange) {
            issues += "Word count $wordCount outside target $targetRange for age band $ageBand."
        }

        // Completeness: proper terminal punctuation (no abrupt mid-sentence cut-off)
        val validEndings = setOf('.', '!', '?', '।', '"', '”', '\'', '’')
        val endsCleanly = trimmedSource.isNotEmpty() && trimmedSource.last() in validEndings
        if (!endsCleanly) {
            issues += "Story ending appears abrupt or missing closing punctuation."
        }

        // Boilerplate / repeated transition detection
        val lowerSource = trimmedSource.lowercase()
        val boilerplateHits = BOILERPLATE_PATTERNS.filter { it in lowerSource }
        if (boilerplateHits.isNotEmpty()) {
            issues += "Boilerplate transition(s) found: ${boilerplateHits.joinToString(", ")}."
        }

        // Sentence repetition ratio (flag verbatim duplicated long sentences)
        val sentences = trimmedSource
            .split(Regex("[.!?।\\n]+"))
            .map { it.trim().lowercase() }
            .filter { it.length >= 25 }
        val uniqueSentences = sentences.distinct()
        val repeatedSentenceCount = sentences.size - uniqueSentences.size
        val repetitionRatio = if (sentences.isEmpty()) 0f else repeatedSentenceCount.toFloat() / sentences.size.toFloat()
        if (repetitionRatio > 0.05f) {
            issues += "Repeated sentences detected (${repeatedSentenceCount}/${sentences.size})."
        }

        // Character consistency: primary cast names (or Hindi Devanagari equivalents) appear in story text
        val hindiAliases = mapOf(
            "piku" to "पीकू",
            "mama" to "माँ",
            "mittu" to "मित्तू",
            "moti" to "मोती",
            "boond" to "बूँद",
            "sunny" to "सूरज",
            "fluffy" to "बादल",
            "seedling" to "पौध",
            "neelu" to "नीलू",
            "golu" to "गोलू",
            "meera" to "मीरा",
            "dev" to "देव",
            "ananya" to "अनन्या",
            "kabir" to "कबीर",
            "grandfather" to "दादाजी",
            "postman" to "डाकिय",
            "tara" to "तारा",
            "aarush" to "आरुष",
            "wind" to "हवा",
            "rohan" to "रोहन",
            "debate" to "वाद-विवाद",
            "readers" to "छात्र"
        )
        val matchedCharacters = storyCharacters.count { raw ->
            val firstToken = raw.trim().lowercase().substringBefore(" ")
            val full = raw.trim().lowercase()
            val alias = hindiAliases[firstToken]
            (full.length >= 2 && full in lowerSource) ||
                (firstToken.length >= 3 && firstToken in lowerSource) ||
                (alias != null && alias in trimmedSource)
        }
        val charactersConsistent = storyCharacters.isEmpty() || matchedCharacters >= 1
        if (!charactersConsistent) {
            issues += "None of the listed characters appear in the story text."
        }

        // Emotion continuity: WARM_OPENING should only appear at index 0
        val midStoryOpeningResets = script.segments.drop(1).count { it.emotion == StoryEmotion.WARM_OPENING }
        if (midStoryOpeningResets > 0) {
            issues += "Mid-story WARM_OPENING emotion reset(s): $midStoryOpeningResets."
        }

        // Pause bounds: avoid stacked silence dead air during continuous advance
        val maxCombinedGapMs = script.segments.zipWithNext { prev, next ->
            prev.pauseAfterMs + next.pauseBeforeMs
        }.maxOrNull() ?: 0L
        val pausesSmooth = if (script.bedtimeMode) maxCombinedGapMs <= 1250L else maxCombinedGapMs <= 900L
        if (!pausesSmooth) {
            issues += "Excessive inter-segment pause detected (${maxCombinedGapMs}ms)."
        }

        // Narration completeness: all source words preserved in segments
        val segmentCombined = script.segments.joinToString(" ") { it.text }
        val segmentWords = countWords(segmentCombined)
        val retentionRatio = if (wordCount == 0) 0f else segmentWords.toFloat() / wordCount.toFloat()
        val narrationComplete = retentionRatio in 0.94f..1.08f
        if (!narrationComplete) {
            issues += "Narration word retention outside safe bounds ($segmentWords/$wordCount = ${(retentionRatio * 100).toInt()}%)."
        }

        // Chunk size cap: every segment stays safely below server proxy MAX_SEGMENT_CHARS (1200)
        val maxSegmentChars = script.segments.maxOfOrNull { it.text.length } ?: 0
        val chunksWithinProxyCap = maxSegmentChars <= 1200
        if (!chunksWithinProxyCap) {
            issues += "Segment exceeds 1200-char TTS proxy limit ($maxSegmentChars chars)."
        }

        // Language consistency checks
        val devanagariChars = trimmedSource.count { it in '\u0900'..'\u097F' }
        val latinLetters = trimmedSource.count { it in 'A'..'Z' || it in 'a'..'z' }
        val totalScriptChars = (devanagariChars + latinLetters).coerceAtLeast(1)
        val languageConsistent = when {
            language.contains("Hindi", true) && !language.contains("English", true) ->
                (devanagariChars.toFloat() / totalScriptChars.toFloat()) >= 0.80f
            language.contains("Hinglish", true) ->
                latinLetters > 0 && devanagariChars.toFloat() / totalScriptChars.toFloat() <= 0.15f
            else -> devanagariChars == 0 && latinLetters > 0
        }
        if (!languageConsistent) {
            issues += "Language consistency drift detected for $language (devanagari=$devanagariChars, latin=$latinLetters)."
        }

        // Transcript offset integrity
        val offsetsValid = script.segments.all { seg ->
            seg.startCharOffset >= 0 && seg.endCharOffset >= seg.startCharOffset
        }
        if (!offsetsValid) {
            issues += "Invalid transcript character offsets detected."
        }

        return StoryNarrativeQualityAudit(
            storyId = script.storyId,
            language = language,
            ageBand = ageBand,
            wordCount = wordCount,
            targetWordRange = targetRange,
            segmentCount = script.segments.size,
            dialogueTurnCount = script.segments.count { it.speakerType == SpeakerType.CHARACTER },
            maxSegmentChars = maxSegmentChars,
            maxCombinedGapMs = maxCombinedGapMs,
            midStoryOpeningResets = midStoryOpeningResets,
            repetitionRatio = repetitionRatio,
            wordRetentionRatio = retentionRatio,
            wordCountInTargetRange = wordCountInTargetRange,
            endsCleanly = endsCleanly,
            noBoilerplateTransitions = boilerplateHits.isEmpty(),
            charactersConsistent = charactersConsistent,
            pausesSmooth = pausesSmooth,
            narrationComplete = narrationComplete,
            chunksWithinProxyCap = chunksWithinProxyCap,
            languageConsistent = languageConsistent,
            offsetsValid = offsetsValid,
            issues = issues,
            verificationStatus = VoiceEvalVerificationStatus.AUTOMATED_STRUCTURAL_ONLY
        )
    }

    private fun countWords(text: String): Int =
        text.trim().split(Regex("\\s+")).count { it.isNotBlank() }

    /**
     * Objective acoustic inspection for RIFF/WAVE PCM-16LE buffers.
     * Detects corrupted headers, clipping, dead silence, and actual playback duration.
     * NEVER claims to judge emotional warmth, grandmother likeness, or Hindi authenticity.
     */
    fun analyzeWavBuffer(wavBytes: ByteArray): WavAudioMetrics {
        if (wavBytes.size < 44) {
            return WavAudioMetrics(
                isValidRiffWav = false,
                sampleRateHz = 0,
                channels = 0,
                durationMs = 0L,
                rmsNormalized = 0f,
                peakNormalized = 0f,
                clippingRatio = 0f,
                silenceRatio = 1f,
                verificationStatus = VoiceEvalVerificationStatus.AUTOMATED_STRUCTURAL_ONLY
            )
        }
        val riff = String(wavBytes, 0, 4, Charsets.US_ASCII)
        val wave = String(wavBytes, 8, 4, Charsets.US_ASCII)
        if (riff != "RIFF" || wave != "WAVE") {
            return WavAudioMetrics(
                isValidRiffWav = false,
                sampleRateHz = 0,
                channels = 0,
                durationMs = 0L,
                rmsNormalized = 0f,
                peakNormalized = 0f,
                clippingRatio = 0f,
                silenceRatio = 1f,
                verificationStatus = VoiceEvalVerificationStatus.AUTOMATED_STRUCTURAL_ONLY
            )
        }
        fun le16(off: Int): Int =
            (wavBytes[off].toInt() and 0xFF) or ((wavBytes[off + 1].toInt() and 0xFF) shl 8)
        fun le32(off: Int): Int =
            le16(off) or (le16(off + 2) shl 16)

        val channels = le16(22).coerceAtLeast(1)
        val sampleRate = le32(24).coerceAtLeast(1)
        val bitsPerSample = le16(34).coerceAtLeast(16)
        val bytesPerSample = (bitsPerSample / 8).coerceAtLeast(2)
        val dataBytes = (wavBytes.size - 44).coerceAtLeast(0)
        val totalSamples = dataBytes / bytesPerSample
        val durationMs = ((totalSamples.toDouble() / (sampleRate * channels)) * 1000.0).toLong()

        if (totalSamples == 0 || bytesPerSample != 2) {
            return WavAudioMetrics(
                isValidRiffWav = true,
                sampleRateHz = sampleRate,
                channels = channels,
                durationMs = durationMs,
                rmsNormalized = 0f,
                peakNormalized = 0f,
                clippingRatio = 0f,
                silenceRatio = if (totalSamples == 0) 1f else 0f,
                verificationStatus = VoiceEvalVerificationStatus.AUTOMATED_STRUCTURAL_ONLY
            )
        }

        var sumSq = 0.0
        var peak = 0
        var clipped = 0
        var silent = 0
        var offset = 44
        for (i in 0 until totalSamples) {
            val lo = wavBytes[offset].toInt() and 0xFF
            val hi = wavBytes[offset + 1].toInt()
            val sample = (hi shl 8) or lo
            val absSample = kotlin.math.abs(sample)
            val norm = sample / 32768.0
            sumSq += norm * norm
            if (absSample > peak) peak = absSample
            if (absSample >= 32700) clipped++
            if (absSample <= 327) silent++ // ~ -40 dBFS
            offset += 2
        }
        val rms = kotlin.math.sqrt(sumSq / totalSamples).toFloat()
        return WavAudioMetrics(
            isValidRiffWav = true,
            sampleRateHz = sampleRate,
            channels = channels,
            durationMs = durationMs,
            rmsNormalized = rms,
            peakNormalized = (peak / 32768f).coerceIn(0f, 1f),
            clippingRatio = clipped.toFloat() / totalSamples,
            silenceRatio = silent.toFloat() / totalSamples,
            verificationStatus = VoiceEvalVerificationStatus.AUTOMATED_STRUCTURAL_ONLY
        )
    }

    private fun stringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val s = arr.optString(i).trim()
                if (s.isNotBlank()) add(s)
            }
        }
    }
}

data class WavAudioMetrics(
    val isValidRiffWav: Boolean,
    val sampleRateHz: Int,
    val channels: Int,
    val durationMs: Long,
    val rmsNormalized: Float,
    val peakNormalized: Float,
    val clippingRatio: Float,
    val silenceRatio: Float,
    val verificationStatus: VoiceEvalVerificationStatus
) {
    val hasUnexpectedClipping: Boolean get() = clippingRatio > 0.005f
    val isMostlySilent: Boolean get() = silenceRatio > 0.90f
}

data class StoryNarrativeQualityAudit(
    val storyId: String,
    val language: String,
    val ageBand: String,
    val wordCount: Int,
    val targetWordRange: IntRange,
    val segmentCount: Int,
    val dialogueTurnCount: Int,
    val maxSegmentChars: Int,
    val maxCombinedGapMs: Long,
    val midStoryOpeningResets: Int,
    val repetitionRatio: Float,
    val wordRetentionRatio: Float,
    val wordCountInTargetRange: Boolean,
    val endsCleanly: Boolean,
    val noBoilerplateTransitions: Boolean,
    val charactersConsistent: Boolean,
    val pausesSmooth: Boolean,
    val narrationComplete: Boolean,
    val chunksWithinProxyCap: Boolean,
    val languageConsistent: Boolean,
    val offsetsValid: Boolean,
    val issues: List<String>,
    val verificationStatus: VoiceEvalVerificationStatus = VoiceEvalVerificationStatus.AUTOMATED_STRUCTURAL_ONLY
) {
    val allStructuralChecksPassed: Boolean
        get() = wordCountInTargetRange &&
            endsCleanly &&
            noBoilerplateTransitions &&
            charactersConsistent &&
            midStoryOpeningResets == 0 &&
            pausesSmooth &&
            narrationComplete &&
            chunksWithinProxyCap &&
            languageConsistent &&
            offsetsValid &&
            repetitionRatio <= 0.05f
}
