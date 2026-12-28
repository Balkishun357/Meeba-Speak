package com.example.ai

import com.example.data.AiOutputSafetyGate
import com.example.data.SafetyDecision
import com.example.data.SafetySourceType
import com.example.diagnostics.AiRetryAndFailoverExecutor
import com.example.diagnostics.ErrorOriginContext
import com.example.diagnostics.MeebaDiagnosticException
import com.example.diagnostics.MeebaErrorReporter
import com.example.diagnostics.TypedAudioException
import com.example.diagnostics.TypedSpeechPipelineException
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val MIN_INLINE_AUDIO_BYTES = 1_024L
private const val MAX_INLINE_AUDIO_BYTES = 18 * 1024 * 1024 // < 20MB inline safety cap
private const val PRIMARY_TIMEOUT_MS = 28_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

data class TranscriptionResult(
    val transcript: String,
    val detectedWordCount: Int,
    val modelUsed: String,
    val wasRedacted: Boolean
)

/**
 * Real multimodal speech transcription powered by Firebase AI Logic (no API key, App Check backed).
 * Preserves Hindi, English, and Hinglish code-switching naturally.
 *
 * Security & Privacy:
 * - Audio bytes stay strictly in-memory for the single request and are NEVER saved to Firestore.
 * - Transcript output is ALWAYS screened & PII-redacted via AiOutputSafetyGate before use.
 * - Never fabricates or mocks transcripts when offline, silent, or errored.
 */
