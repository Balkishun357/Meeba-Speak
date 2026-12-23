#!/usr/bin/env python3
"""Generate the brand-new Meeba AI Coach v2 glTF 2.0 binary (.glb) with:
- Embedded high-resolution PNG PBR textures (created via ImageMagick `convert` + DejaVu Sans):
    * Lagoon Teal pique polo fabric + crisp white trim + exact yellow-to-teal "M" logo
      and antialiased white "meeba / AI Coach" chest badge.
    * Rich warm dark-brown radial eye iris + pupil + studio catchlights.
    * Warm South Asian honey-tan skin tonal gradient with subtle cheek blush.
    * Directional dark espresso hair strand micro-texture.
- Smooth sculpted upper-body anatomy matching the approved visual reference:
    * Continuous oval head, sculpted cheeks, chin, jawline, eye sockets, nose, ears, neck.
    * Real carved mouth aperture + dark oral cavity + upper & lower teeth rows + tongue.
    * Thick sculpted swept-back espresso hair wave locks.
    * Collared Lagoon Teal polo shirt with crisp white collar/sleeve trim, placket & buttons.
    * Clavicles, arms, forearms, wrists, and 5-finger articulated hands (welcoming right hand!).
- 30 exact facial morph targets (19 L/R facial controls + 11 speech visemes) with real deltas.
- 6 keyframed skeletal animation clips (`idle_listen`, `talk_calm`, `talk_encouraging`,
  `think_brief`, `nod_warm`, `interrupted`).

Note: Honest engineering label — this is a rich, smooth, UV-textured programmatic 3D asset
built locally without Blender/ZBrush. It is dramatically more expressive than earlier capsule
prototypes and supports instant drop-in replacement by a future artist-sculpted Blender GLB.
"""

from __future__ import annotations

import json
import math
import os
import struct
import subprocess
import sys
import tempfile
from typing import Dict, List, Sequence, Tuple

Vec2 = Tuple[float, float]
Vec3 = Tuple[float, float, float]
Vec4 = Tuple[float, float, float, float]

ORDERED_MORPH_TARGETS = [
    # 19 L/R facial controls
    "jawOpen",
    "mouthOpen",
    "mouthClose",
    "mouthSmileLeft",
    "mouthSmileRight",
    "mouthFrownLeft",
    "mouthFrownRight",
    "mouthFunnel",
    "mouthPucker",
    "mouthStretchLeft",
    "mouthStretchRight",
    "cheekRaiseLeft",
    "cheekRaiseRight",
    "eyeBlinkLeft",
    "eyeBlinkRight",
    "browUpLeft",
    "browUpRight",
    "browDownLeft",
    "browDownRight",
    # 11 speech visemes
    "viseme_sil",
    "viseme_AA",
    "viseme_EE",
    "viseme_OH",
    "viseme_OO",
    "viseme_FV",
    "viseme_MBP",
    "viseme_L",
    "viseme_WQ",
    "viseme_TH",
    "viseme_CH",
]

# Joint layout (39 bones: core + clavicles + arms + wrists + 5 fingers x 2 segments per hand)
JOINT_DEFS: List[Tuple[str, int, Vec3]] = []
JOINT_INDEX: Dict[str, int] = {}


def add_joint(name: str, parent_name: str | None, local_pos: Vec3) -> int:
    idx = len(JOINT_DEFS)
    p_idx = -1 if parent_name is None else JOINT_INDEX[parent_name]
    JOINT_DEFS.append((name, p_idx, local_pos))
    JOINT_INDEX[name] = idx
    return idx


J_ROOT = add_joint("Root", None, (0.0, 0.0, 0.0))
J_PELVIS = add_joint("Pelvis", "Root", (0.0, 0.06, 0.0))
J_SPINE = add_joint("Spine", "Pelvis", (0.0, 0.11, 0.0))
J_CHEST = add_joint("Chest", "Spine", (0.0, 0.14, 0.0))
J_NECK = add_joint("Neck", "Chest", (0.0, 0.15, 0.0))
J_HEAD = add_joint("Head", "Neck", (0.0, 0.125, 0.0))
J_JAW = add_joint("Jaw", "Head", (0.0, 0.025, 0.025))
J_TONGUE = add_joint("Tongue", "Jaw", (0.0, -0.008, 0.062))
J_EYE_L = add_joint("EyeLeft", "Head", (-0.044, 0.098, 0.094))
J_EYE_R = add_joint("EyeRight", "Head", (0.044, 0.098, 0.094))

# Left arm (viewer's right, relaxed welcoming posture slightly down)
J_CLAV_L = add_joint("ClavicleL", "Chest", (-0.07, 0.115, 0.0))
J_UARM_L = add_joint("UpperArmL", "ClavicleL", (-0.145, -0.015, 0.0))
J_FARM_L = add_joint("ForearmL", "UpperArmL", (-0.055, -0.175, 0.015))
J_HAND_L = add_joint("HandL", "ForearmL", (-0.020, -0.150, 0.030))

# Right arm (viewer's left, SIGNATURE welcoming open hand extending softly forward!)
J_CLAV_R = add_joint("ClavicleR", "Chest", (0.07, 0.115, 0.0))
J_UARM_R = add_joint("UpperArmR", "ClavicleR", (0.145, -0.015, 0.010))
J_FARM_R = add_joint("ForearmR", "UpperArmR", (0.055, -0.155, 0.095))
J_HAND_R = add_joint("HandR", "ForearmR", (-0.018, -0.010, 0.145))

# Finger bones on left & right hands
FINGER_NAMES = ["Thumb", "Index", "Middle", "Ring", "Pinky"]
for side_char, hand_name, dir_x, fwd_z in [
    ("L", "HandL", -1.0, 0.02),
    ("R", "HandR", 1.0, 0.06),
]:
    for fi, fn in enumerate(FINGER_NAMES):
        spread = (fi - 2) * 0.014
        if side_char == "R":
            # Forward-pointing welcoming open palm fingers
            base_off = (spread * 0.95 - (0.022 if fi == 0 else 0.0), 0.014 if fi == 0 else 0.0, 0.042 + (0.010 if fi == 2 else 0.0))
            tip_off = (spread * 0.18, 0.008, 0.034 if fi > 0 else 0.026)
        else:
            base_off = (dir_x * 0.008, -0.042, spread)
            tip_off = (0.0, -0.032, spread * 0.1)
        b1 = add_joint(f"{fn}1{side_char}", hand_name, base_off)
        add_joint(f"{fn}2{side_char}", f"{fn}1{side_char}", tip_off)


def compute_world_positions() -> List[Vec3]:
    world: List[Vec3] = [(0.0, 0.0, 0.0)] * len(JOINT_DEFS)
    for i, (_, p, t) in enumerate(JOINT_DEFS):
        if p < 0:
            world[i] = t
        else:
            px, py, pz = world[p]
            world[i] = (px + t[0], py + t[1], pz + t[2])
    return world


JOINT_WORLD = compute_world_positions()
HEAD_Y = JOINT_WORLD[J_HEAD][1]   # 0.585
EYE_L_POS = JOINT_WORLD[J_EYE_L]
EYE_R_POS = JOINT_WORLD[J_EYE_R]
MOUTH_Y = HEAD_Y + 0.026          # 0.611
NOSE_Y = HEAD_Y + 0.068           # 0.653
BROW_Y = HEAD_Y + 0.132           # 0.717


def v_add(a: Vec3, b: Vec3) -> Vec3:
    return (a[0] + b[0], a[1] + b[1], a[2] + b[2])


def v_sub(a: Vec3, b: Vec3) -> Vec3:
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def v_cross(a: Vec3, b: Vec3) -> Vec3:
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def v_dot(a: Vec3, b: Vec3) -> float:
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def v_len(a: Vec3) -> float:
    return math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2])


def v_norm(a: Vec3) -> Vec3:
    l = v_len(a)
    return (0.0, 0.0, 1.0) if l < 1e-8 else (a[0] / l, a[1] / l, a[2] / l)


def clamp(x: float, lo: float, hi: float) -> float:
    return lo if x < lo else (hi if x > hi else x)


