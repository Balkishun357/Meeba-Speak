#!/usr/bin/env node
"use strict";

/**
 * Meeba Speak Phase 8.2 — Real-Audio TTS Provider Comparison Runner.
 *
 * Supports comparing Gemini TTS (`gemini-2.5-flash-preview-tts`),
 * Sarvam AI (`bulbul:v3`), and ElevenLabs (`eleven_multilingual_v2`)
 * across Hindi, English, and Hinglish using either:
 *   - Default 7-beat emotional benchmark (`dadi_nani_benchmark_story.json`), OR
 *   - Full 9-scene long-form story (`--story=little_bird` -> `story_world_catalog.json`)
 *
 * SECURITY: Reads vendor API keys and ElevenLabs voice ID strictly from env vars.
 * Never commits, prints, invents, or embeds secrets or unlicensed voice IDs.
 *
 * Usage:
 *   GEMINI_API_KEY=... SARVAM_API_KEY=... ELEVENLABS_API_KEY=... ELEVENLABS_VOICE_ID=... \
 *     node scripts/compare_tts_providers.mjs [--story=little_bird] [--narrator=DADI|NANI|STORY_MASTER]
 */

const fs = require("node:fs");
const path = require("node:path");
const {
  GEMINI_TTS_MODEL,
  buildGeminiTtsRequestBody,
  buildSarvamTtsRequestBody,
  buildElevenLabsTtsRequestBody,
  wrapPcm16LeToWav,
  estimateCostUsd,
  fetchWithTimeoutAndRetry,
} = require("../functions/storyTtsProxy");

const BENCHMARK_PATH = path.join(
  __dirname,
  "../app/src/main/assets/dadi_nani_benchmark_story.json"
);
const CATALOG_PATH = path.join(
  __dirname,
  "../app/src/main/assets/story_world_catalog.json"
);
const OUT_DIR = path.join(__dirname, "../tmp_tts_eval");

const args = process.argv.slice(2);
const storyFlag = (args.find((a) => a.startsWith("--story=")) || "").split("=")[1] || "benchmark";
const narratorFlag = ((args.find((a) => a.startsWith("--narrator=")) || "").split("=")[1] || "DADI").toUpperCase();

const NARRATOR_VOICES = {
  DADI: { gemini: "Aoede", sarvam: "kavitha" },
  NANI: { gemini: "Leda", sarvam: "roopa" },
  STORY_MASTER: { gemini: "Puck", sarvam: "shubh" },
  MAGIC_STORYTELLER: { gemini: "Zephyr", sarvam: "simran" },
};
const selectedVoice = NARRATOR_VOICES[narratorFlag] || NARRATOR_VOICES.DADI;

const PROVIDERS = [
  {
    id: "GEMINI_CLOUD_PROXY",
    keyEnv: "GEMINI_API_KEY",
    voiceName: selectedVoice.gemini,
    ext: "wav",
  },
  {
    id: "SARVAM_BULBUL_PROXY",
    keyEnv: "SARVAM_API_KEY",
    sarvamVoice: selectedVoice.sarvam,
    ext: "wav",
  },
  {
    id: "ELEVENLABS_CLOUD_PROXY",
    keyEnv: "ELEVENLABS_API_KEY",
    voiceIdEnv: "ELEVENLABS_VOICE_ID",
    ext: "mp3",
  },
];

const LANGUAGES = [
  { code: "hi", label: "Hindi", textField: "text_hi" },
  { code: "en", label: "English", textField: "text_en" },
  { code: "hinglish", label: "Hinglish", textField: "text_hinglish" },
];

function loadTargetStory() {
  if (storyFlag === "little_bird") {
    const catalog = JSON.parse(fs.readFileSync(CATALOG_PATH, "utf8"));
    const piku = catalog.stories.find((s) => s.story_id === "story_little_bird");
    if (!piku || !Array.isArray(piku.scenes)) {
      throw new Error("story_little_bird scenes not found in story_world_catalog.json");
    }
    return {
      title: piku.title,
      beats: piku.scenes.map((sc) => ({
        beat_id: sc.scene_id,
        emotion: sc.emotion,
        speaker: narratorFlag,
        speaker_type: "NARRATOR",
        direction: sc.narration_direction,
        text_en: sc.text_en,
        text_hi: sc.text_hi,
        text_hinglish: sc.text_hinglish,
      })),
    };
  }
  return JSON.parse(fs.readFileSync(BENCHMARK_PATH, "utf8"));
}