class AudioTranscriptionEngine(
    private val retryExecutor: AiRetryAndFailoverExecutor = AiRetryAndFailoverExecutor.default
) {

    private val systemPrompt = """
        You are an accurate, child-safe speech transcriber for Meeba Speak.
        Transcribe ONLY what is genuinely spoken in the audio clip.
        Rules:
        - Preserve English, Hindi (Devanagari or Romanised), and natural Hinglish code-switching verbatim.
        - Do NOT translate, rewrite, correct grammar, or add words the child did not say.
        - Do NOT judge accent or soft volume.
        - If the clip is silent or unintelligible, return exactly: [NO_CLEAR_SPEECH]
        - Return plain transcript text only — no JSON, no markdown, no labels.
    """.trimIndent()

    private fun buildModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.0f
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            },
            systemInstruction = content { text(systemPrompt) }
        )

    suspend fun transcribe(
        audioFile: File,
        languageHint: String,
        ageBand: String,
        learnerId: String,
        onSafetyEvent: (suspend (SafetyDecision) -> Unit)? = null
    ): Result<TranscriptionResult> {
        if (!audioFile.exists() || audioFile.length() < MIN_INLINE_AUDIO_BYTES) {
            val err = TypedAudioException(
                isPlayback = false,
                errorCode = "AUDIO_CLIP_TOO_SHORT",
                message = "Recording file is missing or shorter than minimum audio threshold."
            )
            val diagnostic = MeebaErrorReporter.report(
                err,
                ErrorOriginContext("AudioTranscriptionEngine", "transcribe", sessionPhase = "VALIDATE_CLIP")
            )
            return Result.failure(MeebaDiagnosticException(diagnostic, err))
        }
        if (audioFile.length() > MAX_INLINE_AUDIO_BYTES) {
            val err = TypedAudioException(
                isPlayback = false,
                errorCode = "AUDIO_CLIP_TOO_LARGE",
                message = "Recording exceeded inline audio size limit."
            )
            val diagnostic = MeebaErrorReporter.report(
                err,
                ErrorOriginContext("AudioTranscriptionEngine", "transcribe", sessionPhase = "VALIDATE_CLIP")
            )
            return Result.failure(MeebaDiagnosticException(diagnostic, err))
        }

        val audioBytes = runCatching { audioFile.readBytes() }.getOrElse { readErr ->
            val err = TypedAudioException(
                isPlayback = false,
                errorCode = "AUDIO_FILE_READ_FAILED",
                message = "Failed to read recorded clip from local cache.",
                cause = readErr
            )
            val diagnostic = MeebaErrorReporter.report(
                err,
                ErrorOriginContext("AudioTranscriptionEngine", "transcribe", sessionPhase = "READ_CLIP")
            )
            return Result.failure(MeebaDiagnosticException(diagnostic, err))
        }

        val scriptHint = when {
            languageHint.trim().equals("Hindi", ignoreCase = true) ->
                "If the child speaks Hindi, transcribe Hindi words in Devanagari script; keep any spoken English words verbatim without translating."
            languageHint.contains("bilingual", ignoreCase = true) ||
                languageHint.contains("hinglish", ignoreCase = true) ->
                "Preserve natural Hindi-English code-switching verbatim without translating either language."
            else ->
                "Transcribe spoken words verbatim without rewriting or translating."
        }
        val promptText = "Transcribe this child's spoken practice clip. Language preference hint: $languageHint. $scriptHint Output plain transcript text only."

        val routing = RemoteEngineRoutingHelper.resolve("AudioTranscriptionEngine")
        if (!routing.enabled) {
            return Result.failure(IllegalStateException("Audio transcription is temporarily paused for updates."))
        }
        val primaryLvl = RemoteEngineRoutingHelper.primaryThinkingLevel(routing)
        val fallbackLvl = RemoteEngineRoutingHelper.fallbackThinkingLevel(routing)
        val (modelUsed, rawTranscript) = try {
            retryExecutor.execute(
                component = "AudioTranscriptionEngine",
                operation = "transcribe",
                primaryModel = routing.primaryModel,
                fallbackModel = routing.fallbackModel,
                primaryTimeoutMs = PRIMARY_TIMEOUT_MS,
                fallbackTimeoutMs = FALLBACK_TIMEOUT_MS,
                onPrimaryCall = {
                    val model = buildModel(routing.primaryModel, primaryLvl)
                    val response = model.generateContent(
                        content {
                            inlineData(audioBytes, "audio/mp4")
                            text(promptText)
                        }
                    )
                    response.text?.trim().orEmpty()
                },
                onFallbackCall = {
                    val model = buildModel(routing.fallbackModel, fallbackLvl)
                    val response = model.generateContent(
                        content {
                            inlineData(audioBytes, "audio/mp4")
                            text(promptText)
                        }
                    )
                    response.text?.trim().orEmpty()
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val wrapped = if (e is MeebaDiagnosticException) e else {
                val diag = MeebaErrorReporter.report(
                    e,
                    ErrorOriginContext("AudioTranscriptionEngine", "transcribe", sessionPhase = "GENERATE", modelId = PRIMARY_MODEL)
                )
                MeebaDiagnosticException(diag, e)
            }
            return Result.failure(wrapped)
        }

        if (rawTranscript.isBlank() || rawTranscript.equals("[NO_CLEAR_SPEECH]", ignoreCase = true)) {
            val noSpeechErr = TypedSpeechPipelineException(
                isAssessment = false,
                errorCode = "TRANSCRIPTION_NO_CLEAR_SPEECH",
                message = "No clear speech detected in clip."
            )
            val diag = MeebaErrorReporter.report(
                noSpeechErr,
                ErrorOriginContext("AudioTranscriptionEngine", "transcribe", sessionPhase = "VALIDATE_OUTPUT", modelId = modelUsed)
            )
            return Result.failure(MeebaDiagnosticException(diag, noSpeechErr))
        }

        currentCoroutineContext().ensureActive()

        // Fail-closed safety screening & PII redaction on the raw transcript before returning it.
        val screenResult = AiOutputSafetyGate.preScreenAndRedactInput(
            rawText = rawTranscript,
            sourceType = SafetySourceType.TRANSCRIPT,
            ageBand = ageBand,
            learnerId = learnerId,
            onSafetyEvent = onSafetyEvent
        )
        return screenResult.map { screened ->
            val words = screened.redactedText.split(Regex("\\s+")).count { it.isNotBlank() }
            TranscriptionResult(
                transcript = screened.redactedText,
                detectedWordCount = words,
                modelUsed = modelUsed,
                wasRedacted = screened.wasRedacted
            )
        }
    }
}

