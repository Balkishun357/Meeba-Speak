"use strict";

/**
 * Production-hardened, testable server-side Story TTS proxy core (Phase 8.2).
 *
 * SECURITY & CONSENT GUARANTEES:
 * - Vendor API keys (GEMINI_API_KEY, SARVAM_API_KEY, ELEVENLABS_API_KEY) live strictly
 *   in Firebase Secret Manager — NEVER in Android source code or client responses.
 * - Requires verified Firebase Authentication UID before any upstream call.
 * - Validates guardian-child relationship when learnerId is provided.
 * - Enforces fail-closed guardian AI-processing consent BEFORE AND AFTER synthesis
 *   (missing doc, false, non-boolean, or revoked mid-flight -> HTTP 403, audio discarded).
 * - Enforces per-request character caps, per-minute rate limit, and daily character quota.
 * - Applies provider-specific upstream timeouts + bounded retry on transient 429/5xx/network errors.
 * - Official API payload alignment:
 *   - Gemini TTS: `gemini-2.5-flash-preview-tts` (`speechConfig.voiceConfig.prebuiltVoiceConfig`)
 *   - Sarvam AI:  `bulbul:v3` REST (`text`, `target_language_code`, official v3 speaker names)
 *   - ElevenLabs: `eleven_multilingual_v2` (requires configured voice ID; zero hardcoded invented IDs)
 * - Wraps raw Gemini PCM-16LE (24 kHz mono) into standards-compliant RIFF/WAVE so
 *   Android MediaPlayer plays cloud narration directly.
 * - Never logs child-identifiable story text, tokens, or vendor secrets.
 */

const MAX_SEGMENT_CHARS = 1200;
const MAX_REQUESTS_PER_MINUTE = 20;
const MAX_CHARS_PER_DAY = 35000;
const UPSTREAM_TIMEOUT_MS = 20000;
const RETRY_BACKOFF_MS = 350;

const GEMINI_TTS_MODEL = "gemini-2.5-flash-preview-tts";
const SARVAM_TTS_MODEL = "bulbul:v3";
const ELEVENLABS_TTS_MODEL = "eleven_multilingual_v2";

const PROVIDER_TIMEOUT_MS = {
  GEMINI_CLOUD_PROXY: 20000,
  SARVAM_BULBUL_PROXY: 15000,
  ELEVENLABS_CLOUD_PROXY: 22000,
  GOOGLE_CLOUD_CHIRP3_PROXY: 15000,
};

const ALLOWED_PROVIDERS = new Set([
  "GEMINI_CLOUD_PROXY",
  "SARVAM_BULBUL_PROXY",
  "ELEVENLABS_CLOUD_PROXY",
  "GOOGLE_CLOUD_CHIRP3_PROXY",
]);
const ALLOWED_NARRATORS = new Set(["DADI", "NANI", "STORY_MASTER", "MAGIC_STORYTELLER"]);
const SARVAM_V3_SPEAKERS = new Set([
  "shubh", "aditya", "rahul", "rohan", "amit", "dev", "ratan", "varun", "manan", "sumit",
  "kabir", "aayan", "ashutosh", "advait", "anand", "tarun", "sunny", "mani", "gokul", "vijay",
  "mohit", "rehan", "soham", "ritu", "priya", "neha", "pooja", "simran", "kavya", "ishita",
  "shreya", "roopa", "tanya", "shruti", "suhani", "kavitha", "rupali", "niharika",
]);
const NARRATOR_DEFAULT_SARVAM_V3 = {
  DADI: "kavitha",
  NANI: "roopa",
  STORY_MASTER: "shubh",
  MAGIC_STORYTELLER: "simran",
};
const RETRYABLE_HTTP_STATUS = new Set([429, 500, 502, 503, 504]);

function resolveSarvamV3Speaker(requested, narratorId) {
  const clean = String(requested || "").trim().toLowerCase();
  if (SARVAM_V3_SPEAKERS.has(clean)) return clean;
  return NARRATOR_DEFAULT_SARVAM_V3[narratorId] || "kavitha";
}

