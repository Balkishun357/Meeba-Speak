/**
 * Stage 3 — Official Gemini Live API Constrained WebSocket Client (ephemeral token ONLY).
 *
 * Security guarantees:
 * - NEVER accepts or embeds a permanent Gemini API key in browser JavaScript.
 * - Requires a short-lived ephemeral token issued by an approved backend (`/v1beta/auth_tokens`).
 * - Rejects missing or expired tokens before opening any WebSocket.
 * - Never logs authentication tokens, child speech, or raw PCM bytes.
 *
 * Verified API specification:
 * - Current Meeba Speak Live models: `gemini-3.8-live` (primary), `gemini-4-live` (alternative).
 * - Constrained WS endpoint (ephemeral token):
 *   wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContentConstrained?access_token=<TOKEN>
 * - Input PCM: `audio/pcm;rate=16000` (16 kHz, 16-bit LE mono), ONLY sent AFTER `setupComplete`.
 * - Output PCM: 24 kHz, 16-bit LE mono.
 */

export const DEFAULT_GEMINI_LIVE_MODEL = 'models/gemini-3.8-live';
export const GEMINI_LIVE_CONSTRAINED_WS_BASE =
  'wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContentConstrained';

export interface EphemeralTokenPayload {
  token: string;
  expiresAtMs: number;
  model?: string;
}

export interface WebSocketLike {
  readyState: number;
  onopen: (() => void) | null;
  onmessage: ((ev: { data: string | ArrayBuffer | Blob }) => void) | null;
  onerror: (() => void) | null;
  onclose: ((ev: { code: number; reason: string }) => void) | null;
  send(data: string): void;
  close(code?: number, reason?: string): void;
}

export type GeminiLiveConnectionStatus =
  | 'disconnected'
  | 'connecting'
  | 'awaiting_setup'
  | 'ready'
  | 'error'
  | 'closed';

export interface GeminiLiveCallbacks {
  onStatusChange: (status: GeminiLiveConnectionStatus, detail?: string) => void;
  onAudioChunk24k: (pcmBytes: Uint8Array) => void;
  onInterrupted: () => void;
  onTurnComplete: () => void;
  onTranscript?: (speaker: 'child' | 'coach', text: string) => void;
  onGoAway?: (timeLeft?: string) => void;
}

export function validateEphemeralToken(
  payload: EphemeralTokenPayload | null | undefined,
  nowMs = Date.now()
): { valid: boolean; reason?: string } {
  if (!payload || typeof payload.token !== 'string' || payload.token.trim().length < 8) {
    return { valid: false, reason: 'Missing ephemeral token. Configure a backend /v1beta/auth_tokens issuer.' };
  }
  if (/^AIza[0-9A-Za-z_-]{20,}$/.test(payload.token.trim())) {
    return {
      valid: false,
      reason: 'Permanent Gemini API keys are strictly forbidden in browser JavaScript. Use a short-lived ephemeral token.'
    };
  }
  if (!Number.isFinite(payload.expiresAtMs) || payload.expiresAtMs <= nowMs + 5_000) {
    return { valid: false, reason: 'Ephemeral token is expired or near expiry.' };
  }
  return { valid: true };
}

export class GeminiLiveClient {
  private ws: WebSocketLike | null = null;
  private setupComplete = false;
  private status: GeminiLiveConnectionStatus = 'disconnected';
  private callbacks: GeminiLiveCallbacks | null = null;

  constructor(
    private readonly wsFactory: (url: string) => WebSocketLike = (url) => new WebSocket(url) as unknown as WebSocketLike
  ) {}

  getStatus(): GeminiLiveConnectionStatus {
    return this.status;
  }

  isSetupComplete(): boolean {
    return this.setupComplete;
  }

  private setStatus(status: GeminiLiveConnectionStatus, detail?: string): void {
    this.status = status;
    this.callbacks?.onStatusChange(status, detail);
  }

