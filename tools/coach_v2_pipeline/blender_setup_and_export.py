#!/usr/bin/env python3
"""Production Blender 4.2+ validation, export, clean-scene GLB round-trip check,
and full deliverable renderer for Meeba AI Coach.

MUST be executed inside Blender 4.2+ (not system Python):
    blender --background work/meeba_ai_coach_rigged.blend \
      --python tools/coach_v2_pipeline/blender_setup_and_export.py -- \
      --out-dir deliverables/coach_v2 \
      --render-all

Deliverables generated in `--out-dir`:
  1. meeba_ai_coach.blend
  2. meeba_ai_coach.glb
  3. meeba_ai_coach_turntable.mp4          (when --render-all)
  4. meeba_ai_coach_facial_validation.png  (when --render-all)
  5. meeba_ai_coach_viseme_demo.mp4        (when --render-all)
  6. meeba_ai_coach_animation_demo.mp4     (when --render-all)
"""

from __future__ import annotations

import argparse
import math
import os
import shutil
import subprocess
import sys

try:
    import bpy
    from mathutils import Vector
except ImportError as exc:
    print(
        "ERROR: This script must run inside Blender 4.2+ (bpy not found).\n"
        "Run: blender --background <input.blend> --python "
        "tools/coach_v2_pipeline/blender_setup_and_export.py -- --out-dir deliverables/coach_v2 --render-all",
        file=sys.stderr,
    )
    raise SystemExit(2) from exc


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

REQUIRED_FACIAL_CONTROLS = [
    "jawOpen", "mouthOpen", "mouthClose",
    "mouthSmileLeft", "mouthSmileRight",
    "mouthFrownLeft", "mouthFrownRight",
    "mouthFunnel", "mouthPucker",
    "mouthStretchLeft", "mouthStretchRight",
    "cheekRaiseLeft", "cheekRaiseRight",
    "eyeBlinkLeft", "eyeBlinkRight",
    "browUpLeft", "browUpRight",
    "browDownLeft", "browDownRight",
]

REQUIRED_VISEMES = [
    "viseme_sil", "viseme_AA", "viseme_EE", "viseme_OH", "viseme_OO",
    "viseme_FV", "viseme_MBP", "viseme_L", "viseme_WQ", "viseme_TH", "viseme_CH",
]

ALL_REQUIRED_TARGETS = REQUIRED_FACIAL_CONTROLS + REQUIRED_VISEMES

REQUIRED_ACTIONS = [
    "idle_listen", "talk_calm", "talk_encouraging",
    "think_brief", "nod_warm", "interrupted",
]


def parse_args() -> argparse.Namespace:
    argv = sys.argv
    script_args = argv[argv.index("--") + 1:] if "--" in argv else []
    parser = argparse.ArgumentParser()
    parser.add_argument("--out-dir", default="deliverables/coach_v2")
    parser.add_argument("--armature-name", default="MeebaCoachRig")
    parser.add_argument("--export-collection", default="03_Export_Character")
    parser.add_argument("--render-all", action="store_true")
    parser.add_argument("--res-x", type=int, default=720)
    parser.add_argument("--res-y", type=int, default=900)
    parser.add_argument("--fps", type=int, default=30)
    return parser.parse_args(script_args)


def find_armature(name: str):
    arm = bpy.data.objects.get(name)
    if arm and arm.type == "ARMATURE":
        return arm
    for obj in bpy.data.objects:
        if obj.type == "ARMATURE":
            print(f"INFO: Using armature '{obj.name}' ('{name}' not found).")
            return obj
    raise RuntimeError("No armature found in .blend scene.")


def validate_rig_and_weights(arm):
    bone_names = {b.name for b in arm.data.bones}
    missing = [b for b in REQUIRED_CORE_BONES if b not in bone_names]
    for prefix in REQUIRED_FINGER_PREFIXES:
        for side in ("L", "R"):
            fname = f"{prefix}{side}"
            if fname not in bone_names:
                missing.append(fname)
    if missing:
        raise RuntimeError(f"Armature '{arm.name}' missing required bones: {missing}")

    over_four_total = 0
    for obj in bpy.data.objects:
        if obj.type != "MESH":
            continue
        if not any(m.type == "ARMATURE" and m.object == arm for m in obj.modifiers):
            continue
        over_four = sum(
            1 for v in obj.data.vertices if sum(1 for g in v.groups if g.weight > 1e-4) > 4
        )
        over_four_total += over_four
        if over_four:
            print(f"WARN: Mesh '{obj.name}' has {over_four} vertices with >4 bone influences.")

    print(
        f"OK: Armature '{arm.name}' verified ({len(bone_names)} bones, clavicles + 5 fingers/hand; "
        f"vertices >4 influences={over_four_total})."
    )


