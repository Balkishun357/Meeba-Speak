package com.example.storytelling

import android.content.Context
import com.example.diagnostics.ErrorOriginContext
import com.example.diagnostics.MeebaErrorReporter
import com.example.diagnostics.TypedStorageException
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class StoryAudioCacheTelemetry(
    val cacheHits: Int,
    val cacheMisses: Int,
    val cachedFileCount: Int,
    val totalCachedBytes: Long,
    val totalCharactersSynthesized: Long,
    val totalEstimatedCostUsd: Double,
    val averageLatencyMs: Long
)

/**
 * Content-addressed local cache for synthesized storytelling audio segments.
 *
 * Security & performance guarantees:
 * - Stores files strictly inside app-private cacheDir/story_audio.
 * - SHA-256 hex filenames eliminate path traversal risk completely.
 * - LRU eviction by maxBytes (default 32 MB) and maxAgeDays (default 30).
 * - Atomic temp-file rename prevents truncated audio reads.
 * - Tracks purely aggregate cost/latency counters (zero child PII or transcripts).
 */
class StoryAudioCacheManager(
    private val cacheRootDir: File,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
    private val maxAgeMillis: Long = DEFAULT_MAX_AGE_MILLIS,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    constructor(context: Context) : this(File(context.cacheDir, CACHE_SUBDIR))

    private val lock = Any()
    private val hits = AtomicInteger(0)
    private val misses = AtomicInteger(0)
    private val synthesizedChars = AtomicLong(0L)
    private val latencySumMs = AtomicLong(0L)
    private val synthesisCount = AtomicInteger(0)
    @Volatile
    private var costUsdSum: Double = 0.0

    init {
        if (!cacheRootDir.exists()) {
            cacheRootDir.mkdirs()
        }
    }

    fun computeKey(
        storyId: String,
        contentVersion: String,
        language: String,
        narratorId: NarratorPersonalityId,
        voiceVersion: String,
        segmentIndex: Int,
        bedtimeMode: Boolean,
        providerType: TtsProviderType
    ): String {
        val raw = listOf(
            storyId.trim(),
            contentVersion.trim(),
            language.trim().lowercase(),
            narratorId.code,
            voiceVersion.trim(),
            segmentIndex.toString(),
            if (bedtimeMode) "bedtime" else "standard",
            providerType.name
        ).joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun get(
        cacheKey: String,
        providerType: TtsProviderType,
        characterCount: Int
    ): TtsSynthesisResult? {
        val safeKey = sanitizeHexKey(cacheKey) ?: return null
        synchronized(lock) {
            val dataFile = findExistingFile(safeKey) ?: run {
                misses.incrementAndGet()
                return null
            }
            val now = clock()
            if (now - dataFile.lastModified() > maxAgeMillis) {
                dataFile.delete()
                misses.incrementAndGet()
                return null
            }
            val bytes = runCatching { dataFile.readBytes() }.getOrElse { readErr ->
                MeebaErrorReporter.report(
                    TypedStorageException(
                        isUpload = false,
                        errorCode = "STORY_CACHE_READ_FAILED",
                        message = "Could not read cached story audio file.",
                        cause = readErr
                    ),
                    ErrorOriginContext("StoryAudioCacheManager", "storageRead")
                )
                misses.incrementAndGet()
                return null
            }
            if (bytes.isEmpty()) {
                dataFile.delete()
                misses.incrementAndGet()
                return null
            }
            dataFile.setLastModified(now)
            hits.incrementAndGet()
            val mime = mimeForExtension(dataFile.extension)
            return TtsSynthesisResult(
                audioBytes = bytes,
                mimeType = mime,
                durationMs = 0L,
                providerType = providerType,
                isNeuralExpressive = providerType.isNeuralExpressive,
                latencyMs = 0L,
                characterCount = characterCount,
                estimatedCostUsd = 0.0,
                honestQualityNote = "Served from local Story Audio Cache (${providerType.label}).",
                fromCache = true
            )
        }
    }

    fun put(cacheKey: String, result: TtsSynthesisResult): Boolean {
        val safeKey = sanitizeHexKey(cacheKey) ?: return false
        if (result.audioBytes.isEmpty()) return false
        recordSynthesisMetrics(result)
        val ext = extensionForMime(result.mimeType)
        synchronized(lock) {
            if (!cacheRootDir.exists()) cacheRootDir.mkdirs()
            val target = File(cacheRootDir, "$safeKey.$ext")
            val temp = File(cacheRootDir, "$safeKey.$ext.tmp")
            return try {
                temp.writeBytes(result.audioBytes)
                temp.setLastModified(clock())
                if (target.exists()) target.delete()
                val renamed = temp.renameTo(target)
                if (!renamed) {
                    target.writeBytes(result.audioBytes)
                    temp.delete()
                }
                evictIfNeeded()
                true
            } catch (writeErr: Exception) {
                MeebaErrorReporter.report(
                    TypedStorageException(
                        isUpload = true,
                        errorCode = "STORY_CACHE_WRITE_FAILED",
                        message = "Could not write story audio to local cache.",
                        cause = writeErr
                    ),
                    ErrorOriginContext("StoryAudioCacheManager", "storageUploadWrite")
                )
                runCatching { temp.delete() }
                false
            }
        }
    }

    fun recordSynthesisMetrics(result: TtsSynthesisResult) {
        if (result.fromCache) return
        synthesizedChars.addAndGet(result.characterCount.coerceAtLeast(0).toLong())
        latencySumMs.addAndGet(result.latencyMs.coerceAtLeast(0L))
        synthesisCount.incrementAndGet()
        synchronized(lock) {
            costUsdSum += result.estimatedCostUsd.coerceAtLeast(0.0)
        }
    }

    fun clearAll() {
        synchronized(lock) {
            cacheRootDir.listFiles()?.forEach { it.delete() }
        }
    }

    fun telemetry(): StoryAudioCacheTelemetry = synchronized(lock) {
        val files = cacheRootDir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") }.orEmpty()
        val count = synthesisCount.get()
        StoryAudioCacheTelemetry(
            cacheHits = hits.get(),
            cacheMisses = misses.get(),
            cachedFileCount = files.size,
            totalCachedBytes = files.sumOf { it.length() },
            totalCharactersSynthesized = synthesizedChars.get(),
            totalEstimatedCostUsd = costUsdSum,
            averageLatencyMs = if (count > 0) latencySumMs.get() / count else 0L
        )
    }

    private fun evictIfNeeded() {
        val now = clock()
        val files = cacheRootDir.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".tmp") }
            ?.toMutableList()
            ?: return

        // Remove expired entries first
        val iter = files.iterator()
        while (iter.hasNext()) {
            val f = iter.next()
            if (now - f.lastModified() > maxAgeMillis) {
                f.delete()
                iter.remove()
            }
        }

        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        files.sortBy { it.lastModified() }
        for (f in files) {
            if (total <= maxBytes) break
            val len = f.length()
            if (f.delete()) {
                total -= len
            }
        }
    }

    private fun findExistingFile(safeKey: String): File? =
        SUPPORTED_EXTENSIONS.asSequence()
            .map { File(cacheRootDir, "$safeKey.$it") }
            .firstOrNull { it.exists() && it.isFile }

    private fun sanitizeHexKey(raw: String): String? {
        val clean = raw.trim().lowercase()
        return clean.takeIf { it.matches(Regex("^[a-f0-9]{16,64}$")) }
    }

    private fun extensionForMime(mime: String): String = when {
        mime.contains("mpeg") || mime.contains("mp3") -> "mp3"
        mime.contains("ogg") || mime.contains("opus") -> "ogg"
        mime.contains("pcm") || mime.contains("wav") -> "wav"
        else -> "bin"
    }

    private fun mimeForExtension(ext: String): String = when (ext.lowercase()) {
        "mp3" -> "audio/mpeg"
        "ogg" -> "audio/ogg"
        "wav" -> "audio/wav"
        else -> "application/octet-stream"
    }

    companion object {
        const val CACHE_SUBDIR = "story_audio"
        const val DEFAULT_MAX_BYTES = 32L * 1024L * 1024L
        const val DEFAULT_MAX_AGE_MILLIS = 30L * 24L * 60L * 60L * 1000L
        private val SUPPORTED_EXTENSIONS = listOf("wav", "mp3", "ogg", "bin")
    }
}
