package com.example.config

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
class RemoteAvatarAssetCacheTest {

    private fun writeValidGlb(file: File, extraByte: Byte = 0): File {
        val totalLen = 32
        val bytes = ByteArray(totalLen)
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(0, 0x46546C67) // glTF
        bb.putInt(4, 2) // version 2
        bb.putInt(8, totalLen)
        bytes[totalLen - 1] = extraByte
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        return file
    }

    private fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256")
            .digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }

    @Test
    fun cacheKey_distinguishesVersionReleaseTagShaAndUrl() {
        val url = "https://firebasestorage.googleapis.com/v0/b/meeba/o/coach.glb?alt=media"
        val shaA = "a".repeat(64)
        val shaB = "b".repeat(64)

        val base = RemoteAvatarAssetCache.buildCacheKey(url, expectedSha256 = null, avatarVersion = "1", avatarReleaseTag = "r1")
        val sameNormalized = RemoteAvatarAssetCache.buildCacheKey("  $url  ", expectedSha256 = null, avatarVersion = " 1 ", avatarReleaseTag = " r1 ")
        val diffVersion = RemoteAvatarAssetCache.buildCacheKey(url, expectedSha256 = null, avatarVersion = "2", avatarReleaseTag = "r1")
        val diffTag = RemoteAvatarAssetCache.buildCacheKey(url, expectedSha256 = null, avatarVersion = "1", avatarReleaseTag = "r2")
        val noVersion = RemoteAvatarAssetCache.buildCacheKey(url, expectedSha256 = null, avatarVersion = null, avatarReleaseTag = null)
        val emptyVersion = RemoteAvatarAssetCache.buildCacheKey(url, expectedSha256 = "", avatarVersion = "  ", avatarReleaseTag = "")
        val withShaA = RemoteAvatarAssetCache.buildCacheKey(url, expectedSha256 = shaA, avatarVersion = "1", avatarReleaseTag = "r1")
        val withShaB = RemoteAvatarAssetCache.buildCacheKey(url, expectedSha256 = shaB, avatarVersion = "1", avatarReleaseTag = "r1")
        val diffUrl = RemoteAvatarAssetCache.buildCacheKey(
            "https://firebasestorage.googleapis.com/v0/b/meeba/o/papa.glb?alt=media",
            expectedSha256 = null,
            avatarVersion = "1",
            avatarReleaseTag = "r1"
        )

        assertEquals(base, sameNormalized)
        assertEquals(noVersion, emptyVersion)
        assertNotEquals("Same URL with new avatarVersion must NOT reuse stale cache key", base, diffVersion)
        assertNotEquals("Same URL with new avatarReleaseTag must NOT reuse stale cache key", base, diffTag)
        assertNotEquals("Same URL with version vs no version must differ", base, noVersion)
        assertNotEquals("Same URL with different SHA-256 must differ", withShaA, withShaB)
        assertNotEquals("Different URLs must differ", base, diffUrl)
        assertTrue(withShaA.endsWith("_${shaA.take(12)}"))
    }

    @Test
    fun peekCachedGlb_missesWhenVersionOrReleaseTagBumpsAtSameUrl() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val url = "https://example.com/releases/coach.glb"
        val dir = RemoteAvatarAssetCache.cacheDir(ctx)
        dir.listFiles()?.forEach { it.delete() }

        val keyV1 = RemoteAvatarAssetCache.buildCacheKey(
            httpsUrl = url,
            expectedSha256 = null,
            avatarVersion = "v1",
            avatarReleaseTag = "rel-1"
        )
        val fileV1 = writeValidGlb(File(dir, "$keyV1.glb"))

        // Exact version + tag hits cache
        val hit = RemoteAvatarAssetCache.peekCachedGlb(
            context = ctx,
            httpsUrl = url,
            expectedSha256 = null,
            avatarVersion = "v1",
            avatarReleaseTag = "rel-1"
        )
        assertNotNull(hit)
        assertEquals(fileV1.absolutePath, hit?.absolutePath)

        // Same URL, bumped avatarVersion -> MUST miss stale v1 file!
        assertNull(
            RemoteAvatarAssetCache.peekCachedGlb(
                context = ctx,
                httpsUrl = url,
                expectedSha256 = null,
                avatarVersion = "v2",
                avatarReleaseTag = "rel-1"
            )
        )

        // Same URL, bumped avatarReleaseTag -> MUST miss stale v1 file!
        assertNull(
            RemoteAvatarAssetCache.peekCachedGlb(
                context = ctx,
                httpsUrl = url,
                expectedSha256 = null,
                avatarVersion = "v1",
                avatarReleaseTag = "rel-2"
            )
        )

        // Cache hit via getOrFetchVerifiedGlbWithResult also respects version/tag
        val fetchHit = RemoteAvatarAssetCache.getOrFetchVerifiedGlbWithResult(
            context = ctx,
            httpsUrl = url,
            expectedSha256 = sha256(fileV1),
            avatarVersion = "v1",
            avatarReleaseTag = "rel-1"
        )
        // Expected SHA changes key so unhashed fileV1 must NOT collide with hashed lookup
        assertFalse(fetchHit.fromCache)

        val keyV1Hashed = RemoteAvatarAssetCache.buildCacheKey(
            httpsUrl = url,
            expectedSha256 = sha256(fileV1),
            avatarVersion = "v1",
            avatarReleaseTag = "rel-1"
        )
        writeValidGlb(File(dir, "$keyV1Hashed.glb"))
        val verifiedHit = RemoteAvatarAssetCache.getOrFetchVerifiedGlbWithResult(
            context = ctx,
            httpsUrl = url,
            expectedSha256 = sha256(fileV1),
            avatarVersion = "v1",
            avatarReleaseTag = "rel-1"
        )
        assertTrue(verifiedHit.fromCache)
        assertNotNull(verifiedHit.file)
    }

    @Test
    fun replacementState_preservesLastWorkingAvatarAcrossDownloadValidationAndFilamentFailures() {
        val bundled = "avatar_v2/meeba_coach_meshy_rigged.glb"
        val v1 = "/data/user/0/com.example/files/remote_avatars/v1.glb"
        val v2 = "/data/user/0/com.example/files/remote_avatars/v2.glb"
        val v3 = "/data/user/0/com.example/files/remote_avatars/v3.glb"

        // Start on bundled, download v1, confirm in Filament -> active & lastWorking = v1
        var state = AvatarReplacementState.initial(bundled, wantsCustom = true, cachedTargetPath = null, lastWorkingCustomPath = null)
        assertEquals(bundled, state.activePath)
        state = state.onDownloadSucceeded("k1", v1, overrides = null)
        assertEquals("Must NOT switch to v1 before Filament confirms load", bundled, state.activePath)
        assertEquals(v1, state.pendingCandidatePath)
        state = state.onFilamentLoaded(v1, isCustomLocalPath = true)
        assertEquals(v1, state.activePath)
        assertEquals(v1, state.lastWorkingCustomPath)
        assertNull(state.pendingCandidatePath)

        // New model v2 published -> keep v1 visible while downloading
        state = state.onConfigResolved(bundled, wantsCustom = true, requestKey = "k2", cachedPath = null, overrides = null)
        assertEquals(v1, state.activePath)
        assertTrue(state.isFetching)

        // v2 download fails -> preserve v1 (NEVER fall back to bundled!)
        state = state.onDownloadFailed("k2", bundled, reason = "http_500")
        assertEquals(v1, state.activePath)
        assertEquals(v1, state.lastWorkingCustomPath)
        assertEquals("k2", state.failedRequestKey)
        assertEquals("http_500", state.fallbackReason)
        assertFalse(state.isFetching)

        // Same broken k2 stays suppressed from re-fetching while preserving v1
        state = state.onConfigResolved(bundled, wantsCustom = true, requestKey = "k2", cachedPath = null, overrides = null)
        assertEquals(v1, state.activePath)
        assertFalse(state.isFetching)

        // New model v3 published, downloads & validates OK -> stage v3 while keeping v1 visible
        state = state.onConfigResolved(bundled, wantsCustom = true, requestKey = "k3", cachedPath = null, overrides = null)
        assertEquals(v1, state.activePath)
        assertTrue(state.isFetching)
        state = state.onDownloadSucceeded("k3", v3, overrides = null)
        assertEquals(v1, state.activePath)
        assertEquals(v3, state.pendingCandidatePath)

        // Filament rejects v3 -> preserve v1!
        state = state.onFilamentReplacementFailed(v3, "k3", bundled, reason = "filament_load_IllegalStateException")
        assertEquals(v1, state.activePath)
        assertEquals(v1, state.lastWorkingCustomPath)
        assertNull(state.pendingCandidatePath)
        assertEquals("k3", state.failedRequestKey)

        // Retry with fixed v2 that loads cleanly in Filament -> swaps to v2 and records lastWorking = v2
        state = state.onDownloadSucceeded("k4", v2, overrides = null)
        assertEquals(v1, state.activePath)
        state = state.onFilamentLoaded(v2, isCustomLocalPath = true)
        assertEquals(v2, state.activePath)
        assertEquals(v2, state.lastWorkingCustomPath)
        assertNull(state.pendingCandidatePath)

        // Admin explicitly selects bundled default -> switches cleanly to bundled
        state = state.onConfigResolved(bundled, wantsCustom = false, requestKey = null, cachedPath = null, overrides = null)
        assertEquals(bundled, state.activePath)
        assertNull(state.pendingCandidatePath)
        assertFalse(state.isFetching)
    }

    @Test
    fun pruning_deletesSupersededGlbsAndStaleTmpsButProtectsActiveAndLastWorkingAcrossRoles() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val dir = RemoteAvatarAssetCache.cacheDir(ctx)
        dir.listFiles()?.forEach { it.delete() }

        val coachOld = writeValidGlb(File(dir, "coach_old.glb"), extraByte = 1)
        val coachLastWorking = writeValidGlb(File(dir, "coach_v1.glb"), extraByte = 2)
        val coachActive = writeValidGlb(File(dir, "coach_v2.glb"), extraByte = 3)
        val papaActive = writeValidGlb(File(dir, "papa_v1.glb"), extraByte = 4)
        val orphan = writeValidGlb(File(dir, "orphan.glb"), extraByte = 5)
        val freshTmp = File(dir, "downloading.tmp").apply { writeBytes(ByteArray(16)) }
        val staleTmp = File(dir, "crashed.tmp").apply {
            writeBytes(ByteArray(16))
            setLastModified(System.currentTimeMillis() - 3 * 60 * 60 * 1000L)
        }

        // Record role transitions: COACH moved from v1 -> v2, PAPA is on papa_v1
        RemoteAvatarAssetCache.recordModelLoaded(ctx, "COACH", coachLastWorking.absolutePath)
        RemoteAvatarAssetCache.recordModelLoaded(ctx, "COACH", coachActive.absolutePath, coachLastWorking.absolutePath)
        RemoteAvatarAssetCache.recordModelLoaded(ctx, "PAPA_LISTENER", papaActive.absolutePath)

        val pruned = RemoteAvatarAssetCache.pruneSupersededFiles(ctx)
        assertEquals(3, pruned) // coach_old.glb, orphan.glb, crashed.tmp

        assertFalse("Superseded coach_old.glb should be pruned", coachOld.exists())
        assertFalse("Orphan GLB should be pruned", orphan.exists())
        assertFalse("Stale .tmp should be pruned", staleTmp.exists())

        assertTrue("Active COACH model must NEVER be deleted", coachActive.exists())
        assertTrue("Last working COACH model must NEVER be deleted", coachLastWorking.exists())
        assertTrue("Active PAPA model must NEVER be deleted", papaActive.exists())
        assertTrue("Fresh in-progress .tmp must NOT be deleted", freshTmp.exists())

        // Persisted last-working lookup survives explicit bundled switch
        RemoteAvatarAssetCache.recordBundledActive(ctx, "COACH")
        val retained = RemoteAvatarAssetCache.getLastWorkingCachedGlb(ctx, "COACH")
        assertNotNull(retained)
        assertEquals(coachLastWorking.name, retained?.name)
    }
}