def smoothstep(e0: float, e1: float, x: float) -> float:
    if e0 == e1:
        return 0.0
    t = clamp((x - e0) / (e1 - e0), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def euler_xyz_to_quat(rx: float, ry: float, rz: float) -> Vec4:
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
    filt = [(j, max(0.0, w)) for j, w in pairs if w > 1e-6]
    if not filt:
        return (J_CHEST, 0, 0, 0), (1.0, 0.0, 0.0, 0.0)
    filt.sort(key=lambda p: p[1], reverse=True)
    top = filt[:4]
    tot = sum(w for _, w in top)
    js = [j for j, _ in top]
    ws = [w / tot for _, w in top]
    while len(js) < 4:
        js.append(0)
        ws.append(0.0)
    return (js[0], js[1], js[2], js[3]), (ws[0], ws[1], ws[2], ws[3])


def srgb_to_linear(c: float) -> float:
    return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4


def generate_embedded_textures(tmp_dir: str) -> Dict[str, bytes]:
    """Generate crisp 512x512 embedded PNG textures via ImageMagick `convert`."""
    textures: Dict[str, bytes] = {}

    # 1. Lagoon Teal Polo Shirt texture with subtle pique fabric texture + crisp white
    #    "meeba / AI Coach" chest badge and yellow-to-teal "M" logo mark.
    polo_png = os.path.join(tmp_dir, "polo.png")
    # In our torso UV: u=0.5 is dead-center front chest (+Z); u=0.40..0.46 sits viewer-right (character's left chest!)
    # Wait: let's verify! theta = 2*pi*(u-0.5), x = sin(theta), z = cos(theta).
    # At u=0.5: x=0, z=+1. Viewer faces -Z looking at +Z front chest -> viewer's right is +X (character's left).
    # So u = 0.5 + 0.09 = 0.59 (x ≈ +0.53*rx ≈ +0.105 m on chest!). v=0 (top) to v=1 (bottom) in PNG.
    # Let's place badge neatly at x=298..356 (viewer right), y=185..258 (upper chest!).
    subprocess.run([
        "convert", "-size", "512x512", "xc:#008688",
        # Subtle pique knit shading gradient
        "-fill", "#00787A", "-draw", "rectangle 0,340 512,512",
        "-blur", "0x36",
        # Crisp dark placket hint centered at u=0.5 (x=256)
        "-fill", "#006B6E", "-draw", "rectangle 246,0 266,185",
        "-fill", "#00585A", "-draw", "line 246,0 246,185 line 266,0 266,185",
        # Rounded yellow-to-mint "M" logo mark on viewer's right chest (x=312..362, y=148..184)
        "-draw", "fill none stroke #F2C94C stroke-width 9 stroke-linecap round stroke-linejoin round polyline 316,180 326,154 338,172 350,154 360,180",
        "-draw", "fill none stroke #57C8BE stroke-width 6 stroke-linecap round stroke-linejoin round polyline 338,172 350,154 360,180",
        # Clean antialiased white text under logo
        "-stroke", "none", "-fill", "#FFFFFF", "-font", "DejaVu-Sans-Bold", "-pointsize", "22",
        "-gravity", "NorthWest", "-annotate", "+298+192", "meeba",
        "-font", "DejaVu-Sans", "-pointsize", "13", "-fill", "#E8FAF8",
        "-annotate", "+305+219", "AI Coach",
        polo_png,
    ], check=True)
    with open(polo_png, "rb") as f:
        textures["polo"] = f.read()

    # 2. Warm Brown Radial Eye Iris Texture (512x512, centered for +Z front UV projection)
    eye_png = os.path.join(tmp_dir, "eye.png")
    subprocess.run([
        "convert", "-size", "512x512", "xc:#F8F7F4",
        # Soft sclera outer warmth
        "-fill", "#EDE6DF", "-draw", "circle 256,256 256,48",
        "-fill", "#F8F7F4", "-draw", "circle 256,256 256,82",
        "-blur", "0x12",
        # Dark limbal ring
        "-fill", "#271408", "-draw", "circle 256,256 256,142",
        # Rich warm chestnut-brown iris base
        "-fill", "#5A3318", "-draw", "circle 256,256 256,156",
        # Warm golden-amber inner iris glow
        "-fill", "#8C5427", "-draw", "circle 256,272 256,192",
        "-blur", "0x6",
        # Deep crisp black pupil
        "-fill", "#0E0A09", "-draw", "circle 256,256 256,204",
        # Bright studio catchlights (large upper-right + soft lower-left rim dot)
        "-fill", "#FFFFFF", "-draw", "circle 288,220 308,220",
        "-fill", "rgba(255,255,255,0.80)", "-draw", "circle 232,292 242,292",
        eye_png,
    ], check=True)
    with open(eye_png, "rb") as f:
        textures["eye"] = f.read()

    # 3. Warm South Asian Honey-Tan Skin Texture (512x512, subtle rosy cheek blush & forehead/chin warmth)
    skin_png = os.path.join(tmp_dir, "skin.png")
    subprocess.run([
        "convert", "-size", "512x512", "xc:#E3A982",
        # Subtle warm forehead glow (centered front face u=0.5, top v=0.25)
        "-fill", "#EAB590", "-draw", "ellipse 256,140 85,55 0,360",
        # Rosy healthy cheeks (left & right front face)
        "-fill", "rgba(218,128,104,0.42)",
        "-draw", "ellipse 196,296 42,30 0,360",
        "-draw", "ellipse 316,296 42,30 0,360",
        # Subtle nose tip warmth
        "-fill", "rgba(214,120,96,0.30)",
        "-draw", "ellipse 256,292 22,18 0,360",
        # Soft chin shadow tint
        "-fill", "rgba(180,118,86,0.22)",
        "-draw", "ellipse 256,420 90,48 0,360",
        "-blur", "0x24",
        skin_png,
    ], check=True)
    with open(skin_png, "rb") as f:
        textures["skin"] = f.read()

    # 4. Rich Dark Espresso Hair Strand Texture (512x512 directional wave sheen)
    hair_png = os.path.join(tmp_dir, "hair.png")
    strand_draws = []
    for i in range(0, 512, 8):
        shade = "#4E3222" if (i // 8) % 3 == 0 else ("#2A1912" if (i // 8) % 2 == 0 else "#62402C")
        strand_draws.append(f"stroke {shade} line {i},0 {i + 32},512")
    subprocess.run([
        "convert", "-size", "512x512", "xc:#3A2419",
        "-strokewidth", "3",
        "-draw", " ".join(strand_draws),
        "-blur", "0x2",
        hair_png,
    ], check=True)
    with open(hair_png, "rb") as f:
        textures["hair"] = f.read()

    return textures


class MeshPart:
    def __init__(self, name: str, material_index: int, include_morphs: bool = False):
        self.name = name
        self.material_index = material_index
        self.include_morphs = include_morphs
        self.positions: List[Vec3] = []
        self.normals: List[Vec3] = []
        self.uvs: List[Vec2] = []
        self.joints: List[Tuple[int, int, int, int]] = []
        self.weights: List[Vec4] = []
        self.indices: List[int] = []
        self.morph_deltas: List[List[Vec3]] = [[] for _ in ORDERED_MORPH_TARGETS]

    def add_vertex(
        self,
        pos: Vec3,
        norm: Vec3,
        uv: Vec2,
        skin_pairs: List[Tuple[int, float]],
        deltas: Dict[str, Vec3] | None = None,
    ) -> int:
        j, w = norm_weights(skin_pairs)
        idx = len(self.positions)
        self.positions.append(pos)
        self.normals.append(v_norm(norm))
        self.uvs.append((clamp(uv[0], 0.0, 1.0), clamp(uv[1], 0.0, 1.0)))
        self.joints.append(j)
        self.weights.append(w)
        if self.include_morphs:
            for ti, tname in enumerate(ORDERED_MORPH_TARGETS):
                self.morph_deltas[ti].append(deltas.get(tname, (0.0, 0.0, 0.0)) if deltas else (0.0, 0.0, 0.0))
        return idx

    def add_tri(self, a: int, b: int, c: int, hint: Vec3 | None = None):
        if a == b or b == c or c == a:
            return
        pa, pb, pc = self.positions[a], self.positions[b], self.positions[c]
        fn = v_cross(v_sub(pb, pa), v_sub(pc, pa))
        if v_len(fn) < 1e-10:
            return
        if hint is not None and v_dot(fn, hint) < 0.0:
            self.indices.extend([a, c, b])
        else:
            self.indices.extend([a, b, c])

    def recompute_smooth_normals(self):
        acc = [(0.0, 0.0, 0.0)] * len(self.positions)
        for i in range(0, len(self.indices), 3):
            a, b, c = self.indices[i], self.indices[i + 1], self.indices[i + 2]
            fn = v_cross(v_sub(self.positions[b], self.positions[a]), v_sub(self.positions[c], self.positions[a]))
            acc[a] = v_add(acc[a], fn)
            acc[b] = v_add(acc[b], fn)
            acc[c] = v_add(acc[c], fn)
        for i, n in enumerate(acc):
            if v_len(n) > 1e-8:
                self.normals[i] = v_norm(n)


def add_ellipsoid(
    part: MeshPart,
    center: Vec3,
    radii: Vec3,
    lat: int,
    lon: int,
    skin_fn,
    deform_fn=None,
    delta_fn=None,
    uv_fn=None,
):
    cx, cy, cz = center
    rx, ry, rz = radii
    grid: List[List[int]] = []
    for i in range(lat + 1):
        phi = math.pi * i / lat
        sp, cp = math.sin(phi), math.cos(phi)
        row: List[int] = []
        for j in range(lon + 1):
            u_raw = j / lon
            theta = 2.0 * math.pi * (u_raw - 0.5)  # u=0.5 faces +Z front!
            dx = sp * math.sin(theta)
            dy = cp
            dz = sp * math.cos(theta)
            px, py, pz = cx + rx * dx, cy + ry * dy, cz + rz * dz
            if deform_fn:
                px, py, pz = deform_fn(px, py, pz, dx, dy, dz, phi, theta)
            uv = uv_fn(dx, dy, dz, u_raw, i / lat) if uv_fn else (u_raw, i / lat)
            n = v_norm((dx / max(rx, 1e-4), dy / max(ry, 1e-4), dz / max(rz, 1e-4)))
            deltas = delta_fn(px, py, pz, dx, dy, dz) if delta_fn else None
            row.append(part.add_vertex((px, py, pz), n, uv, skin_fn(px, py, pz), deltas))
        grid.append(row)
    for i in range(lat):
        for j in range(lon):
            a, b, c, d = grid[i][j], grid[i + 1][j], grid[i + 1][j + 1], grid[i][j + 1]
            pa, pb, pc, pd = part.positions[a], part.positions[b], part.positions[c], part.positions[d]
            mid = ((pa[0] + pb[0] + pc[0] + pd[0]) * 0.25, (pa[1] + pb[1] + pc[1] + pd[1]) * 0.25, (pa[2] + pb[2] + pc[2] + pd[2]) * 0.25)
            h = v_sub(mid, center)
            part.add_tri(a, b, c, h)
            part.add_tri(a, c, d, h)


def add_loft(part: MeshPart, rings: List[Tuple[List[Vec3], float, List[Tuple[int, float]]]], cap_bot=False, cap_top=False):
    if len(rings) < 2:
        return
    segs = len(rings[0][0])
    v_rings: List[List[int]] = []
    centers: List[Vec3] = []
    for pts, v_coord, skin in rings:
        cx = sum(p[0] for p in pts) / len(pts)
        cy = sum(p[1] for p in pts) / len(pts)
        cz = sum(p[2] for p in pts) / len(pts)
        centers.append((cx, cy, cz))
        row = []
        for s, p in enumerate(pts):
            # u=0.5 faces +Z front! (ring angle starts at -pi)
            u = s / segs
            n = v_norm((p[0] - cx, (p[1] - cy) * 0.2, p[2] - cz))
            row.append(part.add_vertex(p, n, (u, v_coord), skin))
        v_rings.append(row)

    for r in range(len(v_rings) - 1):
        cm = ((centers[r][0] + centers[r + 1][0]) * 0.5, (centers[r][1] + centers[r + 1][1]) * 0.5, (centers[r][2] + centers[r + 1][2]) * 0.5)
        for s in range(segs):
            sn = (s + 1) % segs
            a, b, c, d = v_rings[r][s], v_rings[r][sn], v_rings[r + 1][sn], v_rings[r + 1][s]
            pa, pb, pc, pd = part.positions[a], part.positions[b], part.positions[c], part.positions[d]
            mid = ((pa[0] + pb[0] + pc[0] + pd[0]) * 0.25, (pa[1] + pb[1] + pc[1] + pd[1]) * 0.25, (pa[2] + pb[2] + pc[2] + pd[2]) * 0.25)
            h = v_sub(mid, cm)
            part.add_tri(a, b, c, h)
            part.add_tri(a, c, d, h)

    if cap_bot:
        ci = part.add_vertex(centers[0], (0.0, -1.0, 0.0), (0.5, rings[0][1]), rings[0][2])
        for s in range(segs):
            sn = (s + 1) % segs
            part.add_tri(ci, v_rings[0][sn], v_rings[0][s], (0.0, -1.0, 0.0))
    if cap_top:
        ci = part.add_vertex(centers[-1], (0.0, 1.0, 0.0), (0.5, rings[-1][1]), rings[-1][2])
        for s in range(segs):
            sn = (s + 1) % segs
            part.add_tri(ci, v_rings[-1][s], v_rings[-1][sn], (0.0, 1.0, 0.0))


def add_capsule_seg(part: MeshPart, p0: Vec3, p1: Vec3, r0: float, r1: float, segs: int, skin0, skin1):
    dx, dy, dz = v_sub(p1, p0)
    axis = v_norm((dx, dy, dz))
    ref = (0.0, 1.0, 0.0) if abs(axis[1]) < 0.9 else (1.0, 0.0, 0.0)
    u_vec = v_norm(v_cross(ref, axis))
    v_vec = v_norm(v_cross(axis, u_vec))
    rings = []
    for t, r, skin in [(0.0, r0, skin0), (0.5, (r0 + r1) * 0.52, skin0), (1.0, r1, skin1)]:
        c = (p0[0] + dx * t, p0[1] + dy * t, p0[2] + dz * t)
        pts = []
        for s in range(segs):
            ang = 2.0 * math.pi * (s / segs - 0.5)
            ca, sa = math.cos(ang), math.sin(ang)
            pts.append((
                c[0] + r * (ca * u_vec[0] + sa * v_vec[0]),
                c[1] + r * (ca * u_vec[1] + sa * v_vec[1]),
                c[2] + r * (ca * u_vec[2] + sa * v_vec[2]),
            ))
        rings.append((pts, t, skin))
    add_loft(part, rings, cap_bot=True, cap_top=True)


def add_ribbon(part: MeshPart, u_segs: int, v_segs: int, eval_fn, skin_fn, hint_fn, delta_fn=None):
    front: List[List[int]] = []
    back: List[List[int]] = []
    for vi in range(v_segs + 1):
        v = vi / v_segs
        rf, rb = [], []
        for ui in range(u_segs + 1):
            u = ui / u_segs
            pf, pb = eval_fn(u, v)
            h = hint_fn(u, v)
            sf = skin_fn(pf[0], pf[1], pf[2])
            df = delta_fn(pf[0], pf[1], pf[2], u, v) if delta_fn else None
            rf.append(part.add_vertex(pf, h, (u, v), sf, df))
            rb.append(part.add_vertex(pb, (-h[0], -h[1], -h[2]), (u, v), sf, df))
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


def facial_deltas_for_vertex(px: float, py: float, pz: float, is_upper_lip=False, is_lower_lip=False) -> Dict[str, Vec3]:
    d: Dict[str, Vec3] = {}
    if pz <= 0.015:
        return d
    front = smoothstep(0.02, 0.105, pz)
    side_mask = 1.0 - smoothstep(0.058, 0.115, abs(px))
    left_w = smoothstep(-0.005, 0.032, -px)   # character left is -X
    right_w = smoothstep(-0.005, 0.032, px)   # character right is +X

    # Jaw drop & mouth open
    if py < MOUTH_Y + 0.018:
        jt = smoothstep(MOUTH_Y + 0.018, MOUTH_Y - 0.072, py) * front * (0.45 + 0.55 * side_mask)
        if is_lower_lip:
            jt = max(jt, 0.98)
        d["jawOpen"] = (0.0, -0.033 * jt, -0.007 * jt)
        d["viseme_AA"] = (0.0, -0.030 * jt, -0.005 * jt)
        d["viseme_OH"] = (-px * 0.18 * jt, -0.022 * jt, 0.009 * jt)
        d["viseme_OO"] = (-px * 0.25 * jt, -0.014 * jt, 0.015 * jt)
        d["viseme_WQ"] = (-px * 0.22 * jt, -0.011 * jt, 0.014 * jt)

    # Lip specific articulation
    lip_c = 1.0 - smoothstep(0.0, 0.044, abs(px))
    if is_upper_lip:
        d["mouthOpen"] = (0.0, 0.011 * lip_c, 0.003 * lip_c)
        d["mouthClose"] = (0.0, -0.006 * lip_c, 0.0)
        d["mouthFunnel"] = (-px * 0.26, 0.006 * lip_c, 0.016 * lip_c)
        d["mouthPucker"] = (-px * 0.36, 0.003 * lip_c, 0.020 * lip_c)
        d["mouthStretchLeft"] = (-0.009 * left_w, 0.002 * left_w, -0.002 * left_w)
        d["mouthStretchRight"] = (0.009 * right_w, 0.002 * right_w, -0.002 * right_w)
        d["mouthSmileLeft"] = (-0.006 * left_w, 0.012 * left_w, -0.002 * left_w)
        d["mouthSmileRight"] = (0.006 * right_w, 0.012 * right_w, -0.002 * right_w)
        d["mouthFrownLeft"] = (-0.002 * left_w, -0.009 * left_w, 0.0)
        d["mouthFrownRight"] = (0.002 * right_w, -0.009 * right_w, 0.0)
        d["viseme_AA"] = (0.0, 0.010 * lip_c, 0.003 * lip_c)
        d["viseme_EE"] = (px * 0.22, 0.006 * lip_c, -0.002 * lip_c)
        d["viseme_OH"] = (-px * 0.24, 0.007 * lip_c, 0.014 * lip_c)
        d["viseme_OO"] = (-px * 0.34, 0.004 * lip_c, 0.018 * lip_c)
        d["viseme_FV"] = (0.0, 0.006 * lip_c, 0.003 * lip_c)
        d["viseme_MBP"] = (0.0, -0.007 * lip_c, -0.002 * lip_c)
        d["viseme_L"] = (0.0, 0.007 * lip_c, 0.002 * lip_c)
        d["viseme_WQ"] = (-px * 0.32, 0.004 * lip_c, 0.016 * lip_c)
        d["viseme_TH"] = (0.0, 0.006 * lip_c, 0.002 * lip_c)
        d["viseme_CH"] = (-px * 0.16, 0.005 * lip_c, 0.010 * lip_c)
    elif is_lower_lip:
        d["mouthOpen"] = (0.0, -0.024 * lip_c, 0.001 * lip_c)
        d["mouthClose"] = (0.0, 0.006 * lip_c, 0.0)
        d["mouthFunnel"] = (-px * 0.26, -0.008 * lip_c, 0.015 * lip_c)
        d["mouthPucker"] = (-px * 0.36, -0.005 * lip_c, 0.018 * lip_c)
        d["mouthStretchLeft"] = (-0.009 * left_w, -0.002 * left_w, -0.002 * left_w)
        d["mouthStretchRight"] = (0.009 * right_w, -0.002 * right_w, -0.002 * right_w)
        d["mouthSmileLeft"] = (-0.006 * left_w, 0.011 * left_w, -0.002 * left_w)
        d["mouthSmileRight"] = (0.006 * right_w, 0.011 * right_w, -0.002 * right_w)
        d["mouthFrownLeft"] = (-0.002 * left_w, -0.010 * left_w, 0.0)
        d["mouthFrownRight"] = (0.002 * right_w, -0.010 * right_w, 0.0)
        d["viseme_AA"] = (0.0, -0.026 * lip_c, -0.004 * lip_c)
        d["viseme_EE"] = (px * 0.22, -0.009 * lip_c, -0.002 * lip_c)
        d["viseme_OH"] = (-px * 0.24, -0.016 * lip_c, 0.013 * lip_c)
        d["viseme_OO"] = (-px * 0.34, -0.011 * lip_c, 0.017 * lip_c)
        d["viseme_FV"] = (0.0, 0.007 * lip_c, -0.007 * lip_c)  # lower lip tucks toward upper teeth
        d["viseme_MBP"] = (0.0, 0.007 * lip_c, -0.002 * lip_c)
        d["viseme_L"] = (0.0, -0.011 * lip_c, 0.0)
        d["viseme_WQ"] = (-px * 0.32, -0.008 * lip_c, 0.016 * lip_c)
        d["viseme_TH"] = (0.0, -0.009 * lip_c, 0.0)
        d["viseme_CH"] = (-px * 0.16, -0.010 * lip_c, 0.010 * lip_c)
    else:
        # Face cheeks & corners
        cheek_l = math.exp(-((px + 0.056) / 0.032) ** 2 - ((py - (HEAD_Y + 0.056)) / 0.030) ** 2) * front
        cheek_r = math.exp(-((px - 0.056) / 0.032) ** 2 - ((py - (HEAD_Y + 0.056)) / 0.030) ** 2) * front
        if cheek_l > 0.04:
            d["cheekRaiseLeft"] = (0.0, 0.008 * cheek_l, 0.005 * cheek_l)
            d["mouthSmileLeft"] = (-0.004 * cheek_l, 0.006 * cheek_l, 0.003 * cheek_l)
        if cheek_r > 0.04:
            d["cheekRaiseRight"] = (0.0, 0.008 * cheek_r, 0.005 * cheek_r)
            d["mouthSmileRight"] = (0.004 * cheek_r, 0.006 * cheek_r, 0.003 * cheek_r)
    return d


def build_parts() -> List[MeshPart]:
    # Materials indexed 0..10
    face_skin = MeshPart("FaceSkin", 0, include_morphs=True)
    arms_skin = MeshPart("ArmsAndHands", 0, include_morphs=False)
    lips_part = MeshPart("Lips", 4, include_morphs=True)
    mouth_inner = MeshPart("MouthInterior", 5, include_morphs=False)
    teeth_upper = MeshPart("UpperTeeth", 6, include_morphs=True)
    teeth_lower = MeshPart("LowerTeeth", 6, include_morphs=True)
    tongue_part = MeshPart("Tongue", 7, include_morphs=True)
    eyelids_part = MeshPart("Eyelids", 8, include_morphs=True)
    brows_part = MeshPart("Brows", 9, include_morphs=True)

    shirt_part = MeshPart("PoloShirtTeal", 1, include_morphs=False)
    trim_white = MeshPart("PoloWhiteTrim", 10, include_morphs=False)
    buttons_dark = MeshPart("PoloButtons", 11, include_morphs=False)
    hair_part = MeshPart("HairEspresso", 3, include_morphs=False)

    eye_l = MeshPart("EyeBallLeft", 2, include_morphs=False)
    eye_r = MeshPart("EyeBallRight", 2, include_morphs=False)

    # 1. Sculpted Head (youthful warm South Asian mentor oval face)
    def head_deform(px, py, pz, dx, dy, dz, phi, theta):
        below = smoothstep(HEAD_Y + 0.065, HEAD_Y - 0.075, py)
        px *= 1.0 - 0.17 * below
        if dz > 0:
            pz -= 0.009 * smoothstep(0.4, 1.0, dz) * (1.0 - below * 0.35)
            cheek = math.exp(-((abs(px) - 0.056) / 0.033) ** 2 - ((py - (HEAD_Y + 0.058)) / 0.034) ** 2)
            pz += 0.011 * cheek
            chin = math.exp(-(px / 0.036) ** 2 - ((py - (HEAD_Y - 0.050)) / 0.028) ** 2)
            pz += 0.013 * chin
            eye_l_ind = math.exp(-((px + 0.044) / 0.028) ** 2 - ((py - EYE_L_POS[1]) / 0.023) ** 2)
            eye_r_ind = math.exp(-((px - 0.044) / 0.028) ** 2 - ((py - EYE_R_POS[1]) / 0.023) ** 2)
            pz -= 0.013 * (eye_l_ind + eye_r_ind)
            # Deep carved mouth pocket so oral cavity, teeth, and tongue are unmistakably visible!
            m_recess = math.exp(-(px / 0.036) ** 2) * math.exp(-((py - MOUTH_Y) / 0.013) ** 2)
            pz -= 0.030 * m_recess
        return px, py, pz

    def head_skin(px, py, pz):
        if py < MOUTH_Y - 0.004 and pz > 0.03:
            jw = smoothstep(MOUTH_Y + 0.01, MOUTH_Y - 0.062, py) * 0.42
            return [(J_HEAD, 1.0 - jw), (J_JAW, jw)]
        if py < HEAD_Y - 0.018:
            nw = smoothstep(HEAD_Y - 0.018, HEAD_Y - 0.09, py) * 0.35
            return [(J_HEAD, 1.0 - nw), (J_NECK, nw)]
        return [(J_HEAD, 1.0)]

    add_ellipsoid(
        face_skin,
        center=(0.0, HEAD_Y + 0.092, 0.0),
        radii=(0.115, 0.146, 0.123),
        lat=36,
        lon=44,
        skin_fn=head_skin,
        deform_fn=head_deform,
        delta_fn=lambda px, py, pz, dx, dy, dz: facial_deltas_for_vertex(px, py, pz),
    )

    # Ears
    for s in (-1.0, 1.0):
        add_ellipsoid(
            face_skin,
            center=(s * 0.114, HEAD_Y + 0.082, -0.004),
            radii=(0.020, 0.035, 0.024),
            lat=12,
            lon=14,
            skin_fn=lambda *_: [(J_HEAD, 1.0)],
        )

    # Sculpted nose (bridge + friendly soft tip + subtle nostril wings)
    add_ellipsoid(
        face_skin,
        center=(0.0, NOSE_Y + 0.008, 0.115),
        radii=(0.016, 0.030, 0.024),
        lat=14,
        lon=16,
        skin_fn=lambda *_: [(J_HEAD, 1.0)],
        deform_fn=lambda px, py, pz, dx, dy, dz, phi, th: (
            px * (1.0 - 0.32 * smoothstep(NOSE_Y - 0.015, NOSE_Y + 0.038, py)),
            py,
            pz + (0.008 * max(0.0, -dy)),
        ),
    )
    add_ellipsoid(
        face_skin,
        center=(0.0, NOSE_Y - 0.010, 0.132),
        radii=(0.019, 0.013, 0.015),
        lat=12,
        lon=14,
        skin_fn=lambda *_: [(J_HEAD, 1.0)],
    )
    for s in (-1.0, 1.0):
        add_ellipsoid(
            face_skin,
            center=(s * 0.014, NOSE_Y - 0.013, 0.123),
            radii=(0.009, 0.008, 0.009),
            lat=8,
            lon=10,
            skin_fn=lambda *_: [(J_HEAD, 1.0)],
        )

    # Neck seamlessly joining torso
    neck_rings = []
    for i, (yv, rx, rz, sk) in enumerate([
        (0.415, 0.062, 0.058, [(J_CHEST, 0.72), (J_NECK, 0.28)]),
        (0.468, 0.053, 0.051, [(J_NECK, 0.85), (J_CHEST, 0.15)]),
        (0.525, 0.052, 0.050, [(J_NECK, 0.72), (J_HEAD, 0.28)]),
        (0.580, 0.056, 0.054, [(J_HEAD, 0.75), (J_NECK, 0.25)]),
    ]):
        pts = [
            (rx * math.sin(2.0 * math.pi * (s / 24 - 0.5)), yv, rz * math.cos(2.0 * math.pi * (s / 24 - 0.5)))
            for s in range(24)
        ]
        neck_rings.append((pts, i / 3.0, sk))
    add_loft(face_skin, neck_rings, cap_bot=True, cap_top=True)

    # 2. Oral cavity + Upper & Lower Teeth + Tongue
    add_ellipsoid(
        mouth_inner,
        center=(0.0, MOUTH_Y - 0.002, 0.091),
        radii=(0.036, 0.020, 0.018),
        lat=12,
        lon=14,
        skin_fn=lambda *_: [(J_HEAD, 1.0)],
    )

    def teeth_eval(y_base: float, h: float):
        def fn(u: float, v: float):
            ang = (u - 0.5) * 1.18
            x = 0.032 * math.sin(ang)
            z = 0.088 + 0.021 * math.cos(ang)
            y = y_base + v * h
            return (x, y, z), (x * 0.95, y, z - 0.004)
        return fn

    add_ribbon(
        teeth_upper, 12, 2,
        eval_fn=teeth_eval(MOUTH_Y + 0.0005, 0.0095),
        skin_fn=lambda *_: [(J_HEAD, 1.0)],
        hint_fn=lambda u, v: (0.0, 0.0, 1.0),
        delta_fn=lambda *_: {"viseme_AA": (0.0, 0.002, 0.002), "mouthOpen": (0.0, 0.002, 0.002)},
    )
    add_ribbon(
        teeth_lower, 12, 2,
        eval_fn=teeth_eval(MOUTH_Y - 0.0105, 0.008),
        skin_fn=lambda *_: [(J_JAW, 1.0)],
        hint_fn=lambda u, v: (0.0, 0.0, 1.0),
        delta_fn=lambda *_: {"jawOpen": (0.0, -0.016, -0.003), "viseme_AA": (0.0, -0.016, -0.003)},
    )
    add_ellipsoid(
        tongue_part,
        center=(0.0, MOUTH_Y - 0.010, 0.095),
        radii=(0.022, 0.008, 0.018),
        lat=8,
        lon=10,
        skin_fn=lambda *_: [(J_TONGUE, 1.0)],
        delta_fn=lambda *_: {
            "viseme_L": (0.0, 0.008, 0.004),
            "viseme_TH": (0.0, 0.005, 0.009),
            "jawOpen": (0.0, -0.011, 0.0),
        },
    )

    # 3. Sculpted Upper & Lower Lips
    def upper_lip(u: float, v: float):
        t = (u - 0.5) * 2.0
        ang = t * 0.88
        x = 0.041 * math.sin(ang)
        cupid = 0.0024 * (1.0 - min(1.0, abs(t) * 2.0)) * math.sin(abs(t) * math.pi)
        smile = 0.0038 * t * t
        thick = 0.0072 * math.sqrt(max(0.08, 1.0 - t * t * 0.86))
        y = MOUTH_Y + 0.0040 + smile + cupid + (v - 0.5) * thick
        z = 0.104 + 0.019 * math.cos(ang) + 0.0035 * (1.0 - abs(v - 0.5) * 2.0)
        return (x, y, z), (x * 0.94, y, z - 0.008)

    add_ribbon(
        lips_part, 18, 4, upper_lip,
        skin_fn=lambda *_: [(J_HEAD, 1.0)],
        hint_fn=lambda u, v: (0.0, 0.18, 1.0),
        delta_fn=lambda px, py, pz, u, v: facial_deltas_for_vertex(px, py, pz, is_upper_lip=True),
    )

    def lower_lip(u: float, v: float):
        t = (u - 0.5) * 2.0
        ang = t * 0.84
        x = 0.039 * math.sin(ang)
        smile = 0.0035 * t * t
        thick = 0.0090 * math.sqrt(max(0.08, 1.0 - t * t * 0.84))
        y = MOUTH_Y - 0.0042 + smile + (v - 0.5) * thick
        z = 0.103 + 0.0185 * math.cos(ang) + 0.0038 * (1.0 - abs(v - 0.5) * 2.0)
        return (x, y, z), (x * 0.94, y, z - 0.008)

    add_ribbon(
        lips_part, 18, 4, lower_lip,
        skin_fn=lambda *_: [(J_HEAD, 0.60), (J_JAW, 0.40)],
        hint_fn=lambda u, v: (0.0, -0.18, 1.0),
        delta_fn=lambda px, py, pz, u, v: facial_deltas_for_vertex(px, py, pz, is_lower_lip=True),
    )

    # 4. Expressive UV-textured Eyeballs + Articulated Eyelids + Thick Eyebrows
    for is_left, epos, j_eye, sgn in [
        (True, EYE_L_POS, J_EYE_L, -1.0),
        (False, EYE_R_POS, J_EYE_R, 1.0),
    ]:
        # Planar front-facing eye UV so radial brown iris texture centers right along +Z!
        add_ellipsoid(
            eye_l if is_left else eye_r,
            center=epos,
            radii=(0.0225, 0.0215, 0.0205),
            lat=18,
            lon=22,
            skin_fn=lambda *_, j=j_eye: [(j, 1.0)],
            uv_fn=lambda dx, dy, dz, ur, vr: (
                0.5 + dx * (0.48 if dz >= 0 else 0.10),
                0.5 - dy * (0.48 if dz >= 0 else 0.10),
            ),
        )
        bk = "eyeBlinkLeft" if is_left else "eyeBlinkRight"
        ck = "cheekRaiseLeft" if is_left else "cheekRaiseRight"

        def make_ul(cx, cy, cz, blink_k):
            def ev(u, v):
                ax = (u - 0.5) * 1.72
                el = 0.28 + v * 0.88
                r = 0.0242
                lx = cx + r * math.sin(ax) * math.cos(el * 0.52)
                ly = cy + r * math.sin(el * 0.92) + 0.0018
                lz = cz + r * math.cos(ax) * math.cos(el * 0.52)
                return (lx, ly, lz), (lx, ly, lz - 0.0038)

            def dl(px, py, pz, u, v):
                return {blink_k: (0.0, -(1.0 - v * 0.72) * 0.030, 0.004 * (1.0 - v))}

            return ev, dl

        ue, ud = make_ul(*epos, bk)
        add_ribbon(eyelids_part, 14, 4, ue, lambda *_: [(J_HEAD, 1.0)], lambda u, v: (0.0, 0.35, 0.94), ud)

        def make_ll(cx, cy, cz, blink_k, cheek_k):
            def ev(u, v):
                ax = (u - 0.5) * 1.62
                el = -0.34 - (1.0 - v) * 0.35
                r = 0.0240
                lx = cx + r * math.sin(ax) * math.cos(el * 0.52)
                ly = cy + r * math.sin(el * 0.95) - 0.001
                lz = cz + r * math.cos(ax) * math.cos(el * 0.52)
                return (lx, ly, lz), (lx, ly, lz - 0.0036)

            def dl(px, py, pz, u, v):
                lift = v * 0.013
                return {blink_k: (0.0, lift, 0.002 * v), cheek_k: (0.0, lift * 0.45, 0.002 * v)}

            return ev, dl

        le, ld = make_ll(*epos, bk, ck)
        add_ribbon(eyelids_part, 12, 2, le, lambda *_: [(J_HEAD, 1.0)], lambda u, v: (0.0, -0.3, 0.94), ld)

        # Thick friendly shaped eyebrow matching approved reference
        up_k = "browUpLeft" if is_left else "browUpRight"
        dn_k = "browDownLeft" if is_left else "browDownRight"

        def make_brow(s, uk, dk):
            def ev(u, v):
                bx = s * (0.018 + u * 0.050)
                arch = 0.010 * math.sin(u * math.pi * 0.85)
                thick = 0.0115 * (1.0 - 0.40 * u)
                by = BROW_Y + arch + (v - 0.5) * thick
                bz = 0.114 - 0.029 * u * u
                return (bx, by, bz + 0.007), (bx, by, bz)

            def dl(px, py, pz, u, v):
                lift = 0.013 * (0.55 + 0.45 * (1.0 - u))
                return {uk: (0.0, lift, 0.0), dk: (0.0, -0.010 * (0.65 + 0.35 * (1.0 - u)), 0.0)}

            return ev, dl

        be, bd = make_brow(sgn, up_k, dn_k)
        add_ribbon(brows_part, 12, 3, be, lambda *_: [(J_HEAD, 1.0)], lambda u, v, s=sgn: (s * 0.15, 0.25, 0.95), bd)

    # 5. Thick Swept-Back Dark Espresso Hair (sculpted wave clumps matching reference!)
    def hair_base_deform(px, py, pz, dx, dy, dz, phi, th):
        if py > HEAD_Y + 0.14:
            py += 0.018 * math.sin(clamp((px + 0.085) / 0.17, 0.0, 1.0) * math.pi)
        if pz > 0.015 and py < HEAD_Y + 0.168:
            hairline = HEAD_Y + 0.160 + 0.018 * math.exp(-((px - 0.028) / 0.062) ** 2)
            if py < hairline and abs(px) < 0.098:
                pz -= 0.092 * smoothstep(hairline, hairline - 0.055, py) * (1.0 - smoothstep(0.066, 0.100, abs(px)))
        return px, py, pz

    add_ellipsoid(
        hair_part, (0.0, HEAD_Y + 0.122, -0.012), (0.126, 0.132, 0.130),
        24, 30, lambda *_: [(J_HEAD, 1.0)], hair_base_deform
    )
    # 7 sculpted swept overlapping hair wave locks across crown & side part
    wave_locks = [
        ((-0.055, HEAD_Y + 0.214, 0.042), (0.068, 0.042, 0.072)),
        ((0.005, HEAD_Y + 0.232, 0.046), (0.074, 0.044, 0.076)),
        ((0.062, HEAD_Y + 0.208, 0.036), (0.064, 0.038, 0.068)),
        ((-0.092, HEAD_Y + 0.178, 0.018), (0.048, 0.052, 0.062)),
        ((0.094, HEAD_Y + 0.174, 0.012), (0.046, 0.050, 0.060)),
        ((-0.109, HEAD_Y + 0.112, 0.008), (0.026, 0.066, 0.042)),
        ((0.109, HEAD_Y + 0.112, 0.008), (0.026, 0.066, 0.042)),
    ]
    for c, r in wave_locks:
        add_ellipsoid(hair_part, c, r, 12, 14, lambda *_: [(J_HEAD, 1.0)])

    # 6. Lagoon Teal Collared Polo Shirt (UV-mapped with real "meeba AI Coach" badge texture!)
    torso_segs = 32
    torso_specs = [
        (0.020, 0.178, 0.108, 0.98, [(J_PELVIS, 0.65), (J_SPINE, 0.35)]),
        (0.115, 0.188, 0.115, 0.78, [(J_SPINE, 0.75), (J_PELVIS, 0.25)]),
        (0.220, 0.208, 0.125, 0.54, [(J_SPINE, 0.30), (J_CHEST, 0.70)]),
        (0.325, 0.236, 0.130, 0.32, [(J_CHEST, 0.88), (J_SPINE, 0.12)]),
        (0.395, 0.218, 0.110, 0.16, [(J_CHEST, 0.85), (J_NECK, 0.15)]),
        (0.435, 0.130, 0.084, 0.05, [(J_CHEST, 0.60), (J_NECK, 0.40)]),
    ]
    torso_rings = []
    for yv, rx, rz, vc, sk in torso_specs:
        pts = []
        for s in range(torso_segs):
            ang = 2.0 * math.pi * (s / torso_segs - 0.5)
            sx, cz = math.sin(ang), math.cos(ang)
            pts.append((rx * sx, yv, rz * cz * (1.06 if cz > 0 else 0.94)))
        torso_rings.append((pts, vc, sk))
    add_loft(shirt_part, torso_rings, cap_bot=True, cap_top=True)

    # Raised structured polo collar + crisp WHITE piping edge trim matching reference!
    for y0, rx0, rz0, y1, rx1, rz1, part_tgt in [
        (0.418, 0.095, 0.084, 0.460, 0.078, 0.072, shirt_part),
        (0.458, 0.082, 0.075, 0.468, 0.077, 0.071, trim_white),
    ]:
        rings = []
        for idx, (yv, rx, rz) in enumerate([(y0, rx0, rz0), (y1, rx1, rz1)]):
            pts = []
            for s in range(28):
                ang = 2.0 * math.pi * (s / 28 - 0.5)
                x, z = rx * math.sin(ang), rz * math.cos(ang)
                dip = 0.025 * math.exp(-(x / 0.036) ** 2) if z > 0 else 0.0
                pts.append((x, yv - dip, z))
            rings.append((pts, idx * 0.12, [(J_CHEST, 0.65), (J_NECK, 0.35)]))
        add_loft(part_tgt, rings, cap_bot=False, cap_top=True)

    # Dark placket buttons
    for by in (0.376, 0.334):
        add_ellipsoid(buttons_dark, (0.0, by, 0.132), (0.0085, 0.0085, 0.0045), 8, 10, lambda *_: [(J_CHEST, 1.0)])

    # 7. Articulated Arms, White Sleeve Cuffs & 5-Finger Welcoming Right Hand!
    # Left arm (viewer right) relaxed down
    sh_l = (-0.215, 0.365, 0.0)
    el_l = (-0.268, 0.190, 0.015)
    wr_l = (-0.288, 0.045, 0.045)
    add_ellipsoid(shirt_part, sh_l, (0.075, 0.085, 0.088), 14, 16, lambda *_: [(J_CLAV_L, 0.55), (J_UARM_L, 0.45)])
    add_capsule_seg(shirt_part, sh_l, (-0.254, 0.235, 0.010), 0.068, 0.059, 14, [(J_UARM_L, 0.85), (J_CHEST, 0.15)], [(J_UARM_L, 0.90), (J_FARM_L, 0.10)])
    # White sleeve trim ring L
    add_capsule_seg(trim_white, (-0.251, 0.242, 0.009), (-0.257, 0.228, 0.011), 0.062, 0.061, 14, [(J_UARM_L, 1.0)], [(J_UARM_L, 1.0)])
    add_capsule_seg(arms_skin, (-0.254, 0.230, 0.011), el_l, 0.049, 0.044, 12, [(J_UARM_L, 0.8), (J_FARM_L, 0.2)], [(J_FARM_L, 1.0)])
    add_capsule_seg(arms_skin, el_l, wr_l, 0.043, 0.033, 12, [(J_FARM_L, 0.9), (J_HAND_L, 0.1)], [(J_HAND_L, 1.0)])
    add_ellipsoid(arms_skin, (-0.292, 0.025, 0.050), (0.026, 0.032, 0.038), 10, 12, lambda *_: [(J_HAND_L, 1.0)])

    # Right arm (viewer left) — SIGNATURE welcoming open hand extending forward toward the child!
    sh_r = (0.215, 0.365, 0.010)
    el_r = (0.265, 0.210, 0.105)
    wr_r = (0.232, 0.215, 0.250)
    palm_r = (0.220, 0.220, 0.295)
    add_ellipsoid(shirt_part, sh_r, (0.076, 0.085, 0.088), 14, 16, lambda *_: [(J_CLAV_R, 0.55), (J_UARM_R, 0.45)])
    add_capsule_seg(shirt_part, sh_r, (0.248, 0.260, 0.072), 0.068, 0.059, 14, [(J_UARM_R, 0.85), (J_CHEST, 0.15)], [(J_UARM_R, 0.88), (J_FARM_R, 0.12)])
    # White sleeve trim ring R
    add_capsule_seg(trim_white, (0.244, 0.270, 0.065), (0.251, 0.255, 0.076), 0.062, 0.061, 14, [(J_UARM_R, 1.0)], [(J_UARM_R, 1.0)])
    add_capsule_seg(arms_skin, (0.249, 0.258, 0.074), el_r, 0.048, 0.044, 12, [(J_UARM_R, 0.78), (J_FARM_R, 0.22)], [(J_FARM_R, 1.0)])
    add_capsule_seg(arms_skin, el_r, wr_r, 0.043, 0.032, 12, [(J_FARM_R, 0.9), (J_HAND_R, 0.1)], [(J_HAND_R, 1.0)])
    # Open welcoming sculpted palm
    add_ellipsoid(arms_skin, palm_r, (0.040, 0.019, 0.042), 12, 14, lambda *_: [(J_HAND_R, 1.0)])

    # 5 sculpted welcoming fingers on RIGHT hand (Thumb up-inward, 4 softly spread curving fingers!)
    finger_specs_r = [
        ("Thumb",  (0.184, 0.232, 0.292), (0.168, 0.264, 0.312), (0.160, 0.290, 0.326), 0.012),
        ("Index",  (0.194, 0.226, 0.330), (0.186, 0.238, 0.362), (0.184, 0.252, 0.386), 0.0095),
        ("Middle", (0.214, 0.224, 0.334), (0.212, 0.236, 0.370), (0.212, 0.252, 0.396), 0.0098),
        ("Ring",   (0.234, 0.221, 0.330), (0.236, 0.232, 0.364), (0.238, 0.246, 0.388), 0.0092),
        ("Pinky",  (0.250, 0.218, 0.320), (0.256, 0.228, 0.348), (0.260, 0.240, 0.368), 0.0082),
    ]
    for fn, b0, b1, b2, rad in finger_specs_r:
        j1 = JOINT_INDEX[f"{fn}1R"]
        j2 = JOINT_INDEX[f"{fn}2R"]
        add_capsule_seg(arms_skin, b0, b1, rad, rad * 0.88, 8, [(j1, 1.0)], [(j1, 0.55), (j2, 0.45)])
        add_capsule_seg(arms_skin, b1, b2, rad * 0.88, rad * 0.72, 8, [(j2, 1.0)], [(j2, 1.0)])

    parts = [
        face_skin, arms_skin, lips_part, mouth_inner, teeth_upper, teeth_lower, tongue_part,
        eyelids_part, brows_part, shirt_part, trim_white, buttons_dark, hair_part, eye_l, eye_r,
    ]
    for p in parts:
        p.recompute_smooth_normals()
    return parts


def invert_t4(pos: Vec3) -> List[float]:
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
        off = len(self.buf)
        self.buf.extend(data)
        bv = {"buffer": 0, "byteOffset": off, "byteLength": len(data)}
        if target is not None:
            bv["target"] = target
        idx = len(self.buffer_views)
        self.buffer_views.append(bv)
        return idx

    def add_vec2_f32(self, items: Sequence[Vec2], target: int | None = 34962) -> int:
        raw = b"".join(struct.pack("<2f", u, v) for u, v in items)
        bv = self.add_bytes(raw, target)
        idx = len(self.accessors)
        self.accessors.append({"bufferView": bv, "componentType": 5126, "count": len(items), "type": "VEC2"})
        return idx

    def add_vec3_f32(self, items: Sequence[Vec3], target: int | None = 34962, with_minmax=False) -> int:
        raw = b"".join(struct.pack("<3f", x, y, z) for x, y, z in items)
        bv = self.add_bytes(raw, target)
        acc = {"bufferView": bv, "componentType": 5126, "count": len(items), "type": "VEC3"}
        if with_minmax and items:
            acc["min"] = [round(min(v[k] for v in items), 6) for k in range(3)]
            acc["max"] = [round(max(v[k] for v in items), 6) for k in range(3)]
        idx = len(self.accessors)
        self.accessors.append(acc)
        return idx

    def add_vec4_f32(self, items: Sequence[Vec4], target: int | None = 34962) -> int:
        raw = b"".join(struct.pack("<4f", x, y, z, w) for x, y, z, w in items)
        bv = self.add_bytes(raw, target)
        idx = len(self.accessors)
        self.accessors.append({"bufferView": bv, "componentType": 5126, "count": len(items), "type": "VEC4"})
        return idx

    def add_vec4_u8(self, items: Sequence[Tuple[int, int, int, int]], target: int | None = 34962) -> int:
        raw = b"".join(struct.pack("<4B", a, b, c, d) for a, b, c, d in items)
        bv = self.add_bytes(raw, target)
        idx = len(self.accessors)
        self.accessors.append({"bufferView": bv, "componentType": 5121, "count": len(items), "type": "VEC4"})
        return idx

    def add_indices_u16(self, items: Sequence[int]) -> int:
        raw = struct.pack(f"<{len(items)}H", *items)
        bv = self.add_bytes(raw, 34963)
        idx = len(self.accessors)
        self.accessors.append({
            "bufferView": bv, "componentType": 5123, "count": len(items), "type": "SCALAR",
            "min": [min(items)], "max": [max(items)],
        })
        return idx

    def add_scalar_f32(self, items: Sequence[float]) -> int:
        raw = struct.pack(f"<{len(items)}f", *items)
        bv = self.add_bytes(raw, None)
        idx = len(self.accessors)
        self.accessors.append({
            "bufferView": bv, "componentType": 5126, "count": len(items), "type": "SCALAR",
            "min": [round(min(items), 6)], "max": [round(max(items), 6)],
        })
        return idx

    def add_mat4_f32(self, mats: Sequence[List[float]]) -> int:
        raw = b"".join(struct.pack("<16f", *m) for m in mats)
        bv = self.add_bytes(raw, None)
        idx = len(self.accessors)
        self.accessors.append({"bufferView": bv, "componentType": 5126, "count": len(mats), "type": "MAT4"})
        return idx


def mat_color(name: str, hex_rgb: str, roughness: float, metallic: float = 0.0) -> dict:
    h = hex_rgb.lstrip("#")
    r, g, b = (srgb_to_linear(int(h[i:i + 2], 16) / 255.0) for i in (0, 2, 4))
    return {
        "name": name,
        "pbrMetallicRoughness": {
            "baseColorFactor": [round(r, 4), round(g, 4), round(b, 4), 1.0],
            "metallicFactor": metallic,
            "roughnessFactor": roughness,
        },
        "doubleSided": False,
    }


def mat_textured(name: str, tex_idx: int, roughness: float, metallic: float = 0.0) -> dict:
    return {
        "name": name,
        "pbrMetallicRoughness": {
            "baseColorTexture": {"index": tex_idx},
            "metallicFactor": metallic,
            "roughnessFactor": roughness,
        },
        "doubleSided": False,
    }


def build_anim(bb: BinBuilder, name: str, dur: float, samples: int, fn) -> dict:
    times = [dur * i / (samples - 1) for i in range(samples)]
    t_acc = bb.add_scalar_f32(times)
    tracks: Dict[int, List[Vec4]] = {}
    for t in times:
        for j, q in fn(t, dur).items():
            tracks.setdefault(j, []).append(q)
    samplers, channels = [], []
    for j in sorted(tracks):
        out_acc = bb.add_vec4_f32(tracks[j], None)
        si = len(samplers)
        samplers.append({"input": t_acc, "output": out_acc, "interpolation": "LINEAR"})
        channels.append({"sampler": si, "target": {"node": j, "path": "rotation"}})
    return {"name": name, "samplers": samplers, "channels": channels}


def build_glb(out_path: str):
    with tempfile.TemporaryDirectory() as tmp:
        tex_bytes = generate_embedded_textures(tmp)

    parts = build_parts()
    bb = BinBuilder()

    # Embed PNG images in binary chunk
    images = []
    textures = []
    tex_order = ["skin", "polo", "eye", "hair"]
    for key in tex_order:
        bv = bb.add_bytes(tex_bytes[key], target=None)
        img_idx = len(images)
        images.append({"name": f"{key}_tex", "mimeType": "image/png", "bufferView": bv})
        textures.append({"source": img_idx, "sampler": 0})

    samplers = [{"magFilter": 9729, "minFilter": 9987, "wrapS": 10497, "wrapT": 10497}]

    materials = [
        mat_textured("SkinWarmTextured", 0, roughness=0.56),      # 0
        mat_textured("PoloTealBadged", 1, roughness=0.72),        # 1
        mat_textured("EyeBrownTextured", 2, roughness=0.14),      # 2
        mat_textured("HairEspressoTextured", 3, roughness=0.58),  # 3
        mat_color("LipsCoralRose", "#C47062", roughness=0.45),    # 4
        mat_color("MouthInterior", "#40181B", roughness=0.92),    # 5
        mat_color("TeethIvory", "#F5F0E8", roughness=0.32),       # 6
        mat_color("TongueSoft", "#C96D68", roughness=0.55),       # 7
        mat_color("EyelidWarm", "#CC8F6B", roughness=0.56),       # 8
        mat_color("BrowEspresso", "#2D1C14", roughness=0.65),     # 9
        mat_color("PoloWhiteTrim", "#F3F2EE", roughness=0.66),    # 10
        mat_color("PoloButtonDark", "#0F4A4C", roughness=0.42),   # 11
    ]

    # Build skeleton nodes
    nodes: List[dict] = []
    children_map: Dict[int, List[int]] = {i: [] for i in range(len(JOINT_DEFS))}
    for i, (_, p, _) in enumerate(JOINT_DEFS):
        if p >= 0:
            children_map[p].append(i)
    for i, (nm, _, t) in enumerate(JOINT_DEFS):
        n: dict = {"name": nm, "translation": [round(t[0], 5), round(t[1], 5), round(t[2], 5)]}
        if children_map[i]:
            n["children"] = children_map[i]
        nodes.append(n)

    inv_acc = bb.add_mat4_f32([invert_t4(p) for p in JOINT_WORLD])
    skins = [{"name": "MeebaCoachV2Skin", "inverseBindMatrices": inv_acc, "skeleton": J_ROOT, "joints": list(range(len(JOINT_DEFS)))}]

    meshes: List[dict] = []
    scene_nodes = [J_ROOT]
    for p in parts:
        prim: dict = {
            "attributes": {
                "POSITION": bb.add_vec3_f32(p.positions, with_minmax=True),
                "NORMAL": bb.add_vec3_f32(p.normals),
                "TEXCOORD_0": bb.add_vec2_f32(p.uvs),
                "JOINTS_0": bb.add_vec4_u8(p.joints),
                "WEIGHTS_0": bb.add_vec4_f32(p.weights),
            },
            "indices": bb.add_indices_u16(p.indices),
            "material": p.material_index,
        }
        mdef: dict = {"name": f"{p.name}Mesh", "primitives": [prim]}
        if p.include_morphs:
            prim["targets"] = [
                {"POSITION": bb.add_vec3_f32(p.morph_deltas[ti], target=None, with_minmax=True)}
                for ti in range(len(ORDERED_MORPH_TARGETS))
            ]
            mdef["weights"] = [0.0] * len(ORDERED_MORPH_TARGETS)
            mdef["extras"] = {"targetNames": list(ORDERED_MORPH_TARGETS)}
        mi = len(meshes)
        meshes.append(mdef)
        ni = len(nodes)
        nodes.append({"name": p.name, "mesh": mi, "skin": 0})
        scene_nodes.append(ni)

    # 6 required skeletal animation clips
    animations = [
        build_anim(bb, "idle_listen", 4.0, 17, lambda t, d: {
            J_CHEST: euler_xyz_to_quat(math.radians(1.1 * math.sin(2 * math.pi * t / d)), 0.0, 0.0),
            J_HEAD: euler_xyz_to_quat(
                math.radians(1.4 * math.sin(2 * math.pi * t / d)),
                math.radians(2.2 * math.sin(math.pi * t / d)),
                math.radians(1.6 * math.sin(math.pi * t / d + 0.7)),
            ),
            J_FARM_R: euler_xyz_to_quat(math.radians(1.8 * math.sin(2 * math.pi * t / d)), 0.0, 0.0),
        }),
        build_anim(bb, "talk_calm", 2.8, 17, lambda t, d: {
            J_CHEST: euler_xyz_to_quat(math.radians(1.5 * math.sin(2 * math.pi * t / d)), math.radians(1.0 * math.sin(4 * math.pi * t / d)), 0.0),
            J_HEAD: euler_xyz_to_quat(
                math.radians(3.0 * math.sin(4 * math.pi * t / d)),
                math.radians(3.8 * math.sin(2 * math.pi * t / d)),
                math.radians(2.2 * math.cos(2 * math.pi * t / d)),
            ),
            J_FARM_R: euler_xyz_to_quat(math.radians(4.5 * math.sin(2 * math.pi * t / d)), math.radians(2.5 * math.cos(2 * math.pi * t / d)), 0.0),
            J_HAND_R: euler_xyz_to_quat(math.radians(-4.0 * math.sin(4 * math.pi * t / d)), 0.0, 0.0),
        }),
        build_anim(bb, "talk_encouraging", 2.6, 17, lambda t, d: {
            J_CHEST: euler_xyz_to_quat(math.radians(2.2 * math.sin(2 * math.pi * t / d)), 0.0, 0.0),
            J_HEAD: euler_xyz_to_quat(
                math.radians(4.4 * math.sin(4 * math.pi * t / d)),
                math.radians(3.0 * math.sin(2 * math.pi * t / d)),
                math.radians(2.8 * math.sin(2 * math.pi * t / d)),
            ),
            J_FARM_R: euler_xyz_to_quat(math.radians(6.0 * math.sin(2 * math.pi * t / d)), 0.0, 0.0),
            J_HAND_R: euler_xyz_to_quat(math.radians(-5.5 * math.sin(2 * math.pi * t / d)), 0.0, 0.0),
        }),
        build_anim(bb, "think_brief", 3.2, 17, lambda t, d: {
            J_HEAD: euler_xyz_to_quat(
                math.radians(-3.5 + 1.0 * math.sin(2 * math.pi * t / d)),
                math.radians(6.2 + 1.5 * math.sin(math.pi * t / d)),
                math.radians(-4.5),
            ),
            J_EYE_L: euler_xyz_to_quat(math.radians(-5.5), math.radians(7.0), 0.0),
            J_EYE_R: euler_xyz_to_quat(math.radians(-5.5), math.radians(7.0), 0.0),
        }),
        build_anim(bb, "nod_warm", 1.6, 13, lambda t, d: {
            J_HEAD: euler_xyz_to_quat(math.radians(8.5 * math.sin(2 * math.pi * t / d)), 0.0, 0.0),
            J_NECK: euler_xyz_to_quat(math.radians(3.0 * math.sin(2 * math.pi * t / d)), 0.0, 0.0),
        }),
        build_anim(bb, "interrupted", 0.8, 9, lambda t, d: {
            J_HEAD: euler_xyz_to_quat(math.radians(-2.0 * math.sin(math.pi * t / d)), 0.0, 0.0),
            J_CHEST: euler_xyz_to_quat(math.radians(0.8 * math.sin(math.pi * t / d)), 0.0, 0.0),
        }),
    ]

    gltf = {
        "asset": {"version": "2.0", "generator": "MeebaSpeak-CoachV2-Textured-Rig-Builder"},
        "scene": 0,
        "scenes": [{"name": "MeebaCoachV2Scene", "nodes": scene_nodes}],
        "nodes": nodes,
        "skins": skins,
        "meshes": meshes,
        "materials": materials,
        "textures": textures,
        "images": images,
        "samplers": samplers,
        "animations": animations,
        "bufferViews": bb.buffer_views,
        "accessors": bb.accessors,
        "buffers": [{"byteLength": len(bb.buf)}],
    }

    j_bytes = json.dumps(gltf, separators=(",", ":")).encode("utf-8")
    j_bytes += b" " * ((4 - len(j_bytes) % 4) % 4)
    b_bytes = bytes(bb.buf)
    b_bytes += b"\x00" * ((4 - len(b_bytes) % 4) % 4)
    total = 12 + 8 + len(j_bytes) + 8 + len(b_bytes)

    os.makedirs(os.path.dirname(os.path.abspath(out_path)), exist_ok=True)
    with open(out_path, "wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, total))
        f.write(struct.pack("<II", len(j_bytes), 0x4E4F534A))
        f.write(j_bytes)
        f.write(struct.pack("<II", len(b_bytes), 0x004E4942))
        f.write(b_bytes)

    print(
        f"BUILT: {out_path} ({total} bytes, {len(nodes)} nodes, {len(JOINT_DEFS)} bones, "
        f"{len(meshes)} meshes, {len(images)} embedded PNGs, {len(ORDERED_MORPH_TARGETS)} morph targets, "
        f"{len(animations)} clips)"
    )


if __name__ == "__main__":
    out = sys.argv[1] if len(sys.argv) > 1 else "app/src/main/assets/avatar_v2/meeba_coach_v2.glb"
    build_glb(out)