function validateTtsRequest(payload, auth) {
  if (!auth || !auth.uid) {
    return { ok: false, status: 401, error: "Authentication required for cloud narration." };
  }
  if (!payload || typeof payload !== "object") {
    return { ok: false, status: 400, error: "Invalid request payload." };
  }
  const provider = String(payload.provider || "GEMINI_CLOUD_PROXY").trim();
  if (!ALLOWED_PROVIDERS.has(provider)) {
    return { ok: false, status: 400, error: `Unsupported TTS provider: ${provider}` };
  }
  const text = String(payload.text || "").trim();
  if (!text) {
    return { ok: false, status: 400, error: "Segment text is required." };
  }
  if (text.length > MAX_SEGMENT_CHARS) {
    return {
      ok: false,
      status: 413,
      error: `Segment text exceeds ${MAX_SEGMENT_CHARS} characters.`,
    };
  }
  const narratorId = String(payload.narratorId || "DADI").trim().toUpperCase();
  if (!ALLOWED_NARRATORS.has(narratorId)) {
    return { ok: false, status: 400, error: `Unknown narrator persona: ${narratorId}` };
  }
  const rawLearnerId = payload.learnerId ? String(payload.learnerId).trim() : "";
  if (rawLearnerId && !/^[A-Za-z0-9_-]{1,80}$/.test(rawLearnerId)) {
    return { ok: false, status: 400, error: "Invalid learner identifier format." };
  }
  const bedtimeMode = Boolean(payload.bedtimeMode);
  const rawEnergy = Number(payload.energy);
  const safeEnergy = Number.isFinite(rawEnergy)
    ? Math.max(0.15, Math.min(bedtimeMode ? 0.34 : 0.85, rawEnergy))
    : bedtimeMode
      ? 0.24
      : 0.5;
  const rawPace = Number(payload.pace);
  const safePace = Number.isFinite(rawPace)
    ? Math.max(0.75, Math.min(bedtimeMode ? 0.88 : 1.15, rawPace))
    : 0.92;
  const rawElevenVoiceId = String(payload.elevenLabsVoiceId || "").trim().slice(0, 64);

  return {
    ok: true,
    normalized: {
      provider,
      text,
      learnerId: rawLearnerId || null,
      language: String(payload.language || "English").slice(0, 32),
      narratorId,
      voiceName: String(payload.voiceName || "Aoede").slice(0, 48),
      sarvamVoice: resolveSarvamV3Speaker(payload.sarvamVoice, narratorId),
      elevenLabsVoiceId: /^[A-Za-z0-9_-]{8,64}$/.test(rawElevenVoiceId) ? rawElevenVoiceId : "",
      chirpVoiceHi: String(payload.chirpVoiceHi || "hi-IN-Chirp3-HD-Aoede").slice(0, 64),
      chirpVoiceEn: String(payload.chirpVoiceEn || "en-IN-Chirp3-HD-Aoede").slice(0, 64),
      speakerType: payload.speakerType === "CHARACTER" ? "CHARACTER" : "NARRATOR",
      speakerName: String(payload.speakerName || narratorId).slice(0, 64),
      emotion: String(payload.emotion || "WARM_OPENING").slice(0, 32),
      energy: safeEnergy,
      pace: safePace,
      bedtimeMode,
      stylePrompt: String(payload.stylePrompt || "").slice(0, 600),
    },
  };
}

function estimateCostUsd(provider, charCount) {
  const safeChars = Math.max(0, Number(charCount) || 0);
  // Planning estimates only; actual vendor billing must be checked against invoices.
  const ratePer1k =
    provider === "GEMINI_CLOUD_PROXY"
      ? 0.015
      : provider === "ELEVENLABS_CLOUD_PROXY"
        ? 0.08
        : 0.03;
  return Number(((safeChars / 1000) * ratePer1k).toFixed(6));
}

function buildGeminiTtsRequestBody(normalized) {
  const prefix = normalized.stylePrompt
    ? `${normalized.stylePrompt}: `
    : "Speak warmly like a fictional Indian storyteller: ";
  return {
    contents: [
      {
        parts: [{ text: `${prefix}${normalized.text}` }],
      },
    ],
    generationConfig: {
      responseModalities: ["AUDIO"],
      speechConfig: {
        voiceConfig: {
          prebuiltVoiceConfig: {
            voiceName: normalized.voiceName,
          },
        },
      },
    },
  };
}

function buildSarvamTtsRequestBody(normalized) {
  const langLower = normalized.language.toLowerCase();
  const targetLang =
    langLower.includes("hindi") || langLower.includes("hinglish") ? "hi-IN" : "en-IN";
  return {
    text: normalized.text,
    target_language_code: targetLang,
    speaker: resolveSarvamV3Speaker(normalized.sarvamVoice, normalized.narratorId),
    pace: Math.max(0.5, Math.min(2.0, normalized.pace)),
    speech_sample_rate: 24000,
    model: SARVAM_TTS_MODEL,
  };
}

