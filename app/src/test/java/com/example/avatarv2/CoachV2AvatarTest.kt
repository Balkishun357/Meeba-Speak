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

    @Test
    fun coachMeshyAsset_defaultForAllRolesWithExplicitV2RollbackAndValidGlb() {
        AIRoleId.entries.forEach { role ->
            assertEquals(
                "All roles should default to the newer rigged Meshy GLB: $role",
                CoachV2Spec.COACH_MESHY_ASSET_PATH,
                CoachV2Spec.assetPathForRole(role)
            )
            assertEquals(
                "Explicit bundled_v2 key should select rollback v2 GLB for $role",
                CoachV2Spec.ASSET_PATH,
                CoachV2Spec.assetPathForRole(role, "bundled_v2")
            )
            assertEquals(
                "Explicit meeba_coach_v2 key should select rollback v2 GLB for $role",
                CoachV2Spec.ASSET_PATH,
                CoachV2Spec.assetPathForRole(role, "meeba_coach_v2")
            )
            assertEquals(
                "Explicit bundled_meshy key should select rigged Meshy GLB for $role",
                CoachV2Spec.COACH_MESHY_ASSET_PATH,
                CoachV2Spec.assetPathForRole(role, "bundled_meshy")
            )
        }

        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bytes = ctx.assets.open(CoachV2Spec.COACH_MESHY_ASSET_PATH).use { it.readBytes() }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x46546C67, buf.getInt(0)) // glTF magic
        assertEquals(2, buf.getInt(4)) // GLB v2
        assertEquals(bytes.size, buf.getInt(8))

        val jsonLen = buf.getInt(12)
        val gltf = JSONObject(String(bytes, 20, jsonLen, Charsets.UTF_8))
        assertEquals(24, gltf.getJSONArray("skins").getJSONObject(0).getJSONArray("joints").length())
        assertEquals(3, gltf.getJSONArray("images").length())
        val anims = gltf.getJSONArray("animations")
        val animNames = List(anims.length()) { anims.getJSONObject(it).getString("name") }.toSet()
        assertTrue(animNames.contains("Idle_9"))
        assertTrue(animNames.contains("Agree_Gesture"))
    }

    @Test
    fun portraitFramer_framesMeshyHeadAndShouldersNeverFeetAcrossAspects() {
        // Real world-space bone positions derived from meeba_coach_meshy_rigged.glb (Armature scale=0.01 * IBM)
        val head = floatArrayOf(0.0f, 1.4775f, -0.0312f)
        val headTop = floatArrayOf(0.0189f, 1.7382f, 0.0026f)
        val shoulderY = 1.345f
        val facingFront = floatArrayOf(0.0f, 0.0f, 0.1316f)

        listOf(0.75, 1.0, 1.45, 1.78).forEach { aspect ->
            val f = CoachV2PortraitFramer.computeFromSkeleton(
                headPos = head,
                headTopPos = headTop,
                shoulderY = shoulderY,
                facingDir = facingFront,
                aspect = aspect
            )
            val dist = f.eyeZ - f.targetZ
            assertTrue("Camera must sit in front of +Z facing character (aspect=$aspect)", dist > 0.9)
            val halfVisH = dist * kotlin.math.tan(Math.toRadians(f.fovVerticalDeg * 0.5))
            val visBottomY = f.targetY - halfVisH
            val visTopY = f.targetY + halfVisH

            assertTrue("Head top (1.738m) must fit with headroom (visTop=$visTopY, aspect=$aspect)", visTopY > 1.78)
            assertTrue("Face & neck (1.40-1.65m) must stay centered (targetY=${f.targetY})", f.targetY in 1.40..1.56)
            assertTrue("Shoulders (1.345m) and upper chest must be visible (visBottom=$visBottomY)", visBottomY < 1.25)
            assertTrue("Feet/shoes (0.0-0.14m) must remain well below viewport (visBottom=$visBottomY)", visBottomY > 0.70)
        }

        // Verify Agree_Gesture peak forward lean (Head.y=1.358..1.441, Top.y=1.698, Head.z=+0.158 with Hips X/Z locked)
        val cardFraming = CoachV2PortraitFramer.computeFromSkeleton(head, headTop, shoulderY, facingFront, aspect = 1.45)
        val leanDist = cardFraming.eyeZ - 0.158
        val leanHalfH = leanDist * kotlin.math.tan(Math.toRadians(cardFraming.fovVerticalDeg * 0.5))
        assertTrue("Peak Agree_Gesture lean must still keep hair/glasses inside frame", cardFraming.targetY + leanHalfH > 1.72)
        assertTrue("Peak Agree_Gesture lean must still show shoulders/neck", cardFraming.targetY - leanHalfH < 1.22)
    }

    @Test
    fun cullingPolicy_disablesFrustumCullingForMeshyScaledArmatureRig() {
        // Meshy unskinned culling AABB is scaled by Armature (0.01) -> y = [0.0, 0.0175m].
        val meshyRawBboxMaxY = 0.0175f
        val head = floatArrayOf(0.0f, 1.4775f, -0.0312f)
        val headTop = floatArrayOf(0.0189f, 1.7382f, 0.0026f)
        val f = CoachV2PortraitFramer.computeFromSkeleton(
            headPos = head,
            headTopPos = headTop,
            shoulderY = 1.345f,
            facingDir = floatArrayOf(0.0f, 0.0f, 0.1316f),
            aspect = 1.4
        )
        val distAtOrigin = f.eyeZ // z=0
        val frustumBottomAtOrigin = f.eyeY + (f.targetY - f.eyeY) * (distAtOrigin / (f.eyeZ - f.targetZ)) -
            distAtOrigin * kotlin.math.tan(Math.toRadians(f.fovVerticalDeg * 0.5))
        // Regression proof: without disabling culling, Filament skips drawing the entire Coach!
        assertTrue(
            "Unskinned Meshy AABB maxY ($meshyRawBboxMaxY) sits well below portrait frustum bottom ($frustumBottomAtOrigin)",
            meshyRawBboxMaxY < frustumBottomAtOrigin
        )

        assertTrue(
            CoachV2CullingPolicy.shouldDisableFrustumCulling(
                isFullBodyRig = true,
                rawBboxHeight = meshyRawBboxMaxY,
                skeletonHeadY = head[1]
            )
        )
        assertTrue(
            CoachV2CullingPolicy.shouldDisableFrustumCulling(
                isFullBodyRig = false,
                rawBboxHeight = meshyRawBboxMaxY,
                skeletonHeadY = head[1]
            )
        )
        // Normal scale-1.0 bust rollback GLB (meeba_coach_v2.glb height ~0.868m) keeps culling enabled.
        assertFalse(
            CoachV2CullingPolicy.shouldDisableFrustumCulling(
                isFullBodyRig = false,
                rawBboxHeight = 0.868f,
                skeletonHeadY = 0.62f
            )
        )
    }

    @Test
    fun boundsNormalizer_expandsMeshyScaledArmatureBoxAndGuardsInvalidInputs() {
        val box = CoachV2BoundsNormalizer.computeExpandedLocalBox(
            worldScaleX = 0.01f,
            worldScaleY = 0.01f,
            worldScaleZ = 0.01f,
            headWorldX = 0.0f,
            headWorldZ = -0.0312f,
            headTopWorldY = 1.7382f
        )!!
        // Transform back through Armature scale (0.01) to prove true world-space bounds cover full Coach body.
        val worldMinY = (box.centerY - box.halfExtentY) * 0.01f
        val worldMaxY = (box.centerY + box.halfExtentY) * 0.01f
        val worldMinX = (box.centerX - box.halfExtentX) * 0.01f
        val worldMaxX = (box.centerX + box.halfExtentX) * 0.01f
        val worldMinZ = (box.centerZ - box.halfExtentZ) * 0.01f
        val worldMaxZ = (box.centerZ + box.halfExtentZ) * 0.01f

        assertTrue("Expected worldMinY <= -0.10, got $worldMinY", worldMinY <= -0.10f)
        assertTrue("Expected worldMaxY >= 2.00, got $worldMaxY", worldMaxY >= 2.00f)
        assertTrue("Expected world X span to cover gesturing arms", worldMinX <= -0.90f && worldMaxX >= 0.90f)
        assertTrue("Expected world Z span to cover Agree_Gesture forward lean", worldMinZ <= -0.90f && worldMaxZ >= 0.90f)

        // Reject degenerate/non-finite scales
        assertEquals(null, CoachV2BoundsNormalizer.computeExpandedLocalBox(0f, 0.01f, 0.01f, 0f, 0f, 1.74f))
        assertEquals(null, CoachV2BoundsNormalizer.computeExpandedLocalBox(Float.NaN, 0.01f, 0.01f, 0f, 0f, 1.74f))

        // Validate plausible human head guards against stale unscaled cm coordinates (e.g. 147.75) or floor origin (0)
        assertTrue(CoachV2BoundsNormalizer.isPlausibleHumanHead(floatArrayOf(0f, 1.4775f, -0.0312f)))
        assertFalse(CoachV2BoundsNormalizer.isPlausibleHumanHead(floatArrayOf(0f, 147.75f, -3.12f)))
        assertFalse(CoachV2BoundsNormalizer.isPlausibleHumanHead(floatArrayOf(0f, 0.0175f, 0f)))
        assertFalse(CoachV2BoundsNormalizer.isPlausibleHumanHead(floatArrayOf(Float.NaN, 1.48f, 0f)))

        // Finite matrix check
        assertTrue(CoachV2BoundsNormalizer.areAllFinite(FloatArray(16) { it.toFloat() }))
        assertFalse(CoachV2BoundsNormalizer.areAllFinite(FloatArray(16) { if (it == 12) Float.POSITIVE_INFINITY else 0f }))
    }
}
