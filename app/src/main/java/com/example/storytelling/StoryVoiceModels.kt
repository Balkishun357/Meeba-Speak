package com.example.storytelling

import com.example.data.CurriculumStageConfig

/**
 * Four fictional AI storytelling personalities for Meeba Story World.
 *
 * DISCLOSURE: All four personalities are fictional AI narrators crafted for
 * children's storytelling. They never clone, impersonate, or claim to be a
 * child's real grandmother, relative, or living person.
 */
enum class NarratorPersonalityId(
    val code: String,
    val displayName: String,
    val displayNameHindi: String,
    val shortTagline: String,
    val shortTaglineHindi: String,
    val voiceStyleInstruction: String,
    val geminiPrebuiltVoice: String,
    val sarvamVoiceHint: String,
    val chirp3VoiceHintHi: String,
    val chirp3VoiceHintEn: String,
    val recommendedForBedtime: Boolean,
    val defaultWarmthLevel: Float,
    val defaultEnergyLevel: Float,
    val defaultPaceMultiplier: Float,
    val fallbackRate: Float,
    val fallbackPitch: Float,
    val bestForAges: String
) {
    DADI(
        code = "DADI",
        displayName = "Dadi",
        displayNameHindi = "दादी",
        shortTagline = "Warm, loving Indian grandmother-style storyteller",
        shortTaglineHindi = "स्नेही और अपनत्व भरी कहानी सुनाने वाली शैली",
        voiceStyleInstruction = "Narrate as a warm, loving, patient fictional Indian grandmother (Dadi) telling a story at home. " +
            "Use gentle affection, natural breathing pauses, soft smiles in the voice, slight wonder on surprises, " +
            "and comforting rhythm without sounding exaggerated, cartoonish, or rushed. Never shout.",
        geminiPrebuiltVoice = "Aoede",
        sarvamVoiceHint = "kavitha",
        chirp3VoiceHintHi = "hi-IN-Chirp3-HD-Aoede",
        chirp3VoiceHintEn = "en-IN-Chirp3-HD-Aoede",
        recommendedForBedtime = true,
        defaultWarmthLevel = 0.95f,
        defaultEnergyLevel = 0.50f,
        defaultPaceMultiplier = 0.90f,
        fallbackRate = 0.88f,
        fallbackPitch = 0.96f,
        bestForAges = "4–12"
    ),
    NANI(
        code = "NANI",
        displayName = "Nani",
        displayNameHindi = "नानी",
        shortTagline = "Gentle, soothing storyteller for folk tales & bedtime",
        shortTaglineHindi = "लोककथाओं और सोने से पहले की शांत कहानियों के लिए",
        voiceStyleInstruction = "Narrate as a gentle, soothing, imaginative fictional Indian grandmother (Nani) sharing " +
            "a folk tale or bedtime story. Keep the tone tender, melodic, unhurried, and reassuring, with slightly " +
            "longer reflective pauses before morals and soft calm endings.",
        geminiPrebuiltVoice = "Leda",
        sarvamVoiceHint = "roopa",
        chirp3VoiceHintHi = "hi-IN-Chirp3-HD-Leda",
        chirp3VoiceHintEn = "en-IN-Chirp3-HD-Leda",
        recommendedForBedtime = true,
        defaultWarmthLevel = 0.98f,
        defaultEnergyLevel = 0.36f,
        defaultPaceMultiplier = 0.86f,
        fallbackRate = 0.84f,
        fallbackPitch = 0.98f,
        bestForAges = "4–14"
    ),
    STORY_MASTER(
        code = "STORY_MASTER",
        displayName = "Story Master",
        displayNameHindi = "स्टोरी मास्टर",
        shortTagline = "Expressive, clear narrator for adventure & science",
        shortTaglineHindi = "रोमांच और विज्ञान की कहानियों के लिए स्पष्ट और जीवंत",
        voiceStyleInstruction = "Narrate as an engaging, articulate fictional Indian stage storyteller guiding curious " +
            "young listeners through adventure, science, or leadership stories. Balance clarity with genuine curiosity " +
            "and crisp phrasing so older children and teens enjoy listening without feeling talked down to.",
        geminiPrebuiltVoice = "Puck",
        sarvamVoiceHint = "shubh",
        chirp3VoiceHintHi = "hi-IN-Chirp3-HD-Puck",
        chirp3VoiceHintEn = "en-IN-Chirp3-HD-Puck",
        recommendedForBedtime = false,
        defaultWarmthLevel = 0.72f,
        defaultEnergyLevel = 0.72f,
        defaultPaceMultiplier = 0.98f,
        fallbackRate = 0.96f,
        fallbackPitch = 1.0f,
        bestForAges = "7–18"
    ),
    MAGIC_STORYTELLER(
        code = "MAGIC_STORYTELLER",
        displayName = "Magic Storyteller",
        displayNameHindi = "मैजिक स्टोरीटेलर",
        shortTagline = "Playful voice of wonder for imagination & fantasy",
        shortTaglineHindi = "कल्पना और जादुई दुनिया की चंचल कहानियों के लिए",
        voiceStyleInstruction = "Narrate as a playful, wonder-filled fictional storyteller opening a world of imagination. " +
            "Use gentle sparkle, bright curiosity, light humor, and smooth pacing. Keep voices safe, kind, and never " +
            "scary or shrill.",
        geminiPrebuiltVoice = "Zephyr",
        sarvamVoiceHint = "simran",
        chirp3VoiceHintHi = "hi-IN-Chirp3-HD-Zephyr",
        chirp3VoiceHintEn = "en-IN-Chirp3-HD-Zephyr",
        recommendedForBedtime = false,
        defaultWarmthLevel = 0.85f,
        defaultEnergyLevel = 0.78f,
        defaultPaceMultiplier = 0.94f,
        fallbackRate = 0.92f,
        fallbackPitch = 1.04f,
        bestForAges = "4–12"
    );

    companion object {
        const val AI_PERSONA_DISCLOSURE =
            "Fictional AI storyteller persona — never a real person or voice clone."
        const val AI_PERSONA_DISCLOSURE_HI =
            "यह एक काल्पनिक AI कथावाचक शैली है — किसी वास्तविक व्यक्ति की आवाज़ नहीं।"

        fun fromCode(raw: String?): NarratorPersonalityId =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: DADI

        fun defaultForStage(
            stage: CurriculumStageConfig.CurriculumStage,
            bedtime: Boolean = false
        ): NarratorPersonalityId = when {
            bedtime -> NANI
            stage == CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS -> DADI
            stage == CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS -> DADI
            stage == CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS -> STORY_MASTER
            stage == CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS -> STORY_MASTER
            else -> DADI
        }
    }
}

