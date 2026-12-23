package com.example.avatarv2

import android.content.Context
import android.opengl.Matrix
import android.os.Build
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceView
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.filament.Camera
import com.google.android.filament.Colors
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.SwapChain
import com.google.android.filament.TransformManager
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.utils.Utils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.tan

/**
 * Brand-new independent native Google Filament 1.82.0 renderer for Meeba AI Coach v2.
 * Loads `avatar_v2/meeba_coach_v2.glb` with embedded PNG PBR textures and drives
 * all 30 morph targets + 6 skeletal clips in real time on a fixed `SurfaceView`.
 */
@Composable
fun CoachV2AvatarSurface(
    frame: CoachV2Frame,
    modifier: Modifier = Modifier,
    assetPath: String = CoachV2Spec.ASSET_PATH,
    useTextureView: Boolean = false,
    onDiagnostics: (CoachV2Diagnostics) -> Unit = {},
    onError: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestFrame by rememberUpdatedState(frame)
    val latestDiag by rememberUpdatedState(onDiagnostics)
    val latestErr by rememberUpdatedState(onError)

    val host = remember(context, assetPath) {
        CoachV2FilamentHost(
            context = context.applicationContext,
            assetPath = assetPath,
            onDiag = { latestDiag(it) },
            onErr = { latestErr(it) }
        )
    }

    LaunchedEffect(frame) { host.updateFrame(frame) }

    DisposableEffect(lifecycleOwner, host) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> host.resume()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> host.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        host.updateFrame(latestFrame)
        host.resume()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            host.destroy()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            if (useTextureView) {
                TextureView(ctx).apply {
                    isOpaque = true
                }.also { host.attachTextureView(it) }
            } else {
                SurfaceView(ctx).apply {
                    setZOrderMediaOverlay(false)
                }.also { host.attach(it) }
            }
        },
        update = { host.updateFrame(latestFrame) }
    )
}

