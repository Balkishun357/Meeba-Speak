import { describe, it, expect } from 'vitest';
import * as THREE from 'three';
import { inspectLoadedGlb, buildMorphRegistry } from '../avatar/rigInspector';
import {
  AvatarStateController,
  SILENT_LIP_SYNC,
  type LipSyncTarget
} from '../avatar/avatarStateMachine';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

function makeCoachTestScene(): THREE.Group {
  const root = new THREE.Group();
  root.name = 'AICoachRoot';

  const headBone = new THREE.Bone();
  headBone.name = 'Head';
  root.add(headBone);

  const spineBone = new THREE.Bone();
  spineBone.name = 'Spine';
  root.add(spineBone);

  const faceGeo = new THREE.BoxGeometry(0.4, 0.4, 0.4);
  const posAttr = faceGeo.getAttribute('position');
  const dummyMorph = new Float32Array(posAttr.count * 3);
  const morphNames = [
    'jawOpen',
    'mouthFunnel',
    'mouthSpread',
    'mouthClose',
    'mouthSmile',
    'eyeBlinkLeft',
    'eyeBlinkRight',
    'browInnerUp',
    'browOuterUp'
  ];
  faceGeo.morphAttributes.position = morphNames.map(
    () => new THREE.Float32BufferAttribute(dummyMorph.slice(), 3)
  );

  const faceMat = new THREE.MeshStandardMaterial({ color: 0x2ec4b6 });
  const faceMesh = new THREE.Mesh(faceGeo, faceMat);
  faceMesh.name = 'AICoachFace';
  faceMesh.morphTargetDictionary = Object.fromEntries(morphNames.map((n, i) => [n, i]));
  faceMesh.morphTargetInfluences = morphNames.map(() => 0);
  root.add(faceMesh);

  const bodyGeo = new THREE.BoxGeometry(0.5, 0.9, 0.3);
  const bodyMesh = new THREE.Mesh(bodyGeo, new THREE.MeshStandardMaterial({ color: 0x0f766e }));
  bodyMesh.name = 'AICoachBody';
  bodyMesh.position.set(0, -0.65, 0);
  root.add(bodyMesh);

  return root;
}