function buildElevenLabsTtsRequestBody(normalized) {
  return {
    text: normalized.text,
    model_id: ELEVENLABS_TTS_MODEL,
    voice_settings: {
      stability: normalized.bedtimeMode ? 0.72 : 0.48,
      similarity_boost: 0.75,
      style: normalized.bedtimeMode ? 0.08 : Math.min(0.45, normalized.energy),
      use_speaker_boost: true,
    },
  };
}

/**
 * Wraps headerless signed 16-bit little-endian PCM into a playable RIFF/WAVE container.
 */
function wrapPcm16LeToWav(pcmBuffer, sampleRate = 24000, channels = 1) {
  const dataBuf = Buffer.isBuffer(pcmBuffer) ? pcmBuffer : Buffer.from(pcmBuffer);
  const bitsPerSample = 16;
  const byteRate = sampleRate * channels * (bitsPerSample / 8);
  const blockAlign = channels * (bitsPerSample / 8);
  const header = Buffer.alloc(44);
  header.write("RIFF", 0);
  header.writeUInt32LE(36 + dataBuf.length, 4);
  header.write("WAVE", 8);
  header.write("fmt ", 12);
  header.writeUInt32LE(16, 16); // PCM chunk size
  header.writeUInt16LE(1, 20); // AudioFormat = PCM
  header.writeUInt16LE(channels, 22);
  header.writeUInt32LE(sampleRate, 24);
  header.writeUInt32LE(byteRate, 28);
  header.writeUInt16LE(blockAlign, 32);
  header.writeUInt16LE(bitsPerSample, 34);
  header.write("data", 36);
  header.writeUInt32LE(dataBuf.length, 40);
  return Buffer.concat([header, dataBuf]);
}

function sanitizeErrorMessage(err) {
  const raw = String((err && err.message) || "Upstream TTS synthesis failed.");
  return raw
    .replace(/AIza[0-9A-Za-z\-_]{10,}/g, "[REDACTED]")
    .replace(/Bearer\s+[0-9A-Za-z\-_.]+/gi, "Bearer [REDACTED]")
    .replace(/sk_[0-9A-Za-z\-_]{8,}/g, "[REDACTED]")
    .replace(/xi-[0-9A-Za-z\-_]{8,}/gi, "[REDACTED]")
    .slice(0, 180);
}

async function fetchWithTimeoutAndRetry(
  url,
  options,
  { fetchImpl = fetch, timeoutMs = UPSTREAM_TIMEOUT_MS, maxRetries = 1, backoffMs = RETRY_BACKOFF_MS } = {}
) {
  let lastError = null;
  for (let attempt = 0; attempt <= maxRetries; attempt++) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(new Error("Upstream TTS request timed out.")), timeoutMs);
    try {
      const response = await fetchImpl(url, { ...options, signal: controller.signal });
      clearTimeout(timer);
      if (response.ok || !RETRYABLE_HTTP_STATUS.has(response.status) || attempt === maxRetries) {
        return response;
      }
      lastError = new Error(`Upstream HTTP ${response.status}`);
    } catch (err) {
      clearTimeout(timer);
      lastError = err;
      if (attempt === maxRetries) throw lastError;
    }
    if (backoffMs > 0) {
      await new Promise((resolve) => setTimeout(resolve, backoffMs * (attempt + 1)));
    }
  }
  throw lastError || new Error("Upstream TTS request failed.");
}

