import * as THREE from 'three';

export interface MorphTargetBinding {
  name: string;
  mesh: THREE.Mesh;
  index: number;
}

export interface GlbRigReport {
  valid: boolean;
  errors: string[];
  warnings: string[];
  meshCount: number;
  vertexCount: number;
  triangleCount: number;
  materialCount: number;
  textureCount: number;
  boneNames: string[];
  morphTargetNames: string[];
  jawControls: string[];
  mouthControls: string[];
  eyeBlinkControls: string[];
  browControls: string[];
  animationClips: Array<{ name: string; durationSec: number; tracks: number }>;
  boundingBox: {
    min: [number, number, number];
    max: [number, number, number];
    center: [number, number, number];
    size: [number, number, number];
  } | null;
}

export interface MorphRegistry {
  byName: Map<string, MorphTargetBinding[]>;
  allNames: string[];
  setWeight: (name: string, weight: number) => void;
  resetAll: () => void;
}

const JAW_KEYS = ['jawopen', 'jaw_open', 'jaw'];
const MOUTH_KEYS = ['mouthfunnel', 'mouthspread', 'mouthclose', 'mouthsmile', 'mouthpucker', 'mouth'];
const BLINK_KEYS = ['eyeblinkleft', 'eyeblinkright', 'blink', 'eyeblink'];
const BROW_KEYS = ['browinnerup', 'browouterup', 'brow'];

export function buildMorphRegistry(root: THREE.Object3D): MorphRegistry {
  const byName = new Map<string, MorphTargetBinding[]>();

  root.traverse((obj) => {
    const mesh = obj as THREE.Mesh;
    if (!mesh.isMesh || !mesh.morphTargetDictionary || !mesh.morphTargetInfluences) {
      return;
    }
    const dict = mesh.morphTargetDictionary;
    for (const [name, index] of Object.entries(dict)) {
      if (index < 0 || index >= mesh.morphTargetInfluences.length) continue;
      const list = byName.get(name) ?? [];
      list.push({ name, mesh, index });
      byName.set(name, list);
    }
  });

  const allNames = Array.from(byName.keys());

  const setWeight = (name: string, weight: number): void => {
    const clamped = Number.isFinite(weight) ? Math.max(0, Math.min(1, weight)) : 0;
    const bindings = byName.get(name);
    if (!bindings) return;
    for (const b of bindings) {
      if (b.mesh.morphTargetInfluences && b.index < b.mesh.morphTargetInfluences.length) {
        b.mesh.morphTargetInfluences[b.index] = clamped;
      }
    }
  };

  const resetAll = (): void => {
    for (const bindings of byName.values()) {
      for (const b of bindings) {
        if (b.mesh.morphTargetInfluences && b.index < b.mesh.morphTargetInfluences.length) {
          b.mesh.morphTargetInfluences[b.index] = 0;
        }
      }
    }
  };

  return { byName, allNames, setWeight, resetAll };
}

export function inspectLoadedGlb(
  scene: THREE.Object3D | null | undefined,
  animations: THREE.AnimationClip[] = []
): GlbRigReport {
  const errors: string[] = [];
  const warnings: string[] = [];

  if (!scene) {
    return {
      valid: false,
      errors: ['GLB scene is null or undefined.'],
      warnings,
      meshCount: 0,
      vertexCount: 0,
      triangleCount: 0,
      materialCount: 0,
      textureCount: 0,
      boneNames: [],
      morphTargetNames: [],
      jawControls: [],
      mouthControls: [],
      eyeBlinkControls: [],
      browControls: [],
      animationClips: [],
      boundingBox: null
    };
  }

  let meshCount = 0;
  let vertexCount = 0;
  let triangleCount = 0;
  const materials = new Set<THREE.Material>();
  const textures = new Set<THREE.Texture>();
  const boneSet = new Set<string>();
  const morphSet = new Set<string>();

  scene.traverse((obj) => {
    if ((obj as THREE.Bone).isBone) {
      boneSet.add(obj.name || '(unnamed-bone)');
    }
    const mesh = obj as THREE.Mesh;
    if (!mesh.isMesh) return;
    meshCount++;

    const geo = mesh.geometry;
    const pos = geo.getAttribute('position');
    if (pos) {
      vertexCount += pos.count;
      triangleCount += geo.index ? Math.floor(geo.index.count / 3) : Math.floor(pos.count / 3);
    }

    const matList = Array.isArray(mesh.material) ? mesh.material : [mesh.material];
    for (const mat of matList) {
      if (!mat) continue;
      materials.add(mat);
      const std = mat as THREE.MeshStandardMaterial;
      if (std.map) textures.add(std.map);
      if (std.normalMap) textures.add(std.normalMap);
      if (std.roughnessMap) textures.add(std.roughnessMap);
      if (std.metalnessMap) textures.add(std.metalnessMap);
      if (std.emissiveMap) textures.add(std.emissiveMap);
    }

    if (mesh.morphTargetDictionary) {
      for (const name of Object.keys(mesh.morphTargetDictionary)) {
        morphSet.add(name);
      }
    }
  });

  if (meshCount === 0 || vertexCount === 0) {
    errors.push('GLB contains no renderable mesh geometry.');
  }

  const morphTargetNames = Array.from(morphSet);
  const lowerMatch = (keys: string[]) =>
    morphTargetNames.filter((n) => keys.some((k) => n.toLowerCase().includes(k)));

  const jawControls = lowerMatch(JAW_KEYS);
  const mouthControls = lowerMatch(MOUTH_KEYS);
  const eyeBlinkControls = lowerMatch(BLINK_KEYS);
  const browControls = lowerMatch(BROW_KEYS);

  if (morphTargetNames.length === 0) {
    warnings.push('No facial morph targets discovered; character cannot lip-sync or blink via blendshapes.');
  }
  if (jawControls.length === 0) {
    warnings.push('Missing jawOpen control.');
  }
  if (eyeBlinkControls.length === 0) {
    warnings.push('Missing eye blink controls.');
  }

  const box = new THREE.Box3().setFromObject(scene);
  let boundingBox: GlbRigReport['boundingBox'] = null;
  if (!box.isEmpty()) {
    const c = box.getCenter(new THREE.Vector3());
    const s = box.getSize(new THREE.Vector3());
    boundingBox = {
      min: [round3(box.min.x), round3(box.min.y), round3(box.min.z)],
      max: [round3(box.max.x), round3(box.max.y), round3(box.max.z)],
      center: [round3(c.x), round3(c.y), round3(c.z)],
      size: [round3(s.x), round3(s.y), round3(s.z)]
    };
  } else {
    errors.push('Computed GLB bounding box is empty.');
  }

  return {
    valid: errors.length === 0,
    errors,
    warnings,
    meshCount,
    vertexCount,
    triangleCount,
    materialCount: materials.size,
    textureCount: textures.size,
    boneNames: Array.from(boneSet),
    morphTargetNames,
    jawControls,
    mouthControls,
    eyeBlinkControls,
    browControls,
    animationClips: animations.map((clip) => ({
      name: clip.name,
      durationSec: round3(clip.duration),
      tracks: clip.tracks.length
    })),
    boundingBox
  };
}

function round3(v: number): number {
  return Math.round(v * 1000) / 1000;
}
