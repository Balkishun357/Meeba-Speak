package com.example.avatarprototype

import android.content.Context
import android.opengl.Matrix
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceView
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
 * Completely independent native Google Filament 3D renderer for the Meeba Speak
 * AI Coach Avatar Prototype.
 *
 * Key architectural differences from the legacy `CoachAvatar3DView`:
 * - Uses a dedicated `SurfaceView` intended for a fixed, non-scrolling top hero container
 *   (avoiding `LazyColumn` + `TextureView` compositing hazards).
 * - Loads the fresh `avatar_prototype/meeba_coach_proto.glb` asset exclusively.
 * - Warm sunlit cream backdrop (`#FFF7EC`) matching Meeba Speak's visual identity.
 * - 3-point soft studio lighting (warm key, cool gentle fill, soft rim separation).
 * - Supports explicit `staticOnly` mode for Phase 2 static rendering proof.
 * - Never swallows exceptions; every init, load, surface, and frame error is logged under
 *   tag `MeebaAvatarPrototype` and pushed straight into [onDiagnosticUpdate].
 */
@Composable
fun ProtoCoachAvatarSurface(
    frame: ProtoFrame,
    staticOnly: Boolean,
    audioObserverConnected: Boolean,
    modifier: Modifier = Modifier,
    assetPath: String = ProtoAvatarAssetSpec.ASSET_PATH,
    onDiagnosticUpdate: (ProtoDiagnosticSnapshot) -> Unit = {},
    onError: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestFrame by rememberUpdatedState(frame)
    val latestDiag by rememberUpdatedState(onDiagnosticUpdate)
    val latestError by rememberUpdatedState(onError)

    val host = remember(context, assetPath) {
        ProtoFilamentHost(
            context = context.applicationContext,
            assetPath = assetPath,
            onDiagnostic = { snap -> latestDiag(snap) },
            onError = { msg -> latestError(msg) }
        )
    }

    LaunchedEffect(staticOnly) {
        host.setStaticOnly(staticOnly)
    }

    LaunchedEffect(frame, audioObserverConnected) {
        host.updateFrame(frame, audioObserverConnected)
    }

    DisposableEffect(lifecycleOwner, host) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> host.resume()
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> host.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        host.setStaticOnly(staticOnly)
        host.updateFrame(latestFrame, audioObserverConnected)
        host.resume()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            host.destroy()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            SurfaceView(ctx).apply {
                setZOrderMediaOverlay(false)
            }.also { sv ->
                host.attachSurfaceView(sv)
            }
        },
        update = {
            host.setStaticOnly(staticOnly)
            host.updateFrame(latestFrame, audioObserverConnected)
        }
    )
}

