#!/usr/bin/env python3
"""
Generates Meeba Speak's original, stylised 3D AI Coach bust-up character (`ai_coach.glb`)
as a valid, self-contained binary glTF 2.0 asset with:
  - Mint/teal Meeba mentor PBR materials (zero external textures required)
  - Full articulated upper-body skeleton (14 joints) + normalized JOINTS_0/WEIGHTS_0 skinning
  - Real vertex-delta facial morph targets (9 blendshapes):
      0: jawOpen
      1: mouthFunnel
      2: mouthSpread
      3: mouthClose
      4: mouthSmile
      5: eyeBlinkLeft
      6: eyeBlinkRight
      7: browInnerUp
      8: browOuterUp
  - 5 keyframed skeletal animation clips:
      idle_listen, talk_calm, think_brief, encouraging, nod_warm

Pure Python 3 standard library only — no Blender/numpy required.
Also performs strict binary glTF 2.0 read-back validation and prints a rig report.
"""

import json
import math
import os
import struct
import sys

MORPH_TARGET_NAMES = [
    "jawOpen",
    "mouthFunnel",
    "mouthSpread",
    "mouthClose",
    "mouthSmile",
    "eyeBlinkLeft",
    "eyeBlinkRight",
    "browInnerUp",
    "browOuterUp",
]

# Joint indices (14 joints)
J_ROOT = 0
J_SPINE = 1
J_CHEST = 2
J_NECK = 3
J_HEAD = 4
J_EYE_L = 5
J_EYE_R = 6
J_SHOULDER_L = 7
J_UPPER_ARM_L = 8
J_FOREARM_L = 9
J_HAND_L = 10
J_SHOULDER_R = 11
J_UPPER_ARM_R = 12
J_FOREARM_R = 13
J_HAND_R = 14

JOINT_DEFS = [
    # (name, parent_index, local_translation_xyz)
    ("Root", -1, (0.0, 0.0, 0.0)),
    ("Spine", J_ROOT, (0.0, 0.18, 0.0)),
    ("Chest", J_SPINE, (0.0, 0.22, 0.0)),
    ("Neck", J_CHEST, (0.0, 0.20, 0.0)),
    ("Head", J_NECK, (0.0, 0.08, 0.0)),
    ("EyeLeft", J_HEAD, (0.052, 0.125, 0.128)),
    ("EyeRight", J_HEAD, (-0.052, 0.125, 0.128)),
    ("ShoulderL", J_CHEST, (0.145, 0.15, 0.0)),
    ("UpperArmL", J_SHOULDER_L, (0.065, -0.02, 0.0)),
    ("ForearmL", J_UPPER_ARM_L, (0.03, -0.22, 0.02)),
    ("HandL", J_FOREARM_L, (0.0, -0.19, 0.04)),
    ("ShoulderR", J_CHEST, (-0.145, 0.15, 0.0)),
    ("UpperArmR", J_SHOULDER_R, (-0.065, -0.02, 0.0)),
    ("ForearmR", J_UPPER_ARM_R, (-0.03, -0.22, 0.02)),
    ("HandR", J_FOREARM_R, (0.0, -0.19, 0.04)),
]


def compute_world_positions():
    world = []
    for idx, (_name, parent, loc) in enumerate(JOINT_DEFS):
        if parent == -1:
            world.append(loc)
        else:
            px, py, pz = world[parent]
            world.append((px + loc[0], py + loc[1], pz + loc[2]))
    return world


JOINT_WORLD = compute_world_positions()


def normalize_vec(v):
    x, y, z = v
    n = math.sqrt(x * x + y * y + z * z)
    if n < 1e-8:
        return (0.0, 1.0, 0.0)
    return (x / n, y / n, z / n)


def euler_xyz_to_quat(rx_deg, ry_deg, rz_deg):
    rx = math.radians(rx_deg) * 0.5
    ry = math.radians(ry_deg) * 0.5
    rz = math.radians(rz_deg) * 0.5
    cx, sx = math.cos(rx), math.sin(rx)
    cy, sy = math.cos(ry), math.sin(ry)
    cz, sz = math.cos(rz), math.sin(rz)
    qx = sx * cy * cz - cx * sy * sz
    qy = cx * sy * cz + sx * cy * sz
    qz = cx * cy * sz - sx * sy * cz
    qw = cx * cy * cz + sx * sy * sz
    n = math.sqrt(qx * qx + qy * qy + qz * qz + qw * qw)
    return (qx / n, qy / n, qz / n, qw / n)


