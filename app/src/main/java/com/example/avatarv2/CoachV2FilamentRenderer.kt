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
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

/**
 * Pure-Kotlin upper-body portrait camera framing computed from true skinned world-space bone
 * positions (immune to glTF `Armature` parent scaling such as `0.01`, which causes Filament's
 * unskinned `asset.boundingBox` to report `0.0175 m` instead of `1.75 m` and aim at the feet).
 */
internal data class CoachV2CameraFraming(
    val eyeX: Double,
    val eyeY: Double,
    val eyeZ: Double,
    val targetX: Double,
    val targetY: Double,
    val targetZ: Double,
    val fovVerticalDeg: Double = 34.0,
    val nearPlane: Double = 0.05,
    val farPlane: Double = 18.0
)

internal object CoachV2PortraitFramer {
    fun computeFromSkeleton(
        headPos: FloatArray,
        headTopPos: FloatArray?,
        shoulderY: Float?,
        facingDir: FloatArray?,
        aspect: Double,
        fovVerticalDeg: Double = 34.0
    ): CoachV2CameraFraming {
        val rawSpan = if (headTopPos != null) (headTopPos[1] - headPos[1]) else 0.25f
        val headSpan = rawSpan.coerceIn(0.16f, 0.45f)
        val effHeadTopY = headTopPos?.get(1)?.takeIf { it > headPos[1] + 0.08f } ?: (headPos[1] + headSpan)
        val effShoulderY = shoulderY?.takeIf { it < headPos[1] } ?: (headPos[1] - headSpan * 0.52f)

        // Frame full head + hair/glasses headroom down through neck, shoulders, and upper chest.
        val topY = effHeadTopY + headSpan * 0.45f
        val bottomY = effShoulderY - headSpan * 1.00f
        val focusY = (topY + bottomY) * 0.5f
        val halfHeight = ((topY - bottomY) * 0.5f).coerceAtLeast(0.32f)

        val tanHalfFov = tan(Math.toRadians(fovVerticalDeg * 0.5))
        val verticalDist = halfHeight / tanHalfFov
        val desiredHalfWidth = headSpan * 1.45f
        val safeAspect = aspect.coerceAtLeast(0.35)
        val horizontalDist = desiredHalfWidth / (tanHalfFov * safeAspect)
        val dist = max(verticalDist, horizontalDist).coerceIn(0.95, 3.2)

        val rawFx = facingDir?.get(0) ?: 0f
        val rawFz = facingDir?.get(2) ?: 1f
        val fLen = hypot(rawFx.toDouble(), rawFz.toDouble())
        val fwdX = if (fLen > 1e-4) rawFx / fLen else 0.0
        val fwdZ = if (fLen > 1e-4) rawFz / fLen else 1.0

        val eyeY = focusY + headSpan * 0.10f
        return CoachV2CameraFraming(
            eyeX = headPos[0].toDouble() + fwdX * dist,
            eyeY = eyeY.toDouble(),
            eyeZ = headPos[2].toDouble() + fwdZ * dist,
            targetX = headPos[0].toDouble(),
            targetY = focusY.toDouble(),
            targetZ = headPos[2].toDouble(),
            fovVerticalDeg = fovVerticalDeg,
            nearPlane = 0.05,
            farPlane = 18.0
        )
    }
}

/**
 * Pure-Kotlin visibility guard for glTF rigs whose `Armature` parent scaling (e.g., `0.01` on
 * Meshy Auto-Rig GLBs) shrinks Filament's unskinned frustum-culling AABB down to ~1.75 cm at the
 * floor origin even though GPU skinning renders the character at full ~1.75 m height.
 */
internal object CoachV2CullingPolicy {
    fun shouldDisableFrustumCulling(
        isFullBodyRig: Boolean,
        rawBboxHeight: Float,
        skeletonHeadY: Float?
    ): Boolean {
        if (isFullBodyRig) return true
        // Fallback safety net: if skeleton head sits far above the unskinned bounding box,
        // CPU frustum culling would falsely discard the renderable when framed on the face.
        return skeletonHeadY != null && rawBboxHeight < 0.25f && skeletonHeadY > 0.5f
    }
}

/**
 * Pure-Kotlin bounding-box normalizer for rigged glTF meshes sitting under a scaled `Armature`
 * parent (e.g., `0.01` on Meshy Auto-Rig exports). Converts a safe full-body world-space AABB
 * back into the renderable entity's local space so Filament's culling, sorting, and render pass
 * see the true ~1.75 m character bounds instead of a ~1.75 cm speck on the floor.
 */
internal data class CoachV2LocalBox(
    val centerX: Float,
    val centerY: Float,
    val centerZ: Float,
    val halfExtentX: Float,
    val halfExtentY: Float,
    val halfExtentZ: Float
)

internal object CoachV2BoundsNormalizer {
    fun computeExpandedLocalBox(
        worldScaleX: Float,
        worldScaleY: Float,
        worldScaleZ: Float,
        headWorldX: Float,
        headWorldZ: Float,
        headTopWorldY: Float
    ): CoachV2LocalBox? {
        if (!worldScaleX.isFinite() || !worldScaleY.isFinite() || !worldScaleZ.isFinite()) return null
        if (!headWorldX.isFinite() || !headWorldZ.isFinite() || !headTopWorldY.isFinite()) return null
        val sx = abs(worldScaleX)
        val sy = abs(worldScaleY)
        val sz = abs(worldScaleZ)
        if (sx < 1e-4f || sy < 1e-4f || sz < 1e-4f) return null

        val minY = -0.15f
        val maxY = max(2.05f, headTopWorldY + 0.35f)
        val centerYWorld = (minY + maxY) * 0.5f
        val halfYWorld = max(1.10f, (maxY - minY) * 0.5f)
        return CoachV2LocalBox(
            centerX = headWorldX / sx,
            centerY = centerYWorld / sy,
            centerZ = headWorldZ / sz,
            halfExtentX = 0.95f / sx,
            halfExtentY = halfYWorld / sy,
            halfExtentZ = 0.95f / sz
        )
    }

