package com.example.storytelling

import android.util.Base64
import com.example.diagnostics.ErrorOriginContext
import com.example.diagnostics.MeebaDiagnosticException
import com.example.diagnostics.MeebaErrorReporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class TtsSynthesisRequest(
    val storyId: String,
    val contentVersion: String,
    val segment: NarrationSegment,
    val narrator: NarratorPersonalityId,
    val language: String,
    val bedtimeMode: Boolean,
    val preferredCharacterVoice: String? = null,
    val authIdToken: String? = null,
    val learnerId: String? = null,
    val totalSegments: Int = -1
) {
    val characterCount: Int get() = segment.text.length
}

data class TtsSynthesisResult(
    val audioBytes: ByteArray,
    val mimeType: String,
    val durationMs: Long,
    val providerType: TtsProviderType,
    val isNeuralExpressive: Boolean,
    val latencyMs: Long,
    val characterCount: Int,
    val estimatedCostUsd: Double,
    val honestQualityNote: String,
    val fromCache: Boolean = false,
    val fallbackReason: String? = null,
    val modelUsed: String? = null,
    val voiceUsed: String? = null
)

sealed class TtsProviderStatus {
    data object Ready : TtsProviderStatus()
    data class Unavailable(val reason: String) : TtsProviderStatus()
}

/**
 * Clean, swappable abstraction for expressive storytelling TTS providers.
 *
 * SECURITY RULE: Providers must NEVER embed vendor API keys in Android source code.
 * Remote neural synthesis routes through an authenticated server-side proxy
 * (Firebase Cloud Function `synthesizeStoryTts` with Secret Manager).
 */
interface ExpressiveTtsProvider {
    val providerType: TtsProviderType
    val displayName: String
    val isNeuralExpressive: Boolean
    val supportsMultiCharacter: Boolean

    fun availability(): TtsProviderStatus

    suspend fun synthesize(request: TtsSynthesisRequest): Result<TtsSynthesisResult>
}

/**
 * Authenticated HTTPS Cloud Function proxy adapter supporting Gemini Neural TTS,
 * Sarvam Bulbul v3, ElevenLabs Multilingual v2, or Google Cloud Chirp 3 HD
 * with zero API keys stored on device and bounded retry on transient network/5xx errors.
 */