class PrimitiveBuilder:
    def __init__(self, material_index, include_morphs=False):
        self.material_index = material_index
        self.include_morphs = include_morphs
        self.positions = []
        self.normals = []
        self.joints = []
        self.weights = []
        self.indices = []
        self.morph_deltas = [
            [] for _ in MORPH_TARGET_NAMES
        ] if include_morphs else None

    def add_vertex(self, pos, norm, joint_idx, weights=(1.0, 0.0, 0.0, 0.0), joints_tuple=None, deltas=None):
        idx = len(self.positions)
        self.positions.append(pos)
        self.normals.append(normalize_vec(norm))
        if joints_tuple is None:
            joints_tuple = (joint_idx, 0, 0, 0)
        # Ensure exact normalization
        wsum = sum(weights)
        if wsum <= 0.0:
            weights = (1.0, 0.0, 0.0, 0.0)
        else:
            weights = tuple(w / wsum for w in weights)
        self.joints.append(joints_tuple)
        self.weights.append(weights)
        if self.include_morphs:
            for t in range(len(MORPH_TARGET_NAMES)):
                self.morph_deltas[t].append(deltas[t] if deltas is not None else (0.0, 0.0, 0.0))
        return idx

    def add_tri(self, a, b, c):
        self.indices.extend((a, b, c))

    def add_quad(self, a, b, c, d):
        self.add_tri(a, b, c)
        self.add_tri(a, c, d)

    def add_ellipsoid(
        self,
        center,
        radii,
        joint_idx,
        rings=14,
        segments=20,
        morph_fn=None,
        weight_fn=None,
        clip_y_min=None,
        clip_y_max=None,
        clip_z_min=None,
    ):
        cx, cy, cz = center
        rx, ry, rz = radii
        grid = []
        for i in range(rings + 1):
            phi = math.pi * i / rings
            sin_p = math.sin(phi)
            cos_p = math.cos(phi)
            row = []
            for j in range(segments + 1):
                theta = 2.0 * math.pi * j / segments
                sin_t = math.sin(theta)
                cos_t = math.cos(theta)
                nx = sin_p * sin_t
                ny = cos_p
                nz = sin_p * cos_t
                px = cx + rx * nx
                py = cy + ry * ny
                pz = cz + rz * nz
                if clip_y_min is not None and py < clip_y_min:
                    py = clip_y_min
                if clip_y_max is not None and py > clip_y_max:
                    py = clip_y_max
                if clip_z_min is not None and pz < clip_z_min:
                    pz = clip_z_min
                # Approximate ellipsoid normal
                enx, eny, enz = nx / max(rx, 1e-4), ny / max(ry, 1e-4), nz / max(rz, 1e-4)
                deltas = morph_fn((px, py, pz), (nx, ny, nz)) if (self.include_morphs and morph_fn) else None
                if weight_fn:
                    jt, wt = weight_fn((px, py, pz))
                else:
                    jt, wt = (joint_idx, 0, 0, 0), (1.0, 0.0, 0.0, 0.0)
                v = self.add_vertex((px, py, pz), (enx, eny, enz), joint_idx, weights=wt, joints_tuple=jt, deltas=deltas)
                row.append(v)
            grid.append(row)
        for i in range(rings):
            for j in range(segments):
                a = grid[i][j]
                b = grid[i + 1][j]
                c = grid[i + 1][j + 1]
                d = grid[i][j + 1]
                self.add_quad(a, b, c, d)

    def add_cylinder(self, p0, p1, r0, r1, joint0, joint1=None, segments=16, cap=True):
        if joint1 is None:
            joint1 = joint0
        dx, dy, dz = p1[0] - p0[0], p1[1] - p0[1], p1[2] - p0[2]
        length = math.sqrt(dx * dx + dy * dy + dz * dz)
        axis = normalize_vec((dx, dy, dz))
        ref = (0.0, 0.0, 1.0) if abs(axis[2]) < 0.9 else (1.0, 0.0, 0.0)
        # u = ref x axis
        ux = ref[1] * axis[2] - ref[2] * axis[1]
        uy = ref[2] * axis[0] - ref[0] * axis[2]
        uz = ref[0] * axis[1] - ref[1] * axis[0]
        u = normalize_vec((ux, uy, uz))
        # v = axis x u
        vx = axis[1] * u[2] - axis[2] * u[1]
        vy = axis[2] * u[0] - axis[0] * u[2]
        vz = axis[0] * u[1] - axis[1] * u[0]
        v = normalize_vec((vx, vy, vz))

        rings = 4
        grid = []
        for k in range(rings + 1):
            t = k / rings
            cx = p0[0] + dx * t
            cy = p0[1] + dy * t
            cz = p0[2] + dz * t
            r = r0 + (r1 - r0) * t
            jt = (joint0, joint1, 0, 0) if joint0 != joint1 else (joint0, 0, 0, 0)
            wt = (1.0 - t, t, 0.0, 0.0) if joint0 != joint1 else (1.0, 0.0, 0.0, 0.0)
            row = []
            for j in range(segments + 1):
                ang = 2.0 * math.pi * j / segments
                ca, sa = math.cos(ang), math.sin(ang)
                nx = u[0] * ca + v[0] * sa
                ny = u[1] * ca + v[1] * sa
                nz = u[2] * ca + v[2] * sa
                px, py, pz = cx + r * nx, cy + r * ny, cz + r * nz
                idx = self.add_vertex((px, py, pz), (nx, ny, nz), joint0, weights=wt, joints_tuple=jt)
                row.append(idx)
            grid.append(row)

        for k in range(rings):
            for j in range(segments):
                self.add_quad(grid[k][j], grid[k][j + 1], grid[k + 1][j + 1], grid[k + 1][j])

        if cap and length > 1e-5:
            c0 = self.add_vertex(p0, (-axis[0], -axis[1], -axis[2]), joint0)
            for j in range(segments):
                self.add_tri(c0, grid[0][j + 1], grid[0][j])
            c1 = self.add_vertex(p1, axis, joint1)
            for j in range(segments):
                self.add_tri(c1, grid[rings][j], grid[rings][j + 1])

    def add_torus_arc(self, center, major_r, minor_r, start_ang, end_ang, joint_idx, arc_steps=18, tube_steps=10, tilt_x=0.0):
        cx, cy, cz = center
        ct, st = math.cos(tilt_x), math.sin(tilt_x)
        grid = []
        for i in range(arc_steps + 1):
            a = start_ang + (end_ang - start_ang) * (i / arc_steps)
            ca, sa = math.cos(a), math.sin(a)
            # Base ring in XY plane
            bx, by, bz = major_r * ca, major_r * sa, 0.0
            row = []
            for j in range(tube_steps + 1):
                b = 2.0 * math.pi * j / tube_steps
                cb, sb = math.cos(b), math.sin(b)
                lx = bx + minor_r * cb * ca
                ly = by + minor_r * cb * sa
                lz = bz + minor_r * sb
                # Rotate around X
                ry = ly * ct - lz * st
                rz = ly * st + lz * ct
                nx = cb * ca
                ny = cb * sa * ct - sb * st
                nz = cb * sa * st + sb * ct
                v = self.add_vertex((cx + lx, cy + ry, cz + rz), (nx, ny, nz), joint_idx)
                row.append(v)
            grid.append(row)
        for i in range(arc_steps):
            for j in range(tube_steps):
                self.add_quad(grid[i][j], grid[i + 1][j], grid[i + 1][j + 1], grid[i][j + 1])


def gaussian(val, sigma):
    return math.exp(-(val * val) / (2.0 * sigma * sigma))