describe('GLB asset binary integrity & rigInspector', () => {
  it('verifies public/avatars/ai_coach.glb is a valid GLB v2 binary with expected rig metadata', () => {
    const glbPath = resolve(process.cwd(), 'public/avatars/ai_coach.glb');
    const buf = readFileSync(glbPath);
    expect(buf.byteLength).toBeGreaterThan(100_000);

    // GLB header: magic 'glTF' (0x46546C67), version 2, declared length
    const view = new DataView(buf.buffer, buf.byteOffset, buf.byteLength);
    expect(view.getUint32(0, true)).toBe(0x46546c67);
    expect(view.getUint32(4, true)).toBe(2);
    expect(view.getUint32(8, true)).toBe(buf.byteLength);

    // Chunk 0 must be JSON (0x4E4F534A)
    const jsonChunkLen = view.getUint32(12, true);
    const jsonChunkType = view.getUint32(16, true);
    expect(jsonChunkType).toBe(0x4e4f534a);
    const jsonStr = new TextDecoder().decode(buf.subarray(20, 20 + jsonChunkLen));
    const gltf = JSON.parse(jsonStr) as {
      asset?: { version?: string };
      meshes?: Array<{ name?: string; extras?: { targetNames?: string[] } }>;
      animations?: Array<{ name?: string }>;
      nodes?: Array<{ name?: string }>;
    };

    expect(gltf.asset?.version).toBe('2.0');
    const meshNames = (gltf.meshes ?? []).map((m) => m.name);
    expect(meshNames).toContain('AICoachFace');
    expect(meshNames).toContain('AICoachBody');

    const animNames = (gltf.animations ?? []).map((a) => a.name);
    expect(animNames).toContain('idle_listen');
    expect(animNames).toContain('talk_calm');
    expect(animNames).toContain('think_brief');
    expect(animNames).toContain('encouraging');
    expect(animNames).toContain('nod_warm');

    const faceMesh = (gltf.meshes ?? []).find((m) => m.name === 'AICoachFace');
    const targets = faceMesh?.extras?.targetNames ?? [];
    expect(targets).toEqual(
      expect.arrayContaining([
        'jawOpen',
        'mouthFunnel',
        'mouthSpread',
        'mouthClose',
        'mouthSmile',
        'eyeBlinkLeft',
        'eyeBlinkRight',
        'browInnerUp',
        'browOuterUp'
      ])
    );
  });

  it('rejects null or undefined GLB scene cleanly', () => {
    const nullReport = inspectLoadedGlb(null);
    expect(nullReport.valid).toBe(false);
    expect(nullReport.errors.length).toBeGreaterThan(0);

    const undefReport = inspectLoadedGlb(undefined);
    expect(undefReport.valid).toBe(false);
    expect(undefReport.meshCount).toBe(0);
  });

  it('rejects empty scene without renderable meshes', () => {
    const empty = new THREE.Group();
    const report = inspectLoadedGlb(empty);
    expect(report.valid).toBe(false);
    expect(report.errors.some((e) => e.includes('no renderable mesh'))).toBe(true);
    expect(report.boundingBox).toBeNull();
  });

  it('warns when a mesh lacks facial morph targets', () => {
    const group = new THREE.Group();
    group.add(new THREE.Mesh(new THREE.BoxGeometry(1, 1, 1), new THREE.MeshStandardMaterial()));
    const report = inspectLoadedGlb(group);
    expect(report.valid).toBe(true);
    expect(report.warnings.some((w) => w.includes('No facial morph targets'))).toBe(true);
    expect(report.warnings.some((w) => w.includes('jawOpen'))).toBe(true);
    expect(report.warnings.some((w) => w.includes('eye blink'))).toBe(true);
  });

  it('discovers meshes, bones, clips, morph targets, and bounding box on valid rig', () => {
    const scene = makeCoachTestScene();
    const clip = new THREE.AnimationClip('talk_calm', 1.5, []);
    const report = inspectLoadedGlb(scene, [clip]);

    expect(report.valid).toBe(true);
    expect(report.errors).toEqual([]);
    expect(report.warnings).toEqual([]);
    expect(report.meshCount).toBe(2);
    expect(report.vertexCount).toBeGreaterThan(0);
    expect(report.triangleCount).toBeGreaterThan(0);
    expect(report.boneNames).toEqual(expect.arrayContaining(['Head', 'Spine']));
    expect(report.jawControls).toEqual(['jawOpen']);
    expect(report.eyeBlinkControls).toEqual(expect.arrayContaining(['eyeBlinkLeft', 'eyeBlinkRight']));
    expect(report.mouthControls.length).toBeGreaterThanOrEqual(4);
    expect(report.browControls.length).toBe(2);
    expect(report.animationClips).toEqual([{ name: 'talk_calm', durationSec: 1.5, tracks: 0 }]);
    expect(report.boundingBox).not.toBeNull();
  });
});

describe('buildMorphRegistry', () => {
  it('registers morph targets across meshes, clamps weights to [0,1], and resets all', () => {
    const scene = makeCoachTestScene();
    const registry = buildMorphRegistry(scene);
    expect(registry.allNames).toHaveLength(9);

    registry.setWeight('jawOpen', 1.8);
    registry.setWeight('mouthFunnel', -0.5);
    registry.setWeight('mouthSpread', Number.NaN);
    registry.setWeight('nonexistentMorph', 0.5);

    const faceMesh = scene.getObjectByName('AICoachFace') as THREE.Mesh;
    expect(faceMesh.morphTargetInfluences?.[0]).toBe(1);
    expect(faceMesh.morphTargetInfluences?.[1]).toBe(0);
    expect(faceMesh.morphTargetInfluences?.[2]).toBe(0);

    registry.resetAll();
    expect(faceMesh.morphTargetInfluences?.every((w) => w === 0)).toBe(true);
  });
});