private class CoachV2FilamentHost(
    private val context: Context,
    private val assetPath: String,
    private val onDiag: (CoachV2Diagnostics) -> Unit,
    private val onErr: (String) -> Unit
) : Choreographer.FrameCallback {

    private var engine: Engine? = null
    private var renderer: Renderer? = null
    private var scene: Scene? = null
    private var view: View? = null
    private var camera: Camera? = null
    private var cameraEntity = 0
    private var keyLight = 0
    private var fillLight = 0
    private var rimLight = 0
    private var indirectLight: IndirectLight? = null
    private var skybox: Skybox? = null
    private var swapChain: SwapChain? = null
    private var uiHelper: UiHelper? = null
    private var provider: UbershaderProvider? = null
    private var loader: AssetLoader? = null
    private var resLoader: ResourceLoader? = null
    private var asset: FilamentAsset? = null

    private val morphEntities = mutableListOf<Pair<Int, Int>>() // (entity, morphCount)
    private val clipIndex = mutableMapOf<String, Int>()
    private var headEntity = 0
    private var jawEntity = 0
    private var eyeLEntity = 0
    private var eyeREntity = 0
    private val headBase = FloatArray(16)
    private val jawBase = FloatArray(16)
    private val eyeLBase = FloatArray(16)
    private val eyeRBase = FloatArray(16)
    private val animScratch = FloatArray(16)
    private val rotScratch = FloatArray(16)
    private val mulScratch = FloatArray(16)
    private val fullWeights = FloatArray(CoachV2Blendshapes.MORPH_TARGET_COUNT)

    private var camEye = doubleArrayOf(0.0, 0.56, 1.38)
    private var camTarget = doubleArrayOf(0.0, 0.49, 0.04)

    private var assetLoaded = false
    private var assetBytes = 0
    private var boneCount = 0
    private var surfaceReady = false
    private var surfW = 0
    private var surfH = 0
    private var framesRendered = 0L
    private var fpsStartNs = 0L
    private var fpsFrames = 0
    private var measuredFps = 0f
    private var errorMsg: String? = null

    private var choreographer: Choreographer? = null
    private var lastFrameNs = 0L
    private var animStartNs = 0L
    private var currentFrame = CoachV2Frame()
    private var resumed = false
    private var destroyed = false
    private var failed = false

    fun attach(sv: SurfaceView) = attachInternal(surfaceView = sv, textureView = null)
    fun attachTextureView(tv: TextureView) = attachInternal(surfaceView = null, textureView = tv)

    private fun attachInternal(surfaceView: SurfaceView?, textureView: TextureView?) {
        if (destroyed || failed) return
        val eng: Engine
        val sc: Scene
        try {
            logI("init", "Filament v2 init (device=${Build.MODEL}, sdk=${Build.VERSION.SDK_INT})")
            Filament.init()
            Gltfio.init()
            Utils.init()

            eng = Engine.create()
            val ren = eng.createRenderer()
            sc = eng.createScene()
            val vw = eng.createView()
            val camEnt = EntityManager.get().create()
            val cam = eng.createCamera(camEnt)
            engine = eng; renderer = ren; scene = sc; view = vw; camera = cam; cameraEntity = camEnt
            vw.scene = sc; vw.camera = cam; vw.isPostProcessingEnabled = false

            // Warm cream studio skybox (#FBF0E1) matching approved reference
            skybox = Skybox.Builder().color(0.984f, 0.941f, 0.882f, 1.0f).build(eng).also { sc.skybox = it }
            val irrad = floatArrayOf(
                0.96f, 0.91f, 0.86f,
                0.15f, 0.15f, 0.16f,
                0.08f, 0.08f, 0.08f,
                0.05f, 0.05f, 0.06f
            )
            indirectLight = IndirectLight.Builder().irradiance(2, irrad).intensity(26_000f).build(eng)
                .also { sc.indirectLight = it }
            addStudioLights(eng, sc)
        } catch (err: Throwable) {
            fail("Filament init failed: ${err.javaClass.simpleName}: ${err.message}", err)
            return
        }

        try {
            loadGlb(eng, sc)
            emitDiag()
        } catch (err: Throwable) {
            fail("GLB load failed ($assetPath): ${err.javaClass.simpleName}: ${err.message}", err)
            return
        }

        try {
            val helper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
            helper.isOpaque = true
            helper.renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    if (destroyed || failed) return
                    runCatching {
                        val e = engine ?: return
                        if (!surface.isValid) throw IllegalStateException("Invalid Surface")
                        swapChain?.let { e.destroySwapChain(it) }
                        swapChain = e.createSwapChain(surface)
                        surfaceReady = swapChain != null
                        logI("surface", "ready=$surfaceReady")
                        emitDiag()
                    }.onFailure { fail("SwapChain error: ${it.message}", it) }
                }

                override fun onDetachedFromSurface() {
                    surfaceReady = false; surfW = 0; surfH = 0
                    runCatching {
                        engine?.let { e -> swapChain?.let { e.destroySwapChain(it); e.flushAndWait() } }
                        swapChain = null
                    }
                    emitDiag()
                }

                override fun onResized(width: Int, height: Int) {
                    if (destroyed || failed || width <= 0 || height <= 0) return
                    surfW = width; surfH = height
                    view?.viewport = Viewport(0, 0, width, height)
                    val asp = width.toDouble() / height.toDouble()
                    camera?.setProjection(36.0, asp, 0.05, 18.0, Camera.Fov.VERTICAL)
                    camera?.lookAt(camEye[0], camEye[1], camEye[2], camTarget[0], camTarget[1], camTarget[2], 0.0, 1.0, 0.0)
                    emitDiag()
                    choreographer?.postFrameCallback(this@CoachV2FilamentHost)
                }
            }
            if (textureView != null) {
                helper.attachTo(textureView)
            } else if (surfaceView != null) {
                helper.attachTo(surfaceView)
            }
            uiHelper = helper
            choreographer = Choreographer.getInstance()
            if (resumed) choreographer?.postFrameCallback(this)
        } catch (err: Throwable) {
            fail("View attach failed: ${err.message}", err)
        }
    }

    private fun addStudioLights(eng: Engine, sc: Scene) {
        val em = EntityManager.get()
        fun dir(intensity: Float, cct: Float, dx: Float, dy: Float, dz: Float): Int {
            val e = em.create()
            val rgb = Colors.cct(cct, FloatArray(3))
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(rgb[0], rgb[1], rgb[2]).intensity(intensity)
                .direction(dx, dy, dz).castShadows(false).build(eng, e)
            sc.addEntity(e)
            return e
        }
        keyLight = dir(90_000f, 5600f, -0.32f, -0.42f, -0.85f)
        fillLight = dir(42_000f, 7200f, 0.56f, -0.18f, -0.68f)
        rimLight = dir(36_000f, 6500f, 0.14f, -0.40f, 0.90f)
    }

    private fun loadGlb(eng: Engine, sc: Scene) {
        val bytes = context.assets.open(assetPath).use { it.readBytes() }
        assetBytes = bytes.size
        val hdr = ByteBuffer.wrap(bytes, 0, 12).order(ByteOrder.LITTLE_ENDIAN)
        if (bytes.size < 28 || hdr.getInt(0) != 0x46546C67 || hdr.getInt(4) != 2 || hdr.getInt(8) != bytes.size) {
            throw IllegalStateException("Invalid GLB v2 header for $assetPath")
        }
        val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply { put(bytes); flip() }
        val prov = UbershaderProvider(eng)
        val ld = AssetLoader(eng, prov, EntityManager.get())
        val a = ld.createAsset(buf) ?: throw IllegalStateException("AssetLoader returned null")
        val rl = ResourceLoader(eng)
        rl.loadResources(a)
        a.releaseSourceData()
        sc.addEntities(a.entities)
        provider = prov; loader = ld; resLoader = rl; asset = a; assetLoaded = true

        val rm = eng.renderableManager
        morphEntities.clear()
        a.entities.forEach { ent ->
            val inst = rm.getInstance(ent)
            if (inst != 0) {
                val mc = rm.getMorphTargetCount(inst)
                if (mc > 0) morphEntities.add(ent to mc)
            }
        }
        boneCount = a.entities.size
        val bbox = a.boundingBox
        val c = bbox.center
        val h = bbox.halfExtent
        val minY = c[1] - h[1]
        val height = (h[1] * 2f).coerceAtLeast(0.4f)
        // Heroic portrait framing showing head, swept hair, chest badge AND welcoming right hand!
        val focusY = minY + height * 0.56f
        val dist = ((height * 0.54f) / tan(Math.toRadians(18.0))).coerceIn(1.15, 2.8)
        camTarget = doubleArrayOf(c[0].toDouble(), focusY.toDouble(), 0.04)
        camEye = doubleArrayOf(c[0].toDouble(), focusY.toDouble() + 0.04, dist)

        val anim = a.instance.animator
        clipIndex.clear()
        for (i in 0 until anim.animationCount) clipIndex[anim.getAnimationName(i)] = i

        val tm = eng.transformManager
        headEntity = a.getFirstEntityByName("Head")
        jawEntity = a.getFirstEntityByName("Jaw")
        eyeLEntity = a.getFirstEntityByName("EyeLeft")
        eyeREntity = a.getFirstEntityByName("EyeRight")
        if (headEntity != 0) tm.getTransform(tm.getInstance(headEntity), headBase)
        if (jawEntity != 0) tm.getTransform(tm.getInstance(jawEntity), jawBase)
        if (eyeLEntity != 0) tm.getTransform(tm.getInstance(eyeLEntity), eyeLBase)
        if (eyeREntity != 0) tm.getTransform(tm.getInstance(eyeREntity), eyeRBase)
        logI("glb", "Loaded bytes=$assetBytes morphMeshes=${morphEntities.size} clips=${clipIndex.keys}")
    }

    fun updateFrame(frame: CoachV2Frame) { currentFrame = frame }
    fun resume() { resumed = true; if (!destroyed && !failed) { lastFrameNs = 0L; choreographer?.postFrameCallback(this) } }
    fun pause() { resumed = false; choreographer?.removeFrameCallback(this) }

    override fun doFrame(frameTimeNanos: Long) {
        if (destroyed || failed || !resumed) return
        choreographer?.postFrameCallback(this)
        if (lastFrameNs != 0L && (frameTimeNanos - lastFrameNs) < CoachV2Spec.TARGET_FRAME_INTERVAL_MS * 1_000_000L) return
        if (animStartNs == 0L) animStartNs = frameTimeNanos
        if (fpsStartNs == 0L) fpsStartNs = frameTimeNanos
        lastFrameNs = frameTimeNanos

        val eng = engine ?: return
        val ren = renderer ?: return
        val vw = view ?: return
        val sc = swapChain ?: return
        val helper = uiHelper ?: return
        val a = asset ?: return
        if (!helper.isReadyToRender || surfW <= 0 || surfH <= 0) return

        try {
            val tSec = ((frameTimeNanos - animStartNs) / 1_000_000_000.0).toFloat()
            val f = currentFrame
            val animator = a.instance.animator
            val ci = clipIndex[f.pose.clipName] ?: clipIndex[CoachV2Pose.CLIP_IDLE_LISTEN]
            if (ci != null) {
                animator.applyAnimation(ci, tSec % animator.getAnimationDuration(ci).coerceAtLeast(0.01f))
            }

            val tm = eng.transformManager
            applyRot(tm, headEntity, headBase, ci != null, f.pose.pitchDeg, f.pose.yawDeg, f.pose.rollDeg)
            applyRot(tm, jawEntity, jawBase, ci != null, f.blendshapes.jawOpen * 7.5f, 0f, 0f)
            applyRot(tm, eyeLEntity, eyeLBase, false, -f.pose.gazeY * 14f, f.pose.gazeX * 16f, 0f)
            applyRot(tm, eyeREntity, eyeRBase, false, -f.pose.gazeY * 14f, f.pose.gazeX * 16f, 0f)
            if (ci != null) animator.updateBoneMatrices()

            if (morphEntities.isNotEmpty()) {
                f.blendshapes.toFloatArray(fullWeights)
                val rm = eng.renderableManager
                for ((ent, count) in morphEntities) {
                    val inst = rm.getInstance(ent)
                    if (inst != 0) {
                        val safeSlice = if (count == fullWeights.size) fullWeights else fullWeights.copyOf(count)
                        rm.setMorphWeights(inst, safeSlice, 0)
                    }
                }
            }

            if (ren.beginFrame(sc, frameTimeNanos)) {
                ren.render(vw)
                ren.endFrame()
                framesRendered++
                fpsFrames++
                val win = frameTimeNanos - fpsStartNs
                if (framesRendered == 1L || win >= 1_000_000_000L) {
                    if (win > 0L && framesRendered > 1L) {
                        measuredFps = (fpsFrames * 1_000_000_000f) / win.toFloat()
                        fpsStartNs = frameTimeNanos
                        fpsFrames = 0
                    }
                    emitDiag()
                }
            }
        } catch (err: Throwable) {
            fail("Frame render failed: ${err.message}", err)
        }
    }

    private fun applyRot(tm: TransformManager, ent: Int, base: FloatArray, fromAnim: Boolean, pitch: Float, yaw: Float, roll: Float) {
        if (ent == 0) return
        val inst = tm.getInstance(ent)
        if (inst == 0) return
        val src = if (fromAnim) { tm.getTransform(inst, animScratch); animScratch } else base
        Matrix.setIdentityM(rotScratch, 0)
        Matrix.rotateM(rotScratch, 0, yaw, 0f, 1f, 0f)
        Matrix.rotateM(rotScratch, 0, pitch, 1f, 0f, 0f)
        Matrix.rotateM(rotScratch, 0, roll, 0f, 0f, 1f)
        Matrix.multiplyMM(mulScratch, 0, src, 0, rotScratch, 0)
        tm.setTransform(inst, mulScratch)
    }

    private fun fail(msg: String, err: Throwable) {
        if (failed) return
        failed = true
        errorMsg = msg
        choreographer?.removeFrameCallback(this)
        runCatching { Log.e(CoachV2Spec.LOG_TAG, msg, err) }
        emitDiag()
        onErr(msg)
    }

    private fun logI(stage: String, msg: String) {
        runCatching { Log.i(CoachV2Spec.LOG_TAG, "[$stage] $msg") }
    }

    private fun emitDiag() {
        onDiag(
            CoachV2Diagnostics(
                assetLoaded = assetLoaded,
                assetBytes = assetBytes,
                embeddedTextureCount = 4,
                morphEntityCount = morphEntities.size,
                boneCount = boneCount,
                clips = clipIndex.keys.sorted(),
                surfaceReady = surfaceReady,
                surfaceSize = "${surfW}x${surfH}",
                framesRendered = framesRendered,
                fps = measuredFps,
                error = errorMsg
            )
        )
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true; resumed = false
        choreographer?.removeFrameCallback(this); choreographer = null
        runCatching { uiHelper?.detach() }; uiHelper = null
        engine?.let { eng ->
            runCatching {
                asset?.let { scene?.removeEntities(it.entities); loader?.destroyAsset(it) }
                resLoader?.destroy(); loader?.destroy(); provider?.destroy()
                for (l in intArrayOf(keyLight, fillLight, rimLight)) if (l != 0) { scene?.remove(l); eng.destroyEntity(l); EntityManager.get().destroy(l) }
                indirectLight?.let { eng.destroyIndirectLight(it) }
                skybox?.let { eng.destroySkybox(it) }
                swapChain?.let { eng.destroySwapChain(it) }
                renderer?.let { eng.destroyRenderer(it) }
                view?.let { eng.destroyView(it) }
                scene?.let { eng.destroyScene(it) }
                if (cameraEntity != 0) { eng.destroyCameraComponent(cameraEntity); EntityManager.get().destroy(cameraEntity) }
                eng.destroy()
            }
        }
        engine = null; renderer = null; scene = null; view = null; camera = null
        swapChain = null; morphEntities.clear()
    }
}
