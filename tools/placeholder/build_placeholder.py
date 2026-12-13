#!/usr/bin/env python3
"""Builds the original placeholder art for the ace_of_spades gun slot.

The design is an original heavy revolver: octagonal barrel with a full underlug, fluted six-shot
cylinder, black finish with gold accents and a playing-card spade inlay on the grip. Everything is
generated from code here so it can be rebuilt or tweaked without any DCC tool.

Outputs (under --out, default src/main/resources):
  assets/aceofspades/models/gun/ace_of_spades/*.obj|.mtl|.json   part meshes + Forge OBJ model JSON
  assets/aceofspades/models/item/ace_of_spades{,_icon}.json        item model + inventory icon model
  assets/aceofspades/guns/ace_of_spades.json                       presentation (parts, pivots, views)
  assets/aceofspades/animations/ace_of_spades.json                 fire / reload / equip clips
  assets/aceofspades/textures/gun/ace_of_spades{,_n,_s}.png        albedo + LabPBR normal/specular
  assets/aceofspades/textures/item/ace_of_spades.png               inventory icon (rendered from mesh)
  assets/aceofspades/textures/effect/muzzle_flash.png              muzzle flash sheet
  assets/aceofspades/textures/particle/*.png + particles/*.json    effect particles
  assets/aceofspades/sounds/**.ogg + sounds.json                   synthesized sounds (--sounds)

To replace any of it, ship the same paths in a resource pack (see docs/ASSET_FORMAT.md).

Requires numpy and pillow. --sounds also needs the soundfile package (libsndfile with Vorbis),
because mono Vorbis output is required for positional sounds.
"""

from __future__ import annotations

import argparse
import json
import math
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

GUN = "ace_of_spades"
NS = "aceofspades"
CB = 0.01  # authoring unit: 1/100 block

# ----------------------------------------------------------------------------------------------
# Texture atlas layout (256x256). Regions are (x0, y0, x1, y1) in pixels.
# ----------------------------------------------------------------------------------------------
ATLAS = 256
REGIONS = {
    "steel": (0, 0, 128, 128),
    "grip": (0, 128, 128, 256),
    "dark": (128, 0, 160, 32),
    "gold": (160, 0, 224, 32),
    "sight": (224, 0, 240, 16),
    "brass": (240, 0, 256, 16),
    "engrave": (128, 32, 256, 112),
    "pinstripe": (128, 112, 256, 128),
    "cylface": (128, 128, 192, 192),
    "cylrear": (192, 128, 256, 192),
    "gripside": (128, 192, 256, 256),
}

# LabPBR specular per material: (smoothness, f0/metal id, porosity, emissive)
SPECULAR = {
    "steel": (160, 230, 0, 255),
    "dark": (80, 230, 0, 255),
    "gold": (205, 231, 0, 255),
    "brass": (180, 255, 0, 255),
    "grip": (60, 10, 30, 255),
    "sight": (128, 10, 0, 254),
}


# ----------------------------------------------------------------------------------------------
# Mesh building
# ----------------------------------------------------------------------------------------------
class Part:
    def __init__(self, name: str):
        self.name = name
        self.faces: list[dict] = []

    def poly(self, pts, region, group=None, normals=None, uv=None):
        """Adds a planar polygon (any vertex count, given counter-clockwise from outside)."""
        pts = [np.asarray(p, dtype=float) for p in pts]
        n = face_normal(pts)
        if n is None:
            return
        tris = triangulate(pts, n) if len(pts) > 4 else [list(range(len(pts)))]
        for idx in tris:
            self.faces.append(
                {
                    "pts": [pts[i] for i in idx],
                    "nrm": [normals[i] for i in idx] if normals is not None else [n] * len(idx),
                    "flat": n,
                    "region": region,
                    "group": group or region,
                    "uv": [uv[i] for i in idx] if uv is not None else None,
                }
            )

    def box(self, lo, hi, region, side_region=None, side_group=None):
        x0, y0, z0 = lo
        x1, y1, z1 = hi
        c = [
            (x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0),
            (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1),
        ]
        sr = side_region or region
        sg = side_group or (self.name + ":" + sr)
        self.poly([c[1], c[0], c[3], c[2]], region)  # -Z
        self.poly([c[4], c[5], c[6], c[7]], region)  # +Z
        self.poly([c[0], c[4], c[7], c[3]], sr, sg + "-")  # -X
        self.poly([c[5], c[1], c[2], c[6]], sr, sg + "+")  # +X
        self.poly([c[3], c[7], c[6], c[2]], region)  # +Y
        self.poly([c[0], c[1], c[5], c[4]], region)  # -Y

    def extrude_x(self, profile_zy, x0, x1, region, side_region=None, side_group=None):
        """Extrudes a (z, y) outline between x0 and x1. Outline may be concave."""
        pts = [(z, y) for z, y in profile_zy]
        # Make the outline counter-clockwise when viewed from +X (z right->left is -z...).
        area = sum(pts[i][0] * pts[(i + 1) % len(pts)][1] - pts[(i + 1) % len(pts)][0] * pts[i][1] for i in range(len(pts)))
        # Viewed from +X, screen-right is -Z, so CCW in (-z, y) means area < 0 in (z, y).
        if area > 0:
            pts = pts[::-1]
        sr = side_region or region
        sg = side_group or (self.name + ":" + sr)
        self.poly([(x1, y, z) for z, y in pts], sr, sg + "+")
        self.poly([(x0, y, z) for z, y in pts[::-1]], sr, sg + "-")
        for i in range(len(pts)):
            za, ya = pts[i]
            zb, yb = pts[(i + 1) % len(pts)]
            self.poly([(x0, ya, za), (x0, yb, zb), (x1, yb, zb), (x1, ya, za)], region)

    def tube_z(self, radii, z0, z1, cx, cy, region, cap0=None, cap1=None, smooth=True, cap_uv=None, phase=0.0):
        """Prism along Z with per-vertex radii (list over the ring). Caps optional."""
        n = len(radii)
        ring = []
        for i in range(n):
            a = phase + 2 * math.pi * i / n
            ring.append((cx + radii[i] * math.cos(a), cy + radii[i] * math.sin(a)))
        normals = []
        for i in range(n):
            px, py = ring[i - 1]
            nx, ny = ring[(i + 1) % n]
            tx, ty = nx - px, ny - py
            v = np.array([ty, -tx, 0.0])
            normals.append(v / (np.linalg.norm(v) + 1e-12))
        for i in range(n):
            j = (i + 1) % n
            a, b = ring[i], ring[j]
            quad = [(a[0], a[1], z0), (b[0], b[1], z0), (b[0], b[1], z1), (a[0], a[1], z1)]
            nrm = [normals[i], normals[j], normals[j], normals[i]] if smooth else None
            self.poly(quad, region, normals=nrm)
        rmax = max(radii)

        def cap(z, reg, facing):
            pts = [(x, y, z) for x, y in ring]
            if facing < 0:
                pts = pts[::-1]
            center = (cx, cy, z)
            for i in range(n):
                tri = [center, pts[i], pts[(i + 1) % n]]
                uv = None
                if cap_uv:
                    uv = [((p[0] - cx) / rmax * (1 if facing < 0 else -1), (p[1] - cy) / rmax) for p in tri]
                self.poly(tri, reg, group=self.name + ":cap:" + reg, uv=uv)

        if cap0:
            cap(z0, cap0, -1)
        if cap1:
            cap(z1, cap1, +1)

    def loft_y(self, sections, region, cap_bottom=None, cap_top=None):
        """Lofts octagonal cross-sections (y, cz, half_depth_z, half_width_x) from top to bottom."""
        rings = []
        k = 1.0 / math.cos(math.pi / 8)
        for y, cz, hd, hw in sections:
            ring = []
            for i in range(8):
                a = math.pi / 8 + i * math.pi / 4
                ring.append(np.array([hw * k * math.cos(a), y, cz + hd * k * math.sin(a)]))
            rings.append(ring)
        for s in range(len(rings) - 1):
            top, bot = rings[s], rings[s + 1]
            for i in range(8):
                j = (i + 1) % 8
                self.poly([top[i], top[j], bot[j], bot[i]], region)
        if cap_bottom:
            self.poly(rings[-1], cap_bottom)
        if cap_top:
            self.poly(rings[0][::-1], cap_top)
        return rings

    def sweep_yz(self, centerline, thick, x0, x1, region):
        """Sweeps a rectangular section along a (z, y) polyline (open)."""
        pts = [np.array(p, dtype=float) for p in centerline]
        offs = []
        for i in range(len(pts)):
            a = pts[max(0, i - 1)]
            b = pts[min(len(pts) - 1, i + 1)]
            t = b - a
            t /= np.linalg.norm(t)
            offs.append(np.array([-t[1], t[0]]) * thick / 2)
        outer = [p + o for p, o in zip(pts, offs)]
        inner = [p - o for p, o in zip(pts, offs)]
        for i in range(len(pts) - 1):
            o0, o1, i0, i1 = outer[i], outer[i + 1], inner[i], inner[i + 1]
            self.extrude_x([tuple(o0), tuple(o1), tuple(i1), tuple(i0)], x0, x1, region)


