#!/usr/bin/env python3
"""Checks that a gun's assets are complete and loadable, the way Minecraft will see them.

Usage:
  python3 tools/validate_gun.py ROOT [ROOT ...] GUN_ID

Each ROOT is a folder laid out like a resource pack or the mod's resources (it contains
assets/ and/or data/). Later roots override earlier ones, the same way a resource pack placed above
the mod overrides it. So to check your override pack against the mod:

  python3 tools/validate_gun.py src/main/resources ~/packs/MyGunArt ace_of_spades

No third-party packages needed. Exits non-zero if anything is broken; warnings don't fail.
"""

from __future__ import annotations

import json
import struct
import sys
from pathlib import Path

NS = "aceofspades"
SOUND_SLOTS = ("fire", "fire_far", "reload", "dry", "equip")
MONO_REQUIRED = ("fire_far", "reload", "dry", "equip")
COMMON_SOUNDS = ("hit", "hit_precision", "kill", "explosion")
KNOWN_PERKS = ("explode_on_precision_kill", "empowered_reload")


class Report:
    def __init__(self):
        self.errors: list[str] = []
        self.warnings: list[str] = []

    def error(self, msg):
        self.errors.append(msg)

    def warn(self, msg):
        self.warnings.append(msg)


class Layers:
    def __init__(self, roots):
        self.roots = [Path(r) for r in roots]

    def find(self, rel: str) -> Path | None:
        for root in reversed(self.roots):
            p = root / rel
            if p.is_file():
                return p
        return None


def split_rl(rl: str, default_ns="minecraft"):
    if ":" in rl:
        ns, path = rl.split(":", 1)
    else:
        ns, path = default_ns, rl
    return ns, path


def load_json(layers: Layers, rel: str, report: Report, what: str):
    p = layers.find(rel)
    if p is None:
        report.error(f"{what}: missing {rel}")
        return None
    try:
        return json.loads(p.read_text(encoding="utf-8"))
    except Exception as e:  # noqa: BLE001
        report.error(f"{what}: {rel} is not valid JSON ({e})")
        return None


def png_size(path: Path):
    with path.open("rb") as f:
        head = f.read(24)
    if head[:8] != b"\x89PNG\r\n\x1a\n":
        return None
    return struct.unpack(">II", head[16:24])


def ogg_channels(path: Path):
    data = path.read_bytes()[:512]
    i = data.find(b"\x01vorbis")
    if i < 0:
        return None
    return data[i + 11]


def check_texture(layers, rl, report, what, companions=False):
    ns, path = split_rl(rl)
    rel = f"assets/{ns}/textures/{path}.png"
    p = layers.find(rel)
    if p is None:
        report.error(f"{what}: texture {rl} not found ({rel})")
        return
    size = png_size(p)
    if size is None:
        report.error(f"{what}: {rel} is not a PNG")
        return
    w, h = size
    if w & (w - 1) or h & (h - 1):
        report.warn(f"{what}: {rel} is {w}x{h}; power-of-two sizes mipmap cleanly")
    if companions:
        for suffix in ("_n", "_s"):
            cp = layers.find(f"assets/{ns}/textures/{path}{suffix}.png")
            if cp is None:
                report.warn(f"{what}: no LabPBR {suffix} map next to {rel} (fine without shaders)")
            elif png_size(cp) != size:
                report.error(f"{what}: {path}{suffix}.png size {png_size(cp)} differs from albedo {size}")


