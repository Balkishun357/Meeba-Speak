package com.example.avatarprototype

import com.example.ai.LiveConnectionPhase
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure Kotlin deterministic animation & lip-sync controller for the independent AI Coach prototype.
 *
 * Strictly zero Android / Filament dependencies so every transition, blink pulse,
 * acoustic lip-sync curve, and instant interrupt snap-close is unit-testable on the JVM.
 */
class ProtoAvatarAnimator {

    private var smoothJaw = 0f
    private var smoothMouthOpen = 0f
    private var smoothFunnel = 0f
    private var smoothPucker = 0f
    private var smoothClose = 0f
    private var smoothSmile = 0.22f
    private var smoothBrowUp = 0f
    private var smoothBrowThink = 0f

    private var nextBlinkAtSec = 3.2f
    private var blinkStartSec = -10f
    private var lastElapsedSec = 0f

    fun reset() {
        smoothJaw = 0f
        smoothMouthOpen = 0f
        smoothFunnel = 0f
        smoothPucker = 0f
        smoothClose = 0f
        smoothSmile = 0.22f
        smoothBrowUp = 0f
        smoothBrowThink = 0f
        nextBlinkAtSec = 3.2f
        blinkStartSec = -10f
        lastElapsedSec = 0f
    }

    fun step(
        elapsedSec: Float,
        phase: LiveConnectionPhase,
        audio: ProtoAudioFeatures,
        isTrackPlaying: Boolean,
        wasInterrupted: Boolean,
        consentGranted: Boolean,
        playbackHeadFrame: Long = 0L,
        bufferedMs: Long = 0L,
        previewMode: ProtoPreviewMode = ProtoPreviewMode.LIVE_AUTO
    ): ProtoFrame {
        val dt = (elapsedSec - lastElapsedSec).coerceIn(0.008f, 0.1f)
        lastElapsedSec = elapsedSec

        // Consent revoked or safety pause immediately closes mouth and rests warmly
        if (!consentGranted || phase == LiveConnectionPhase.SAFETY_PAUSE) {
            snapMouthClosed()
            return ProtoFrame(
                state = ProtoAnimState.DISCONNECTED,
                blendshapes = ProtoBlendshapes(mouthSmile = 0.08f),
                pose = ProtoPose(clipName = ProtoPose.CLIP_IDLE_LISTEN),
                isLiveLipSyncActive = false,
                playbackHeadFrame = 0L,
                bufferedMs = 0L,
                rmsEnergy = 0f
            )
        }

        // Manual debug QA preview modes
        when (previewMode) {
            ProtoPreviewMode.STATIC_IDLE -> {
                snapMouthClosed()
                return ProtoFrame(
                    state = ProtoAnimState.STATIC_IDLE,
                    blendshapes = ProtoBlendshapes(mouthSmile = 0.18f),
                    pose = ProtoPose(clipName = ProtoPose.CLIP_IDLE_LISTEN),
                    isLiveLipSyncActive = false
                )
            }
            ProtoPreviewMode.PREVIEW_IDLE -> {
                return buildAnimatedFrame(
                    elapsedSec = elapsedSec,
                    dt = dt,
                    state = ProtoAnimState.LISTENING,
                    targetJaw = 0f,
                    targetOpen = 0f,
                    targetFunnel = 0f,
                    targetPucker = 0f,
                    targetClose = 0f,
                    targetSmile = 0.28f,
                    targetBrowUp = 0.10f,
                    targetBrowThink = 0f,
                    forceBlink = false,
                    yawDeg = sin(elapsedSec * 0.7f) * 2.5f,
                    pitchDeg = sin(elapsedSec * 1.1f) * 1.4f,
                    rollDeg = sin(elapsedSec * 0.5f) * 1.8f,
                    gazeX = sin(elapsedSec * 0.4f) * 0.12f,
                    gazeY = 0f,
                    clip = ProtoPose.CLIP_IDLE_LISTEN,
                    isLiveLipSync = false,
                    playbackHeadFrame = 0L,
                    bufferedMs = 0L,
                    rmsEnergy = 0f
                )
            }
            ProtoPreviewMode.PREVIEW_THINKING -> {
                return buildAnimatedFrame(
                    elapsedSec = elapsedSec,
                    dt = dt,
                    state = ProtoAnimState.THINKING,
                    targetJaw = 0f,
                    targetOpen = 0f,
                    targetFunnel = 0f,
                    targetPucker = 0f,
                    targetClose = 0.12f,
                    targetSmile = 0.10f,
                    targetBrowUp = 0.08f,
                    targetBrowThink = 0.78f,
                    forceBlink = false,
                    yawDeg = 5.5f + sin(elapsedSec * 0.9f) * 1.5f,
                    pitchDeg = -2.8f + sin(elapsedSec * 0.7f) * 1.0f,
                    rollDeg = -4.2f,
                    gazeX = 0.35f,
                    gazeY = 0.28f,
                    clip = ProtoPose.CLIP_THINKING,
                    isLiveLipSync = false,
                    playbackHeadFrame = 0L,
                    bufferedMs = 0L,
                    rmsEnergy = 0f
                )
            }
            ProtoPreviewMode.PREVIEW_BLINK -> {
                return buildAnimatedFrame(
                    elapsedSec = elapsedSec,
                    dt = dt,
                    state = ProtoAnimState.LISTENING,
                    targetJaw = 0f,
                    targetOpen = 0f,
                    targetFunnel = 0f,
                    targetPucker = 0f,
                    targetClose = 0f,
                    targetSmile = 0.24f,
                    targetBrowUp = 0.08f,
                    targetBrowThink = 0f,
                    forceBlink = true,
                    yawDeg = 0f,
                    pitchDeg = 0f,
                    rollDeg = 0f,
                    gazeX = 0f,
                    gazeY = 0f,
                    clip = ProtoPose.CLIP_IDLE_LISTEN,
                    isLiveLipSync = false,
                    playbackHeadFrame = 0L,
                    bufferedMs = 0L,
                    rmsEnergy = 0f
                )
            }
            ProtoPreviewMode.PREVIEW_SPEAKING -> {
                // Synthetic QA preview ONLY — clearly separate from LIVE_AUTO
                val wave = (0.5f + 0.5f * sin(elapsedSec * 10.5f)).coerceIn(0f, 1f)
                val syl = (0.5f + 0.5f * sin(elapsedSec * 5.2f + 0.6f)).coerceIn(0f, 1f)
                val fakeRms = 0.03f + 0.14f * wave * syl
                val tJaw = (fakeRms * 5.2f).coerceIn(0f, 0.85f)
                val tOpen = (tJaw * 0.90f).coerceIn(0f, 0.80f)
                val tFunnel = (0.35f * (0.5f + 0.5f * cos(elapsedSec * 4.1f))).coerceIn(0f, 0.45f)
                return buildAnimatedFrame(
                    elapsedSec = elapsedSec,
                    dt = dt,
                    state = ProtoAnimState.SPEAKING,
                    targetJaw = tJaw,
                    targetOpen = tOpen,
                    targetFunnel = tFunnel,
                    targetPucker = tFunnel * 0.4f,
                    targetClose = if (tJaw < 0.12f) 0.4f else 0f,
                    targetSmile = 0.20f,
                    targetBrowUp = 0.22f * syl,
                    targetBrowThink = 0f,
                    forceBlink = false,
                    yawDeg = sin(elapsedSec * 1.6f) * 3.5f,
                    pitchDeg = sin(elapsedSec * 2.8f) * 2.8f,
                    rollDeg = cos(elapsedSec * 1.3f) * 2.2f,
                    gazeX = sin(elapsedSec * 0.9f) * 0.10f,
                    gazeY = 0f,
                    clip = ProtoPose.CLIP_SPEAKING,
                    isLiveLipSync = false,
                    playbackHeadFrame = 0L,
                    bufferedMs = 0L,
                    rmsEnergy = fakeRms
                )
            }
            ProtoPreviewMode.LIVE_AUTO -> Unit
        }

        // Real Live pipeline — NEVER fake speech when audio isn't actively playing!
        if (wasInterrupted) {
            snapMouthClosed()
            return ProtoFrame(
                state = ProtoAnimState.INTERRUPTED,
                blendshapes = ProtoBlendshapes(
                    mouthSmile = 0.16f,
                    browUp = 0.18f
                ),
                pose = ProtoPose(
                    yawDeg = 0f,
                    pitchDeg = 0.8f,
                    rollDeg = 0f,
                    clipName = ProtoPose.CLIP_IDLE_LISTEN
                ),
                isLiveLipSyncActive = false,
                playbackHeadFrame = playbackHeadFrame,
                bufferedMs = 0L,
                rmsEnergy = 0f
            )
        }

        if (phase == LiveConnectionPhase.ERROR || phase == LiveConnectionPhase.ENDED) {
            snapMouthClosed()
            return ProtoFrame(
                state = if (phase == LiveConnectionPhase.ERROR) ProtoAnimState.ERROR else ProtoAnimState.LISTENING,
                blendshapes = ProtoBlendshapes(mouthSmile = 0.18f),
                pose = ProtoPose(clipName = ProtoPose.CLIP_IDLE_LISTEN),
                isLiveLipSyncActive = false,
                playbackHeadFrame = playbackHeadFrame,
                bufferedMs = 0L,
                rmsEnergy = 0f
            )
        }

        if (phase == LiveConnectionPhase.PAUSED) {
            snapMouthClosed()
            return ProtoFrame(
                state = ProtoAnimState.LISTENING,
                blendshapes = ProtoBlendshapes(mouthSmile = 0.22f),
                pose = ProtoPose(clipName = ProtoPose.CLIP_IDLE_LISTEN),
                isLiveLipSyncActive = false,
                playbackHeadFrame = playbackHeadFrame,
                bufferedMs = 0L,
                rmsEnergy = 0f
            )
        }

        if (phase == LiveConnectionPhase.CONNECTING) {
            return buildAnimatedFrame(
                elapsedSec = elapsedSec,
                dt = dt,
                state = ProtoAnimState.THINKING,
                targetJaw = 0f,
                targetOpen = 0f,
                targetFunnel = 0f,
                targetPucker = 0f,
                targetClose = 0f,
                targetSmile = 0.18f,
                targetBrowUp = 0.06f,
                targetBrowThink = 0.65f,
                forceBlink = false,
                yawDeg = 4.5f + sin(elapsedSec * 0.8f) * 1.4f,
                pitchDeg = -2.2f,
                rollDeg = -3.4f,
                gazeX = 0.28f,
                gazeY = 0.22f,
                clip = ProtoPose.CLIP_THINKING,
                isLiveLipSync = false,
                playbackHeadFrame = playbackHeadFrame,
                bufferedMs = bufferedMs,
                rmsEnergy = 0f
            )
        }

        val speakingAudibly = phase == LiveConnectionPhase.AI_SPEAKING && isTrackPlaying && audio.isVoiced
        if (speakingAudibly) {
            // Acoustic energy + low/mid/high spectral band heuristic (EN/HI/Hinglish agnostic)
            val normEnergy = ((audio.rmsEnergy - 0.014f) / 0.18f).coerceIn(0f, 1f)
            val targetJaw = (0.14f + normEnergy * 0.78f).coerceIn(0f, 0.92f)
            val targetOpen = (targetJaw * (0.68f + audio.midBandRatio * 0.42f)).coerceIn(0f, 0.90f)
            val roundedVowelCue = (audio.lowBandRatio - audio.highBandRatio * 0.7f).coerceIn(0f, 1f)
            val targetFunnel = (roundedVowelCue * normEnergy * 0.68f).coerceIn(0f, 0.62f)
            val targetPucker = (targetFunnel * 0.55f).coerceIn(0f, 0.45f)
            val targetClose = if (audio.highBandRatio > 0.48f && normEnergy < 0.35f) 0.45f else 0f

            return buildAnimatedFrame(
                elapsedSec = elapsedSec,
                dt = dt,
                state = ProtoAnimState.SPEAKING,
                targetJaw = targetJaw,
                targetOpen = targetOpen,
                targetFunnel = targetFunnel,
                targetPucker = targetPucker,
                targetClose = targetClose,
                targetSmile = 0.16f + (1f - targetJaw) * 0.14f,
                targetBrowUp = (0.10f + normEnergy * 0.22f).coerceIn(0f, 0.36f),
                targetBrowThink = 0f,
                forceBlink = false,
                yawDeg = sin(elapsedSec * 1.4f) * 3.2f,
                pitchDeg = sin(elapsedSec * 2.4f) * (1.8f + normEnergy * 1.8f),
                rollDeg = cos(elapsedSec * 1.1f) * 2.0f,
                gazeX = sin(elapsedSec * 0.7f) * 0.08f,
                gazeY = 0f,
                clip = ProtoPose.CLIP_SPEAKING,
                isLiveLipSync = true,
                playbackHeadFrame = playbackHeadFrame,
                bufferedMs = bufferedMs,
                rmsEnergy = audio.rmsEnergy
            )
        }

        // Default warm attentive Listening / Idle state (strictly mouth closed!)
        val isAiPhaseSilent = phase == LiveConnectionPhase.AI_SPEAKING && !isTrackPlaying
        return buildAnimatedFrame(
            elapsedSec = elapsedSec,
            dt = dt,
            state = if (isAiPhaseSilent) ProtoAnimState.THINKING else ProtoAnimState.LISTENING,
            targetJaw = 0f,
            targetOpen = 0f,
            targetFunnel = 0f,
            targetPucker = 0f,
            targetClose = 0f,
            targetSmile = if (isAiPhaseSilent) 0.14f else 0.28f,
            targetBrowUp = if (phase == LiveConnectionPhase.LISTENING) 0.12f else 0.06f,
            targetBrowThink = if (isAiPhaseSilent) 0.35f else 0f,
            forceBlink = false,
            yawDeg = sin(elapsedSec * 0.65f) * 2.6f,
            pitchDeg = sin(elapsedSec * 1.0f) * 1.5f,
            rollDeg = sin(elapsedSec * 0.55f) * 1.8f,
            gazeX = sin(elapsedSec * 0.45f) * 0.10f,
            gazeY = 0f,
            clip = if (isAiPhaseSilent) ProtoPose.CLIP_THINKING else ProtoPose.CLIP_IDLE_LISTEN,
            isLiveLipSync = false,
            playbackHeadFrame = playbackHeadFrame,
            bufferedMs = bufferedMs,
            rmsEnergy = audio.rmsEnergy
        )
    }