async function callUpstreamProvider(normalized, secrets, fetchOpts = {}) {
  const startedAt = Date.now();
  const providerTimeout = fetchOpts.timeoutMs || PROVIDER_TIMEOUT_MS[normalized.provider] || UPSTREAM_TIMEOUT_MS;
  const effectiveFetchOpts = { ...fetchOpts, timeoutMs: providerTimeout };

  if (normalized.provider === "GEMINI_CLOUD_PROXY") {
    const apiKey = secrets.geminiApiKey;
    if (!apiKey) {
      return { ok: false, status: 503, error: "Gemini TTS credential is not configured on server." };
    }
    const url = `https://generativelanguage.googleapis.com/v1beta/models/${GEMINI_TTS_MODEL}:generateContent`;
    const body = buildGeminiTtsRequestBody(normalized);
    const resp = await fetchWithTimeoutAndRetry(
      url,
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "x-goog-api-key": apiKey,
        },
        body: JSON.stringify(body),
      },
      effectiveFetchOpts
    );
    if (!resp.ok) {
      return { ok: false, status: 502, error: `Gemini TTS returned HTTP ${resp.status}.` };
    }
    const data = await resp.json();
    const inline =
      data &&
      data.candidates &&
      data.candidates[0] &&
      data.candidates[0].content &&
      data.candidates[0].content.parts &&
      data.candidates[0].content.parts[0] &&
      data.candidates[0].content.parts[0].inlineData;
    if (!inline || !inline.data) {
      return { ok: false, status: 502, error: "Gemini TTS response missing inline audio data." };
    }
    const rawMime = String(inline.mimeType || "audio/L16;rate=24000");
    let audioBuffer = Buffer.from(inline.data, "base64");
    let mimeType = rawMime;
    let durationMs = 0;
    if (rawMime.toLowerCase().includes("l16") || rawMime.toLowerCase().includes("pcm")) {
      const rateMatch = /rate=(\d+)/i.exec(rawMime);
      const sampleRate = rateMatch ? Number(rateMatch[1]) : 24000;
      durationMs = Math.round((audioBuffer.length / (sampleRate * 2)) * 1000);
      audioBuffer = wrapPcm16LeToWav(audioBuffer, sampleRate, 1);
      mimeType = "audio/wav";
    }
    return {
      ok: true,
      audioBase64: audioBuffer.toString("base64"),
      mimeType,
      provider: normalized.provider,
      modelUsed: GEMINI_TTS_MODEL,
      voiceUsed: normalized.voiceName,
      durationMs,
      latencyMs: Math.max(1, Date.now() - startedAt),
      estimatedCostUsd: estimateCostUsd(normalized.provider, normalized.text.length),
      characterCount: normalized.text.length,
    };
  }

  if (normalized.provider === "SARVAM_BULBUL_PROXY") {
    const apiKey = secrets.sarvamApiKey;
    if (!apiKey) {
      return { ok: false, status: 503, error: "Sarvam AI credential is not configured on server." };
    }
    const body = buildSarvamTtsRequestBody(normalized);
    const resp = await fetchWithTimeoutAndRetry(
      "https://api.sarvam.ai/text-to-speech",
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "api-subscription-key": apiKey,
        },
        body: JSON.stringify(body),
      },
      effectiveFetchOpts
    );
    if (!resp.ok) {
      return { ok: false, status: 502, error: `Sarvam TTS returned HTTP ${resp.status}.` };
    }
    const data = await resp.json();
    const audioBase64 = data && Array.isArray(data.audios) ? String(data.audios[0] || "") : "";
    if (!audioBase64) {
      return { ok: false, status: 502, error: "Sarvam TTS response missing audio payload." };
    }
    return {
      ok: true,
      audioBase64,
      mimeType: "audio/wav",
      provider: normalized.provider,
      modelUsed: SARVAM_TTS_MODEL,
      voiceUsed: body.speaker,
      latencyMs: Math.max(1, Date.now() - startedAt),
      estimatedCostUsd: estimateCostUsd(normalized.provider, normalized.text.length),
      characterCount: normalized.text.length,
    };
  }

  if (normalized.provider === "ELEVENLABS_CLOUD_PROXY") {
    const apiKey = secrets.elevenLabsApiKey;
    if (!apiKey) {
      return { ok: false, status: 503, error: "ElevenLabs credential is not configured on server." };
    }
    const configuredVoiceId = normalized.elevenLabsVoiceId || String(secrets.elevenLabsVoiceId || "").trim();
    if (!configuredVoiceId) {
      return {
        ok: false,
        status: 503,
        error: "ElevenLabs voice ID is not configured on server (ELEVENLABS_VOICE_ID).",
      };
    }
    const voiceId = encodeURIComponent(configuredVoiceId);
    const resp = await fetchWithTimeoutAndRetry(
      `https://api.elevenlabs.io/v1/text-to-speech/${voiceId}?output_format=mp3_44100_128`,
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "xi-api-key": apiKey,
          Accept: "audio/mpeg",
        },
        body: JSON.stringify(buildElevenLabsTtsRequestBody(normalized)),
      },
      effectiveFetchOpts
    );
    if (!resp.ok) {
      return { ok: false, status: 502, error: `ElevenLabs TTS returned HTTP ${resp.status}.` };
    }
    const arrayBuf = await resp.arrayBuffer();
    return {
      ok: true,
      audioBase64: Buffer.from(arrayBuf).toString("base64"),
      mimeType: "audio/mpeg",
      provider: normalized.provider,
      modelUsed: ELEVENLABS_TTS_MODEL,
      voiceUsed: configuredVoiceId,
      latencyMs: Math.max(1, Date.now() - startedAt),
      estimatedCostUsd: estimateCostUsd(normalized.provider, normalized.text.length),
      characterCount: normalized.text.length,
    };
  }

  return { ok: false, status: 501, error: `Provider ${normalized.provider} adapter not enabled.` };
}

