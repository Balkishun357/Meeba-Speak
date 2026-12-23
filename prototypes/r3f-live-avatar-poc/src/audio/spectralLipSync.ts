import { LipSyncTarget, SILENT_LIP_SYNC } from '../avatar/avatarStateMachine';

/**
 * Single-AudioContext Acoustic Spectral & Energy Lip-Sync Analyzer.
 *
 * WHY `wawa-lipsync@0.0.2` WAS NOT USED:
 * Inspection of the published `wawa-lipsync@0.0.2` package (MIT) confirmed:
 *   1. Its constructor creates its OWN private `AudioContext` + `AnalyserNode`.
 *   2. It only accepts `connectAudio(HTMLMediaElement)` or `connectMicrophone()`.
 *   3. It cannot attach to a shared `AudioContext` streaming 24 kHz PCM16 `AudioBufferSourceNode` chunks.
 *   4. It outputs 15 Oculus viseme enums rather than continuous weights for our 9 GLB morph targets.
 *
 * ACCURACY NOTE:
 * This analyzer uses time-domain RMS energy, zero-crossing rate (ZCR), and FFT low/mid/high
 * spectral band energy ratios to drive continuous jaw opening, rounding (`mouthFunnel`),
 * spreading (`mouthSpread`), and closure (`mouthClose`). It is language-agnostic (works on
 * English, Hindi, and Hinglish audio energy) and does NOT claim phoneme-level accuracy.
 */
export interface SpectralBuffers {
  frequencyBins: Uint8Array;
  timeDomainSamples: Float32Array;
}

export const LIP_SYNC_NOISE_FLOOR_RMS = 0.022;

export function analyzeSpectralLipSync(
  timeDomain: Float32Array,
  frequencyBins: Uint8Array,
  sampleRateHz: number,
  fftSize: number
): LipSyncTarget {
  if (timeDomain.length === 0 || frequencyBins.length === 0) {
    return SILENT_LIP_SYNC;
  }

  // 1. Time-domain RMS & zero-crossing rate
  let sumSq = 0;
  let crossings = 0;
  let prev = timeDomain[0];
  for (let i = 0; i < timeDomain.length; i++) {
    const s = timeDomain[i];
    sumSq += s * s;
    if ((prev >= 0 && s < 0) || (prev < 0 && s >= 0)) {
      crossings++;
    }
    prev = s;
  }
  const rawRms = Math.sqrt(sumSq / timeDomain.length);
  const normRms = Math.min(1, rawRms * 4.2); // calibrated for typical speech (-18 to -6 dBFS)
  if (normRms < LIP_SYNC_NOISE_FLOOR_RMS) {
    return SILENT_LIP_SYNC;
  }

  const zcr = crossings / timeDomain.length;

  // 2. Spectral energy bands (approximate F1/F2/fricative regions)
  const binHz = sampleRateHz / Math.max(2, fftSize);
  let low = 0; // 120–650 Hz (rounded vowels: o, u, oo)
  let mid = 0; // 650–2400 Hz (open/front vowels: a, e, i)
  let high = 0; // 2400–6500 Hz (fricatives/sibilants: s, f, sh, t)

  for (let i = 0; i < frequencyBins.length; i++) {
    const hz = i * binHz;
    if (hz < 120 || hz > 6500) continue;
    const v = frequencyBins[i] / 255;
    const e = v * v;
    if (hz < 650) low += e;
    else if (hz < 2400) mid += e;
    else high += e;
  }

  const total = Math.max(1e-6, low + mid + high);
  const lowRatio = low / total;
  const midRatio = mid / total;
  const highRatio = high / total;

  const jawOpen = clamp01(0.12 + normRms * 0.85 * (1 - highRatio * 0.35));
  const mouthFunnel = clamp01((lowRatio - 0.35) * 1.9 * normRms);
  const mouthSpread = clamp01((midRatio + highRatio * 0.35 - 0.30) * 1.55 * normRms);
  const mouthClose = clamp01((zcr - 0.16) * 2.4 * (1 - normRms * 0.35));

  return {
    jawOpen,
    mouthFunnel,
    mouthSpread,
    mouthClose,
    isVoiced: true,
    rms: normRms
  };
}

/**
 * Generates a realistic synthetic speech-envelope PCM16 24 kHz mono buffer for Stage 2
 * deterministic pipeline testing (English / Hindi / Hinglish cadence envelopes).
 * Clearly labelled as synthetic test audio — NOT a recorded human voice.
 */
