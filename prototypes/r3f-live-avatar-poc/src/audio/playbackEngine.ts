import { LipSyncTarget, SILENT_LIP_SYNC } from '../avatar/avatarStateMachine';
import { analyzeSpectralLipSync } from './spectralLipSync';

export const GEMINI_OUTPUT_SAMPLE_RATE_HZ = 24_000;

export interface PlaybackTelemetry {
  isPlaying: boolean;
  activeSources: number;
  scheduledEndTimeSec: number;
  currentContextTimeSec: number;
  lastAudioStartOffsetMs: number | null;
  offsetMedianMs: number | null;
  offsetWorstMs: number | null;
  offsetSamples: number;
  offsetClockSource: 'audioContext.currentTime' | 'getOutputTimestamp' | 'unavailable';
  baseLatencyMs: number | null;
  outputLatencyMs: number | null;
  lastInterruptStopMs: number | null;
  interruptToMouthCloseMs: number | null;
  sampleRateHz: number;
  activeFftSize: number;
  smoothingTimeConstant: number;
}

export interface AudioContextLike {
  readonly state: AudioContextState;
  readonly currentTime: number;
  readonly sampleRate: number;
  readonly destination: AudioNode;
  readonly baseLatency?: number;
  readonly outputLatency?: number;
  getOutputTimestamp?(): { contextTime?: number; performanceTime?: number };
  resume(): Promise<void>;
  close(): Promise<void>;
  createGain(): GainNode;
  createAnalyser(): AnalyserNode;
  createBuffer(numberOfChannels: number, length: number, sampleRate: number): AudioBuffer;
  createBufferSource(): AudioBufferSourceNode;
  decodeAudioData(audioData: ArrayBuffer): Promise<AudioBuffer>;
}

const DEFAULT_FFT_SIZE = 512;
const DEFAULT_SMOOTHING = 0.15;
const FRESH_BURST_CUSHION_SEC = 0.01;
const MAX_OFFSET_HISTORY = 200;

function computeMedian(values: number[]): number | null {
  if (values.length === 0) return null;
  const sorted = [...values].sort((a, b) => a - b);
  const mid = Math.floor(sorted.length / 2);
  return sorted.length % 2 === 0
    ? Math.round(((sorted[mid - 1] + sorted[mid]) / 2) * 10) / 10
    : Math.round(sorted[mid] * 10) / 10;
}

/**
 * Single-AudioContext playback & lip-sync graph for streaming 24 kHz PCM16 LE mono chunks
 * and uploaded WAV/MP3/OGG test audio.
 *
 * Graph topology (created ONCE, never recreated per chunk):
 *   AudioBufferSourceNode(s) -> gainNode -> analyserNode -> audioContext.destination
 *
 * Guarantees:
 * - Tracks every active AudioBufferSourceNode in a Set.
 * - Gapless sequential chunk scheduling via monotonic `nextStartTimeSec`.
 * - Measures audio-to-mouth onset using a common AudioContext clock (`getOutputTimestamp().contextTime`
 *   when available, else `ctx.currentTime`).
 * - Tracks `lastInterruptStopMs` (audio graph stop) and `interruptToMouthCloseMs` (next rendered
 *   frame confirming `mouthClosed`) separately.
 * - `interrupt()` stops and disconnects EVERY scheduled/playing source immediately.
 * - `dispose()` stops all sources, disconnects nodes, and closes the AudioContext cleanly.
 */
export class SingleContextAudioPlaybackEngine {
  private ctx: AudioContextLike | null = null;
  private gainNode: GainNode | null = null;
  private analyser: AnalyserNode | null = null;
  private freqBins: Uint8Array<ArrayBuffer> | null = null;
  private timeDomain: Float32Array<ArrayBuffer> | null = null;

  private activeSources = new Set<AudioBufferSourceNode>();
  private nextStartTimeSec = 0;

  // Common-clock onset tracking (AudioContext seconds)
  private pendingOnsetCtxTimeSec: number | null = null;
  private onsetOffsetsMs: number[] = [];
  private lastAudioStartOffsetMs: number | null = null;
  private lastClockSource: PlaybackTelemetry['offsetClockSource'] = 'unavailable';

  // Separate interruption metrics (performance.now ms)
  private lastInterruptStopMs: number | null = null;
  private lastInterruptWallMs: number | null = null;
  private interruptToMouthCloseMs: number | null = null;
  private awaitingMouthCloseAfterInterrupt = false;

  private onPlaybackChange?: (isPlaying: boolean) => void;
  private disposed = false;

  constructor(
    private readonly contextFactory: () => AudioContextLike = () =>
      new (window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext)(),
    private readonly fftSize = DEFAULT_FFT_SIZE,
    private readonly smoothingTimeConstant = DEFAULT_SMOOTHING
  ) {}

  setOnPlaybackChange(cb: (isPlaying: boolean) => void): void {
    this.onPlaybackChange = cb;
  }

