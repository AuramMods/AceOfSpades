#!/usr/bin/env python3
"""Packs ordinary PBR maps into the files the mod and Iris shader packs read.

Writes, next to each other:
  <name>.png     albedo (RGBA)
  <name>_n.png   LabPBR normal: R/G normal (DirectX, green = down), B = AO, A = height
  <name>_s.png   LabPBR specular: R smoothness, G F0/metal, B porosity, A emission (255 = none)

Only --albedo is required; missing maps get neutral defaults. Every input must be the same size.

Example (maps exported from Substance or Blender, OpenGL-style normal):
  python3 tools/labpbr_pack.py --albedo base.png --normal normal_gl.png --normal-convention opengl \\
      --roughness rough.png --metallic metal.png --ao ao.png --emissive glow.png \\
      --out ~/packs/MyGunArt/assets/aceofspades/textures/gun/ace_of_spades

Requires numpy and pillow.
"""

from __future__ import annotations

import argparse
from pathlib import Path

import numpy as np
from PIL import Image


def load(path, mode, size=None):
    img = Image.open(path).convert(mode)
    if size is not None and img.size != size:
        raise SystemExit(f"{path} is {img.size[0]}x{img.size[1]}, expected {size[0]}x{size[1]}")
    return np.asarray(img).astype(np.float32) / 255.0


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--albedo", required=True)
    ap.add_argument("--normal")
    ap.add_argument("--normal-convention", choices=("opengl", "directx"), default="opengl",
                    help="convention of the input normal map (Blender and most bakers: opengl)")
    ap.add_argument("--roughness")
    ap.add_argument("--smoothness", help="use instead of --roughness if you already have smoothness")
    ap.add_argument("--metallic")
    ap.add_argument("--ao")
    ap.add_argument("--height")
    ap.add_argument("--emissive", help="greyscale or colour; brightness becomes emission strength")
    ap.add_argument("--porosity", type=float, default=0.0, help="0..1 for dielectrics (rain darkening)")
    ap.add_argument("--metal-threshold", type=float, default=0.5)
    ap.add_argument("--out", required=True, help="output path without extension")
    args = ap.parse_args()

    albedo_img = Image.open(args.albedo).convert("RGBA")
    size = albedo_img.size
    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    albedo_img.save(out.with_name(out.name + ".png"))
    h, w = size[1], size[0]

    if args.normal:
        n = load(args.normal, "RGB", size) * 2.0 - 1.0
        if args.normal_convention == "opengl":
            n[..., 1] = -n[..., 1]
        length = np.linalg.norm(n, axis=2, keepdims=True)
        n = n / np.maximum(length, 1e-6)
    else:
        n = np.zeros((h, w, 3), dtype=np.float32)
        n[..., 2] = 1.0
    ao = load(args.ao, "L", size) if args.ao else np.ones((h, w), dtype=np.float32)
    height = load(args.height, "L", size) if args.height else np.ones((h, w), dtype=np.float32)
    normal = np.zeros((h, w, 4), dtype=np.uint8)
    normal[..., 0] = np.clip((n[..., 0] * 0.5 + 0.5) * 255, 0, 255)
    normal[..., 1] = np.clip((n[..., 1] * 0.5 + 0.5) * 255, 0, 255)
    normal[..., 2] = np.clip(ao * 255, 0, 255)
    normal[..., 3] = np.clip(height * 255, 0, 255)
    Image.fromarray(normal, "RGBA").save(out.with_name(out.name + "_n.png"))

    if args.smoothness:
        smooth = load(args.smoothness, "L", size)
    elif args.roughness:
        # LabPBR stores perceptual smoothness = 1 - perceptual roughness.
        smooth = 1.0 - load(args.roughness, "L", size)
    else:
        smooth = np.full((h, w), 0.3, dtype=np.float32)
    metal = load(args.metallic, "L", size) if args.metallic else np.zeros((h, w), dtype=np.float32)
    spec = np.zeros((h, w, 4), dtype=np.uint8)
    spec[..., 0] = np.clip(smooth * 255, 0, 255)
    # Metals: 255 tells LabPBR to use albedo as F0. Dielectrics: ~4% reflectance.
    spec[..., 1] = np.where(metal >= args.metal_threshold, 255, 10)
    spec[..., 2] = np.where(metal >= args.metal_threshold, 0, int(np.clip(args.porosity, 0, 1) * 64))
    if args.emissive:
        e = load(args.emissive, "L", size)
        spec[..., 3] = np.where(e > 1.0 / 255.0, np.clip(e * 254, 1, 254), 255)
    else:
        spec[..., 3] = 255
    Image.fromarray(spec, "RGBA").save(out.with_name(out.name + "_s.png"))
    print(f"wrote {out}.png, {out}_n.png, {out}_s.png ({w}x{h})")


if __name__ == "__main__":
    main()