def validate_shape_keys() -> list:
    found_meshes = []
    max_delta_by_key = {k: 0.0 for k in ALL_REQUIRED_TARGETS}

    for obj in bpy.data.objects:
        if obj.type != "MESH" or not obj.data.shape_keys:
            continue
        kbs = obj.data.shape_keys.key_blocks
        basis = kbs[0]
        present = [k for k in ALL_REQUIRED_TARGETS if k in kbs]
        if not present:
            continue
        found_meshes.append(obj)
        for kname in present:
            kb = kbs[kname]
            max_d = max(((co.co - basis.data[i].co).length for i, co in enumerate(kb.data)), default=0.0)
            max_delta_by_key[kname] = max(max_delta_by_key[kname], max_d)

    if not found_meshes:
        raise RuntimeError("No mesh with required facial shape keys found.")

    missing = [k for k in ALL_REQUIRED_TARGETS if k != "viseme_sil" and max_delta_by_key[k] < 1e-4]
    if missing:
        raise RuntimeError(f"Missing or zero-deformation shape keys: {missing}")

    print(f"OK: Verified all {len(ALL_REQUIRED_TARGETS)} shape keys across {len(found_meshes)} mesh(es).")
    return found_meshes


def validate_and_stage_actions(arm):
    missing = [a for a in REQUIRED_ACTIONS if a not in bpy.data.actions]
    if missing:
        raise RuntimeError(f"Missing required animation actions: {missing}")

    if not arm.animation_data:
        arm.animation_data_create()
    existing = {t.name for t in arm.animation_data.nla_tracks}
    for name in REQUIRED_ACTIONS:
        if name not in existing:
            track = arm.animation_data.nla_tracks.new()
            track.name = name
            act = bpy.data.actions[name]
            track.strips.new(name, int(act.frame_range[0]), act)
    print(f"OK: Verified & staged {len(REQUIRED_ACTIONS)} NLA animation actions.")


def setup_studio(arm):
    scene = bpy.context.scene
    engines = bpy.types.RenderSettings.bl_rna.properties["engine"].enum_items
    scene.render.engine = "BLENDER_EEVEE_NEXT" if "BLENDER_EEVEE_NEXT" in engines else "BLENDER_EEVEE"

    if not scene.world:
        scene.world = bpy.data.worlds.new("MeebaStudioWorld")
    scene.world.use_nodes = True
    bg = scene.world.node_tree.nodes.get("Background")
    if bg:
        bg.inputs[0].default_value = (0.965, 0.871, 0.753, 1.0)
        bg.inputs[1].default_value = 1.0

    def ensure_area(name, loc, energy, size, color):
        obj = bpy.data.objects.get(name)
        if obj and obj.type == "LIGHT":
            return obj
        ld = bpy.data.lights.new(name=name, type="AREA")
        ld.energy = energy
        ld.size = size
        ld.color = color
        obj = bpy.data.objects.new(name=name, object_data=ld)
        scene.collection.objects.link(obj)
        obj.location = loc
        obj.rotation_euler = (Vector((0.0, 0.0, 1.35)) - obj.location).to_track_quat("-Z", "Y").to_euler()
        return obj

    ensure_area("MeebaKeyLight", (-1.6, -2.4, 2.2), 140.0, 1.8, (1.0, 0.96, 0.90))
    ensure_area("MeebaFillLight", (2.0, -2.0, 1.6), 70.0, 2.2, (0.90, 0.95, 1.0))
    ensure_area("MeebaRimLight", (0.4, 2.1, 2.3), 110.0, 1.4, (1.0, 0.98, 0.94))

    if not scene.camera:
        cd = bpy.data.cameras.new("MeebaPortraitCam")
        cd.lens = 50.0
        cam = bpy.data.objects.new("MeebaPortraitCam", cd)
        scene.collection.objects.link(cam)
        cam.location = (0.0, -2.15, 1.42)
        cam.rotation_euler = (Vector((0.0, 0.0, 1.38)) - cam.location).to_track_quat("-Z", "Y").to_euler()
        scene.camera = cam