  resetMetrics(): void {
    this.onsetOffsetsMs = [];
    this.lastAudioStartOffsetMs = null;
    this.pendingOnsetCtxTimeSec = null;
    this.lastInterruptStopMs = null;
    this.lastInterruptWallMs = null;
    this.interruptToMouthCloseMs = null;
    this.awaitingMouthCloseAfterInterrupt = false;
  }

  private ensureGraph(): AudioContextLike {
    if (this.disposed) {
      throw new Error('PlaybackEngine has been disposed.');
    }
    if (!this.ctx) {
      const ctx = this.contextFactory();
      const gain = ctx.createGain();
      gain.gain.value = 1.0;
      const analyser = ctx.createAnalyser();
      analyser.fftSize = this.fftSize;
      analyser.smoothingTimeConstant = this.smoothingTimeConstant;

      // Single persistent graph: gain -> analyser -> destination
      gain.connect(analyser);
      analyser.connect(ctx.destination);

      this.ctx = ctx;
      this.gainNode = gain;
      this.analyser = analyser;
      this.freqBins = new Uint8Array(new ArrayBuffer(analyser.frequencyBinCount));
      this.timeDomain = new Float32Array(new ArrayBuffer(analyser.fftSize));
    }
    return this.ctx;
  }

  private getPlaybackReferenceTime(ctx: AudioContextLike): {
    timeSec: number;
    source: PlaybackTelemetry['offsetClockSource'];
  } {
    const ts = ctx.getOutputTimestamp?.();
    if (ts && typeof ts.contextTime === 'number' && Number.isFinite(ts.contextTime) && ts.contextTime > 0) {
      return { timeSec: ts.contextTime, source: 'getOutputTimestamp' };
    }
    return { timeSec: ctx.currentTime, source: 'audioContext.currentTime' };
  }

  async ensureResumed(): Promise<void> {
    const ctx = this.ensureGraph();
    if (ctx.state === 'suspended') {
      await ctx.resume();
    }
  }

  /**
   * Decodes raw PCM16 little-endian mono bytes (exact byteOffset/byteLength safe) into Float32
   * and schedules gapless playback on the single shared AudioContext.
   */
  async enqueuePcm16Chunk(
    pcmBytes: ArrayBuffer | Uint8Array,
    sampleRateHz = GEMINI_OUTPUT_SAMPLE_RATE_HZ
  ): Promise<void> {
    const ctx = this.ensureGraph();
    if (ctx.state === 'suspended') {
      await ctx.resume();
    }
    this.enqueuePcm16ChunkSync(pcmBytes, sampleRateHz);
  }

  /**
   * Zero-yield synchronous PCM16 queueing once AudioContext is resumed, avoiding microtask
   * jitter across multi-chunk bursts.
   */
  enqueuePcm16ChunkSync(
    pcmBytes: ArrayBuffer | Uint8Array,
    sampleRateHz = GEMINI_OUTPUT_SAMPLE_RATE_HZ
  ): void {
    const byteView =
      pcmBytes instanceof Uint8Array
        ? new DataView(pcmBytes.buffer, pcmBytes.byteOffset, pcmBytes.byteLength)
        : new DataView(pcmBytes);

    const sampleCount = Math.floor(byteView.byteLength / 2);
    if (sampleCount <= 0) return;

    const ctx = this.ensureGraph();
    const gain = this.gainNode!;

    const audioBuffer = ctx.createBuffer(1, sampleCount, sampleRateHz);
    const channelData = audioBuffer.getChannelData(0);
    for (let i = 0; i < sampleCount; i++) {
      channelData[i] = byteView.getInt16(i * 2, true) / 32768;
    }

    this.scheduleBuffer(ctx, gain, audioBuffer);
  }

  /** Plays an uploaded real WAV/MP3/OGG file through the exact same single AudioContext graph. */
  async playEncodedAudio(fileBytes: ArrayBuffer): Promise<void> {
    this.interrupt(); // prevent overlapping playback with any previous file
    await this.ensureResumed();
    const ctx = this.ensureGraph();
    const gain = this.gainNode!;
    const decoded = await ctx.decodeAudioData(fileBytes.slice(0));
    this.scheduleBuffer(ctx, gain, decoded);
  }

  private scheduleBuffer(
    ctx: AudioContextLike,
    gain: GainNode,
    buffer: AudioBuffer
  ): void {
    const source = ctx.createBufferSource();
    source.buffer = buffer;
    source.connect(gain);

    const now = ctx.currentTime;
    const wasIdle = this.activeSources.size === 0;
    // Tight 10 ms cushion on a fresh burst; exact tail chaining for subsequent chunks.
    const startAt =
      this.nextStartTimeSec > now + 0.002 ? this.nextStartTimeSec : now + FRESH_BURST_CUSHION_SEC;
    this.nextStartTimeSec = startAt + buffer.duration;

    this.activeSources.add(source);
    if (wasIdle) {
      this.pendingOnsetCtxTimeSec = startAt;
      this.awaitingMouthCloseAfterInterrupt = false;
      this.onPlaybackChange?.(true);
    }

    source.onended = () => {
      source.disconnect();
      this.activeSources.delete(source);
      if (this.activeSources.size === 0) {
        this.nextStartTimeSec = 0;
        this.pendingOnsetCtxTimeSec = null;
        this.onPlaybackChange?.(false);
      }
    };

    source.start(startAt);
  }