  connect(tokenPayload: EphemeralTokenPayload, callbacks: GeminiLiveCallbacks): void {
    this.disconnect();
    this.callbacks = callbacks;

    const check = validateEphemeralToken(tokenPayload);
    if (!check.valid) {
      this.setStatus('error', check.reason);
      return;
    }

    const model = tokenPayload.model ?? DEFAULT_GEMINI_LIVE_MODEL;
    const url = `${GEMINI_LIVE_CONSTRAINED_WS_BASE}?access_token=${encodeURIComponent(tokenPayload.token.trim())}`;
    this.setupComplete = false;
    this.setStatus('connecting', `Connecting (${model})`);

    let ws: WebSocketLike;
    try {
      ws = this.wsFactory(url);
    } catch {
      this.setStatus('error', 'Failed to open Gemini Live WebSocket connection.');
      return;
    }
    this.ws = ws;

    ws.onopen = () => {
      if (this.ws !== ws) return;
      this.setStatus('awaiting_setup', 'Sending session setup');
      ws.send(
        JSON.stringify({
          setup: {
            model,
            generationConfig: {
              responseModalities: ['AUDIO']
            },
            systemInstruction: {
              parts: [
                {
                  text:
                    'You are Meeba Speak AI Public Speaking Coach for children aged 4-18. ' +
                    'Be warm, supportive, concise (1-2 short sentences), and match the child language (English, Hindi, or Hinglish). ' +
                    'Never pretend to be human.'
                }
              ]
            },
            inputAudioTranscription: {},
            outputAudioTranscription: {}
          }
        })
      );
    };

    ws.onmessage = (event) => {
      if (this.ws !== ws) return;
      if (typeof event.data === 'string') {
        this.handleServerJson(event.data);
      }
    };

    ws.onerror = () => {
      if (this.ws !== ws) return;
      this.setupComplete = false;
      this.setStatus('error', 'Gemini Live WebSocket error.');
    };

    ws.onclose = (ev) => {
      if (this.ws !== ws) return;
      this.ws = null;
      this.setupComplete = false;
      if (this.status !== 'error') {
        this.setStatus('closed', ev.reason || `Closed (code ${ev.code})`);
      }
    };
  }

  /** Sends 16 kHz PCM16 LE mono chunk ONLY after server confirms `setupComplete`. */
  sendAudioChunk16k(pcmBytes: Uint8Array): boolean {
    if (!this.ws || !this.setupComplete || this.ws.readyState !== 1) {
      return false;
    }
    const base64 = uint8ToBase64(pcmBytes);
    this.ws.send(
      JSON.stringify({
        realtimeInput: {
          audio: {
            mimeType: 'audio/pcm;rate=16000',
            data: base64
          }
        }
      })
    );
    return true;
  }

  disconnect(): void {
    const ws = this.ws;
    this.ws = null;
    this.setupComplete = false;
    if (ws) {
      ws.onopen = null;
      ws.onmessage = null;
      ws.onerror = null;
      ws.onclose = null;
      try {
        ws.close(1000, 'client_disconnect');
      } catch {
        // ignore
      }
    }
    if (this.status !== 'disconnected') {
      this.setStatus('disconnected');
    }
  }

  private handleServerJson(raw: string): void {
    let msg: Record<string, unknown>;
    try {
      msg = JSON.parse(raw) as Record<string, unknown>;
    } catch {
      return;
    }

    if (msg.setupComplete !== undefined) {
      this.setupComplete = true;
      this.setStatus('ready', 'setupComplete received');
      return;
    }

    if (msg.goAway && typeof msg.goAway === 'object') {
      const timeLeft = (msg.goAway as { timeLeft?: string }).timeLeft;
      this.callbacks?.onGoAway?.(timeLeft);
    }

    const sc = msg.serverContent as
      | {
          interrupted?: boolean;
          turnComplete?: boolean;
          inputTranscription?: { text?: string };
          outputTranscription?: { text?: string };
          modelTurn?: { parts?: Array<{ inlineData?: { mimeType?: string; data?: string } }> };
        }
      | undefined;

    if (!sc) return;

    if (sc.interrupted) {
      this.callbacks?.onInterrupted();
    }

    const parts = sc.modelTurn?.parts;
    if (Array.isArray(parts)) {
      for (const part of parts) {
        const inline = part.inlineData;
        if (inline?.data && (!inline.mimeType || inline.mimeType.includes('pcm'))) {
          this.callbacks?.onAudioChunk24k(base64ToUint8(inline.data));
        }
      }
    }

    if (sc.inputTranscription?.text) {
      this.callbacks?.onTranscript?.('child', sc.inputTranscription.text);
    }
    if (sc.outputTranscription?.text) {
      this.callbacks?.onTranscript?.('coach', sc.outputTranscription.text);
    }
    if (sc.turnComplete) {
      this.callbacks?.onTurnComplete();
    }
  }
}

function uint8ToBase64(bytes: Uint8Array): string {
  let binary = '';
  for (let i = 0; i < bytes.byteLength; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary);
}

function base64ToUint8(base64: string): Uint8Array {
  const binary = atob(base64);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    out[i] = binary.charCodeAt(i);
  }
  return out;
}
