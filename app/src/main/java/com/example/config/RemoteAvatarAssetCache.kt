package com.example.config

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

private const val TAG = "MeebaRemoteAvatarCache"
private const val MAX_GLB_BYTES = 50L * 1024L * 1024L // 50 MB safety cap
private const val GLB_MAGIC = 0x46546C67 // "glTF" LE
private const val PREFS_NAME = "remote_avatar_cache_meta"
private const val KEY_ACTIVE_PREFIX = "active_"
private const val KEY_LAST_WORKING_PREFIX = "last_working_"
private const val STALE_TMP_AGE_MS = 60L * 60L * 1000L // 1 hour

data class RemoteAvatarFetchResult(
    val file: File?,
    val fromCache: Boolean = false,
    val failureReason: String? = null
)

/**
 * Downloads, verifies (HTTPS + SHA-256 + GLB v2 header + size cap), and caches
 * custom `.glb` avatar files strictly inside app-private `filesDir/remote_avatars/`.
 *
 * Cache identity incorporates:
 * - Published HTTPS model URL
 * - Expected SHA-256 (when available)
 * - avatarVersion
 * - avatarReleaseTag
 *
 * Tracks active and last-known-working cached files per role so superseded `.glb`
 * files can be pruned safely without ever deleting an active or rollback model.
 */
object RemoteAvatarAssetCache {