def check_obj_model(layers, model_rl, report, part):
    ns, path = split_rl(model_rl)
    model = load_json(layers, f"assets/{ns}/models/{path}.json", report, f"part {part}")
    if model is None:
        return None
    if model.get("loader") != "forge:obj":
        report.error(f"part {part}: model {model_rl} must use \"loader\": \"forge:obj\"")
        return None
    if not model.get("flip_v", False):
        report.warn(f"part {part}: flip_v is false; OBJ exporters usually need flip_v true")
    obj_ns, obj_path = split_rl(model.get("model", ""))
    obj_rel = f"assets/{obj_ns}/{obj_path}"
    obj_file = layers.find(obj_rel)
    if obj_file is None:
        report.error(f"part {part}: OBJ {obj_rel} not found")
        return None
    textures = model.get("textures", {})
    positions, uvs, normals, faces = 0, 0, 0, 0
    lo = [1e9] * 3
    hi = [-1e9] * 3
    mtllib = None
    for n, line in enumerate(obj_file.read_text(encoding="utf-8", errors="replace").splitlines(), 1):
        tok = line.split()
        if not tok or tok[0].startswith("#"):
            continue
        if tok[0] == "v":
            positions += 1
            for i in range(3):
                c = float(tok[1 + i])
                lo[i] = min(lo[i], c)
                hi[i] = max(hi[i], c)
        elif tok[0] == "vt":
            uvs += 1
        elif tok[0] == "vn":
            normals += 1
        elif tok[0] == "mtllib":
            mtllib = tok[1]
        elif tok[0] == "f":
            faces += 1
            if len(tok) - 1 not in (3, 4):
                report.error(f"part {part}: {obj_rel}:{n} face has {len(tok) - 1} vertices; triangulate or quad it")
            for v in tok[1:]:
                idx = v.split("/")
                pi = int(idx[0])
                if not (1 <= abs(pi) <= positions):
                    report.error(f"part {part}: {obj_rel}:{n} bad vertex index {pi}")
                if len(idx) < 2 or not idx[1]:
                    report.error(f"part {part}: {obj_rel}:{n} face vertex has no UV")
    if faces == 0:
        report.error(f"part {part}: {obj_rel} has no faces")
    if normals == 0:
        report.warn(f"part {part}: {obj_rel} has no normals; shading will be flat per face")
    size = max(hi[i] - lo[i] for i in range(3)) if positions else 0
    if size > 1.5:
        report.warn(f"part {part}: {obj_rel} spans {size:.2f} blocks; units are blocks, not pixels or meters")
    if mtllib is None:
        report.error(f"part {part}: {obj_rel} has no mtllib")
    else:
        mtl_rel = str(Path(obj_rel).parent / mtllib)
        mtl = layers.find(mtl_rel)
        if mtl is None:
            report.error(f"part {part}: material library {mtl_rel} not found")
        else:
            for line in mtl.read_text(encoding="utf-8", errors="replace").splitlines():
                tok = line.split()
                if tok and tok[0] == "map_Kd":
                    ref = tok[-1]
                    if ref.startswith("#"):
                        slot = ref[1:]
                        if slot not in textures:
                            report.error(f"part {part}: MTL uses #{slot} but model JSON textures has no '{slot}'")
                        else:
                            check_texture(layers, textures[slot], report, f"part {part}", companions=True)
                    else:
                        report.error(f"part {part}: map_Kd must reference a texture slot like '#gun', got {ref}")
    return {"faces": faces, "size": size}


