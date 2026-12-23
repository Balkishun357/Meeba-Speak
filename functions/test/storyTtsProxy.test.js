"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const {
  MAX_SEGMENT_CHARS,
  validateTtsRequest,
  estimateCostUsd,
  buildGeminiTtsRequestBody,
  buildSarvamTtsRequestBody,
  buildElevenLabsTtsRequestBody,
  wrapPcm16LeToWav,
  sanitizeErrorMessage,
  fetchWithTimeoutAndRetry,
  handleStoryTtsRequest,
} = require("../storyTtsProxy");

test("rejects unauthenticated requests", () => {
  const res = validateTtsRequest({ text: "Hello", narratorId: "DADI" }, null);
  assert.equal(res.ok, false);
  assert.equal(res.status, 401);
});

test("rejects oversized text segments to bound API cost", () => {
  const res = validateTtsRequest(
    { text: "a".repeat(MAX_SEGMENT_CHARS + 1), narratorId: "DADI" },
    { uid: "guardian-1" }
  );
  assert.equal(res.ok, false);
  assert.equal(res.status, 413);
});

test("rejects unknown narrator personas", () => {
  const res = validateTtsRequest(
    { text: "Namaste", narratorId: "REAL_PERSON_CLONE" },
    { uid: "guardian-1" }
  );
  assert.equal(res.ok, false);
  assert.equal(res.status, 400);
});

test("clamps energy and pace strictly in bedtime mode", () => {
  const res = validateTtsRequest(
    {
      provider: "GEMINI_CLOUD_PROXY",
      text: "So jao mere bacchon.",
      language: "Hinglish",
      narratorId: "NANI",
      energy: 0.95,
      pace: 1.25,
      bedtimeMode: true,
    },
    { uid: "guardian-1" }
  );
  assert.equal(res.ok, true);
  assert.ok(res.normalized.energy <= 0.34);
  assert.ok(res.normalized.pace <= 0.88);
});

test("builds Gemini TTS, Sarvam, and ElevenLabs payloads cleanly", () => {
  const validated = validateTtsRequest(
    {
      provider: "ELEVENLABS_CLOUD_PROXY",
      text: "पीकू आम के पेड़ पर रहती थी।",
      language: "Hindi",
      narratorId: "DADI",
      voiceName: "Aoede",
      sarvamVoice: "anushka",
      stylePrompt: "Warm loving Dadi",
    },
    { uid: "guardian-1" }
  );
  const gemini = buildGeminiTtsRequestBody(validated.normalized);
  assert.deepEqual(gemini.generationConfig.responseModalities, ["AUDIO"]);
  assert.equal(gemini.generationConfig.speechConfig.voiceConfig.prebuiltVoiceConfig.voiceName, "Aoede");

  const sarvam = buildSarvamTtsRequestBody(validated.normalized);
  assert.equal(sarvam.target_language_code, "hi-IN");
  assert.equal(sarvam.model, "bulbul:v3");
  assert.equal(sarvam.text, "पीकू आम के पेड़ पर रहती थी।");
  // Legacy bulbul:v2 name 'anushka' MUST map cleanly to official bulbul:v3 speaker 'kavitha'
  assert.equal(sarvam.speaker, "kavitha");

  const eleven = buildElevenLabsTtsRequestBody(validated.normalized);
  assert.equal(eleven.model_id, "eleven_multilingual_v2");
  assert.equal(eleven.text, "पीकू आम के पेड़ पर रहती थी।");
  assert.ok(estimateCostUsd("ELEVENLABS_CLOUD_PROXY", 1000) > estimateCostUsd("GEMINI_CLOUD_PROXY", 1000));
});

test("wraps raw PCM-16LE into valid 44-byte RIFF WAVE container", () => {
  const pcm = Buffer.alloc(480, 0);
  const wav = wrapPcm16LeToWav(pcm, 24000, 1);
  assert.equal(wav.length, 44 + pcm.length);
  assert.equal(wav.toString("ascii", 0, 4), "RIFF");
  assert.equal(wav.toString("ascii", 8, 12), "WAVE");
  assert.equal(wav.readUInt32LE(24), 24000);
  assert.equal(wav.readUInt16LE(22), 1);
  assert.equal(wav.readUInt32LE(40), pcm.length);
});

test("fail-closed guardian consent check rejects missing/false consent and quota exhaustion", async () => {
  const basePayload = {
    provider: "GEMINI_CLOUD_PROXY",
    text: "Namaste bacchon!",
    language: "Hinglish",
    narratorId: "DADI",
  };

  // Consent false -> 403
  const denied = await handleStoryTtsRequest({
    payload: basePayload,
    auth: { uid: "g-1" },
    getGuardianAiConsent: async () => false,
    secrets: { geminiApiKey: "fake-key" },
  });
  assert.equal(denied.ok, false);
  assert.equal(denied.status, 403);

  // Consent lookup error -> 503 fail-closed
  const lookupErr = await handleStoryTtsRequest({
    payload: basePayload,
    auth: { uid: "g-1" },
    getGuardianAiConsent: async () => {
      throw new Error("db down");
    },
  });
  assert.equal(lookupErr.ok, false);
  assert.equal(lookupErr.status, 503);

  // Quota exceeded -> 429
  const limited = await handleStoryTtsRequest({
    payload: basePayload,
    auth: { uid: "g-1" },
    getGuardianAiConsent: async () => true,
    checkAndConsumeQuota: async () => ({ allowed: false, reason: "Rate limit" }),
    secrets: { geminiApiKey: "fake-key" },
  });
  assert.equal(limited.ok, false);
  assert.equal(limited.status, 429);
});

