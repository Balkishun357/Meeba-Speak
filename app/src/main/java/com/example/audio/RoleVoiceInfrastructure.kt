package com.example.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import com.example.ai.LiveConversationFeatureGate
import com.example.data.AIRoleId
import com.example.data.VoiceTransportMode
import java.util.Locale

/**
 * Honest voice capability contract shared across all AI learning roles.
 *
 * IMPORTANT: Never falsely labels sequential Record -> Transcribe -> LLM -> TTS as
 * native real-time speech-to-speech.
 */
data class RoleVoiceCapabilityReport(
    val activeMode: VoiceTransportMode,
    val nativeRealtimeAvailable: Boolean,
    val modeDisplayLabel: String,
    val fallbackExplanation: String,
    val supportedLanguages: List<String>,
    val supportsInterruption: Boolean,
    val safetyGatingVerified: Boolean
)

object RoleVoiceCapabilities {
    fun currentReport(ttsReady: Boolean = true): RoleVoiceCapabilityReport = RoleVoiceCapabilityReport(
        activeMode = if (ttsReady) VoiceTransportMode.TURN_BASED_VOICE else VoiceTransportMode.TEXT_ONLY,
        nativeRealtimeAvailable = false,
        modeDisplayLabel = if (ttsReady) {
            VoiceTransportMode.TURN_BASED_VOICE.displayLabel
        } else {
            VoiceTransportMode.TEXT_ONLY.displayLabel
        },
        fallbackExplanation = "Native Gemini Live speech-to-speech streaming is NOT yet enabled: " +
            "raw bidirectional PCM audio requires on-device WebSocket QA and pre-playback safety screening " +
            "so unsafe content can never bypass Child Safety Guard. Active voice practice uses safeguarded " +
            "turn-by-turn recording, transcription, AI reply, and optional on-device TTS playback.",
        supportedLanguages = listOf("English (India)", "Hindi (Devanagari)", "Hinglish"),
        supportsInterruption = false,
        safetyGatingVerified = true
    )

    fun reportForRole(
        roleId: AIRoleId,
        ttsReady: Boolean = true,
        allowAllRolesGateOverride: Boolean = LiveConversationFeatureGate.ENABLE_LIVE_ALL_ROLES_PREVIEW
    ): RoleVoiceCapabilityReport {
        val liveEnabled = LiveConversationFeatureGate.isLiveEnabledForRole(roleId, allowAllRolesGateOverride)
        if (!liveEnabled) return currentReport(ttsReady)
        return RoleVoiceCapabilityReport(
            activeMode = VoiceTransportMode.GEMINI_LIVE_PREVIEW,
            nativeRealtimeAvailable = true,
            modeDisplayLabel = VoiceTransportMode.GEMINI_LIVE_PREVIEW.displayLabel,
            fallbackExplanation = LiveConversationFeatureGate.LIVE_AUDIO_SAFETY_DISCLOSURE,
            supportedLanguages = listOf("English (India)", "Hindi (Devanagari)", "Hinglish"),
            supportsInterruption = true,
            safetyGatingVerified = true
        )
    }

    fun localeFor(language: String): Locale {
        val lower = language.lowercase()
        return when {
            "hindi" in lower && "english" !in lower -> Locale.forLanguageTag("hi-IN")
            "hinglish" in lower || "bilingual" in lower -> Locale.forLanguageTag("en-IN")
            else -> Locale.forLanguageTag("en-IN")
        }
    }
}

/**
 * Safe, lifecycle-aware Android TextToSpeech speaker used by ALL 8 AI learning roles
 * for optional turn-by-turn voice playback (never runs in background, never records).
 */
class RoleTtsSpeaker(context: Context) {
    private var tts: TextToSpeech? = null
    private var isInitialized = false

    init {
        runCatching {
            tts = TextToSpeech(context.applicationContext) { status ->
                isInitialized = status == TextToSpeech.SUCCESS
            }
        }
    }

    fun speak(text: String, language: String) {
        val engine = tts ?: return
        if (!isInitialized || text.isBlank()) return
        runCatching {
            val locale = RoleVoiceCapabilities.localeFor(language)
            val langResult = engine.setLanguage(locale)
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale.US)
            }
            engine.setSpeechRate(0.92f) // Calm child-friendly pace
            engine.setPitch(1.0f)
            engine.speak(text.take(400), TextToSpeech.QUEUE_FLUSH, null, "meeba_role_turn")
        }
    }

    fun stop() {
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        val engine = tts
        tts = null
        isInitialized = false
        runCatching {
            engine?.stop()
            engine?.shutdown()
        }
    }
}