/**
 * Rich emotional & delivery states directed per segment by StoryDirectorEngine.
 * Note: true emotional rendering requires a neural TTS engine (e.g., Gemini TTS / Sarvam / Chirp 3).
 * Android on-device TTS only approximates basic pauses cleanly and is ALWAYS disclosed honestly.
 */
enum class StoryEmotion(
    val label: String,
    val labelHindi: String,
    val directorPromptCue: String,
    val defaultEnergy: Float,
    val defaultPauseBeforeMs: Long,
    val defaultPauseAfterMs: Long,
    val bedtimeSafeReplacement: String? = null
) {
    WARM_OPENING(
        label = "Warm Opening",
        labelHindi = "मधुर शुरुआत",
        directorPromptCue = "warm, inviting, gentle smile in voice",
        defaultEnergy = 0.45f,
        defaultPauseBeforeMs = 120L,
        defaultPauseAfterMs = 320L
    ),
    NARRATION(
        label = "Story Flow",
        labelHindi = "सहज कथावाचन",
        directorPromptCue = "steady, natural, warm storytelling continuation without restarting like a fresh opening",
        defaultEnergy = 0.44f,
        defaultPauseBeforeMs = 0L,
        defaultPauseAfterMs = 280L
    ),
    CURIOUS(
        label = "Curious",
        labelHindi = "जिज्ञासु",
        directorPromptCue = "lightly intrigued, inviting the child to wonder what happens next",
        defaultEnergy = 0.56f,
        defaultPauseBeforeMs = 0L,
        defaultPauseAfterMs = 320L
    ),
    HAPPY(
        label = "Happy",
        labelHindi = "खुश",
        directorPromptCue = "bright, joyful, warm chuckle energy without shouting",
        defaultEnergy = 0.68f,
        defaultPauseBeforeMs = 0L,
        defaultPauseAfterMs = 280L
    ),
    WONDER(
        label = "Wonder",
        labelHindi = "विस्मय",
        directorPromptCue = "soft awe, wide-eyed gentle wonder, slow breathing",
        defaultEnergy = 0.54f,
        defaultPauseBeforeMs = 0L,
        defaultPauseAfterMs = 360L
    ),
    SUSPENSE(
        label = "Gentle Suspense",
        labelHindi = "हल्का रोमांच",
        directorPromptCue = "soft hushed anticipation, slightly slower, never scary for children",
        defaultEnergy = 0.42f,
        defaultPauseBeforeMs = 80L,
        defaultPauseAfterMs = 420L,
        bedtimeSafeReplacement = "CALM_LESSON"
    ),
    FUNNY(
        label = "Playful",
        labelHindi = "मज़ेदार",
        directorPromptCue = "light, teasing warmth, gentle playful twinkle",
        defaultEnergy = 0.64f,
        defaultPauseBeforeMs = 0L,
        defaultPauseAfterMs = 280L,
        bedtimeSafeReplacement = "HAPPY"
    ),
    GENTLE_SAD(
        label = "Tender",
        labelHindi = "कोमल",
        directorPromptCue = "soft empathy, slow comforting warmth, never harsh or frightening",
        defaultEnergy = 0.30f,
        defaultPauseBeforeMs = 80L,
        defaultPauseAfterMs = 420L
    ),
    ACTION(
        label = "Lively",
        labelHindi = "चंचल गति",
        directorPromptCue = "animated clear movement, crisp rhythm, strictly controlled volume",
        defaultEnergy = 0.72f,
        defaultPauseBeforeMs = 0L,
        defaultPauseAfterMs = 240L,
        bedtimeSafeReplacement = "CURIOUS"
    ),
    CALM_LESSON(
        label = "Thoughtful",
        labelHindi = "समझदारी भरा",
        directorPromptCue = "calm reflective wisdom, slightly slower before the lesson",
        defaultEnergy = 0.36f,
        defaultPauseBeforeMs = 80L,
        defaultPauseAfterMs = 450L
    ),
    WARM_ENDING(
        label = "Warm Ending",
        labelHindi = "सुखद अंत",
        directorPromptCue = "soft settling warmth, unhurried smile, comforting closure",
        defaultEnergy = 0.32f,
        defaultPauseBeforeMs = 80L,
        defaultPauseAfterMs = 680L
    ),
    BEDTIME_SOOTHING(
        label = "Bedtime Calm",
        labelHindi = "शांत लोरी-सा स्वर",
        directorPromptCue = "very gentle, hushed warm bedtime cadence, smooth low volume, slow steady breaths",
        defaultEnergy = 0.22f,
        defaultPauseBeforeMs = 120L,
        defaultPauseAfterMs = 700L
    );

    fun resolveForBedtime(isBedtime: Boolean): StoryEmotion {
        if (!isBedtime) return this
        return when (this) {
            SUSPENSE, ACTION, FUNNY -> BEDTIME_SOOTHING
            HAPPY, WONDER -> NARRATION
            else -> if (defaultEnergy > 0.36f) BEDTIME_SOOTHING else this
        }
    }

    companion object {
        fun fromName(raw: String?): StoryEmotion =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: NARRATION
    }
}