def face_normal(pts):
    n = np.zeros(3)
    for i in range(len(pts)):
        a, b = pts[i], pts[(i + 1) % len(pts)]
        n += np.cross(a, b)
    length = np.linalg.norm(n)
    return None if length < 1e-12 else n / length


def triangulate(pts, n):
    """Ear clipping for a simple planar polygon whose winding matches normal n."""
    axis = int(np.argmax(np.abs(n)))
    u, v = [(1, 2), (2, 0), (0, 1)][axis]
    sign = 1 if n[axis] > 0 else -1
    p2 = [(p[u], p[v]) for p in pts]
    idx = list(range(len(pts)))
    tris = []

    def cross(o, a, b):
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])

    def inside(p, a, b, c):
        return cross(a, b, p) * sign >= 0 and cross(b, c, p) * sign >= 0 and cross(c, a, p) * sign >= 0

    guard = 0
    while len(idx) > 3 and guard < 10000:
        guard += 1
        clipped = False
        for k in range(len(idx)):
            i0, i1, i2 = idx[k - 1], idx[k], idx[(k + 1) % len(idx)]
            a, b, c = p2[i0], p2[i1], p2[i2]
            if cross(a, b, c) * sign <= 1e-12:
                continue
            if any(inside(p2[j], a, b, c) for j in idx if j not in (i0, i1, i2)):
                continue
            tris.append([i0, i1, i2])
            idx.pop(k)
            clipped = True
            break
        if not clipped:
            break
    if len(idx) == 3:
        tris.append(idx)
    return tris


def spade_outline(height):
    """A playing-card spade: an inverted heart curve with a flared stem, tip up, unit height."""
    pts = []
    for t in np.linspace(-math.pi, -0.434, 28):
        pts.append((16 * math.sin(t) ** 3, -(13 * math.cos(t) - 5 * math.cos(2 * t) - 2 * math.cos(3 * t) - math.cos(4 * t))))
    pts += [(-1.5, -12.5), (-5.0, -17.5), (5.0, -17.5), (1.5, -12.5)]
    for t in np.linspace(0.434, math.pi, 28)[:-1]:
        pts.append((16 * math.sin(t) ** 3, -(13 * math.cos(t) - 5 * math.cos(2 * t) - 2 * math.cos(3 * t) - math.cos(4 * t))))
    ys = [p[1] for p in pts]
    lo, hi = min(ys), max(ys)
    s = height / (hi - lo)
    mid = (hi + lo) / 2
    return [(x * s, (y - mid) * s) for x, y in pts]


def octagon(r, n=8):
    return [r] * n


# ----------------------------------------------------------------------------------------------
# The revolver (authoring units: 1/100 block; X right, Y up, -Z forward, origin at the grip)
# ----------------------------------------------------------------------------------------------
BARREL_Y = 9.6
CYL_Y = 7.2
CYL_R = 4.0
CYL_Z0, CYL_Z1 = -10.0, -1.5
HINGE = (-1.8, 3.5)