def validate(roots, gun):
    report = Report()
    layers = Layers(roots)

    data = load_json(layers, f"data/{NS}/guns/{gun}.json", report, "definition")
    index = load_json(layers, f"data/{NS}/guns/index.json", report, "gun index")
    if index is not None and gun not in index.get("guns", []):
        report.error(f"gun index: {gun} is not listed in data/{NS}/guns/index.json")
    if data is not None:
        for key in ("rpm", "magazine", "damage", "range"):
            if key in data and not (isinstance(data[key], (int, float)) and data[key] > 0):
                report.error(f"definition: {key} must be a positive number")
        if data.get("falloff_end", 48) < data.get("falloff_start", 24):
            report.error("definition: falloff_end must be >= falloff_start")
        for perk in data.get("perks", []):
            if perk.get("type") not in KNOWN_PERKS:
                report.error(f"definition: unknown perk type {perk.get('type')}")

    pres = load_json(layers, f"assets/{NS}/guns/{gun}.json", report, "presentation")
    part_names = set()
    if pres is not None:
        parts = pres.get("parts", [])
        if not parts:
            report.error("presentation: no parts")
        for part in parts:
            name = part.get("name")
            if not name or "model" not in part:
                report.error(f"presentation: part {part} needs name and model")
                continue
            part_names.add(name)
            if len(part.get("pivot", [0, 0, 0])) != 3:
                report.error(f"presentation: part {name} pivot must be [x, y, z]")
            check_obj_model(layers, part["model"], report, name)
        for part in parts:
            parent = part.get("parent")
            if parent and parent not in part_names:
                report.error(f"presentation: part {part.get('name')} has unknown parent {parent}")
        attachments = pres.get("attachments", {})
        for need in ("muzzle", "sight"):
            if need not in attachments:
                report.error(f"presentation: missing attachment '{need}'")
        icon = pres.get("icon", f"{NS}:item/{gun}_icon")
        ins, ipath = split_rl(icon)
        icon_model = load_json(layers, f"assets/{ins}/models/{ipath}.json", report, "icon model")
        if icon_model is not None:
            layer0 = icon_model.get("textures", {}).get("layer0")
            if layer0:
                check_texture(layers, layer0, report, "icon")
            else:
                report.error("icon model: no layer0 texture")
        flash = pres.get("muzzle_flash", {}).get("texture", f"{NS}:textures/effect/muzzle_flash.png")
        fns, fpath = split_rl(flash)
        if layers.find(f"assets/{fns}/{fpath}") is None:
            report.error(f"presentation: muzzle flash texture {flash} not found")
        anim_rl = pres.get("animations", f"{NS}:animations/{gun}.json")
        ans, apath = split_rl(anim_rl)
        anims = load_json(layers, f"assets/{ans}/{apath}", report, "animations")
        if anims is not None:
            clips = anims.get("animations", {})
            for want in ("fire", "reload", "equip"):
                if want not in clips:
                    report.warn(f"animations: no '{want}' clip (that action just won't animate)")
            for clip_name, clip in clips.items():
                for bone, tracks in clip.get("bones", {}).items():
                    if bone != "root" and bone not in part_names:
                        report.warn(f"animations: clip {clip_name} animates '{bone}', which is not a part")
                    for channel, track in tracks.items():
                        if isinstance(track, dict):
                            for t in track:
                                try:
                                    float(t)
                                except ValueError:
                                    report.error(f"animations: {clip_name}.{bone}.{channel} key '{t}' is not a time")
            if data is not None and "reload" in clips:
                length = clips["reload"].get("animation_length")
                reload_s = data.get("reload_seconds", 2.0)
                if length and abs(length - reload_s) > 0.15:
                    report.warn(f"animations: reload clip is {length}s but reload_seconds is {reload_s}s")

    item = load_json(layers, f"assets/{NS}/models/item/{gun}.json", report, "item model")
    if item is not None and item.get("parent") != "builtin/entity":
        report.error("item model: parent must be builtin/entity so the gun renderer draws it")

    sounds = load_json(layers, f"assets/{NS}/sounds.json", report, "sounds.json")
    if sounds is not None:
        wanted = [f"{gun}.{slot}" for slot in SOUND_SLOTS] + list(COMMON_SOUNDS)
        for event in wanted:
            if event not in sounds:
                report.error(f"sounds.json: no entry for {event}")
                continue
            for entry in sounds[event].get("sounds", []):
                name = entry["name"] if isinstance(entry, dict) else entry
                sns, spath = split_rl(name)
                rel = f"assets/{sns}/sounds/{spath}.ogg"
                p = layers.find(rel)
                if p is None:
                    report.error(f"sounds.json: {event} -> {rel} not found")
                    continue
                ch = ogg_channels(p)
                if ch is None:
                    report.error(f"sound {rel}: not Ogg Vorbis (Minecraft only plays Vorbis)")
                elif ch != 1 and (event.split(".")[-1] in MONO_REQUIRED or event in COMMON_SOUNDS):
                    report.error(f"sound {rel}: has {ch} channels; positional sounds must be mono")

    lang = load_json(layers, f"assets/{NS}/lang/en_us.json", report, "lang")
    if lang is not None and f"item.{NS}.{gun}" not in lang:
        report.warn(f"lang: no name for item.{NS}.{gun}")
    return report


def main(argv):
    if len(argv) < 3:
        print(__doc__)
        return 2
    roots, gun = argv[1:-1], argv[-1]
    report = validate(roots, gun)
    for w in report.warnings:
        print(f"warning: {w}")
    for e in report.errors:
        print(f"error: {e}")
    if report.errors:
        print(f"{gun}: {len(report.errors)} error(s), {len(report.warnings)} warning(s)")
        return 1
    print(f"{gun}: OK ({len(report.warnings)} warning(s))")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