/**
 * Full fail-closed request pipeline shared by unit tests and Firebase Functions handler.
 * Enforces Auth -> Guardian-Child Relationship -> Guardian AI Consent (pre-check)
 * -> Validation -> Quota/RateLimit -> Synthesis -> Guardian AI Consent (post-check).
 */
async function handleStoryTtsRequest({
  payload,
  auth,
  getGuardianAiConsent,
  verifyGuardianChildLink,
  checkAndConsumeQuota,
  secrets = {},
  fetchOpts = {},
}) {
  const validation = validateTtsRequest(payload, auth);
  if (!validation.ok) return validation;
  const normalized = validation.normalized;

  // Verify authenticated guardian owns the referenced learner profile when supplied.
  if (normalized.learnerId && typeof verifyGuardianChildLink === "function") {
    let linked = false;
    try {
      linked = (await verifyGuardianChildLink(auth.uid, normalized.learnerId)) === true;
    } catch {
      return { ok: false, status: 503, error: "Unable to verify guardian-learner link right now." };
    }
    if (!linked) {
      return { ok: false, status: 403, error: "Learner profile does not belong to this guardian account." };
    }
  }

  // Fail-closed consent verification (pre-synthesis).
  let consentGranted = false;
  try {
    consentGranted = (await getGuardianAiConsent(auth.uid)) === true;
  } catch {
    return { ok: false, status: 503, error: "Unable to verify guardian AI consent right now." };
  }
  if (!consentGranted) {
    return {
      ok: false,
      status: 403,
      error: "Guardian AI processing consent is required for cloud narration.",
    };
  }

  // Per-user & per-child rate limit + daily character budget.
  if (typeof checkAndConsumeQuota === "function") {
    const quota = await checkAndConsumeQuota(auth.uid, normalized.text.length, normalized.learnerId);
    if (!quota || quota.allowed !== true) {
      return {
        ok: false,
        status: 429,
        error: (quota && quota.reason) || "Story narration rate limit reached. Please try again shortly.",
      };
    }
  }

  let synthesisResult;
  try {
    synthesisResult = await callUpstreamProvider(normalized, secrets, fetchOpts);
  } catch (err) {
    return { ok: false, status: 502, error: sanitizeErrorMessage(err) };
  }

  if (!synthesisResult.ok) return synthesisResult;

  // Fail-closed consent RE-CHECK after upstream synthesis: discard audio if revoked mid-flight.
  let stillConsented = false;
  try {
    stillConsented = (await getGuardianAiConsent(auth.uid)) === true;
  } catch {
    return { ok: false, status: 503, error: "Unable to re-verify guardian AI consent before returning audio." };
  }
  if (!stillConsented) {
    return {
      ok: false,
      status: 403,
      error: "Guardian AI consent was revoked during narration synthesis; audio discarded.",
    };
  }

  return synthesisResult;
}

module.exports = {
  MAX_SEGMENT_CHARS,
  MAX_REQUESTS_PER_MINUTE,
  MAX_CHARS_PER_DAY,
  UPSTREAM_TIMEOUT_MS,
  PROVIDER_TIMEOUT_MS,
  GEMINI_TTS_MODEL,
  SARVAM_TTS_MODEL,
  ELEVENLABS_TTS_MODEL,
  SARVAM_V3_SPEAKERS,
  resolveSarvamV3Speaker,
  validateTtsRequest,
  estimateCostUsd,
  buildGeminiTtsRequestBody,
  buildSarvamTtsRequestBody,
  buildElevenLabsTtsRequestBody,
  wrapPcm16LeToWav,
  sanitizeErrorMessage,
  fetchWithTimeoutAndRetry,
  handleStoryTtsRequest,
};
