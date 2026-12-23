package com.example.avatar

import android.content.Context
import android.opengl.Matrix
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Surface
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
import kotlin.math.abs
import kotlin.math.tan

/**
 * Native on-device Google Filament / glTF 2.0 renderer for the Phase C.1.3 AI Coach PoC.
 *
 * Key fixes in Phase C.1.3:
 * - Explicitly initializes Filament + Gltfio + Utils native libraries (`Filament.init()`,
 *   `Gltfio.init()`, `Utils.init()`). Missing `Gltfio.init()` previously caused
 *   `UnsatisfiedLinkError` when instantiating `UbershaderProvider`.
 * - Reports structured, non-PII runtime diagnostics under tag `MeebaAvatarRuntime` across
 *   init, GLB load, bounding-box camera framing, surface readiness, and first rendered frame.
 * - Supports `staticPoseOnly` mode (Gate 1 isolation) so static 3D rendering can be verified
 *   independently from skeletal clips, head overlays, and morph-target lip-sync.
 * - Never throws away a valid static 3D mesh if morph targets are absent.
 */
@Composable
fun CoachAvatar3DView(
    frame: AvatarAnimationFrame,
    isActive: Boolean,
    staticPoseOnly: Boolean = false,
    roleIdLabel: String = "COACH",
    modifier: Modifier = Modifier,
    assetPath: String = CoachAvatarFeatureGate.AI_COACH_GLB_ASSET_PATH,
    onDiagnosticUpdate: (AvatarDiagnosticSnapshot) -> Unit = {},
    onRendererFailed: (AvatarDiagnosticState, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestFrame by rememberUpdatedState(frame)
    val latestOnDiagnostic by rememberUpdatedState(onDiagnosticUpdate)
    val latestOnFailed by rememberUpdatedState(onRendererFailed)

    val host = remember(context, assetPath, roleIdLabel) {
        CoachFilamentHost(
            context = context.applicationContext,
            assetPath = assetPath,
            roleIdLabel = roleIdLabel,
            onDiagnostic = { snap -> latestOnDiagnostic(snap) },
            onFailure = { state, errMsg -> latestOnFailed(state, errMsg) }
        )
    }

    LaunchedEffect(isActive) {
        host.setActive(isActive)
    }

    LaunchedEffect(staticPoseOnly) {
        host.setStaticPoseOnly(staticPoseOnly)
    }

    LaunchedEffect(frame) {
        host.updateFrame(frame)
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
        host.updateFrame(latestFrame)
        host.setStaticPoseOnly(staticPoseOnly)
        host.resume()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            host.destroy()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = true
            }.also { textureView ->
                host.attachTextureView(textureView)
            }
        },
        update = {
            host.updateFrame(latestFrame)
            host.setStaticPoseOnly(staticPoseOnly)
        }
    )
}