test("retries transient HTTP 503 once and returns framed WAV from Gemini response", async () => {
  let calls = 0;
  const fakeFetch = async () => {
    calls++;
    if (calls === 1) {
      return { ok: false, status: 503 };
    }
    return {
      ok: true,
      status: 200,
      async json() {
        return {
          candidates: [
            {
              content: {
                parts: [
                  {
                    inlineData: {
                      mimeType: "audio/L16;rate=24000",
                      data: Buffer.alloc(160, 1).toString("base64"),
                    },
                  },
                ],
              },
            },
          ],
        };
      },
    };
  };

  const res = await handleStoryTtsRequest({
    payload: {
      provider: "GEMINI_CLOUD_PROXY",
      text: "Aao kahani sunein.",
      language: "Hinglish",
      narratorId: "DADI",
    },
    auth: { uid: "g-1" },
    getGuardianAiConsent: async () => true,
    checkAndConsumeQuota: async () => ({ allowed: true }),
    secrets: { geminiApiKey: "fake-key" },
    fetchOpts: { fetchImpl: fakeFetch, maxRetries: 1, backoffMs: 1 },
  });

  assert.equal(calls, 2);
  assert.equal(res.ok, true);
  assert.equal(res.mimeType, "audio/wav");
  const wav = Buffer.from(res.audioBase64, "base64");
  assert.equal(wav.toString("ascii", 0, 4), "RIFF");
});

test("sanitizes secret fragments from upstream error messages", () => {
  const cleaned = sanitizeErrorMessage(
    new Error("Bad key AIzaSyD1234567890abcdef and sk_live_abcdef12345 and Bearer abc.def.ghi")
  );
  assert.ok(!cleaned.includes("AIzaSyD"));
  assert.ok(!cleaned.includes("sk_live_"));
  assert.ok(!cleaned.includes("abc.def.ghi"));
});

test("fetchWithTimeoutAndRetry aborts timed-out requests safely", async () => {
  const slowFetch = (_url, opts) =>
    new Promise((_resolve, reject) => {
      opts.signal.addEventListener("abort", () => reject(new Error("aborted")));
    });
  await assert.rejects(() =>
    fetchWithTimeoutAndRetry("https://example.com", {}, { fetchImpl: slowFetch, timeoutMs: 25, maxRetries: 0 })
  );
});

test("rejects unlinked learnerId with 403 before synthesis", async () => {
  const res = await handleStoryTtsRequest({
    payload: {
      provider: "GEMINI_CLOUD_PROXY",
      text: "Hello Piku.",
      learnerId: "other_child_99",
      narratorId: "DADI",
    },
    auth: { uid: "g-1" },
    verifyGuardianChildLink: async () => false,
    getGuardianAiConsent: async () => true,
    secrets: { geminiApiKey: "fake-key" },
  });
  assert.equal(res.ok, false);
  assert.equal(res.status, 403);
});

test("discards audio and returns 403 when guardian revokes consent during synthesis", async () => {
  let consentCalls = 0;
  const fakeFetch = async () => ({
    ok: true,
    status: 200,
    async json() {
      return {
        candidates: [
          {
            content: {
              parts: [
                {
                  inlineData: {
                    mimeType: "audio/L16;rate=24000",
                    data: Buffer.alloc(160, 2).toString("base64"),
                  },
                },
              ],
            },
          },
        ],
      };
    },
  });

  const res = await handleStoryTtsRequest({
    payload: {
      provider: "GEMINI_CLOUD_PROXY",
      text: "Aao kahani sunein.",
      language: "Hinglish",
      narratorId: "DADI",
    },
    auth: { uid: "g-1" },
    getGuardianAiConsent: async () => {
      consentCalls++;
      // Allowed on pre-check, revoked before returning synthesized audio
      return consentCalls === 1;
    },
    secrets: { geminiApiKey: "fake-key" },
    fetchOpts: { fetchImpl: fakeFetch, maxRetries: 0 },
  });

  assert.equal(consentCalls, 2);
  assert.equal(res.ok, false);
  assert.equal(res.status, 403);
  assert.equal(res.audioBase64, undefined);
});

test("ElevenLabs rejects missing ELEVENLABS_VOICE_ID with 503 instead of inventing an ID", async () => {
  const res = await handleStoryTtsRequest({
    payload: {
      provider: "ELEVENLABS_CLOUD_PROXY",
      text: "Namaste",
      language: "Hindi",
      narratorId: "DADI",
    },
    auth: { uid: "g-1" },
    getGuardianAiConsent: async () => true,
    secrets: { elevenLabsApiKey: "fake-key", elevenLabsVoiceId: "" },
  });
  assert.equal(res.ok, false);
  assert.equal(res.status, 503);
});