export function generateSyntheticTestPcm24k(
  cadence: 'english' | 'hindi' | 'hinglish',
  durationSec = 2.4,
  sampleRateHz = 24_000
): ArrayBuffer {
  const totalSamples = Math.floor(durationSec * sampleRateHz);
  const buffer = new ArrayBuffer(totalSamples * 2);
  const view = new DataView(buffer);

  // Distinct syllable patterns & vowel formant frequencies for each test mode
  const patterns: Record<typeof cadence, Array<{ dur: number; f0: number; f1: number; f2: number; voiced: boolean }>> = {
    english: [
      { dur: 0.22, f0: 195, f1: 720, f2: 1220, voiced: true },  // "Hel"
      { dur: 0.24, f0: 215, f1: 420, f2: 880, voiced: true },   // "lo"
      { dur: 0.10, f0: 0, f1: 0, f2: 0, voiced: false },
      { dur: 0.20, f0: 210, f1: 540, f2: 1850, voiced: true },  // "great"
      { dur: 0.26, f0: 190, f1: 360, f2: 2250, voiced: true },  // "speak"
      { dur: 0.18, f0: 180, f1: 680, f2: 1300, voiced: true },  // "ing"
      { dur: 0.16, f0: 0, f1: 0, f2: 0, voiced: false },
      { dur: 0.30, f0: 225, f1: 500, f2: 960, voiced: true },   // "to-day"
      { dur: 0.28, f0: 185, f1: 420, f2: 2050, voiced: true }
    ],
    hindi: [
      { dur: 0.18, f0: 188, f1: 760, f2: 1250, voiced: true },  // "na"
      { dur: 0.22, f0: 205, f1: 700, f2: 1320, voiced: true },  // "mas"
      { dur: 0.24, f0: 212, f1: 480, f2: 1950, voiced: true },  // "te"
      { dur: 0.12, f0: 0, f1: 0, f2: 0, voiced: false },
      { dur: 0.22, f0: 198, f1: 400, f2: 820, voiced: true },   // "bahut"
      { dur: 0.26, f0: 220, f1: 780, f2: 1180, voiced: true },  // "achha"
      { dur: 0.12, f0: 0, f1: 0, f2: 0, voiced: false },
      { dur: 0.24, f0: 192, f1: 500, f2: 900, voiced: true },   // "bola"
      { dur: 0.22, f0: 182, f1: 350, f2: 2150, voiced: true }
    ],
    hinglish: [
      { dur: 0.20, f0: 208, f1: 740, f2: 1200, voiced: true },  // "Sha"
      { dur: 0.24, f0: 225, f1: 790, f2: 1150, voiced: true },  // "bash!"
      { dur: 0.14, f0: 0, f1: 0, f2: 0, voiced: false },
      { dur: 0.18, f0: 200, f1: 430, f2: 860, voiced: true },   // "you"
      { dur: 0.22, f0: 212, f1: 520, f2: 1800, voiced: true },  // "did"
      { dur: 0.24, f0: 195, f1: 450, f2: 920, voiced: true },   // "so"
      { dur: 0.12, f0: 0, f1: 0, f2: 0, voiced: false },
      { dur: 0.26, f0: 218, f1: 680, f2: 1450, voiced: true },  // "achha"
      { dur: 0.26, f0: 190, f1: 480, f2: 2020, voiced: true }   // "today"
    ]
  };

  const seq = patterns[cadence];
  let sampleIdx = 0;
  let seqIdx = 0;
  while (sampleIdx < totalSamples) {
    const seg = seq[seqIdx % seq.length];
    seqIdx++;
    const segLen = Math.min(totalSamples - sampleIdx, Math.floor(seg.dur * sampleRateHz));
    for (let j = 0; j < segLen; j++) {
      const i = sampleIdx + j;
      const t = i / sampleRateHz;
      const env = Math.sin((j / Math.max(1, segLen)) * Math.PI);
      let s = 0;
      if (seg.voiced) {
        s =
          0.42 * Math.sin(2 * Math.PI * seg.f0 * t) +
          0.34 * Math.sin(2 * Math.PI * seg.f1 * t) +
          0.18 * Math.sin(2 * Math.PI * seg.f2 * t);
        s *= env * 0.55;
      }
      const clamped = Math.max(-1, Math.min(1, s));
      view.setInt16(i * 2, Math.round(clamped * 32767), true);
    }
    sampleIdx += segLen;
  }
  return buffer;
}

function clamp01(v: number): number {
  if (!Number.isFinite(v)) return 0;
  return v < 0 ? 0 : v > 1 ? 1 : v;
}
