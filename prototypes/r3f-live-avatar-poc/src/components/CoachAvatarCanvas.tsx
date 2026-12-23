import React, { useEffect, useMemo, useRef } from 'react';
import { Canvas, useFrame, useThree } from '@react-three/fiber';
import { OrbitControls, useGLTF } from '@react-three/drei';
import * as THREE from 'three';
import {
  AvatarStateController,
  BlendshapeFrame,
  CoachAvatarState,
  SILENT_LIP_SYNC
} from '../avatar/avatarStateMachine';
import { buildMorphRegistry, GlbRigReport, inspectLoadedGlb } from '../avatar/rigInspector';
import { SingleContextAudioPlaybackEngine } from '../audio/playbackEngine';

export interface RendererDiagnostics {
  renderer: string;
  vendor: string;
  webglVersion: string;
  fps: number;
  avgFps: number;
  minFps: number | null;
  frameDrops: number;
  jsHeapUsedMb: number | null;
  jsHeapTotalMb: number | null;
  initialDisplayMs: number | null;
  contextLost: boolean;
  contextLossCount: number;
  lastBlendshapes: BlendshapeFrame;
  activeClip: string;
}

interface CoachAvatarCanvasProps {
  glbUrl: string;
  avatarState: CoachAvatarState;
  manualBlinkNonce: number;
  manualMouthOpen: boolean;
  resetPerfNonce?: number;
  playbackEngine: SingleContextAudioPlaybackEngine;
  onRigReport: (report: GlbRigReport) => void;
  onDiagnostics: (diag: RendererDiagnostics) => void;
  onError: (message: string) => void;
}

class CanvasErrorBoundary extends React.Component<
  { children: React.ReactNode; onError: (msg: string) => void },
  { error: string | null }
> {
  constructor(props: { children: React.ReactNode; onError: (msg: string) => void }) {
    super(props);
    this.state = { error: null };
  }

  static getDerivedStateFromError(err: Error) {
    return { error: err?.message || 'Unknown 3D rendering error.' };
  }

  componentDidCatch(err: Error) {
    this.props.onError(err?.message || 'Unknown 3D rendering error.');
  }

  render() {
    if (this.state.error) {
      return (
        <div className="avatar-error" role="alert">
          <strong>3D Renderer Error</strong>
          <p>{this.state.error}</p>
        </div>
      );
    }
    return this.props.children;
  }
}

interface CoachModelProps {
  glbUrl: string;
  avatarState: CoachAvatarState;
  manualBlinkNonce: number;
  manualMouthOpen: boolean;
  resetPerfNonce?: number;
  playbackEngine: SingleContextAudioPlaybackEngine;
  onRigReport: (report: GlbRigReport) => void;
  onDiagnostics: (diag: RendererDiagnostics) => void;
}

