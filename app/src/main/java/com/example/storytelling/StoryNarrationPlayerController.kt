package com.example.storytelling

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.diagnostics.ErrorOriginContext
import com.example.diagnostics.MeebaErrorReporter
import com.example.diagnostics.TypedAudioException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

enum class PlaybackStatus {
    IDLE,
    LOADING,
    PLAYING,
    PAUSED,
    COMPLETED,
    SLEEP_TIMER_PAUSED,
    ERROR
}

data class StoryPlayerUiState(
    val script: DirectedStoryScript? = null,
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val activeSegmentIndex: Int = 0,
    val narratorId: NarratorPersonalityId = NarratorPersonalityId.DADI,
    val language: String = "English",
    val playbackSpeed: Float = 1.0f,
    val volume: Float = 0.9f,
    val bedtimeProfile: BedtimeProfile = BedtimeProfile(),
    val sleepTimerRemainingSeconds: Int? = null,
    val capabilityDisclosure: TtsCapabilityDisclosure = TtsCapabilityDisclosure.onDeviceFallback(),
    val lastError: String? = null,
    val hasCompletedStandardListen: Boolean = false,
    val bedtimeListeningSeconds: Int = 0,
    val activeProviderUsedLabel: String = TtsProviderType.ANDROID_ON_DEVICE_FALLBACK.label,
    val activeSegmentNeural: Boolean = false,
    val lastLatencyMs: Long = 0L,
    val lastServedFromCache: Boolean = false,
    val fallbackReason: String? = null
) {
    val totalSegments: Int get() = script?.segments?.size ?: 0
    val activeSegment: NarrationSegment? get() = script?.segments?.getOrNull(activeSegmentIndex)
    val progressFraction: Float
        get() = if (totalSegments <= 0) 0f
        else ((activeSegmentIndex + 1).toFloat() / totalSegments.toFloat()).coerceIn(0f, 1f)
    val isPlaying: Boolean get() = status == PlaybackStatus.PLAYING || status == PlaybackStatus.LOADING
    val isBedtimeActive: Boolean get() = bedtimeProfile.enabled
    /** Strictly false in Bedtime Mode so bedtime never influences learning mastery or scores. */
    val countsTowardLearningActivity: Boolean get() = !bedtimeProfile.enabled && hasCompletedStandardListen
}

/**
 * Abstraction for actual audio rendering so Robolectric unit tests can verify
 * segment progression, pause/resume, audio-focus loss, and bedtime timer deterministically.
 */
interface StoryPlaybackBackend {
    fun playAudioBytes(
        audioBytes: ByteArray,
        mimeType: String,
        volume: Float,
        speed: Float,
        onComplete: () -> Unit,
        onError: (String) -> Unit
    )

    fun speakFallbackText(
        text: String,
        language: String,
        rate: Float,
        pitch: Float,
        volume: Float,
        utteranceId: String,
        onComplete: () -> Unit,
        onError: (String) -> Unit
    )

    fun stop()
    fun shutdown()
}

/**
 * Safe Android implementation combining MediaPlayer (for cached neural cloud audio)
 * and Android TextToSpeech (for explicit honest on-device fallback).
 * Zero microphone or camera usage.
 */
class AndroidStoryPlaybackBackend(context: Context) : StoryPlaybackBackend {
    private val appContext = context.applicationContext
    private var mediaPlayer: MediaPlayer? = null
    private var tempPlaybackFile: File? = null
    private var tts: TextToSpeech? = null
    @Volatile
    private var ttsReady = false
    private var pendingTtsCallback: (() -> Unit)? = null
    private var pendingTtsError: ((String) -> Unit)? = null
    private var activeUtteranceId: String? = null
    private var lastAppliedLocaleTag: String? = null