    private val registryLock = Any()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun cacheDir(context: Context): File {
        val dir = File(context.applicationContext.filesDir, "remote_avatars")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    internal fun normalizeExpectedSha256(expectedSha256: String?): String? =
        expectedSha256?.trim()?.lowercase()
            ?.takeIf { Regex("^[a-f0-9]{64}$").matches(it) }

    /**
     * Builds a deterministic, collision-resistant, path-safe cache key incorporating URL,
     * optional validated SHA-256, `avatarVersion`, and `avatarReleaseTag`.
     * Length-prefixed encoding prevents delimiter collisions across fields.
     */
    internal fun buildCacheKey(
        httpsUrl: String,
        expectedSha256: String? = null,
        avatarVersion: String? = null,
        avatarReleaseTag: String? = null
    ): String {
        val url = httpsUrl.trim()
        val sha = normalizeExpectedSha256(expectedSha256).orEmpty()
        val version = avatarVersion?.trim().orEmpty()
        val releaseTag = avatarReleaseTag?.trim().orEmpty()
        val canonicalIdentity = "u:${url.length}:$url|s:${sha.length}:$sha|v:${version.length}:$version|t:${releaseTag.length}:$releaseTag"
        val digest = sha256Hex(canonicalIdentity.toByteArray(Charsets.UTF_8))
        return if (sha.isNotEmpty()) "${digest}_${sha.take(12)}" else digest
    }

    private fun resolveTargetFile(
        context: Context,
        httpsUrl: String,
        expectedSha256: String?,
        avatarVersion: String? = null,
        avatarReleaseTag: String? = null
    ): Pair<File, String>? {
        val dir = cacheDir(context)
        val cacheKey = buildCacheKey(
            httpsUrl = httpsUrl,
            expectedSha256 = expectedSha256,
            avatarVersion = avatarVersion,
            avatarReleaseTag = avatarReleaseTag
        )
        val targetFile = File(dir, "$cacheKey.glb")
        if (!isConfinedInside(dir, targetFile)) return null
        return targetFile to cacheKey
    }

    /**
     * Fast check for an already-cached verified custom GLB so Compose can render it on frame 1
     * without flashing the bundled default model. Avoids full SHA re-hashing on the UI thread;
     * full SHA-256 verification runs on download and inside [getOrFetchVerifiedGlbWithResult].
     */
    fun peekCachedGlb(
        context: Context,
        httpsUrl: String,
        expectedSha256: String?,
        avatarVersion: String? = null,
        avatarReleaseTag: String? = null
    ): File? {
        if (!RemoteAppConfigPolicy.isSafeHttpsUrl(httpsUrl)) return null
        val (targetFile, _) = resolveTargetFile(
            context = context,
            httpsUrl = httpsUrl,
            expectedSha256 = expectedSha256,
            avatarVersion = avatarVersion,
            avatarReleaseTag = avatarReleaseTag
        ) ?: return null
        if (!targetFile.exists() || !hasValidGlbHeader(targetFile)) return null
        return targetFile
    }

    suspend fun getOrFetchVerifiedGlb(
        context: Context,
        httpsUrl: String,
        expectedSha256: String?,
        expectedSizeBytes: Long? = null,
        avatarVersion: String? = null,
        avatarReleaseTag: String? = null
    ): File? = getOrFetchVerifiedGlbWithResult(
        context = context,
        httpsUrl = httpsUrl,
        expectedSha256 = expectedSha256,
        expectedSizeBytes = expectedSizeBytes,
        avatarVersion = avatarVersion,
        avatarReleaseTag = avatarReleaseTag
    ).file

    suspend fun getOrFetchVerifiedGlbWithResult(
        context: Context,
        httpsUrl: String,
        expectedSha256: String?,
        expectedSizeBytes: Long? = null,
        avatarVersion: String? = null,
        avatarReleaseTag: String? = null
    ): RemoteAvatarFetchResult = withContext(Dispatchers.IO) {
        val trimmedUrl = httpsUrl.trim()
        if (!RemoteAppConfigPolicy.isSafeHttpsUrl(trimmedUrl)) {
            Log.w(TAG, "Rejected non-HTTPS or unsafe avatar URL")
            return@withContext RemoteAvatarFetchResult(null, failureReason = "unsafe_url")
        }

        val normalizedExpectedSha = normalizeExpectedSha256(expectedSha256)
        val dir = cacheDir(context)
        val (targetFile, cacheKey) = resolveTargetFile(
            context = context,
            httpsUrl = trimmedUrl,
            expectedSha256 = normalizedExpectedSha,
            avatarVersion = avatarVersion,
            avatarReleaseTag = avatarReleaseTag
        ) ?: return@withContext RemoteAvatarFetchResult(null, failureReason = "invalid_cache_path")

        if (targetFile.exists() && targetFile.length() >= 28L) {
            if (verifyFile(targetFile, normalizedExpectedSha)) {
                Log.i(
                    TAG,
                    "Cache hit for custom GLB bytes=${targetFile.length()} key=${cacheKey.take(12)} " +
                        "v=${avatarVersion.orEmpty()} tag=${avatarReleaseTag.orEmpty()}"
                )
                return@withContext RemoteAvatarFetchResult(targetFile, fromCache = true)
            }
            Log.w(TAG, "Cached custom GLB failed verification; re-downloading")
            runCatching { targetFile.delete() }
        }

        val tempFile = File(dir, "$cacheKey.tmp")
        if (!isConfinedInside(dir, tempFile)) {
            return@withContext RemoteAvatarFetchResult(null, failureReason = "invalid_temp_path")
        }

        try {
            val req = Request.Builder()
                .url(trimmedUrl)
                .header("Accept", "model/gltf-binary, application/octet-stream, */*")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val finalUrl = resp.request.url.toString()
                if (!RemoteAppConfigPolicy.isSafeHttpsUrl(finalUrl)) {
                    Log.w(TAG, "Rejected unsafe redirect URL for avatar download")
                    return@withContext RemoteAvatarFetchResult(null, failureReason = "unsafe_redirect")
                }
                if (!resp.isSuccessful) {
                    Log.w(TAG, "Avatar download HTTP ${resp.code} for host=${resp.request.url.host}")
                    return@withContext RemoteAvatarFetchResult(null, failureReason = "http_${resp.code}")
                }
                val contentLen = resp.body?.contentLength() ?: -1L
                if (contentLen > MAX_GLB_BYTES) {
                    Log.w(TAG, "Avatar content length exceeds cap len=$contentLen cap=$MAX_GLB_BYTES")
                    return@withContext RemoteAvatarFetchResult(null, failureReason = "too_large")
                }
                if (expectedSizeBytes != null && contentLen > 0L && contentLen != expectedSizeBytes) {
                    // Metadata sizeBytes can be stale after baking/re-uploading; rely on MAX_GLB_BYTES + SHA-256 + GLB header.
                    Log.w(TAG, "Avatar content length ($contentLen) differs from metadata ($expectedSizeBytes); verifying by hash/header")
                }
                val input = resp.body?.byteStream()
                    ?: return@withContext RemoteAvatarFetchResult(null, failureReason = "empty_body")
                val digest = MessageDigest.getInstance("SHA-256")
                var total = 0L
                val buf = ByteArray(16 * 1024)
                FileOutputStream(tempFile).use { out ->
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        total += read
                        if (total > MAX_GLB_BYTES) {
                            Log.w(TAG, "Avatar download exceeded safety size cap ($total > $MAX_GLB_BYTES)")
                            return@withContext RemoteAvatarFetchResult(null, failureReason = "too_large")
                        }
                        digest.update(buf, 0, read)
                        out.write(buf, 0, read)
                    }
                    out.flush()
                }

                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                if (normalizedExpectedSha != null && !actualSha.equals(normalizedExpectedSha, ignoreCase = true)) {
                    Log.w(TAG, "Avatar SHA-256 mismatch; expected=$normalizedExpectedSha actual=$actualSha")
                    return@withContext RemoteAvatarFetchResult(null, failureReason = "sha_mismatch")
                }
                if (!hasValidGlbHeader(tempFile)) {
                    Log.w(TAG, "Downloaded file is not a valid GLB v2 binary (bytes=$total)")
                    return@withContext RemoteAvatarFetchResult(null, failureReason = "invalid_glb")
                }
                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
                Log.i(
                    TAG,
                    "Verified & cached custom GLB bytes=$total sha256=${actualSha.take(12)}... " +
                        "v=${avatarVersion.orEmpty()} tag=${avatarReleaseTag.orEmpty()}"
                )
                return@withContext RemoteAvatarFetchResult(targetFile, fromCache = false)
            }
        } catch (err: Exception) {
            Log.w(TAG, "Failed to download/verify custom GLB: ${err.javaClass.simpleName}: ${err.message}")
            return@withContext RemoteAvatarFetchResult(null, failureReason = "network_${err.javaClass.simpleName}")
        } finally {
            if (tempFile.exists()) runCatching { tempFile.delete() }
        }
    }

    /**
     * Records that a verified local cached GLB loaded successfully in Filament for [roleIdCode].
     * Preserves the previously active model file as `last_working` so pruning never removes
     * either the active model or the last known working rollback model.
     */
    fun recordModelLoaded(
        context: Context,
        roleIdCode: String,
        activeFilePath: String,
        previousWorkingFilePath: String? = null
    ) {
        if (!isLocalCachedAvatarPath(activeFilePath)) return
        val dir = cacheDir(context)
        val activeFile = File(activeFilePath.removePrefix("file://"))
        if (!isConfinedInside(dir, activeFile)) return
        val activeName = activeFile.name

        val prevNameFromParam = previousWorkingFilePath
            ?.takeIf { isLocalCachedAvatarPath(it) }
            ?.let { File(it.removePrefix("file://")) }
            ?.takeIf { isConfinedInside(dir, it) && it.name != activeName }
            ?.name

        synchronized(registryLock) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val existingActive = prefs.getString("$KEY_ACTIVE_PREFIX$roleIdCode", null)
            val fallbackLastWorking = when {
                prevNameFromParam != null -> prevNameFromParam
                existingActive != null && existingActive != activeName -> existingActive
                else -> prefs.getString("$KEY_LAST_WORKING_PREFIX$roleIdCode", null)
            }
            val editor = prefs.edit()
                .putString("$KEY_ACTIVE_PREFIX$roleIdCode", activeName)
            if (fallbackLastWorking != null) {
                editor.putString("$KEY_LAST_WORKING_PREFIX$roleIdCode", fallbackLastWorking)
            } else {
                editor.putString("$KEY_LAST_WORKING_PREFIX$roleIdCode", activeName)
            }
            editor.apply()
        }
    }

    /**
     * Records that the role explicitly switched back to a bundled default asset.
     * Clears `active` while retaining `last_working` so cached rollback protection remains intact.
     */
    fun recordBundledActive(context: Context, roleIdCode: String) {
        synchronized(registryLock) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().remove("$KEY_ACTIVE_PREFIX$roleIdCode").apply()
        }
    }

    /**
     * Returns the last known working cached GLB file for [roleIdCode], if it still exists
     * inside `filesDir/remote_avatars/` and passes GLB v2 header validation.
     */
    fun getLastWorkingCachedGlb(context: Context, roleIdCode: String): File? {
        val dir = cacheDir(context)
        val fileName = synchronized(registryLock) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.getString("$KEY_ACTIVE_PREFIX$roleIdCode", null)
                ?: prefs.getString("$KEY_LAST_WORKING_PREFIX$roleIdCode", null)
        } ?: return null
        val candidate = File(dir, fileName)
        if (!isConfinedInside(dir, candidate) || !candidate.exists() || !hasValidGlbHeader(candidate)) {
            return null
        }
        return candidate
    }

    /**
     * Collects all protected filenames across every role (both `active` and `last_working`)
     * combined with any caller-specified file paths or filenames.
     */
    fun protectedFileNames(
        context: Context,
        extraProtectedPathsOrNames: Set<String> = emptySet()
    ): Set<String> {
        val protected = mutableSetOf<String>()
        synchronized(registryLock) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.all.forEach { (k, v) ->
                if ((k.startsWith(KEY_ACTIVE_PREFIX) || k.startsWith(KEY_LAST_WORKING_PREFIX)) && v is String) {
                    val name = v.trim()
                    if (name.isNotEmpty()) protected.add(name)
                }
            }
        }
        extraProtectedPathsOrNames.forEach { raw ->
            val cleaned = raw.removePrefix("file://").trim()
            if (cleaned.isNotEmpty()) {
                protected.add(File(cleaned).name)
            }
        }
        return protected
    }

    /**
     * Safely prunes superseded `.glb` files (and very stale `.tmp` files) from `filesDir/remote_avatars/`.
     * NEVER deletes any role's active model or last-known-working model.
     */
    fun pruneSupersededFiles(
        context: Context,
        extraProtectedPathsOrNames: Set<String> = emptySet()
    ): Int {
        val dir = cacheDir(context)
        val protected = protectedFileNames(context, extraProtectedPathsOrNames)
        return pruneDirectory(dir = dir, protectedFileNames = protected)
    }

    internal fun pruneDirectory(
        dir: File,
        protectedFileNames: Set<String>,
        staleTmpAgeMs: Long = STALE_TMP_AGE_MS,
        nowMs: Long = System.currentTimeMillis()
    ): Int {
        if (!dir.exists() || !dir.isDirectory) return 0
        val files = dir.listFiles() ?: return 0
        var deleted = 0
        for (file in files) {
            if (!file.isFile || !isConfinedInside(dir, file)) continue
            val name = file.name
            if (name in protectedFileNames) continue
            val shouldDelete = when {
                name.endsWith(".glb", ignoreCase = true) -> true
                name.endsWith(".tmp", ignoreCase = true) -> (nowMs - file.lastModified()) > staleTmpAgeMs
                else -> false
            }
            if (shouldDelete) {
                val removed = runCatching { file.delete() }.getOrDefault(false)
                if (removed) {
                    deleted++
                    runCatching { Log.i(TAG, "Pruned superseded avatar cache file: $name") }
                }
            }
        }
        return deleted
    }

    fun isLocalCachedAvatarPath(path: String): Boolean =
        path.startsWith("file://") || (path.startsWith("/") && path.contains("/remote_avatars/"))

    private fun verifyFile(file: File, expectedSha256: String?): Boolean {
        if (!hasValidGlbHeader(file)) return false
        if (expectedSha256 == null) return true
        val actual = sha256Hex(file) ?: return false
        return actual.equals(expectedSha256, ignoreCase = true)
    }

    internal fun isValidGlbHeaderLength(declaredLen: Long, actualLen: Long): Boolean =
        actualLen >= 28L && declaredLen in 28L..actualLen && (actualLen - declaredLen) <= 3L

    private fun hasValidGlbHeader(file: File): Boolean = runCatching {
        if (file.length() < 28L) return false
        val header = ByteArray(12)
        file.inputStream().use { inp ->
            if (inp.read(header) != 12) return false
        }
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val magic = bb.getInt(0)
        val version = bb.getInt(4)
        val declaredLen = bb.getInt(8).toLong() and 0xFFFF_FFFFL
        magic == GLB_MAGIC && version == 2 && isValidGlbHeaderLength(declaredLen, file.length())
    }.getOrDefault(false)

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun sha256Hex(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(16 * 1024)
        file.inputStream().use { inp ->
            while (true) {
                val n = inp.read(buf)
                if (n == -1) break
                digest.update(buf, 0, n)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    private fun isConfinedInside(baseDir: File, candidate: File): Boolean {
        val basePath = runCatching { baseDir.canonicalPath }.getOrNull() ?: return false
        val targetPath = runCatching { candidate.canonicalPath }.getOrNull() ?: return false
        return targetPath.startsWith(basePath + File.separator)
    }
}
