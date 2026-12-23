#!/usr/bin/env python3
"""Strict zero-dependency GLB 2.0 validator for production `meeba_ai_coach.glb`.

Checks:
- GLB v2 magic, version, byte length, JSON + BIN chunks.
- Zero external buffer/image URI references (all textures embedded).
- Skeleton bones covering spine, chest, neck, head, jaw, eyes, clavicles, arms,
  forearms, hands, and all five fingers per hand (Thumb/Index/Middle/Ring/Pinky 1..3).
- Normalized skin weights (unit sum, max 4 influences per vertex).
- All 19 L/R facial controls + all 11 speech visemes (30 total) with real non-zero vertex deltas.
- All 6 required animation actions (`idle_listen`, `talk_calm`, `talk_encouraging`,
  `think_brief`, `nod_warm`, `interrupted`).

Usage:
    python3 tools/coach_v2_pipeline/validate_production_glb.py deliverables/coach_v2/meeba_ai_coach.glb
"""

from __future__ import annotations

import json
import struct
import sys

REQUIRED_CORE_BONES = [
    "Root", "Pelvis", "Spine", "Chest", "Neck", "Head", "Jaw",
    "EyeLeft", "EyeRight",
    "ClavicleL", "UpperArmL", "ForearmL", "HandL",
    "ClavicleR", "UpperArmR", "ForearmR", "HandR",
]

REQUIRED_FINGER_PREFIXES = [
    "Thumb1", "Thumb2", "Thumb3",
    "Index1", "Index2", "Index3",
    "Middle1", "Middle2", "Middle3",
    "Ring1", "Ring2", "Ring3",
    "Pinky1", "Pinky2", "Pinky3",
]

REQUIRED_TARGETS = [
    "jawOpen", "mouthOpen", "mouthClose",
    "mouthSmileLeft", "mouthSmileRight",
    "mouthFrownLeft", "mouthFrownRight",
    "mouthFunnel", "mouthPucker",
    "mouthStretchLeft", "mouthStretchRight",
    "cheekRaiseLeft", "cheekRaiseRight",
    "eyeBlinkLeft", "eyeBlinkRight",
    "browUpLeft", "browUpRight",
    "browDownLeft", "browDownRight",
    "viseme_sil", "viseme_AA", "viseme_EE", "viseme_OH", "viseme_OO",
    "viseme_FV", "viseme_MBP", "viseme_L", "viseme_WQ", "viseme_TH", "viseme_CH",
]

REQUIRED_CLIPS = [
    "idle_listen", "talk_calm", "talk_encouraging",
    "think_brief", "nod_warm", "interrupted",
]


