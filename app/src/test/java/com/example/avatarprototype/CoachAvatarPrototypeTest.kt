package com.example.avatarprototype

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.ai.LiveConnectionPhase
import com.example.ai.LiveConversationUiState
import com.example.avatar.LivePlaybackObserver
import com.example.avatar.PlaybackAudioMonitor
import com.example.data.AIRoleId
import com.example.data.LearnerProfile
import com.example.ui.theme.MeebaSpeakTheme
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CoachAvatarPrototypeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun testLearner(): LearnerProfile = LearnerProfile(
        id = "proto-learner-1",
        displayName = "Aarav",
        ageBand = "6-8",
        preferredLanguage = "Bilingual Hindi-English"
    )

    private class FakePlaybackMonitor : PlaybackAudioMonitor {
        var observer: LivePlaybackObserver? = null
        var headFrame: Long = 0L
        var writtenFrames: Long = 0L
        var playing: Boolean = false

        override fun setPlaybackObserver(observer: LivePlaybackObserver?) {
            this.observer = observer
        }

        override fun currentPlaybackHeadFrame(): Long = headFrame
        override fun currentWrittenFrames(): Long = writtenFrames
        override fun isPlaybackCurrentlyActive(): Boolean = playing
    }

    private fun pcmSine24k(freqHz: Double, samples: Int, amp: Double = 0.45): ByteArray {
        val out = ByteArray(samples * 2)
        for (i in 0 until samples) {
            val s = (sin(2.0 * PI * freqHz * i / 24_000.0) * amp * 32767.0).toInt().coerceIn(-32768, 32767)
            out[i * 2] = (s and 0xFF).toByte()
            out[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
        }
        return out
    }

    @Test
    fun prototypeGlbAsset_isValidBinaryGlbV2WithRigMorphsAndThreeClips() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bytes = context.assets.open(ProtoAvatarAssetSpec.ASSET_PATH).use { it.readBytes() }
        assertTrue("GLB should be substantial (> 100 KB), got ${bytes.size}", bytes.size > 100_000)

        val header = ByteBuffer.wrap(bytes, 0, 12).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x46546C67, header.getInt(0))
        assertEquals(2, header.getInt(4))
        assertEquals(bytes.size, header.getInt(8))

        val jsonLen = ByteBuffer.wrap(bytes, 12, 4).order(ByteOrder.LITTLE_ENDIAN).int
        val jsonType = ByteBuffer.wrap(bytes, 16, 4).order(ByteOrder.LITTLE_ENDIAN).int
        assertEquals(0x4E4F534A, jsonType)

        val binOffset = 20 + jsonLen
        val binLen = ByteBuffer.wrap(bytes, binOffset, 4).order(ByteOrder.LITTLE_ENDIAN).int
        val binType = ByteBuffer.wrap(bytes, binOffset + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
        assertEquals(0x004E4942, binType)
        assertEquals(bytes.size, binOffset + 8 + binLen)
        val binStart = binOffset + 8

        val doc = JSONObject(String(bytes, 20, jsonLen, Charsets.UTF_8).trimEnd())
        assertEquals(0, doc.optJSONArray("images")?.length() ?: 0)
        assertEquals(0, doc.optJSONArray("textures")?.length() ?: 0)

        // Verify 11-joint upper-body skeleton
        val skins = doc.getJSONArray("skins")
        assertEquals(1, skins.length())
        val joints = skins.getJSONObject(0).getJSONArray("joints")
        assertEquals(11, joints.length())
        val nodes = doc.getJSONArray("nodes")
        val jointNames = (0 until joints.length()).map { nodes.getJSONObject(joints.getInt(it)).getString("name") }
        listOf("Head", "Neck", "Jaw", "EyeLeft", "EyeRight", "Chest", "Spine").forEach { req ->
            assertTrue("Missing joint $req in $jointNames", req in jointNames)
        }

        // Verify >= 3 animation clips
        val anims = doc.getJSONArray("animations")
        val clipNames = (0 until anims.length()).map { anims.getJSONObject(it).getString("name") }
        listOf("idle_listen", "speaking", "thinking").forEach { req ->
            assertTrue("Missing clip $req in $clipNames", req in clipNames)
        }

        // Verify morph targets & unit-sum weights
        val meshes = doc.getJSONArray("meshes")
        val accessors = doc.getJSONArray("accessors")
        val bufferViews = doc.getJSONArray("bufferViews")
        var morphMeshCount = 0
        val maxDeltaByTarget = FloatArray(ProtoBlendshapes.MORPH_TARGET_COUNT)

        for (mi in 0 until meshes.length()) {
            val mesh = meshes.getJSONObject(mi)
            val prim = mesh.getJSONArray("primitives").getJSONObject(0)
            val attrs = prim.getJSONObject("attributes")

            // Weights sum to 1.0
            val wAcc = accessors.getJSONObject(attrs.getInt("WEIGHTS_0"))
            val wBv = bufferViews.getJSONObject(wAcc.getInt("bufferView"))
            val wCount = wAcc.getInt("count")
            val wBuf = ByteBuffer.wrap(bytes, binStart + wBv.getInt("byteOffset"), wCount * 16)
                .order(ByteOrder.LITTLE_ENDIAN)
            for (vi in 0 until wCount) {
                val sum = wBuf.float + wBuf.float + wBuf.float + wBuf.float
                assertTrue("Unnormalized skin weight sum=$sum in ${mesh.getString("name")}", abs(sum - 1.0f) < 0.003f)
            }

            if (prim.has("targets")) {
                morphMeshCount++
                val tNamesJson = mesh.getJSONObject("extras").getJSONArray("targetNames")
                val tNames = (0 until tNamesJson.length()).map { tNamesJson.getString(it) }
                assertEquals(ProtoBlendshapes.ORDERED_TARGET_NAMES, tNames)
                val targets = prim.getJSONArray("targets")
                for (ti in 0 until targets.length()) {
                    val da = accessors.getJSONObject(targets.getJSONObject(ti).getInt("POSITION"))
                    val mins = da.getJSONArray("min")
                    val maxs = da.getJSONArray("max")
                    var mag = 0f
                    for (k in 0..2) {
                        mag = maxOf(mag, abs(mins.getDouble(k).toFloat()), abs(maxs.getDouble(k).toFloat()))
                    }
                    maxDeltaByTarget[ti] = maxOf(maxDeltaByTarget[ti], mag)
                }
            }
        }

        assertTrue("Expected morph-enabled face meshes >= 4, got $morphMeshCount", morphMeshCount >= 4)
        for (ti in 0 until ProtoBlendshapes.MORPH_TARGET_COUNT) {
            assertTrue(
                "Morph target ${ProtoBlendshapes.ORDERED_TARGET_NAMES[ti]} delta too small: ${maxDeltaByTarget[ti]}",
                maxDeltaByTarget[ti] > 0.004f
            )
        }
    }

    @Test
    fun lipSyncTracker_tracksPlaybackHeadAndWipesOnInterrupt() {
        val monitor = FakePlaybackMonitor()
        val tracker = ProtoAudioLipSyncTracker()
        tracker.attach(monitor)
        assertTrue(tracker.isObserverConnected)

        val pcm = pcmSine24k(freqHz = 320.0, samples = 2400) // 100 ms voiced vowel-like tone
        monitor.playing = true
        monitor.writtenFrames = 2400L
        monitor.headFrame = 480L
        tracker.onOutputPcmWritten(pcm, 0, pcm.size, startFrameIndex = 0L)

        val activeSnap = tracker.sampleAtCurrentPlaybackHead()
        assertTrue(activeSnap.observerConnected)
        assertTrue(activeSnap.isTrackPlaying)
        assertTrue("Expected voiced energy at playback head", activeSnap.features.isVoiced)
        assertTrue("Expected RMS > 0.1, got ${activeSnap.features.rmsEnergy}", activeSnap.features.rmsEnergy > 0.1f)
        assertTrue("Expected remaining bufferedMs > 0", activeSnap.bufferedMs > 0L)

        // Interruption immediately clears buffer and latches interrupted state
        tracker.onPlaybackInterrupted()
        val intSnap = tracker.sampleAtCurrentPlaybackHead()
        assertTrue(intSnap.wasInterrupted)
        assertFalse(intSnap.isTrackPlaying)
        assertEquals(0L, intSnap.bufferedMs)
        assertFalse(intSnap.features.isVoiced)

        // Stopped track never reports voiced lip-sync
        monitor.playing = false
        tracker.onPlaybackStopped()
        val stopSnap = tracker.sampleAtCurrentPlaybackHead()
        assertFalse(stopSnap.isTrackPlaying)
        assertFalse(stopSnap.features.isVoiced)

        tracker.detach()
        assertFalse(tracker.isObserverConnected)
    }

    @Test
    fun animator_neverFakesSpeechAndSnapsClosedOnInterruptOrConsentRevoked() {
        val anim = ProtoAvatarAnimator()

        // 1. Static idle keeps mouth closed
        val staticFrame = anim.step(
            elapsedSec = 0.5f,
            phase = LiveConnectionPhase.IDLE,
            audio = ProtoAudioFeatures.SILENCE,
            isTrackPlaying = false,
            wasInterrupted = false,
            consentGranted = true,
            previewMode = ProtoPreviewMode.STATIC_IDLE
        )
        assertEquals(ProtoAnimState.STATIC_IDLE, staticFrame.state)
        assertTrue(staticFrame.blendshapes.isMouthClosed)
        assertFalse(staticFrame.isLiveLipSyncActive)

        // 2. AI_SPEAKING without active playback must NOT open mouth
        val silentAiFrame = anim.step(
            elapsedSec = 1.0f,
            phase = LiveConnectionPhase.AI_SPEAKING,
            audio = ProtoAudioFeatures.SILENCE,
            isTrackPlaying = false,
            wasInterrupted = false,
            consentGranted = true,
            previewMode = ProtoPreviewMode.LIVE_AUTO
        )
        assertTrue("Must not fake speech when audio track is not playing", silentAiFrame.blendshapes.isMouthClosed)
        assertFalse(silentAiFrame.isLiveLipSyncActive)

        // 3. Voiced AudioTrack playback opens jaw & mouth with liveLipSyncActive = true
        val voiced = ProtoAudioFeatures(
            rmsEnergy = 0.14f,
            lowBandRatio = 0.60f,
            midBandRatio = 0.30f,
            highBandRatio = 0.10f,
            zeroCrossingRate = 0.08f,
            isVoiced = true,
            startFrameIndex = 0L
        )
        var speakingFrame = silentAiFrame
        for (i in 1..6) {
            speakingFrame = anim.step(
                elapsedSec = 1.0f + i * 0.033f,
                phase = LiveConnectionPhase.AI_SPEAKING,
                audio = voiced,
                isTrackPlaying = true,
                wasInterrupted = false,
                consentGranted = true,
                playbackHeadFrame = i * 480L,
                previewMode = ProtoPreviewMode.LIVE_AUTO
            )
        }
        assertEquals(ProtoAnimState.SPEAKING, speakingFrame.state)
        assertTrue(speakingFrame.isLiveLipSyncActive)
        assertTrue("Expected jawOpen > 0.25, got ${speakingFrame.blendshapes.jawOpen}", speakingFrame.blendshapes.jawOpen > 0.25f)
        assertTrue("Expected mouthOpen > 0.20, got ${speakingFrame.blendshapes.mouthOpen}", speakingFrame.blendshapes.mouthOpen > 0.20f)

        // 4. Interruption snaps mouth closed in a SINGLE frame
        val interruptedFrame = anim.step(
            elapsedSec = 1.25f,
            phase = LiveConnectionPhase.AI_SPEAKING,
            audio = voiced,
            isTrackPlaying = true,
            wasInterrupted = true,
            consentGranted = true,
            previewMode = ProtoPreviewMode.LIVE_AUTO
        )
        assertEquals(ProtoAnimState.INTERRUPTED, interruptedFrame.state)
        assertTrue("Expected instant mouth close on interrupt", interruptedFrame.blendshapes.isMouthClosed)
        assertFalse(interruptedFrame.isLiveLipSyncActive)

        // 5. Consent revoked keeps avatar disconnected and silent
        val revokedFrame = anim.step(
            elapsedSec = 1.35f,
            phase = LiveConnectionPhase.AI_SPEAKING,
            audio = voiced,
            isTrackPlaying = true,
            wasInterrupted = false,
            consentGranted = false,
            previewMode = ProtoPreviewMode.LIVE_AUTO
        )
        assertEquals(ProtoAnimState.DISCONNECTED, revokedFrame.state)
        assertTrue(revokedFrame.blendshapes.isMouthClosed)

        // 6. QA Blink closes both eyes cleanly
        val blinkFrame = anim.step(
            elapsedSec = 1.45f,
            phase = LiveConnectionPhase.IDLE,
            audio = ProtoAudioFeatures.SILENCE,
            isTrackPlaying = false,
            wasInterrupted = false,
            consentGranted = true,
            previewMode = ProtoPreviewMode.PREVIEW_BLINK
        )
        assertTrue(blinkFrame.blendshapes.eyeBlinkLeft > 0.9f)
        assertTrue(blinkFrame.blendshapes.eyeBlinkRight > 0.9f)
    }

    @Test
    fun prototypeScreen_showsHeroBeforeAndDuringLiveWithHonestErrorOnJvm() {
        val monitor = FakePlaybackMonitor()
        val liveIdle = LiveConversationUiState(roleId = AIRoleId.COACH, phase = LiveConnectionPhase.IDLE)

        composeRule.setContent {
            MeebaSpeakTheme {
                ProtoCoachAvatarScreen(
                    learner = testLearner(),
                    liveSessionState = liveIdle,
                    aiConsentGranted = true,
                    livePlaybackMonitor = monitor,
                    onBack = {},
                    onStartLiveSession = { _, _ -> },
                    onToggleLiveMute = {},
                    onInterruptLiveAi = {},
                    onFinishLiveSession = {},
                    onStopLiveOnBackground = {},
                    onSwitchToTurnBased = {},
                    onOpenParentSafety = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("proto_avatar_hero_stage").assertIsDisplayed()
        composeRule.onNodeWithTag("proto_avatar_surface").assertIsDisplayed()
        composeRule.onNodeWithTag("proto_objective_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("proto_start_live_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("proto_turn_based_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("proto_debug_diagnostics").performScrollTo().assertIsDisplayed()
        // On Robolectric JVM without native Filament .so, error banner must appear honestly.
        composeRule.onNodeWithTag("proto_avatar_error_banner").assertIsDisplayed()
    }

    @Test
    fun prototypeScreen_keepsHeroMountedDuringActiveLiveSession() {
        val monitor = FakePlaybackMonitor()
        val liveSpeaking = LiveConversationUiState(
            roleId = AIRoleId.COACH,
            phase = LiveConnectionPhase.AI_SPEAKING,
            elapsedSeconds = 12,
            partialAiTranscript = "Hello Aarav! Tell me about your favourite part of school."
        )

        composeRule.setContent {
            MeebaSpeakTheme {
                ProtoCoachAvatarScreen(
                    learner = testLearner(),
                    liveSessionState = liveSpeaking,
                    aiConsentGranted = true,
                    livePlaybackMonitor = monitor,
                    onBack = {},
                    onStartLiveSession = { _, _ -> },
                    onToggleLiveMute = {},
                    onInterruptLiveAi = {},
                    onFinishLiveSession = {},
                    onStopLiveOnBackground = {},
                    onSwitchToTurnBased = {},
                    onOpenParentSafety = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("proto_avatar_hero_stage").assertIsDisplayed()
        composeRule.onNodeWithTag("proto_avatar_surface").assertIsDisplayed()
        composeRule.onNodeWithText("AI Speaking...").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("proto_mute_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("proto_interrupt_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("proto_finish_live_button").performScrollTo().assertIsDisplayed()
    }
}