  /** Reads the live acoustic lip-sync target from the shared AnalyserNode. */
  sampleLipSync(): LipSyncTarget {
    if (!this.ctx || !this.analyser || !this.freqBins || !this.timeDomain) {
      return SILENT_LIP_SYNC;
    }
    if (this.activeSources.size === 0 || this.ctx.state !== 'running') {
      return SILENT_LIP_SYNC;
    }
    this.analyser.getFloatTimeDomainData(this.timeDomain);
    this.analyser.getByteFrequencyData(this.freqBins);

    const target = analyzeSpectralLipSync(
      this.timeDomain,
      this.freqBins,
      this.ctx.sampleRate,
      this.analyser.fftSize
    );

    if (target.isVoiced && this.pendingOnsetCtxTimeSec !== null) {
      const ref = this.getPlaybackReferenceTime(this.ctx);
      this.lastClockSource = ref.source;
      const offsetMs = Math.max(0, Math.round((ref.timeSec - this.pendingOnsetCtxTimeSec) * 1000));
      this.lastAudioStartOffsetMs = offsetMs;
      this.onsetOffsetsMs.push(offsetMs);
      if (this.onsetOffsetsMs.length > MAX_OFFSET_HISTORY) {
        this.onsetOffsetsMs.shift();
      }
      this.pendingOnsetCtxTimeSec = null;
    }
    return target;
  }

  /**
   * Called by the animation loop on the first rendered frame confirming `mouthClosed === true`
   * after an `interrupt()` call, keeping audio-stop and mouth-close latencies cleanly separated.
   */
  markMouthClosedAfterInterrupt(): void {
    if (!this.awaitingMouthCloseAfterInterrupt || this.lastInterruptWallMs === null) {
      return;
    }
    this.interruptToMouthCloseMs = Math.round((performance.now() - this.lastInterruptWallMs) * 100) / 100;
    this.awaitingMouthCloseAfterInterrupt = false;
  }

  isPlaying(): boolean {
    return this.activeSources.size > 0;
  }

  getActiveSourceCount(): number {
    return this.activeSources.size;
  }

  /** Stops and disconnects EVERY active/queued AudioBufferSourceNode immediately. */
  interrupt(): void {
    const startMs = performance.now();
    const hadActive = this.activeSources.size > 0;
    for (const source of Array.from(this.activeSources)) {
      try {
        source.onended = null;
        source.stop(0);
      } catch {
        // Already stopped or never started
      }
      try {
        source.disconnect();
      } catch {
        // Ignore disconnect race
      }
      this.activeSources.delete(source);
    }
    this.nextStartTimeSec = 0;
    this.pendingOnsetCtxTimeSec = null;
    this.lastInterruptStopMs = Math.round((performance.now() - startMs) * 100) / 100;
    if (hadActive) {
      this.lastInterruptWallMs = startMs;
      this.awaitingMouthCloseAfterInterrupt = true;
    }
    this.onPlaybackChange?.(false);
  }

  getTelemetry(): PlaybackTelemetry {
    const baseLat = this.ctx?.baseLatency;
    const outLat = this.ctx?.outputLatency;
    return {
      isPlaying: this.activeSources.size > 0,
      activeSources: this.activeSources.size,
      scheduledEndTimeSec: this.nextStartTimeSec,
      currentContextTimeSec: this.ctx?.currentTime ?? 0,
      lastAudioStartOffsetMs: this.lastAudioStartOffsetMs,
      offsetMedianMs: computeMedian(this.onsetOffsetsMs),
      offsetWorstMs: this.onsetOffsetsMs.length > 0 ? Math.max(...this.onsetOffsetsMs) : null,
      offsetSamples: this.onsetOffsetsMs.length,
      offsetClockSource: this.lastClockSource,
      baseLatencyMs:
        typeof baseLat === 'number' && Number.isFinite(baseLat) ? Math.round(baseLat * 10000) / 10 : null,
      outputLatencyMs:
        typeof outLat === 'number' && Number.isFinite(outLat) ? Math.round(outLat * 10000) / 10 : null,
      lastInterruptStopMs: this.lastInterruptStopMs,
      interruptToMouthCloseMs: this.interruptToMouthCloseMs,
      sampleRateHz: this.ctx?.sampleRate ?? GEMINI_OUTPUT_SAMPLE_RATE_HZ,
      activeFftSize: this.analyser?.fftSize ?? this.fftSize,
      smoothingTimeConstant: this.analyser?.smoothingTimeConstant ?? this.smoothingTimeConstant
    };
  }

  async dispose(): Promise<void> {
    if (this.disposed) return;
    this.disposed = true;
    this.interrupt();
    try {
      this.gainNode?.disconnect();
      this.analyser?.disconnect();
    } catch {
      // ignore
    }
    const ctx = this.ctx;
    this.ctx = null;
    this.gainNode = null;
    this.analyser = null;
    this.freqBins = null;
    this.timeDomain = null;
    if (ctx) {
      await ctx.close();
    }
  }
}