enum class SpeakerType {
    NARRATOR,
    CHARACTER
}

enum class CharacterArchetype(
    val label: String,
    val voiceDirectionHint: String,
    val geminiVoiceName: String,
    val sarvamVoiceHint: String
) {
    NARRATOR("Narrator", "storyteller's main voice", "Aoede", "kavitha"),
    BIRD("Bird", "light, bright, gentle chirpy warmth", "Zephyr", "priya"),
    RABBIT("Rabbit", "soft, curious, wise gentle voice", "Leda", "roopa"),
    LION("Lion", "steady, deep, kind reassuring voice (never scary)", "Charon", "ratan"),
    CHILD("Child", "cheerful, sincere, young friendly tone", "Puck", "ishita"),
    ELDER("Elder / Parent", "warm, calm, reassuring elder tone", "Kore", "kavitha"),
    TEACHER("Teacher", "clear, encouraging, patient guide", "Kore", "pooja"),
    NATURE_SPRITE("Nature / Sprite", "airy, soft wonder, melodic whisper", "Zephyr", "simran"),
    FRIEND("Friend", "friendly, natural, conversational", "Puck", "rahul")
}

data class CharacterVoiceProfile(
    val characterName: String,
    val archetype: CharacterArchetype,
    val geminiVoiceName: String,
    val sarvamVoiceHint: String,
    val voiceNote: String,
    val energyCap: Float = 0.78f
)