describe('AvatarStateController', () => {
  const voicedLipSync: LipSyncTarget = {
    jawOpen: 0.72,
    mouthFunnel: 0.25,
    mouthSpread: 0.35,
    mouthClose: 0.05,
    isVoiced: true,
    rms: 0.68
  };

  it('keeps mouth closed in idle, listening, and thinking states', () => {
    const ctrl = new AvatarStateController();
    for (const state of ['idle', 'listening', 'thinking'] as const) {
      const out = ctrl.step({
        state,
        lipSync: voicedLipSync,
        isAudioAudiblyPlaying: false,
        elapsedSec: 0.5,
        dtSec: 0.016
      });
      expect(out.mouthClosed).toBe(true);
      expect(out.blendshapes.jawOpen).toBe(0);
    }
  });

  it('never fakes speaking animation when isAudioAudiblyPlaying is false', () => {
    const ctrl = new AvatarStateController();
    const out = ctrl.step({
      state: 'speaking',
      lipSync: voicedLipSync,
      isAudioAudiblyPlaying: false,
      elapsedSec: 1.0,
      dtSec: 0.016
    });
    expect(out.state).toBe('listening');
    expect(out.mouthClosed).toBe(true);
    expect(out.blendshapes.jawOpen).toBe(0);
    expect(out.pose.activeClip).toBe('idle_listen');
  });

  it('opens mouth smoothly when speaking with audible voiced audio', () => {
    const ctrl = new AvatarStateController();
    let last = ctrl.step({
      state: 'speaking',
      lipSync: voicedLipSync,
      isAudioAudiblyPlaying: true,
      elapsedSec: 0.2,
      dtSec: 0.016
    });
    for (let i = 1; i < 12; i++) {
      last = ctrl.step({
        state: 'speaking',
        lipSync: voicedLipSync,
        isAudioAudiblyPlaying: true,
        elapsedSec: 0.2 + i * 0.016,
        dtSec: 0.016
      });
    }
    expect(last.state).toBe('speaking');
    expect(last.mouthClosed).toBe(false);
    expect(last.blendshapes.jawOpen).toBeGreaterThan(0.5);
    expect(last.pose.activeClip).toBe('talk_calm');
  });

  it('snaps mouth closed in a single frame on interrupted, error, and disconnected', () => {
    for (const stopState of ['interrupted', 'error', 'disconnected'] as const) {
      const ctrl = new AvatarStateController();
      for (let i = 0; i < 10; i++) {
        ctrl.step({
          state: 'speaking',
          lipSync: voicedLipSync,
          isAudioAudiblyPlaying: true,
          elapsedSec: i * 0.016,
          dtSec: 0.016
        });
      }
      const after = ctrl.step({
        state: stopState,
        lipSync: voicedLipSync,
        isAudioAudiblyPlaying: false,
        elapsedSec: 0.2,
        dtSec: 0.016
      });
      expect(after.blendshapes.jawOpen).toBe(0);
      expect(after.blendshapes.mouthFunnel).toBe(0);
      expect(after.blendshapes.mouthSpread).toBe(0);
      expect(after.mouthClosed).toBe(true);
    }
  });

  it('supports natural blink pulse and manual Stage 1 mouth open toggle', () => {
    const ctrl = new AvatarStateController();
    ctrl.triggerBlinkNow(1.0);
    const midBlink = ctrl.step({
      state: 'idle',
      lipSync: SILENT_LIP_SYNC,
      isAudioAudiblyPlaying: false,
      elapsedSec: 1.08,
      dtSec: 0.016
    });
    expect(midBlink.blendshapes.eyeBlinkLeft).toBeGreaterThan(0.8);
    expect(midBlink.blendshapes.eyeBlinkRight).toBeGreaterThan(0.8);

    const endBlink = ctrl.step({
      state: 'idle',
      lipSync: SILENT_LIP_SYNC,
      isAudioAudiblyPlaying: false,
      elapsedSec: 1.25,
      dtSec: 0.016
    });
    expect(endBlink.blendshapes.eyeBlinkLeft).toBe(0);

    let manual = ctrl.step({
      state: 'idle',
      lipSync: SILENT_LIP_SYNC,
      isAudioAudiblyPlaying: false,
      elapsedSec: 1.3,
      dtSec: 0.05,
      manualMouthOpen: true
    });
    for (let i = 0; i < 6; i++) {
      manual = ctrl.step({
        state: 'idle',
        lipSync: SILENT_LIP_SYNC,
        isAudioAudiblyPlaying: false,
        elapsedSec: 1.35 + i * 0.05,
        dtSec: 0.05,
        manualMouthOpen: true
      });
    }
    expect(manual.mouthClosed).toBe(false);
    expect(manual.blendshapes.jawOpen).toBeGreaterThan(0.6);
  });

  it('selects think_brief clip during thinking state', () => {
    const ctrl = new AvatarStateController();
    const out = ctrl.step({
      state: 'thinking',
      lipSync: SILENT_LIP_SYNC,
      isAudioAudiblyPlaying: false,
      elapsedSec: 0.3,
      dtSec: 0.016
    });
    expect(out.pose.activeClip).toBe('think_brief');
    expect(out.blendshapes.browInnerUp).toBeGreaterThan(0);
  });
});