def build_parts():
    frame = Part("frame")
    # Recoil shield / rear frame.
    frame.box((-2.4, 1.5, -1.5), (2.4, 11.2, 3.4), "steel", side_region="engrave")
    # Top strap over the cylinder window and the frame below it.
    frame.box((-1.8, 11.2, -11.6), (1.8, 12.4, -1.5), "steel")
    frame.box((-2.4, 1.5, -11.6), (2.4, 3.0, -1.5), "steel")
    # Front post the barrel screws into.
    frame.box((-2.4, 1.5, -11.6), (2.4, 12.4, -10.4), "steel")
    # Barrel: octagon with a recessed bore at the crown.
    frame.tube_z(octagon(2.1), -31.0, -11.6, 0.0, BARREL_Y, "steel", smooth=False, phase=math.pi / 8)
    ring_outer = [(2.1 * math.cos(math.pi / 8 + i * math.pi / 4), BARREL_Y + 2.1 * math.sin(math.pi / 8 + i * math.pi / 4)) for i in range(8)]
    ring_inner = [(0.85 * math.cos(math.pi / 8 + i * math.pi / 4), BARREL_Y + 0.85 * math.sin(math.pi / 8 + i * math.pi / 4)) for i in range(8)]
    for i in range(8):
        j = (i + 1) % 8
        frame.poly([(*ring_outer[j], -31.0), (*ring_outer[i], -31.0), (*ring_inner[i], -31.0), (*ring_inner[j], -31.0)], "steel")
    frame.tube_z([0.85] * 8, -31.0, -30.2, 0.0, BARREL_Y, "dark", smooth=False, phase=math.pi / 8)
    bore_back = [(*p, -30.2) for p in ring_inner]
    frame.poly(bore_back[::-1], "dark")
    # Gold bands at the barrel root and near the crown.
    frame.tube_z(octagon(2.2), -12.6, -11.6, 0.0, BARREL_Y, "gold", smooth=False, phase=math.pi / 8)
    frame.tube_z(octagon(2.2), -30.4, -29.6, 0.0, BARREL_Y, "gold", smooth=False, phase=math.pi / 8)
    # Full-length underlug with a chamfered nose; gold pinstripe down each side.
    frame.extrude_x([(-11.6, 8.2), (-30.6, 8.2), (-30.6, 6.6), (-28.4, 5.0), (-11.6, 5.0)], -1.7, 1.7, "steel", side_region="pinstripe")
    # Top rib and sights.
    frame.box((-0.9, 11.3, -30.6), (0.9, 12.2, -12.0), "steel")
    frame.extrude_x([(-30.2, 12.2), (-27.4, 12.2), (-27.4, 13.6), (-29.0, 13.6)], -0.45, 0.45, "steel")
    frame.box((-1.5, 12.4, -2.6), (-0.4, 13.4, -0.6), "steel")
    frame.box((0.4, 12.4, -2.6), (1.5, 13.4, -0.6), "steel")
    # Trigger guard.
    frame.sweep_yz(
        [(-10.4, 1.6), (-8.6, 0.2), (-7.2, -1.8), (-5.2, -3.0), (-2.8, -3.1), (-0.8, -2.2), (0.4, -0.4), (0.8, 1.6)],
        0.7, -0.55, 0.55, "steel")
    # Grip: slanted octagonal loft, gold butt cap.
    frame.loft_y(
        [(2.2, 1.0, 2.4, 1.9), (-2.0, 2.4, 2.7, 2.05), (-8.0, 4.6, 2.9, 2.1), (-12.6, 6.2, 2.8, 1.95)],
        "grip", cap_top="grip")
    frame.loft_y([(-12.6, 6.2, 2.85, 2.0), (-13.6, 6.55, 2.8, 1.95)], "gold", cap_bottom="gold")
    # Spade inlays on both grip panels, tilted with the grip.
    tilt = math.atan2(6.2 - 1.0, -12.6 - 2.2)  # grip axis angle in (z, y)
    rot = -(tilt + math.pi / 2)
    center_y, center_z = -5.6, 3.6
    outline = spade_outline(4.2)
    profile = []
    for sx, sy in outline:
        z = center_z + sx * math.cos(rot) - sy * math.sin(rot)
        y = center_y + sx * math.sin(rot) + sy * math.cos(rot)
        profile.append((z, y))
    hw = 2.08
    frame.extrude_x(profile, hw, hw + 0.18, "gold")
    frame.extrude_x(profile, -hw - 0.18, -hw, "gold")

    crane = Part("crane")
    crane.box((-2.2, 3.0, -10.4), (0.6, 7.8, -10.0), "steel")
    crane.box((-2.3, 3.0, -10.4), (-1.3, 4.0, -2.0), "steel")

    cylinder = Part("cylinder")
    n = 36
    chamber_angles = [math.pi / 2 + k * math.pi / 3 for k in range(6)]
    radii = []
    for i in range(n):
        a = 2 * math.pi * i / n
        flute = max(math.cos(6 * (a - math.pi / 2 - math.pi / 6)), 0.0) ** 3
        radii.append(CYL_R - 0.6 * flute)
    cylinder.tube_z(radii, CYL_Z0, CYL_Z1, 0.0, CYL_Y, "steel", cap0="cylface", cap1="cylrear", cap_uv=True)

    hammer = Part("hammer")
    hammer.extrude_x([(1.0, 8.0), (3.0, 8.0), (3.4, 10.5), (5.2, 12.2), (4.6, 13.0), (2.6, 12.0), (1.2, 11.4)], -0.7, 0.7, "steel")

    trigger = Part("trigger")
    trigger.extrude_x([(-3.9, 2.6), (-3.1, 2.6), (-2.6, 0.5), (-2.9, -1.6), (-3.6, -1.4), (-3.4, 0.5)], -0.45, 0.45, "gold")

    sight = Part("sight_insert")
    sight.box((-0.3, 12.75, -27.9), (0.3, 13.35, -27.35), "sight")

    return [frame, crane, cylinder, hammer, trigger, sight], chamber_angles


PIVOTS = {
    "frame": (0.0, 0.0, 0.0),
    "crane": (HINGE[0], HINGE[1], (CYL_Z0 + CYL_Z1) / 2),
    "cylinder": (0.0, CYL_Y, (CYL_Z0 + CYL_Z1) / 2),
    "hammer": (0.0, 9.0, 2.0),
    "trigger": (0.0, 2.6, -3.5),
    "sight_insert": (0.0, 0.0, 0.0),
}
PARENTS = {"cylinder": "crane"}
FULLBRIGHT = {"sight_insert"}
ATTACHMENTS = {
    "muzzle": (0.0, BARREL_Y, -31.2),
    "sight": (0.0, 13.0, -1.6),
    "grip": (0.0, 0.0, 0.0),
    "eject": (0.0, CYL_Y, CYL_Z1),
}