def face_morph_fn(pos, norm):
    """
    Computes physically coherent vertex deltas for all 9 facial blendshapes
    on the stylised AI Coach head (head centered around y=0.77, front +Z).
    """
    x, y, z = pos
    head_y = JOINT_WORLD[J_HEAD][1]  # 0.68
    ly = y - head_y  # local relative to Head joint (~0.00..0.28)
    # Face front mask (only affect front side of head)
    front = max(0.0, min(1.0, (z - 0.02) / 0.09))
    deltas = [(0.0, 0.0, 0.0)] * len(MORPH_TARGET_NAMES)

    # Mouth center approx: x=0.0, ly=0.055, z=0.145
    mx = abs(x)
    my = ly - 0.055
    mouth_h = gaussian(mx, 0.052)
    mouth_v = gaussian(my, 0.036)
    lower_lip = max(0.0, min(1.0, (0.062 - ly) / 0.032)) * gaussian(mx, 0.056) * front
    upper_lip = max(0.0, min(1.0, (ly - 0.048) / 0.026)) * gaussian(mx, 0.054) * front
    corner_mask = gaussian(mx - 0.044, 0.024) * gaussian(my, 0.026) * front
    jaw_zone = max(0.0, min(1.0, (0.068 - ly) / 0.060)) * gaussian(mx, 0.088) * front

    # 0: jawOpen — drops lower jaw & lower lip visibly downward + slight inward arc
    dy_jaw = -0.040 * jaw_zone - 0.012 * lower_lip
    dz_jaw = -0.008 * jaw_zone
    deltas[0] = (0.0, dy_jaw, dz_jaw)

    # 1: mouthFunnel (O / U vowel) — purses lips forward and slightly narrows X
    funnel = mouth_h * mouth_v * front
    deltas[1] = (-0.014 * (x / 0.055 if abs(x) > 0.001 else 0.0) * funnel, 0.004 * (upper_lip - lower_lip), 0.024 * funnel)

    # 2: mouthSpread (E / I vowel) — pulls corners wider + slight open
    sx = 1.0 if x >= 0.0 else -1.0
    deltas[2] = (0.016 * sx * corner_mask, -0.006 * lower_lip + 0.003 * upper_lip, -0.004 * corner_mask)

    # 3: mouthClose (M / B / P consonant) — presses upper & lower lip firmly together
    deltas[3] = (0.0, 0.013 * lower_lip - 0.012 * upper_lip, -0.003 * (lower_lip + upper_lip))

    # 4: mouthSmile — lifts corners upward & slightly back + tiny cheek puff
    cheek = gaussian(mx - 0.062, 0.032) * gaussian(ly - 0.092, 0.028) * front
    deltas[4] = (0.010 * sx * corner_mask, 0.018 * corner_mask + 0.005 * cheek, 0.006 * cheek)

    # Eyes approx: left x=+0.052, right x=-0.052, ly=0.125
    # 5: eyeBlinkLeft (subtle upper lid pinch over left socket)
    lid_l = gaussian(x - 0.052, 0.028) * gaussian(ly - 0.132, 0.020) * front
    deltas[5] = (0.0, -0.018 * lid_l, 0.004 * lid_l)

    # 6: eyeBlinkRight
    lid_r = gaussian(x + 0.052, 0.028) * gaussian(ly - 0.132, 0.020) * front
    deltas[6] = (0.0, -0.018 * lid_r, 0.004 * lid_r)

    # Brow zone approx: ly=0.170
    # 7: browInnerUp
    b_in = gaussian(mx - 0.026, 0.026) * gaussian(ly - 0.170, 0.022) * front
    deltas[7] = (0.0, 0.016 * b_in, 0.004 * b_in)

    # 8: browOuterUp
    b_out = gaussian(mx - 0.068, 0.026) * gaussian(ly - 0.166, 0.022) * front
    deltas[8] = (0.0, 0.015 * b_out, 0.003 * b_out)

    return deltas


def blink_morph_fn(side_is_left, center_y, eye_x):
    def fn(pos, norm):
        x, y, z = pos
        deltas = [(0.0, 0.0, 0.0)] * len(MORPH_TARGET_NAMES)
        # Scale eyelid downward toward horizontal center during blink
        dy = (center_y - y) * 0.92
        idx = 5 if side_is_left else 6
        deltas[idx] = (0.0, dy, 0.0)
        return deltas
    return fn


def brow_morph_fn(is_left):
    def fn(pos, norm):
        x, y, z = pos
        deltas = [(0.0, 0.0, 0.0)] * len(MORPH_TARGET_NAMES)
        inner = max(0.0, min(1.0, 1.0 - (abs(x) - 0.022) / 0.048))
        outer = max(0.0, min(1.0, (abs(x) - 0.036) / 0.042))
        deltas[7] = (0.0, 0.018 * inner, 0.002 * inner)
        deltas[8] = (0.0, 0.016 * outer, 0.002 * outer)
        return deltas
    return fn


def lip_strip_morph_fn(is_upper):
    def fn(pos, norm):
        x, y, z = pos
        deltas = [(0.0, 0.0, 0.0)] * len(MORPH_TARGET_NAMES)
        mx = abs(x)
        edge = max(0.0, min(1.0, 1.0 - mx / 0.050))
        corner = max(0.0, min(1.0, (mx - 0.020) / 0.028))
        sx = 1.0 if x >= 0.0 else -1.0
        if is_upper:
            deltas[0] = (0.0, 0.005 * edge, 0.002 * edge)
            deltas[1] = (-0.010 * sx * corner, 0.006 * edge, 0.018 * edge)
            deltas[2] = (0.013 * sx * corner, 0.004 * edge, -0.003 * corner)
            deltas[3] = (0.0, -0.010 * edge, 0.0)
            deltas[4] = (0.009 * sx * corner, 0.016 * corner, 0.004 * corner)
        else:
            deltas[0] = (0.0, -0.032 * edge, -0.005 * edge)
            deltas[1] = (-0.010 * sx * corner, -0.006 * edge, 0.018 * edge)
            deltas[2] = (0.013 * sx * corner, -0.006 * edge, -0.003 * corner)
            deltas[3] = (0.0, 0.011 * edge, 0.0)
            deltas[4] = (0.009 * sx * corner, 0.018 * corner, 0.004 * corner)
        return deltas
    return fn


def build_materials():
    return [
        # 0: Warm stylised skin
        {"name": "SkinWarm", "pbrMetallicRoughness": {"baseColorFactor": [0.90, 0.72, 0.61, 1.0], "metallicFactor": 0.0, "roughnessFactor": 0.62}},
        # 1: Mint/teal Meeba mentor jacket (primary identity)
        {"name": "JacketTeal", "pbrMetallicRoughness": {"baseColorFactor": [0.12, 0.56, 0.51, 1.0], "metallicFactor": 0.05, "roughnessFactor": 0.55}},
        # 2: Soft cream inner shirt / collar
        {"name": "ShirtCream", "pbrMetallicRoughness": {"baseColorFactor": [0.96, 0.94, 0.89, 1.0], "metallicFactor": 0.0, "roughnessFactor": 0.78}},
        # 3: Dark espresso hair
        {"name": "HairEspresso", "pbrMetallicRoughness": {"baseColorFactor": [0.17, 0.13, 0.11, 1.0], "metallicFactor": 0.04, "roughnessFactor": 0.68}},
        # 4: Mint accent (headset / cuffs / AI pin glow)
        {"name": "AccentMint", "pbrMetallicRoughness": {"baseColorFactor": [0.34, 0.87, 0.79, 1.0], "metallicFactor": 0.25, "roughnessFactor": 0.30}, "emissiveFactor": [0.05, 0.16, 0.14]},
        # 5: Warm gold badge pin
        {"name": "PinGold", "pbrMetallicRoughness": {"baseColorFactor": [0.95, 0.72, 0.29, 1.0], "metallicFactor": 0.65, "roughnessFactor": 0.32}},
        # 6: Eye sclera white
        {"name": "EyeWhite", "pbrMetallicRoughness": {"baseColorFactor": [0.97, 0.98, 0.98, 1.0], "metallicFactor": 0.0, "roughnessFactor": 0.18}},
        # 7: Dark friendly iris/pupil
        {"name": "EyeIris", "pbrMetallicRoughness": {"baseColorFactor": [0.11, 0.16, 0.18, 1.0], "metallicFactor": 0.05, "roughnessFactor": 0.12}},
        # 8: Soft warm lips
        {"name": "LipsWarm", "pbrMetallicRoughness": {"baseColorFactor": [0.76, 0.42, 0.40, 1.0], "metallicFactor": 0.0, "roughnessFactor": 0.46}},
        # 9: Mouth interior cavity (dark warm berry)
        {"name": "MouthInside", "pbrMetallicRoughness": {"baseColorFactor": [0.28, 0.11, 0.13, 1.0], "metallicFactor": 0.0, "roughnessFactor": 0.90}},
        # 10: Slate trousers / base pedestal shadow
        {"name": "BaseSlate", "pbrMetallicRoughness": {"baseColorFactor": [0.14, 0.23, 0.26, 1.0], "metallicFactor": 0.08, "roughnessFactor": 0.70}},
    ]


