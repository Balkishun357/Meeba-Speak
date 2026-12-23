export type CoachAvatarState =
  | 'idle'
  | 'listening'
  | 'thinking'
  | 'speaking'
  | 'interrupted'
  | 'error'
  | 'disconnected';

export interface BlendshapeFrame {
  jawOpen: number;
  mouthFunnel: number;
  mouthSpread: number;
  mouthClose: number;
  mouthSmile: number;
  eyeBlinkLeft: number;
  eyeBlinkRight: number;
  browInnerUp: number;
  browOuterUp: number;
}

export interface HeadPose {
  yawRad: number;
  pitchRad: number;
  rollRad: number;
  activeClip: string;
}

export interface LipSyncTarget {
  jawOpen: number;
  mouthFunnel: number;
  mouthSpread: number;
  mouthClose: number;
  isVoiced: boolean;
  rms: number;
}

export interface AvatarStepInput {
  state: CoachAvatarState;
  lipSync: LipSyncTarget;
  isAudioAudiblyPlaying: boolean;
  elapsedSec: number;
  dtSec: number;
  manualBlinkPulse?: boolean;
  manualMouthOpen?: boolean;
}

export interface AvatarStepOutput {
  state: CoachAvatarState;
  blendshapes: BlendshapeFrame;
  pose: HeadPose;
  mouthClosed: boolean;
}

export const NEUTRAL_BLENDSHAPES: BlendshapeFrame = {
  jawOpen: 0,
  mouthFunnel: 0,
  mouthSpread: 0,
  mouthClose: 0,
  mouthSmile: 0,
  eyeBlinkLeft: 0,
  eyeBlinkRight: 0,
  browInnerUp: 0,
  browOuterUp: 0
};

export const SILENT_LIP_SYNC: LipSyncTarget = {
  jawOpen: 0,
  mouthFunnel: 0,
  mouthSpread: 0,
  mouthClose: 0,
  isVoiced: false,
  rms: 0
};

const BLINK_MIN_INTERVAL_SEC = 3.1;
const BLINK_DURATION_SEC = 0.16;

function clamp01(v: number): number {
  if (!Number.isFinite(v)) return 0;
  return v < 0 ? 0 : v > 1 ? 1 : v;
}

function damp(current: number, target: number, factor: number): number {
  return clamp01(current + (target - current) * factor);
}

/**
 * Pure deterministic facial & skeletal animation state controller.
 *
 * Guarantees:
 * - Never opens the mouth during idle, listening, thinking, interrupted, error, or disconnected
 *   (unless Stage 1 manual mouth test toggle is explicitly active).
 * - Never fakes speech from captions/timers when isAudioAudiblyPlaying is false.
 * - Snaps mouth closed immediately (single frame) on interruption so barge-in never sticks open.
 */
export class AvatarStateController {
  private current: BlendshapeFrame = { ...NEUTRAL_BLENDSHAPES };
  private blinkStartSec = -1;
  private nextBlinkAtSec = 2.4;
  private blinkSeed = 1337;

  reset(): void {
    this.current = { ...NEUTRAL_BLENDSHAPES };
    this.blinkStartSec = -1;
    this.nextBlinkAtSec = 2.4;
  }

  triggerBlinkNow(elapsedSec: number): void {
    this.blinkStartSec = Math.max(0, elapsedSec);
  }

  getBlendshapes(): BlendshapeFrame {
    return { ...this.current };
  }