# ----------------------------------------------------------------------------------------------
# UV mapping
# ----------------------------------------------------------------------------------------------
def assign_uvs(parts):
    margin = 1.0
    for part in parts:
        groups: dict[tuple, list] = {}
        for f in part.faces:
            axis = int(np.argmax(np.abs(f["flat"])))
            key = (f["group"], axis if f["uv"] is None else -1)
            groups.setdefault(key, []).append(f)
        for (group, axis), faces in groups.items():
            region = faces[0]["region"]
            x0, y0, x1, y1 = REGIONS[region]
            if axis == -1:
                for f in faces:
                    f["tex"] = [
                        (x0 + margin + (u * 0.5 + 0.5) * (x1 - x0 - 2 * margin),
                         y0 + margin + (0.5 - v * 0.5) * (y1 - y0 - 2 * margin))
                        for u, v in f["uv"]
                    ]
                continue
            a, b = [(2, 1), (0, 2), (0, 1)][axis]
            pts = np.array([p for f in faces for p in f["pts"]])
            lo = pts.min(axis=0)
            hi = pts.max(axis=0)
            span_a = max(hi[a] - lo[a], 1e-6)
            span_b = max(hi[b] - lo[b], 1e-6)
            flip_a = axis == 0
            for f in faces:
                tex = []
                for p in f["pts"]:
                    s = (p[a] - lo[a]) / span_a
                    t = (p[b] - lo[b]) / span_b
                    if flip_a:
                        s = 1 - s
                    if f["flat"][axis] < 0:
                        s = 1 - s
                    tex.append((x0 + margin + s * (x1 - x0 - 2 * margin), y1 - margin - t * (y1 - y0 - 2 * margin)))
                f["tex"] = tex


# ----------------------------------------------------------------------------------------------
# Writers
# ----------------------------------------------------------------------------------------------
def write_obj(part: Part, folder: Path):
    lines = [f"# {part.name} - original placeholder, generated by tools/placeholder/build_placeholder.py",
             f"mtllib {GUN}.mtl", f"o {part.name}", "usemtl gun"]
    v, vt, vn, f_lines = [], [], [], []
    for face in part.faces:
        idx = []
        for p, n, t in zip(face["pts"], face["nrm"], face["tex"]):
            v.append(f"v {p[0] * CB:.5f} {p[1] * CB:.5f} {p[2] * CB:.5f}")
            vt.append(f"vt {t[0] / ATLAS:.6f} {1 - t[1] / ATLAS:.6f}")
            vn.append(f"vn {n[0]:.4f} {n[1]:.4f} {n[2]:.4f}")
            k = len(v)
            idx.append(f"{k}/{k}/{k}")
        f_lines.append("f " + " ".join(idx))
    (folder / f"{part.name}.obj").write_text("\n".join(lines + v + vt + vn + ["s off"] + f_lines) + "\n")