    init {
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (!ttsReady) {
                    MeebaErrorReporter.report(
                        TypedAudioException(
                            isPlayback = true,
                            errorCode = "TTS_INIT_FAILED",
                            nativeCode = status,
                            message = "TextToSpeech engine initialized with error status=$status"
                        ),
                        ErrorOriginContext("AndroidStoryPlaybackBackend", "ttsInit", sessionPhase = "INIT"),
                        logAsWarningOnly = true
                    )
                } else {
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) {
                            if (utteranceId == activeUtteranceId) {
                                val cb = pendingTtsCallback
                                pendingTtsCallback = null
                                pendingTtsError = null
                                cb?.invoke()
                            }
                        }

                        @Deprecated("Deprecated in API 21")
                        override fun onError(utteranceId: String?) {
                            if (utteranceId == activeUtteranceId) {
                                val diag = MeebaErrorReporter.report(
                                    TypedAudioException(
                                        isPlayback = true,
                                        errorCode = "TTS_UTTERANCE_ERROR",
                                        message = "On-device TTS narration failed."
                                    ),
                                    ErrorOriginContext("AndroidStoryPlaybackBackend", "speakFallbackText", sessionPhase = "PLAYING")
                                )
                                val err = pendingTtsError
                                pendingTtsCallback = null
                                pendingTtsError = null
                                err?.invoke(diag.childMessage)
                            }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            if (utteranceId == activeUtteranceId) {
                                val diag = MeebaErrorReporter.report(
                                    TypedAudioException(
                                        isPlayback = true,
                                        errorCode = "TTS_UTTERANCE_ERROR",
                                        nativeCode = errorCode,
                                        message = "On-device TTS narration error ($errorCode)."
                                    ),
                                    ErrorOriginContext("AndroidStoryPlaybackBackend", "speakFallbackText", sessionPhase = "PLAYING")
                                )
                                val err = pendingTtsError
                                pendingTtsCallback = null
                                pendingTtsError = null
                                err?.invoke(diag.childMessage)
                            }
                        }
                    })
                }
            }
        }.onFailure { initErr ->
            MeebaErrorReporter.report(
                TypedAudioException(
                    isPlayback = true,
                    errorCode = "TTS_CREATE_EXCEPTION",
                    message = "TextToSpeech engine could not be created.",
                    cause = initErr
                ),
                ErrorOriginContext("AndroidStoryPlaybackBackend", "ttsInit", sessionPhase = "INIT"),
                logAsWarningOnly = true
            )
        }
    }

    override fun playAudioBytes(
        audioBytes: ByteArray,
        mimeType: String,
        volume: Float,
        speed: Float,
        onComplete: () -> Unit,
        onError: (String) -> Unit
    ) {
        stop()
        var reported = false
        runCatching {
            val ext = if (mimeType.contains("mpeg") || mimeType.contains("mp3")) "mp3" else "wav"
            val file = File.createTempFile("meeba_seg_", ".$ext", appContext.cacheDir)
            file.writeBytes(audioBytes)
            tempPlaybackFile = file

            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                setVolume(volume.coerceIn(0f, 1f), volume.coerceIn(0f, 1f))
                setOnCompletionListener {
                    stopMediaOnly()
                    onComplete()
                }
                setOnErrorListener { _, what, extra ->
                    reported = true
                    val diag = MeebaErrorReporter.report(
                        TypedAudioException(
                            isPlayback = true,
                            errorCode = "STORY_MEDIA_PLAYER_ERROR",
                            nativeCode = what,
                            message = "Story MediaPlayer error what=$what extra=$extra"
                        ),
                        ErrorOriginContext("AndroidStoryPlaybackBackend", "playAudioBytes", sessionPhase = "PLAYING")
                    )
                    stopMediaOnly()
                    onError(diag.childMessage)
                    true
                }
                prepare()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    runCatching {
                        playbackParams = playbackParams.setSpeed(speed.coerceIn(0.75f, 1.3f))
                    }
                }
                start()
            }
            mediaPlayer = mp
        }.onFailure { err ->
            stopMediaOnly()
            if (!reported) {
                val diag = MeebaErrorReporter.report(
                    TypedAudioException(
                        isPlayback = true,
                        errorCode = "STORY_AUDIO_PLAY_FAILED",
                        message = err.message ?: "Unable to play story audio.",
                        cause = err
                    ),
                    ErrorOriginContext("AndroidStoryPlaybackBackend", "playAudioBytes", sessionPhase = "INIT")
                )
                onError(diag.childMessage)
            }
        }
    }

    override fun speakFallbackText(
        text: String,
        language: String,
        rate: Float,
        pitch: Float,
        volume: Float,
        utteranceId: String,
        onComplete: () -> Unit,
        onError: (String) -> Unit
    ) {
        stopMediaOnly()
        val engine = tts
        if (engine == null || !ttsReady) {
            onError("On-device TextToSpeech is not ready on this device yet. You can read along with the highlighted story.")
            return
        }
        runCatching {
            val locale = when {
                language.contains("Hindi", true) && !language.contains("English", true) -> Locale.forLanguageTag("hi-IN")
                language.contains("Hinglish", true) || language.contains("Bilingual", true) -> Locale.forLanguageTag("en-IN")
                else -> Locale.forLanguageTag("en-IN")
            }
            val localeTag = locale.toLanguageTag()
            if (lastAppliedLocaleTag != localeTag) {
                val langResult = engine.setLanguage(locale)
                if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine.setLanguage(Locale.US)
                }
                lastAppliedLocaleTag = localeTag
            }
            engine.setSpeechRate(rate.coerceIn(0.65f, 1.25f))
            engine.setPitch(pitch.coerceIn(0.85f, 1.15f))
            activeUtteranceId = utteranceId
            pendingTtsCallback = onComplete
            pendingTtsError = onError
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume.coerceIn(0f, 1f))
            }
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        }.onFailure {
            pendingTtsCallback = null
            pendingTtsError = null
            onError("Unable to start on-device narration.")
        }
    }

    private fun stopMediaOnly() {
        runCatching {
            mediaPlayer?.stop()
        }
        runCatching {
            mediaPlayer?.release()
        }
        mediaPlayer = null
        tempPlaybackFile?.delete()
        tempPlaybackFile = null
    }

    override fun stop() {
        activeUtteranceId = null
        pendingTtsCallback = null
        pendingTtsError = null
        stopMediaOnly()
        runCatching { tts?.stop() }
    }

    override fun shutdown() {
        stop()
        val engine = tts
        tts = null
        ttsReady = false
        runCatching { engine?.shutdown() }
    }
}

