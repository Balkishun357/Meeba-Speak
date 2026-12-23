#!/usr/bin/env python3
"""Generate an original, self-contained glTF 2.0 binary (.glb) asset for the
independent Meeba Speak AI Coach 3D Avatar Prototype.

Character:
- Warm, friendly, stylised human mentor upper-body bust (head, face, neck,
  shoulders, upper torso).
- Lagoon Teal (#158A83) collared polo shirt with placket, buttons, and a small
  warm-gold AI sparkle badge so the character is clearly a stylised AI mentor.
- Real carved mouth opening + recessed dark oral cavity + subtle upper teeth
  strip so jawOpen / mouthOpen are unmistakably visible when talking.
- Layered expressive eyes (sclera, dark-hazel iris, pupil, corneal highlight,
  upper & lower eyelids driven by eyeBlinkLeft / eyeBlinkRight).
- 11-joint upper-body skeleton with normalized unit-sum skin weights.
- 10 ordered facial morph targets:
    [0] jawOpen, [1] mouthOpen, [2] mouthFunnel, [3] mouthSmile,
    [4] mouthPucker, [5] mouthClose, [6] eyeBlinkLeft, [7] eyeBlinkRight,
    [8] browUp, [9] browSoftThink
- 3 keyframed skeletal animation clips:
    idle_listen, speaking, thinking
- Zero external textures or files; strict outward CCW winding & unit normals.
- Built-in read-back glTF 2.0 binary validator.

Usage:
    python3 tools/generate_coach_prototype_glb.py app/src/main/assets/avatar_prototype/meeba_coach_proto.glb
"""

from __future__ import annotations

import json
import math
import os
import struct
import sys
from typing import Dict, List, Sequence, Tuple

Vec3 = Tuple[float, float, float]
Vec4 = Tuple[float, float, float, float]

ORDERED_MORPH_TARGETS = [
    "jawOpen",
    "mouthOpen",
    "mouthFunnel",
    "mouthSmile",
    "mouthPucker",
    "mouthClose",
    "eyeBlinkLeft",
    "eyeBlinkRight",
    "browUp",
    "browSoftThink",
]

# Joint indices
J_ROOT = 0
J_PELVIS = 1
J_SPINE = 2
J_CHEST = 3
J_NECK = 4
J_HEAD = 5
J_JAW = 6
J_EYE_L = 7
J_EYE_R = 8
J_SHOULDER_L = 9
J_SHOULDER_R = 10

JOINT_DEFS = [
    # (name, parent_index, local_translation)
    ("Root", -1, (0.0, 0.0, 0.0)),
    ("Pelvis", J_ROOT, (0.0, 0.06, 0.0)),
    ("Spine", J_PELVIS, (0.0, 0.11, 0.0)),
    ("Chest", J_SPINE, (0.0, 0.13, 0.0)),
    ("Neck", J_CHEST, (0.0, 0.15, 0.0)),
    ("Head", J_NECK, (0.0, 0.13, 0.0)),
    ("Jaw", J_HEAD, (0.0, 0.03, 0.03)),
    ("EyeLeft", J_HEAD, (-0.044, 0.095, 0.098)),
    ("EyeRight", J_HEAD, (0.044, 0.095, 0.098)),
    ("ShoulderL", J_CHEST, (-0.175, 0.115, 0.0)),
    ("ShoulderR", J_CHEST, (0.175, 0.115, 0.0)),
]

# World rest positions derived from JOINT_DEFS
def compute_world_positions() -> List[Vec3]:
    world: List[Vec3] = [(0.0, 0.0, 0.0)] * len(JOINT_DEFS)
    for i, (_, parent, t) in enumerate(JOINT_DEFS):
        if parent < 0:
            world[i] = t
        else:
            px, py, pz = world[parent]
            world[i] = (px + t[0], py + t[1], pz + t[2])
    return world


JOINT_WORLD = compute_world_positions()
HEAD_Y = JOINT_WORLD[J_HEAD][1]      # 0.58
EYE_L_POS = JOINT_WORLD[J_EYE_L]     # (-0.044, 0.675, 0.098)
EYE_R_POS = JOINT_WORLD[J_EYE_R]     # ( 0.044, 0.675, 0.098)
MOUTH_Y = HEAD_Y + 0.028             # 0.608
NOSE_Y = HEAD_Y + 0.068              # 0.648
BROW_Y = HEAD_Y + 0.126              # 0.706


def v_add(a: Vec3, b: Vec3) -> Vec3:
    return (a[0] + b[0], a[1] + b[1], a[2] + b[2])


def v_sub(a: Vec3, b: Vec3) -> Vec3:
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def v_cross(a: Vec3, b: Vec3) -> Vec3:
    return (
        a[1] * b[2] - a[2] * b[1],
        a[2] * b[0] - a[0] * b[2],
        a[0] * b[1] - a[1] * b[0],
    )


def v_dot(a: Vec3, b: Vec3) -> float:
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def v_len(a: Vec3) -> float:
    return math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2])


def v_norm(a: Vec3) -> Vec3:
    l = v_len(a)
    if l < 1e-8:
        return (0.0, 0.0, 1.0)
    return (a[0] / l, a[1] / l, a[2] / l)


def clamp(x: float, lo: float, hi: float) -> float:
    return lo if x < lo else (hi if x > hi else x)