def write_json(path: Path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n")


def vec(p, scale=CB):
    return [round(p[0] * scale, 5), round(p[1] * scale, 5), round(p[2] * scale, 5)]


def write_models(parts, assets: Path):
    folder = assets / "models" / "gun" / GUN
    folder.mkdir(parents=True, exist_ok=True)
    (folder / f"{GUN}.mtl").write_text("newmtl gun\nKd 1.0 1.0 1.0\nmap_Kd #gun\n")
    for part in parts:
        write_obj(part, folder)
        write_json(folder / f"{part.name}.json", {
            "loader": "forge:obj",
            "model": f"{NS}:models/gun/{GUN}/{part.name}.obj",
            "flip_v": True,
            "automatic_culling": False,
            "shade_quads": True,
            "textures": {"gun": f"{NS}:gun/{GUN}", "particle": f"{NS}:gun/{GUN}"},
        })
    write_json(assets / "models" / "item" / f"{GUN}.json", {
        "parent": "builtin/entity",
        "gui_light": "front",
        "textures": {"particle": f"{NS}:item/{GUN}"},
        "display": {
            "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
            "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
            "firstperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
            "firstperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
            "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.8, 0.8, 0.8]},
            "fixed": {"rotation": [0, 90, 0], "translation": [0, -1, 0], "scale": [1.4, 1.4, 1.4]},
            "head": {"rotation": [0, 90, 0], "translation": [0, 10, 0], "scale": [1, 1, 1]},
            "gui": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
        },
    })
    write_json(assets / "models" / "item" / f"{GUN}_icon.json", {
        "parent": "minecraft:item/generated",
        "textures": {"layer0": f"{NS}:item/{GUN}"},
    })


def write_presentation(parts, assets: Path):
    write_json(assets / "guns" / f"{GUN}.json", {
        "parts": [
            {
                "name": p.name,
                "model": f"{NS}:gun/{GUN}/{p.name}",
                "pivot": vec(PIVOTS[p.name]),
                **({"parent": PARENTS[p.name]} if p.name in PARENTS else {}),
                **({"fullbright": True} if p.name in FULLBRIGHT else {}),
            }
            for p in parts
        ],
        "attachments": {k: vec(v) for k, v in ATTACHMENTS.items()},
        "icon": f"{NS}:item/{GUN}_icon",
        "animations": f"{NS}:animations/{GUN}.json",
        "first_person": {
            "hip": {"translation": [0.19, -0.2, -0.38], "rotation": [1.5, 4.0, 0.0], "scale": 1.0},
            "ads": {"distance": 0.26, "rotation": [0.0, 0.0, 0.0], "scale": 1.0},
            "kick_back": 0.045,
            "kick_pitch": 10.0,
            "kick_seconds": 0.2,
            "equip_seconds": 0.3,
        },
        "muzzle_flash": {"texture": f"{NS}:textures/effect/muzzle_flash.png", "size": 0.16, "ticks": 2},
    })


def write_animations(assets: Path):
    smooth = lambda v: {"post": v, "lerp_mode": "catmullrom"}
    write_json(assets / "animations" / f"{GUN}.json", {
        "format_version": "1.8.0",
        "animations": {
            "fire": {
                "animation_length": 0.4,
                "bones": {
                    "hammer": {"rotation": {"0.0": [0, 0, 0], "0.08": [0, 0, 0], "0.22": [30, 0, 0], "0.34": [0, 0, 0]}},
                    "cylinder": {"rotation": {"0.08": [0, 0, 0], "0.22": [0, 0, 60]}},
                    "trigger": {"rotation": {"0.0": [-18, 0, 0], "0.08": [-18, 0, 0], "0.2": [0, 0, 0]}},
                },
            },
            "reload": {
                "animation_length": 2.3,
                "bones": {
                    "root": {
                        "rotation": {
                            "0.0": smooth([0, 0, 0]), "0.25": smooth([12, 0, 40]), "0.5": smooth([45, 0, 30]),
                            "0.85": smooth([45, 0, 30]), "1.05": smooth([-15, 0, 38]), "1.6": smooth([-15, 0, 38]),
                            "1.85": smooth([5, 0, 10]), "2.15": smooth([0, 0, 0]),
                        },
                        "position": {
                            "0.0": smooth([0, 0, 0]), "0.25": smooth([-0.5, 1.0, 0]), "1.85": smooth([-0.5, 1.0, 0]),
                            "2.15": smooth([0, 0, 0]),
                        },
                    },
                    "crane": {"rotation": {"0.25": [0, 0, 0], "0.4": [0, 0, 80], "1.6": [0, 0, 80], "1.75": [0, 0, 0]}},
                    "cylinder": {
                        "rotation": {"1.75": [0, 0, 0], "2.05": [0, 0, -360]},
                        "position": {"0.55": [0, 0, 0], "0.62": [0, 0, -0.8], "0.75": [0, 0, 0]},
                    },
                    "hammer": {"rotation": {"2.05": [0, 0, 0], "2.15": [30, 0, 0], "2.25": [0, 0, 0]}},
                },
            },
            "equip": {
                "animation_length": 0.3,
                "bones": {
                    "root": {
                        "rotation": {"0.0": smooth([-50, 0, -10]), "0.3": smooth([0, 0, 0])},
                        "position": {"0.0": smooth([0, -4, 0]), "0.3": smooth([0, 0, 0])},
                    }
                },
            },
        },
    })


# ----------------------------------------------------------------------------------------------
# Textures
# ----------------------------------------------------------------------------------------------
def rng(seed):
    return np.random.default_rng(seed)


def blur_h(a, k):
    kernel = np.ones(k) / k
    return np.apply_along_axis(lambda r: np.convolve(np.pad(r, k, mode="wrap"), kernel, mode="same")[k:-k], 1, a)


def build_textures(tex_dir: Path, item_dir: Path, parts, chamber_angles):
    albedo = np.zeros((ATLAS, ATLAS, 3))
    mat = np.full((ATLAS, ATLAS), "steel", dtype=object)
    height = np.ones((ATLAS, ATLAS))
    ao = np.ones((ATLAS, ATLAS))

    def region_slice(name):
        x0, y0, x1, y1 = REGIONS[name]
        return slice(y0, y1), slice(x0, x1)

    def fill(name, color, noise=0.0, brushed=False, seed=0):
        ys, xs = region_slice(name)
        h, w = ys.stop - ys.start, xs.stop - xs.start
        n = rng(seed).normal(0, 1, (h, w))
        if brushed:
            n = blur_h(n, 9) * 2.2
        base = np.array(color)[None, None, :] * (1 + noise * n[..., None])
        albedo[ys, xs] = base
        mat[ys, xs] = name if name in SPECULAR else mat[ys, xs]

    steel = (0.19, 0.195, 0.215)
    gold = (0.86, 0.66, 0.27)
    for k, name in enumerate(("steel", "engrave", "pinstripe", "cylface", "cylrear")):
        fill(name, steel, 0.08, brushed=True, seed=1 + 10 * k)
        mat[region_slice(name)] = "steel"
    fill("dark", (0.03, 0.03, 0.035), 0.05, seed=2)
    mat[region_slice("dark")] = "dark"
    fill("gold", gold, 0.05, seed=3)
    mat[region_slice("gold")] = "gold"
    fill("sight", (1.0, 0.56, 0.16), 0.0)
    mat[region_slice("sight")] = "sight"
    fill("brass", (0.74, 0.56, 0.26), 0.04, seed=4)
    mat[region_slice("brass")] = "brass"

    # Gold gradient across the gold swatch for some sheen.
    ys, xs = region_slice("gold")
    grad = np.linspace(0.85, 1.12, ys.stop - ys.start)[:, None, None]
    albedo[ys, xs] *= grad

    # Grip: dark polymer with diamond checkering (height drives the normal map).
    for name in ("grip", "gripside"):
        ys, xs = region_slice(name)
        h, w = ys.stop - ys.start, xs.stop - xs.start
        yy, xx = np.mgrid[0:h, 0:w]
        period = 6.0
        d1 = np.abs(((xx + yy) / period) % 1.0 - 0.5)
        d2 = np.abs(((xx - yy) / period) % 1.0 - 0.5)
        groove = np.minimum(d1, d2)
        hmap = np.clip(groove / 0.18, 0, 1)
        base = np.array((0.095, 0.09, 0.1))
        col = base[None, None, :] * (0.65 + 0.35 * hmap[..., None]) * (1 + 0.05 * rng(5).normal(0, 1, (h, w))[..., None])
        albedo[ys, xs] = col
        mat[ys, xs] = "grip"
        height[ys, xs] = 0.6 + 0.4 * hmap
        ao[ys, xs] = 0.75 + 0.25 * hmap

    # Engraved side plates: steel with a double gold pinstripe border and diamond pips at the corners.
    ys, xs = region_slice("engrave")
    h, w = ys.stop - ys.start, xs.stop - xs.start
    plate = Image.new("L", (w, h), 0)
    d = ImageDraw.Draw(plate)
    d.rectangle([4, 4, w - 5, h - 5], outline=255, width=2)
    d.rectangle([9, 9, w - 10, h - 10], outline=255, width=1)
    for cx, cy in ((9, 9), (w - 10, 9), (9, h - 10), (w - 10, h - 10)):
        d.polygon([(cx, cy - 5), (cx + 4, cy), (cx, cy + 5), (cx - 4, cy)], fill=255)
    for i in range(3):
        cx = w // 2 + (i - 1) * 18
        d.polygon([(cx, h // 2 - 6), (cx + 4, h // 2), (cx, h // 2 + 6), (cx - 4, h // 2)], outline=255)
    m = np.asarray(plate, dtype=float) / 255.0
    region = albedo[ys, xs]
    albedo[ys, xs] = region * (1 - m[..., None]) + np.array(gold)[None, None, :] * m[..., None]
    sub = mat[ys, xs]
    sub[m > 0.5] = "gold"
    height[ys, xs] = 1.0 - 0.3 * m
    ao[ys, xs] = 1.0 - 0.15 * m

    # Pinstripe: a single gold line through the middle.
    ys, xs = region_slice("pinstripe")
    mid = (ys.stop - ys.start) // 2
    albedo[ys.start + mid - 1:ys.start + mid + 1, xs] = np.array(gold)
    mat[ys.start + mid - 1:ys.start + mid + 1, xs] = "gold"

    # Cylinder faces: chambers on the front, cartridge heads with primers on the back.
    def cylinder_face(name, rear):
        ys, xs = region_slice(name)
        h, w = ys.stop - ys.start, xs.stop - xs.start
        yy, xx = np.mgrid[0:h, 0:w]
        u = (xx + 0.5) / w * 2 - 1
        v = 1 - (yy + 0.5) / h * 2
        col = albedo[ys, xs]
        sub = mat[ys, xs]
        hsub = height[ys, xs]
        for a in chamber_angles:
            # Chambers sit 2.4 units off the axis, so the top one lines up with the barrel.
            cx, cy = 0.6 * math.cos(a), 0.6 * math.sin(a)
            dist = np.sqrt((u - cx) ** 2 + (v - cy) ** 2)
            if rear:
                head = dist < 0.22
                primer = dist < 0.08
                col[head] = (0.74, 0.56, 0.26)
                sub[head] = "brass"
                col[primer] = (0.62, 0.6, 0.58)
                ring = (dist >= 0.22) & (dist < 0.25)
                col[ring] = (0.03, 0.03, 0.035)
                sub[ring] = "dark"
                hsub[head] = 0.95
            else:
                hole = dist < 0.2
                col[hole] = (0.02, 0.02, 0.025)
                sub[hole] = "dark"
                rim = (dist >= 0.2) & (dist < 0.235)
                col[rim] *= 1.6
                hsub[hole] = 0.4
        center = np.sqrt(u ** 2 + v ** 2) < 0.12
        col[center] *= 0.6

    cylinder_face("cylface", rear=False)
    cylinder_face("cylrear", rear=True)

    albedo = np.clip(albedo, 0, 1)
    rgb = (albedo * 255).astype(np.uint8)
    Image.fromarray(rgb, "RGB").convert("RGBA").save(tex_dir / f"{GUN}.png")

    # LabPBR _s: R smoothness, G F0/metal, B porosity, A emission (255 = none).
    spec = np.zeros((ATLAS, ATLAS, 4), dtype=np.uint8)
    for name, values in SPECULAR.items():
        spec[mat == name] = values
    Image.fromarray(spec, "RGBA").save(tex_dir / f"{GUN}_s.png")

    # LabPBR _n: DirectX-style normal (green points down the image), B = AO, A = height.
    gy, gx = np.gradient(height)
    strength = 2.0
    nx = -gx * strength
    ny = -gy * strength
    nz = np.ones_like(nx)
    length = np.sqrt(nx ** 2 + ny ** 2 + nz ** 2)
    normal = np.zeros((ATLAS, ATLAS, 4), dtype=np.uint8)
    normal[..., 0] = ((nx / length) * 0.5 + 0.5) * 255
    normal[..., 1] = ((ny / length) * 0.5 + 0.5) * 255
    normal[..., 2] = np.clip(ao * 255, 0, 255)
    normal[..., 3] = np.clip(height * 255, 0, 255)
    Image.fromarray(normal, "RGBA").save(tex_dir / f"{GUN}_n.png")

    render_icon(parts, albedo, item_dir / f"{GUN}.png")


def render_icon(parts, albedo, path: Path, size=64, ss=4):
    """Flat-shaded side view of the mesh with the muzzle tilted up, plus a dark outline."""
    res = size * ss
    tris = []
    tilt = math.radians(28)
    c, s = math.cos(tilt), math.sin(tilt)
    light = np.array([0.45, 0.75, -0.35])
    light /= np.linalg.norm(light)
    for part in parts:
        for f in part.faces:
            pts = []
            for p in f["pts"]:
                y = p[1] * c - p[2] * s
                z = p[1] * s + p[2] * c
                pts.append((p[0], y, z))
            n = f["flat"]
            n = np.array([n[0], n[1] * c - n[2] * s, n[1] * s + n[2] * c])
            if n[0] < -0.05:
                continue
            tex = np.mean(np.array(f["tex"]), axis=0)
            colour = albedo[int(min(ATLAS - 1, tex[1])), int(min(ATLAS - 1, tex[0]))]
            if f["region"] == "sight":
                shade = 1.0
            else:
                shade = 0.55 + 0.6 * max(0.0, float(np.dot(n, light)))
            depth = np.mean([p[0] for p in pts])
            tris.append((depth, [(-p[2], p[1]) for p in pts], np.clip(colour * shade * 1.15, 0, 1)))
    allp = np.array([p for _, ps, _ in tris for p in ps])
    lo, hi = allp.min(axis=0), allp.max(axis=0)
    pad = res * 0.06
    scale = (res - 2 * pad) / max(hi - lo)
    off = (res - (hi - lo) * scale) / 2
    img = Image.new("RGBA", (res, res), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    for _, ps, col in sorted(tris, key=lambda t: t[0]):
        poly = [((x - lo[0]) * scale + off[0], res - ((y - lo[1]) * scale + off[1])) for x, y in ps]
        draw.polygon(poly, fill=tuple(int(v * 255) for v in col) + (255,))
    small = img.resize((size, size), Image.LANCZOS)
    alpha = small.split()[3]
    solid = alpha.point(lambda a: 255 if a > 100 else 0)
    outline = solid.filter(ImageFilter.MaxFilter(3))
    out = Image.new("RGBA", (size, size), (14, 12, 16, 0))
    out.putalpha(outline)
    body = small.copy()
    body.putalpha(solid)
    out.alpha_composite(body)
    out.save(path)


def build_effects(assets: Path):
    eff = assets / "textures" / "effect"
    par = assets / "textures" / "particle"
    eff.mkdir(parents=True, exist_ok=True)
    par.mkdir(parents=True, exist_ok=True)
    r = rng(11)

    # Muzzle flash sheet: left half is the front burst, right half the side plume (muzzle at bottom).
    w = 64
    yy, xx = np.mgrid[0:w, 0:w]
    u = (xx + 0.5) / w * 2 - 1
    v = (yy + 0.5) / w * 2 - 1
    rad = np.sqrt(u ** 2 + v ** 2)
    ang = np.arctan2(v, u)
    spikes = np.zeros_like(rad)
    for k, a in enumerate(np.linspace(0, 2 * math.pi, 7, endpoint=False) + 0.3):
        da = np.angle(np.exp(1j * (ang - a)))
        length = 0.75 + 0.25 * r.random()
        spikes = np.maximum(spikes, np.exp(-(da / 0.12) ** 2) * np.clip(1 - rad / length, 0, 1))
    core = np.exp(-(rad / 0.28) ** 2)
    burst = np.clip(core * 1.2 + spikes * 0.9, 0, 1)
    side_y = 1 - (yy + 0.5) / w  # 0 at the muzzle (bottom), 1 at the far end
    width = 0.55 * (1 - side_y) ** 0.7 + 0.05
    plume = np.exp(-(u / width) ** 2) * np.clip(1 - side_y, 0, 1) ** 1.3
    plume *= 0.85 + 0.15 * r.random(plume.shape)

    def flame(intensity):
        out = np.zeros(intensity.shape + (3,))
        out[..., 0] = np.clip(intensity * 1.3, 0, 1)
        out[..., 1] = np.clip(intensity * 1.05 - 0.08, 0, 1)
        out[..., 2] = np.clip(intensity * 0.9 - 0.35, 0, 1)
        return out

    sheet = np.concatenate([flame(burst), flame(plume)], axis=1)
    img = (np.clip(sheet, 0, 1) * 255).astype(np.uint8)
    alpha = np.full(img.shape[:2], 255, dtype=np.uint8)
    Image.fromarray(np.dstack([img, alpha]), "RGBA").save(eff / "muzzle_flash.png")

    def soft_dot(size, falloff, core=0.0):
        yy, xx = np.mgrid[0:size, 0:size]
        d = np.sqrt(((xx + 0.5) / size * 2 - 1) ** 2 + ((yy + 0.5) / size * 2 - 1) ** 2)
        a = np.clip(1 - d, 0, 1) ** falloff
        a = np.maximum(a, (d < core) * 1.0)
        rgba = np.zeros((size, size, 4), dtype=np.uint8)
        rgba[..., :3] = 255
        rgba[..., 3] = (a * 255).astype(np.uint8)
        return Image.fromarray(rgba, "RGBA")

    soft_dot(8, 1.5).save(par / "spark.png")
    soft_dot(8, 1.0, core=0.35).save(par / "ember.png")

    flash = np.zeros((32, 32))
    yy, xx = np.mgrid[0:32, 0:32]
    u = (xx + 0.5) / 32 * 2 - 1
    v = (yy + 0.5) / 32 * 2 - 1
    rad = np.sqrt(u ** 2 + v ** 2)
    ang = np.arctan2(v, u)
    for a in np.linspace(0, 2 * math.pi, 6, endpoint=False):
        da = np.angle(np.exp(1j * (ang - a)))
        flash = np.maximum(flash, np.exp(-(da / 0.18) ** 2) * np.clip(1 - rad, 0, 1))
    flash = np.clip(flash * 0.8 + np.exp(-(rad / 0.35) ** 2), 0, 1)
    rgba = np.zeros((32, 32, 4), dtype=np.uint8)
    rgba[..., :3] = 255
    rgba[..., 3] = (flash * 255).astype(np.uint8)
    Image.fromarray(rgba, "RGBA").save(par / "flash.png")

    for i in range(4):
        n = rng(20 + i).normal(0, 1, (16, 16))
        n = np.array(Image.fromarray(((n - n.min()) / (n.max() - n.min()) * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(1.6)), dtype=float) / 255
        yy, xx = np.mgrid[0:16, 0:16]
        d = np.sqrt(((xx + 0.5) / 16 * 2 - 1) ** 2 + ((yy + 0.5) / 16 * 2 - 1) ** 2)
        a = np.clip(1 - d, 0, 1) ** 1.2 * (0.55 + 0.45 * n)
        rgba = np.zeros((16, 16, 4), dtype=np.uint8)
        rgba[..., :3] = (215 + 40 * n[..., None]).clip(0, 255).astype(np.uint8)
        rgba[..., 3] = (a * 255).astype(np.uint8)
        Image.fromarray(rgba, "RGBA").save(par / f"smoke_{i}.png")

    tracer = np.zeros((8, 32, 4), dtype=np.uint8)
    along = np.linspace(0, 1, 32) ** 1.5
    across = np.exp(-(np.linspace(-1, 1, 8) / 0.45) ** 2)
    tracer[..., :3] = 255
    tracer[..., 3] = (np.outer(across, along) * 255).astype(np.uint8)
    Image.fromarray(tracer, "RGBA").save(par / "tracer.png")

    pj = assets / "particles"
    write_json(pj / "spark.json", {"textures": [f"{NS}:spark"]})
    write_json(pj / "ember.json", {"textures": [f"{NS}:ember"]})
    write_json(pj / "flash.json", {"textures": [f"{NS}:flash"]})
    write_json(pj / "tracer.json", {"textures": [f"{NS}:tracer"]})
    write_json(pj / "smoke.json", {"textures": [f"{NS}:smoke_{i}" for i in range(4)]})


# ----------------------------------------------------------------------------------------------
# Sounds
# ----------------------------------------------------------------------------------------------
SR = 44100


def t_axis(seconds):
    return np.arange(int(SR * seconds)) / SR


def lowpass(x, fc):
    spec = np.fft.rfft(x)
    f = np.fft.rfftfreq(len(x), 1 / SR)
    return np.fft.irfft(spec / (1 + (f / fc) ** 2), len(x))


def highpass(x, fc):
    spec = np.fft.rfft(x)
    f = np.fft.rfftfreq(len(x), 1 / SR)
    resp = (f / fc) ** 2 / (1 + (f / fc) ** 2)
    return np.fft.irfft(spec * resp, len(x))


def env(t, attack, tau):
    return np.clip(t / max(attack, 1e-6), 0, 1) * np.exp(-np.maximum(t - attack, 0) / tau)


def ping(seconds, freq, tau, at=0.0, total=None):
    total = total or seconds
    t = t_axis(total)
    local = t - at
    out = np.where(local >= 0, np.sin(2 * math.pi * freq * local) * np.exp(-np.maximum(local, 0) / tau), 0.0)
    return out


def click(total, at, gain=1.0, tone=2500.0, seed=0):
    t = t_axis(total)
    local = t - at
    n = rng(seed).normal(0, 1, len(t))
    burst = np.where((local >= 0) & (local < 0.004), n, 0.0)
    body = np.where(local >= 0, np.sin(2 * math.pi * tone * local) * np.exp(-np.maximum(local, 0) / 0.012), 0.0)
    return gain * (highpass(burst, 1500) * 0.7 + body * 0.5)


def normalize(x, peak=0.92):
    m = np.max(np.abs(x))
    return x if m < 1e-9 else x / m * peak


def gunshot(seconds, seed, far=False):
    t = t_axis(seconds)
    r = rng(seed)
    noise = r.normal(0, 1, len(t))
    crack = highpass(noise, 2500) * env(t, 0.0008, 0.018)
    body = lowpass(noise, 1800) * env(t, 0.001, 0.07) * 2.2
    thump = np.sin(2 * math.pi * (110 * t - 70 * t * t / 0.25).clip(-1e9, None)) * env(t, 0.002, 0.11) * 1.4
    sweep = np.sin(2 * math.pi * np.cumsum(np.interp(t, [0, 0.2], [140, 42])) / SR) * env(t, 0.002, 0.12) * 1.6
    tail = lowpass(r.normal(0, 1, len(t)), 900) * env(t, 0.01, 0.38) * 0.9
    x = crack * (0.35 if far else 1.0) + body + sweep + tail + thump * 0.2
    if far:
        x = lowpass(x, 1400)
        for delay, gain in ((0.17, 0.35), (0.41, 0.2), (0.75, 0.1)):
            d = int(delay * SR)
            x[d:] += x[:-d] * gain
    x = np.tanh(normalize(x, 1.0) * 1.8)
    return normalize(x)


def build_sounds(assets: Path):
    try:
        import soundfile as sf
    except ImportError as e:
        raise SystemExit("--sounds needs the soundfile package (pip install soundfile)") from e

    out = assets / "sounds"
    gun_dir = out / GUN
    gun_dir.mkdir(parents=True, exist_ok=True)

    def save(path, data):
        sf.write(str(path), np.asarray(data, dtype=np.float32), SR, format="OGG", subtype="VORBIS")

    left = gunshot(1.3, 101)
    right = gunshot(1.3, 102)
    mono = gunshot(1.3, 101)
    stereo = np.stack([0.75 * mono + 0.25 * left, 0.75 * mono + 0.25 * right], axis=1)
    save(gun_dir / "fire.ogg", normalize(stereo))
    save(gun_dir / "fire_far.ogg", gunshot(2.0, 103, far=True))

    total = 2.4
    x = np.zeros(int(SR * total))
    x += click(total, 0.15, 0.8, 1800, 1)  # cylinder release
    x += click(total, 0.36, 1.0, 1200, 2)  # swing out
    x += lowpass(rng(3).normal(0, 1, len(x)), 600) * env(t_axis(total) - 0.28, 0.02, 0.05) * (t_axis(total) > 0.28) * 0.4
    for k in range(6):  # casings
        at = 0.6 + k * 0.045 + rng(10 + k).random() * 0.02
        x += ping(total, 3200 + 1700 * rng(20 + k).random(), 0.05, at) * 0.35
        x += ping(total, 5100 + 1500 * rng(30 + k).random(), 0.03, at) * 0.2
    x += click(total, 1.28, 0.9, 900, 4)  # rounds seated
    x += click(total, 1.33, 0.5, 2100, 5)
    x += click(total, 1.75, 1.3, 1100, 6)  # cylinder snapped home
    for k in range(7):  # spin ratchet
        x += click(total, 1.9 + k * 0.025, 0.25, 3000, 40 + k)
    x += click(total, 2.15, 0.9, 1600, 7)  # hammer cock
    save(gun_dir / "reload.ogg", normalize(x, 0.8))

    save(gun_dir / "dry.ogg", normalize(click(0.2, 0.0, 1.0, 2600, 8), 0.7))

    total = 0.45
    x = lowpass(rng(9).normal(0, 1, int(SR * total)), 2500) * env(t_axis(total), 0.08, 0.05) * 0.6
    x += click(total, 0.17, 1.0, 1400, 10) + click(total, 0.26, 0.6, 2400, 11)
    save(gun_dir / "equip.ogg", normalize(x, 0.7))

    save(out / "hit.ogg", normalize(ping(0.12, 3200, 0.022) + click(0.12, 0.0, 0.4, 3000, 12), 0.6))
    save(out / "hit_precision.ogg", normalize(ping(0.3, 2400, 0.08) + ping(0.3, 3600, 0.06) * 0.6 + click(0.3, 0.0, 0.3, 3000, 13), 0.65))
    save(out / "kill.ogg", normalize(ping(0.5, 1600, 0.12) + ping(0.5, 2400, 0.14, at=0.07) + ping(0.5, 3200, 0.1, at=0.07) * 0.4, 0.7))

    total = 2.2
    t = t_axis(total)
    n = rng(14).normal(0, 1, len(t))
    boom = lowpass(n, 500) * env(t, 0.004, 0.45) * 2.5
    sub = np.sin(2 * math.pi * np.cumsum(np.interp(t, [0, 0.6], [70, 28])) / SR) * env(t, 0.004, 0.35) * 1.5
    crackle = np.zeros_like(t)
    r = rng(15)
    for _ in range(90):
        at = r.random() ** 2 * 1.4
        i = int(at * SR)
        crackle[i:i + 60] += r.normal(0, 1, len(crackle[i:i + 60])) * np.exp(-at / 0.6)
    x = np.tanh(normalize(boom + sub + highpass(crackle, 2000) * 0.6, 1.0) * 1.6)
    save(out / "explosion.ogg", normalize(x, 0.9))

    def entry(name, subtitle, stream=False):
        return {"sounds": [{"name": f"{NS}:{name}", "stream": stream}], "subtitle": subtitle}

    write_json(assets / "sounds.json", {
        f"{GUN}.fire": entry(f"{GUN}/fire", "subtitles.aceofspades.gun.fire"),
        f"{GUN}.fire_far": entry(f"{GUN}/fire_far", "subtitles.aceofspades.gun.fire"),
        f"{GUN}.reload": entry(f"{GUN}/reload", "subtitles.aceofspades.gun.reload"),
        f"{GUN}.dry": entry(f"{GUN}/dry", "subtitles.aceofspades.gun.dry"),
        f"{GUN}.equip": entry(f"{GUN}/equip", "subtitles.aceofspades.gun.equip"),
        "hit": entry("hit", "subtitles.aceofspades.hit"),
        "hit_precision": entry("hit_precision", "subtitles.aceofspades.hit"),
        "kill": entry("kill", "subtitles.aceofspades.hit"),
        "explosion": entry("explosion", "subtitles.aceofspades.explosion"),
    })


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--out", default="src/main/resources")
    ap.add_argument("--sounds", action="store_true", help="also synthesize sounds (needs soundfile)")
    args = ap.parse_args()
    assets = Path(args.out) / "assets" / NS
    tex_dir = assets / "textures" / "gun"
    item_dir = assets / "textures" / "item"
    tex_dir.mkdir(parents=True, exist_ok=True)
    item_dir.mkdir(parents=True, exist_ok=True)

    parts, chamber_angles = build_parts()
    assign_uvs(parts)
    write_models(parts, assets)
    write_presentation(parts, assets)
    write_animations(assets)
    build_textures(tex_dir, item_dir, parts, chamber_angles)
    build_effects(assets)
    if args.sounds:
        build_sounds(assets)
    tri = sum(len(p.faces) for p in parts)
    print(f"Built {len(parts)} parts, {tri} faces into {assets}")


if __name__ == "__main__":
    main()