private class ProtoFilamentHost(
    private val context: Context,
    private val assetPath: String,
    private val onDiagnostic: (ProtoDiagnosticSnapshot) -> Unit,
    private val onError: (String) -> Unit
) : Choreographer.FrameCallback {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var watchdogPosted = false
    private val watchdogRunnable = Runnable {
        if (destroyed || failed || framesRendered > 0L) return@Runnable
        val msg = "Surface attached but 0 frames rendered after 2.5s " +
            "(ready=${uiHelper?.isReadyToRender == true}, swapChain=${swapChain != null}, " +
            "surf=${surfaceWidth}x${surfaceHeight})"
        ProtoAvatarLogger.error("watchdog", msg)
        renderError = msg
        emitSnapshot()
        onError(msg)
    }

    private var engine: Engine? = null
    private var renderer: Renderer? = null
    private var scene: Scene? = null
    private var view: View? = null
    private var camera: Camera? = null
    private var cameraEntity: Int = 0
    private var keyLightEntity: Int = 0
    private var fillLightEntity: Int = 0
    private var rimLightEntity: Int = 0
    private var indirectLight: IndirectLight? = null
    private var skybox: Skybox? = null
    private var swapChain: SwapChain? = null
    private var uiHelper: UiHelper? = null
    private var materialProvider: UbershaderProvider? = null
    private var assetLoader: AssetLoader? = null
    private var resourceLoader: ResourceLoader? = null
    private var asset: FilamentAsset? = null

    private val morphEntities = mutableListOf<Int>()
    private val clipIndexByName = mutableMapOf<String, Int>()
    private var headEntity = 0
    private var jawEntity = 0
    private var eyeLeftEntity = 0
    private var eyeRightEntity = 0
    private val headBaseLocal = FloatArray(16)
    private val jawBaseLocal = FloatArray(16)
    private val eyeLeftBaseLocal = FloatArray(16)
    private val eyeRightBaseLocal = FloatArray(16)
    private val animScratch = FloatArray(16)
    private val rotScratch = FloatArray(16)
    private val mulScratch = FloatArray(16)
    private val morphWeights = FloatArray(ProtoBlendshapes.MORPH_TARGET_COUNT)

    private var modelCenter = floatArrayOf(0f, 0.43f, 0f)
    private var modelHalfExtent = floatArrayOf(0.30f, 0.41f, 0.14f)
    private var cameraEye = doubleArrayOf(0.0, 0.56, 1.25)
    private var cameraTarget = doubleArrayOf(0.0, 0.50, 0.0)
    private var modelBoundsStr = "n/a"
    private var cameraStr = "n/a"

    private var assetLoaded = false
    private var assetBytes = 0
    private var entityCount = 0
    private var renderableCount = 0
    private var rendererInitialized = false
    private var surfaceReady = false
    private var surfaceWidth = 0
    private var surfaceHeight = 0
    private var framesRendered = 0L
    private var fpsWindowStartNanos = 0L
    private var fpsWindowFrames = 0
    private var measuredFps = 0f
    private var renderError: String? = null

    private var choreographer: Choreographer? = null
    private var lastFrameNanos = 0L
    private var animStartNanos = 0L
    private var currentFrame = ProtoFrame()
    private var audioObserverConnected = false
    private var staticOnly = true
    private var resumed = false
    private var destroyed = false
    private var failed = false

    fun attachSurfaceView(surfaceView: SurfaceView) {
        if (destroyed || failed) return

        // Step 1: Explicit Filament / Gltfio / Utils native init
        val eng: Engine
        val sc: Scene
        val vw: View
        val cam: Camera
        val ren: Renderer
        try {
            ProtoAvatarLogger.info(
                "init",
                "Starting fresh Filament init (model=${Build.MODEL}, sdk=${Build.VERSION.SDK_INT}, " +
                    "abi=${Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"})"
            )
            Filament.init()
            Gltfio.init()
            Utils.init()

            eng = Engine.create()
            ren = eng.createRenderer()
            sc = eng.createScene()
            vw = eng.createView()
            val camEnt = EntityManager.get().create()
            cam = eng.createCamera(camEnt)

            engine = eng
            renderer = ren
            scene = sc
            view = vw
            camera = cam
            cameraEntity = camEnt

            vw.scene = sc
            vw.camera = cam
            vw.isPostProcessingEnabled = false

            // Warm cream studio background (#FFF7EC)
            val sb = Skybox.Builder().color(1.0f, 0.968f, 0.925f, 1.0f).build(eng)
            skybox = sb
            sc.skybox = sb

            // Warm, soft 2-band spherical harmonic ambient fill (12 floats = 4 RGB vectors)
            val irrad = floatArrayOf(
                0.92f, 0.89f, 0.85f,
                0.14f, 0.14f, 0.15f,
                0.09f, 0.08f, 0.08f,
                0.05f, 0.05f, 0.06f
            )
            val il = IndirectLight.Builder()
                .irradiance(2, irrad)
                .intensity(24_000f)
                .build(eng)
            indirectLight = il
            sc.indirectLight = il

            setupStudioLights(eng, sc)
            rendererInitialized = true
            ProtoAvatarLogger.info("init", "Filament Engine/Scene/View/Camera/3-point lights OK")
            emitSnapshot()
        } catch (err: Throwable) {
            fail("init", "Filament init failed: ${err.javaClass.simpleName}: ${err.message ?: "unknown"}", err)
            return
        }

        // Step 2: Load & validate fresh GLB asset
        try {
            loadPrototypeGlb(eng, sc)
            emitSnapshot()
        } catch (err: Throwable) {
            fail(
                "glb",
                "Failed loading $assetPath (${assetBytes}B): ${err.javaClass.simpleName}: ${err.message ?: "unknown"}",
                err
            )
            return
        }

        // Step 3: Attach SurfaceView through Filament UiHelper
        try {
            val helper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
            helper.isOpaque = true
            helper.renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    if (destroyed || failed) return
                    try {
                        val e = engine ?: return
                        if (!surface.isValid) {
                            fail("surface", "SurfaceView provided invalid Surface", IllegalStateException("invalid Surface"))
                            return
                        }
                        swapChain?.let { e.destroySwapChain(it) }
                        swapChain = e.createSwapChain(surface)
                        surfaceReady = swapChain != null
                        ProtoAvatarLogger.info(
                            "surface",
                            "onNativeWindowChanged swapChainReady=$surfaceReady valid=${surface.isValid}"
                        )
                        emitSnapshot()
                        scheduleWatchdog()
                    } catch (err: Throwable) {
                        fail("surface", "createSwapChain failed: ${err.javaClass.simpleName}: ${err.message}", err)
                    }
                }

                override fun onDetachedFromSurface() {
                    cancelWatchdog()
                    surfaceReady = false
                    surfaceWidth = 0
                    surfaceHeight = 0
                    try {
                        val e = engine ?: return
                        swapChain?.let {
                            e.destroySwapChain(it)
                            e.flushAndWait()
                        }
                        swapChain = null
                        ProtoAvatarLogger.info("surface", "onDetachedFromSurface completed")
                    } catch (err: Throwable) {
                        ProtoAvatarLogger.error("surface", "Detach teardown error: ${err.message}", err)
                    }
                    emitSnapshot()
                }

                override fun onResized(width: Int, height: Int) {
                    if (destroyed || failed) return
                    try {
                        surfaceWidth = width
                        surfaceHeight = height
                        if (width <= 0 || height <= 0) {
                            surfaceReady = false
                            ProtoAvatarLogger.warn("surface", "Ignored invalid surface size ${width}x${height}")
                            emitSnapshot()
                            return
                        }
                        surfaceReady = swapChain != null
                        configureCamera(width, height)
                        ProtoAvatarLogger.info(
                            "surface",
                            "onResized ${width}x${height} cam=$cameraStr bounds=$modelBoundsStr"
                        )
                        emitSnapshot()
                        scheduleWatchdog()
                        choreographer?.postFrameCallback(this@ProtoFilamentHost)
                    } catch (err: Throwable) {
                        fail("surface", "onResized(${width}x${height}) failed: ${err.message}", err)
                    }
                }
            }
            helper.attachTo(surfaceView)
            uiHelper = helper
            choreographer = Choreographer.getInstance()
            if (resumed) {
                choreographer?.postFrameCallback(this)
            }
        } catch (err: Throwable) {
            fail("surface", "UiHelper SurfaceView attach failed: ${err.javaClass.simpleName}: ${err.message}", err)
        }
    }

    private fun setupStudioLights(eng: Engine, sc: Scene) {
        val em = EntityManager.get()
        // Warm key light (front-left slightly elevated)
        val keyEnt = em.create()
        val keyRgb = Colors.cct(5600f, FloatArray(3))
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(keyRgb[0], keyRgb[1], keyRgb[2])
            .intensity(88_000f)
            .direction(-0.32f, -0.45f, -0.84f)
            .castShadows(false)
            .build(eng, keyEnt)
        sc.addEntity(keyEnt)
        keyLightEntity = keyEnt

        // Cool gentle fill light (front-right)
        val fillEnt = em.create()
        val fillRgb = Colors.cct(7400f, FloatArray(3))
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(fillRgb[0], fillRgb[1], fillRgb[2])
            .intensity(40_000f)
            .direction(0.58f, -0.20f, -0.68f)
            .castShadows(false)
            .build(eng, fillEnt)
        sc.addEntity(fillEnt)
        fillLightEntity = fillEnt

        // Soft rim light from behind-above for crisp head/shoulder separation against cream backdrop
        val rimEnt = em.create()
        val rimRgb = Colors.cct(6500f, FloatArray(3))
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(rimRgb[0], rimRgb[1], rimRgb[2])
            .intensity(32_000f)
            .direction(0.15f, -0.42f, 0.90f)
            .castShadows(false)
            .build(eng, rimEnt)
        sc.addEntity(rimEnt)
        rimLightEntity = rimEnt
    }

    private fun loadPrototypeGlb(eng: Engine, sc: Scene) {
        val bytes = context.assets.open(assetPath).use { it.readBytes() }
        assetBytes = bytes.size
        if (bytes.size < 28) {
            throw IllegalStateException("Asset $assetPath too small (${bytes.size} bytes)")
        }
        val hdr = ByteBuffer.wrap(bytes, 0, 12).order(ByteOrder.LITTLE_ENDIAN)
        val magic = hdr.getInt(0)
        val version = hdr.getInt(4)
        val declaredLen = hdr.getInt(8)
        if (magic != 0x46546C67 || version != 2 || declaredLen != bytes.size) {
            throw IllegalStateException(
                "Invalid GLB v2 header (magic=0x${magic.toString(16)}, ver=$version, declared=$declaredLen, actual=${bytes.size})"
            )
        }
        val directBuf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        directBuf.put(bytes).flip()

        val provider = UbershaderProvider(eng)
        val loader = AssetLoader(eng, provider, EntityManager.get())
        val loaded = loader.createAsset(directBuf)
            ?: throw IllegalStateException("AssetLoader.createAsset returned null for $assetPath")
        val resLoader = ResourceLoader(eng)
        resLoader.loadResources(loaded)
        loaded.releaseSourceData()
        sc.addEntities(loaded.entities)

        materialProvider = provider
        assetLoader = loader
        resourceLoader = resLoader
        asset = loaded
        assetLoaded = true
        entityCount = loaded.entities.size

        val rm = eng.renderableManager
        renderableCount = 0
        morphEntities.clear()
        val observedMorphCounts = mutableListOf<Int>()
        loaded.entities.forEach { ent ->
            val inst = rm.getInstance(ent)
            if (inst != 0) {
                renderableCount++
                val mc = rm.getMorphTargetCount(inst)
                if (mc > 0) observedMorphCounts.add(mc)
                if (mc == ProtoBlendshapes.MORPH_TARGET_COUNT) {
                    morphEntities.add(ent)
                }
            }
        }
        if (renderableCount == 0) {
            throw IllegalStateException("GLB loaded with 0 renderables")
        }

        // Compute tight portrait bounding box framing head, face, shoulders & upper torso
        val bbox = loaded.boundingBox
        modelCenter = bbox.center.copyOf()
        modelHalfExtent = bbox.halfExtent.copyOf()
        val finite = modelCenter.all { it.isFinite() } && modelHalfExtent.all { it.isFinite() }
        modelBoundsStr = if (finite) {
            "c=(%.2f,%.2f,%.2f) h=(%.2f,%.2f,%.2f)".format(
                modelCenter[0], modelCenter[1], modelCenter[2],
                modelHalfExtent[0], modelHalfExtent[1], modelHalfExtent[2]
            )
        } else {
            "non-finite"
        }
        if (finite) {
            val minY = modelCenter[1] - modelHalfExtent[1]
            val maxY = modelCenter[1] + modelHalfExtent[1]
            val height = (maxY - minY).coerceAtLeast(0.4f)
            // Focus slightly above chest center so head + face + teal shoulders sit heroically
            val focusY = minY + height * 0.57f
            val visibleHalfH = (height * 0.52f).coerceAtLeast(0.32f)
            val fovRad = Math.toRadians(36.0)
            val dist = (visibleHalfH / tan(fovRad * 0.5)).coerceIn(0.95, 3.0)
            cameraTarget = doubleArrayOf(modelCenter[0].toDouble(), focusY.toDouble(), modelCenter[2].toDouble())
            cameraEye = doubleArrayOf(modelCenter[0].toDouble(), focusY.toDouble() + 0.03, modelCenter[2].toDouble() + dist)
        }

        val animator = loaded.instance.animator
        clipIndexByName.clear()
        for (i in 0 until animator.animationCount) {
            clipIndexByName[animator.getAnimationName(i)] = i
        }

        val tm = eng.transformManager
        headEntity = loaded.getFirstEntityByName("Head")
        jawEntity = loaded.getFirstEntityByName("Jaw")
        eyeLeftEntity = loaded.getFirstEntityByName("EyeLeft")
        eyeRightEntity = loaded.getFirstEntityByName("EyeRight")
        if (headEntity != 0) tm.getTransform(tm.getInstance(headEntity), headBaseLocal)
        if (jawEntity != 0) tm.getTransform(tm.getInstance(jawEntity), jawBaseLocal)
        if (eyeLeftEntity != 0) tm.getTransform(tm.getInstance(eyeLeftEntity), eyeLeftBaseLocal)
        if (eyeRightEntity != 0) tm.getTransform(tm.getInstance(eyeRightEntity), eyeRightBaseLocal)

        ProtoAvatarLogger.info(
            "glb",
            "Loaded $assetPath (${assetBytes}B) entities=$entityCount renderables=$renderableCount " +
                "morphEntities=${morphEntities.size} observedMorphs=$observedMorphCounts " +
                "clips=${clipIndexByName.keys} bounds=$modelBoundsStr " +
                "bones(head=${headEntity != 0}, jaw=${jawEntity != 0}, eyes=${eyeLeftEntity != 0 && eyeRightEntity != 0})"
        )
    }

    private fun configureCamera(width: Int, height: Int) {
        val vw = view ?: return
        val cam = camera ?: return
        vw.viewport = Viewport(0, 0, width, height)
        val aspect = width.toDouble() / height.toDouble()
        cam.setProjection(36.0, aspect, 0.05, 18.0, Camera.Fov.VERTICAL)
        cam.lookAt(
            cameraEye[0], cameraEye[1], cameraEye[2],
            cameraTarget[0], cameraTarget[1], cameraTarget[2],
            0.0, 1.0, 0.0
        )
        cameraStr = "eye=(%.2f,%.2f,%.2f)->(%.2f,%.2f,%.2f) asp=%.2f".format(
            cameraEye[0], cameraEye[1], cameraEye[2],
            cameraTarget[0], cameraTarget[1], cameraTarget[2],
            aspect
        )
    }

    fun setStaticOnly(onlyStatic: Boolean) {
        if (staticOnly != onlyStatic) {
            staticOnly = onlyStatic
            ProtoAvatarLogger.info("mode", "staticOnly=$staticOnly")
            emitSnapshot()
        }
    }

    fun updateFrame(frame: ProtoFrame, observerConnected: Boolean) {
        currentFrame = frame
        audioObserverConnected = observerConnected
    }

    fun resume() {
        resumed = true
        if (!destroyed && !failed) {
            lastFrameNanos = 0L
            choreographer?.postFrameCallback(this)
        }
    }

    fun pause() {
        resumed = false
        choreographer?.removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (destroyed || failed || !resumed) return
        choreographer?.postFrameCallback(this)

        val minIntervalNanos = ProtoAvatarAssetSpec.TARGET_FRAME_INTERVAL_MS * 1_000_000L
        if (lastFrameNanos != 0L && (frameTimeNanos - lastFrameNanos) < minIntervalNanos) {
            return
        }
        if (animStartNanos == 0L) animStartNanos = frameTimeNanos
        if (fpsWindowStartNanos == 0L) fpsWindowStartNanos = frameTimeNanos
        lastFrameNanos = frameTimeNanos

        val eng = engine ?: return
        val ren = renderer ?: return
        val vw = view ?: return
        val sc = swapChain ?: return
        val helper = uiHelper ?: return
        val a = asset ?: return
        if (!helper.isReadyToRender || surfaceWidth <= 0 || surfaceHeight <= 0) return

        try {
            val tm = eng.transformManager
            if (!staticOnly) {
                val tSec = ((frameTimeNanos - animStartNanos) / 1_000_000_000.0).toFloat()
                val f = currentFrame

                val animator = a.instance.animator
                val clipIdx = clipIndexByName[f.pose.clipName] ?: clipIndexByName[ProtoPose.CLIP_IDLE_LISTEN]
                if (clipIdx != null) {
                    val dur = animator.getAnimationDuration(clipIdx).coerceAtLeast(0.01f)
                    animator.applyAnimation(clipIdx, tSec % dur)
                }

                // Procedural head, jaw companion, and eye gaze overlays on top of skeletal clip
                applyRotOverlay(
                    tm, headEntity, headBaseLocal, clipIdx != null,
                    f.pose.pitchDeg, f.pose.yawDeg, f.pose.rollDeg
                )
                applyRotOverlay(
                    tm, jawEntity, jawBaseLocal, clipIdx != null,
                    f.blendshapes.jawOpen * 8.5f, 0f, 0f
                )
                val eyePitch = -f.pose.gazeY * 14f
                val eyeYaw = f.pose.gazeX * 18f
                applyRotOverlay(tm, eyeLeftEntity, eyeLeftBaseLocal, false, eyePitch, eyeYaw, 0f)
                applyRotOverlay(tm, eyeRightEntity, eyeRightBaseLocal, false, eyePitch, eyeYaw, 0f)

                if (clipIdx != null) {
                    animator.updateBoneMatrices()
                }

                if (morphEntities.isNotEmpty()) {
                    f.blendshapes.toFloatArray(morphWeights)
                    val rm = eng.renderableManager
                    for (i in morphEntities.indices) {
                        val inst = rm.getInstance(morphEntities[i])
                        if (inst != 0) rm.setMorphWeights(inst, morphWeights, 0)
                    }
                }
            } else if (framesRendered == 0L && morphEntities.isNotEmpty()) {
                // Static proof: gentle warm neutral smile, zero lip-sync
                ProtoBlendshapes(mouthSmile = 0.18f).toFloatArray(morphWeights)
                val rm = eng.renderableManager
                for (i in morphEntities.indices) {
                    val inst = rm.getInstance(morphEntities[i])
                    if (inst != 0) rm.setMorphWeights(inst, morphWeights, 0)
                }
            }

            if (ren.beginFrame(sc, frameTimeNanos)) {
                ren.render(vw)
                ren.endFrame()
                framesRendered++
                fpsWindowFrames++
                val windowNs = frameTimeNanos - fpsWindowStartNanos
                if (framesRendered == 1L) {
                    cancelWatchdog()
                    ProtoAvatarLogger.info(
                        "render",
                        "First frame rendered! staticOnly=$staticOnly surf=${surfaceWidth}x${surfaceHeight} " +
                            "cam=$cameraStr bounds=$modelBoundsStr"
                    )
                    emitSnapshot()
                } else if (windowNs >= 1_000_000_000L) {
                    measuredFps = (fpsWindowFrames * 1_000_000_000f) / windowNs.toFloat()
                    fpsWindowStartNanos = frameTimeNanos
                    fpsWindowFrames = 0
                    emitSnapshot()
                }
            }
        } catch (err: Throwable) {
            fail("render", "Frame render error: ${err.javaClass.simpleName}: ${err.message}", err)
        }
    }

    private fun applyRotOverlay(
        tm: TransformManager,
        entity: Int,
        baseLocal: FloatArray,
        fromAnimated: Boolean,
        pitchDeg: Float,
        yawDeg: Float,
        rollDeg: Float
    ) {
        if (entity == 0) return
        val inst = tm.getInstance(entity)
        if (inst == 0) return
        val src = if (fromAnimated) {
            tm.getTransform(inst, animScratch)
            animScratch
        } else {
            baseLocal
        }
        Matrix.setIdentityM(rotScratch, 0)
        Matrix.rotateM(rotScratch, 0, yawDeg, 0f, 1f, 0f)
        Matrix.rotateM(rotScratch, 0, pitchDeg, 1f, 0f, 0f)
        Matrix.rotateM(rotScratch, 0, rollDeg, 0f, 0f, 1f)
        Matrix.multiplyMM(mulScratch, 0, src, 0, rotScratch, 0)
        tm.setTransform(inst, mulScratch)
    }

    private fun scheduleWatchdog() {
        if (watchdogPosted || framesRendered > 0L || destroyed || failed) return
        watchdogPosted = true
        mainHandler.postDelayed(watchdogRunnable, 2_500L)
    }

    private fun cancelWatchdog() {
        if (!watchdogPosted) return
        watchdogPosted = false
        mainHandler.removeCallbacks(watchdogRunnable)
    }

    private fun fail(stage: String, message: String, cause: Throwable) {
        if (failed) return
        failed = true
        cancelWatchdog()
        renderError = message
        choreographer?.removeFrameCallback(this)
        ProtoAvatarLogger.error(stage, message, cause)
        emitSnapshot()
        onError(message)
    }

    private fun emitSnapshot() {
        onDiagnostic(
            ProtoDiagnosticSnapshot(
                assetLoaded = assetLoaded,
                assetPath = assetPath,
                assetBytes = assetBytes,
                entityCount = entityCount,
                renderableCount = renderableCount,
                morphEntityCount = morphEntities.size,
                clipsLoaded = clipIndexByName.keys.sorted(),
                rendererInitialized = rendererInitialized,
                surfaceReady = surfaceReady,
                surfaceWidthPx = surfaceWidth,
                surfaceHeightPx = surfaceHeight,
                staticPoseOnly = staticOnly,
                animationState = currentFrame.state,
                audioObserverConnected = audioObserverConnected,
                liveLipSyncActive = currentFrame.isLiveLipSyncActive,
                framesRendered = framesRendered,
                fps = measuredFps,
                modelBounds = modelBoundsStr,
                cameraInfo = cameraStr,
                playbackHeadFrame = currentFrame.playbackHeadFrame,
                rmsEnergy = currentFrame.rmsEnergy,
                jawOpen = currentFrame.blendshapes.jawOpen,
                renderError = renderError
            )
        )
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        resumed = false
        cancelWatchdog()
        choreographer?.removeFrameCallback(this)
        choreographer = null

        runCatching { uiHelper?.detach() }
        uiHelper = null

        val eng = engine
        if (eng != null) {
            runCatching {
                val sc = scene
                asset?.let { a ->
                    sc?.removeEntities(a.entities)
                    assetLoader?.destroyAsset(a)
                }
                asset = null
                resourceLoader?.destroy()
                resourceLoader = null
                assetLoader?.destroy()
                assetLoader = null
                materialProvider?.destroy()
                materialProvider = null

                for (ent in intArrayOf(keyLightEntity, fillLightEntity, rimLightEntity)) {
                    if (ent != 0) {
                        sc?.remove(ent)
                        eng.destroyEntity(ent)
                        EntityManager.get().destroy(ent)
                    }
                }
                indirectLight?.let { eng.destroyIndirectLight(it) }
                skybox?.let { eng.destroySkybox(it) }
                swapChain?.let { eng.destroySwapChain(it) }
                renderer?.let { eng.destroyRenderer(it) }
                view?.let { eng.destroyView(it) }
                sc?.let { eng.destroyScene(it) }
                if (cameraEntity != 0) {
                    eng.destroyCameraComponent(cameraEntity)
                    EntityManager.get().destroy(cameraEntity)
                }
                eng.destroy()
            }.onFailure { err ->
                ProtoAvatarLogger.warn("destroy", "Non-fatal Filament teardown error", err)
            }
        }
        engine = null
        renderer = null
        scene = null
        view = null
        camera = null
        swapChain = null
        indirectLight = null
        skybox = null
        morphEntities.clear()
        ProtoAvatarLogger.info("destroy", "Prototype Filament host released (frames=$framesRendered)")
    }
}