/**
 * Single directed narration unit ready for TTS synthesis and synchronized UI highlighting.
 */
data class NarrationSegment(
    val segmentIndex: Int,
    val sceneNumber: Int,
    val speakerName: String,
    val speakerType: SpeakerType,
    val characterArchetype: CharacterArchetype,
    val text: String,
    val emotion: StoryEmotion,
    val energyLevel: Float,
    val paceMultiplier: Float,
    val emphasisWords: List<String>,
    val pauseBeforeMs: Long,
    val pauseAfterMs: Long,
    val transitionCue: String? = null,
    val illustrationAssetKey: String? = null,
    val directionNote: String = "",
    val startCharOffset: Int = 0,
    val endCharOffset: Int = text.length,
    val sceneTitle: String = ""
) {
    /** Builds the plain-language style instruction consumed by Gemini TTS. */
    fun toGeminiStylePrompt(
        narrator: NarratorPersonalityId,
        language: String,
        bedtimeMode: Boolean,
        isStoryOpening: Boolean = (segmentIndex == 0),
        isStoryEnding: Boolean = false
    ): String {
        val roleCue = if (speakerType == SpeakerType.NARRATOR) {
            if (isStoryOpening) {
                narrator.voiceStyleInstruction
            } else {
                "Same fictional narrator voice (${narrator.displayName})."
            }
        } else {
            "Speak gently as the character \"$speakerName\" (${characterArchetype.voiceDirectionHint}) continuing naturally inside the story narrated by ${narrator.displayName}."
        }
        val continuityCue = when {
            isStoryOpening -> "Open the story gently and invite the listener in."
            isStoryEnding -> "Continue seamlessly in the same voice and gently settle the final lines with warm closure."
            else -> "Continue seamlessly from the previous line in the exact same voice, warmth, and steady narrative rhythm — do NOT restart with a fresh opening greeting or dramatic reset."
        }
        val emotionCue = emotion.resolveForBedtime(bedtimeMode).directorPromptCue
        val bedtimeCue = if (bedtimeMode) {
            "BEDTIME MODE: soft low energy, no sudden volume spikes, soothing pauses, slow unhurried cadence."
        } else {
            "Keep volume comfortable and safe for young ears; never shout."
        }
        val langCue = when {
            language.contains("Hinglish", true) -> "Pronounce natural Hindi-English code-switched words smoothly like an Indian speaker without switching fully to formal English or formal Hindi."
            language.contains("Hindi", true) && !language.contains("English", true) -> "Speak authentic natural Hindi (Devanagari) with clear Indian pronunciation; stay strictly in Hindi."
            else -> "Speak warm Indian English (en-IN) with natural Indian pronunciation of names and places; stay strictly in English."
        }
        val emphasisCue = if (emphasisWords.isNotEmpty()) {
            "Lightly emphasize: ${emphasisWords.take(4).joinToString(", ")}."
        } else ""
        return listOf(roleCue, continuityCue, "Emotion: $emotionCue.", langCue, bedtimeCue, emphasisCue)
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }
}

