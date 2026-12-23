package com.example.avatar

import com.example.ai.LiveConnectionPhase
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Inputs for one deterministic evaluation step of [AvatarStateMapper].
 */
data class AvatarMapperInput(
    val phase: LiveConnectionPhase,
    val isConsentGranted: Boolean,
    val isMicMuted: Boolean,
    val micLevel: Float,
    val speechFeatures: AudioSpeechFeatures,
    val isPlaybackAudioActive: Boolean,
    val wasInterruptedRecently: Boolean = false,
    val isThinkingBetweenTurns: Boolean = false,
    val isEncouragingCue: Boolean = false,
    val syncBufferedMs: Long = 0L,
    val playbackHeadFrame: Long = 0L,
    val elapsedTimeSec: Float = 0f,
    val deltaTimeSec: Float = 0.033f
)

/**
 * Pure-Kotlin, deterministic, unit-testable mapper from existing Gemini Live session state
 * and playback-head acoustic features to smooth 3D character blendshapes, gaze, head pose,
 * and skeletal clip selection.
 *
 * Guarantees:
 * - Never opens the mouth during IDLE, LISTENING, THINKING, INTERRUPTED, or DISCONNECTED.
 * - Never pretends to speak when [AvatarMapperInput.isPlaybackAudioActive] is false or RMS is silent.
 * - Snaps mouth closed immediately on barge-in interruption (< 1 frame hard clamp on jawOpen/vowels).
 * - Immediately neutralises to DISCONNECTED when parent AI consent is revoked.
 */
class AvatarStateMapper {

    companion object {
        private const val MIN_AUDIO_ENERGY_FOR_SPEECH = 0.025f
        private const val CHILD_SPEECH_NOD_THRESHOLD = 0.16f
        private const val BLINK_CYCLE_MIN_SEC = 3.2f
        private const val BLINK_DURATION_SEC = 0.16f
    }

    private var smoothed = AvatarBlendshapeWeights.NEUTRAL
    private var prevChildSpeaking = false
    private var nodPulseRemainingSec = 0f
    private var nextBlinkAtSec = 2.6f
    private var blinkStartSec = -1f
    private var blinkSeed = 0

    fun reset() {
        smoothed = AvatarBlendshapeWeights.NEUTRAL
        prevChildSpeaking = false
        nodPulseRemainingSec = 0f
        nextBlinkAtSec = 2.6f
        blinkStartSec = -1f
    }