    fun isPlausibleHumanHead(pos: FloatArray?): Boolean {
        if (pos == null || pos.size < 3) return false
        if (!pos[0].isFinite() || !pos[1].isFinite() || !pos[2].isFinite()) return false
        return pos[1] in 0.45f..2.60f && abs(pos[0]) < 5f && abs(pos[2]) < 5f
    }

    fun areAllFinite(matrix: FloatArray): Boolean {
        for (v in matrix) {
            if (!v.isFinite()) return false
        }
        return true
    }
}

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
    fallbackAssetPath: String = CoachV2Spec.ASSET_PATH,
    glbOverrides: com.example.config.RemoteGlbOverrides? = null,
    pendingAssetPath: String? = null,
    pendingGlbOverrides: com.example.config.RemoteGlbOverrides? = null,
    useTextureView: Boolean = false,
    onDiagnostics: (CoachV2Diagnostics) -> Unit = {},
    onReplacementLoadResult: (candidatePath: String, success: Boolean, reason: String?) -> Unit = { _, _, _ -> },
    onError: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestFrame by rememberUpdatedState(frame)
    val latestDiag by rememberUpdatedState(onDiagnostics)
    val latestReplacementResult by rememberUpdatedState(onReplacementLoadResult)
    val latestErr by rememberUpdatedState(onError)

    val host = remember(context, useTextureView) {
        CoachV2FilamentHost(
            context = context.applicationContext,
            initialAssetPath = assetPath,
            initialFallbackAssetPath = fallbackAssetPath,
            initialGlbOverrides = glbOverrides,
            onDiag = { latestDiag(it) },
            onErr = { latestErr(it) }
        )
    }

    LaunchedEffect(frame) { host.updateFrame(frame) }

    LaunchedEffect(host, fallbackAssetPath) {
        host.setFallbackAssetPath(fallbackAssetPath)
    }

    LaunchedEffect(host, assetPath, glbOverrides, pendingAssetPath) {
        if (pendingAssetPath == null) {
            host.ensureAssetPathLoaded(assetPath, glbOverrides)
        }
    }

    LaunchedEffect(host, pendingAssetPath, pendingGlbOverrides) {
        val candidate = pendingAssetPath ?: return@LaunchedEffect
        host.tryLoadReplacementAsset(
            candidatePath = candidate,
            overrides = pendingGlbOverrides,
            onResult = { ok, reason -> latestReplacementResult(candidate, ok, reason) }
        )
    }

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

    androidx.compose.runtime.key(host) {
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
}

