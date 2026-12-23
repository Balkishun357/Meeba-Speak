export const GEMINI_INPUT_SAMPLE_RATE_HZ = 16_000;

/**
 * Pure helper to resample arbitrary Float32 mono audio to 16 kHz PCM16 LE bytes
 * (also directly unit-testable outside AudioWorklet runtime).
 */
export function resampleToPcm16Le(
  input: Float32Array,
  inputSampleRateHz: number,
  targetSampleRateHz = GEMINI_INPUT_SAMPLE_RATE_HZ
): Uint8Array {
  if (input.length === 0 || inputSampleRateHz <= 0 || targetSampleRateHz <= 0) {
    return new Uint8Array(0);
  }
  const ratio = inputSampleRateHz / targetSampleRateHz;
  const outSamples = Math.max(1, Math.floor(input.length / ratio));
  const out = new Uint8Array(outSamples * 2);
  const view = new DataView(out.buffer, out.byteOffset, out.byteLength);

  for (let i = 0; i < outSamples; i++) {
    const pos = i * ratio;
    const idx0 = Math.floor(pos);
    const frac = pos - idx0;
    const s0 = input[idx0] ?? 0;
    const s1 = input[idx0 + 1] ?? s0;
    const sample = Math.max(-1, Math.min(1, s0 + (s1 - s0) * frac));
    view.setInt16(i * 2, sample < 0 ? Math.round(sample * 32768) : Math.round(sample * 32767), true);
  }
  return out;
}

export interface MicCaptureCallbacks {
  onPcm16Chunk: (chunkBytes: Uint8Array) => void;
  onError: (message: string) => void;
}

/**
 * Microphone capture controller preferring AudioWorklet with strict permission-denial handling
 * and complete teardown on disconnect or page unload.
 */
export class AudioWorkletMicCapture {
  private stream: MediaStream | null = null;
  private ctx: AudioContext | null = null;
  private source: MediaStreamAudioSourceNode | null = null;
  private worklet: AudioWorkletNode | null = null;
  private muted = false;
  private actualSampleRateHz = 0;

  async start(callbacks: MicCaptureCallbacks): Promise<{ sampleRateHz: number }> {
    if (this.stream) {
      return { sampleRateHz: this.actualSampleRateHz };
    }
    if (!navigator.mediaDevices?.getUserMedia) {
      const msg = 'Microphone API (getUserMedia) is unavailable in this browser context.';
      callbacks.onError(msg);
      throw new Error(msg);
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        audio: {
          channelCount: 1,
          echoCancellation: true,
          noiseSuppression: true,
          autoGainControl: true
        }
      });
      const ctx = new (window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext)();
      await ctx.audioWorklet.addModule('/worklets/pcm16-capture-processor.js');
      const source = ctx.createMediaStreamSource(stream);
      const worklet = new AudioWorkletNode(ctx, 'pcm16-capture-processor');
      worklet.port.onmessage = (event) => {
        if (event.data?.type === 'pcm16' && event.data.buffer instanceof ArrayBuffer) {
          callbacks.onPcm16Chunk(new Uint8Array(event.data.buffer));
        }
      };
      source.connect(worklet);
      // Do NOT connect mic worklet to destination (prevents acoustic feedback).

      this.stream = stream;
      this.ctx = ctx;
      this.source = source;
      this.worklet = worklet;
      this.actualSampleRateHz = ctx.sampleRate;
      this.setMuted(this.muted);
      return { sampleRateHz: ctx.sampleRate };
    } catch (err) {
      this.stop();
      const name = err instanceof Error ? err.name : '';
      const msg =
        name === 'NotAllowedError' || name === 'PermissionDeniedError'
          ? 'Microphone permission was denied. Allow microphone access and retry.'
          : err instanceof Error
            ? `Microphone capture failed: ${err.message}`
            : 'Microphone capture failed.';
      callbacks.onError(msg);
      throw new Error(msg);
    }
  }

  setMuted(muted: boolean): void {
    this.muted = muted;
    this.worklet?.port.postMessage({ muted });
  }

  isMuted(): boolean {
    return this.muted;
  }

  isRunning(): boolean {
    return this.stream !== null;
  }

  stop(): void {
    try {
      this.worklet?.port.close();
      this.worklet?.disconnect();
    } catch {
      // ignore
    }
    try {
      this.source?.disconnect();
    } catch {
      // ignore
    }
    this.stream?.getTracks().forEach((t) => {
      try {
        t.stop();
      } catch {
        // ignore
      }
    });
    const ctx = this.ctx;
    this.ctx = null;
    this.stream = null;
    this.source = null;
    this.worklet = null;
    this.actualSampleRateHz = 0;
    if (ctx) {
      void ctx.close().catch(() => undefined);
    }
  }
}