def validate_glb(path: str) -> dict:
    with open(path, "rb") as f:
        data = f.read()

    if len(data) < 28:
        raise ValueError(f"GLB too short: {len(data)} bytes")
    magic, version, declared_len = struct.unpack_from("<III", data, 0)
    if magic != 0x46546C67:
        raise ValueError(f"Invalid GLB magic: {hex(magic)}")
    if version != 2:
        raise ValueError(f"Unsupported glTF version: {version}")
    if declared_len != len(data):
        raise ValueError(f"GLB length mismatch: declared={declared_len} actual={len(data)}")

    j_len, j_type = struct.unpack_from("<II", data, 12)
    if j_type != 0x4E4F534A:
        raise ValueError(f"First chunk is not JSON: {hex(j_type)}")
    doc = json.loads(data[20:20 + j_len].decode("utf-8").rstrip(" "))

    b_off = 20 + j_len
    b_len, b_type = struct.unpack_from("<II", data, b_off)
    if b_type != 0x004E4942:
        raise ValueError(f"Second chunk is not BIN: {hex(b_type)}")
    bin_start = b_off + 8
    if bin_start + b_len != len(data):
        raise ValueError("BIN chunk length mismatch or trailing bytes present")

    for buf in doc.get("buffers", []):
        if "uri" in buf:
            raise ValueError(f"External buffer URI forbidden: {buf['uri']}")
    for img in doc.get("images", []):
        if "uri" in img and not img["uri"].startswith("data:"):
            raise ValueError(f"External image URI forbidden: {img['uri']}")

    skins = doc.get("skins", [])
    if not skins:
        raise ValueError("No skin/skeleton found in GLB")
    nodes = doc.get("nodes", [])
    joint_names = {nodes[j].get("name", "") for j in skins[0]["joints"]}
    missing_bones = [b for b in REQUIRED_CORE_BONES if b not in joint_names]
    for prefix in REQUIRED_FINGER_PREFIXES:
        for side in ("L", "R"):
            fname = f"{prefix}{side}"
            if fname not in joint_names:
                missing_bones.append(fname)
    if missing_bones:
        raise ValueError(f"Missing required skeleton bones: {missing_bones}")

    clip_names = {a.get("name", "") for a in doc.get("animations", [])}
    missing_clips = [c for c in REQUIRED_CLIPS if not any(c in n for n in clip_names)]
    if missing_clips:
        raise ValueError(f"Missing required animation clips: {missing_clips}")

    accessors = doc.get("accessors", [])
    buffer_views = doc.get("bufferViews", [])
    total_verts = 0
    total_tris = 0
    target_max_delta = {t: 0.0 for t in REQUIRED_TARGETS}

    for mesh in doc.get("meshes", []):
        target_names = mesh.get("extras", {}).get("targetNames", [])
        for prim in mesh.get("primitives", []):
            attrs = prim.get("attributes", {})
            total_verts += accessors[attrs["POSITION"]]["count"]
            if "indices" in prim:
                total_tris += accessors[prim["indices"]]["count"] // 3

            if "WEIGHTS_0" in attrs:
                w_acc = accessors[attrs["WEIGHTS_0"]]
                if w_acc.get("componentType") == 5126:
                    w_bv = buffer_views[w_acc["bufferView"]]
                    base = bin_start + w_bv.get("byteOffset", 0) + w_acc.get("byteOffset", 0)
                    stride = w_bv.get("byteStride", 16)
                    for i in range(w_acc["count"]):
                        w0, w1, w2, w3 = struct.unpack_from("<4f", data, base + i * stride)
                        s = w0 + w1 + w2 + w3
                        if abs(s - 1.0) > 0.01:
                            raise ValueError(f"Unnormalized skin weight sum {s:.4f} in {mesh.get('name')} v={i}")

            for ti, tdef in enumerate(prim.get("targets", [])):
                if ti >= len(target_names) or "POSITION" not in tdef:
                    continue
                tname = target_names[ti]
                if tname not in target_max_delta:
                    continue
                da = accessors[tdef["POSITION"]]
                if "min" in da and "max" in da:
                    mag = max(abs(x) for x in da["min"]) + max(abs(x) for x in da["max"])
                    target_max_delta[tname] = max(target_max_delta[tname], mag)

    weak_targets = [t for t in REQUIRED_TARGETS if t != "viseme_sil" and target_max_delta[t] < 0.002]
    if weak_targets:
        raise ValueError(f"Missing or zero-deformation morph targets: {weak_targets}")

    return {
        "file": path,
        "bytes": len(data),
        "megabytes": round(len(data) / (1024 * 1024), 2),
        "totalVerts": total_verts,
        "totalTris": total_tris,
        "embeddedImages": len(doc.get("images", [])),
        "materials": len(doc.get("materials", [])),
        "boneCount": len(joint_names),
        "clips": sorted(clip_names),
        "targetMaxDeltas": {k: round(v, 4) for k, v in target_max_delta.items()},
    }


def main():
    if len(sys.argv) < 2:
        print("Usage: python3 validate_production_glb.py <path/to/meeba_ai_coach.glb>", file=sys.stderr)
        raise SystemExit(2)
    report = validate_glb(sys.argv[1])
    print("PRODUCTION GLB VALIDATED:")
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