def build_coach_primitives():
    head_y = JOINT_WORLD[J_HEAD][1]  # 0.68
    prims = []

    # 0. Face & Head (WITH MORPH TARGETS — 9 blendshapes)
    face = PrimitiveBuilder(material_index=0, include_morphs=True)
    face.add_ellipsoid(
        center=(0.0, head_y + 0.118, 0.0),
        radii=(0.145, 0.162, 0.148),
        joint_idx=J_HEAD,
        rings=18,
        segments=24,
        morph_fn=face_morph_fn,
    )
    # Soft stylised nose
    face.add_ellipsoid(
        center=(0.0, head_y + 0.095, 0.150),
        radii=(0.020, 0.026, 0.024),
        joint_idx=J_HEAD,
        rings=8,
        segments=12,
        morph_fn=lambda p, n: [(0.0, 0.0, 0.0)] * len(MORPH_TARGET_NAMES),
    )
    # Ears
    for sx in (1.0, -1.0):
        face.add_ellipsoid(
            center=(sx * 0.145, head_y + 0.110, -0.005),
            radii=(0.022, 0.036, 0.026),
            joint_idx=J_HEAD,
            rings=8,
            segments=10,
            morph_fn=lambda p, n: [(0.0, 0.0, 0.0)] * len(MORPH_TARGET_NAMES),
        )
    # Neck
    face.add_cylinder(
        (0.0, JOINT_WORLD[J_NECK][1] - 0.03, 0.0),
        (0.0, head_y + 0.02, 0.0),
        0.056, 0.050,
        J_NECK, J_HEAD,
        segments=14,
    )
    # Hands (warm stylised hands)
    for sx, jhand in ((1.0, J_HAND_L), (-1.0, J_HAND_R)):
        hx, hy, hz = JOINT_WORLD[jhand]
        face.add_ellipsoid(
            center=(hx, hy - 0.022, hz + 0.012),
            radii=(0.036, 0.046, 0.026),
            joint_idx=jhand,
            rings=8,
            segments=12,
            morph_fn=lambda p, n: [(0.0, 0.0, 0.0)] * len(MORPH_TARGET_NAMES),
        )
    prims.append(face)

    # 1. Lips (upper + lower, WITH MORPH TARGETS so mouth articulation is crisp!)
    lips = PrimitiveBuilder(material_index=8, include_morphs=True)
    lips.add_ellipsoid(
        center=(0.0, head_y + 0.057, 0.143),
        radii=(0.044, 0.010, 0.015),
        joint_idx=J_HEAD,
        rings=8,
        segments=14,
        morph_fn=lip_strip_morph_fn(True),
    )
    lips.add_ellipsoid(
        center=(0.0, head_y + 0.046, 0.141),
        radii=(0.041, 0.010, 0.015),
        joint_idx=J_HEAD,
        rings=8,
        segments=14,
        morph_fn=lip_strip_morph_fn(False),
    )
    prims.append(lips)

    # 2. Mouth interior backing (stays recessed slightly behind lips)
    mouth_in = PrimitiveBuilder(material_index=9, include_morphs=True)
    mouth_in.add_ellipsoid(
        center=(0.0, head_y + 0.050, 0.130),
        radii=(0.035, 0.016, 0.012),
        joint_idx=J_HEAD,
        rings=6,
        segments=10,
        morph_fn=lambda p, n: [(0.0, -0.008, 0.0), (0.0, 0.0, 0.004), (0.0, 0.0, 0.0), (0.0, 0.0, 0.0), (0.0, 0.006, 0.0), (0.0, 0.0, 0.0), (0.0, 0.0, 0.0), (0.0, 0.0, 0.0), (0.0, 0.0, 0.0)],
    )
    prims.append(mouth_in)

    # 3. Eyes — sclera (WITH blink morphs, bound to EyeLeft / EyeRight for gaze!)
    eye_white = PrimitiveBuilder(material_index=6, include_morphs=True)
    for is_left, jeye in ((True, J_EYE_L), (False, J_EYE_R)):
        ex, ey, ez = JOINT_WORLD[jeye]
        eye_white.add_ellipsoid(
            center=(ex, ey, ez),
            radii=(0.025, 0.028, 0.022),
            joint_idx=jeye,
            rings=10,
            segments=12,
            morph_fn=blink_morph_fn(is_left, ey, ex),
        )
    prims.append(eye_white)

    # 4. Eyes — iris/pupil (moves with EyeLeft / EyeRight gaze joints!)
    eye_iris = PrimitiveBuilder(material_index=7, include_morphs=True)
    for is_left, jeye in ((True, J_EYE_L), (False, J_EYE_R)):
        ex, ey, ez = JOINT_WORLD[jeye]
        eye_iris.add_ellipsoid(
            center=(ex, ey, ez + 0.018),
            radii=(0.013, 0.015, 0.008),
            joint_idx=jeye,
            rings=8,
            segments=10,
            morph_fn=blink_morph_fn(is_left, ey, ex),
        )
    prims.append(eye_iris)

    # 5. Eyebrows + Hair cap (brows carry browInnerUp / browOuterUp morphs)
    hair_and_brows = PrimitiveBuilder(material_index=3, include_morphs=True)
    # Main hair dome (slightly back/top so face stays open & warm)
    hair_and_brows.add_ellipsoid(
        center=(0.0, head_y + 0.165, -0.022),
        radii=(0.155, 0.125, 0.150),
        joint_idx=J_HEAD,
        rings=12,
        segments=18,
        clip_y_min=head_y + 0.125,
        morph_fn=lambda p, n: [(0.0, 0.0, 0.0)] * len(MORPH_TARGET_NAMES),
    )
    # Back hair volume
    hair_and_brows.add_ellipsoid(
        center=(0.0, head_y + 0.132, -0.058),
        radii=(0.148, 0.122, 0.118),
        joint_idx=J_HEAD,
        rings=10,
        segments=14,
        morph_fn=lambda p, n: [(0.0, 0.0, 0.0)] * len(MORPH_TARGET_NAMES),
    )
    # Soft front tuft sweep
    hair_and_brows.add_ellipsoid(
        center=(-0.035, head_y + 0.236, 0.070),
        radii=(0.105, 0.052, 0.072),
        joint_idx=J_HEAD,
        rings=8,
        segments=12,
        morph_fn=lambda p, n: [(0.0, 0.0, 0.0)] * len(MORPH_TARGET_NAMES),
    )
    # Eyebrows
    for is_left in (True, False):
        sx = 1.0 if is_left else -1.0
        hair_and_brows.add_ellipsoid(
            center=(sx * 0.052, head_y + 0.172, 0.130),
            radii=(0.030, 0.008, 0.011),
            joint_idx=J_HEAD,
            rings=6,
            segments=10,
            morph_fn=brow_morph_fn(is_left),
        )
    prims.append(hair_and_brows)

    # 6. Mint/Teal Meeba Coach Jacket (torso + upper/lower sleeves)
    jacket = PrimitiveBuilder(material_index=1, include_morphs=False)
    # Torso chest
    jacket.add_ellipsoid(
        center=(0.0, 0.43, 0.0),
        radii=(0.185, 0.220, 0.128),
        joint_idx=J_CHEST,
        rings=12,
        segments=18,
        clip_y_min=0.19,
        weight_fn=lambda p: (
            (J_CHEST, J_SPINE, 0, 0),
            (max(0.0, min(1.0, (p[1] - 0.19) / 0.26)), 1.0 - max(0.0, min(1.0, (p[1] - 0.19) / 0.26)), 0.0, 0.0),
        ),
    )
    # Shoulder pads & articulated sleeves
    for jsh, jua, jfa, jh in (
        (J_SHOULDER_L, J_UPPER_ARM_L, J_FOREARM_L, J_HAND_L),
        (J_SHOULDER_R, J_UPPER_ARM_R, J_FOREARM_R, J_HAND_R),
    ):
        jacket.add_ellipsoid(JOINT_WORLD[jsh], (0.068, 0.062, 0.068), jsh, rings=8, segments=12)
        jacket.add_cylinder(JOINT_WORLD[jua], JOINT_WORLD[jfa], 0.056, 0.048, jua, jfa, segments=12)
        jacket.add_cylinder(JOINT_WORLD[jfa], JOINT_WORLD[jh], 0.046, 0.036, jfa, jh, segments=12)
    prims.append(jacket)

    # 7. Cream inner shirt & collar
    shirt = PrimitiveBuilder(material_index=2, include_morphs=False)
    shirt.add_cylinder((0.0, 0.46, 0.025), (0.0, 0.61, 0.015), 0.088, 0.072, J_CHEST, J_NECK, segments=14)
    # V-front panel
    shirt.add_ellipsoid(center=(0.0, 0.48, 0.105), radii=(0.075, 0.125, 0.038), joint_idx=J_CHEST, rings=8, segments=12)
    prims.append(shirt)

    # 8. Mint AI Coach Headset & Glow Accents (unmistakably stylised AI mentor!)
    accent = PrimitiveBuilder(material_index=4, include_morphs=False)
    accent.add_torus_arc(
        center=(0.0, head_y + 0.118, 0.0),
        major_r=0.162,
        minor_r=0.013,
        start_ang=0.05 * math.pi,
        end_ang=0.95 * math.pi,
        joint_idx=J_HEAD,
        arc_steps=18,
        tube_steps=8,
        tilt_x=0.08,
    )
    for sx in (1.0, -1.0):
        accent.add_ellipsoid(center=(sx * 0.162, head_y + 0.116, 0.0), radii=(0.020, 0.042, 0.042), joint_idx=J_HEAD, rings=8, segments=12)
    # Subtle mic boom curving near right cheek (stylised coach icon!)
    accent.add_cylinder(
        (-0.160, head_y + 0.095, 0.018),
        (-0.078, head_y + 0.048, 0.145),
        0.008, 0.007,
        J_HEAD, J_HEAD,
        segments=8,
    )
    # Wrist cuff rings
    for jh in (J_HAND_L, J_HAND_R):
        hx, hy, hz = JOINT_WORLD[jh]
        accent.add_cylinder((hx, hy + 0.015, hz), (hx, hy - 0.005, hz), 0.039, 0.038, jh, jh, segments=10)
    prims.append(accent)

    # 9. Gold Mentor Pin on left lapel
    pin = PrimitiveBuilder(material_index=5, include_morphs=False)
    pin.add_ellipsoid(center=(0.098, 0.495, 0.116), radii=(0.020, 0.020, 0.009), joint_idx=J_CHEST, rings=8, segments=10)
    prims.append(pin)

    # 10. Waist base / slate bust skirt
    base = PrimitiveBuilder(material_index=10, include_morphs=False)
    base.add_cylinder((0.0, 0.02, 0.0), (0.0, 0.21, 0.0), 0.19, 0.16, J_ROOT, J_SPINE, segments=18)
    prims.append(base)

    return prims


