import { describe, it, expect, vi } from 'vitest';
import {
  analyzeSpectralLipSync,
  generateSyntheticTestPcm24k
} from '../audio/spectralLipSync';
import {
  SingleContextAudioPlaybackEngine,
  type AudioContextLike
} from '../audio/playbackEngine';

function createFakeAudioContext() {
  let state: AudioContextState = 'suspended';
  let currentTime = 1.0;
  const createdSources: Array<{
    buffer: AudioBuffer | null;
    startedAt: number | null;
    stopped: boolean;
    disconnected: boolean;
    onended: (() => void) | null;
    connect: ReturnType<typeof vi.fn>;
    disconnect: ReturnType<typeof vi.fn>;
    start: ReturnType<typeof vi.fn>;
    stop: ReturnType<typeof vi.fn>;
  }> = [];

  const gainNode = {
    gain: { value: 1 },
    connect: vi.fn(),
    disconnect: vi.fn()
  };

  let mockTimeDomainFill = 0;
  let mockFreqBinsFill = 0;

  const analyserNode = {
    fftSize: 1024,
    smoothingTimeConstant: 0.25,
    frequencyBinCount: 512,
    connect: vi.fn(),
    disconnect: vi.fn(),
    getFloatTimeDomainData: vi.fn((arr: Float32Array) => {
      arr.fill(mockTimeDomainFill);
    }),
    getByteFrequencyData: vi.fn((arr: Uint8Array) => {
      arr.fill(mockFreqBinsFill);
    })
  };

  const ctx: AudioContextLike = {
    get state() {
      return state;
    },
    get currentTime() {
      return currentTime;
    },
    sampleRate: 24_000,
    destination: {} as AudioNode,
    resume: vi.fn(async () => {
      state = 'running';
    }),
    close: vi.fn(async () => {
      state = 'closed';
    }),
    createGain: vi.fn(() => gainNode as unknown as GainNode),
    createAnalyser: vi.fn(() => analyserNode as unknown as AnalyserNode),
    createBuffer: vi.fn((channels: number, length: number, sampleRate: number) => {
      const data = new Float32Array(length);
      return {
        numberOfChannels: channels,
        length,
        sampleRate,
        duration: length / sampleRate,
        getChannelData: () => data
      } as unknown as AudioBuffer;
    }),
    createBufferSource: vi.fn(() => {
      const src = {
        buffer: null as AudioBuffer | null,
        startedAt: null as number | null,
        stopped: false,
        disconnected: false,
        onended: null as (() => void) | null,
        connect: vi.fn(),
        disconnect: vi.fn(() => {
          src.disconnected = true;
        }),
        start: vi.fn((at?: number) => {
          src.startedAt = at ?? currentTime;
        }),
        stop: vi.fn(() => {
          src.stopped = true;
        })
      };
      createdSources.push(src);
      return src as unknown as AudioBufferSourceNode;
    }),
    decodeAudioData: vi.fn(async () => {
      const data = new Float32Array(12_000);
      return {
        numberOfChannels: 1,
        length: 12_000,
        sampleRate: 24_000,
        duration: 0.5,
        getChannelData: () => data
      } as unknown as AudioBuffer;
    })
  };

  return {
    ctx,
    gainNode,
    analyserNode,
    createdSources,
    setTime(t: number) {
      currentTime = t;
    },
    setSignal(td: number, fb: number) {
      mockTimeDomainFill = td;
      mockFreqBinsFill = fb;
    }
  };
}

function makePcm16Buffer(sampleCount: number, amplitude = 0.5): ArrayBuffer {
  const buf = new ArrayBuffer(sampleCount * 2);
  const view = new DataView(buf);
  for (let i = 0; i < sampleCount; i++) {
    const s = Math.sin((2 * Math.PI * 440 * i) / 24_000) * amplitude;
    view.setInt16(i * 2, Math.round(s * 32767), true);
  }
  return buf;
}