function CoachModel({
  glbUrl,
  avatarState,
  manualBlinkNonce,
  manualMouthOpen,
  resetPerfNonce = 0,
  playbackEngine,
  onRigReport,
  onDiagnostics
}: CoachModelProps) {
  const gltf = useGLTF(glbUrl);
  const { gl, camera, size } = useThree();
  const groupRef = useRef<THREE.Group>(null);
  const mixerRef = useRef<THREE.AnimationMixer | null>(null);
  const actionsRef = useRef<Map<string, THREE.AnimationAction>>(new Map());
  const activeClipRef = useRef<string>('idle_listen');
  const controllerRef = useRef(new AvatarStateController());
  const headBoneRef = useRef<THREE.Object3D | null>(null);
  const headBaseQuatRef = useRef<THREE.Quaternion | null>(null);
  const eulerScratch = useMemo(() => new THREE.Euler(0, 0, 0, 'YXZ'), []);
  const quatScratch = useMemo(() => new THREE.Quaternion(), []);
  const elapsedRef = useRef(0);
  const mountTimeRef = useRef(performance.now());
  const initialReportedRef = useRef(false);
  const fpsFramesRef = useRef(0);
  const fpsLastSampleRef = useRef(performance.now());
  const currentFpsRef = useRef(0);
  const totalFramesRef = useRef(0);
  const perfStartTimeRef = useRef(performance.now());
  const minFpsRef = useRef<number | null>(null);
  const frameDropsRef = useRef(0);
  const diagTickRef = useRef(0);
  const glInfoRef = useRef({ renderer: 'unknown', vendor: 'unknown', webglVersion: 'unknown' });
  const contextLostRef = useRef(false);
  const contextLossCountRef = useRef(0);

  const morphRegistry = useMemo(() => buildMorphRegistry(gltf.scene), [gltf.scene]);

  // Capture rig report, bone references, animation actions, and clean up on unmount.
  useEffect(() => {
    const report = inspectLoadedGlb(gltf.scene, gltf.animations);
    onRigReport(report);

    const head = gltf.scene.getObjectByName('Head') ?? null;
    headBoneRef.current = head;
    headBaseQuatRef.current = head ? head.quaternion.clone() : null;

    const mixer = new THREE.AnimationMixer(gltf.scene);
    mixerRef.current = mixer;
    const actions = new Map<string, THREE.AnimationAction>();
    for (const clip of gltf.animations) {
      const action = mixer.clipAction(clip);
      action.play();
      action.setEffectiveWeight(clip.name === 'idle_listen' ? 1 : 0);
      actions.set(clip.name, action);
    }
    actionsRef.current = actions;
    activeClipRef.current = actions.has('idle_listen') ? 'idle_listen' : (gltf.animations[0]?.name ?? 'none');

    // WebGL renderer debug info & context-loss handler
    const ctx = gl.getContext();
    const dbg = ctx.getExtension('WEBGL_debug_renderer_info');
    glInfoRef.current = {
      renderer: dbg ? String(ctx.getParameter(dbg.UNMASKED_RENDERER_WEBGL)) : String(ctx.getParameter(ctx.RENDERER)),
      vendor: dbg ? String(ctx.getParameter(dbg.UNMASKED_VENDOR_WEBGL)) : String(ctx.getParameter(ctx.VENDOR)),
      webglVersion: String(ctx.getParameter(ctx.VERSION))
    };

    const canvas = gl.domElement;
    const onLost = (e: Event) => {
      e.preventDefault();
      contextLostRef.current = true;
      contextLossCountRef.current += 1;
    };
    const onRestored = () => {
      contextLostRef.current = false;
    };
    canvas.addEventListener('webglcontextlost', onLost);
    canvas.addEventListener('webglcontextrestored', onRestored);

    return () => {
      canvas.removeEventListener('webglcontextlost', onLost);
      canvas.removeEventListener('webglcontextrestored', onRestored);
      mixer.stopAllAction();
      mixer.uncacheRoot(gltf.scene);
      morphRegistry.resetAll();
      if (head && headBaseQuatRef.current) {
        head.quaternion.copy(headBaseQuatRef.current);
      }
      actionsRef.current.clear();
      mixerRef.current = null;
    };
  }, [gltf, gl, morphRegistry, onRigReport]);

  // Responsive bust framing on desktop and mobile viewports
  useEffect(() => {
    const isPortrait = size.width < size.height;
    const camZ = isPortrait ? 1.52 : 1.24;
    const focusY = 0.66;
    camera.position.set(0, 0.72, camZ);
    camera.lookAt(0, focusY, 0);
    camera.updateProjectionMatrix();
  }, [camera, size.width, size.height]);

  // Trigger manual Stage 1 blink pulse
  useEffect(() => {
    if (manualBlinkNonce > 0) {
      controllerRef.current.triggerBlinkNow(elapsedRef.current);
      diagTickRef.current = 1.0;
    }
  }, [manualBlinkNonce]);

  // Reset FPS / frame drop counters for clean Stage 2 & Stage 6 benchmark sessions
  useEffect(() => {
    if (resetPerfNonce > 0) {
      totalFramesRef.current = 0;
      perfStartTimeRef.current = performance.now();
      minFpsRef.current = null;
      frameDropsRef.current = 0;
      fpsFramesRef.current = 0;
      fpsLastSampleRef.current = performance.now();
    }
  }, [resetPerfNonce]);

  useFrame((_, rawDelta) => {
    const dt = Math.min(0.1, Math.max(0.001, rawDelta));
    elapsedRef.current += dt;

    // 1. Sample real-time acoustic lip-sync from the shared single AudioContext
    const isAudioPlaying = playbackEngine.isPlaying();
    const lipSync = isAudioPlaying ? playbackEngine.sampleLipSync() : SILENT_LIP_SYNC;

    // 2. Advance deterministic facial state machine
    const out = controllerRef.current.step({
      state: avatarState,
      lipSync,
      isAudioAudiblyPlaying: isAudioPlaying,
      elapsedSec: elapsedRef.current,
      dtSec: dt,
      manualMouthOpen
    });

    // Mark exact animation-frame closure after an audio interrupt
    if (out.mouthClosed) {
      playbackEngine.markMouthClosedAfterInterrupt();
    }

    // 3. Apply all discovered facial morph target weights
    const bs = out.blendshapes;
    morphRegistry.setWeight('jawOpen', bs.jawOpen);
    morphRegistry.setWeight('mouthFunnel', bs.mouthFunnel);
    morphRegistry.setWeight('mouthSpread', bs.mouthSpread);
    morphRegistry.setWeight('mouthClose', bs.mouthClose);
    morphRegistry.setWeight('mouthSmile', bs.mouthSmile);
    morphRegistry.setWeight('eyeBlinkLeft', bs.eyeBlinkLeft);
    morphRegistry.setWeight('eyeBlinkRight', bs.eyeBlinkRight);
    morphRegistry.setWeight('browInnerUp', bs.browInnerUp);
    morphRegistry.setWeight('browOuterUp', bs.browOuterUp);

    // 4. Cross-fade skeletal clip & advance AnimationMixer
    const mixer = mixerRef.current;
    if (mixer) {
      const targetClip = actionsRef.current.has(out.pose.activeClip)
        ? out.pose.activeClip
        : activeClipRef.current;
      activeClipRef.current = targetClip;
      const blendRate = 1 - Math.exp(-8 * dt);
      for (const [name, action] of actionsRef.current.entries()) {
        const w = action.getEffectiveWeight();
        const goal = name === targetClip ? 1 : 0;
        action.setEffectiveWeight(w + (goal - w) * blendRate);
      }
      mixer.update(dt);
    }

    // 5. Apply subtle procedural head motion on top of animated Head bone
    const head = headBoneRef.current;
    if (head) {
      eulerScratch.set(out.pose.pitchRad, out.pose.yawRad, out.pose.rollRad);
      quatScratch.setFromEuler(eulerScratch);
      head.quaternion.multiply(quatScratch);
    }

    // 6. FPS, frame drops, memory & initial display time telemetry
    fpsFramesRef.current += 1;
    totalFramesRef.current += 1;
    if (rawDelta > 0.04 && initialReportedRef.current) {
      frameDropsRef.current += 1;
    }
    const now = performance.now();
    const span = now - fpsLastSampleRef.current;
    if (span >= 500) {
      const sampledFps = Math.round((fpsFramesRef.current * 1000) / span);
      currentFpsRef.current = sampledFps;
      if (initialReportedRef.current && sampledFps > 0) {
        minFpsRef.current = minFpsRef.current === null ? sampledFps : Math.min(minFpsRef.current, sampledFps);
      }
      fpsFramesRef.current = 0;
      fpsLastSampleRef.current = now;
    }

    diagTickRef.current += dt;
    const isBlinking = bs.eyeBlinkLeft > 0.05;
    if (!initialReportedRef.current || diagTickRef.current >= 0.12 || isBlinking) {
      const initialDisplayMs = initialReportedRef.current
        ? null
        : Math.round(now - mountTimeRef.current);
      const avgSpanSec = Math.max(0.001, (now - perfStartTimeRef.current) / 1000);
      const avgFps = Math.round(totalFramesRef.current / avgSpanSec);
      const perfMem = (performance as unknown as { memory?: { usedJSHeapSize: number; totalJSHeapSize: number } }).memory;
      initialReportedRef.current = true;
      diagTickRef.current = 0;
      onDiagnostics({
        renderer: glInfoRef.current.renderer,
        vendor: glInfoRef.current.vendor,
        webglVersion: glInfoRef.current.webglVersion,
        fps: currentFpsRef.current,
        avgFps,
        minFps: minFpsRef.current,
        frameDrops: frameDropsRef.current,
        jsHeapUsedMb: perfMem ? Math.round((perfMem.usedJSHeapSize / 1024 / 1024) * 10) / 10 : null,
        jsHeapTotalMb: perfMem ? Math.round((perfMem.totalJSHeapSize / 1024 / 1024) * 10) / 10 : null,
        initialDisplayMs,
        contextLost: contextLostRef.current,
        contextLossCount: contextLossCountRef.current,
        lastBlendshapes: bs,
        activeClip: activeClipRef.current
      });
    }
  });

  return (
    <group ref={groupRef}>
      <primitive object={gltf.scene} />
    </group>
  );
}