    private fun snapMouthClosed() {
        smoothJaw = 0f
        smoothMouthOpen = 0f
        smoothFunnel = 0f
        smoothPucker = 0f
        smoothClose = 0f
    }

    private fun buildAnimatedFrame(
        elapsedSec: Float,
        dt: Float,
        state: ProtoAnimState,
        targetJaw: Float,
        targetOpen: Float,
        targetFunnel: Float,
        targetPucker: Float,
        targetClose: Float,
        targetSmile: Float,
        targetBrowUp: Float,
        targetBrowThink: Float,
        forceBlink: Boolean,
        yawDeg: Float,
        pitchDeg: Float,
        rollDeg: Float,
        gazeX: Float,
        gazeY: Float,
        clip: String,
        isLiveLipSync: Boolean,
        playbackHeadFrame: Long,
        bufferedMs: Long,
        rmsEnergy: Float
    ): ProtoFrame {
        // Fast attack, slightly softer release for natural speech articulation
        smoothJaw = approach(smoothJaw, targetJaw, if (targetJaw > smoothJaw) 22f else 15f, dt)
        smoothMouthOpen = approach(smoothMouthOpen, targetOpen, if (targetOpen > smoothMouthOpen) 22f else 15f, dt)
        smoothFunnel = approach(smoothFunnel, targetFunnel, 14f, dt)
        smoothPucker = approach(smoothPucker, targetPucker, 14f, dt)
        smoothClose = approach(smoothClose, targetClose, 18f, dt)
        smoothSmile = approach(smoothSmile, targetSmile, 6f, dt)
        smoothBrowUp = approach(smoothBrowUp, targetBrowUp, 7f, dt)
        smoothBrowThink = approach(smoothBrowThink, targetBrowThink, 7f, dt)

        // Natural spontaneous blink pulse every 3.0–5.2 s
        if (elapsedSec >= nextBlinkAtSec) {
            blinkStartSec = elapsedSec
            nextBlinkAtSec = elapsedSec + 3.2f + ((sin(elapsedSec * 7.1f) * 0.5f + 0.5f) * 2.0f)
        }
        val blink = if (forceBlink) {
            0.98f
        } else {
            val bt = elapsedSec - blinkStartSec
            if (bt in 0f..0.18f) {
                sin((bt / 0.18f) * PI).toFloat().coerceIn(0f, 1f)
            } else {
                0f
            }
        }

        return ProtoFrame(
            state = state,
            blendshapes = ProtoBlendshapes(
                jawOpen = smoothJaw,
                mouthOpen = smoothMouthOpen,
                mouthFunnel = smoothFunnel,
                mouthSmile = smoothSmile,
                mouthPucker = smoothPucker,
                mouthClose = smoothClose,
                eyeBlinkLeft = blink,
                eyeBlinkRight = blink,
                browUp = smoothBrowUp,
                browSoftThink = smoothBrowThink
            ),
            pose = ProtoPose(
                yawDeg = yawDeg,
                pitchDeg = pitchDeg,
                rollDeg = rollDeg,
                gazeX = gazeX,
                gazeY = gazeY,
                clipName = clip
            ),
            isLiveLipSyncActive = isLiveLipSync,
            playbackHeadFrame = playbackHeadFrame,
            bufferedMs = bufferedMs,
            rmsEnergy = rmsEnergy
        )
    }

    private fun approach(current: Float, target: Float, speed: Float, dt: Float): Float {
        val alpha = (speed * dt).coerceIn(0f, 1f)
        return (current + (target - current) * alpha).coerceIn(0f, 1f)
    }
}