async function runBeat(provider, lang, beat, apiKey, elevenVoiceId) {
  const text = beat[lang.textField];
  const normalized = {
    provider: provider.id,
    text,
    language: lang.label,
    narratorId: narratorFlag,
    voiceName: provider.voiceName || selectedVoice.gemini,
    sarvamVoice: provider.sarvamVoice || selectedVoice.sarvam,
    elevenLabsVoiceId: elevenVoiceId || "",
    speakerType: beat.speaker_type,
    speakerName: beat.speaker,
    emotion: beat.emotion,
    energy: beat.emotion === "SUSPENSE" ? 0.42 : 0.55,
    pace: 0.90,
    bedtimeMode: false,
    stylePrompt: `Narrate as a warm fictional Indian storyteller (${narratorFlag}). ${beat.direction}`,
  };

  const startedAt = Date.now();
  if (provider.id === "GEMINI_CLOUD_PROXY") {
    const resp = await fetchWithTimeoutAndRetry(
      `https://generativelanguage.googleapis.com/v1beta/models/${GEMINI_TTS_MODEL}:generateContent`,
      {
        method: "POST",
        headers: { "Content-Type": "application/json", "x-goog-api-key": apiKey },
        body: JSON.stringify(buildGeminiTtsRequestBody(normalized)),
      }
    );
    if (!resp.ok) throw new Error(`Gemini HTTP ${resp.status}`);
    const data = await resp.json();
    const inline = data.candidates?.[0]?.content?.parts?.[0]?.inlineData;
    if (!inline?.data) throw new Error("Missing Gemini inline audio");
    const raw = Buffer.from(inline.data, "base64");
    const wav = String(inline.mimeType || "").toLowerCase().includes("l16")
      ? wrapPcm16LeToWav(raw, 24000, 1)
      : raw;
    return { buffer: wav, latencyMs: Date.now() - startedAt, chars: text.length };
  }

  if (provider.id === "SARVAM_BULBUL_PROXY") {
    const resp = await fetchWithTimeoutAndRetry("https://api.sarvam.ai/text-to-speech", {
      method: "POST",
      headers: { "Content-Type": "application/json", "api-subscription-key": apiKey },
      body: JSON.stringify(buildSarvamTtsRequestBody(normalized)),
    });
    if (!resp.ok) throw new Error(`Sarvam HTTP ${resp.status}`);
    const data = await resp.json();
    if (!data.audios?.[0]) throw new Error("Missing Sarvam audio");
    return {
      buffer: Buffer.from(data.audios[0], "base64"),
      latencyMs: Date.now() - startedAt,
      chars: text.length,
    };
  }

  const resp = await fetchWithTimeoutAndRetry(
    `https://api.elevenlabs.io/v1/text-to-speech/${encodeURIComponent(normalized.elevenLabsVoiceId)}?output_format=mp3_44100_128`,
    {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "xi-api-key": apiKey,
        Accept: "audio/mpeg",
      },
      body: JSON.stringify(buildElevenLabsTtsRequestBody(normalized)),
    }
  );
  if (!resp.ok) throw new Error(`ElevenLabs HTTP ${resp.status}`);
  const arr = await resp.arrayBuffer();
  return { buffer: Buffer.from(arr), latencyMs: Date.now() - startedAt, chars: text.length };
}

async function main() {
  const story = loadTargetStory();
  fs.mkdirSync(OUT_DIR, { recursive: true });
  const records = [];

  for (const provider of PROVIDERS) {
    const apiKey = process.env[provider.keyEnv];
    const elevenVoiceId = provider.voiceIdEnv ? process.env[provider.voiceIdEnv] : "";
    if (!apiKey || (provider.voiceIdEnv && !elevenVoiceId)) {
      records.push({
        provider: provider.id,
        narrator: narratorFlag,
        status: "SKIPPED_MISSING_CREDENTIAL",
        requiredEnv: provider.voiceIdEnv ? [provider.keyEnv, provider.voiceIdEnv] : [provider.keyEnv],
        verificationStatus: "BLOCKED",
      });
      continue;
    }

    for (const lang of LANGUAGES) {
      const dir = path.join(OUT_DIR, provider.id, narratorFlag.toLowerCase(), lang.code);
      fs.mkdirSync(dir, { recursive: true });
      for (const beat of story.beats) {
        try {
          const res = await runBeat(provider, lang, beat, apiKey, elevenVoiceId);
          const filePath = path.join(dir, `${beat.beat_id}.${provider.ext}`);
          fs.writeFileSync(filePath, res.buffer);
          records.push({
            provider: provider.id,
            narrator: narratorFlag,
            voiceIdentity: provider.voiceName || provider.sarvamVoice || elevenVoiceId,
            language: lang.label,
            testStory: story.title,
            beatId: beat.beat_id,
            emotion: beat.emotion,
            audioFile: path.relative(process.cwd(), filePath),
            bytes: res.buffer.length,
            latencyMs: res.latencyMs,
            characters: res.chars,
            estimatedCostUsd: estimateCostUsd(provider.id, res.chars),
            humanScores: {
              naturalness: null,
              emotionalQuality: null,
              pronunciation: null,
              grandmotherWarmth: null,
              characterDifferentiation: null,
              longFormContinuity: null,
            },
            reviewerFeedback: "",
            verificationStatus: "HUMAN_LISTENING_REQUIRED",
          });
        } catch (err) {
          records.push({
            provider: provider.id,
            narrator: narratorFlag,
            language: lang.label,
            beatId: beat.beat_id,
            status: "ERROR",
            error: String(err.message || err).slice(0, 140),
            verificationStatus: "NOT_VERIFIED",
          });
        }
      }
    }
  }

  const outFile = path.join(OUT_DIR, `human_listening_worksheet_${storyFlag}_${narratorFlag.toLowerCase()}.json`);
  fs.writeFileSync(
    outFile,
    JSON.stringify({ generatedAt: new Date().toISOString(), story: story.title, narrator: narratorFlag, records }, null, 2)
  );
  console.log(`Wrote ${records.length} evaluation record(s) to ${outFile}`);
}

main().catch((err) => {
  console.error(err.message || err);
  process.exit(1);
});