def export_glb(out_path: str, export_collection_name: str):
    bpy.ops.object.select_all(action="DESELECT")
    col = bpy.data.collections.get(export_collection_name)
    use_selected = False
    if col:
        for obj in col.all_objects:
            obj.select_set(True)
        use_selected = len(col.all_objects) > 0

    bpy.ops.export_scene.gltf(
        filepath=out_path,
        export_format="GLB",
        use_selection=use_selected,
        export_yup=True,
        export_texcoords=True,
        export_normals=True,
        export_materials="EXPORT",
        export_skins=True,
        export_morph=True,
        export_morph_normal=True,
        export_animations=True,
        export_nla_strips=True,
        export_draco_mesh_compression_enable=False,
        export_image_format="AUTO",
    )
    print(f"EXPORTED GLB: {out_path} ({os.path.getsize(out_path)} bytes)")


def reset_shapes(morph_meshes):
    for obj in morph_meshes:
        for kb in obj.data.shape_keys.key_blocks[1:]:
            kb.value = 0.0


def set_shapes(morph_meshes, weights: dict):
    reset_shapes(morph_meshes)
    for obj in morph_meshes:
        kbs = obj.data.shape_keys.key_blocks
        for name, val in weights.items():
            if name in kbs:
                kbs[name].value = val


def encode_mp4(frames_dir: str, out_mp4: str, fps: int):
    if not shutil.which("ffmpeg"):
        print(f"WARN: ffmpeg missing; raw PNG frames retained in {frames_dir}")
        return
    subprocess.run(
        [
            "ffmpeg", "-y", "-framerate", str(fps),
            "-i", os.path.join(frames_dir, "frame_%04d.png"),
            "-c:v", "libx264", "-pix_fmt", "yuv420p", "-movflags", "+faststart",
            out_mp4,
        ],
        check=True,
    )
    print(f"RENDERED VIDEO: {out_mp4}")


def render_all_deliverables(arm, morph_meshes, out_dir: str, res_x: int, res_y: int, fps: int):
    scene = bpy.context.scene
    scene.render.resolution_x = res_x
    scene.render.resolution_y = res_y
    scene.render.resolution_percentage = 100
    scene.render.fps = fps
    scene.render.image_settings.file_format = "PNG"

    # 1. Facial validation sheet (every single required control + viseme individually!)
    stills_dir = os.path.join(out_dir, "_facial_stills")
    os.makedirs(stills_dir, exist_ok=True)
    still_paths = []
    neutral_path = os.path.join(stills_dir, "00_neutral.png")
    reset_shapes(morph_meshes)
    scene.render.filepath = neutral_path
    bpy.ops.render.render(write_still=True)
    still_paths.append(neutral_path)
    for i, target in enumerate(ALL_REQUIRED_TARGETS, start=1):
        set_shapes(morph_meshes, {target: 1.0})
        p = os.path.join(stills_dir, f"{i:02d}_{target}.png")
        scene.render.filepath = p
        bpy.ops.render.render(write_still=True)
        still_paths.append(p)
    reset_shapes(morph_meshes)

    sheet_out = os.path.join(out_dir, "meeba_ai_coach_facial_validation.png")
    if shutil.which("montage"):
        subprocess.run(
            ["montage", *still_paths, "-tile", "6x6", "-geometry", "280x350+4+4", sheet_out],
            check=False,
        )
        print(f"RENDERED SHEET: {sheet_out}")

    # 2. 360° Turntable MP4
    tt_dir = os.path.join(out_dir, "_turntable_frames")
    os.makedirs(tt_dir, exist_ok=True)
    cam = scene.camera
    orig_loc = cam.location.copy()
    orig_rot = cam.rotation_euler.copy()
    target = Vector((0.0, 0.0, 1.38))
    radius = (orig_loc - target).xy.length
    tt_frames = fps * 4
    for i in range(tt_frames):
        ang = -math.pi * 0.5 + (2.0 * math.pi * i / tt_frames)
        cam.location = (radius * math.cos(ang), radius * math.sin(ang), orig_loc.z)
        cam.rotation_euler = (target - cam.location).to_track_quat("-Z", "Y").to_euler()
        scene.render.filepath = os.path.join(tt_dir, f"frame_{i + 1:04d}.png")
        bpy.ops.render.render(write_still=True)
    cam.location = orig_loc
    cam.rotation_euler = orig_rot
    encode_mp4(tt_dir, os.path.join(out_dir, "meeba_ai_coach_turntable.mp4"), fps)

    # 3. Viseme + expression demo MP4
    vis_dir = os.path.join(out_dir, "_viseme_frames")
    os.makedirs(vis_dir, exist_ok=True)
    vis_seq = [
        ("viseme_sil", 16), ("viseme_AA", 18), ("viseme_EE", 18), ("viseme_OH", 18),
        ("viseme_OO", 18), ("viseme_FV", 16), ("viseme_MBP", 16), ("viseme_L", 16),
        ("viseme_WQ", 16), ("viseme_TH", 16), ("viseme_CH", 16),
        ("mouthSmileLeft", 14), ("mouthSmileRight", 14),
        ("eyeBlinkLeft", 10), ("eyeBlinkRight", 10),
        ("browUpLeft", 12), ("browUpRight", 12),
        ("browDownLeft", 12), ("browDownRight", 12),
    ]
    arm.animation_data.action = bpy.data.actions["idle_listen"]
    idx = 1
    for tname, count in vis_seq:
        for f in range(count):
            w = math.sin(math.pi * (f / max(1, count - 1)))
            set_shapes(morph_meshes, {tname: w})
            scene.frame_set(1 + (idx % 60))
            scene.render.filepath = os.path.join(vis_dir, f"frame_{idx:04d}.png")
            bpy.ops.render.render(write_still=True)
            idx += 1
    reset_shapes(morph_meshes)
    encode_mp4(vis_dir, os.path.join(out_dir, "meeba_ai_coach_viseme_demo.mp4"), fps)

    # 4. Full 6-action animation demo MP4
    anim_dir = os.path.join(out_dir, "_anim_frames")
    os.makedirs(anim_dir, exist_ok=True)
    idx = 1
    for act_name in REQUIRED_ACTIONS:
        act = bpy.data.actions[act_name]
        arm.animation_data.action = act
        f0 = int(act.frame_range[0])
        f1 = max(f0 + 1, int(act.frame_range[1]))
        for f in range(f0, f1 + 1):
            scene.frame_set(f)
            scene.render.filepath = os.path.join(anim_dir, f"frame_{idx:04d}.png")
            bpy.ops.render.render(write_still=True)
            idx += 1
    encode_mp4(anim_dir, os.path.join(out_dir, "meeba_ai_coach_animation_demo.mp4"), fps)


