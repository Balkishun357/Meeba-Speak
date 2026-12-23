import { describe, it, expect, vi, afterEach } from 'vitest';
import {
  GeminiLiveClient,
  validateEphemeralToken,
  GEMINI_LIVE_CONSTRAINED_WS_BASE,
  type WebSocketLike,
  type GeminiLiveConnectionStatus
} from '../live/geminiLiveClient';
import {
  resampleToPcm16Le,
  AudioWorkletMicCapture
} from '../audio/micCapture';

function createFakeWebSocket() {
  const sent: string[] = [];
  let closed: { code?: number; reason?: string } | null = null;
  const ws: WebSocketLike = {
    readyState: 1,
    onopen: null,
    onmessage: null,
    onerror: null,
    onclose: null,
    send: vi.fn((data: string) => {
      sent.push(data);
    }),
    close: vi.fn((code?: number, reason?: string) => {
      ws.readyState = 3;
      closed = { code, reason };
    })
  };
  return {
    ws,
    sent,
    getClosed: () => closed
  };
}

describe('validateEphemeralToken', () => {
  const now = 1_700_000_000_000;

  it('rejects missing or empty token', () => {
    expect(validateEphemeralToken(null, now).valid).toBe(false);
    expect(validateEphemeralToken(undefined, now).valid).toBe(false);
    expect(validateEphemeralToken({ token: '   ', expiresAtMs: now + 60_000 }, now).valid).toBe(false);
  });

  it('rejects permanent Gemini API keys (AIza...) in browser JS', () => {
    const res = validateEphemeralToken(
      { token: 'AIzaSyFakePermanentKeyValue1234567890', expiresAtMs: now + 60_000 },
      now
    );
    expect(res.valid).toBe(false);
    expect(res.reason).toMatch(/permanent/i);
  });

  it('rejects expired or near-expiry ephemeral tokens', () => {
    expect(
      validateEphemeralToken({ token: 'eph_tok_12345678', expiresAtMs: now - 1000 }, now).valid
    ).toBe(false);
    expect(
      validateEphemeralToken({ token: 'eph_tok_12345678', expiresAtMs: now + 2000 }, now).valid
    ).toBe(false);
  });

  it('accepts valid short-lived ephemeral tokens', () => {
    expect(
      validateEphemeralToken({ token: 'eph_tok_valid_12345678', expiresAtMs: now + 120_000 }, now)
    ).toEqual({ valid: true });
  });
});