private class CoachV2FilamentHost(
    private val context: Context,
    initialAssetPath: String,
    initialFallbackAssetPath: String = CoachV2Spec.ASSET_PATH,
    initialGlbOverrides: com.example.config.RemoteGlbOverrides? = null,
    private val onDiag: (CoachV2Diagnostics) -> Unit,
    private val onErr: (String) -> Unit
) : Choreographer.FrameCallback {

    private var assetPath: String = initialAssetPath
    private var fallbackAssetPath: String = initialFallbackAssetPath
    private var glbOverrides: com.example.config.RemoteGlbOverrides? = initialGlbOverrides
    private var deferredReplacement: Triple<String, com.example.config.RemoteGlbOverrides?, (Boolean, String?) -> Unit>? = null
    private var initialAttachDone: Boolean = false
    private var lastFailedReplacementPath: String? = null

    private class StagedGlbAsset(
        val targetPath: String,
        val bytesCount: Int,
        val provider: UbershaderProvider,
        val loader: AssetLoader,
        val resLoader: ResourceLoader,
        val asset: FilamentAsset,
        val renderableEntityList: Set<Int>,
        val morphEntities: List<Pair<Int, Int>>,
        val clipIndex: Map<String, Int>,
        val headEntity: Int,
        val headEndEntity: Int,
        val headFrontEntity: Int,
        val leftShoulderEntity: Int,
        val rightShoulderEntity: Int,
        val spineEntity: Int,
        val hipsEntity: Int,
        val jawEntity: Int,
        val eyeLEntity: Int,
        val eyeREntity: Int,
        val headBase: FloatArray,
        val hipsBase: FloatArray,
        val jawBase: FloatArray,
        val eyeLBase: FloatArray,
        val eyeRBase: FloatArray,
        val overridesApplied: com.example.config.RemoteGlbOverrides?,
        val allowOverrides: Boolean
    )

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
    private var headEndEntity = 0
    private var headFrontEntity = 0
    private var leftShoulderEntity = 0
    private var rightShoulderEntity = 0
    private var spineEntity = 0
    private var hipsEntity = 0
    private var jawEntity = 0
    private var eyeLEntity = 0
    private var eyeREntity = 0
    private val headBase = FloatArray(16)
    private val hipsBase = FloatArray(16)
    private val jawBase = FloatArray(16)
    private val eyeLBase = FloatArray(16)
    private val eyeRBase = FloatArray(16)
    private val animScratch = FloatArray(16)
    private val rotScratch = FloatArray(16)
    private val mulScratch = FloatArray(16)
    private val worldScratch = FloatArray(16)
    private val fullWeights = FloatArray(CoachV2Blendshapes.MORPH_TARGET_COUNT)

    private var hasSkeletonPortraitFraming = false
    private var portraitHeadPos = FloatArray(3)
    private var portraitHeadTopPos: FloatArray? = null
    private var portraitShoulderY: Float? = null
    private var portraitFacingDir: FloatArray? = null
    private var lockHipsRootMotion = false
    private var camEye = doubleArrayOf(0.0, 0.56, 1.38)
    private var camTarget = doubleArrayOf(0.0, 0.49, 0.04)
    private var camFovDeg = 36.0

    private var assetLoaded = false
    private var assetBytes = 0
    private var boneCount = 0
    private var renderableCount = 0
    private var frustumCullingDisabled = false
    private var appliedExpandedBox: com.google.android.filament.Box? = null
    private var visibilityRecoveryAttempted = false
    private var surfaceReady = false
    private var surfW = 0
    private var surfH = 0
    private var framesRendered = 0L
    private var skippedReadyTicks = 0
    private var fpsStartNs = 0L
    private var fpsFrames = 0
    private var measuredFps = 0f
    private var errorMsg: String? = null
    private var loadedAssetPath: String = ""
    private var fallbackReason: String? = null

    private var choreographer: Choreographer? = null
    private var attachedView: android.view.View? = null
    private var lastFrameNs = 0L
    private var animStartNs = 0L
    private var currentFrame = CoachV2Frame()
    private var resumed = false
    private var destroyed = false
    private var failed = false

    private fun scheduleNextFrame() {
        val c = choreographer ?: return
        if (destroyed || failed || !resumed) return
        c.removeFrameCallback(this)
        c.postFrameCallback(this)
    }

    fun attach(sv: SurfaceView) = attachInternal(surfaceView = sv, textureView = null)
    fun attachTextureView(tv: TextureView) = attachInternal(surfaceView = null, textureView = tv)

    private fun attachInternal(surfaceView: SurfaceView?, textureView: TextureView?) {
        if (destroyed || failed) return
        attachedView = textureView ?: surfaceView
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
            vw.setVisibleLayers(0xFF, 0x1)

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
            fallbackReason = null
            loadGlb(eng, sc, assetPath, allowOverrides = true)
            emitDiag()
        } catch (err: Throwable) {
            if (assetPath != fallbackAssetPath) {
                fallbackReason = "filament_load_${err.javaClass.simpleName}"
                runCatching {
                    Log.w(
                        CoachV2Spec.LOG_TAG,
                        "[glb] Custom asset failed ($assetPath): ${err.javaClass.simpleName}: ${err.message}; falling back to $fallbackAssetPath"
                    )
                }
                cleanupAssetResources(eng, sc)
                try {
                    loadGlb(eng, sc, fallbackAssetPath, allowOverrides = false)
                    emitDiag()
                } catch (fbErr: Throwable) {
                    fail("GLB load failed ($fallbackAssetPath): ${fbErr.javaClass.simpleName}: ${fbErr.message}", fbErr)
                    return
                }
            } else {
                fail("GLB load failed ($assetPath): ${err.javaClass.simpleName}: ${err.message}", err)
                return
            }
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
                        if (surfW <= 0 || surfH <= 0) {
                            val vw = attachedView?.width ?: 0
                            val vh = attachedView?.height ?: 0
                            if (vw > 0 && vh > 0) {
                                surfW = vw
                                surfH = vh
                            }
                        }
                        if (surfaceReady && surfW > 0 && surfH > 0) {
                            view?.viewport = Viewport(0, 0, surfW, surfH)
                            applyPortraitCamera(surfW.toDouble() / surfH.toDouble())
                        }
                        logI("surface", "ready=$surfaceReady valid=${surface.isValid} surf=${surfW}x${surfH}")
                        emitDiag()
                        scheduleNextFrame()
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
                    applyPortraitCamera(asp)
                    emitDiag()
                    scheduleNextFrame()
                }
            }
            if (textureView != null) {
                helper.attachTo(textureView)
            } else if (surfaceView != null) {
                helper.attachTo(surfaceView)
            }
            uiHelper = helper
            choreographer = Choreographer.getInstance()
            initialAttachDone = true
            scheduleNextFrame()
            deferredReplacement?.let { (pendingPath, pendingOverrides, cb) ->
                deferredReplacement = null
                tryLoadReplacementAsset(pendingPath, pendingOverrides, cb)
            }
        } catch (err: Throwable) {
            fail("View attach failed: ${err.message}", err)
        }
    }

    fun setFallbackAssetPath(path: String) {
        fallbackAssetPath = path
    }

    fun ensureAssetPathLoaded(
        targetPath: String,
        overrides: com.example.config.RemoteGlbOverrides?
    ) {
        assetPath = targetPath
        glbOverrides = overrides
        if (!initialAttachDone || destroyed || failed) return
        if (loadedAssetPath == targetPath && assetLoaded) return
        if (lastFailedReplacementPath == targetPath) return
        tryLoadReplacementAsset(targetPath, overrides) { _, _ -> }
    }

    fun tryLoadReplacementAsset(
        candidatePath: String,
        overrides: com.example.config.RemoteGlbOverrides?,
        onResult: (Boolean, String?) -> Unit
    ) {
        if (destroyed || failed) {
            onResult(false, "renderer_unavailable")
            return
        }
        val eng = engine
        val sc = scene
        if (!initialAttachDone || eng == null || sc == null) {
            deferredReplacement = Triple(candidatePath, overrides, onResult)
            return
        }
        if (loadedAssetPath == candidatePath && assetLoaded) {
            onResult(true, null)
            return
        }
        try {
            val staged = stageGlb(
                eng = eng,
                targetPath = candidatePath,
                allowOverrides = true,
                overrideConfig = overrides
            )
            // Swap atomically only after full GLB validation + resource load succeeded.
            commitStagedGlb(eng, sc, staged)
            assetPath = candidatePath
            glbOverrides = overrides
            lastFailedReplacementPath = null
            fallbackReason = null
            visibilityRecoveryAttempted = false
            emitDiag()
            scheduleNextFrame()
            logI("glb", "Swapped active avatar to $candidatePath")
            onResult(true, null)
        } catch (err: Throwable) {
            val reason = "filament_load_${err.javaClass.simpleName}"
            lastFailedReplacementPath = candidatePath
            fallbackReason = reason
            runCatching {
                Log.w(
                    CoachV2Spec.LOG_TAG,
                    "[glb] Replacement GLB failed ($candidatePath): ${err.javaClass.simpleName}: ${err.message}; preserving $loadedAssetPath"
                )
            }
            emitDiag()
            onResult(false, reason)
        }
    }

    private fun cleanupAssetResources(eng: Engine, sc: Scene) {
        runCatching {
            asset?.let { sc.removeEntities(it.entities); loader?.destroyAsset(it) }
            resLoader?.destroy()
            loader?.destroy()
            provider?.destroy()
        }
        asset = null
        resLoader = null
        loader = null
        provider = null
        assetLoaded = false
        morphEntities.clear()
        clipIndex.clear()
        renderableCount = 0
        boneCount = 0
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

    private fun readGlbBytes(targetPath: String): ByteArray {
        return if (com.example.config.RemoteAvatarAssetCache.isLocalCachedAvatarPath(targetPath)) {
            val clean = targetPath.removePrefix("file://")
            val file = java.io.File(clean)
            val cacheRoot = com.example.config.RemoteAvatarAssetCache.cacheDir(context).canonicalPath
            val canonical = file.canonicalPath
            if (!canonical.startsWith(cacheRoot + java.io.File.separator) || !file.exists()) {
                throw SecurityException("Refusing to load uncached local avatar path")
            }
            file.readBytes()
        } else {
            context.assets.open(targetPath).use { it.readBytes() }
        }
    }

    private fun loadGlb(eng: Engine, sc: Scene, targetPath: String, allowOverrides: Boolean) {
        val staged = stageGlb(
            eng = eng,
            targetPath = targetPath,
            allowOverrides = allowOverrides,
            overrideConfig = glbOverrides
        )
        commitStagedGlb(eng, sc, staged)
    }

    private fun destroyStaged(
        prov: UbershaderProvider?,
        ld: AssetLoader?,
        rl: ResourceLoader?,
        a: FilamentAsset?
    ) {
        runCatching {
            if (a != null) ld?.destroyAsset(a)
            rl?.destroy()
            ld?.destroy()
            prov?.destroy()
        }
    }

    private fun stageGlb(
        eng: Engine,
        targetPath: String,
        allowOverrides: Boolean,
        overrideConfig: com.example.config.RemoteGlbOverrides?
    ): StagedGlbAsset {
        val bytes = readGlbBytes(targetPath)
        val hdr = ByteBuffer.wrap(bytes, 0, 12).order(ByteOrder.LITTLE_ENDIAN)
        val declaredLen = hdr.getInt(8).toLong() and 0xFFFF_FFFFL
        if (bytes.size < 28 || hdr.getInt(0) != 0x46546C67 || hdr.getInt(4) != 2 ||
            !com.example.config.RemoteAvatarAssetCache.isValidGlbHeaderLength(declaredLen, bytes.size.toLong())
        ) {
            throw IllegalStateException("Invalid GLB v2 header for $targetPath (bytes=${bytes.size}, declared=$declaredLen)")
        }
        val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply { put(bytes); flip() }
        var prov: UbershaderProvider? = null
        var ld: AssetLoader? = null
        var rl: ResourceLoader? = null
        var a: FilamentAsset? = null
        try {
            prov = UbershaderProvider(eng)
            ld = AssetLoader(eng, prov, EntityManager.get())
            a = ld.createAsset(buf) ?: throw IllegalStateException("AssetLoader returned null")
            rl = ResourceLoader(eng)
            rl.loadResources(a)
            a.releaseSourceData()

            val rm = eng.renderableManager
            val stagedMorphEntities = mutableListOf<Pair<Int, Int>>()
            val renderableEntityList = linkedSetOf<Int>()
            a.renderableEntities.forEach { renderableEntityList.add(it) }
            a.entities.forEach { ent ->
                if (rm.getInstance(ent) != 0) renderableEntityList.add(ent)
            }
            renderableEntityList.forEach { ent ->
                val inst = rm.getInstance(ent)
                if (inst != 0) {
                    val mc = rm.getMorphTargetCount(inst)
                    if (mc > 0) stagedMorphEntities.add(ent to mc)
                }
            }
            if (renderableEntityList.isEmpty()) {
                throw IllegalStateException("GLB loaded with 0 renderable entities: $targetPath")
            }

            if (allowOverrides && overrideConfig != null && overrideConfig.hasNonIdentityTransform()) {
                val rootInst = eng.transformManager.getInstance(a.root)
                if (rootInst != 0) {
                    val baseM = FloatArray(16)
                    val xform = FloatArray(16)
                    val outM = FloatArray(16)
                    eng.transformManager.getTransform(rootInst, baseM)
                    Matrix.setIdentityM(xform, 0)
                    Matrix.translateM(
                        xform,
                        0,
                        overrideConfig.positionXOffset.coerceIn(-2f, 2f),
                        overrideConfig.positionYOffset.coerceIn(-2f, 2f),
                        overrideConfig.positionZOffset.coerceIn(-2f, 2f)
                    )
                    Matrix.rotateM(xform, 0, overrideConfig.rotationYDeg.coerceIn(-180f, 180f), 0f, 1f, 0f)
                    Matrix.rotateM(xform, 0, overrideConfig.rotationXDeg.coerceIn(-90f, 90f), 1f, 0f, 0f)
                    Matrix.rotateM(xform, 0, overrideConfig.rotationZDeg.coerceIn(-90f, 90f), 0f, 0f, 1f)
                    val s = overrideConfig.scale.coerceIn(0.25f, 4.0f)
                    Matrix.scaleM(xform, 0, s, s, s)
                    Matrix.multiplyMM(outM, 0, xform, 0, baseM, 0)
                    if (CoachV2BoundsNormalizer.areAllFinite(outM)) {
                        eng.transformManager.setTransform(rootInst, outM)
                    }
                }
            }

            val anim = a.instance.animator
            val stagedClipIndex = mutableMapOf<String, Int>()
            for (i in 0 until anim.animationCount) stagedClipIndex[anim.getAnimationName(i)] = i
            anim.updateBoneMatrices()

            val tm = eng.transformManager
            val sHead = a.getFirstEntityByName("Head")
            val sHeadEnd = a.getFirstEntityByName("head_end")
            val sHeadFront = a.getFirstEntityByName("headfront")
            val sLeftShoulder = a.getFirstEntityByName("LeftShoulder")
            val sRightShoulder = a.getFirstEntityByName("RightShoulder")
            val sSpine = a.getFirstEntityByName("Spine")
            val sHips = a.getFirstEntityByName("Hips")
            val sJaw = a.getFirstEntityByName("Jaw")
            val sEyeL = a.getFirstEntityByName("EyeLeft")
            val sEyeR = a.getFirstEntityByName("EyeRight")
            val sHeadBase = FloatArray(16)
            val sHipsBase = FloatArray(16)
            val sJawBase = FloatArray(16)
            val sEyeLBase = FloatArray(16)
            val sEyeRBase = FloatArray(16)
            if (sHead != 0) tm.getTransform(tm.getInstance(sHead), sHeadBase)
            if (sHips != 0) tm.getTransform(tm.getInstance(sHips), sHipsBase)
            if (sJaw != 0) tm.getTransform(tm.getInstance(sJaw), sJawBase)
            if (sEyeL != 0) tm.getTransform(tm.getInstance(sEyeL), sEyeLBase)
            if (sEyeR != 0) tm.getTransform(tm.getInstance(sEyeR), sEyeRBase)

            return StagedGlbAsset(
                targetPath = targetPath,
                bytesCount = bytes.size,
                provider = prov,
                loader = ld,
                resLoader = rl,
                asset = a,
                renderableEntityList = renderableEntityList,
                morphEntities = stagedMorphEntities,
                clipIndex = stagedClipIndex,
                headEntity = sHead,
                headEndEntity = sHeadEnd,
                headFrontEntity = sHeadFront,
                leftShoulderEntity = sLeftShoulder,
                rightShoulderEntity = sRightShoulder,
                spineEntity = sSpine,
                hipsEntity = sHips,
                jawEntity = sJaw,
                eyeLEntity = sEyeL,
                eyeREntity = sEyeR,
                headBase = sHeadBase,
                hipsBase = sHipsBase,
                jawBase = sJawBase,
                eyeLBase = sEyeLBase,
                eyeRBase = sEyeRBase,
                overridesApplied = overrideConfig,
                allowOverrides = allowOverrides
            )
        } catch (err: Throwable) {
            destroyStaged(prov, ld, rl, a)
            throw err
        }
    }

    private fun commitStagedGlb(eng: Engine, sc: Scene, staged: StagedGlbAsset) {
        // Only tear down the previous working model after the staged replacement is ready.
        cleanupAssetResources(eng, sc)

        val a = staged.asset
        val targetPath = staged.targetPath
        val renderableEntityList = staged.renderableEntityList
        sc.addEntities(a.entities)
        provider = staged.provider
        loader = staged.loader
        resLoader = staged.resLoader
        asset = a
        assetLoaded = true
        assetBytes = staged.bytesCount
        loadedAssetPath = targetPath
        if (staged.allowOverrides) {
            glbOverrides = staged.overridesApplied
        }
        morphEntities.clear()
        morphEntities.addAll(staged.morphEntities)
        clipIndex.clear()
        clipIndex.putAll(staged.clipIndex)
        renderableCount = renderableEntityList.size
        boneCount = a.entities.size
        headEntity = staged.headEntity
        headEndEntity = staged.headEndEntity
        headFrontEntity = staged.headFrontEntity
        leftShoulderEntity = staged.leftShoulderEntity
        rightShoulderEntity = staged.rightShoulderEntity
        spineEntity = staged.spineEntity
        hipsEntity = staged.hipsEntity
        jawEntity = staged.jawEntity
        eyeLEntity = staged.eyeLEntity
        eyeREntity = staged.eyeREntity
        System.arraycopy(staged.headBase, 0, headBase, 0, 16)
        System.arraycopy(staged.hipsBase, 0, hipsBase, 0, 16)
        System.arraycopy(staged.jawBase, 0, jawBase, 0, 16)
        System.arraycopy(staged.eyeLBase, 0, eyeLBase, 0, 16)
        System.arraycopy(staged.eyeRBase, 0, eyeRBase, 0, 16)

        val rm = eng.renderableManager
        val tm = eng.transformManager

        val bbox = a.boundingBox
        val c = bbox.center
        val h = bbox.halfExtent
        val minY = c[1] - h[1]
        val height = (h[1] * 2f).coerceAtLeast(0.4f)

        val headWorld = readExactWorldPos(tm, headEntity)
        val headWorldCached = readCachedWorldPos(tm, headEntity)
        if (headWorld != null && headWorldCached != null) {
            val delta = hypot(
                (headWorld[0] - headWorldCached[0]).toDouble(),
                hypot(
                    (headWorld[1] - headWorldCached[1]).toDouble(),
                    (headWorld[2] - headWorldCached[2]).toDouble()
                )
            )
            if (delta > 0.05) {
                logI(
                    "framing",
                    "TransformManager cached vs exact parent-chain head mismatch delta=$delta " +
                        "exact=(${headWorld.joinToString(",")}) cached=(${headWorldCached.joinToString(",")})"
                )
            }
        }
        val headTopWorld = readExactWorldPos(tm, headEndEntity)
        val headFrontWorld = readExactWorldPos(tm, headFrontEntity)
        val leftShoulderWorld = readExactWorldPos(tm, leftShoulderEntity)
        val rightShoulderWorld = readExactWorldPos(tm, rightShoulderEntity)
        val spineWorld = readExactWorldPos(tm, spineEntity)
        val hipsWorld = readExactWorldPos(tm, hipsEntity)

        val shoulderY = when {
            leftShoulderWorld != null && rightShoulderWorld != null ->
                (leftShoulderWorld[1] + rightShoulderWorld[1]) * 0.5f
            spineWorld != null -> spineWorld[1]
            else -> null
        }

        // Use true skinned bone world transforms whenever a full-body skeleton is detected
        // (avoids Armature 0.01 scale distorting Filament's unskinned asset.boundingBox to 0.0175m).
        val rawBboxHeight = h[1] * 2f
        val validHeadWorld = CoachV2BoundsNormalizer.isPlausibleHumanHead(headWorld)
        val isFullBodyRig = validHeadWorld && headWorld != null &&
            (headEndEntity != 0 || (hipsWorld != null && hipsWorld[1] > 0.5f))

        // CRITICAL: On scaled-armature/full-body rigs (e.g. Meshy Armature scale=0.01), Filament's
        // unskinned culling AABB shrinks to y=0..0.0175m (~1 m below the portrait camera frustum).
        // Apply BOTH:
        // 1. Expanded local-space AABB matching the real ~1.75 m standing/gesturing character bounds.
        // 2. Disabled per-renderable and per-view frustum culling + explicit visible layer mask.
        val disableCulling = CoachV2CullingPolicy.shouldDisableFrustumCulling(
            isFullBodyRig = isFullBodyRig,
            rawBboxHeight = rawBboxHeight,
            skeletonHeadY = headWorld?.get(1)
        )
        frustumCullingDisabled = disableCulling
        appliedExpandedBox = null
        if (disableCulling) {
            val safeHeadX = if (validHeadWorld && headWorld != null) headWorld[0] else 0f
            val safeHeadZ = if (validHeadWorld && headWorld != null) headWorld[2] else 0f
            val safeHeadTopY = headTopWorld?.get(1)?.takeIf { it.isFinite() && it > 0.8f && it < 3.0f } ?: 1.75f
            applyVisibilityOverrides(rm, tm, renderableEntityList, safeHeadX, safeHeadZ, safeHeadTopY)
        } else {
            view?.isFrustumCullingEnabled = true
            view?.setVisibleLayers(0xFF, 0x1)
            renderableEntityList.forEach { ent ->
                val inst = rm.getInstance(ent)
                if (inst != 0) rm.setLayerMask(inst, 0xFF, 0x1)
            }
        }

        if (isFullBodyRig) {
            hasSkeletonPortraitFraming = true
            lockHipsRootMotion = hipsEntity != 0
            portraitHeadPos = headWorld
            portraitHeadTopPos = headTopWorld?.takeIf {
                it[0].isFinite() && it[1].isFinite() && it[2].isFinite() && it[1] > headWorld[1] + 0.05f
            }
            portraitShoulderY = shoulderY?.takeIf { it.isFinite() && it < headWorld[1] }
            portraitFacingDir = if (headFrontWorld != null &&
                headFrontWorld[0].isFinite() && headFrontWorld[2].isFinite()
            ) {
                floatArrayOf(
                    headFrontWorld[0] - headWorld[0],
                    0f,
                    headFrontWorld[2] - headWorld[2]
                )
            } else {
                floatArrayOf(0f, 0f, 1f)
            }
            applyPortraitCamera(if (surfW > 0 && surfH > 0) surfW.toDouble() / surfH.toDouble() else 1.4)
            logI(
                "framing",
                "Skeleton portrait lock: rawBboxH=$rawBboxHeight cullingDisabled=$disableCulling " +
                    "expandedBox=${appliedExpandedBox != null} skinCount=${a.instance.skinCount} " +
                    "head=(${headWorld.joinToString(",")}) headTop=${portraitHeadTopPos?.get(1)} " +
                    "shoulderY=$portraitShoulderY hipsAnchorY=${hipsBase[13]} " +
                    "camEye=(${camEye.joinToString(",")}) camTarget=(${camTarget.joinToString(",")})"
            )
        } else {
            hasSkeletonPortraitFraming = false
            lockHipsRootMotion = false
            camFovDeg = 36.0
            val focusY = minY + height * 0.56f
            val dist = ((height * 0.54f) / tan(Math.toRadians(18.0))).coerceIn(1.05, 2.8)
            camTarget = doubleArrayOf(c[0].toDouble(), focusY.toDouble(), c[2].toDouble())
            camEye = doubleArrayOf(c[0].toDouble(), focusY.toDouble() + 0.04, c[2].toDouble() + dist)
            applyPortraitCamera(if (surfW > 0 && surfH > 0) surfW.toDouble() / surfH.toDouble() else 1.4)
            logI(
                "framing",
                "BBox portrait framing: rawBboxH=$rawBboxHeight cullingDisabled=$disableCulling " +
                    "headValid=$validHeadWorld head=(${headWorld?.joinToString(",")}) " +
                    "camEye=(${camEye.joinToString(",")}) camTarget=(${camTarget.joinToString(",")})"
            )
        }
        logI(
            "glb",
            "Loaded path=$targetPath bytes=$assetBytes renderables=$renderableCount " +
                "morphMeshes=${morphEntities.size} bones=$boneCount skins=${a.instance.skinCount} " +
                "clips=${clipIndex.keys} cullingDisabled=$frustumCullingDisabled " +
                "expandedBox=${appliedExpandedBox != null}"
        )
    }

    private fun applyVisibilityOverrides(
        rm: com.google.android.filament.RenderableManager,
        tm: TransformManager,
        renderableEntities: Collection<Int>,
        headWorldX: Float,
        headWorldZ: Float,
        headTopWorldY: Float
    ) {
        view?.isFrustumCullingEnabled = false
        view?.setVisibleLayers(0xFF, 0x1)
        val worldMat = FloatArray(16)
        renderableEntities.forEach { ent ->
            val inst = rm.getInstance(ent)
            if (inst != 0) {
                rm.setCulling(inst, false)
                rm.setLayerMask(inst, 0xFF, 0x1)
                if (computeExactWorldMatrix(tm, ent, worldMat)) {
                    val sx = kotlin.math.sqrt(worldMat[0] * worldMat[0] + worldMat[1] * worldMat[1] + worldMat[2] * worldMat[2])
                    val sy = kotlin.math.sqrt(worldMat[4] * worldMat[4] + worldMat[5] * worldMat[5] + worldMat[6] * worldMat[6])
                    val sz = kotlin.math.sqrt(worldMat[8] * worldMat[8] + worldMat[9] * worldMat[9] + worldMat[10] * worldMat[10])
                    val localBox = CoachV2BoundsNormalizer.computeExpandedLocalBox(
                        worldScaleX = sx,
                        worldScaleY = sy,
                        worldScaleZ = sz,
                        headWorldX = headWorldX,
                        headWorldZ = headWorldZ,
                        headTopWorldY = headTopWorldY
                    )
                    if (localBox != null) {
                        val box = com.google.android.filament.Box(
                            localBox.centerX, localBox.centerY, localBox.centerZ,
                            localBox.halfExtentX, localBox.halfExtentY, localBox.halfExtentZ
                        )
                        runCatching {
                            rm.setAxisAlignedBoundingBox(inst, box)
                            appliedExpandedBox = box
                            logI(
                                "culling",
                                "Normalized renderable AABB ent=$ent worldScale=($sx,$sy,$sz) " +
                                    "localCenter=(${localBox.centerX},${localBox.centerY},${localBox.centerZ}) " +
                                    "localHalf=(${localBox.halfExtentX},${localBox.halfExtentY},${localBox.halfExtentZ}) " +
                                    "cullingEnabled=${rm.isCullingEnabled(inst)}"
                            )
                        }.onFailure { err ->
                            runCatching { Log.w(CoachV2Spec.LOG_TAG, "[culling] setAxisAlignedBoundingBox failed: ${err.message}") }
                        }
                    }
                }
            }
        }
    }

    fun updateFrame(frame: CoachV2Frame) { currentFrame = frame }
    fun resume() { resumed = true; if (!destroyed && !failed) { lastFrameNs = 0L; scheduleNextFrame() } }
    fun pause() { resumed = false; choreographer?.removeFrameCallback(this) }

    override fun doFrame(frameTimeNanos: Long) {
        if (destroyed || failed || !resumed) return
        scheduleNextFrame()
        val minIntervalMs = com.example.config.RemoteAppConfigStore.effectiveAvatarFrameIntervalMs()
        if (lastFrameNs != 0L && (frameTimeNanos - lastFrameNs) < minIntervalMs * 1_000_000L) return
        if (animStartNs == 0L) animStartNs = frameTimeNanos
        if (fpsStartNs == 0L) fpsStartNs = frameTimeNanos
        lastFrameNs = frameTimeNanos

        val eng = engine ?: return
        val ren = renderer ?: return
        val vw = view ?: return
        val sc = swapChain ?: return
        val helper = uiHelper ?: return
        val a = asset ?: return
        if (!helper.isReadyToRender || surfW <= 0 || surfH <= 0) {
            skippedReadyTicks++
            if (skippedReadyTicks == 90) {
                runCatching {
                    Log.w(
                        CoachV2Spec.LOG_TAG,
                        "[render] Waiting for surface ready (ready=${helper.isReadyToRender} " +
                            "swapChain=true surf=${surfW}x${surfH} resumed=$resumed)"
                    )
                }
            }
            return
        }
        skippedReadyTicks = 0

        try {
            val tSec = ((frameTimeNanos - animStartNs) / 1_000_000_000.0).toFloat()
            val f = currentFrame
            val animator = a.instance.animator
            val ci = resolveClipIndex(f.pose.clipName)
            if (ci != null) {
                animator.applyAnimation(ci, tSec % animator.getAnimationDuration(ci).coerceAtLeast(0.01f))
            }

            val tm = eng.transformManager
            if (ci != null && lockHipsRootMotion && hipsEntity != 0) {
                val hipsInst = tm.getInstance(hipsEntity)
                if (hipsInst != 0) {
                    tm.getTransform(hipsInst, animScratch)
                    if (CoachV2BoundsNormalizer.areAllFinite(animScratch) &&
                        CoachV2BoundsNormalizer.areAllFinite(hipsBase)
                    ) {
                        // Pin horizontal root drift (e.g., Agree_Gesture lunges +22cm forward / 21cm sideways)
                        // while allowing subtle vertical breathing bounded tightly around the rest Hips height.
                        animScratch[12] = hipsBase[12]
                        animScratch[14] = hipsBase[14]
                        val baseY = hipsBase[13]
                        val spanY = abs(baseY) * 0.06f
                        animScratch[13] = animScratch[13].coerceIn(min(baseY - spanY, baseY + spanY), max(baseY - spanY, baseY + spanY))
                        tm.setTransform(hipsInst, animScratch)
                    }
                }
            }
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
                if (framesRendered == 1L) {
                    val visCount = runCatching { vw.visibleRenderableCount }.getOrDefault(-1)
                    logI(
                        "render",
                        "First frame rendered surf=${surfW}x${surfH} visibleRenderables=$visCount/$renderableCount " +
                            "clip=${f.pose.clipName} resolvedClip=$ci cullingDisabled=$frustumCullingDisabled " +
                            "viewCulling=${vw.isFrustumCullingEnabled} expandedBox=${appliedExpandedBox != null} " +
                            "camEye=(${camEye.joinToString(",")}) camTarget=(${camTarget.joinToString(",")})"
                    )
                    if (visCount == 0 && !visibilityRecoveryAttempted) {
                        visibilityRecoveryAttempted = true
                        runCatching {
                            Log.w(
                                CoachV2Spec.LOG_TAG,
                                "[render] 0 visible renderables on frame 1; re-applying culling/AABB/layer overrides"
                            )
                        }
                        val rm = eng.renderableManager
                        val renderables = linkedSetOf<Int>().apply {
                            a.renderableEntities.forEach { add(it) }
                            a.entities.forEach { if (rm.getInstance(it) != 0) add(it) }
                        }
                        applyVisibilityOverrides(
                            rm = rm,
                            tm = tm,
                            renderableEntities = renderables,
                            headWorldX = portraitHeadPos[0],
                            headWorldZ = portraitHeadPos[2],
                            headTopWorldY = portraitHeadTopPos?.get(1) ?: 1.75f
                        )
                    }
                }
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

    private fun readCachedWorldPos(tm: TransformManager, ent: Int): FloatArray? {
        if (ent == 0) return null
        val inst = tm.getInstance(ent)
        if (inst == 0) return null
        tm.getWorldTransform(inst, worldScratch)
        return floatArrayOf(worldScratch[12], worldScratch[13], worldScratch[14])
    }

    private fun readExactWorldPos(tm: TransformManager, ent: Int): FloatArray? {
        if (ent == 0) return null
        if (!computeExactWorldMatrix(tm, ent, worldScratch)) return null
        return floatArrayOf(worldScratch[12], worldScratch[13], worldScratch[14])
    }

    /**
     * Computes an entity's world matrix strictly by multiplying local transforms top-down across
     * the `TransformManager` parent chain, avoiding stale/unflushed cached world transforms.
     */
    private fun computeExactWorldMatrix(tm: TransformManager, ent: Int, outWorld: FloatArray): Boolean {
        val chain = ArrayList<FloatArray>(16)
        var curEnt = ent
        var depth = 0
        while (curEnt != 0 && depth < 64) {
            val inst = tm.getInstance(curEnt)
            if (inst == 0) break
            val local = FloatArray(16)
            tm.getTransform(inst, local)
            chain.add(local)
            curEnt = tm.getParent(inst)
            depth++
        }
        if (chain.isEmpty()) return false
        Matrix.setIdentityM(outWorld, 0)
        val tmp = FloatArray(16)
        for (i in chain.size - 1 downTo 0) {
            Matrix.multiplyMM(tmp, 0, outWorld, 0, chain[i], 0)
            System.arraycopy(tmp, 0, outWorld, 0, 16)
        }
        return CoachV2BoundsNormalizer.areAllFinite(outWorld)
    }

    private fun applyPortraitCamera(aspect: Double) {
        val safeAspect = aspect.coerceAtLeast(0.35)
        val camOvr = glbOverrides?.takeIf { it.hasNonIdentityCamera() }
        val fovOverride = camOvr?.cameraFovDeg?.toDouble()?.coerceIn(20.0, 60.0)
        val targetYOffset = camOvr?.cameraTargetYOffset?.toDouble()?.coerceIn(-1.0, 1.0) ?: 0.0
        val distScale = camOvr?.cameraDistanceScale?.toDouble()?.coerceIn(0.6, 2.0) ?: 1.0
        if (hasSkeletonPortraitFraming) {
            val framing = CoachV2PortraitFramer.computeFromSkeleton(
                headPos = portraitHeadPos,
                headTopPos = portraitHeadTopPos,
                shoulderY = portraitShoulderY,
                facingDir = portraitFacingDir,
                aspect = safeAspect,
                fovVerticalDeg = fovOverride ?: 34.0
            )
            camFovDeg = framing.fovVerticalDeg
            val dx = framing.eyeX - framing.targetX
            val dz = framing.eyeZ - framing.targetZ
            val dy = framing.eyeY - framing.targetY
            val adjTargetY = framing.targetY + targetYOffset
            camTarget = doubleArrayOf(framing.targetX, adjTargetY, framing.targetZ)
            camEye = doubleArrayOf(framing.targetX + dx * distScale, adjTargetY + dy * distScale, framing.targetZ + dz * distScale)
            camera?.setProjection(framing.fovVerticalDeg, safeAspect, framing.nearPlane, framing.farPlane, Camera.Fov.VERTICAL)
        } else {
            camera?.setProjection(fovOverride ?: camFovDeg, safeAspect, 0.05, 18.0, Camera.Fov.VERTICAL)
        }
        camera?.lookAt(camEye[0], camEye[1], camEye[2], camTarget[0], camTarget[1], camTarget[2], 0.0, 1.0, 0.0)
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
        if (CoachV2BoundsNormalizer.areAllFinite(mulScratch)) {
            tm.setTransform(inst, mulScratch)
        }
    }

    private fun resolveClipIndex(requested: String): Int? {
        clipIndex[requested]?.let { return it }
        // Friendly fallbacks for Meshy Auto-Rig clips (explicitly avoiding Stand_Talking_Angry).
        val candidates = when (requested) {
            CoachV2Pose.CLIP_TALK_CALM,
            CoachV2Pose.CLIP_TALK_ENCOURAGING,
            CoachV2Pose.CLIP_NOD_WARM -> listOf("Agree_Gesture", "Idle_9")
            else -> listOf("Idle_9")
        }
        candidates.forEach { name -> clipIndex[name]?.let { return it } }
        return clipIndex[CoachV2Pose.CLIP_IDLE_LISTEN]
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
                error = errorMsg,
                loadedAssetPath = loadedAssetPath,
                fallbackReason = fallbackReason
            )
        )
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true; resumed = false
        attachedView = null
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
