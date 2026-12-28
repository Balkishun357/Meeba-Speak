package com.example.avatarv2

import com.example.ai.LiveConnectionPhase
import com.example.config.ResolvedAvatarBehavior
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure Kotlin 30-target facial & 6-clip body animation controller for Meeba AI Coach v2.
 * Drives L/R smiles, blinks, brows, cheeks, jaw, and speech visemes smoothly without jitter,
 * and snaps mouth closed immediately on interruption, pause, error, or revoked consent.
 */
class CoachV2Animator {

    private var sJaw = 0f
    private var sOpen = 0f
    private var sClose = 0f
    private var sSmile = 0.28f
    private var sFunnel = 0f
    private var sPucker = 0f
    private var sStretch = 0f
    private var sCheek = 0.10f
    private var sBrowUp = 0.08f
    private var sBrowDown = 0f

    private var sAA = 0f
    private var sEE = 0f
    private var sOH = 0f
    private var sOO = 0f
    private var sFV = 0f
    private var sMBP = 0f
    private var sL = 0f
    private var sCH = 0f

    private var nextBlinkAt = 3.0f
    private var blinkStart = -10f
    private var lastSec = 0f

    fun reset() {
        sJaw = 0f; sOpen = 0f; sClose = 0f; sSmile = 0.28f
        sFunnel = 0f; sPucker = 0f; sStretch = 0f; sCheek = 0.10f
        sBrowUp = 0.08f; sBrowDown = 0f
        sAA = 0f; sEE = 0f; sOH = 0f; sOO = 0f; sFV = 0f; sMBP = 0f; sL = 0f; sCH = 0f
        nextBlinkAt = 3.0f; blinkStart = -10f; lastSec = 0f
    }