def verify_exported_glb_in_clean_scene(glb_path: str):
    """Gate 5: Re-import the actual exported GLB into a blank Blender scene."""
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=glb_path)

    arms = [o for o in bpy.data.objects if o.type == "ARMATURE"]
    if not arms:
        raise RuntimeError("Round-trip GLB check FAILED: no armature imported.")
    bones = {b.name for b in arms[0].data.bones}
    missing_bones = [b for b in REQUIRED_CORE_BONES if b not in bones]
    if missing_bones:
        raise RuntimeError(f"Round-trip GLB check FAILED: missing bones {missing_bones}")

    imported_shapes = set()
    for o in bpy.data.objects:
        if o.type == "MESH" and o.data.shape_keys:
            imported_shapes.update(kb.name for kb in o.data.shape_keys.key_blocks)
    missing_shapes = [s for s in ALL_REQUIRED_TARGETS if s not in imported_shapes]
    if missing_shapes:
        raise RuntimeError(f"Round-trip GLB check FAILED: missing shape keys {missing_shapes}")

    imported_actions = {a.name for a in bpy.data.actions}
    missing_actions = [a for a in REQUIRED_ACTIONS if not any(a in n for n in imported_actions)]
    if missing_actions:
        raise RuntimeError(f"Round-trip GLB check FAILED: missing actions {missing_actions}")

    print(
        f"ROUND-TRIP GLB CHECK PASSED: bones={len(bones)}, materials={len(bpy.data.materials)}, "
        f"shapeKeys={len(imported_shapes)}, actions={sorted(imported_actions)}"
    )


def main():
    args = parse_args()
    os.makedirs(args.out_dir, exist_ok=True)
    arm = find_armature(args.armature_name)
    validate_rig_and_weights(arm)
    morph_meshes = validate_shape_keys()
    validate_and_stage_actions(arm)
    setup_studio(arm)

    blend_out = os.path.join(args.out_dir, "meeba_ai_coach.blend")
    bpy.ops.wm.save_as_mainfile(filepath=blend_out)
    print(f"SAVED BLEND: {blend_out}")

    glb_out = os.path.join(args.out_dir, "meeba_ai_coach.glb")
    export_glb(glb_out, args.export_collection)

    if args.render_all:
        render_all_deliverables(arm, morph_meshes, args.out_dir, args.res_x, args.res_y, args.fps)

    # Gate 5: always validate the actual exported GLB in a completely blank Blender scene
    verify_exported_glb_in_clean_scene(glb_out)


if __name__ == "__main__":
    main()