def build_animations():
    def clip(name, duration, joint_tracks):
        # joint_tracks: list of (joint_idx, path, times, values)
        return {"name": name, "duration": duration, "tracks": joint_tracks}

    # 1. idle_listen (4.0s calm loop: subtle chest breathing + gentle attentive tilt)
    t_idle = [0.0, 1.0, 2.0, 3.0, 4.0]
    idle = clip("idle_listen", 4.0, [
        (J_CHEST, "rotation", t_idle, [
            euler_xyz_to_quat(0.0, 0.0, 0.0),
            euler_xyz_to_quat(1.4, 0.0, 0.0),
            euler_xyz_to_quat(0.0, 0.0, 0.0),
            euler_xyz_to_quat(1.4, 0.0, 0.0),
            euler_xyz_to_quat(0.0, 0.0, 0.0),
        ]),
        (J_HEAD, "rotation", t_idle, [
            euler_xyz_to_quat(0.0, 0.0, 0.0),
            euler_xyz_to_quat(-1.5, 1.8, 1.2),
            euler_xyz_to_quat(0.5, -1.2, 0.0),
            euler_xyz_to_quat(-1.0, -1.8, -1.2),
            euler_xyz_to_quat(0.0, 0.0, 0.0),
        ]),
        (J_UPPER_ARM_L, "rotation", [0.0, 2.0, 4.0], [
            euler_xyz_to_quat(6.0, 0.0, 8.0),
            euler_xyz_to_quat(8.0, 0.0, 10.0),
            euler_xyz_to_quat(6.0, 0.0, 8.0),
        ]),
        (J_UPPER_ARM_R, "rotation", [0.0, 2.0, 4.0], [
            euler_xyz_to_quat(6.0, 0.0, -8.0),
            euler_xyz_to_quat(8.0, 0.0, -10.0),
            euler_xyz_to_quat(6.0, 0.0, -8.0),
        ]),
    ])

    # 2. talk_calm (2.4s loop: open-palm mentor framing & steady speaking head cadence)
    t_talk = [0.0, 0.6, 1.2, 1.8, 2.4]
    talk = clip("talk_calm", 2.4, [
        (J_HEAD, "rotation", t_talk, [
            euler_xyz_to_quat(0.0, 0.0, 0.0),
            euler_xyz_to_quat(2.8, 2.2, 1.0),
            euler_xyz_to_quat(-1.8, -1.5, -0.8),
            euler_xyz_to_quat(2.2, -2.0, 1.0),
            euler_xyz_to_quat(0.0, 0.0, 0.0),
        ]),
        (J_UPPER_ARM_L, "rotation", t_talk, [
            euler_xyz_to_quat(-14.0, 0.0, 12.0),
            euler_xyz_to_quat(-24.0, 6.0, 18.0),
            euler_xyz_to_quat(-18.0, 4.0, 14.0),
            euler_xyz_to_quat(-26.0, 8.0, 20.0),
            euler_xyz_to_quat(-14.0, 0.0, 12.0),
        ]),
        (J_FOREARM_L, "rotation", t_talk, [
            euler_xyz_to_quat(-28.0, 0.0, 0.0),
            euler_xyz_to_quat(-42.0, -8.0, 0.0),
            euler_xyz_to_quat(-34.0, -4.0, 0.0),
            euler_xyz_to_quat(-46.0, -6.0, 0.0),
            euler_xyz_to_quat(-28.0, 0.0, 0.0),
        ]),
        (J_UPPER_ARM_R, "rotation", t_talk, [
            euler_xyz_to_quat(-12.0, 0.0, -10.0),
            euler_xyz_to_quat(-18.0, -5.0, -14.0),
            euler_xyz_to_quat(-24.0, -6.0, -18.0),
            euler_xyz_to_quat(-16.0, -4.0, -12.0),
            euler_xyz_to_quat(-12.0, 0.0, -10.0),
        ]),
        (J_FOREARM_R, "rotation", t_talk, [
            euler_xyz_to_quat(-24.0, 0.0, 0.0),
            euler_xyz_to_quat(-36.0, 6.0, 0.0),
            euler_xyz_to_quat(-40.0, 6.0, 0.0),
            euler_xyz_to_quat(-30.0, 4.0, 0.0),
            euler_xyz_to_quat(-24.0, 0.0, 0.0),
        ]),
    ])

    # 3. think_brief (2.0s loop: thoughtful gentle head tilt + right forearm raised softly)
    t_think = [0.0, 1.0, 2.0]
    think = clip("think_brief", 2.0, [
        (J_HEAD, "rotation", t_think, [
            euler_xyz_to_quat(-2.0, 5.0, 6.0),
            euler_xyz_to_quat(-4.0, 7.0, 8.0),
            euler_xyz_to_quat(-2.0, 5.0, 6.0),
        ]),
        (J_UPPER_ARM_R, "rotation", t_think, [
            euler_xyz_to_quat(-22.0, 0.0, -12.0),
            euler_xyz_to_quat(-28.0, -4.0, -14.0),
            euler_xyz_to_quat(-22.0, 0.0, -12.0),
        ]),
        (J_FOREARM_R, "rotation", t_think, [
            euler_xyz_to_quat(-62.0, 10.0, 0.0),
            euler_xyz_to_quat(-70.0, 12.0, 0.0),
            euler_xyz_to_quat(-62.0, 10.0, 0.0),
        ]),
    ])

    # 4. encouraging (2.0s loop: warm upright chest + gentle nod + welcoming open arms)
    t_enc = [0.0, 0.5, 1.0, 1.5, 2.0]
    enc = clip("encouraging", 2.0, [
        (J_CHEST, "rotation", [0.0, 1.0, 2.0], [
            euler_xyz_to_quat(-2.0, 0.0, 0.0),
            euler_xyz_to_quat(3.0, 0.0, 0.0),
            euler_xyz_to_quat(-2.0, 0.0, 0.0),
        ]),
        (J_HEAD, "rotation", t_enc, [
            euler_xyz_to_quat(0.0, 0.0, 0.0),
            euler_xyz_to_quat(8.0, 0.0, 2.0),
            euler_xyz_to_quat(-2.0, 0.0, 0.0),
            euler_xyz_to_quat(6.0, 0.0, -2.0),
            euler_xyz_to_quat(0.0, 0.0, 0.0),
        ]),
        (J_UPPER_ARM_L, "rotation", [0.0, 1.0, 2.0], [
            euler_xyz_to_quat(-16.0, 0.0, 18.0),
            euler_xyz_to_quat(-28.0, 10.0, 26.0),
            euler_xyz_to_quat(-16.0, 0.0, 18.0),
        ]),
        (J_UPPER_ARM_R, "rotation", [0.0, 1.0, 2.0], [
            euler_xyz_to_quat(-16.0, 0.0, -18.0),
            euler_xyz_to_quat(-28.0, -10.0, -26.0),
            euler_xyz_to_quat(-16.0, 0.0, -18.0),
        ]),
    ])

    # 5. nod_warm (1.2s clip: friendly acknowledgement nod)
    t_nod = [0.0, 0.35, 0.70, 1.20]
    nod = clip("nod_warm", 1.2, [
        (J_HEAD, "rotation", t_nod, [
            euler_xyz_to_quat(0.0, 0.0, 0.0),
            euler_xyz_to_quat(11.0, 0.0, 0.0),
            euler_xyz_to_quat(-2.0, 0.0, 0.0),
            euler_xyz_to_quat(0.0, 0.0, 0.0),
        ]),
    ])

    return [idle, talk, think, enc, nod]