  step(input: AvatarStepInput): AvatarStepOutput {
    const dt = Math.max(0.001, Math.min(0.25, input.dtSec));
    const t = Math.max(0, input.elapsedSec);

    if (input.manualBlinkPulse && this.blinkStartSec < 0) {
      this.blinkStartSec = t;
    }

    const blink = this.computeBlink(t);

    // Derive effective visual state: never animate speaking without audible playback.
    const effectiveState: CoachAvatarState =
      input.state === 'speaking' && !input.isAudioAudiblyPlaying && !input.manualMouthOpen
        ? 'listening'
        : input.state;

    let target: BlendshapeFrame;
    if (input.manualMouthOpen) {
      target = {
        jawOpen: 0.78,
        mouthFunnel: 0.12,
        mouthSpread: 0.18,
        mouthClose: 0,
        mouthSmile: 0.2,
        eyeBlinkLeft: blink,
        eyeBlinkRight: blink,
        browInnerUp: 0.12,
        browOuterUp: 0.2
      };
    } else if (effectiveState === 'speaking' && input.isAudioAudiblyPlaying && input.lipSync.isVoiced) {
      const energy = clamp01(input.lipSync.rms);
      target = {
        jawOpen: clamp01(input.lipSync.jawOpen),
        mouthFunnel: clamp01(input.lipSync.mouthFunnel),
        mouthSpread: clamp01(input.lipSync.mouthSpread),
        mouthClose: clamp01(input.lipSync.mouthClose),
        mouthSmile: 0.16,
        eyeBlinkLeft: blink,
        eyeBlinkRight: blink,
        browInnerUp: clamp01(energy * 0.18),
        browOuterUp: clamp01(energy * 0.25)
      };
    } else if (effectiveState === 'thinking') {
      target = {
        ...NEUTRAL_BLENDSHAPES,
        mouthSmile: 0.08,
        eyeBlinkLeft: blink,
        eyeBlinkRight: blink,
        browInnerUp: 0.28
      };
    } else if (effectiveState === 'listening') {
      target = {
        ...NEUTRAL_BLENDSHAPES,
        mouthSmile: 0.22,
        eyeBlinkLeft: blink,
        eyeBlinkRight: blink,
        browOuterUp: 0.08
      };
    } else if (effectiveState === 'interrupted') {
      target = {
        ...NEUTRAL_BLENDSHAPES,
        eyeBlinkLeft: blink,
        eyeBlinkRight: blink,
        browOuterUp: 0.14
      };
    } else {
      target = {
        ...NEUTRAL_BLENDSHAPES,
        mouthSmile: effectiveState === 'idle' ? 0.18 : 0,
        eyeBlinkLeft: blink,
        eyeBlinkRight: blink
      };
    }

    // Immediate hard snap closed on interruption / error / disconnected — zero stuck-open frames.
    if (
      effectiveState === 'interrupted' ||
      effectiveState === 'error' ||
      effectiveState === 'disconnected'
    ) {
      this.current = { ...target };
    } else {
      const attack = 1 - Math.exp(-26 * dt);
      const release = 1 - Math.exp(-20 * dt);
      const expr = 1 - Math.exp(-10 * dt);
      this.current = {
        jawOpen: damp(this.current.jawOpen, target.jawOpen, target.jawOpen > this.current.jawOpen ? attack : release),
        mouthFunnel: damp(this.current.mouthFunnel, target.mouthFunnel, target.mouthFunnel > this.current.mouthFunnel ? attack : release),
        mouthSpread: damp(this.current.mouthSpread, target.mouthSpread, target.mouthSpread > this.current.mouthSpread ? attack : release),
        mouthClose: damp(this.current.mouthClose, target.mouthClose, attack),
        mouthSmile: damp(this.current.mouthSmile, target.mouthSmile, expr),
        eyeBlinkLeft: blink,
        eyeBlinkRight: blink,
        browInnerUp: damp(this.current.browInnerUp, target.browInnerUp, expr),
        browOuterUp: damp(this.current.browOuterUp, target.browOuterUp, expr)
      };
    }

    const pose = this.computePose(effectiveState, t, input.lipSync.rms);
    const mouthClosed =
      this.current.jawOpen < 0.03 &&
      this.current.mouthFunnel < 0.03 &&
      this.current.mouthSpread < 0.03;

    return {
      state: effectiveState,
      blendshapes: { ...this.current },
      pose,
      mouthClosed
    };
  }

  private computeBlink(t: number): number {
    if (this.blinkStartSec < 0 && t >= this.nextBlinkAtSec) {
      this.blinkStartSec = t;
      this.blinkSeed = (this.blinkSeed * 1103515245 + 12345) & 0x7fffffff;
      const jitter = (this.blinkSeed % 1900) / 1000;
      this.nextBlinkAtSec = t + BLINK_MIN_INTERVAL_SEC + jitter;
    }
    if (this.blinkStartSec >= 0) {
      const age = t - this.blinkStartSec;
      if (age >= BLINK_DURATION_SEC) {
        this.blinkStartSec = -1;
        return 0;
      }
      return clamp01(Math.sin((age / BLINK_DURATION_SEC) * Math.PI));
    }
    return 0;
  }

  private computePose(state: CoachAvatarState, t: number, rms: number): HeadPose {
    const deg = Math.PI / 180;
    const sway = Math.sin(t * 0.85);
    switch (state) {
      case 'speaking':
        return {
          yawRad: sway * 2.5 * deg,
          pitchRad: Math.sin(t * 2.5) * 2.2 * (0.4 + clamp01(rms) * 0.6) * deg,
          rollRad: Math.sin(t * 1.1) * 1.6 * deg,
          activeClip: 'talk_calm'
        };
      case 'thinking':
        return {
          yawRad: (4.0 + sway * 1.2) * deg,
          pitchRad: -2.8 * deg,
          rollRad: 5.0 * deg,
          activeClip: 'think_brief'
        };
      case 'interrupted':
        return {
          yawRad: 0,
          pitchRad: 2.0 * deg,
          rollRad: 0,
          activeClip: 'nod_warm'
        };
      case 'listening':
        return {
          yawRad: sway * 1.8 * deg,
          pitchRad: Math.sin(t * 0.5) * 1.2 * deg,
          rollRad: Math.sin(t * 0.55) * 1.4 * deg,
          activeClip: 'idle_listen'
        };
      default:
        return {
          yawRad: sway * 1.0 * deg,
          pitchRad: 0,
          rollRad: 0,
          activeClip: 'idle_listen'
        };
    }
  }
}