def smoothstep(edge0: float, edge1: float, x: float) -> float:
    if edge0 == edge1:
        return 0.0
    t = clamp((x - edge0) / (edge1 - edge0), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def euler_xyz_to_quat(rx: float, ry: float, rz: float) -> Vec4:
    """Return quaternion (x, y, z, w) for radians (rx, ry, rz)."""
    cx, sx = math.cos(rx * 0.5), math.sin(rx * 0.5)
    cy, sy = math.cos(ry * 0.5), math.sin(ry * 0.5)
    cz, sz = math.cos(rz * 0.5), math.sin(rz * 0.5)
    return (
        sx * cy * cz + cx * sy * sz,
        cx * sy * cz - sx * cy * sz,
        cx * cy * sz + sx * sy * cz,
        cx * cy * cz - sx * sy * sz,
    )


def norm_weights(pairs: List[Tuple[int, float]]) -> Tuple[Tuple[int, int, int, int], Vec4]:
    filtered = [(j, max(0.0, w)) for j, w in pairs if w > 1e-6]
    if not filtered:
        return (J_CHEST, 0, 0, 0), (1.0, 0.0, 0.0, 0.0)
    filtered.sort(key=lambda p: p[1], reverse=True)
    top = filtered[:4]
    total = sum(w for _, w in top)
    joints = [j for j, _ in top]
    weights = [w / total for _, w in top]
    while len(joints) < 4:
        joints.append(0)
        weights.append(0.0)
    return (joints[0], joints[1], joints[2], joints[3]), (
        weights[0],
        weights[1],
        weights[2],
        weights[3],
    )


class MeshPart:
    def __init__(self, name: str, material_index: int, include_morphs: bool = False):
        self.name = name
        self.material_index = material_index
        self.include_morphs = include_morphs
        self.positions: List[Vec3] = []
        self.normals: List[Vec3] = []
        self.joints: List[Tuple[int, int, int, int]] = []
        self.weights: List[Vec4] = []
        self.indices: List[int] = []
        self.morph_deltas: List[List[Vec3]] = [[] for _ in ORDERED_MORPH_TARGETS]

    def add_vertex(
        self,
        pos: Vec3,
        norm: Vec3,
        skin_pairs: List[Tuple[int, float]],
        deltas: Dict[str, Vec3] | None = None,
    ) -> int:
        j, w = norm_weights(skin_pairs)
        idx = len(self.positions)
        self.positions.append(pos)
        self.normals.append(v_norm(norm))
        self.joints.append(j)
        self.weights.append(w)
        if self.include_morphs:
            for ti, tname in enumerate(ORDERED_MORPH_TARGETS):
                self.morph_deltas[ti].append(deltas.get(tname, (0.0, 0.0, 0.0)) if deltas else (0.0, 0.0, 0.0))
        return idx

    def add_tri(self, a: int, b: int, c: int, desired_normal_hint: Vec3 | None = None):
        if a == b or b == c or c == a:
            return
        pa, pb, pc = self.positions[a], self.positions[b], self.positions[c]
        fn = v_cross(v_sub(pb, pa), v_sub(pc, pa))
        if v_len(fn) < 1e-10:
            return
        if desired_normal_hint is not None and v_dot(fn, desired_normal_hint) < 0.0:
            self.indices.extend([a, c, b])
        else:
            self.indices.extend([a, b, c])

    def recompute_smooth_normals(self):
        acc = [(0.0, 0.0, 0.0)] * len(self.positions)
        for i in range(0, len(self.indices), 3):
            a, b, c = self.indices[i], self.indices[i + 1], self.indices[i + 2]
            pa, pb, pc = self.positions[a], self.positions[b], self.positions[c]
            fn = v_cross(v_sub(pb, pa), v_sub(pc, pa))
            acc[a] = v_add(acc[a], fn)
            acc[b] = v_add(acc[b], fn)
            acc[c] = v_add(acc[c], fn)
        for i, n in enumerate(acc):
            if v_len(n) > 1e-8:
                self.normals[i] = v_norm(n)

    def ensure_outward_from_center(self, center: Vec3):
        signed_vol = 0.0
        for i in range(0, len(self.indices), 3):
            a = v_sub(self.positions[self.indices[i]], center)
            b = v_sub(self.positions[self.indices[i + 1]], center)
            c = v_sub(self.positions[self.indices[i + 2]], center)
            signed_vol += v_dot(a, v_cross(b, c))
        if signed_vol < 0.0:
            for i in range(0, len(self.indices), 3):
                self.indices[i + 1], self.indices[i + 2] = self.indices[i + 2], self.indices[i + 1]
            self.normals = [(-n[0], -n[1], -n[2]) for n in self.normals]


def add_ellipsoid(
    part: MeshPart,
    center: Vec3,
    radii: Vec3,
    lat_segs: int,
    lon_segs: int,
    skin_pairs_fn,
    deform_fn=None,
    delta_fn=None,
):
    base = len(part.positions)
    cx, cy, cz = center
    rx, ry, rz = radii
    grid: List[List[int]] = []
    for i in range(lat_segs + 1):
        phi = math.pi * i / lat_segs  # 0 (top) to pi (bottom)
        sin_p, cos_p = math.sin(phi), math.cos(phi)
        row: List[int] = []
        for j in range(lon_segs + 1):
            theta = 2.0 * math.pi * j / lon_segs
            dx = sin_p * math.sin(theta)
            dy = cos_p
            dz = sin_p * math.cos(theta)
            px = cx + rx * dx
            py = cy + ry * dy
            pz = cz + rz * dz
            if deform_fn is not None:
                px, py, pz = deform_fn(px, py, pz, dx, dy, dz, phi, theta)
            norm = v_norm((dx / max(rx, 1e-4), dy / max(ry, 1e-4), dz / max(rz, 1e-4)))
            skin = skin_pairs_fn(px, py, pz)
            deltas = delta_fn(px, py, pz, dx, dy, dz) if delta_fn is not None else None
            row.append(part.add_vertex((px, py, pz), norm, skin, deltas))
        grid.append(row)

    for i in range(lat_segs):
        for j in range(lon_segs):
            a = grid[i][j]
            b = grid[i + 1][j]
            c = grid[i + 1][j + 1]
            d = grid[i][j + 1]
            pa, pb, pc, pd = part.positions[a], part.positions[b], part.positions[c], part.positions[d]
            mid = (
                (pa[0] + pb[0] + pc[0] + pd[0]) * 0.25,
                (pa[1] + pb[1] + pc[1] + pd[1]) * 0.25,
                (pa[2] + pb[2] + pc[2] + pd[2]) * 0.25,
            )
            hint = v_sub(mid, center)
            part.add_tri(a, b, c, hint)
            part.add_tri(a, c, d, hint)

    return base


def add_tube_loft(
    part: MeshPart,
    rings: List[Tuple[List[Vec3], List[Tuple[int, float]]]],
    cap_bottom: bool = False,
    cap_top: bool = False,
    deltas_fn=None,
):
    if len(rings) < 2:
        return
    segs = len(rings[0][0])
    vert_rings: List[List[int]] = []
    ring_centers: List[Vec3] = []
    for pts, skin in rings:
        cx = sum(p[0] for p in pts) / len(pts)
        cy = sum(p[1] for p in pts) / len(pts)
        cz = sum(p[2] for p in pts) / len(pts)
        ring_centers.append((cx, cy, cz))
        row: List[int] = []
        for p in pts:
            out_n = v_norm((p[0] - cx, (p[1] - cy) * 0.25, p[2] - cz))
            deltas = deltas_fn(p[0], p[1], p[2]) if deltas_fn is not None else None
            row.append(part.add_vertex(p, out_n, skin, deltas))
        vert_rings.append(row)

    for r in range(len(vert_rings) - 1):
        c_mid = (
            (ring_centers[r][0] + ring_centers[r + 1][0]) * 0.5,
            (ring_centers[r][1] + ring_centers[r + 1][1]) * 0.5,
            (ring_centers[r][2] + ring_centers[r + 1][2]) * 0.5,
        )
        for s in range(segs):
            sn = (s + 1) % segs
            a = vert_rings[r][s]
            b = vert_rings[r][sn]
            c = vert_rings[r + 1][sn]
            d = vert_rings[r + 1][s]
            pa, pb, pc, pd = part.positions[a], part.positions[b], part.positions[c], part.positions[d]
            mid = (
                (pa[0] + pb[0] + pc[0] + pd[0]) * 0.25,
                (pa[1] + pb[1] + pc[1] + pd[1]) * 0.25,
                (pa[2] + pb[2] + pc[2] + pd[2]) * 0.25,
            )
            hint = v_sub(mid, c_mid)
            part.add_tri(a, b, c, hint)
            part.add_tri(a, c, d, hint)

    if cap_bottom:
        c_bot = ring_centers[0]
        skin = rings[0][1]
        ci = part.add_vertex(c_bot, (0.0, -1.0, 0.0), skin)
        for s in range(segs):
            sn = (s + 1) % segs
            part.add_tri(ci, vert_rings[0][sn], vert_rings[0][s], (0.0, -1.0, 0.0))

    if cap_top:
        c_top = ring_centers[-1]
        skin = rings[-1][1]
        ci = part.add_vertex(c_top, (0.0, 1.0, 0.0), skin)
        for s in range(segs):
            sn = (s + 1) % segs
            part.add_tri(ci, vert_rings[-1][s], vert_rings[-1][sn], (0.0, 1.0, 0.0))


def add_arc_ribbon(
    part: MeshPart,
    u_segs: int,
    v_segs: int,
    eval_fn,
    skin_fn,
    hint_fn,
    delta_fn=None,
):
    """Build a front-and-back thin curved ribbon (closed thickness) so single-sided PBR renders cleanly."""
    front: List[List[int]] = []
    back: List[List[int]] = []
    for vi in range(v_segs + 1):
        v = vi / v_segs
        rf: List[int] = []
        rb: List[int] = []
        for ui in range(u_segs + 1):
            u = ui / u_segs
            pf, pb = eval_fn(u, v)
            hint = hint_fn(u, v)
            sf = skin_fn(pf[0], pf[1], pf[2])
            df = delta_fn(pf[0], pf[1], pf[2], u, v) if delta_fn is not None else None
            rf.append(part.add_vertex(pf, hint, sf, df))
            rb.append(part.add_vertex(pb, (-hint[0], -hint[1], -hint[2]), sf, df))
        front.append(rf)
        back.append(rb)

    for vi in range(v_segs):
        for ui in range(u_segs):
            a, b, c, d = front[vi][ui], front[vi][ui + 1], front[vi + 1][ui + 1], front[vi + 1][ui]
            h = hint_fn((ui + 0.5) / u_segs, (vi + 0.5) / v_segs)
            part.add_tri(a, b, c, h)
            part.add_tri(a, c, d, h)

            a2, b2, c2, d2 = back[vi][ui], back[vi][ui + 1], back[vi + 1][ui + 1], back[vi + 1][ui]
            bh = (-h[0], -h[1], -h[2])
            part.add_tri(a2, c2, b2, bh)
            part.add_tri(a2, d2, c2, bh)

    # Stitch outer rim
    for ui in range(u_segs):
        part.add_tri(front[0][ui], front[0][ui + 1], back[0][ui + 1])
        part.add_tri(front[0][ui], back[0][ui + 1], back[0][ui])
        part.add_tri(front[v_segs][ui + 1], front[v_segs][ui], back[v_segs][ui])
        part.add_tri(front[v_segs][ui + 1], back[v_segs][ui], back[v_segs][ui + 1])
    for vi in range(v_segs):
        part.add_tri(front[vi + 1][0], front[vi][0], back[vi][0])
        part.add_tri(front[vi + 1][0], back[vi][0], back[vi + 1][0])
        part.add_tri(front[vi][u_segs], front[vi + 1][u_segs], back[vi + 1][u_segs])
        part.add_tri(front[vi][u_segs], back[vi + 1][u_segs], back[vi][u_segs])


# Material definitions (sRGB-like perceptual colors converted cleanly to linear for glTF 2.0)
def srgb_to_linear(c: float) -> float:
    return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4


def mat(name: str, hex_rgb: str, roughness: float = 0.55, metallic: float = 0.0) -> dict:
    h = hex_rgb.lstrip("#")
    r = srgb_to_linear(int(h[0:2], 16) / 255.0)
    g = srgb_to_linear(int(h[2:4], 16) / 255.0)
    b = srgb_to_linear(int(h[4:6], 16) / 255.0)
    return {
        "name": name,
        "pbrMetallicRoughness": {
            "baseColorFactor": [round(r, 4), round(g, 4), round(b, 4), 1.0],
            "metallicFactor": round(metallic, 3),
            "roughnessFactor": round(roughness, 3),
        },
        "doubleSided": False,
    }


MATERIALS = [
    mat("SkinWarm", "#D89A72", roughness=0.58),          # 0
    mat("ShirtTeal", "#158A83", roughness=0.72),         # 1  (Meeba Lagoon Teal)
    mat("ShirtTealDark", "#0E625D", roughness=0.68),     # 2  (Collar trim / placket)
    mat("HairEspresso", "#2B1E1A", roughness=0.62),      # 3
    mat("LipsCoralRose", "#B96158", roughness=0.46),     # 4
    mat("MouthInterior", "#3A1719", roughness=0.92),     # 5
    mat("TeethSoftWhite", "#F4EFE7", roughness=0.35),    # 6
    mat("EyeSclera", "#F7F8FA", roughness=0.20),         # 7
    mat("EyeIrisHazel", "#4F331E", roughness=0.18),      # 8
    mat("EyePupil", "#111012", roughness=0.10),          # 9
    mat("EyeHighlight", "#FFFFFF", roughness=0.05),      # 10
    mat("BadgeGold", "#F5BF42", roughness=0.28, metallic=0.55),  # 11
    mat("ButtonCream", "#F7F0E3", roughness=0.42),       # 12
    mat("EyelidSoft", "#C4835D", roughness=0.58),        # 13
    mat("BrowEspresso", "#241916", roughness=0.66),      # 14
]


def face_morph_deltas(px: float, py: float, pz: float, is_lower_lip: bool = False, is_upper_lip: bool = False) -> Dict[str, Vec3]:
    d: Dict[str, Vec3] = {}
    if pz <= 0.02:
        return d

    # Only influence front-facing lower face for jaw/mouth
    front_mask = smoothstep(0.03, 0.11, pz)
    side_mask = 1.0 - smoothstep(0.06, 0.115, abs(px))

    # jawOpen: smooth natural chin + lower lip drop with slight backward arc
    if py < MOUTH_Y + 0.015:
        jaw_t = smoothstep(MOUTH_Y + 0.015, MOUTH_Y - 0.068, py) * front_mask
        # Reduce gently at cheeks so head silhouette stays solid
        jaw_w = jaw_t * (0.45 + 0.55 * side_mask)
        if is_lower_lip:
            jaw_w = max(jaw_w, 0.98)
        d["jawOpen"] = (0.0, -0.029 * jaw_w, -0.006 * jaw_w)

    # mouthOpen: clear vertical parting of upper & lower lips for speech vowels
    if is_upper_lip:
        lip_u = 1.0 - smoothstep(0.0, 0.042, abs(px))
        d["mouthOpen"] = (0.0, 0.011 * lip_u, 0.003 * lip_u)
        d["mouthFunnel"] = (-px * 0.28, 0.006 * lip_u, 0.015 * lip_u)
        d["mouthPucker"] = (-px * 0.36, 0.003 * lip_u, 0.018 * lip_u)
        d["mouthSmile"] = (px * 0.20, 0.011 * smoothstep(0.010, 0.038, abs(px)), -0.003 * abs(px) * 10.0)
        d["mouthClose"] = (0.0, -0.005 * lip_u, 0.0)
    elif is_lower_lip:
        lip_l = 1.0 - smoothstep(0.0, 0.042, abs(px))
        d["mouthOpen"] = (0.0, -0.020 * lip_l, 0.001 * lip_l)
        d["mouthFunnel"] = (-px * 0.28, -0.008 * lip_l, 0.014 * lip_l)
        d["mouthPucker"] = (-px * 0.36, -0.004 * lip_l, 0.017 * lip_l)
        d["mouthSmile"] = (px * 0.22, 0.012 * smoothstep(0.010, 0.038, abs(px)), -0.003 * abs(px) * 10.0)
        d["mouthClose"] = (0.0, 0.005 * lip_l, 0.0)
    else:
        # Face skin around mouth corners for cohesive smile & funnel deformation
        corner_dist = math.sqrt((abs(px) - 0.032) ** 2 + (py - MOUTH_Y) ** 2)
        corner_w = (1.0 - smoothstep(0.0, 0.046, corner_dist)) * front_mask
        if corner_w > 0.01:
            sx = 0.007 * (1.0 if px >= 0 else -1.0) * corner_w
            d["mouthSmile"] = (sx, 0.0085 * corner_w, -0.0025 * corner_w)
            d["mouthFunnel"] = (-px * 0.16 * corner_w, 0.0, 0.008 * corner_w)
            d["mouthPucker"] = (-px * 0.22 * corner_w, 0.0, 0.010 * corner_w)
        # Subtle cheek lift on smile
        cheek_dist = math.sqrt((abs(px) - 0.058) ** 2 + (py - (HEAD_Y + 0.058)) ** 2)
        cheek_w = (1.0 - smoothstep(0.0, 0.045, cheek_dist)) * front_mask
        if cheek_w > 0.01:
            prev = d.get("mouthSmile", (0.0, 0.0, 0.0))
            d["mouthSmile"] = (prev[0], prev[1] + 0.0055 * cheek_w, prev[2] + 0.003 * cheek_w)

    return d


def build_parts() -> List[MeshPart]:
    face_skin = MeshPart("FaceSkin", 0, include_morphs=True)
    lips_part = MeshPart("Lips", 4, include_morphs=True)
    mouth_inner = MeshPart("MouthInterior", 5, include_morphs=False)
    teeth_part = MeshPart("UpperTeeth", 6, include_morphs=True)
    eyelids_part = MeshPart("Eyelids", 13, include_morphs=True)
    brows_part = MeshPart("Brows", 14, include_morphs=True)

    shirt_part = MeshPart("ShirtTeal", 1, include_morphs=False)
    collar_part = MeshPart("ShirtCollar", 2, include_morphs=False)
    buttons_part = MeshPart("ShirtButtons", 12, include_morphs=False)
    badge_part = MeshPart("AIBadge", 11, include_morphs=False)
    hair_part = MeshPart("HairEspresso", 3, include_morphs=False)

    sclera_l = MeshPart("EyeScleraL", 7, include_morphs=False)
    iris_l = MeshPart("EyeIrisL", 8, include_morphs=False)
    pupil_l = MeshPart("EyePupilL", 9, include_morphs=False)
    hi_l = MeshPart("EyeHighlightL", 10, include_morphs=False)

    sclera_r = MeshPart("EyeScleraR", 7, include_morphs=False)
    iris_r = MeshPart("EyeIrisR", 8, include_morphs=False)
    pupil_r = MeshPart("EyePupilR", 9, include_morphs=False)
    hi_r = MeshPart("EyeHighlightR", 10, include_morphs=False)

    # 1. Head sculpt (oval mentor proportions, soft cheeks, chin, nose pocket, carved mouth cavity recess)
    def head_deform(px, py, pz, dx, dy, dz, phi, theta):
        # Taper softly towards chin
        below = smoothstep(HEAD_Y + 0.06, HEAD_Y - 0.075, py)
        px *= 1.0 - 0.19 * below
        if dz > 0:
            # Slightly flatten front face plane & sculpt cheekbones
            pz -= 0.008 * smoothstep(0.4, 1.0, dz) * (1.0 - below * 0.4)
            cheek = math.exp(-((abs(px) - 0.056) / 0.032) ** 2 - ((py - (HEAD_Y + 0.062)) / 0.035) ** 2)
            pz += 0.009 * cheek
            # Subtle chin projection
            chin = math.exp(-(px / 0.038) ** 2 - ((py - (HEAD_Y - 0.052)) / 0.030) ** 2)
            pz += 0.011 * chin
            # Eye socket soft indent
            eye_ind_l = math.exp(-((px + 0.044) / 0.028) ** 2 - ((py - EYE_L_POS[1]) / 0.022) ** 2)
            eye_ind_r = math.exp(-((px - 0.044) / 0.028) ** 2 - ((py - EYE_R_POS[1]) / 0.022) ** 2)
            pz -= 0.011 * (eye_ind_l + eye_ind_r)
            # Carved mouth opening recess so dark mouth interior shows cleanly when jawOpen/mouthOpen
            m_recess = math.exp(-(px / 0.034) ** 2) * math.exp(-((py - MOUTH_Y) / 0.0115) ** 2)
            pz -= 0.026 * m_recess
            # Soft chin-to-neck curve under jaw
        else:
            # Slightly round back of cranium
            pz -= 0.008 * smoothstep(0.0, 0.8, -dy + 0.4)
        return px, py, pz

    def head_skin_fn(px, py, pz):
        if py < MOUTH_Y - 0.005 and pz > 0.035:
            jw = smoothstep(MOUTH_Y + 0.01, MOUTH_Y - 0.06, py) * 0.35
            return [(J_HEAD, 1.0 - jw), (J_JAW, jw)]
        if py < HEAD_Y - 0.02:
            nw = smoothstep(HEAD_Y - 0.02, HEAD_Y - 0.09, py) * 0.35
            return [(J_HEAD, 1.0 - nw), (J_NECK, nw)]
        return [(J_HEAD, 1.0)]

    def head_delta_fn(px, py, pz, dx, dy, dz):
        return face_morph_deltas(px, py, pz)

    add_ellipsoid(
        face_skin,
        center=(0.0, HEAD_Y + 0.088, 0.0),
        radii=(0.112, 0.145, 0.122),
        lat_segs=30,
        lon_segs=36,
        skin_pairs_fn=head_skin_fn,
        deform_fn=head_deform,
        delta_fn=head_delta_fn,
    )

    # Ears (gentle rounded human mentor ears)
    for side in (-1.0, 1.0):
        add_ellipsoid(
            face_skin,
            center=(side * 0.110, HEAD_Y + 0.080, -0.005),
            radii=(0.018, 0.032, 0.022),
            lat_segs=10,
            lon_segs=12,
            skin_pairs_fn=lambda *_: [(J_HEAD, 1.0)],
        )

    # Sculpted nose (bridge + friendly soft tip + tiny wings)
    def nose_deform(px, py, pz, dx, dy, dz, phi, theta):
        # Taper towards bridge top
        taper = smoothstep(NOSE_Y - 0.02, NOSE_Y + 0.036, py)
        px *= 1.0 - 0.35 * taper
        if dy < 0:
            pz += 0.006 * (-dy)
        return px, py, pz

    add_ellipsoid(
        face_skin,
        center=(0.0, NOSE_Y + 0.006, 0.116),
        radii=(0.016, 0.028, 0.022),
        lat_segs=12,
        lon_segs=14,
        skin_pairs_fn=lambda *_: [(J_HEAD, 1.0)],
        deform_fn=nose_deform,
    )
    add_ellipsoid(
        face_skin,
        center=(0.0, NOSE_Y - 0.011, 0.129),
        radii=(0.017, 0.012, 0.014),
        lat_segs=10,
        lon_segs=12,
        skin_pairs_fn=lambda *_: [(J_HEAD, 1.0)],
    )

    # 2. Dark recessed inner mouth cavity + soft upper teeth strip
    add_ellipsoid(
        mouth_inner,
        center=(0.0, MOUTH_Y, 0.095),
        radii=(0.034, 0.017, 0.015),
        lat_segs=10,
        lon_segs=12,
        skin_pairs_fn=lambda *_: [(J_HEAD, 1.0)],
    )

    # Upper teeth strip tucked gently behind upper lip (revealed smoothly on mouthOpen/jawOpen)
    def teeth_eval(u: float, v: float):
        ang = (u - 0.5) * 1.15
        x = 0.031 * math.sin(ang)
        z = 0.088 + 0.021 * math.cos(ang)
        y = MOUTH_Y + 0.001 + v * 0.0085
        return (x, y, z), (x * 0.96, y, z - 0.004)

    add_arc_ribbon(
        teeth_part,
        u_segs=10,
        v_segs=2,
        eval_fn=teeth_eval,
        skin_fn=lambda *_: [(J_HEAD, 1.0)],
        hint_fn=lambda u, v: (0.0, 0.0, 1.0),
        delta_fn=lambda px, py, pz, u, v: {"mouthOpen": (0.0, 0.003, 0.002)},
    )

    # 3. Sculpted Upper & Lower Lips (clear, warm, friendly smile curve at rest)
    def upper_lip_eval(u: float, v: float):
        t = (u - 0.5) * 2.0  # -1..1
        ang = t * 0.85
        x = 0.038 * math.sin(ang)
        cupid = 0.0022 * (1.0 - min(1.0, abs(t) * 2.2)) * math.sin(abs(t) * math.pi)
        smile_lift = 0.0032 * (t * t)
        thickness = 0.0068 * math.sqrt(max(0.08, 1.0 - t * t * 0.85))
        y_center = MOUTH_Y + 0.0035 + smile_lift + cupid
        y = y_center + (v - 0.5) * thickness
        z = 0.104 + 0.017 * math.cos(ang) + 0.003 * (1.0 - abs(v - 0.5) * 2.0)
        return (x, y, z), (x * 0.95, y, z - 0.007)

    add_arc_ribbon(
        lips_part,
        u_segs=16,
        v_segs=4,
        eval_fn=upper_lip_eval,
        skin_fn=lambda *_: [(J_HEAD, 1.0)],
        hint_fn=lambda u, v: (0.0, 0.15, 1.0),
        delta_fn=lambda px, py, pz, u, v: face_morph_deltas(px, py, pz, is_upper_lip=True),
    )

    def lower_lip_eval(u: float, v: float):
        t = (u - 0.5) * 2.0
        ang = t * 0.82
        x = 0.036 * math.sin(ang)
        smile_lift = 0.0030 * (t * t)
        thickness = 0.0085 * math.sqrt(max(0.08, 1.0 - t * t * 0.82))
        y_center = MOUTH_Y - 0.0040 + smile_lift
        y = y_center + (v - 0.5) * thickness
        z = 0.103 + 0.0165 * math.cos(ang) + 0.0035 * (1.0 - abs(v - 0.5) * 2.0)
        return (x, y, z), (x * 0.95, y, z - 0.007)

    add_arc_ribbon(
        lips_part,
        u_segs=16,
        v_segs=4,
        eval_fn=lower_lip_eval,
        skin_fn=lambda *_: [(J_HEAD, 0.65), (J_JAW, 0.35)],
        hint_fn=lambda u, v: (0.0, -0.15, 1.0),
        delta_fn=lambda px, py, pz, u, v: face_morph_deltas(px, py, pz, is_lower_lip=True),
    )

    # 4. Expressive layered eyes (left & right separate parts for clean EyeLeft/EyeRight gaze bone rigging)
    for is_left, (ex, ey, ez), j_eye, sc_p, ir_p, pu_p, hi_p in [
        (True, EYE_L_POS, J_EYE_L, sclera_l, iris_l, pupil_l, hi_l),
        (False, EYE_R_POS, J_EYE_R, sclera_r, iris_r, pupil_r, hi_r),
    ]:
        eye_skin = lambda *_, j=j_eye: [(j, 1.0)]
        # Sclera sphere
        add_ellipsoid(sc_p, (ex, ey, ez), (0.019, 0.0185, 0.0185), 14, 18, eye_skin)
        # Hazel iris disc (slightly forward)
        add_ellipsoid(ir_p, (ex, ey, ez + 0.0145), (0.0108, 0.0108, 0.0055), 10, 14, eye_skin)
        # Deep pupil
        add_ellipsoid(pu_p, (ex, ey, ez + 0.0180), (0.0058, 0.0058, 0.0032), 8, 12, eye_skin)
        # Crisp bright catchlight slightly up-right
        add_ellipsoid(hi_p, (ex + 0.0038, ey + 0.0040, ez + 0.0205), (0.0026, 0.0026, 0.0018), 6, 8, eye_skin)

        # Upper eyelid shell (drops down cleanly over iris/pupil on eyeBlinkLeft/Right)
        blink_key = "eyeBlinkLeft" if is_left else "eyeBlinkRight"

        def make_upper_lid(cx, cy, cz, bk):
            def eval_lid(u: float, v: float):
                ang_x = (u - 0.5) * 1.65
                # Open state sits above center of eye; v=0 is bottom edge of upper lid
                elev = 0.25 + v * 0.85
                r = 0.0218
                lx = cx + r * math.sin(ang_x) * math.cos(elev * 0.55)
                ly = cy + r * math.sin(elev * 0.90) + 0.0015
                lz = cz + r * math.cos(ang_x) * math.cos(elev * 0.55)
                return (lx, ly, lz), (lx, ly, lz - 0.0032)

            def delta_lid(px, py, pz, u, v):
                drop = (1.0 - v * 0.75) * 0.026
                return {bk: (0.0, -drop, 0.003 * (1.0 - v))}

            return eval_lid, delta_lid

        ul_eval, ul_delta = make_upper_lid(ex, ey, ez, blink_key)
        add_arc_ribbon(
            eyelids_part,
            u_segs=12,
            v_segs=4,
            eval_fn=ul_eval,
            skin_fn=lambda *_: [(J_HEAD, 1.0)],
            hint_fn=lambda u, v: (0.0, 0.35, 0.95),
            delta_fn=ul_delta,
        )

        # Subtle lower eyelid rim (rises gently on blink & smile)
        def make_lower_lid(cx, cy, cz, bk):
            def eval_lid(u: float, v: float):
                ang_x = (u - 0.5) * 1.55
                elev = -0.35 - (1.0 - v) * 0.38
                r = 0.0215
                lx = cx + r * math.sin(ang_x) * math.cos(elev * 0.55)
                ly = cy + r * math.sin(elev * 0.95) - 0.001
                lz = cz + r * math.cos(ang_x) * math.cos(elev * 0.55)
                return (lx, ly, lz), (lx, ly, lz - 0.003)

            def delta_lid(px, py, pz, u, v):
                lift = v * 0.011
                return {
                    bk: (0.0, lift, 0.002 * v),
                    "mouthSmile": (0.0, lift * 0.25, 0.0),
                }

            return eval_lid, delta_lid

        ll_eval, ll_delta = make_lower_lid(ex, ey, ez, blink_key)
        add_arc_ribbon(
            eyelids_part,
            u_segs=10,
            v_segs=2,
            eval_fn=ll_eval,
            skin_fn=lambda *_: [(J_HEAD, 1.0)],
            hint_fn=lambda u, v: (0.0, -0.30, 0.95),
            delta_fn=ll_delta,
        )

    # 5. Friendly sculpted eyebrows
    for is_left, side in [(True, -1.0), (False, 1.0)]:
        def make_brow(s, left_flag):
            def eval_brow(u: float, v: float):
                # u from inner to outer
                bx = s * (0.018 + u * 0.046)
                arch = 0.009 * math.sin(u * math.pi * 0.88)
                thick = 0.0095 * (1.0 - 0.42 * u)
                by = BROW_Y + arch + (v - 0.5) * thick
                bz = 0.114 - 0.026 * (u * u)
                return (bx, by, bz + 0.006), (bx, by, bz)

            def delta_brow(px, py, pz, u, v):
                up = 0.011 * (0.55 + 0.45 * (1.0 - u))
                if left_flag:
                    think = (0.0, 0.007 * (1.0 - u) - 0.003 * u, 0.0)
                else:
                    think = (0.0, -0.004 * (1.0 - u), 0.0)
                return {"browUp": (0.0, up, 0.0), "browSoftThink": think}

            return eval_brow, delta_brow

        b_eval, b_delta = make_brow(side, is_left)
        add_arc_ribbon(
            brows_part,
            u_segs=10,
            v_segs=3,
            eval_fn=b_eval,
            skin_fn=lambda *_: [(J_HEAD, 1.0)],
            hint_fn=lambda u, v, s=side: (s * 0.15, 0.25, 0.95),
            delta_fn=b_delta,
        )

    # 6. Styled dark espresso hair (full sculpted mentor hairstyle with side sweep)
    def hair_deform(px, py, pz, dx, dy, dz, phi, theta):
        # Lift crown slightly and sweep left-to-right volume
        if py > HEAD_Y + 0.14:
            py += 0.016 * math.sin(clamp((px + 0.08) / 0.16, 0.0, 1.0) * math.pi)
        # Carve open front face zone cleanly so brows, eyes, nose, mouth are completely unobstructed
        if pz > 0.02 and py < HEAD_Y + 0.165:
            # Pull hair slightly back along the hairline
            line_y = HEAD_Y + 0.158 + 0.016 * math.exp(-((px - 0.03) / 0.06) ** 2)
            if py < line_y and abs(px) < 0.095:
                pz -= 0.088 * smoothstep(line_y, line_y - 0.055, py) * (1.0 - smoothstep(0.065, 0.098, abs(px)))
        return px, py, pz

    add_ellipsoid(
        hair_part,
        center=(0.0, HEAD_Y + 0.118, -0.012),
        radii=(0.123, 0.130, 0.128),
        lat_segs=22,
        lon_segs=28,
        skin_pairs_fn=lambda *_: [(J_HEAD, 1.0)],
        deform_fn=hair_deform,
    )
    # Soft front swept fringe / wave on top forehead (clear of brows)
    add_ellipsoid(
        hair_part,
        center=(-0.025, HEAD_Y + 0.212, 0.052),
        radii=(0.088, 0.038, 0.072),
        lat_segs=12,
        lon_segs=16,
        skin_pairs_fn=lambda *_: [(J_HEAD, 1.0)],
    )
    add_ellipsoid(
        hair_part,
        center=(0.052, HEAD_Y + 0.198, 0.044),
        radii=(0.062, 0.032, 0.064),
        lat_segs=10,
        lon_segs=14,
        skin_pairs_fn=lambda *_: [(J_HEAD, 1.0)],
    )
    # Side locks framing temples (behind ears)
    for side in (-1.0, 1.0):
        add_ellipsoid(
            hair_part,
            center=(side * 0.106, HEAD_Y + 0.108, 0.010),
            radii=(0.022, 0.064, 0.036),
            lat_segs=10,
            lon_segs=12,
            skin_pairs_fn=lambda *_: [(J_HEAD, 1.0)],
        )

    # 7. Neck smoothly connecting chest/collar to head
    neck_segs = 22
    neck_rings = []
    for y_val, rx, rz, skin in [
        (0.415, 0.060, 0.058, [(J_CHEST, 0.70), (J_NECK, 0.30)]),
        (0.460, 0.052, 0.050, [(J_NECK, 0.85), (J_CHEST, 0.15)]),
        (0.515, 0.050, 0.049, [(J_NECK, 0.75), (J_HEAD, 0.25)]),
        (0.575, 0.054, 0.053, [(J_HEAD, 0.70), (J_NECK, 0.30)]),
    ]:
        pts = [
            (rx * math.sin(2.0 * math.pi * s / neck_segs), y_val, rz * math.cos(2.0 * math.pi * s / neck_segs))
            for s in range(neck_segs)
        ]
        neck_rings.append((pts, skin))
    add_tube_loft(face_skin, neck_rings, cap_bottom=True, cap_top=True)

    # 8. Upper torso & shoulders in Lagoon Teal collared polo shirt (#158A83)
    torso_segs = 28
    torso_specs = [
        # (y, rx, rz, skin)
        (0.020, 0.175, 0.105, [(J_PELVIS, 0.65), (J_SPINE, 0.35)]),
        (0.110, 0.186, 0.112, [(J_SPINE, 0.75), (J_PELVIS, 0.25)]),
        (0.215, 0.205, 0.122, [(J_SPINE, 0.35), (J_CHEST, 0.65)]),
        (0.320, 0.232, 0.126, [(J_CHEST, 0.85), (J_SPINE, 0.15)]),
        (0.390, 0.215, 0.108, [(J_CHEST, 0.85), (J_NECK, 0.15)]),
        (0.435, 0.128, 0.082, [(J_CHEST, 0.60), (J_NECK, 0.40)]),
    ]
    torso_rings = []
    for y_val, rx, rz, skin in torso_specs:
        pts = []
        for s in range(torso_segs):
            ang = 2.0 * math.pi * s / torso_segs
            sx = math.sin(ang)
            cz = math.cos(ang)
            # Subtle shoulder-blade & chest flatness
            z_mod = rz * cz * (1.06 if cz > 0 else 0.94)
            pts.append((rx * sx, y_val, z_mod))
        torso_rings.append((pts, skin))
    add_tube_loft(shirt_part, torso_rings, cap_bottom=True, cap_top=True)

    # Rounded shoulders & upper arm caps smoothly blended into torso
    for side in (-1.0, 1.0):
        sh_joint = J_SHOULDER_L if side < 0 else J_SHOULDER_R
        add_ellipsoid(
            shirt_part,
            center=(side * 0.212, 0.340, -0.004),
            radii=(0.072, 0.095, 0.092),
            lat_segs=14,
            lon_segs=16,
            skin_pairs_fn=lambda *_, sj=sh_joint: [(J_CHEST, 0.60), (sj, 0.40)],
        )
        add_ellipsoid(
            shirt_part,
            center=(side * 0.242, 0.235, -0.006),
            radii=(0.060, 0.125, 0.072),
            lat_segs=12,
            lon_segs=14,
            skin_pairs_fn=lambda *_, sj=sh_joint: [(sj, 0.72), (J_CHEST, 0.28)],
        )

    # Raised darker-teal polo collar + crisp button placket
    collar_segs = 24
    collar_rings = []
    for y_val, rx, rz in [(0.422, 0.088, 0.078), (0.456, 0.074, 0.068)]:
        pts = []
        for s in range(collar_segs):
            ang = 2.0 * math.pi * s / collar_segs
            x = rx * math.sin(ang)
            z = rz * math.cos(ang)
            # Subtle V dip in front center
            y_dip = 0.024 * math.exp(-(x / 0.036) ** 2) if z > 0 else 0.0
            pts.append((x, y_val - y_dip, z))
        collar_rings.append((pts, [(J_CHEST, 0.65), (J_NECK, 0.35)]))
    add_tube_loft(collar_part, collar_rings, cap_bottom=False, cap_top=True)

    # Front placket strip
    def placket_eval(u: float, v: float):
        x = (u - 0.5) * 0.036
        y = 0.295 + v * 0.125
        z = 0.121 - 0.015 * ((v - 0.25) ** 2)
        return (x, y, z + 0.006), (x, y, z - 0.004)

    add_arc_ribbon(
        collar_part,
        u_segs=4,
        v_segs=6,
        eval_fn=placket_eval,
        skin_fn=lambda *_: [(J_CHEST, 1.0)],
        hint_fn=lambda u, v: (0.0, 0.1, 1.0),
    )

    # Two warm cream buttons on the placket
    for by in (0.376, 0.332):
        add_ellipsoid(
            buttons_part,
            center=(0.0, by, 0.128),
            radii=(0.0085, 0.0085, 0.0042),
            lat_segs=8,
            lon_segs=10,
            skin_pairs_fn=lambda *_: [(J_CHEST, 1.0)],
        )

    # Small warm-gold AI mentor sparkle badge on left chest (viewer right)
    # Rounded coin medallion + soft tilted diamond flare
    badge_cx, badge_cy, badge_cz = 0.095, 0.338, 0.118
    add_ellipsoid(
        badge_part,
        center=(badge_cx, badge_cy, badge_cz),
        radii=(0.021, 0.021, 0.006),
        lat_segs=10,
        lon_segs=14,
        skin_pairs_fn=lambda *_: [(J_CHEST, 1.0)],
    )
    add_ellipsoid(
        buttons_part,
        center=(badge_cx, badge_cy, badge_cz + 0.0055),
        radii=(0.010, 0.010, 0.0025),
        lat_segs=6,
        lon_segs=8,
        skin_pairs_fn=lambda *_: [(J_CHEST, 1.0)],
    )

    parts = [
        face_skin, lips_part, mouth_inner, teeth_part, eyelids_part, brows_part,
        shirt_part, collar_part, buttons_part, badge_part, hair_part,
        sclera_l, iris_l, pupil_l, hi_l,
        sclera_r, iris_r, pupil_r, hi_r,
    ]
    for p in parts:
        p.recompute_smooth_normals()
    return parts


def invert_translation_4x4(pos: Vec3) -> List[float]:
    # Column-major glTF inverse bind matrix for translation-only rest pose
    return [
        1.0, 0.0, 0.0, 0.0,
        0.0, 1.0, 0.0, 0.0,
        0.0, 0.0, 1.0, 0.0,
        -pos[0], -pos[1], -pos[2], 1.0,
    ]


class BinBuilder:
    def __init__(self):
        self.buf = bytearray()
        self.buffer_views: List[dict] = []
        self.accessors: List[dict] = []

    def _pad4(self):
        rem = len(self.buf) % 4
        if rem:
            self.buf.extend(b"\x00" * (4 - rem))

    def add_bytes(self, data: bytes, target: int | None = None) -> int:
        self._pad4()
        offset = len(self.buf)
        self.buf.extend(data)
        bv = {"buffer": 0, "byteOffset": offset, "byteLength": len(data)}
        if target is not None:
            bv["target"] = target
        idx = len(self.buffer_views)
        self.buffer_views.append(bv)
        return idx

    def add_vec3_f32(self, items: Sequence[Vec3], target: int | None = 34962, with_minmax: bool = False) -> int:
        raw = b"".join(struct.pack("<3f", x, y, z) for x, y, z in items)
        bv = self.add_bytes(raw, target=target)
        acc = {
            "bufferView": bv,
            "componentType": 5126,
            "count": len(items),
            "type": "VEC3",
        }
        if with_minmax and items:
            xs = [v[0] for v in items]
            ys = [v[1] for v in items]
            zs = [v[2] for v in items]
            acc["min"] = [round(min(xs), 6), round(min(ys), 6), round(min(zs), 6)]
            acc["max"] = [round(max(xs), 6), round(max(ys), 6), round(max(zs), 6)]
        idx = len(self.accessors)
        self.accessors.append(acc)
        return idx

    def add_vec4_f32(self, items: Sequence[Vec4], target: int | None = 34962) -> int:
        raw = b"".join(struct.pack("<4f", x, y, z, w) for x, y, z, w in items)
        bv = self.add_bytes(raw, target=target)
        idx = len(self.accessors)
        self.accessors.append({
            "bufferView": bv,
            "componentType": 5126,
            "count": len(items),
            "type": "VEC4",
        })
        return idx

    def add_vec4_u8(self, items: Sequence[Tuple[int, int, int, int]], target: int | None = 34962) -> int:
        raw = b"".join(struct.pack("<4B", a, b, c, d) for a, b, c, d in items)
        bv = self.add_bytes(raw, target=target)
        idx = len(self.accessors)
        self.accessors.append({
            "bufferView": bv,
            "componentType": 5121,
            "count": len(items),
            "type": "VEC4",
        })
        return idx

    def add_indices_u16(self, items: Sequence[int]) -> int:
        raw = struct.pack(f"<{len(items)}H", *items)
        bv = self.add_bytes(raw, target=34963)
        idx = len(self.accessors)
        self.accessors.append({
            "bufferView": bv,
            "componentType": 5123,
            "count": len(items),
            "type": "SCALAR",
            "min": [min(items)] if items else [0],
            "max": [max(items)] if items else [0],
        })
        return idx

    def add_scalar_f32(self, items: Sequence[float]) -> int:
        raw = struct.pack(f"<{len(items)}f", *items)
        bv = self.add_bytes(raw, target=None)
        idx = len(self.accessors)
        self.accessors.append({
            "bufferView": bv,
            "componentType": 5126,
            "count": len(items),
            "type": "SCALAR",
            "min": [round(min(items), 6)] if items else [0.0],
            "max": [round(max(items), 6)] if items else [0.0],
        })
        return idx

    def add_mat4_f32(self, matrices: Sequence[List[float]]) -> int:
        raw = b"".join(struct.pack("<16f", *m) for m in matrices)
        bv = self.add_bytes(raw, target=None)
        idx = len(self.accessors)
        self.accessors.append({
            "bufferView": bv,
            "componentType": 5126,
            "count": len(matrices),
            "type": "MAT4",
        })
        return idx


def build_animation(
    bb: BinBuilder,
    name: str,
    duration: float,
    samples: int,
    node_offset: int,
    channel_eval,
) -> dict:
    times = [duration * i / (samples - 1) for i in range(samples)]
    t_acc = bb.add_scalar_f32(times)
    track_data: Dict[int, List[Vec4]] = {}
    for t in times:
        rots = channel_eval(t, duration)
        for j, q in rots.items():
            track_data.setdefault(j, []).append(q)

    samplers: List[dict] = []
    channels: List[dict] = []
    for j in sorted(track_data.keys()):
        out_acc = bb.add_vec4_f32(track_data[j], target=None)
        si = len(samplers)
        samplers.append({"input": t_acc, "output": out_acc, "interpolation": "LINEAR"})
        channels.append({"sampler": si, "target": {"node": node_offset + j, "path": "rotation"}})
    return {"name": name, "samplers": samplers, "channels": channels}


def build_glb_bytes() -> Tuple[bytes, dict]:
    parts = build_parts()
    bb = BinBuilder()

    # Nodes 0..10 are skeleton joints
    nodes: List[dict] = []
    children_map: Dict[int, List[int]] = {i: [] for i in range(len(JOINT_DEFS))}
    for i, (_, parent, _) in enumerate(JOINT_DEFS):
        if parent >= 0:
            children_map[parent].append(i)

    for i, (jname, _, trans) in enumerate(JOINT_DEFS):
        node: dict = {
            "name": jname,
            "translation": [round(trans[0], 5), round(trans[1], 5), round(trans[2], 5)],
        }
        if children_map[i]:
            node["children"] = children_map[i]
        nodes.append(node)

    inv_bind_acc = bb.add_mat4_f32([invert_translation_4x4(p) for p in JOINT_WORLD])
    skin_index = 0
    skins = [{
        "name": "CoachProtoSkin",
        "inverseBindMatrices": inv_bind_acc,
        "skeleton": J_ROOT,
        "joints": list(range(len(JOINT_DEFS))),
    }]

    meshes: List[dict] = []
    root_children: List[int] = [J_ROOT]

    for p in parts:
        pos_acc = bb.add_vec3_f32(p.positions, with_minmax=True)
        norm_acc = bb.add_vec3_f32(p.normals)
        joints_acc = bb.add_vec4_u8(p.joints)
        weights_acc = bb.add_vec4_f32(p.weights)
        idx_acc = bb.add_indices_u16(p.indices)
        prim: dict = {
            "attributes": {
                "POSITION": pos_acc,
                "NORMAL": norm_acc,
                "JOINTS_0": joints_acc,
                "WEIGHTS_0": weights_acc,
            },
            "indices": idx_acc,
            "material": p.material_index,
        }
        mesh_def: dict = {"name": f"{p.name}Mesh", "primitives": [prim]}
        if p.include_morphs:
            targets = []
            for ti in range(len(ORDERED_MORPH_TARGETS)):
                d_acc = bb.add_vec3_f32(p.morph_deltas[ti], target=None, with_minmax=True)
                targets.append({"POSITION": d_acc})
            prim["targets"] = targets
            mesh_def["weights"] = [0.0] * len(ORDERED_MORPH_TARGETS)
            mesh_def["extras"] = {"targetNames": list(ORDERED_MORPH_TARGETS)}
        mi = len(meshes)
        meshes.append(mesh_def)
        ni = len(nodes)
        nodes.append({"name": p.name, "mesh": mi, "skin": skin_index})
        root_children.append(ni)

    # 3 keyframed skeletal animation clips
    def eval_idle_listen(t: float, dur: float) -> Dict[int, Vec4]:
        ph = 2.0 * math.pi * t / dur
        return {
            J_CHEST: euler_xyz_to_quat(math.radians(1.1 * math.sin(ph)), 0.0, 0.0),
            J_NECK: euler_xyz_to_quat(math.radians(0.7 * math.sin(ph + 0.5)), 0.0, 0.0),
            J_HEAD: euler_xyz_to_quat(
                math.radians(1.5 * math.sin(ph + 0.3)),
                math.radians(2.6 * math.sin(ph * 0.5)),
                math.radians(1.8 * math.sin(ph * 0.5 + 0.8)),
            ),
            J_EYE_L: euler_xyz_to_quat(0.0, math.radians(1.5 * math.sin(ph * 0.5)), 0.0),
            J_EYE_R: euler_xyz_to_quat(0.0, math.radians(1.5 * math.sin(ph * 0.5)), 0.0),
        }

    def eval_speaking(t: float, dur: float) -> Dict[int, Vec4]:
        ph = 2.0 * math.pi * t / dur
        return {
            J_CHEST: euler_xyz_to_quat(math.radians(1.8 * math.sin(ph)), math.radians(1.2 * math.sin(ph * 2.0)), 0.0),
            J_NECK: euler_xyz_to_quat(math.radians(1.4 * math.sin(ph * 2.0 + 0.4)), 0.0, 0.0),
            J_HEAD: euler_xyz_to_quat(
                math.radians(3.4 * math.sin(ph * 2.0)),
                math.radians(4.2 * math.sin(ph + 0.3)),
                math.radians(2.6 * math.cos(ph)),
            ),
            # Subtle jaw companion sway (primary lip-sync driven by morph targets)
            J_JAW: euler_xyz_to_quat(math.radians(max(0.0, 2.2 * math.sin(ph * 3.0))), 0.0, 0.0),
        }

    def eval_thinking(t: float, dur: float) -> Dict[int, Vec4]:
        ph = 2.0 * math.pi * t / dur
        return {
            J_CHEST: euler_xyz_to_quat(math.radians(-0.8 * math.sin(ph)), math.radians(-2.0), 0.0),
            J_HEAD: euler_xyz_to_quat(
                math.radians(-3.2 + 1.1 * math.sin(ph)),
                math.radians(6.5 + 1.5 * math.sin(ph * 0.5)),
                math.radians(-4.8 + 1.0 * math.sin(ph)),
            ),
            J_EYE_L: euler_xyz_to_quat(math.radians(-5.5), math.radians(7.0), 0.0),
            J_EYE_R: euler_xyz_to_quat(math.radians(-5.5), math.radians(7.0), 0.0),
        }

    animations = [
        build_animation(bb, "idle_listen", 4.0, 17, 0, eval_idle_listen),
        build_animation(bb, "speaking", 2.4, 17, 0, eval_speaking),
        build_animation(bb, "thinking", 3.2, 17, 0, eval_thinking),
    ]

    gltf = {
        "asset": {
            "version": "2.0",
            "generator": "MeebaSpeak-CoachPrototype-GLB-Generator-1.0",
        },
        "scene": 0,
        "scenes": [{"name": "CoachPrototypeScene", "nodes": root_children}],
        "nodes": nodes,
        "skins": skins,
        "meshes": meshes,
        "materials": MATERIALS,
        "animations": animations,
        "bufferViews": bb.buffer_views,
        "accessors": bb.accessors,
        "buffers": [{"byteLength": len(bb.buf)}],
    }

    # Pad JSON chunk with spaces to 4-byte boundary
    json_bytes = json.dumps(gltf, separators=(",", ":")).encode("utf-8")
    json_pad = (4 - (len(json_bytes) % 4)) % 4
    json_bytes += b" " * json_pad

    # Pad BIN chunk with zero bytes to 4-byte boundary
    bin_bytes = bytes(bb.buf)
    bin_pad = (4 - (len(bin_bytes) % 4)) % 4
    bin_bytes += b"\x00" * bin_pad

    total_len = 12 + 8 + len(json_bytes) + 8 + len(bin_bytes)
    out = bytearray()
    out.extend(struct.pack("<III", 0x46546C67, 2, total_len))
    out.extend(struct.pack("<II", len(json_bytes), 0x4E4F534A))
    out.extend(json_bytes)
    out.extend(struct.pack("<II", len(bin_bytes), 0x004E4942))
    out.extend(bin_bytes)
    return bytes(out), gltf


def validate_glb_bytes(data: bytes) -> dict:
    assert len(data) >= 28, f"GLB too short: {len(data)}"
    magic, version, declared_len = struct.unpack_from("<III", data, 0)
    assert magic == 0x46546C67, f"Bad magic: {hex(magic)}"
    assert version == 2, f"Bad version: {version}"
    assert declared_len == len(data), f"Length mismatch: declared={declared_len} actual={len(data)}"

    j_len, j_type = struct.unpack_from("<II", data, 12)
    assert j_type == 0x4E4F534A, f"First chunk not JSON: {hex(j_type)}"
    doc = json.loads(data[20:20 + j_len].decode("utf-8").rstrip(" "))

    b_off = 20 + j_len
    b_len, b_type = struct.unpack_from("<II", data, b_off)
    assert b_type == 0x004E4942, f"Second chunk not BIN: {hex(b_type)}"
    bin_start = b_off + 8
    assert bin_start + b_len == len(data), "Trailing bytes after BIN chunk"

    assert len(doc.get("images", [])) == 0, "Unexpected external/embedded images"
    assert len(doc.get("textures", [])) == 0, "Unexpected textures"
    assert len(doc["skins"]) == 1, "Expected 1 skin"
    joints = doc["skins"][0]["joints"]
    assert len(joints) == 11, f"Expected 11 joints, got {len(joints)}"
    joint_names = [doc["nodes"][j]["name"] for j in joints]
    for required in ("Head", "Neck", "Jaw", "EyeLeft", "EyeRight", "Chest", "Spine"):
        assert required in joint_names, f"Missing required joint: {required}"

    clip_names = [a["name"] for a in doc["animations"]]
    for required in ("idle_listen", "speaking", "thinking"):
        assert required in clip_names, f"Missing animation clip: {required}"

    total_verts = 0
    total_tris = 0
    morph_meshes = 0
    min_pt = [1e9, 1e9, 1e9]
    max_pt = [-1e9, -1e9, -1e9]
    nonzero_morph_deltas = [0.0] * len(ORDERED_MORPH_TARGETS)

    for mesh in doc["meshes"]:
        prim = mesh["primitives"][0]
        pos_acc = doc["accessors"][prim["attributes"]["POSITION"]]
        total_verts += pos_acc["count"]
        for k in range(3):
            min_pt[k] = min(min_pt[k], pos_acc["min"][k])
            max_pt[k] = max(max_pt[k], pos_acc["max"][k])
        idx_acc = doc["accessors"][prim["indices"]]
        total_tris += idx_acc["count"] // 3

        # Verify normalized skin weights sum ~= 1.0
        w_acc = doc["accessors"][prim["attributes"]["WEIGHTS_0"]]
        w_bv = doc["bufferViews"][w_acc["bufferView"]]
        w_base = bin_start + w_bv["byteOffset"]
        for i in range(w_acc["count"]):
            w0, w1, w2, w3 = struct.unpack_from("<4f", data, w_base + i * 16)
            s = w0 + w1 + w2 + w3
            assert abs(s - 1.0) < 0.002, f"Unnormalized weight sum {s} in {mesh['name']} v={i}"

        # Verify morph targets
        if "targets" in prim:
            morph_meshes += 1
            tnames = mesh["extras"]["targetNames"]
            assert tnames == ORDERED_MORPH_TARGETS, f"Target order mismatch in {mesh['name']}: {tnames}"
            assert len(prim["targets"]) == len(ORDERED_MORPH_TARGETS)
            for ti, target in enumerate(prim["targets"]):
                da = doc["accessors"][target["POSITION"]]
                mag = max(abs(x) for x in da["min"]) + max(abs(x) for x in da["max"])
                nonzero_morph_deltas[ti] = max(nonzero_morph_deltas[ti], mag)

    assert morph_meshes >= 4, f"Expected >= 4 morph-enabled meshes, got {morph_meshes}"
    for ti, tname in enumerate(ORDERED_MORPH_TARGETS):
        assert nonzero_morph_deltas[ti] > 0.004, f"Morph target {tname} delta too weak: {nonzero_morph_deltas[ti]}"

    return {
        "bytes": len(data),
        "meshes": len(doc["meshes"]),
        "materials": len(doc["materials"]),
        "joints": len(joints),
        "jointNames": joint_names,
        "clips": clip_names,
        "morphMeshes": morph_meshes,
        "totalVerts": total_verts,
        "totalTris": total_tris,
        "bboxMin": [round(x, 3) for x in min_pt],
        "bboxMax": [round(x, 3) for x in max_pt],
        "morphMaxDeltas": {ORDERED_MORPH_TARGETS[i]: round(nonzero_morph_deltas[i], 4) for i in range(len(ORDERED_MORPH_TARGETS))},
    }


def main():
    out_path = sys.argv[1] if len(sys.argv) > 1 else "app/src/main/assets/avatar_prototype/meeba_coach_proto.glb"
    os.makedirs(os.path.dirname(os.path.abspath(out_path)), exist_ok=True)
    glb_bytes, _ = build_glb_bytes()
    with open(out_path, "wb") as f:
        f.write(glb_bytes)

    # Read back from disk and strictly validate binary structure
    with open(out_path, "rb") as f:
        disk_bytes = f.read()
    report = validate_glb_bytes(disk_bytes)
    print(f"GENERATED & VALIDATED: {out_path}")
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