describe('GeminiLiveClient', () => {
  it('refuses to open WebSocket when token is missing, expired, or permanent AIza key', () => {
    const wsFactory = vi.fn();
    const client = new GeminiLiveClient(wsFactory);
    const statuses: GeminiLiveConnectionStatus[] = [];

    client.connect(
      { token: 'AIzaSyForbiddenKey1234567890abcdef', expiresAtMs: Date.now() + 60_000 },
      {
        onStatusChange: (s) => statuses.push(s),
        onAudioChunk24k: () => undefined,
        onInterrupted: () => undefined,
        onTurnComplete: () => undefined
      }
    );

    expect(wsFactory).not.toHaveBeenCalled();
    expect(client.getStatus()).toBe('error');
    expect(statuses).toEqual(['error']);
  });

  it('handles WebSocket factory failure and runtime onerror cleanly', () => {
    const failingFactory = vi.fn(() => {
      throw new Error('network blocked');
    });
    const client1 = new GeminiLiveClient(failingFactory);
    const statuses1: GeminiLiveConnectionStatus[] = [];
    client1.connect(
      { token: 'eph_valid_token_12345', expiresAtMs: Date.now() + 60_000 },
      {
        onStatusChange: (s) => statuses1.push(s),
        onAudioChunk24k: () => undefined,
        onInterrupted: () => undefined,
        onTurnComplete: () => undefined
      }
    );
    expect(statuses1).toEqual(['connecting', 'error']);

    const fake = createFakeWebSocket();
    const client2 = new GeminiLiveClient(() => fake.ws);
    const statuses2: GeminiLiveConnectionStatus[] = [];
    client2.connect(
      { token: 'eph_valid_token_12345', expiresAtMs: Date.now() + 60_000 },
      {
        onStatusChange: (s) => statuses2.push(s),
        onAudioChunk24k: () => undefined,
        onInterrupted: () => undefined,
        onTurnComplete: () => undefined
      }
    );
    fake.ws.onerror?.();
    fake.ws.onclose?.({ code: 1006, reason: '' });
    expect(client2.getStatus()).toBe('error');
    expect(client2.isSetupComplete()).toBe(false);
    expect(statuses2).toEqual(['connecting', 'error']);
  });

  it('gates 16 kHz PCM input on setupComplete, routes 24 kHz audio/events, and tears down cleanly', () => {
    let connectedUrl = '';
    const fake = createFakeWebSocket();
    const client = new GeminiLiveClient((url) => {
      connectedUrl = url;
      return fake.ws;
    });

    const statuses: GeminiLiveConnectionStatus[] = [];
    const chunks: Uint8Array[] = [];
    const transcripts: Array<[string, string]> = [];
    const onInterrupted = vi.fn();
    const onTurnComplete = vi.fn();
    const onGoAway = vi.fn();

    client.connect(
      {
        token: 'eph_valid_token_987654',
        expiresAtMs: Date.now() + 120_000,
        model: 'models/gemini-3.8-live'
      },
      {
        onStatusChange: (s) => statuses.push(s),
        onAudioChunk24k: (bytes) => chunks.push(bytes),
        onInterrupted,
        onTurnComplete,
        onTranscript: (speaker, text) => transcripts.push([speaker, text]),
        onGoAway
      }
    );

    expect(connectedUrl).toBe(`${GEMINI_LIVE_CONSTRAINED_WS_BASE}?access_token=eph_valid_token_987654`);

    fake.ws.onopen?.();
    expect(fake.sent).toHaveLength(1);
    const setupMsg = JSON.parse(fake.sent[0]) as { setup: { model: string; generationConfig: { responseModalities: string[] } } };
    expect(setupMsg.setup.model).toBe('models/gemini-3.8-live');
    expect(setupMsg.setup.generationConfig.responseModalities).toEqual(['AUDIO']);

    // MUST refuse audio before setupComplete
    expect(client.sendAudioChunk16k(new Uint8Array([1, 2, 3, 4]))).toBe(false);
    expect(fake.sent).toHaveLength(1);

    // Server confirms setupComplete
    fake.ws.onmessage?.({ data: JSON.stringify({ setupComplete: {} }) });
    expect(client.isSetupComplete()).toBe(true);
    expect(client.sendAudioChunk16k(new Uint8Array([1, 2, 3, 4]))).toBe(true);
    expect(fake.sent).toHaveLength(2);
    const audioMsg = JSON.parse(fake.sent[1]) as { realtimeInput: { audio: { mimeType: string; data: string } } };
    expect(audioMsg.realtimeInput.audio.mimeType).toBe('audio/pcm;rate=16000');

    // Server sends audio chunk + transcripts + interrupted + turnComplete + goAway
    const samplePcm = btoa(String.fromCharCode(0x12, 0x34, 0x56, 0x78));
    fake.ws.onmessage?.({
      data: JSON.stringify({
        goAway: { timeLeft: '10s' },
        serverContent: {
          interrupted: true,
          turnComplete: true,
          inputTranscription: { text: 'Hello' },
          outputTranscription: { text: 'Hi!' },
          modelTurn: {
            parts: [{ inlineData: { mimeType: 'audio/pcm;rate=24000', data: samplePcm } }]
          }
        }
      })
    });

    expect(onGoAway).toHaveBeenCalledWith('10s');
    expect(onInterrupted).toHaveBeenCalledTimes(1);
    expect(onTurnComplete).toHaveBeenCalledTimes(1);
    expect(transcripts).toEqual([
      ['child', 'Hello'],
      ['coach', 'Hi!']
    ]);
    expect(chunks).toHaveLength(1);
    expect(Array.from(chunks[0])).toEqual([0x12, 0x34, 0x56, 0x78]);

    // Clean teardown clears handlers and closes socket
    client.disconnect();
    expect(fake.ws.onopen).toBeNull();
    expect(fake.ws.onmessage).toBeNull();
    expect(fake.ws.onerror).toBeNull();
    expect(fake.ws.onclose).toBeNull();
    expect(fake.getClosed()).toEqual({ code: 1000, reason: 'client_disconnect' });
    expect(client.isSetupComplete()).toBe(false);
    expect(client.getStatus()).toBe('disconnected');
    expect(statuses).toEqual(['connecting', 'awaiting_setup', 'ready', 'disconnected']);
  });
});

describe('resampleToPcm16Le & AudioWorkletMicCapture', () => {
  const originalMediaDevices = navigator.mediaDevices;

  afterEach(() => {
    Object.defineProperty(navigator, 'mediaDevices', {
      configurable: true,
      value: originalMediaDevices
    });
  });

  it('resamples 48 kHz Float32 mono audio to exact 16 kHz PCM16 LE bytes', () => {
    const input48k = new Float32Array(480); // 10 ms @ 48 kHz -> 160 samples @ 16 kHz
    input48k.fill(0.5);
    const out = resampleToPcm16Le(input48k, 48_000, 16_000);
    expect(out.byteLength).toBe(160 * 2);

    const view = new DataView(out.buffer, out.byteOffset, out.byteLength);
    expect(view.getInt16(0, true)).toBeCloseTo(16384, -1);
    expect(view.getInt16(318, true)).toBeCloseTo(16384, -1);
  });

  it('returns empty buffer for invalid or empty input', () => {
    expect(resampleToPcm16Le(new Float32Array(0), 48_000).byteLength).toBe(0);
    expect(resampleToPcm16Le(new Float32Array(100), 0).byteLength).toBe(0);
  });

  it('reports friendly error and stays stopped when microphone permission is denied', async () => {
    const permErr = new Error('Permission denied');
    permErr.name = 'NotAllowedError';
    Object.defineProperty(navigator, 'mediaDevices', {
      configurable: true,
      value: {
        getUserMedia: vi.fn(async () => {
          throw permErr;
        })
      }
    });

    const mic = new AudioWorkletMicCapture();
    const errors: string[] = [];
    await expect(
      mic.start({
        onPcm16Chunk: () => undefined,
        onError: (msg) => errors.push(msg)
      })
    ).rejects.toThrow(/denied/i);

    expect(mic.isRunning()).toBe(false);
    expect(errors).toHaveLength(1);
    expect(errors[0]).toMatch(/permission was denied/i);
  });
});