enum class ScriptSource(val label: String) {
    AI_DIRECTOR("AI Story Director (Gemini)"),
    DETERMINISTIC_PARSER("Structured Local Story Parser")
}

data class DirectedStoryScript(
    val storyId: String,
    val contentVersion: String,
    val language: String,
    val narratorId: NarratorPersonalityId,
    val ageBand: String,
    val bedtimeMode: Boolean,
    val scriptSource: ScriptSource,
    val safetyPassed: Boolean,
    val segments: List<NarrationSegment>,
    val characterCast: List<CharacterVoiceProfile>,
    val estimatedDurationSeconds: Int,
    val directorNotes: String
)

/**
 * Parent-controlled Bedtime Listening configuration.
 * Strictly isolated from active learning, quizzes, mic/camera, and mastery tracking.
 */
data class BedtimeProfile(
    val enabled: Boolean = false,
    val sleepTimerMinutes: Int = 15,
    val dimmedVisuals: Boolean = true,
    val disallowSuddenLoudAudio: Boolean = true,
    val disableQuizzesAndAiPrompts: Boolean = true,
    val disableAutoplay: Boolean = true,
    val disableMicAndCamera: Boolean = true,
    val excludeFromMasteryTracking: Boolean = true
) {
    companion object {
        val AVAILABLE_TIMERS_MINUTES = listOf(5, 10, 15, 20, 30)
    }
}

enum class TtsProviderType(
    val label: String,
    val isNeuralExpressive: Boolean,
    val supportsMultiCharacter: Boolean
) {
    GEMINI_CLOUD_PROXY("Gemini Neural TTS (Cloud Proxy)", true, true),
    SARVAM_BULBUL_PROXY("Sarvam Bulbul Hindi/Hinglish (Cloud Proxy)", true, false),
    ELEVENLABS_CLOUD_PROXY("ElevenLabs Multilingual (Cloud Proxy)", true, false),
    GOOGLE_CLOUD_CHIRP3_PROXY("Google Cloud Chirp 3 HD (Cloud Proxy)", true, false),
    ANDROID_ON_DEVICE_FALLBACK("On-Device Fallback TTS", false, false)
}

/**
 * Honest runtime disclosure of active storytelling audio capability.
 */
data class TtsCapabilityDisclosure(
    val activeProvider: TtsProviderType,
    val isNeuralExpressive: Boolean,
    val supportsMultiCharacterVoices: Boolean,
    val badgeLabel: String,
    val honestExplanation: String
) {
    companion object {
        fun onDeviceFallback(reason: String = "Cloud neural TTS proxy endpoint is not configured on this build."): TtsCapabilityDisclosure =
            TtsCapabilityDisclosure(
                activeProvider = TtsProviderType.ANDROID_ON_DEVICE_FALLBACK,
                isNeuralExpressive = false,
                supportsMultiCharacterVoices = false,
                badgeLabel = "On-Device Fallback TTS",
                honestExplanation = "$reason Playing sequential segments with Android TextToSpeech. " +
                    "On-device TTS is clear and works offline, but it does NOT produce true human-like " +
                    "Dadi/Nani emotional prosody or distinct multi-character acting."
            )

        fun neuralCloud(provider: TtsProviderType): TtsCapabilityDisclosure =
            TtsCapabilityDisclosure(
                activeProvider = provider,
                isNeuralExpressive = true,
                supportsMultiCharacterVoices = provider.supportsMultiCharacter,
                badgeLabel = "Neural Story Voice",
                honestExplanation = "Expressive cloud narration via ${provider.label} with Story Director cues."
            )
    }
}