private class CoachFilamentHost(
    private val context: Context,
    private val assetPath: String,
    private val roleIdLabel: String,
    private val onDiagnostic: (AvatarDiagnosticSnapshot) -> Unit,
    private val onFailure: (AvatarDiagnosticState, String) -> Unit
) : Choreographer.FrameCallback {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var watchdogPosted = false
    private val renderWatchdog = Runnable {
        if (isDestroyed || failed || framesRendered > 0L) return@Runnable
        val detail = "No frame rendered after surface ready (resumed=$isResumed active=$isActive " +
            "ready=${uiHelper?.isReadyToRender == true} swapChain=${swapChain != null} " +
            "surf=${surfaceWidth}x${surfaceHeight})"
        emitDiag(AvatarDiagnosticState.RENDER_LOOP_NOT_RUNNING, detail)
    }

    private var engine: Engine? = null
    private var renderer: Renderer? = null
    private var scene: Scene? = null
    private var view: View? = null
    private var camera: Camera? = null
    private var cameraEntity: Int = 0
    private var keyLightEntity: Int = 0
    private var fillLightEntity: Int = 0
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
    private var headEntity: Int = 0
    private var eyeLeftEntity: Int = 0
    private var eyeRightEntity: Int = 0
    private val headBaseLocal = FloatArray(16)
    private val eyeLeftBaseLocal = FloatArray(16)
    private val eyeRightBaseLocal = FloatArray(16)
    private val animatedScratch = FloatArray(16)
    private val rotScratch = FloatArray(16)
    private val mulScratch = FloatArray(16)
    private val morphWeights = FloatArray(AvatarBlendshapeWeights.MORPH_TARGET_COUNT)

    private var modelCenter = floatArrayOf(0f, 0.50f, 0f)
    private var modelHalfExtent = floatArrayOf(0.28f, 0.48f, 0.18f)
    private var cameraTarget = doubleArrayOf(0.0, 0.64, 0.0)
    private var cameraEye = doubleArrayOf(0.0, 0.68, 1.24)
    private var modelBoundsSummary = "n/a"
    private var cameraSummary = "n/a"
    private var glbByteCount = 0
    private var entityCount = 0
    private var renderableCount = 0
    private var surfaceWidth = 0
    private var surfaceHeight = 0
    private var framesRendered = 0L

    private var choreographer: Choreographer? = null
    private var lastFrameNanos = 0L
    private var animStartNanos = 0L
    private var currentFrame = AvatarAnimationFrame()
    private var staticPoseOnly = false
    private var isResumed = false
    private var isActive = true
    private var isDestroyed = false
    private var failed = false
    private var modelBoundsValid = false

    fun attachTextureView(textureView: TextureView) {
        if (isDestroyed || failed) return

        // Stage 1: Native library & Filament Engine initialization
        val eng: Engine
        val sc: Scene
        val vw: View
        val cam: Camera
        val ren: Renderer
        try {
            MeebaAvatarRuntimeLogger.info(
                "init",
                "Initializing Filament + Gltfio + Utils native libs " +
                    "(device=${Build.MODEL}, sdk=${Build.VERSION.SDK_INT}, abi=${Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"})"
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
            cameraEntity = camEnt
            camera = cam

            vw.scene = sc
            vw.camera = cam
            vw.isPostProcessingEnabled = false

            // Soft mint-tinted studio background matching Meeba cards
            val sb = Skybox.Builder().color(0.90f, 0.96f, 0.95f, 1.0f).build(eng)
            skybox = sb
            sc.skybox = sb

            // 2-band spherical harmonics ambient fill (12 floats = 4 RGB vectors)
            val irrad = floatArrayOf(
                0.85f, 0.87f, 0.87f,
                0.12f, 0.14f, 0.14f,
                0.08f, 0.08f, 0.08f,
                0.06f, 0.06f, 0.06f
            )
            val il = IndirectLight.Builder()
                .irradiance(2, irrad)
                .intensity(22_000f)
                .build(eng)
            indirectLight = il
            sc.indirectLight = il

            setupLights(eng, sc)
            MeebaAvatarRuntimeLogger.info("init", "Filament Engine/Scene/View/Camera/Lights created OK")
        } catch (err: Throwable) {
            failSafely(
                AvatarDiagnosticState.FILAMENT_INITIALIZATION_FAILED,
                "Filament init failed: ${err.javaClass.simpleName}: ${err.message ?: "unknown"}",
                err
            )
            return
        }

        // Stage 2: Load glTF 2.0 GLB asset & verify bounding box / materials / morphs
        try {
            loadGlbAsset(eng, sc)
        } catch (err: Throwable) {
            failSafely(
                AvatarDiagnosticState.ASSET_LOAD_FAILED,
                "GLB load failed ($assetPath, bytes=$glbByteCount): ${err.javaClass.simpleName}: ${err.message ?: "unknown"}",
                err
            )
            return
        }

        // Stage 3: Attach TextureView via Filament UiHelper
        try {
            val helper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
            helper.isOpaque = true
            helper.renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    if (isDestroyed || failed) return
                    runCatching {
                        val e = engine ?: return
                        if (!surface.isValid) {
                            failSafely(
                                AvatarDiagnosticState.SURFACE_NOT_READY,
                                "onNativeWindowChanged received invalid Surface",
                                IllegalStateException("Surface is invalid")
                            )
                            return
                        }
                        swapChain?.let { e.destroySwapChain(it) }
                        val created = e.createSwapChain(surface)
                        swapChain = created
                        MeebaAvatarRuntimeLogger.info(
                            "surface",
                            "onNativeWindowChanged swapChainCreated=${created != null} surfaceValid=${surface.isValid}"
                        )
                        scheduleRenderWatchdogIfNeeded()
                    }.onFailure { err ->
                        failSafely(
                            AvatarDiagnosticState.FILAMENT_INITIALIZATION_FAILED,
                            "createSwapChain failed: ${err.javaClass.simpleName}: ${err.message ?: "unknown"}",
                            err
                        )
                    }
                }

                override fun onDetachedFromSurface() {
                    cancelRenderWatchdog()
                    runCatching {
                        val e = engine ?: return
                        swapChain?.let {
                            e.destroySwapChain(it)
                            e.flushAndWait()
                        }
                        swapChain = null
                        surfaceWidth = 0
                        surfaceHeight = 0
                        MeebaAvatarRuntimeLogger.info("surface", "onDetachedFromSurface swapChain destroyed")
                    }.onFailure { err ->
                        MeebaAvatarRuntimeLogger.error(
                            "surface",
                            "onDetachedFromSurface teardown error: ${err.javaClass.simpleName}: ${err.message ?: "unknown"}",
                            err
                        )
                    }
                }

                override fun onResized(width: Int, height: Int) {
                    if (isDestroyed || failed) return
                    runCatching {
                        surfaceWidth = width
                        surfaceHeight = height
                        if (width <= 0 || height <= 0) {
                            emitDiag(
                                AvatarDiagnosticState.CONTAINER_SIZE_INVALID,
                                "TextureView resized to ${width}x${height}"
                            )
                            return
                        }
                        configureCameraForViewport(width, height)
                        MeebaAvatarRuntimeLogger.info(
                            "surface",
                            "onResized ${width}x${height} cam=$cameraSummary bounds=$modelBoundsSummary"
                        )
                        if (!modelBoundsValid) {
                            emitDiag(
                                AvatarDiagnosticState.MODEL_NOT_IN_CAMERA_VIEW,
                                "Model bounding box invalid or empty ($modelBoundsSummary)"
                            )
                        } else if (framesRendered == 0L) {
                            emitDiag(
                                AvatarDiagnosticState.SURFACE_NOT_READY,
                                "Surface ready (${width}x${height}); waiting for first Filament frame"
                            )
                        }
                        scheduleRenderWatchdogIfNeeded()
                        choreographer?.postFrameCallback(this@CoachFilamentHost)
                    }.onFailure { err ->
                        failSafely(
                            AvatarDiagnosticState.FILAMENT_INITIALIZATION_FAILED,
                            "onResized failed (${width}x${height}): ${err.javaClass.simpleName}: ${err.message ?: "unknown"}",
                            err
                        )
                    }
                }
            }
            helper.attachTo(textureView)
            uiHelper = helper
            choreographer = Choreographer.getInstance()
            emitDiag(
                AvatarDiagnosticState.SURFACE_NOT_READY,
                "Filament initialized; awaiting TextureView surface"
            )
            if (isResumed && isActive) {
                choreographer?.postFrameCallback(this)
            }
        } catch (err: Throwable) {
            failSafely(
                AvatarDiagnosticState.FILAMENT_INITIALIZATION_FAILED,
                "UiHelper/TextureView attach failed: ${err.javaClass.simpleName}: ${err.message ?: "unknown"}",
                err
            )
        }
    }

    private fun setupLights(eng: Engine, sc: Scene) {
        val em = EntityManager.get()
        // Key light (warm soft front-left)
        val keyEnt = em.create()
        val keyRgb = Colors.cct(5800f, FloatArray(3))
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(keyRgb[0], keyRgb[1], keyRgb[2])
            .intensity(80_000f)
            .direction(-0.35f, -0.55f, -0.85f)
            .castShadows(false)
            .build(eng, keyEnt)
        sc.addEntity(keyEnt)
        keyLightEntity = keyEnt

        // Fill light (cool gentle front-right)
        val fillEnt = em.create()
        val fillRgb = Colors.cct(7200f, FloatArray(3))
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(fillRgb[0], fillRgb[1], fillRgb[2])
            .intensity(36_000f)
            .direction(0.55f, -0.25f, -0.65f)
            .castShadows(false)
            .build(eng, fillEnt)
        sc.addEntity(fillEnt)
        fillLightEntity = fillEnt
    }

    private fun loadGlbAsset(eng: Engine, sc: Scene) {
        val bytes = context.assets.open(assetPath).use { it.readBytes() }
        glbByteCount = bytes.size
        if (bytes.size < 20) {
            throw IllegalStateException("Asset $assetPath is unexpectedly tiny (${bytes.size} bytes)")
        }
        val header = ByteBuffer.wrap(bytes, 0, 12).order(ByteOrder.LITTLE_ENDIAN)
        val magic = header.getInt(0)
        val glbVersion = header.getInt(4)
        val declaredLen = header.getInt(8)
        if (magic != 0x46546C67 || glbVersion != 2 || declaredLen != bytes.size) {
            throw IllegalStateException(
                "Invalid GLB v2 header for $assetPath (magic=0x${magic.toString(16)}, version=$glbVersion, declared=$declaredLen, actual=${bytes.size})"
            )
        }
        val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        buffer.put(bytes).flip()

        val provider = UbershaderProvider(eng)
        val loader = AssetLoader(eng, provider, EntityManager.get())
        val loadedAsset = loader.createAsset(buffer)
            ?: throw IllegalStateException("AssetLoader.createAsset returned null for $assetPath")
        val resLoader = ResourceLoader(eng)
        resLoader.loadResources(loadedAsset)
        loadedAsset.releaseSourceData()

        sc.addEntities(loadedAsset.entities)

        materialProvider = provider
        assetLoader = loader
        resourceLoader = resLoader
        asset = loadedAsset

        entityCount = loadedAsset.entities.size
        val rm = eng.renderableManager
        renderableCount = 0
        morphEntities.clear()
        val observedMorphCounts = mutableListOf<Int>()
        loadedAsset.entities.forEach { entity ->
            val inst = rm.getInstance(entity)
            if (inst != 0) {
                renderableCount++
                val count = rm.getMorphTargetCount(inst)
                if (count > 0) {
                    observedMorphCounts.add(count)
                }
                if (count == AvatarBlendshapeWeights.MORPH_TARGET_COUNT) {
                    morphEntities.add(entity)
                }
            }
        }
        if (renderableCount == 0) {
            throw IllegalStateException("AI Coach GLB loaded with 0 renderable entities.")
        }
        if (morphEntities.isEmpty()) {
            MeebaAvatarRuntimeLogger.warn(
                "glb",
                "No entities matched ${AvatarBlendshapeWeights.MORPH_TARGET_COUNT} morph targets " +
                    "(observed=$observedMorphCounts); continuing in static 3D mode."
            )
        }

        // Compute actual bounding box to frame camera safely on the loaded model
        val bbox = loadedAsset.boundingBox
        modelCenter = bbox.center.copyOf()
        modelHalfExtent = bbox.halfExtent.copyOf()
        val finiteBounds = modelCenter.all { it.isFinite() } && modelHalfExtent.all { it.isFinite() }
        modelBoundsValid = finiteBounds &&
            (modelHalfExtent[0] > 0.01f || modelHalfExtent[1] > 0.01f || modelHalfExtent[2] > 0.01f)
        modelBoundsSummary = if (finiteBounds) {
            "c=(%.2f,%.2f,%.2f) h=(%.2f,%.2f,%.2f)".format(
                modelCenter[0], modelCenter[1], modelCenter[2],
                modelHalfExtent[0], modelHalfExtent[1], modelHalfExtent[2]
            )
        } else {
            "non-finite"
        }

        if (modelBoundsValid) {
            val topY = modelCenter[1] + modelHalfExtent[1]
            val focusY = (modelCenter[1] + topY * 0.25f) / 1.25f
            val visibleHalfH = (modelHalfExtent[1] * 0.88f).coerceAtLeast(0.28f)
            val fovRad = Math.toRadians(38.0)
            val dist = (visibleHalfH / tan(fovRad * 0.5)).coerceIn(0.85, 3.5)
            cameraTarget = doubleArrayOf(modelCenter[0].toDouble(), focusY.toDouble(), modelCenter[2].toDouble())
            cameraEye = doubleArrayOf(
                modelCenter[0].toDouble(),
                (focusY + 0.04),
                modelCenter[2].toDouble() + dist
            )
        }

        // Index skeletal animation clips by name.
        val animator = loadedAsset.instance.animator
        clipIndexByName.clear()
        for (i in 0 until animator.animationCount) {
            clipIndexByName[animator.getAnimationName(i)] = i
        }

        // Capture base transforms for procedural head & gaze overlays.
        val tm = eng.transformManager
        headEntity = loadedAsset.getFirstEntityByName("Head")
        eyeLeftEntity = loadedAsset.getFirstEntityByName("EyeLeft")
        eyeRightEntity = loadedAsset.getFirstEntityByName("EyeRight")
        if (headEntity != 0) tm.getTransform(tm.getInstance(headEntity), headBaseLocal)
        if (eyeLeftEntity != 0) tm.getTransform(tm.getInstance(eyeLeftEntity), eyeLeftBaseLocal)
        if (eyeRightEntity != 0) tm.getTransform(tm.getInstance(eyeRightEntity), eyeRightBaseLocal)

        MeebaAvatarRuntimeLogger.info(
            "glb",
            "Loaded $assetPath bytes=$glbByteCount entities=$entityCount renderables=$renderableCount " +
                "morphEntities=${morphEntities.size} clips=${clipIndexByName.keys} bounds=$modelBoundsSummary " +
                "head=${headEntity != 0} eyes=${eyeLeftEntity != 0 && eyeRightEntity != 0}"
        )
    }

    private fun configureCameraForViewport(width: Int, height: Int) {
        val vwLocal = view ?: return
        val camLocal = camera ?: return
        vwLocal.viewport = Viewport(0, 0, width, height)
        val aspect = width.toDouble() / height.toDouble()
        camLocal.setProjection(38.0, aspect, 0.05, 20.0, Camera.Fov.VERTICAL)
        camLocal.lookAt(
            cameraEye[0], cameraEye[1], cameraEye[2],
            cameraTarget[0], cameraTarget[1], cameraTarget[2],
            0.0, 1.0, 0.0
        )
        cameraSummary = "eye=(%.2f,%.2f,%.2f)->(%.2f,%.2f,%.2f) asp=%.2f".format(
            cameraEye[0], cameraEye[1], cameraEye[2],
            cameraTarget[0], cameraTarget[1], cameraTarget[2],
            aspect
        )
    }

    private fun isModelInsideCameraView(): Boolean {
        if (!modelBoundsValid) return false
        val dx = abs(cameraEye[0] - modelCenter[0])
        val dz = cameraEye[2] - modelCenter[2]
        return dz > 0.05 && dx < 5.0
    }

    private fun scheduleRenderWatchdogIfNeeded() {
        if (watchdogPosted || framesRendered > 0L || isDestroyed || failed) return
        watchdogPosted = true
        mainHandler.postDelayed(renderWatchdog, 2_500L)
    }

    private fun cancelRenderWatchdog() {
        if (!watchdogPosted) return
        watchdogPosted = false
        mainHandler.removeCallbacks(renderWatchdog)
    }

    fun updateFrame(frame: AvatarAnimationFrame) {
        currentFrame = frame
    }

    fun setStaticPoseOnly(staticOnly: Boolean) {
        if (staticPoseOnly != staticOnly) {
            staticPoseOnly = staticOnly
            MeebaAvatarRuntimeLogger.info("mode", "staticPoseOnly=$staticPoseOnly")
            if (framesRendered > 0L && !failed) {
                emitDiag(
                    AvatarDiagnosticState.RENDERING_ACTIVE,
                    if (staticPoseOnly) "Static 3D isolation render active" else "Live animated 3D render active"
                )
            }
        }
    }

    fun setActive(active: Boolean) {
        isActive = active
        if (!active) {
            choreographer?.removeFrameCallback(this)
        } else if (isResumed && !isDestroyed && !failed) {
            choreographer?.postFrameCallback(this)
        }
    }

    fun resume() {
        isResumed = true
        if (isActive && !isDestroyed && !failed) {
            lastFrameNanos = 0L
            choreographer?.postFrameCallback(this)
        }
    }

    fun pause() {
        isResumed = false
        choreographer?.removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (isDestroyed || failed || !isResumed || !isActive) return
        choreographer?.postFrameCallback(this)

        val minIntervalNanos = CoachAvatarFeatureGate.TARGET_FRAME_INTERVAL_MS * 1_000_000L
        if (lastFrameNanos != 0L && (frameTimeNanos - lastFrameNanos) < minIntervalNanos) {
            return
        }
        if (animStartNanos == 0L) animStartNanos = frameTimeNanos
        lastFrameNanos = frameTimeNanos

        val eng = engine ?: return
        val ren = renderer ?: return
        val vw = view ?: return
        val sc = swapChain ?: return
        val helper = uiHelper ?: return
        val a = asset ?: return
        if (!helper.isReadyToRender || surfaceWidth <= 0 || surfaceHeight <= 0) return

        runCatching {
            if (!staticPoseOnly) {
                val animTimeSec = ((frameTimeNanos - animStartNanos) / 1_000_000_000.0).toFloat()
                val frame = currentFrame

                // 1. Skeletal clip update (local joint transforms; bone matrices updated AFTER overlays)
                val animator = a.instance.animator
                val clipIdx = clipIndexByName[frame.pose.activeClipName]
                    ?: clipIndexByName[AvatarHeadAndGazePose.CLIP_IDLE_LISTEN]
                if (clipIdx != null) {
                    val dur = animator.getAnimationDuration(clipIdx).coerceAtLeast(0.01f)
                    animator.applyAnimation(clipIdx, animTimeSec % dur)
                }

                // 2. Procedural head & gaze rotation overlays composed on top of current animated transforms
                val tm = eng.transformManager
                applyHeadOverlay(
                    tm, headEntity, headBaseLocal,
                    useCurrentAnimatedTransform = clipIdx != null,
                    frame.pose.pitchDeg, frame.pose.yawDeg, frame.pose.rollDeg
                )
                val eyePitch = -frame.pose.gazeY * 14f
                val eyeYaw = frame.pose.gazeX * 18f
                applyHeadOverlay(
                    tm, eyeLeftEntity, eyeLeftBaseLocal,
                    useCurrentAnimatedTransform = false,
                    eyePitch, eyeYaw, 0f
                )
                applyHeadOverlay(
                    tm, eyeRightEntity, eyeRightBaseLocal,
                    useCurrentAnimatedTransform = false,
                    eyePitch, eyeYaw, 0f
                )

                // Update GPU skinning bone matrices AFTER procedural head & eye transforms are applied.
                if (clipIdx != null) {
                    animator.updateBoneMatrices()
                }

                // 3. Apply all 9 morph target weights (lips, jaw, blink, brows)
                if (morphEntities.isNotEmpty()) {
                    frame.blendshapes.toFloatArray(morphWeights)
                    val rm = eng.renderableManager
                    for (i in morphEntities.indices) {
                        val inst = rm.getInstance(morphEntities[i])
                        if (inst != 0) {
                            rm.setMorphWeights(inst, morphWeights, 0)
                        }
                    }
                }
            }

            // 4. Render frame
            if (ren.beginFrame(sc, frameTimeNanos)) {
                ren.render(vw)
                ren.endFrame()
                framesRendered++
                if (framesRendered == 1L) {
                    cancelRenderWatchdog()
                    if (!isModelInsideCameraView()) {
                        emitDiag(
                            AvatarDiagnosticState.MODEL_NOT_IN_CAMERA_VIEW,
                            "First frame rendered but model bounds look outside camera frustum"
                        )
                    } else {
                        emitDiag(
                            AvatarDiagnosticState.RENDERING_ACTIVE,
                            if (staticPoseOnly) "First static 3D frame rendered successfully"
                            else "First live 3D frame rendered successfully"
                        )
                    }
                } else if (framesRendered % 90L == 0L) {
                    // Heartbeat update every ~3s so QA sees live incrementing frame counter
                    emitDiag(
                        AvatarDiagnosticState.RENDERING_ACTIVE,
                        if (staticPoseOnly) "Static 3D isolation render active"
                        else "Live animated 3D render active"
                    )
                }
            }
        }.onFailure { err ->
            failSafely(
                AvatarDiagnosticState.FILAMENT_INITIALIZATION_FAILED,
                "3D frame render failed: ${err.javaClass.simpleName}: ${err.message ?: "unknown"}",
                err
            )
        }
    }

    private fun applyHeadOverlay(
        tm: com.google.android.filament.TransformManager,
        entity: Int,
        baseLocal: FloatArray,
        useCurrentAnimatedTransform: Boolean,
        pitchDeg: Float,
        yawDeg: Float,
        rollDeg: Float
    ) {
        if (entity == 0) return
        val inst = tm.getInstance(entity)
        if (inst == 0) return
        val sourceLocal = if (useCurrentAnimatedTransform) {
            tm.getTransform(inst, animatedScratch)
            animatedScratch
        } else {
            baseLocal
        }
        Matrix.setIdentityM(rotScratch, 0)
        Matrix.rotateM(rotScratch, 0, yawDeg, 0f, 1f, 0f)
        Matrix.rotateM(rotScratch, 0, pitchDeg, 1f, 0f, 0f)
        Matrix.rotateM(rotScratch, 0, rollDeg, 0f, 0f, 1f)
        Matrix.multiplyMM(mulScratch, 0, sourceLocal, 0, rotScratch, 0)
        tm.setTransform(inst, mulScratch)
    }

    private fun emitDiag(state: AvatarDiagnosticState, reason: String, err: String? = null) {
        val snap = AvatarDiagnosticSnapshot(
            state = state,
            reason = reason,
            displayMode = if (staticPoseOnly) AvatarDisplayMode.STATIC_3D else AvatarDisplayMode.LIVE_3D,
            roleId = roleIdLabel,
            surfaceWidthPx = surfaceWidth,
            surfaceHeightPx = surfaceHeight,
            glbByteCount = glbByteCount,
            entityCount = entityCount,
            renderableCount = renderableCount,
            morphEntityCount = morphEntities.size,
            modelBoundsSummary = modelBoundsSummary,
            cameraSummary = cameraSummary,
            framesRendered = framesRendered,
            lastError = err
        )
        MeebaAvatarRuntimeLogger.snapshot(snap)
        onDiagnostic(snap)
    }

    private fun failSafely(state: AvatarDiagnosticState, message: String, cause: Throwable) {
        if (failed) return
        failed = true
        cancelRenderWatchdog()
        MeebaAvatarRuntimeLogger.error(state.name, message, cause)
        choreographer?.removeFrameCallback(this)
        emitDiag(state, message, cause.javaClass.simpleName + ": " + (cause.message ?: "unknown"))
        onFailure(state, message)
    }

    fun destroy() {
        if (isDestroyed) return
        isDestroyed = true
        isResumed = false
        cancelRenderWatchdog()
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

                if (keyLightEntity != 0) {
                    sc?.remove(keyLightEntity)
                    eng.destroyEntity(keyLightEntity)
                    EntityManager.get().destroy(keyLightEntity)
                }
                if (fillLightEntity != 0) {
                    sc?.remove(fillLightEntity)
                    eng.destroyEntity(fillLightEntity)
                    EntityManager.get().destroy(fillLightEntity)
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
                MeebaAvatarRuntimeLogger.warn("destroy", "Non-fatal Filament teardown error", err)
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
        MeebaAvatarRuntimeLogger.info("destroy", "Filament host released (framesRendered=$framesRendered)")
    }
}