    fun step(input: AvatarMapperInput): AvatarAnimationFrame {
        val dt = input.deltaTimeSec.coerceIn(0.001f, 0.25f)
        val t = input.elapsedTimeSec.coerceAtLeast(0f)

        // Consent off or disconnected/paused/safety/error -> honest DISCONNECTED state, mouth shut.
        val isDisconnected = !input.isConsentGranted || when (input.phase) {
            LiveConnectionPhase.IDLE,
            LiveConnectionPhase.ENDED,
            LiveConnectionPhase.PAUSED,
            LiveConnectionPhase.SAFETY_PAUSE,
            LiveConnectionPhase.ERROR -> true
            LiveConnectionPhase.CONNECTING,
            LiveConnectionPhase.LISTENING,
            LiveConnectionPhase.AI_SPEAKING -> false
        }

        if (isDisconnected) {
            smoothed = AvatarBlendshapeWeights.NEUTRAL
            prevChildSpeaking = false
            nodPulseRemainingSec = 0f
            return AvatarAnimationFrame(
                state = AvatarAnimationState.DISCONNECTED,
                blendshapes = AvatarBlendshapeWeights.NEUTRAL,
                pose = AvatarHeadAndGazePose(
                    yawDeg = 0f,
                    pitchDeg = 0f,
                    rollDeg = 0f,
                    gazeX = 0f,
                    gazeY = 0f,
                    activeClipName = AvatarHeadAndGazePose.CLIP_IDLE_LISTEN
                ),
                isAudioPlaying = false,
                syncBufferedMs = 0L,
                playbackHeadFrame = 0L
            )
        }

        val audioAudiblyPlaying = input.isPlaybackAudioActive &&
            input.speechFeatures.isVoiced &&
            input.speechFeatures.rmsEnergy >= MIN_AUDIO_ENERGY_FOR_SPEECH

        val state = when {
            input.wasInterruptedRecently -> AvatarAnimationState.INTERRUPTED
            input.phase == LiveConnectionPhase.CONNECTING -> AvatarAnimationState.THINKING
            input.phase == LiveConnectionPhase.AI_SPEAKING && audioAudiblyPlaying -> AvatarAnimationState.SPEAKING
            input.phase == LiveConnectionPhase.AI_SPEAKING && !audioAudiblyPlaying && input.isThinkingBetweenTurns ->
                AvatarAnimationState.THINKING
            input.phase == LiveConnectionPhase.AI_SPEAKING && !audioAudiblyPlaying && input.isEncouragingCue ->
                AvatarAnimationState.ENCOURAGING
            input.phase == LiveConnectionPhase.AI_SPEAKING && !audioAudiblyPlaying ->
                // Audio track hasn't started or ended between sentences — NEVER fake speaking.
                AvatarAnimationState.LISTENING
            input.isEncouragingCue -> AvatarAnimationState.ENCOURAGING
            input.isThinkingBetweenTurns -> AvatarAnimationState.THINKING
            input.phase == LiveConnectionPhase.LISTENING -> AvatarAnimationState.LISTENING
            else -> AvatarAnimationState.IDLE
        }

        // Track gentle listener nod when child finishes a brief speaking burst.
        val childSpeakingNow = state == AvatarAnimationState.LISTENING &&
            !input.isMicMuted &&
            input.micLevel >= CHILD_SPEECH_NOD_THRESHOLD
        if (prevChildSpeaking && !childSpeakingNow && state == AvatarAnimationState.LISTENING) {
            nodPulseRemainingSec = 0.85f
        }
        prevChildSpeaking = childSpeakingNow
        if (nodPulseRemainingSec > 0f) {
            nodPulseRemainingSec = (nodPulseRemainingSec - dt).coerceAtLeast(0f)
        }

        // Natural blink cadence (randomized deterministically without allocating).
        val blinkWeight = computeBlinkWeight(t)

        // Target mouth/brow weights strictly gated by state.
        val target = when (state) {
            AvatarAnimationState.SPEAKING -> {
                val f = input.speechFeatures
                val energy = f.rmsEnergy.coerceIn(0f, 1f)
                val jaw = (0.14f + energy * 0.82f).coerceIn(0f, 0.95f)
                // Low-band dominated (o/u) -> funnel; mid/high dominated (e/i) -> spread; high ZCR (m/b/p/f/s) -> partial close
                val funnel = ((f.lowBandRatio - 0.38f) * 1.85f * energy).coerceIn(0f, 0.85f)
                val spread = ((f.midBandRatio + f.highBandRatio * 0.4f - 0.32f) * 1.6f * energy).coerceIn(0f, 0.80f)
                val close = ((f.zeroCrossingRate - 0.22f) * 2.2f * (1f - energy * 0.45f)).coerceIn(0f, 0.65f)
                val smile = if (input.isEncouragingCue) 0.45f else 0.16f
                val browIn = (energy * 0.18f).coerceIn(0f, 0.25f)
                val browOut = (energy * 0.24f + if (input.isEncouragingCue) 0.18f else 0f).coerceIn(0f, 0.45f)
                AvatarBlendshapeWeights(
                    jawOpen = jaw,
                    mouthFunnel = funnel,
                    mouthSpread = spread,
                    mouthClose = close,
                    mouthSmile = smile,
                    eyeBlinkLeft = blinkWeight,
                    eyeBlinkRight = blinkWeight,
                    browInnerUp = browIn,
                    browOuterUp = browOut
                )
            }
            AvatarAnimationState.ENCOURAGING -> AvatarBlendshapeWeights(
                mouthSmile = 0.62f,
                eyeBlinkLeft = blinkWeight,
                eyeBlinkRight = blinkWeight,
                browOuterUp = 0.28f
            )
            AvatarAnimationState.THINKING -> AvatarBlendshapeWeights(
                mouthSmile = 0.08f,
                eyeBlinkLeft = blinkWeight,
                eyeBlinkRight = blinkWeight,
                browInnerUp = 0.26f
            )
            AvatarAnimationState.INTERRUPTED -> AvatarBlendshapeWeights(
                eyeBlinkLeft = blinkWeight,
                eyeBlinkRight = blinkWeight,
                browOuterUp = 0.12f
            )
            AvatarAnimationState.LISTENING -> AvatarBlendshapeWeights(
                mouthSmile = if (childSpeakingNow) 0.28f else 0.18f,
                eyeBlinkLeft = blinkWeight,
                eyeBlinkRight = blinkWeight,
                browOuterUp = if (nodPulseRemainingSec > 0f) 0.15f else 0.05f
            )
            AvatarAnimationState.IDLE,
            AvatarAnimationState.DISCONNECTED -> AvatarBlendshapeWeights(
                eyeBlinkLeft = blinkWeight,
                eyeBlinkRight = blinkWeight
            )
        }

        // Immediate hard snap closed on interruption so barge-in never leaves the mouth hanging open.
        smoothed = if (state == AvatarAnimationState.INTERRUPTED) {
            target
        } else {
            val attack = 1f - exp(-24f * dt)
            val release = 1f - exp(-18f * dt)
            val exprSmooth = 1f - exp(-9f * dt)
            AvatarBlendshapeWeights(
                jawOpen = damp(smoothed.jawOpen, target.jawOpen, if (target.jawOpen > smoothed.jawOpen) attack else release),
                mouthFunnel = damp(smoothed.mouthFunnel, target.mouthFunnel, if (target.mouthFunnel > smoothed.mouthFunnel) attack else release),
                mouthSpread = damp(smoothed.mouthSpread, target.mouthSpread, if (target.mouthSpread > smoothed.mouthSpread) attack else release),
                mouthClose = damp(smoothed.mouthClose, target.mouthClose, attack),
                mouthSmile = damp(smoothed.mouthSmile, target.mouthSmile, exprSmooth),
                eyeBlinkLeft = target.eyeBlinkLeft,
                eyeBlinkRight = target.eyeBlinkRight,
                browInnerUp = damp(smoothed.browInnerUp, target.browInnerUp, exprSmooth),
                browOuterUp = damp(smoothed.browOuterUp, target.browOuterUp, exprSmooth)
            )
        }

        // Procedural head motion + gentle eye contact micro-saccades (never robotic/still).
        val sway = sin(t * 0.85f)
        val nodWave = if (nodPulseRemainingSec > 0f) {
            sin((1f - nodPulseRemainingSec / 0.85f) * PI.toFloat()) * 7.5f
        } else 0f

        val (yaw, pitch, roll, gx, gy, clip) = when (state) {
            AvatarAnimationState.SPEAKING -> PoseTuple(
                yaw = sway * 2.4f,
                pitch = sin(t * 2.6f) * 2.0f * (0.4f + input.speechFeatures.rmsEnergy * 0.6f),
                roll = sin(t * 1.1f) * 1.6f,
                gazeX = sin(t * 0.7f) * 0.08f,
                gazeY = sin(t * 0.5f) * 0.04f,
                clip = AvatarHeadAndGazePose.CLIP_TALK_CALM
            )
            AvatarAnimationState.THINKING -> PoseTuple(
                yaw = 4.2f + sway * 1.2f,
                pitch = -2.8f,
                roll = 5.2f,
                gazeX = 0.22f,
                gazeY = 0.16f,
                clip = AvatarHeadAndGazePose.CLIP_THINK_BRIEF
            )
            AvatarAnimationState.ENCOURAGING -> PoseTuple(
                yaw = sway * 1.4f,
                pitch = 3.5f + sin(t * 3.1f) * 2.4f,
                roll = 1.2f,
                gazeX = 0f,
                gazeY = 0f,
                clip = AvatarHeadAndGazePose.CLIP_ENCOURAGING
            )
            AvatarAnimationState.INTERRUPTED -> PoseTuple(
                yaw = 0f,
                pitch = 2.0f,
                roll = 0f,
                gazeX = 0f,
                gazeY = 0f,
                clip = AvatarHeadAndGazePose.CLIP_NOD_WARM
            )
            AvatarAnimationState.LISTENING -> PoseTuple(
                yaw = sway * 1.8f,
                pitch = nodWave + (if (childSpeakingNow) 1.5f else 0f),
                roll = sin(t * 0.55f) * 1.5f,
                gazeX = sin(t * 0.42f) * 0.06f,
                gazeY = sin(t * 0.31f) * 0.03f,
                clip = if (nodPulseRemainingSec > 0f) {
                    AvatarHeadAndGazePose.CLIP_NOD_WARM
                } else {
                    AvatarHeadAndGazePose.CLIP_IDLE_LISTEN
                }
            )
            AvatarAnimationState.IDLE,
            AvatarAnimationState.DISCONNECTED -> PoseTuple(
                0f, 0f, 0f, 0f, 0f,
                AvatarHeadAndGazePose.CLIP_IDLE_LISTEN
            )
        }

        return AvatarAnimationFrame(
            state = state,
            blendshapes = smoothed,
            pose = AvatarHeadAndGazePose(yaw, pitch, roll, gx, gy, clip),
            isAudioPlaying = audioAudiblyPlaying,
            syncBufferedMs = input.syncBufferedMs,
            playbackHeadFrame = input.playbackHeadFrame
        )
    }

    private fun computeBlinkWeight(elapsedSec: Float): Float {
        if (blinkStartSec < 0f && elapsedSec >= nextBlinkAtSec) {
            blinkStartSec = elapsedSec
            blinkSeed = (blinkSeed * 1103515245 + 12345) and 0x7FFFFFFF
            val jitter = (blinkSeed % 1900) / 1000f // 0..1.9s
            nextBlinkAtSec = elapsedSec + BLINK_CYCLE_MIN_SEC + jitter
        }
        if (blinkStartSec >= 0f) {
            val age = elapsedSec - blinkStartSec
            if (age >= BLINK_DURATION_SEC) {
                blinkStartSec = -1f
                return 0f
            }
            val norm = age / BLINK_DURATION_SEC
            return sin(norm * PI.toFloat()).coerceIn(0f, 1f)
        }
        return 0f
    }

    private fun damp(cur: Float, target: Float, factor: Float): Float =
        (cur + (target - cur) * factor).coerceIn(0f, 1f)

    private data class PoseTuple(
        val yaw: Float,
        val pitch: Float,
        val roll: Float,
        val gazeX: Float,
        val gazeY: Float,
        val clip: String
    )
}
