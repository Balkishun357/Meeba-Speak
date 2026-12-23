package com.example.avatarv2

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.ai.LiveConnectionPhase
import com.example.ai.LiveConversationUiState
import com.example.avatar.LivePlaybackObserver
import com.example.avatar.PlaybackAudioMonitor
import com.example.data.AIRoleId
import com.example.data.LearnerProfile
import com.example.data.RoleSessionPhase
import com.example.data.RoleSessionSnapshot
import com.example.data.SkillDomainId
import com.example.ui.screens.RolePlaySessionScreen
import com.example.ui.screens.SpeakingCoachScreen
import com.example.ui.theme.MeebaSpeakTheme
import com.example.viewmodel.CoachSessionUiState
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
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class CoachV2AvatarTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun learner() = LearnerProfile(
        id = "v2-learner",
        displayName = "Aarav",
        ageBand = "6-8",
        preferredLanguage = "Bilingual Hindi-English"
    )

    private class FakeMonitor : PlaybackAudioMonitor {
        var obs: LivePlaybackObserver? = null
        var head = 0L
        var written = 0L
        var playing = false
        override fun setPlaybackObserver(observer: LivePlaybackObserver?) { obs = observer }
        override fun currentPlaybackHeadFrame() = head
        override fun currentWrittenFrames() = written
        override fun isPlaybackCurrentlyActive() = playing
    }

    @Test
    fun coachV2Glb_hasEmbeddedPngTexturesFullRig30MorphsAnd6Clips() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bytes = ctx.assets.open(CoachV2Spec.ASSET_PATH).use { it.readBytes() }
        val hdr = ByteBuffer.wrap(bytes, 0, 12).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x46546C67, hdr.getInt(0))
        assertEquals(2, hdr.getInt(4))
        assertEquals(bytes.size, hdr.getInt(8))

        val jLen = ByteBuffer.wrap(bytes, 12, 4).order(ByteOrder.LITTLE_ENDIAN).int
        val doc = JSONObject(String(bytes, 20, jLen, Charsets.UTF_8).trimEnd())
        val binStart = 20 + jLen + 8

        // 4 embedded PNG textures (skin, polo w/ badge, radial brown eye, espresso hair)
        val imgs = doc.getJSONArray("images")
        assertEquals(4, imgs.length())
        for (i in 0 until imgs.length()) {
            val im = imgs.getJSONObject(i)
            assertFalse("External URI forbidden", im.has("uri"))
            assertEquals("image/png", im.getString("mimeType"))
        }

        // 38 bones including clavicles, arms, hands, and 5 fingers/hand
        val nodes = doc.getJSONArray("nodes")
        val joints = doc.getJSONArray("skins").getJSONObject(0).getJSONArray("joints")
        assertEquals(38, joints.length())
        val boneNames = (0 until joints.length()).map { nodes.getJSONObject(joints.getInt(it)).getString("name") }.toSet()
        listOf(
            "Head", "Neck", "Jaw", "Tongue", "EyeLeft", "EyeRight",
            "ClavicleL", "ClavicleR", "UpperArmR", "ForearmR", "HandR",
            "Thumb1R", "Index1R", "Middle1R", "Ring1R", "Pinky1R"
        ).forEach { assertTrue("Missing bone $it", it in boneNames) }

        // All 6 animation clips
        val anims = doc.getJSONArray("animations")
        val clipNames = (0 until anims.length()).map { anims.getJSONObject(it).getString("name") }.toSet()
        listOf("idle_listen", "talk_calm", "talk_encouraging", "think_brief", "nod_warm", "interrupted").forEach {
            assertTrue("Missing clip $it", it in clipNames)
        }

        // All 30 morph targets with non-zero vertex deformation + normalized skin weights
        val meshes = doc.getJSONArray("meshes")
        val accs = doc.getJSONArray("accessors")
        val bvs = doc.getJSONArray("bufferViews")
        val maxDelta = FloatArray(CoachV2Blendshapes.MORPH_TARGET_COUNT)
        var morphMeshes = 0
        for (mi in 0 until meshes.length()) {
            val m = meshes.getJSONObject(mi)
            val p = m.getJSONArray("primitives").getJSONObject(0)
            val attrs = p.getJSONObject("attributes")
            val wa = accs.getJSONObject(attrs.getInt("WEIGHTS_0"))
            val wbv = bvs.getJSONObject(wa.getInt("bufferView"))
            val wb = ByteBuffer.wrap(bytes, binStart + wbv.getInt("byteOffset"), wa.getInt("count") * 16)
                .order(ByteOrder.LITTLE_ENDIAN)
            for (v in 0 until wa.getInt("count")) {
                val sum = wb.float + wb.float + wb.float + wb.float
                assertTrue("Unnormalized skin weight sum=$sum", abs(sum - 1f) < 0.003f)
            }
            if (p.has("targets")) {
                morphMeshes++
                val tnames = m.getJSONObject("extras").getJSONArray("targetNames")
                val list = (0 until tnames.length()).map { tnames.getString(it) }
                assertEquals(CoachV2Blendshapes.ORDERED_TARGET_NAMES, list)
                val ts = p.getJSONArray("targets")
                for (ti in 0 until ts.length()) {
                    val da = accs.getJSONObject(ts.getJSONObject(ti).getInt("POSITION"))
                    val mins = da.getJSONArray("min")
                    val maxs = da.getJSONArray("max")
                    for (k in 0..2) {
                        maxDelta[ti] = maxOf(maxDelta[ti], abs(mins.getDouble(k).toFloat()), abs(maxs.getDouble(k).toFloat()))
                    }
                }
            }
        }
        assertTrue("Expected >= 7 morph meshes (face, lips, upper/lower teeth, tongue, lids, brows)", morphMeshes >= 7)
        for (ti in 0 until CoachV2Blendshapes.MORPH_TARGET_COUNT) {
            if (CoachV2Blendshapes.ORDERED_TARGET_NAMES[ti] != "viseme_sil") {
                assertTrue("Target ${CoachV2Blendshapes.ORDERED_TARGET_NAMES[ti]} too weak", maxDelta[ti] > 0.003f)
            }
        }
    }

    @Test
    fun trackerAndAnimator_driveVisemesAndSnapClosedOnInterrupt() {
        val mon = FakeMonitor()
        val tracker = CoachV2AudioVisemeTracker()
        tracker.attach(mon)
        val pcm = ByteArray(2400 * 2)
        for (i in 0 until 2400) {
            val s = (sin(2.0 * PI * 300.0 * i / 24_000.0) * 0.45 * 32767.0).toInt()
            pcm[i * 2] = (s and 0xFF).toByte()
            pcm[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
        }
        mon.playing = true; mon.written = 2400; mon.head = 480
        tracker.onOutputPcmWritten(pcm, 0, pcm.size, 0L)
        val snap = tracker.sampleAtPlaybackHead()
        assertTrue(snap.isTrackPlaying)
        assertTrue(snap.slice.isVoiced)

        val anim = CoachV2Animator()
        var liveFrame = anim.step(0.1f, CoachV2Mode.AUTO, LiveConnectionPhase.AI_SPEAKING, snap.slice, true, false, true, 480)
        for (i in 2..6) {
            liveFrame = anim.step(i * 0.033f, CoachV2Mode.AUTO, LiveConnectionPhase.AI_SPEAKING, snap.slice, true, false, true, i * 480L)
        }
        assertTrue(liveFrame.isLiveLipSyncActive)
        assertTrue(liveFrame.blendshapes.jawOpen > 0.2f)
        assertEquals(CoachV2State.SPEAKING, liveFrame.state)

        // Instant mouth closure on interrupt
        tracker.onPlaybackInterrupted()
        val intSnap = tracker.sampleAtPlaybackHead()
        val intFrame = anim.step(0.4f, CoachV2Mode.AUTO, LiveConnectionPhase.AI_SPEAKING, intSnap.slice, intSnap.isTrackPlaying, intSnap.wasInterrupted, true)
        assertEquals(CoachV2State.INTERRUPTED, intFrame.state)
        assertTrue(intFrame.blendshapes.isMouthClosed)
        assertFalse(intFrame.isLiveLipSyncActive)

        // All 5 visual verification states
        assertEquals(CoachV2State.SMILING, anim.step(0.5f, CoachV2Mode.SMILE, LiveConnectionPhase.IDLE, CoachV2AudioSlice.SILENCE, false, false, true).state)
        assertEquals(CoachV2State.THINKING, anim.step(0.6f, CoachV2Mode.THINK, LiveConnectionPhase.IDLE, CoachV2AudioSlice.SILENCE, false, false, true).state)
        assertEquals(CoachV2State.LISTENING, anim.step(0.7f, CoachV2Mode.LISTEN, LiveConnectionPhase.IDLE, CoachV2AudioSlice.SILENCE, false, false, true).state)
        assertEquals(CoachV2State.IDLE, anim.step(0.8f, CoachV2Mode.IDLE, LiveConnectionPhase.IDLE, CoachV2AudioSlice.SILENCE, false, false, true).state)
        assertEquals(CoachV2State.SPEAKING, anim.step(0.9f, CoachV2Mode.SPEAK, LiveConnectionPhase.IDLE, CoachV2AudioSlice.SILENCE, false, false, true).state)
        tracker.detach()
    }

    @Test
    fun coachV2Screen_showsAllMilestoneControlsAndHonestJvmError() {
        composeRule.setContent {
            MeebaSpeakTheme {
                CoachV2Screen(
                    learner = learner(),
                    liveSessionState = LiveConversationUiState(roleId = AIRoleId.COACH, phase = LiveConnectionPhase.IDLE),
                    aiConsentGranted = true,
                    livePlaybackMonitor = FakeMonitor(),
                    onBack = {}, onStartLiveSession = { _, _ -> }, onToggleLiveMute = {},
                    onInterruptLiveAi = {}, onFinishLiveSession = {}, onStopLiveOnBackground = {},
                    onSwitchToTurnBased = {}, onOpenParentSafety = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("coach_v2_hero_stage").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_v2_error_banner").assertIsDisplayed()
        composeRule.onNodeWithText("AI Public Speaking Coach").assertIsDisplayed()
        composeRule.onNodeWithText("AI बोलने के कोच").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_v2_mode_idle").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_v2_mode_smile").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_v2_mode_speak").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_v2_mode_think").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_v2_mode_listen").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_v2_start_live_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_v2_turn_based_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun coachV2RoleSlot_respectsRemoteGateConsentSimpleViewAndRendererFailure() {
        var triggerFail: (() -> Unit)? = null
        composeRule.setContent {
            MeebaSpeakTheme {
                // Both flags off (release default) -> renders nothing
                CoachV2RoleSlot(
                    roleId = AIRoleId.COACH,
                    liveState = LiveConversationUiState(roleId = AIRoleId.COACH, phase = LiveConnectionPhase.IDLE),
                    aiConsentGranted = true,
                    playbackMonitor = null,
                    isLiveActive = false,
                    pocFlagOverride = false,
                    remoteFlagOverride = false
                )
                // Remote flag true in release -> renders slot with 5 preview mode chips
                CoachV2RoleSlot(
                    roleId = AIRoleId.FRIEND,
                    liveState = LiveConversationUiState(roleId = AIRoleId.FRIEND, phase = LiveConnectionPhase.IDLE),
                    aiConsentGranted = true,
                    playbackMonitor = null,
                    isLiveActive = false,
                    pocFlagOverride = false,
                    remoteFlagOverride = true,
                    rendererOverride = { _, onFail -> triggerFail = onFail }
                )
            }
        }

        composeRule.onNodeWithTag("coach_avatar_slot").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_avatar_3d_container").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_v2_role_mode_idle").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_v2_role_mode_smile").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_v2_role_mode_speak").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_v2_role_mode_think").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_v2_role_mode_listen").performScrollTo().assertIsDisplayed()

        // Simple View toggle -> visible static 2D fallback
        composeRule.onNodeWithTag("coach_avatar_toggle_simple_view").performClick()
        composeRule.onNodeWithTag("coach_avatar_fallback_view").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_avatar_static_2d_image").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_avatar_toggle_simple_view").performClick()
        composeRule.onNodeWithTag("coach_avatar_3d_container").assertIsDisplayed()

        // Simulated Filament error -> automatic static 2D fallback
        composeRule.runOnUiThread { triggerFail?.invoke() }
        composeRule.onNodeWithTag("coach_avatar_fallback_view").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_avatar_static_2d_image").assertIsDisplayed()
    }

    @Test
    fun rolePlaySessionScreen_showsCoachV2SlotBeforeLiveStarts() {
        val session = RoleSessionSnapshot(
            roleId = AIRoleId.COACH,
            topic = "My School",
            learningObjective = "Explain what makes your school day interesting.",
            targetSkillDomain = SkillDomainId.S01_SPEAKING_FUNDAMENTALS,
            phase = RoleSessionPhase.INTRO,
            language = "Hinglish"
        )
        composeRule.setContent {
            MeebaSpeakTheme {
                RolePlaySessionScreen(
                    learner = learner(),
                    session = session,
                    aiConsentGranted = true,
                    onBack = {}, onStartTurn = {}, onSubmitReply = {},
                    onTranscribeVoiceNote = { _, _, _, _ -> },
                    onPause = {}, onResume = {}, onSkip = {}, onRepeat = {},
                    onFinishEarly = {}, onOpenParentSafety = {},
                    liveSessionState = LiveConversationUiState(roleId = AIRoleId.COACH, phase = LiveConnectionPhase.IDLE)
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("coach_avatar_slot").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_avatar_fallback_view").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_avatar_static_2d_image").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun speakingCoachScreen_showsCoachV2SlotBeforeLiveStarts() {
        composeRule.setContent {
            MeebaSpeakTheme {
                SpeakingCoachScreen(
                    learner = learner(),
                    missionTopic = "My School",
                    sessionState = CoachSessionUiState(),
                    onBack = {}, onStartSession = { _, _ -> }, onSubmitReply = {}, onResetSession = {},
                    aiConsentGranted = true,
                    liveSessionState = LiveConversationUiState(roleId = AIRoleId.COACH, phase = LiveConnectionPhase.IDLE)
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("coach_avatar_slot").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_avatar_fallback_view").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("coach_avatar_static_2d_image").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun coachV2RoleSlot_recomposesImmediatelyWhenRemoteFlagFlipsTrue() {
        val prev = com.example.avatar.CoachAvatarFeatureGate.isRemoteAvatarFlagEnabled
        try {
            com.example.avatar.CoachAvatarFeatureGate.setRemoteAvatarFlag(false)
            composeRule.setContent {
                MeebaSpeakTheme {
                    CoachV2RoleSlot(
                        roleId = AIRoleId.COACH,
                        liveState = LiveConversationUiState(roleId = AIRoleId.COACH, phase = LiveConnectionPhase.IDLE),
                        aiConsentGranted = true,
                        playbackMonitor = null,
                        isLiveActive = false,
                        pocFlagOverride = false,
                        rendererOverride = { _, _ -> }
                    )
                }
            }
            composeRule.onNodeWithTag("coach_avatar_slot").assertDoesNotExist()
            com.example.avatar.CoachAvatarFeatureGate.setRemoteAvatarFlag(true)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("coach_avatar_slot").assertIsDisplayed()
            composeRule.onNodeWithTag("coach_avatar_3d_container").assertIsDisplayed()
        } finally {
            com.example.avatar.CoachAvatarFeatureGate.setRemoteAvatarFlag(prev)
        }
    }
}