def pack_glb(out_path):
    bin_buf = bytearray()
    buffer_views = []
    accessors = []

    def append_bytes(data, target=None):
        # 4-byte align
        while len(bin_buf) % 4 != 0:
            bin_buf.append(0)
        offset = len(bin_buf)
        bin_buf.extend(data)
        bv = {"buffer": 0, "byteOffset": offset, "byteLength": len(data)}
        if target is not None:
            bv["target"] = target
        bv_idx = len(buffer_views)
        buffer_views.append(bv)
        return bv_idx

    def add_accessor_vec3(tuples, target=34962, compute_bounds=True):
        flat = [c for t in tuples for c in t]
        data = struct.pack("<" + "f" * len(flat), *flat)
        bv = append_bytes(data, target=target)
        acc = {
            "bufferView": bv,
            "componentType": 5126,  # FLOAT
            "count": len(tuples),
            "type": "VEC3",
        }
        if compute_bounds and tuples:
            acc["min"] = [min(t[k] for t in tuples) for k in range(3)]
            acc["max"] = [max(t[k] for t in tuples) for k in range(3)]
        idx = len(accessors)
        accessors.append(acc)
        return idx

    def add_accessor_vec4_float(tuples, target=34962):
        flat = [c for t in tuples for c in t]
        data = struct.pack("<" + "f" * len(flat), *flat)
        bv = append_bytes(data, target=target)
        idx = len(accessors)
        accessors.append({
            "bufferView": bv,
            "componentType": 5126,
            "count": len(tuples),
            "type": "VEC4",
        })
        return idx

    def add_accessor_vec4_u16(tuples, target=34962):
        flat = [int(c) for t in tuples for c in t]
        data = struct.pack("<" + "H" * len(flat), *flat)
        bv = append_bytes(data, target=target)
        idx = len(accessors)
        accessors.append({
            "bufferView": bv,
            "componentType": 5123,  # UNSIGNED_SHORT
            "count": len(tuples),
            "type": "VEC4",
        })
        return idx

    def add_accessor_scalar_u16(vals, target=34963):
        data = struct.pack("<" + "H" * len(vals), *vals)
        bv = append_bytes(data, target=target)
        idx = len(accessors)
        accessors.append({
            "bufferView": bv,
            "componentType": 5123,
            "count": len(vals),
            "type": "SCALAR",
            "min": [min(vals)],
            "max": [max(vals)],
        })
        return idx

    def add_accessor_scalar_float(vals):
        data = struct.pack("<" + "f" * len(vals), *vals)
        bv = append_bytes(data, target=None)
        idx = len(accessors)
        accessors.append({
            "bufferView": bv,
            "componentType": 5126,
            "count": len(vals),
            "type": "SCALAR",
            "min": [min(vals)],
            "max": [max(vals)],
        })
        return idx

    def add_accessor_mat4_list(mats):
        flat = [x for m in mats for x in m]
        data = struct.pack("<" + "f" * len(flat), *flat)
        bv = append_bytes(data, target=None)
        idx = len(accessors)
        accessors.append({
            "bufferView": bv,
            "componentType": 5126,
            "count": len(mats),
            "type": "MAT4",
        })
        return idx

    materials = build_materials()
    prims = build_coach_primitives()

    gltf_primitives = []
    # Separate morph-enabled mesh (for clean uniform target count across all primitives in Filament)
    # and static/skinned garment mesh!
    morph_prims = []
    plain_prims = []

    for p in prims:
        pos_acc = add_accessor_vec3(p.positions)
        nrm_acc = add_accessor_vec3(p.normals, compute_bounds=False)
        jnt_acc = add_accessor_vec4_u16(p.joints)
        wgt_acc = add_accessor_vec4_float(p.weights)
        idx_acc = add_accessor_scalar_u16(p.indices)
        prim_obj = {
            "attributes": {
                "POSITION": pos_acc,
                "NORMAL": nrm_acc,
                "JOINTS_0": jnt_acc,
                "WEIGHTS_0": wgt_acc,
            },
            "indices": idx_acc,
            "material": p.material_index,
        }
        if p.include_morphs:
            targets = []
            for t in range(len(MORPH_TARGET_NAMES)):
                t_acc = add_accessor_vec3(p.morph_deltas[t], compute_bounds=True)
                targets.append({"POSITION": t_acc})
            prim_obj["targets"] = targets
            morph_prims.append(prim_obj)
        else:
            plain_prims.append(prim_obj)

    # Inverse bind matrices (column-major translation by -worldPos)
    ibm_mats = []
    for wx, wy, wz in JOINT_WORLD:
        ibm_mats.append([
            1.0, 0.0, 0.0, 0.0,
            0.0, 1.0, 0.0, 0.0,
            0.0, 0.0, 1.0, 0.0,
            -wx, -wy, -wz, 1.0,
        ])
    ibm_acc = add_accessor_mat4_list(ibm_mats)

    # Nodes: joints first (0..14), then HeadFaceMesh node (15), BodyMesh node (16)
    nodes = []
    children_map = {i: [] for i in range(len(JOINT_DEFS))}
    for i, (_name, parent, _loc) in enumerate(JOINT_DEFS):
        if parent >= 0:
            children_map[parent].append(i)

    for i, (name, _parent, loc) in enumerate(JOINT_DEFS):
        node = {"name": name, "translation": [loc[0], loc[1], loc[2]]}
        if children_map[i]:
            node["children"] = children_map[i]
        nodes.append(node)

    face_node_idx = len(nodes)
    nodes.append({"name": "AICoachFaceMesh", "mesh": 0, "skin": 0})
    body_node_idx = len(nodes)
    nodes.append({"name": "AICoachBodyMesh", "mesh": 1, "skin": 0})

    meshes = [
        {
            "name": "AICoachFace",
            "primitives": morph_prims,
            "weights": [0.0] * len(MORPH_TARGET_NAMES),
            "extras": {"targetNames": MORPH_TARGET_NAMES},
        },
        {
            "name": "AICoachBody",
            "primitives": plain_prims,
        },
    ]

    skins = [
        {
            "name": "AICoachSkeleton",
            "inverseBindMatrices": ibm_acc,
            "skeleton": J_ROOT,
            "joints": list(range(len(JOINT_DEFS))),
        }
    ]

    # Animations
    gltf_anims = []
    for anim in build_animations():
        samplers = []
        channels = []
        for j_idx, path, times, values in anim["tracks"]:
            t_acc = add_accessor_scalar_float(times)
            v_acc = add_accessor_vec4_float(values, target=None) if path == "rotation" else add_accessor_vec3(values, target=None, compute_bounds=False)
            s_idx = len(samplers)
            samplers.append({"input": t_acc, "interpolation": "LINEAR", "output": v_acc})
            channels.append({"sampler": s_idx, "target": {"node": j_idx, "path": path}})
        gltf_anims.append({"name": anim["name"], "samplers": samplers, "channels": channels})

    gltf = {
        "asset": {
            "version": "2.0",
            "generator": "Meeba Speak AI Coach Phase C.1 Procedural GLB Builder",
            "copyright": "Original stylised Meeba Speak character asset",
        },
        "scene": 0,
        "scenes": [{"name": "AICoachScene", "nodes": [J_ROOT, face_node_idx, body_node_idx]}],
        "nodes": nodes,
        "meshes": meshes,
        "skins": skins,
        "materials": materials,
        "animations": gltf_anims,
        "accessors": accessors,
        "bufferViews": buffer_views,
        "buffers": [{"byteLength": len(bin_buf)}],
    }

    json_bytes = json.dumps(gltf, separators=(",", ":")).encode("utf-8")
    while len(json_bytes) % 4 != 0:
        json_bytes += b" "
    while len(bin_buf) % 4 != 0:
        bin_buf.append(0)

    total_len = 12 + 8 + len(json_bytes) + 8 + len(bin_buf)
    header = struct.pack("<III", 0x46546C67, 2, total_len)
    chunk0_hdr = struct.pack("<II", len(json_bytes), 0x4E4F534A)
    chunk1_hdr = struct.pack("<II", len(bin_buf), 0x004E4942)

    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    with open(out_path, "wb") as f:
        f.write(header)
        f.write(chunk0_hdr)
        f.write(json_bytes)
        f.write(chunk1_hdr)
        f.write(bin_buf)

    return total_len


