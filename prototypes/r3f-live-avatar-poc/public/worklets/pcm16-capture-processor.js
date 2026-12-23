/**
 * AudioWorkletProcessor that resamples arbitrary browser microphone sample rates
 * (e.g., 44.1 kHz or 48 kHz) explicitly to 16,000 Hz, 16-bit signed PCM, mono, little-endian.
 *
 * Replaces deprecated ScriptProcessorNode for off-main-thread low-jitter capture.
 */
class Pcm16CaptureProcessor extends AudioWorkletProcessor {
  constructor() {
    super();
    this.targetSampleRate = 16000;
    this.chunkSamples = 640; // 40 ms @ 16 kHz -> 1280 bytes
    this.buffer = new Int16Array(this.chunkSamples);
    this.bufferIndex = 0;
    this.resampleCursor = 0;
    this.muted = false;
    this.port.onmessage = (event) => {
      if (event.data && typeof event.data.muted === 'boolean') {
        this.muted = event.data.muted;
      }
    };
  }

  process(inputs) {
    const input = inputs[0];
    if (!input || !input[0] || input[0].length === 0) {
      return true;
    }
    const mono = input[0];
    const ratio = sampleRate / this.targetSampleRate;

    if (this.muted) {
      return true;
    }

    let pos = this.resampleCursor;
    while (pos < mono.length) {
      const idx0 = Math.floor(pos);
      const frac = pos - idx0;
      const s0 = mono[idx0] || 0;
      const s1 = idx0 + 1 < mono.length ? mono[idx0 + 1] : s0;
      const interpolated = s0 + (s1 - s0) * frac;
      const clamped = Math.max(-1, Math.min(1, interpolated));
      this.buffer[this.bufferIndex++] = clamped < 0 ? Math.round(clamped * 32768) : Math.round(clamped * 32767);

      if (this.bufferIndex >= this.chunkSamples) {
        const outBytes = new ArrayBuffer(this.chunkSamples * 2);
        const outView = new DataView(outBytes);
        for (let i = 0; i < this.chunkSamples; i++) {
          outView.setInt16(i * 2, this.buffer[i], true);
        }
        this.port.postMessage(
          { type: 'pcm16', sampleRate: this.targetSampleRate, buffer: outBytes },
          [outBytes]
        );
        this.bufferIndex = 0;
      }
      pos += ratio;
    }
    this.resampleCursor = pos - mono.length;
    return true;
  }
}

registerProcessor('pcm16-capture-processor', Pcm16CaptureProcessor);