describe('analyzeSpectralLipSync', () => {
  it('returns SILENT_LIP_SYNC on empty or near-silent input', () => {
    expect(analyzeSpectralLipSync(new Float32Array(0), new Uint8Array(0), 24_000, 1024).isVoiced).toBe(false);
    expect(analyzeSpectralLipSync(new Float32Array(512), new Uint8Array(256), 24_000, 1024).isVoiced).toBe(false);
  });

  it('maps low-band rounded energy to mouthFunnel and open jaw', () => {
    const td = new Float32Array(1024);
    for (let i = 0; i < td.length; i++) {
      td[i] = Math.sin((2 * Math.PI * 300 * i) / 24_000) * 0.25;
    }
    const bins = new Uint8Array(512);
    const binHz = 24_000 / 1024;
    for (let i = 0; i < bins.length; i++) {
      const hz = i * binHz;
      if (hz >= 180 && hz <= 550) bins[i] = 220;
    }

    const res = analyzeSpectralLipSync(td, bins, 24_000, 1024);
    expect(res.isVoiced).toBe(true);
    expect(res.jawOpen).toBeGreaterThan(0.35);
    expect(res.mouthFunnel).toBeGreaterThan(res.mouthSpread);
  });

  it('maps mid/high-band energy to mouthSpread and high ZCR to mouthClose', () => {
    const td = new Float32Array(1024);
    for (let i = 0; i < td.length; i++) {
      // High frequency sign alternation -> high ZCR
      td[i] = (i % 2 === 0 ? 1 : -1) * 0.2;
    }
    const bins = new Uint8Array(512);
    const binHz = 24_000 / 1024;
    for (let i = 0; i < bins.length; i++) {
      const hz = i * binHz;
      if (hz >= 900 && hz <= 2200) bins[i] = 210;
    }

    const res = analyzeSpectralLipSync(td, bins, 24_000, 1024);
    expect(res.isVoiced).toBe(true);
    expect(res.mouthSpread).toBeGreaterThan(res.mouthFunnel);
    expect(res.mouthClose).toBeGreaterThan(0.2);
  });
});

describe('generateSyntheticTestPcm24k', () => {
  it.each(['english', 'hindi', 'hinglish'] as const)(
    'generates non-silent 24 kHz PCM16 test signal for %s cadence',
    (cadence) => {
      const buf = generateSyntheticTestPcm24k(cadence, 1.0, 24_000);
      expect(buf.byteLength).toBe(24_000 * 2);
      const view = new DataView(buf);
      let maxAbs = 0;
      for (let i = 0; i < 24_000; i++) {
        maxAbs = Math.max(maxAbs, Math.abs(view.getInt16(i * 2, true)));
      }
      expect(maxAbs).toBeGreaterThan(5000);
    }
  );
});