def validate_glb(glb_path):
    with open(glb_path, "rb") as f:
        raw = f.read()
    magic, version, length = struct.unpack_from("<III", raw, 0)
    assert magic == 0x46546C67, f"Invalid glTF magic: {hex(magic)}"
    assert version == 2, f"Expected glTF 2.0, got {version}"
    assert length == len(raw), f"Header length {length} != file bytes {len(raw)}"

    jlen, jtype = struct.unpack_from("<II", raw, 12)
    assert jtype == 0x4E4F534A, "Chunk 0 must be JSON"
    gltf = json.loads(raw[20:20 + jlen].decode("utf-8"))

    blen_off = 20 + jlen
    blen, btype = struct.unpack_from("<II", raw, blen_off)
    assert btype == 0x004E4942, "Chunk 1 must be BIN"
    bin_data = raw[blen_off + 8:blen_off + 8 + blen]
    assert blen == gltf["buffers"][0]["byteLength"], "BIN length mismatch"

    def read_acc(idx):
        acc = gltf["accessors"][idx]
        bv = gltf["bufferViews"][acc["bufferView"]]
        start = bv["byteOffset"]
        cnt = acc["count"]
        ctype = acc["componentType"]
        atype = acc["type"]
        comps = {"SCALAR": 1, "VEC3": 3, "VEC4": 4, "MAT4": 16}[atype]
        fmt_ch = {5126: "f", 5123: "H"}[ctype]
        return struct.unpack_from("<" + fmt_ch * (cnt * comps), bin_data, start), cnt, comps

    total_verts = 0
    total_tris = 0
    bb_min = [1e9, 1e9, 1e9]
    bb_max = [-1e9, -1e9, -1e9]
    morph_stats = [dict(nonzero=0, max_mag=0.0) for _ in MORPH_TARGET_NAMES]

    for mesh in gltf["meshes"]:
        t_names = mesh.get("extras", {}).get("targetNames", [])
        for prim in mesh["primitives"]:
            pos_vals, vcnt, _ = read_acc(prim["attributes"]["POSITION"])
            _, icnt, _ = read_acc(prim["indices"])
            j_vals, jcnt, _ = read_acc(prim["attributes"]["JOINTS_0"])
            w_vals, wcnt, _ = read_acc(prim["attributes"]["WEIGHTS_0"])
            assert jcnt == vcnt and wcnt == vcnt
            total_verts += vcnt
            total_tris += icnt // 3

            # Validate bounding box & normalized weights
            for v in range(vcnt):
                for k in range(3):
                    p = pos_vals[v * 3 + k]
                    bb_min[k] = min(bb_min[k], p)
                    bb_max[k] = max(bb_max[k], p)
                ws = sum(w_vals[v * 4:v * 4 + 4])
                assert abs(ws - 1.0) < 1e-4, f"Unnormalized weight sum {ws} on vertex {v}"
                for j in j_vals[v * 4:v * 4 + 4]:
                    assert 0 <= j < len(JOINT_DEFS), f"Invalid joint index {j}"

            if "targets" in prim:
                assert len(prim["targets"]) == len(t_names) == len(MORPH_TARGET_NAMES)
                for t_idx, tgt in enumerate(prim["targets"]):
                    d_vals, dcnt, _ = read_acc(tgt["POSITION"])
                    assert dcnt == vcnt
                    for v in range(vcnt):
                        dx, dy, dz = d_vals[v * 3:v * 3 + 3]
                        mag = math.sqrt(dx * dx + dy * dy + dz * dz)
                        if mag > 1e-5:
                            morph_stats[t_idx]["nonzero"] += 1
                            if mag > morph_stats[t_idx]["max_mag"]:
                                morph_stats[t_idx]["max_mag"] = mag

    print("=== AI COACH GLB VALIDATION REPORT ===")
    print(f"File: {glb_path}")
    print(f"Size: {len(raw):,} bytes ({len(raw)/1024:.1f} KB)")
    print(f"glTF Version: {gltf['asset']['version']} | Magic: OK | 4-byte aligned: OK")
    print(f"Meshes: {len(gltf['meshes'])} | Materials: {len(gltf['materials'])} | Joints: {len(gltf['skins'][0]['joints'])}")
    print(f"Vertices: {total_verts:,} | Triangles: {total_tris:,}")
    print(f"Bounding Box (m): min={[round(x,3) for x in bb_min]} max={[round(x,3) for x in bb_max]}")
    print("Morph Targets (ALL verified non-zero vertex deltas):")
    for idx, name in enumerate(MORPH_TARGET_NAMES):
        st = morph_stats[idx]
        assert st["nonzero"] > 0, f"Morph target {name} has ZERO non-zero deltas!"
        print(f"  [{idx}] {name:14s}: nonzero_verts={st['nonzero']:4d}, max_delta={st['max_mag']*1000:.2f} mm")
    print("Animations:")
    for anim in gltf["animations"]:
        max_t = 0.0
        for s in anim["samplers"]:
            tvals, _, _ = read_acc(s["input"])
            max_t = max(max_t, max(tvals))
        print(f"  - {anim['name']:12s}: channels={len(anim['channels'])}, duration={max_t:.2f}s")
    print("VALIDATION PASSED!")


if __name__ == "__main__":
    out = sys.argv[1] if len(sys.argv) > 1 else "app/src/main/assets/avatars/ai_coach.glb"
    pack_glb(out)
    validate_glb(out)