export function CoachAvatarCanvas(props: CoachAvatarCanvasProps) {
  return (
    <CanvasErrorBoundary onError={props.onError}>
      <Canvas
        dpr={[1, 2]}
        camera={{ fov: 36, near: 0.05, far: 20, position: [0, 0.72, 1.24] }}
        gl={{ antialias: true, powerPreference: 'default' }}
        onCreated={({ gl }) => {
          gl.toneMapping = THREE.ACESFilmicToneMapping;
          gl.toneMappingExposure = 1.08;
        }}
      >
        <color attach="background" args={['#e6f4f1']} />
        <hemisphereLight args={['#ffffff', '#b8ded8', 1.25]} />
        <directionalLight position={[-1.4, 2.2, 2.6]} intensity={2.1} color="#fff5e6" />
        <directionalLight position={[1.8, 1.0, 1.8]} intensity={0.9} color="#dff3ff" />
        <React.Suspense fallback={null}>
          <CoachModel
            glbUrl={props.glbUrl}
            avatarState={props.avatarState}
            manualBlinkNonce={props.manualBlinkNonce}
            manualMouthOpen={props.manualMouthOpen}
            resetPerfNonce={props.resetPerfNonce}
            playbackEngine={props.playbackEngine}
            onRigReport={props.onRigReport}
            onDiagnostics={props.onDiagnostics}
          />
        </React.Suspense>
        <OrbitControls
          target={[0, 0.66, 0]}
          enablePan={false}
          enableZoom={false}
          minPolarAngle={Math.PI * 0.38}
          maxPolarAngle={Math.PI * 0.56}
          minAzimuthAngle={-0.38}
          maxAzimuthAngle={0.38}
        />
      </Canvas>
    </CanvasErrorBoundary>
  );
}