    fun step(
        elapsedSec: Float,
        mode: CoachV2Mode,
        phase: LiveConnectionPhase,
        audio: CoachV2AudioSlice,
        isTrackPlaying: Boolean,
        wasInterrupted: Boolean,
        consentGranted: Boolean,
        playbackHeadFrame: Long = 0L,
        behavior: ResolvedAvatarBehavior = ResolvedAvatarBehavior()
    ): CoachV2Frame {
        val dt = (elapsedSec - lastSec).coerceIn(0.008f, 0.1f)
        lastSec = elapsedSec
        val tAnim = elapsedSec * behavior.idleSpeed.coerceIn(0.5f, 2.0f)
        val nod = behavior.headNodScale.coerceIn(0.2f, 2.0f)
        val lipGain = behavior.lipSyncGain.coerceIn(0.3f, 2.0f)
        val blinkRate = behavior.eyeBlinkRate.coerceIn(0.4f, 2.5f)

        if (!consentGranted || phase == LiveConnectionPhase.SAFETY_PAUSE) {
            snapMouthClosed()
            return CoachV2Frame(
                state = CoachV2State.DISCONNECTED,
                blendshapes = CoachV2Blendshapes(mouthSmileLeft = 0.10f, mouthSmileRight = 0.10f, visemeSil = 1f),
                pose = CoachV2Pose(clipName = CoachV2Pose.CLIP_IDLE_LISTEN)
            )
        }

        // Instant visual-milestone verification modes (for human approval of all 5 required states!)
        when (mode) {
            CoachV2Mode.IDLE -> return compose(
                elapsedSec, dt, CoachV2State.IDLE,
                jaw = 0f, open = 0f, close = 0.15f, smile = 0.30f, cheek = 0.12f,
                browUp = 0.06f, browDown = 0f,
                yaw = sin(tAnim * 0.55f) * 2.0f * nod,
                pitch = sin(tAnim * 0.9f) * 1.1f * nod,
                roll = sin(tAnim * 0.4f) * 1.4f * nod,
                clip = CoachV2Pose.CLIP_IDLE_LISTEN,
                liveSync = false, head = 0L, rms = 0f, blinkRate = blinkRate
            )
            CoachV2Mode.SMILE -> return compose(
                elapsedSec, dt, CoachV2State.SMILING,
                jaw = 0.24f, open = 0.20f, smile = 0.92f, stretch = 0.42f, cheek = 0.65f,
                browUp = 0.24f, browDown = 0f, aa = 0.22f,
                yaw = sin(tAnim * 0.8f) * 2.6f * nod,
                pitch = (-1.2f + sin(tAnim * 1.4f) * 1.8f) * nod,
                roll = 2.0f * nod,
                clip = CoachV2Pose.CLIP_NOD_WARM,
                liveSync = false, head = 0L, rms = 0f, blinkRate = blinkRate
            )
            CoachV2Mode.LISTEN -> return compose(
                elapsedSec, dt, CoachV2State.LISTENING,
                jaw = 0f, open = 0f, close = 0.10f, smile = 0.38f, cheek = 0.18f,
                browUp = 0.22f, browDown = 0f,
                yaw = sin(tAnim * 0.7f) * 2.8f * nod,
                pitch = (1.6f + sin(tAnim * 1.2f) * 1.5f) * nod,
                roll = 2.6f * sin(tAnim * 0.55f) * nod,
                clip = CoachV2Pose.CLIP_IDLE_LISTEN,
                liveSync = false, head = 0L, rms = 0f, blinkRate = blinkRate
            )
            CoachV2Mode.THINK -> return compose(
                elapsedSec, dt, CoachV2State.THINKING,
                jaw = 0f, open = 0f, close = 0.32f, smile = 0.12f, cheek = 0f,
                browUp = 0.08f, browDown = 0.62f,
                yaw = (5.5f + sin(tAnim * 0.8f) * 1.2f) * nod,
                pitch = -3.0f * nod, roll = -4.0f * nod, gazeX = 0.32f, gazeY = 0.25f,
                clip = CoachV2Pose.CLIP_THINK_BRIEF,
                liveSync = false, head = 0L, rms = 0f, blinkRate = blinkRate
            )
            CoachV2Mode.SPEAK -> {
                // Smooth multi-viseme showcase loop (AA -> EE -> OH -> OO -> MBP -> L)
                val cycle = (tAnim * 2.1f) % 6f
                val env = (0.45f + 0.55f * sin(tAnim * 9.0f)).coerceIn(0f, 1f)
                val aa = if (cycle < 1.2f) (env * 0.88f * lipGain).coerceIn(0f, 1f) else 0f
                val ee = if (cycle in 1.2f..2.2f) (env * 0.82f * lipGain).coerceIn(0f, 1f) else 0f
                val oh = if (cycle in 2.2f..3.2f) (env * 0.80f * lipGain).coerceIn(0f, 1f) else 0f
                val oo = if (cycle in 3.2f..4.1f) (env * 0.78f * lipGain).coerceIn(0f, 1f) else 0f
                val mbp = if (cycle in 4.1f..4.8f) 0.90f else 0f
                val vl = if (cycle >= 4.8f) (env * 0.70f * lipGain).coerceIn(0f, 1f) else 0f
                val jaw = (aa * 0.78f + oh * 0.62f + ee * 0.36f + vl * 0.44f + oo * 0.34f).coerceIn(0f, 0.88f)
                return compose(
                    elapsedSec, dt, CoachV2State.SPEAKING,
                    jaw = jaw, open = jaw * 0.85f, close = mbp * 0.85f,
                    smile = 0.32f, cheek = 0.22f,
                    funnel = oh * 0.65f, pucker = oo * 0.72f, stretch = ee * 0.58f,
                    browUp = 0.22f * env,
                    aa = aa, ee = ee, oh = oh, oo = oo, mbp = mbp, vl = vl,
                    yaw = sin(tAnim * 1.6f) * 3.5f * nod,
                    pitch = sin(tAnim * 2.8f) * 2.6f * nod,
                    roll = cos(tAnim * 1.2f) * 2.0f * nod,
                    clip = CoachV2Pose.CLIP_TALK_ENCOURAGING,
                    liveSync = false, head = 0L, rms = env * 0.14f, blinkRate = blinkRate
                )
            }
            CoachV2Mode.AUTO -> Unit
        }

        // Live pipeline — NEVER fakes speech when audio isn't actively playing!
        if (wasInterrupted) {
            snapMouthClosed()
            return CoachV2Frame(
                state = CoachV2State.INTERRUPTED,
                blendshapes = CoachV2Blendshapes(
                    mouthClose = 0.85f,
                    mouthSmileLeft = 0.16f,
                    mouthSmileRight = 0.16f,
                    browUpLeft = 0.18f,
                    browUpRight = 0.18f,
                    visemeSil = 1f
                ),
                pose = CoachV2Pose(clipName = CoachV2Pose.CLIP_INTERRUPTED),
                playbackHeadFrame = playbackHeadFrame
            )
        }

        if (phase == LiveConnectionPhase.ERROR || phase == LiveConnectionPhase.PAUSED) {
            snapMouthClosed()
            return CoachV2Frame(
                state = if (phase == LiveConnectionPhase.ERROR) CoachV2State.ERROR else CoachV2State.LISTENING,
                blendshapes = CoachV2Blendshapes(mouthSmileLeft = 0.20f, mouthSmileRight = 0.20f, visemeSil = 1f),
                pose = CoachV2Pose(clipName = CoachV2Pose.CLIP_IDLE_LISTEN),
                playbackHeadFrame = playbackHeadFrame
            )
        }

        if (phase == LiveConnectionPhase.CONNECTING) {
            return compose(
                elapsedSec, dt, CoachV2State.THINKING,
                jaw = 0f, open = 0f, close = 0.20f, smile = 0.16f, cheek = 0f,
                browUp = 0.08f, browDown = 0.50f,
                yaw = 4.5f, pitch = -2.4f, roll = -3.2f, gazeX = 0.26f, gazeY = 0.20f,
                clip = CoachV2Pose.CLIP_THINK_BRIEF,
                liveSync = false, head = playbackHeadFrame, rms = 0f
            )
        }

        val audibleSpeech = phase == LiveConnectionPhase.AI_SPEAKING && isTrackPlaying && audio.isVoiced
        if (audibleSpeech) {
            val e = (((audio.rmsEnergy - 0.014f) / 0.17f) * lipGain).coerceIn(0f, 1f)
            val aa = (audio.lowRatio * e * 1.15f).coerceIn(0f, 0.92f)
            val ee = (audio.midRatio * e * 1.15f).coerceIn(0f, 0.85f)
            val ch = if (audio.highRatio > 0.35f) (audio.highRatio * e).coerceIn(0f, 0.72f) else 0f
            val oh = ((audio.lowRatio - audio.midRatio * 0.4f).coerceAtLeast(0f) * e).coerceIn(0f, 0.75f)
            val oo = (oh * 0.55f).coerceIn(0f, 0.65f)
            val jaw = (0.14f + e * 0.76f).coerceIn(0f, 0.90f)
            return compose(
                elapsedSec, dt, CoachV2State.SPEAKING,
                jaw = jaw, open = jaw * 0.88f,
                smile = 0.24f + (1f - jaw) * 0.16f, cheek = 0.18f,
                funnel = oh * 0.60f, pucker = oo * 0.55f, stretch = ee * 0.42f,
                browUp = 0.14f + e * 0.24f,
                aa = aa, ee = ee, oh = oh, oo = oo, ch = ch,
                yaw = sin(tAnim * 1.4f) * 3.0f * nod,
                pitch = sin(tAnim * 2.5f) * (1.8f + e * 1.8f) * nod,
                roll = cos(tAnim * 1.1f) * 1.8f * nod,
                clip = CoachV2Pose.CLIP_TALK_CALM,
                liveSync = true, head = playbackHeadFrame, rms = audio.rmsEnergy, blinkRate = blinkRate
            )
        }

        // Default warm attentive listening pose (mouth strictly closed)
        return compose(
            elapsedSec, dt, CoachV2State.LISTENING,
            jaw = 0f, open = 0f, close = 0.12f, smile = 0.34f, cheek = 0.16f,
            browUp = 0.14f, browDown = 0f,
            yaw = sin(tAnim * 0.65f) * 2.2f * nod,
            pitch = sin(tAnim * 1.0f) * 1.2f * nod,
            roll = sin(tAnim * 0.5f) * 1.6f * nod,
            clip = CoachV2Pose.CLIP_IDLE_LISTEN,
            liveSync = false, head = playbackHeadFrame, rms = audio.rmsEnergy, blinkRate = blinkRate
        )
    }