describe('SingleContextAudioPlaybackEngine', () => {
  it('creates exactly ONE AudioContext and schedules sequential chunks gaplessly', async () => {
    const fake = createFakeAudioContext();
    const factory = vi.fn(() => fake.ctx);
    const engine = new SingleContextAudioPlaybackEngine(factory);
    const states: boolean[] = [];
    engine.setOnPlaybackChange((p) => states.push(p));

    // 2400 samples @ 24 kHz = 0.1 s per chunk
    await engine.enqueuePcm16Chunk(makePcm16Buffer(2400));
    await engine.enqueuePcm16Chunk(makePcm16Buffer(2400));
    await engine.enqueuePcm16Chunk(new Uint8Array(makePcm16Buffer(4800)));

    expect(factory).toHaveBeenCalledTimes(1);
    expect(fake.gainNode.connect).toHaveBeenCalledWith(fake.analyserNode);
    expect(fake.analyserNode.connect).toHaveBeenCalledWith(fake.ctx.destination);
    expect(fake.createdSources).toHaveLength(3);

    const s0 = fake.createdSources[0].startedAt!;
    const s1 = fake.createdSources[1].startedAt!;
    const s2 = fake.createdSources[2].startedAt!;
    expect(s0).toBeCloseTo(1.01, 5);
    expect(s1).toBeCloseTo(s0 + 0.1, 5);
    expect(s2).toBeCloseTo(s1 + 0.1, 5);
    expect(engine.getActiveSourceCount()).toBe(3);
    expect(states).toEqual([true]);

    // Natural end of all chunks clears active set and fires onPlaybackChange(false)
    for (const s of fake.createdSources) {
      s.onended?.();
    }
    expect(engine.getActiveSourceCount()).toBe(0);
    expect(engine.isPlaying()).toBe(false);
    expect(states).toEqual([true, false]);
  });

  it('stops and disconnects all active sources immediately on interrupt()', async () => {
    const fake = createFakeAudioContext();
    const engine = new SingleContextAudioPlaybackEngine(() => fake.ctx);

    await engine.enqueuePcm16Chunk(makePcm16Buffer(2400));
    await engine.enqueuePcm16Chunk(makePcm16Buffer(2400));
    expect(engine.getActiveSourceCount()).toBe(2);

    engine.interrupt();

    expect(engine.getActiveSourceCount()).toBe(0);
    expect(engine.isPlaying()).toBe(false);
    for (const src of fake.createdSources) {
      expect(src.stopped).toBe(true);
      expect(src.disconnected).toBe(true);
      expect(src.onended).toBeNull();
    }
    const telemetry = engine.getTelemetry();
    expect(telemetry.scheduledEndTimeSec).toBe(0);
    expect(telemetry.lastInterruptStopMs).not.toBeNull();
  });

  it('returns SILENT_LIP_SYNC when no audio source is active', async () => {
    const fake = createFakeAudioContext();
    fake.setSignal(0.5, 255);
    const engine = new SingleContextAudioPlaybackEngine(() => fake.ctx);
    expect(engine.sampleLipSync().isVoiced).toBe(false);

    await engine.enqueuePcm16Chunk(makePcm16Buffer(2400));
    expect(engine.sampleLipSync().isVoiced).toBe(true);

    engine.interrupt();
    expect(engine.sampleLipSync().isVoiced).toBe(false);
  });

  it('uses FFT 512 / smoothing 0.15 defaults and computes common-clock median & worst offsets', async () => {
    const fake = createFakeAudioContext();
    fake.setSignal(0.45, 220);
    const engine = new SingleContextAudioPlaybackEngine(() => fake.ctx);

    // Burst 1: startAt = 1.01, sampled at ctx.currentTime = 1.04 -> 30 ms
    await engine.ensureResumed();
    engine.enqueuePcm16ChunkSync(makePcm16Buffer(2400));
    engine.enqueuePcm16ChunkSync(makePcm16Buffer(2400));
    fake.setTime(1.04);
    expect(engine.sampleLipSync().isVoiced).toBe(true);

    // End burst 1 cleanly and run Burst 2: startAt = 2.01, sampled at 2.06 -> 50 ms
    engine.interrupt();
    fake.setTime(2.0);
    engine.enqueuePcm16ChunkSync(makePcm16Buffer(2400));
    fake.setTime(2.06);
    expect(engine.sampleLipSync().isVoiced).toBe(true);

    const t = engine.getTelemetry();
    expect(t.activeFftSize).toBe(512);
    expect(t.smoothingTimeConstant).toBe(0.15);
    expect(t.offsetClockSource).toBe('audioContext.currentTime');
    expect(t.offsetSamples).toBe(2);
    expect(t.lastAudioStartOffsetMs).toBe(50);
    expect(t.offsetMedianMs).toBe(40);
    expect(t.offsetWorstMs).toBe(50);

    engine.resetMetrics();
    const resetT = engine.getTelemetry();
    expect(resetT.offsetSamples).toBe(0);
    expect(resetT.offsetMedianMs).toBeNull();
    expect(resetT.offsetWorstMs).toBeNull();
  });

  it('prefers getOutputTimestamp().contextTime when available and tracks interruptToMouthCloseMs separately', async () => {
    const fake = createFakeAudioContext();
    fake.setSignal(0.45, 220);
    Object.assign(fake.ctx, {
      baseLatency: 0.012,
      outputLatency: 0.024,
      getOutputTimestamp: () => ({ contextTime: 1.035 })
    });
    const engine = new SingleContextAudioPlaybackEngine(() => fake.ctx);

    await engine.enqueuePcm16Chunk(makePcm16Buffer(2400));
    expect(engine.sampleLipSync().isVoiced).toBe(true);
    let t = engine.getTelemetry();
    expect(t.offsetClockSource).toBe('getOutputTimestamp');
    expect(t.lastAudioStartOffsetMs).toBe(25);
    expect(t.baseLatencyMs).toBe(12);
    expect(t.outputLatencyMs).toBe(24);
    expect(t.interruptToMouthCloseMs).toBeNull();

    engine.interrupt();
    expect(engine.getTelemetry().lastInterruptStopMs).not.toBeNull();
    expect(engine.getTelemetry().interruptToMouthCloseMs).toBeNull();

    engine.markMouthClosedAfterInterrupt();
    t = engine.getTelemetry();
    expect(t.interruptToMouthCloseMs).not.toBeNull();
    expect(t.interruptToMouthCloseMs!).toBeGreaterThanOrEqual(0);
  });

  it('closes AudioContext and prevents reuse after dispose()', async () => {
    const fake = createFakeAudioContext();
    const engine = new SingleContextAudioPlaybackEngine(() => fake.ctx);
    await engine.enqueuePcm16Chunk(makePcm16Buffer(1200));

    await engine.dispose();
    expect(fake.ctx.close).toHaveBeenCalledTimes(1);
    expect(fake.gainNode.disconnect).toHaveBeenCalled();
    expect(fake.analyserNode.disconnect).toHaveBeenCalled();
    await expect(engine.enqueuePcm16Chunk(makePcm16Buffer(1200))).rejects.toThrow(/disposed/i);
  });
});