class RemoteStoryTtsProxyProvider(
    override val providerType: TtsProviderType = TtsProviderType.GEMINI_CLOUD_PROXY,
    private val proxyEndpointUrl: String = DEFAULT_PROXY_ENDPOINT,
    private val modelOverride: String? = null,
    private val readTimeoutMs: Long = 28_000L,
    private val httpClient: OkHttpClient = defaultHttpClient(readTimeoutMs),
    private val maxRetries: Int = 1,
    private val retryBackoffMs: Long = 350L
) : ExpressiveTtsProvider {

    override val displayName: String = providerType.label
    override val isNeuralExpressive: Boolean = providerType.isNeuralExpressive
    override val supportsMultiCharacter: Boolean = providerType.supportsMultiCharacter

    override fun availability(): TtsProviderStatus {
        val url = proxyEndpointUrl.trim()
        return when {
            url.isEmpty() -> TtsProviderStatus.Unavailable(
                "Cloud neural TTS proxy URL is not deployed/configured on this build."
            )
            !url.startsWith("https://") -> TtsProviderStatus.Unavailable(
                "Cloud TTS proxy endpoint must use HTTPS."
            )
            else -> TtsProviderStatus.Ready
        }
    }

    override suspend fun synthesize(request: TtsSynthesisRequest): Result<TtsSynthesisResult> {
        val status = availability()
        if (status is TtsProviderStatus.Unavailable) {
            return Result.failure(IllegalStateException(status.reason))
        }
        if (request.authIdToken.isNullOrBlank()) {
            return Result.failure(
                SecurityException("Guardian Firebase authentication token is required for cloud narration.")
            )
        }

        val startedAt = System.currentTimeMillis()
        return withContext(Dispatchers.IO) {
            var lastError: Throwable? = null
            for (attempt in 0..maxRetries.coerceIn(0, 2)) {
                try {
                    val payload = JSONObject().apply {
                        put("provider", providerType.name)
                        modelOverride?.takeIf { it.isNotBlank() }?.let { put("model", it) }
                        put("storyId", request.storyId)
                        request.learnerId?.takeIf { it.isNotBlank() }?.let { put("learnerId", it) }
                        put("segmentIndex", request.segment.segmentIndex)
                        put("text", request.segment.text)
                        put("language", request.language)
                        put("narratorId", request.narrator.code)
                        put("voiceName", request.preferredCharacterVoice ?: request.narrator.geminiPrebuiltVoice)
                        put(
                            "sarvamVoice",
                            com.example.config.RemoteAppConfigStore.resolveSarvamNarrator(
                                request.narrator.code,
                                request.narrator.sarvamVoiceHint
                            )
                        )
                        put("chirpVoiceHi", request.narrator.chirp3VoiceHintHi)
                        put("chirpVoiceEn", request.narrator.chirp3VoiceHintEn)
                        put("speakerType", request.segment.speakerType.name)
                        put("speakerName", request.segment.speakerName)
                        put("emotion", request.segment.emotion.resolveForBedtime(request.bedtimeMode).name)
                        put("energy", request.segment.energyLevel.toDouble())
                        put("pace", request.segment.paceMultiplier.toDouble())
                        put("bedtimeMode", request.bedtimeMode)
                        put(
                            "stylePrompt",
                            request.segment.toGeminiStylePrompt(
                                narrator = request.narrator,
                                language = request.language,
                                bedtimeMode = request.bedtimeMode,
                                isStoryOpening = request.segment.segmentIndex == 0,
                                isStoryEnding = request.totalSegments > 0 && request.segment.segmentIndex == request.totalSegments - 1
                            )
                        )
                    }

                    val httpReq = Request.Builder()
                        .url(proxyEndpointUrl.trim())
                        .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                        .header("Accept", "application/json")
                        .header("Authorization", "Bearer ${request.authIdToken}")
                        .build()

                    httpClient.newCall(httpReq).execute().use { response ->
                        val latencyMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                        if (!response.isSuccessful) {
                            val code = response.code
                            val errBody = runCatching { response.body?.string().orEmpty().take(160) }.getOrDefault("")
                            val msg = if (errBody.isNotBlank()) "TTS proxy HTTP $code: $errBody" else "TTS proxy returned HTTP $code."
                            val ex = if (code == 401 || code == 403) SecurityException(msg) else IllegalStateException(msg)
                            val diag = MeebaErrorReporter.report(
                                ex,
                                ErrorOriginContext("ExpressiveTtsProvider", "synthesize", modelId = providerType.name)
                            )
                            if (code in RETRYABLE_CODES && attempt < maxRetries) {
                                lastError = MeebaDiagnosticException(diag, ex)
                            } else {
                                return@withContext Result.failure(MeebaDiagnosticException(diag, ex))
                            }
                        } else {
                            val respText = response.body?.string().orEmpty()
                            val json = JSONObject(respText)
                            val base64Audio = json.optString("audioBase64")
                            if (base64Audio.isBlank()) {
                                val ex = IllegalStateException("TTS proxy response missing audioBase64 payload.")
                                val diag = MeebaErrorReporter.report(
                                    ex,
                                    ErrorOriginContext("ExpressiveTtsProvider", "synthesize", modelId = providerType.name)
                                )
                                return@withContext Result.failure(MeebaDiagnosticException(diag, ex))
                            }
                            val audioBytes = Base64.decode(base64Audio, Base64.DEFAULT)
                            val mimeType = json.optString("mimeType", "audio/wav")
                            val durationMs = json.optLong("durationMs", estimateDurationMs(request.segment))
                            val costUsd = json.optDouble(
                                "estimatedCostUsd",
                                estimateCostUsd(providerType, request.characterCount)
                            )
                            return@withContext Result.success(
                                TtsSynthesisResult(
                                    audioBytes = audioBytes,
                                    mimeType = mimeType,
                                    durationMs = durationMs,
                                    providerType = providerType,
                                    isNeuralExpressive = true,
                                    latencyMs = latencyMs,
                                    characterCount = request.characterCount,
                                    estimatedCostUsd = costUsd,
                                    honestQualityNote = "Synthesized via ${providerType.label} using Story Director style prompt.",
                                    modelUsed = json.optString("modelUsed").takeIf { it.isNotBlank() },
                                    voiceUsed = json.optString("voiceUsed").takeIf { it.isNotBlank() }
                                )
                            )
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (io: IOException) {
                    val diag = MeebaErrorReporter.report(
                        io,
                        ErrorOriginContext("ExpressiveTtsProvider", "synthesize", modelId = providerType.name)
                    )
                    lastError = MeebaDiagnosticException(diag, io)
                    if (attempt >= maxRetries) {
                        return@withContext Result.failure(lastError!!)
                    }
                } catch (e: Exception) {
                    val diag = MeebaErrorReporter.report(
                        e,
                        ErrorOriginContext("ExpressiveTtsProvider", "synthesize", modelId = providerType.name)
                    )
                    return@withContext Result.failure(MeebaDiagnosticException(diag, e))
                }

                if (retryBackoffMs > 0L) {
                    val jitter = kotlin.random.Random.nextLong(0L, 100L)
                    delay(retryBackoffMs * (1L shl attempt.coerceAtMost(3)) + jitter)
                }
            }
            val finalErr = lastError ?: IllegalStateException("TTS proxy synthesis failed.")
            Result.failure(finalErr)
        }
    }

    companion object {
        const val DEFAULT_PROXY_ENDPOINT = ""
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val RETRYABLE_CODES = setOf(429, 500, 502, 503, 504)

        private fun defaultHttpClient(readTimeoutMs: Long = 28_000L): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(readTimeoutMs.coerceIn(5_000L, 60_000L), TimeUnit.MILLISECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()

        fun estimateCostUsd(providerType: TtsProviderType, characterCount: Int): Double {
            val perThousand = when (providerType) {
                TtsProviderType.GEMINI_CLOUD_PROXY -> 0.015
                TtsProviderType.SARVAM_BULBUL_PROXY -> 0.030
                TtsProviderType.ELEVENLABS_CLOUD_PROXY -> 0.080
                TtsProviderType.GOOGLE_CLOUD_CHIRP3_PROXY -> 0.030
                TtsProviderType.ANDROID_ON_DEVICE_FALLBACK -> 0.0
            }
            return (characterCount.coerceAtLeast(0) / 1000.0) * perThousand
        }

        fun estimateDurationMs(segment: NarrationSegment): Long {
            val words = segment.text.split(Regex("\\s+")).count { it.isNotBlank() }.coerceAtLeast(1)
            val secs = words / (2.2 * segment.paceMultiplier.coerceIn(0.75f, 1.25f))
            return (secs * 1000.0).toLong().coerceAtLeast(800L)
        }
    }
}

/**
 * Honest on-device fallback provider signaling playback via Android TextToSpeech.
 * NEVER claims to provide true human-like emotional synthesis or multi-character acting.
 */
class AndroidFallbackTtsProvider : ExpressiveTtsProvider {
    override val providerType: TtsProviderType = TtsProviderType.ANDROID_ON_DEVICE_FALLBACK
    override val displayName: String = providerType.label
    override val isNeuralExpressive: Boolean = false
    override val supportsMultiCharacter: Boolean = false

    override fun availability(): TtsProviderStatus = TtsProviderStatus.Ready

    override suspend fun synthesize(request: TtsSynthesisRequest): Result<TtsSynthesisResult> {
        return Result.success(
            TtsSynthesisResult(
                audioBytes = ByteArray(0),
                mimeType = "audio/x-android-tts-direct",
                durationMs = RemoteStoryTtsProxyProvider.estimateDurationMs(request.segment),
                providerType = providerType,
                isNeuralExpressive = false,
                latencyMs = 0L,
                characterCount = request.characterCount,
                estimatedCostUsd = 0.0,
                honestQualityNote = "On-device Android TextToSpeech fallback: clear offline playback " +
                    "without true emotional prosody or distinct multi-character acting."
            )
        )
    }
}

/**
 * Selects the best available neural TTS provider, checks cache first,
 * supports non-blocking lookahead prefetch, and falls back gracefully and honestly
 * to Android on-device TTS with an explicit fallbackReason when cloud audio fails.
 */
class ExpressiveTtsRouter(
    private val neuralProviders: List<ExpressiveTtsProvider> = listOf(
        RemoteStoryTtsProxyProvider(TtsProviderType.GEMINI_CLOUD_PROXY)
    ),
    private val fallbackProvider: ExpressiveTtsProvider = AndroidFallbackTtsProvider(),
    private val cacheManager: StoryAudioCacheManager? = null
) {
    fun hasConfiguredNeuralProvider(): Boolean =
        neuralProviders.any { it.availability() is TtsProviderStatus.Ready }

    fun currentDisclosure(aiConsentGranted: Boolean): TtsCapabilityDisclosure {
        if (!aiConsentGranted) {
            return TtsCapabilityDisclosure.onDeviceFallback(
                reason = "Cloud AI audio requires explicit guardian AI consent."
            )
        }
        val readyNeural = neuralProviders.firstOrNull { it.availability() is TtsProviderStatus.Ready }
        return if (readyNeural != null) {
            TtsCapabilityDisclosure.neuralCloud(readyNeural.providerType)
        } else {
            val unavailableReason = (neuralProviders.firstOrNull()?.availability() as? TtsProviderStatus.Unavailable)?.reason
                ?: "No cloud neural TTS proxy endpoint is configured."
            TtsCapabilityDisclosure.onDeviceFallback(unavailableReason)
        }
    }

    /**
     * Warms the local cache for the upcoming segment so transitions stay seamless.
     * Never throws; cancels cleanly on coroutine cancellation.
     */
    suspend fun prefetch(request: TtsSynthesisRequest, aiConsentGranted: Boolean) {
        if (!aiConsentGranted || cacheManager == null) return
        val provider = neuralProviders.firstOrNull { it.availability() is TtsProviderStatus.Ready } ?: return
        val cacheKey = cacheManager.computeKey(
            storyId = request.storyId,
            contentVersion = request.contentVersion,
            language = request.language,
            narratorId = request.narrator,
            voiceVersion = "v1",
            segmentIndex = request.segment.segmentIndex,
            bedtimeMode = request.bedtimeMode,
            providerType = provider.providerType
        )
        if (cacheManager.get(cacheKey, provider.providerType, request.characterCount) != null) return
        val result = provider.synthesize(request)
        if (result.isSuccess) {
            val synthesized = result.getOrThrow()
            if (synthesized.audioBytes.isNotEmpty()) {
                cacheManager.put(cacheKey, synthesized)
            }
        } else if (result.exceptionOrNull() is CancellationException) {
            throw result.exceptionOrNull()!!
        }
    }

    suspend fun synthesizeOrFallback(
        request: TtsSynthesisRequest,
        aiConsentGranted: Boolean
    ): TtsSynthesisResult {
        if (!aiConsentGranted) {
            return fallbackProvider.synthesize(request).getOrThrow().copy(
                fallbackReason = "Guardian AI consent is disabled."
            )
        }

        var lastFailureReason: String? = null
        for (provider in neuralProviders) {
            val status = provider.availability()
            if (status is TtsProviderStatus.Unavailable) {
                lastFailureReason = status.reason
                continue
            }
            val cacheKey = cacheManager?.computeKey(
                storyId = request.storyId,
                contentVersion = request.contentVersion,
                language = request.language,
                narratorId = request.narrator,
                voiceVersion = "v1",
                segmentIndex = request.segment.segmentIndex,
                bedtimeMode = request.bedtimeMode,
                providerType = provider.providerType
            )
            if (cacheKey != null) {
                val cached = cacheManager.get(cacheKey, provider.providerType, request.characterCount)
                if (cached != null) return cached
            }

            val result = provider.synthesize(request)
            if (result.isSuccess) {
                val synthesized = result.getOrThrow()
                if (cacheKey != null && synthesized.audioBytes.isNotEmpty()) {
                    cacheManager.put(cacheKey, synthesized)
                } else {
                    cacheManager?.recordSynthesisMetrics(synthesized)
                }
                return synthesized
            }
            val err = result.exceptionOrNull()
            if (err is CancellationException) throw err
            lastFailureReason = err?.message ?: "${provider.displayName} unavailable."
        }

        return fallbackProvider.synthesize(request).getOrThrow().copy(
            fallbackReason = lastFailureReason ?: "Cloud neural TTS proxy is not configured."
        )
    }
}

/**
 * Configurable multi-provider routing policy allowing primary, secondary, per-language,
 * and benchmark-only provider selection without rewriting Story Director or UI.
 */
data class TtsRoutingConfig(
    val primaryProvider: TtsProviderType = TtsProviderType.GEMINI_CLOUD_PROXY,
    val secondaryProvider: TtsProviderType? = TtsProviderType.SARVAM_BULBUL_PROXY,
    val perLanguageOverride: Map<String, TtsProviderType> = mapOf(
        "hindi" to TtsProviderType.SARVAM_BULBUL_PROXY,
        "hinglish" to TtsProviderType.SARVAM_BULBUL_PROXY
    ),
    val benchmarkOnlyProvider: TtsProviderType? = null,
    val proxyEndpointUrl: String = RemoteStoryTtsProxyProvider.DEFAULT_PROXY_ENDPOINT,
    val remoteCloudEnabled: Boolean = com.example.config.RemoteAppConfigStore.effectiveStoryCloudTtsEnabled()
) {
    fun orderedProvidersFor(language: String): List<TtsProviderType> {
        if (!remoteCloudEnabled) return emptyList()
        if (benchmarkOnlyProvider != null && benchmarkOnlyProvider != TtsProviderType.ANDROID_ON_DEVICE_FALLBACK) {
            return listOf(benchmarkOnlyProvider)
        }
        val remoteProviders = com.example.config.RemoteAppConfigPolicy.orderedEnabledStoryTtsProviders(
            com.example.config.RemoteAppConfigStore.current.storyTts
        ).mapNotNull { entry ->
            TtsProviderType.entries.firstOrNull { it.name.equals(entry.id, ignoreCase = true) }
        }.filter { it != TtsProviderType.ANDROID_ON_DEVICE_FALLBACK }
        val langKey = language.trim().lowercase()
        val preferred = perLanguageOverride[langKey] ?: primaryProvider
        return buildList {
            if (remoteProviders.isNotEmpty()) {
                if (preferred in remoteProviders) add(preferred)
                addAll(remoteProviders)
            } else {
                add(preferred)
                add(primaryProvider)
                secondaryProvider?.let { add(it) }
            }
        }.filter { it != TtsProviderType.ANDROID_ON_DEVICE_FALLBACK }.distinct()
    }

    fun buildRouter(
        language: String,
        cacheManager: StoryAudioCacheManager? = null
    ): ExpressiveTtsRouter {
        val remoteById = com.example.config.RemoteAppConfigStore.current.storyTts.providers
            .associateBy { it.id.uppercase() }
        return ExpressiveTtsRouter(
            neuralProviders = orderedProvidersFor(language).map { providerType ->
                val cfg = remoteById[providerType.name.uppercase()]
                RemoteStoryTtsProxyProvider(
                    providerType = providerType,
                    proxyEndpointUrl = proxyEndpointUrl,
                    modelOverride = cfg?.model,
                    readTimeoutMs = cfg?.timeoutMs ?: 28_000L
                )
            },
            cacheManager = cacheManager
        )
    }
}

