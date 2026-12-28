package com.example

import com.example.audio.SpeakingAudioRecorder
import com.example.auth.ParentAccessGate
import com.example.data.ApprovedCurriculumCatalog
import com.example.data.ConsentAction
import com.example.data.ConsentJobCoordinator
import com.example.data.ConsentRecord
import com.example.data.CurriculumStageConfig
import com.example.data.GuardianConsentPolicy
import com.example.data.GuardianPreferences
import com.example.data.MeebaMissionConstants
import com.google.firebase.Timestamp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase51ReadinessTest {

    // ---------------------------------------------------------
    // 1. Explicit Parental AI Consent (P0)
    // ---------------------------------------------------------

    @Test
    fun missingPreferenceDocument_andDefaults_failClosedToAiDisabled() {
        val defaultPrefs = GuardianPreferences(userId = "guardian_uid_1")
        assertFalse(defaultPrefs.aiProcessingConsentGranted)
        assertFalse(defaultPrefs.safeguardingAlertsEnabled)
        assertFalse(GuardianConsentPolicy.isAiProcessingAllowed(defaultPrefs))
        assertFalse(GuardianConsentPolicy.isAiProcessingAllowed(null))

        val defaultConsentRecord = ConsentRecord(userId = "guardian_uid_1")
        assertFalse(defaultConsentRecord.aiProcessingEnabled)
        assertEquals(ConsentAction.REVOKED.value, defaultConsentRecord.action)
    }

    @Test
    fun legacyTrueFlagWithoutAffirmativeTimestamp_orBlankUid_isRejected() {
        val legacyNoTimestamp = GuardianPreferences(
            userId = "guardian_uid_1",
            aiProcessingConsentGranted = true,
            consentUpdatedAt = null
        )
        assertFalse(GuardianConsentPolicy.isAiProcessingAllowed(legacyNoTimestamp))

        val blankUid = GuardianPreferences(
            userId = "",
            aiProcessingConsentGranted = true,
            consentUpdatedAt = Timestamp.now()
        )
        assertFalse(GuardianConsentPolicy.isAiProcessingAllowed(blankUid))
    }

    @Test
    fun explicitConsentGranted_allowsAiAndPurposeScopeFitsFirestoreRules() {
        val granted = GuardianPreferences(
            userId = "guardian_uid_1",
            aiProcessingConsentGranted = true,
            safeguardingAlertsEnabled = true,
            consentUpdatedAt = Timestamp.now()
        )
        assertTrue(GuardianConsentPolicy.isAiProcessingAllowed(granted))
        assertTrue(GuardianConsentPolicy.AI_PROCESSING_PURPOSE_SCOPE.length in 2..80)
    }

    @Test
    fun consentRevokedMidFlightDuringTranscription_cancelsJobAndBlocksSave() = runTest {
        var consentGranted = true
        var savedTranscript = false
        var blockedCalled = false
        val started = CompletableDeferred<Unit>()
        val finishTranscription = CompletableDeferred<String>()

        val coordinator = ConsentJobCoordinator { consentGranted }
        val job = coordinator.launchGuarded(
            scope = this,
            onConsentBlocked = { blockedCalled = true }
        ) { verifyConsentOrStop ->
            started.complete(Unit)
            finishTranscription.await()
            if (!verifyConsentOrStop()) return@launchGuarded
            savedTranscript = true
        }

        assertNotNull(job)
        started.await()
        assertEquals(1, coordinator.activeJobCount)

        // Guardian revokes consent mid-transcription.
        consentGranted = false
        coordinator.cancelAll()
        finishTranscription.complete("transcribed child speech")
        advanceUntilIdle()

        assertTrue(job!!.isCancelled)
        assertTrue(blockedCalled)
        assertFalse(savedTranscript)
        assertEquals(0, coordinator.activeJobCount)
    }

    @Test
    fun consentRevokedRightBeforeEvaluationSave_blocksPersistence() = runTest {
        var consentGranted = true
        var savedEvaluation = false
        var blockedCalled = false
        val evaluationGate = CompletableDeferred<Unit>()

        val coordinator = ConsentJobCoordinator { consentGranted }
        coordinator.launchGuarded(
            scope = this,
            onConsentBlocked = { blockedCalled = true }
        ) { verifyConsentOrStop ->
            evaluationGate.await()
            if (!verifyConsentOrStop()) return@launchGuarded
            savedEvaluation = true
        }

        // Complete async work, then simulate remote revocation winning before save.
        consentGranted = false
        evaluationGate.complete(Unit)
        advanceUntilIdle()

        assertTrue(blockedCalled)
        assertFalse(savedEvaluation)
    }

    @Test
    fun launchingAiOperationWithoutConsent_neverStartsJob() = runTest {
        var ran = false
        var blocked = false
        val coordinator = ConsentJobCoordinator { false }
        val job = coordinator.launchGuarded(
            scope = this,
            onConsentBlocked = { blocked = true }
        ) {
            ran = true
        }
        advanceUntilIdle()

        assertNull(job)
        assertFalse(ran)
        assertTrue(blocked)
    }

    // ---------------------------------------------------------
    // 2. Curriculum Age-Band Boundary Consistency (7, 10, 11, 14, 15)
    // ---------------------------------------------------------

    @Test
    fun boundaryAges_7_10_11_14_15_mapAccuratelyAndFlagLegacyOverlaps() {
        // Canonical 4-stage product mapping for numeric ages
        assertEquals(CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS, CurriculumStageConfig.stageForAge(7))
        assertEquals(CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS, CurriculumStageConfig.stageForAge(10))
        assertEquals(CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS, CurriculumStageConfig.stageForAge(11))
        assertEquals(CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS, CurriculumStageConfig.stageForAge(14))
        assertEquals(CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS, CurriculumStageConfig.stageForAge(15))

        // Legacy 5-band Firestore storage values remain intact (no silent migration)
        assertEquals("7-9", MeebaMissionConstants.ageBandForAge(7))
        assertEquals("10-12", MeebaMissionConstants.ageBandForAge(10))
        assertEquals("10-12", MeebaMissionConstants.ageBandForAge(11))
        assertEquals("13-15", MeebaMissionConstants.ageBandForAge(14))
        assertEquals("13-15", MeebaMissionConstants.ageBandForAge(15))

        // Explicit boundary overlap warnings exist ONLY for the two spanning legacy bands (10-12 and 13-15)
        assertFalse(CurriculumStageConfig.hasStageBoundaryOverlap("4-6"))
        assertFalse(CurriculumStageConfig.hasStageBoundaryOverlap("7-9"))
        assertTrue(CurriculumStageConfig.hasStageBoundaryOverlap("10-12"))
        assertTrue(CurriculumStageConfig.hasStageBoundaryOverlap("13-15"))
        assertFalse(CurriculumStageConfig.hasStageBoundaryOverlap("16-18"))
        assertTrue(CurriculumStageConfig.legacyCompatibilityNote("10-12")!!.contains("age 10"))
        assertTrue(CurriculumStageConfig.legacyCompatibilityNote("13-15")!!.contains("age 15"))

        // Rubrics strictly align to storage bands
        for (band in listOf("4-6", "7-9", "10-12", "13-15", "16-18")) {
            val rubricId = CurriculumStageConfig.rubricIdForStorageBand(band, "Clear Explanation", "RUB-EE-01")
            assertTrue(
                "Expected rubric $rubricId to be valid for band $band",
                ApprovedCurriculumCatalog.isRubricValidForAgeBand(rubricId, band)
            )
        }
    }

    // ---------------------------------------------------------
    // 3. Parent Access Gate — Direct Navigation & Device-PIN Rejection
    // ---------------------------------------------------------

    @Test
    fun parentHubDirectNavigation_blockedWhenLockedOrExpired() {
        val now = 10_000L
        assertFalse(ParentAccessGate.canAccessParentRoute(unlockedUntilMs = 0L, nowMs = now))
        assertFalse(ParentAccessGate.canAccessParentRoute(unlockedUntilMs = now - 1L, nowMs = now))
        assertFalse(ParentAccessGate.canAccessParentRoute(unlockedUntilMs = now, nowMs = now))
        assertTrue(ParentAccessGate.canAccessParentRoute(unlockedUntilMs = now + 1000L, nowMs = now))
    }

    @Test
    @Suppress("DEPRECATION")
    fun childKnowingDevicePin_cannotEstablishGuardianIdentity() {
        val context = RuntimeEnvironment.getApplication()
        assertFalse(ParentAccessGate.canDevicePinEstablishGuardianIdentity())
        assertTrue(ParentAccessGate.REQUIRES_GUARDIAN_GOOGLE_REAUTH)
        assertNull(
            ParentAccessGate.createDeviceCredentialIntent(
                context = context,
                title = "Parent Verification",
                description = "Should remain disabled"
            )
        )
    }

    @Test
    fun guardianVerification_persistsPerUidAndClearsOnSignOut() {
        val context = RuntimeEnvironment.getApplication()
        ParentAccessGate.clearGuardianVerification(context)
        assertFalse(ParentAccessGate.isGuardianVerifiedForUid(context, "uid_parent_1"))

        ParentAccessGate.markGuardianVerifiedForUid(context, "uid_parent_1", nowMs = 1_000L)
        assertTrue(ParentAccessGate.isGuardianVerifiedForUid(context, "uid_parent_1"))
        assertFalse(ParentAccessGate.isGuardianVerifiedForUid(context, "uid_parent_2"))
        assertFalse(ParentAccessGate.isGuardianVerifiedForUid(context, ""))

        ParentAccessGate.clearGuardianVerification(context)
        assertFalse(ParentAccessGate.isGuardianVerifiedForUid(context, "uid_parent_1"))
    }

    // ---------------------------------------------------------
    // 4. Audio Recording Interruption, Corruption & Cleanup
    // ---------------------------------------------------------

    @Test
    fun interruptedOrCorruptedAudioFile_isRejectedAndCacheCleanupWorks() {
        val context = RuntimeEnvironment.getApplication()
        val recDir = File(context.cacheDir, "meeba_recordings").apply { mkdirs() }
        val tinyFile = File(recDir, "truncated.m4a").apply { writeBytes(ByteArray(128)) }
        val missingFile = File(recDir, "missing.m4a")
        val staleFile = File(recDir, "stale.m4a").apply {
            writeBytes(ByteArray(2048))
            setLastModified(1_000L)
        }

        assertFalse(SpeakingAudioRecorder.isPlayableAudioFile(tinyFile))
        assertFalse(SpeakingAudioRecorder.isPlayableAudioFile(missingFile))

        SpeakingAudioRecorder.purgeStaleRecordings(context, nowMs = 1_000L + 25 * 60 * 60 * 1000L)
        assertFalse(staleFile.exists())
        assertTrue(tinyFile.exists())

        SpeakingAudioRecorder.clearAllLocalRecordings(context)
        assertFalse(tinyFile.exists())
    }
}