    private fun snapMouthClosed() {
        sJaw = 0f; sOpen = 0f; sClose = 0.85f
        sFunnel = 0f; sPucker = 0f; sStretch = 0f
        sAA = 0f; sEE = 0f; sOH = 0f; sOO = 0f; sFV = 0f; sMBP = 0f; sL = 0f; sCH = 0f
    }

    private fun compose(
        t: Float, dt: Float, state: CoachV2State,
        jaw: Float = 0f, open: Float = 0f, close: Float = 0f,
        smile: Float = 0.25f, cheek: Float = 0.10f,
        funnel: Float = 0f, pucker: Float = 0f, stretch: Float = 0f,
        browUp: Float = 0.08f, browDown: Float = 0f,
        aa: Float = 0f, ee: Float = 0f, oh: Float = 0f, oo: Float = 0f,
        fv: Float = 0f, mbp: Float = 0f, vl: Float = 0f, ch: Float = 0f,
        yaw: Float = 0f, pitch: Float = 0f, roll: Float = 0f,
        gazeX: Float = 0f, gazeY: Float = 0f,
        clip: String = CoachV2Pose.CLIP_IDLE_LISTEN,
        liveSync: Boolean = false, head: Long = 0L, rms: Float = 0f, blinkRate: Float = 1.0f
    ): CoachV2Frame {
        sJaw = lerp(sJaw, jaw, 22f, dt)
        sOpen = lerp(sOpen, open, 22f, dt)
        sClose = lerp(sClose, close, 18f, dt)
        sSmile = lerp(sSmile, smile, 8f, dt)
        sCheek = lerp(sCheek, cheek, 8f, dt)
        sFunnel = lerp(sFunnel, funnel, 16f, dt)
        sPucker = lerp(sPucker, pucker, 16f, dt)
        sStretch = lerp(sStretch, stretch, 16f, dt)
        sBrowUp = lerp(sBrowUp, browUp, 7f, dt)
        sBrowDown = lerp(sBrowDown, browDown, 7f, dt)
        sAA = lerp(sAA, aa, 20f, dt)
        sEE = lerp(sEE, ee, 20f, dt)
        sOH = lerp(sOH, oh, 20f, dt)
        sOO = lerp(sOO, oo, 20f, dt)
        sFV = lerp(sFV, fv, 20f, dt)
        sMBP = lerp(sMBP, mbp, 22f, dt)
        sL = lerp(sL, vl, 20f, dt)
        sCH = lerp(sCH, ch, 20f, dt)

        if (t >= nextBlinkAt) {
            blinkStart = t
            val baseInterval = 3.1f + (sin(t * 6.3f) * 0.5f + 0.5f) * 2.0f
            nextBlinkAt = t + (baseInterval / blinkRate.coerceIn(0.4f, 2.5f))
        }
        val bt = t - blinkStart
        val blink = if (bt in 0f..0.18f) sin((bt / 0.18f) * PI).toFloat().coerceIn(0f, 1f) else 0f
        val sil = (1f - maxOf(sJaw, sOpen, sAA, sEE, sOH, sOO)).coerceIn(0f, 1f)

        return CoachV2Frame(
            state = state,
            blendshapes = CoachV2Blendshapes(
                jawOpen = sJaw, mouthOpen = sOpen, mouthClose = sClose,
                mouthSmileLeft = sSmile, mouthSmileRight = sSmile,
                mouthFunnel = sFunnel, mouthPucker = sPucker,
                mouthStretchLeft = sStretch, mouthStretchRight = sStretch,
                cheekRaiseLeft = sCheek, cheekRaiseRight = sCheek,
                eyeBlinkLeft = blink, eyeBlinkRight = blink,
                browUpLeft = sBrowUp, browUpRight = sBrowUp,
                browDownLeft = sBrowDown, browDownRight = sBrowDown,
                visemeSil = sil, visemeAA = sAA, visemeEE = sEE, visemeOH = sOH,
                visemeOO = sOO, visemeFV = sFV, visemeMBP = sMBP, visemeL = sL,
                visemeCH = sCH
            ),
            pose = CoachV2Pose(yaw, pitch, roll, gazeX, gazeY, clip),
            isLiveLipSyncActive = liveSync,
            playbackHeadFrame = head,
            rmsEnergy = rms
        )
    }

    private fun lerp(cur: Float, tgt: Float, spd: Float, dt: Float): Float {
        val a = (spd * dt).coerceIn(0f, 1f)
        return (cur + (tgt - cur) * a).coerceIn(0f, 1f)
    }
}