/**
 * Lifecycle-safe Story Narration Player Controller supporting:
 * - Play / Pause / Resume / Restart / Previous / Next / Jump to segment
 * - Synchronized active segment highlighting
 * - Narrator & language switching
 * - Speed & volume control
 * - Audio Focus management (pauses gracefully on phone calls or another media app)
 * - Parent-controlled Bedtime Mode with sleep timer & strict separation from mastery tracking
 */
interface StoryPlaybackProgressStore {
    fun getSavedSegmentIndex(storyId: String, language: String): Int?
    fun saveSegmentIndex(storyId: String, language: String, segmentIndex: Int)
    fun clear(storyId: String, language: String)
}

class InMemoryStoryProgressStore : StoryPlaybackProgressStore {
    private val map = mutableMapOf<String, Int>()
    private fun key(storyId: String, language: String) = "${storyId}|${language.trim().lowercase()}"
    override fun getSavedSegmentIndex(storyId: String, language: String): Int? = map[key(storyId, language)]
    override fun saveSegmentIndex(storyId: String, language: String, segmentIndex: Int) {
        map[key(storyId, language)] = segmentIndex
    }
    override fun clear(storyId: String, language: String) {
        map.remove(key(storyId, language))
    }
}

class StoryNarrationPlayerController(
    @Volatile private var ttsRouter: ExpressiveTtsRouter,
    private val playbackBackend: StoryPlaybackBackend,
    private val audioManager: AudioManager? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val skipInterSegmentDelays: Boolean = false,
    private val authTokenProvider: (suspend () -> String?)? = null,
    private val progressStore: StoryPlaybackProgressStore? = null,
    private val learnerId: String? = null
) {
    private val _uiState = MutableStateFlow(StoryPlayerUiState())
    val uiState: StateFlow<StoryPlayerUiState> = _uiState.asStateFlow()

    /** Updates the active TTS router (e.g., when switching English <-> Hindi/Hinglish) without rebuilding Android TTS. */
    fun updateRouter(newRouter: ExpressiveTtsRouter) {
        ttsRouter = newRouter
        _uiState.update {
            it.copy(capabilityDisclosure = ttsRouter.currentDisclosure(aiConsentGranted))
        }
    }

    private var playbackJob: Job? = null
    private var prefetchJob: Job? = null
    private var sleepTimerJob: Job? = null
    @Volatile
    private var aiConsentGranted: Boolean = false
    private var focusRequest: AudioFocusRequest? = null

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> pause()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // Keep calm and avoid sudden loud spikes
                if (_uiState.value.isPlaying) pause()
            }
        }
    }

    /**
     * Updates explicit guardian AI consent.
     * Revoking consent while a cloud request is in-flight or cloud audio is playing
     * immediately cancels the request, stops cloud playback, and clears the neural badge.
     */
    fun updateAiConsent(granted: Boolean) {
        val wasGranted = aiConsentGranted
        aiConsentGranted = granted
        val revokedDuringActiveCloud = wasGranted && !granted &&
            (_uiState.value.isPlaying || _uiState.value.activeSegmentNeural)
        if (!granted) {
            prefetchJob?.cancel()
            prefetchJob = null
        }
        if (revokedDuringActiveCloud) {
            playbackJob?.cancel()
            playbackJob = null
            playbackBackend.stop()
            abandonAudioFocus()
        }
        _uiState.update {
            it.copy(
                capabilityDisclosure = ttsRouter.currentDisclosure(granted),
                status = if (revokedDuringActiveCloud) PlaybackStatus.PAUSED else it.status,
                activeSegmentNeural = if (!granted) false else it.activeSegmentNeural,
                activeProviderUsedLabel = if (!granted) {
                    TtsProviderType.ANDROID_ON_DEVICE_FALLBACK.label
                } else it.activeProviderUsedLabel,
                fallbackReason = if (revokedDuringActiveCloud) {
                    "Cloud AI audio stopped because guardian AI consent was revoked."
                } else it.fallbackReason
            )
        }
    }

    fun loadScript(script: DirectedStoryScript, preservePosition: Boolean = false) {
        stop()
        _uiState.update { state ->
            val maxIdx = (script.segments.size - 1).coerceAtLeast(0)
            val savedIdx = if (!preservePosition) {
                progressStore?.getSavedSegmentIndex(script.storyId, script.language)
            } else null
            val newIdx = when {
                preservePosition -> state.activeSegmentIndex.coerceIn(0, maxIdx)
                savedIdx != null -> savedIdx.coerceIn(0, maxIdx)
                else -> 0
            }
            state.copy(
                script = script,
                narratorId = script.narratorId,
                language = script.language,
                activeSegmentIndex = newIdx,
                status = PlaybackStatus.IDLE,
                lastError = null,
                capabilityDisclosure = ttsRouter.currentDisclosure(aiConsentGranted),
                bedtimeProfile = state.bedtimeProfile.copy(enabled = script.bedtimeMode)
            )
        }
    }

    fun play() {
        val state = _uiState.value
        val script = state.script ?: return
        if (script.segments.isEmpty()) return
        val startIndex = if (state.status == PlaybackStatus.COMPLETED || state.status == PlaybackStatus.SLEEP_TIMER_PAUSED) {
            0
        } else {
            state.activeSegmentIndex.coerceIn(0, script.segments.lastIndex)
        }
        requestAudioFocus()
        startSleepTimerIfNeeded()
        playSegmentAt(startIndex, isContinuousAdvance = false)
    }

    fun resume() {
        if (_uiState.value.status == PlaybackStatus.PAUSED || _uiState.value.status == PlaybackStatus.IDLE) {
            play()
        }
    }

    fun pause() {
        playbackJob?.cancel()
        playbackJob = null
        prefetchJob?.cancel()
        prefetchJob = null
        playbackBackend.stop()
        _uiState.update {
            if (it.status == PlaybackStatus.PLAYING || it.status == PlaybackStatus.LOADING) {
                it.copy(status = PlaybackStatus.PAUSED)
            } else it
        }
    }

    fun restart() {
        stop()
        _uiState.update { it.copy(activeSegmentIndex = 0, lastError = null) }
        play()
    }

    fun stop() {
        playbackJob?.cancel()
        playbackJob = null
        prefetchJob?.cancel()
        prefetchJob = null
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        playbackBackend.stop()
        abandonAudioFocus()
        _uiState.update {
            it.copy(
                status = PlaybackStatus.IDLE,
                sleepTimerRemainingSeconds = null
            )
        }
    }

    fun nextSegment() {
        val script = _uiState.value.script ?: return
        val next = (_uiState.value.activeSegmentIndex + 1).coerceAtMost(script.segments.lastIndex)
        val shouldPlay = _uiState.value.isPlaying
        playbackJob?.cancel()
        playbackBackend.stop()
        _uiState.update { it.copy(activeSegmentIndex = next, lastError = null) }
        if (shouldPlay) playSegmentAt(next)
    }

    fun previousSegment() {
        val prev = (_uiState.value.activeSegmentIndex - 1).coerceAtLeast(0)
        val shouldPlay = _uiState.value.isPlaying
        playbackJob?.cancel()
        playbackBackend.stop()
        _uiState.update { it.copy(activeSegmentIndex = prev, lastError = null) }
        if (shouldPlay) playSegmentAt(prev)
    }

    fun jumpToSegment(index: Int) {
        val script = _uiState.value.script ?: return
        val clamped = index.coerceIn(0, script.segments.lastIndex)
        val shouldPlay = _uiState.value.isPlaying
        playbackJob?.cancel()
        playbackBackend.stop()
        progressStore?.saveSegmentIndex(script.storyId, script.language, clamped)
        _uiState.update { it.copy(activeSegmentIndex = clamped, lastError = null) }
        if (shouldPlay) playSegmentAt(clamped)
    }

    fun nextScene() {
        val script = _uiState.value.script ?: return
        val curScene = script.segments.getOrNull(_uiState.value.activeSegmentIndex)?.sceneNumber ?: return
        val target = script.segments.firstOrNull { it.sceneNumber > curScene } ?: return
        jumpToSegment(target.segmentIndex)
    }

    fun previousScene() {
        val script = _uiState.value.script ?: return
        val curScene = script.segments.getOrNull(_uiState.value.activeSegmentIndex)?.sceneNumber ?: return
        val prevSceneNumber = script.segments.filter { it.sceneNumber < curScene }.maxOfOrNull { it.sceneNumber } ?: 1
        val target = script.segments.firstOrNull { it.sceneNumber == prevSceneNumber } ?: return
        jumpToSegment(target.segmentIndex)
    }

    fun setPlaybackSpeed(speed: Float) {
        _uiState.update { it.copy(playbackSpeed = speed.coerceIn(0.75f, 1.25f)) }
    }

    fun setVolume(volume: Float) {
        val capped = if (_uiState.value.isBedtimeActive) volume.coerceIn(0f, 0.72f) else volume.coerceIn(0f, 1f)
        _uiState.update { it.copy(volume = capped) }
    }

    fun setBedtimeMode(enabled: Boolean, timerMinutes: Int = _uiState.value.bedtimeProfile.sleepTimerMinutes) {
        stop()
        val safeTimer = timerMinutes.coerceIn(5, 60)
        _uiState.update {
            it.copy(
                bedtimeProfile = it.bedtimeProfile.copy(
                    enabled = enabled,
                    sleepTimerMinutes = safeTimer,
                    disallowSuddenLoudAudio = true,
                    disableQuizzesAndAiPrompts = true,
                    disableAutoplay = true,
                    disableMicAndCamera = true,
                    excludeFromMasteryTracking = true
                ),
                volume = if (enabled) it.volume.coerceAtMost(0.65f) else it.volume,
                sleepTimerRemainingSeconds = if (enabled) safeTimer * 60 else null
            )
        }
    }

    fun setSleepTimerMinutes(minutes: Int) {
        val safe = minutes.coerceIn(5, 60)
        _uiState.update {
            it.copy(
                bedtimeProfile = it.bedtimeProfile.copy(sleepTimerMinutes = safe),
                sleepTimerRemainingSeconds = if (it.isBedtimeActive && it.isPlaying) safe * 60 else it.sleepTimerRemainingSeconds
            )
        }
        if (_uiState.value.isBedtimeActive && _uiState.value.isPlaying) {
            startSleepTimerIfNeeded()
        }
    }

    /** External test hook to simulate OS audio focus loss. */
    fun onAudioFocusLost() {
        focusChangeListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
    }

    private fun playSegmentAt(index: Int, isContinuousAdvance: Boolean = false) {
        val current = _uiState.value
        val script = current.script ?: return
        val segment = script.segments.getOrNull(index) ?: run {
            onStoryFinished()
            return
        }

        playbackJob?.cancel()
        playbackJob = scope.launch {
            _uiState.update {
                it.copy(
                    activeSegmentIndex = index,
                    status = PlaybackStatus.LOADING,
                    lastError = null
                )
            }
            // Only wait pauseBeforeMs on initial start or manual jump — never stack it on top of prev.pauseAfterMs!
            if (!skipInterSegmentDelays && !isContinuousAdvance && segment.pauseBeforeMs > 0L) {
                delay(segment.pauseBeforeMs.coerceAtMost(250L))
            }

            val characterVoice = if (segment.speakerType == SpeakerType.CHARACTER) {
                script.characterCast.firstOrNull { it.characterName == segment.speakerName }?.geminiVoiceName
            } else null

            val consentAtStart = aiConsentGranted
            val authToken = if (consentAtStart && ttsRouter.hasConfiguredNeuralProvider()) {
                runCatching { authTokenProvider?.invoke() }.getOrNull()
            } else null

            val synthesis = try {
                ttsRouter.synthesizeOrFallback(
                    request = TtsSynthesisRequest(
                        storyId = script.storyId,
                        contentVersion = script.contentVersion,
                        segment = segment,
                        narrator = script.narratorId,
                        language = script.language,
                        bedtimeMode = current.isBedtimeActive,
                        preferredCharacterVoice = characterVoice,
                        authIdToken = authToken,
                        learnerId = learnerId,
                        totalSegments = script.segments.size
                    ),
                    aiConsentGranted = consentAtStart
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val diag = MeebaErrorReporter.report(
                    e,
                    ErrorOriginContext("StoryNarrationPlayer", "prepareSegment")
                )
                _uiState.update {
                    it.copy(
                        status = PlaybackStatus.ERROR,
                        lastError = diag.childMessage
                    )
                }
                return@launch
            }

            // Re-check explicit guardian consent after async synthesis before emitting audio.
            if (synthesis.isNeuralExpressive && !aiConsentGranted) {
                _uiState.update {
                    it.copy(
                        status = PlaybackStatus.PAUSED,
                        activeSegmentNeural = false,
                        activeProviderUsedLabel = TtsProviderType.ANDROID_ON_DEVICE_FALLBACK.label,
                        fallbackReason = "Cloud AI audio stopped because guardian AI consent was revoked."
                    )
                }
                return@launch
            }

            progressStore?.saveSegmentIndex(script.storyId, script.language, index)
            _uiState.update {
                it.copy(
                    status = PlaybackStatus.PLAYING,
                    activeProviderUsedLabel = synthesis.providerType.label,
                    activeSegmentNeural = synthesis.isNeuralExpressive,
                    lastLatencyMs = synthesis.latencyMs,
                    lastServedFromCache = synthesis.fromCache,
                    fallbackReason = synthesis.fallbackReason
                )
            }

            // Warm next segment cache in background to eliminate gaps between sentences/scenes.
            schedulePrefetchNextSegment(script, index + 1, current.isBedtimeActive, authToken)

            val effectiveSpeed = (current.playbackSpeed * segment.paceMultiplier)
                .let { s -> if (current.isBedtimeActive) s.coerceAtMost(0.92f) else s }
                .coerceIn(0.75f, 1.25f)
            val effectiveVolume = if (current.isBedtimeActive) current.volume.coerceAtMost(0.68f) else current.volume

            val advance: () -> Unit = {
                scope.launch {
                    if (_uiState.value.status != PlaybackStatus.PLAYING) return@launch
                    val estSecs = (synthesis.durationMs / 1000L).toInt().coerceAtLeast(1)
                    if (_uiState.value.isBedtimeActive) {
                        _uiState.update { it.copy(bedtimeListeningSeconds = it.bedtimeListeningSeconds + estSecs) }
                    }
                    if (!skipInterSegmentDelays && segment.pauseAfterMs > 0L) {
                        val maxPause = if (_uiState.value.isBedtimeActive) 1000L else 700L
                        delay(segment.pauseAfterMs.coerceAtMost(maxPause))
                    }
                    if (_uiState.value.status != PlaybackStatus.PLAYING) return@launch
                    val nextIdx = index + 1
                    if (nextIdx < script.segments.size) {
                        playSegmentAt(nextIdx, isContinuousAdvance = true)
                    } else {
                        onStoryFinished()
                    }
                }
            }

            val onErr: (String) -> Unit = { msg ->
                _uiState.update {
                    it.copy(status = PlaybackStatus.ERROR, lastError = msg)
                }
            }

            if (synthesis.audioBytes.isNotEmpty() && synthesis.isNeuralExpressive) {
                playbackBackend.playAudioBytes(
                    audioBytes = synthesis.audioBytes,
                    mimeType = synthesis.mimeType,
                    volume = effectiveVolume,
                    speed = effectiveSpeed,
                    onComplete = advance,
                    onError = onErr
                )
            } else {
                // Honest on-device fallback: use calm bounded rate/pitch only; never distort voice.
                val fallbackRate = (script.narratorId.fallbackRate * current.playbackSpeed)
                    .let { r -> if (current.isBedtimeActive) r.coerceAtMost(0.86f) else r }
                    .coerceIn(0.72f, 1.20f)
                playbackBackend.speakFallbackText(
                    text = segment.text,
                    language = script.language,
                    rate = fallbackRate,
                    pitch = script.narratorId.fallbackPitch,
                    volume = effectiveVolume,
                    utteranceId = "meeba_story_${script.storyId}_$index",
                    onComplete = advance,
                    onError = onErr
                )
            }
        }
    }

    private fun onStoryFinished() {
        val currentScript = _uiState.value.script
        if (currentScript != null) {
            progressStore?.clear(currentScript.storyId, currentScript.language)
        }
        playbackJob = null
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        abandonAudioFocus()
        _uiState.update {
            it.copy(
                status = PlaybackStatus.COMPLETED,
                // Bedtime mode NEVER sets learning completion flags!
                hasCompletedStandardListen = if (it.isBedtimeActive) it.hasCompletedStandardListen else true
            )
        }
    }

    private fun startSleepTimerIfNeeded() {
        sleepTimerJob?.cancel()
        if (!_uiState.value.isBedtimeActive) return
        val totalSeconds = _uiState.value.bedtimeProfile.sleepTimerMinutes.coerceIn(5, 60) * 60
        _uiState.update { it.copy(sleepTimerRemainingSeconds = totalSeconds) }
        sleepTimerJob = scope.launch {
            var remaining = totalSeconds
            while (remaining > 0) {
                delay(1000L)
                remaining -= 1
                _uiState.update { it.copy(sleepTimerRemainingSeconds = remaining) }
            }
            // Gently stop playback when parent sleep timer finishes — NEVER autoplay another story
            playbackJob?.cancel()
            playbackBackend.stop()
            abandonAudioFocus()
            _uiState.update {
                it.copy(
                    status = PlaybackStatus.SLEEP_TIMER_PAUSED,
                    sleepTimerRemainingSeconds = 0
                )
            }
        }
    }

    private fun requestAudioFocus() {
        val manager = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setOnAudioFocusChangeListener(focusChangeListener)
                    .build()
                focusRequest = req
                manager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                manager.requestAudioFocus(
                    focusChangeListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        }
    }

    private fun abandonAudioFocus() {
        val manager = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let(manager::abandonAudioFocusRequest)
                focusRequest = null
            } else {
                @Suppress("DEPRECATION")
                manager.abandonAudioFocus(focusChangeListener)
            }
        }
    }

    private fun schedulePrefetchNextSegment(
        script: DirectedStoryScript,
        nextIndex: Int,
        bedtimeMode: Boolean,
        authToken: String?
    ) {
        prefetchJob?.cancel()
        if (!aiConsentGranted || !ttsRouter.hasConfiguredNeuralProvider()) return
        val nextSeg = script.segments.getOrNull(nextIndex) ?: return
        val charVoice = if (nextSeg.speakerType == SpeakerType.CHARACTER) {
            script.characterCast.firstOrNull { it.characterName == nextSeg.speakerName }?.geminiVoiceName
        } else null
        prefetchJob = scope.launch {
            runCatching {
                val token = authToken ?: authTokenProvider?.invoke()
                ttsRouter.prefetch(
                    request = TtsSynthesisRequest(
                        storyId = script.storyId,
                        contentVersion = script.contentVersion,
                        segment = nextSeg,
                        narrator = script.narratorId,
                        language = script.language,
                        bedtimeMode = bedtimeMode,
                        preferredCharacterVoice = charVoice,
                        authIdToken = token,
                        learnerId = learnerId,
                        totalSegments = script.segments.size
                    ),
                    aiConsentGranted = aiConsentGranted
                )
            }
        }
    }

    fun release() {
        stop()
        playbackBackend.shutdown()
        scope.cancel()
    }
}
