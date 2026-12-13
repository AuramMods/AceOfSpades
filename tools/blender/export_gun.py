"""Exports a gun from Blender into the mod's resource layout (part OBJs, model JSON, presentation).

Run it from Blender (no UI needed):

  blender MyGun.blend --background --python tools/blender/export_gun.py -- \\
      --gun ace_of_spades --out ~/packs/MyGunArt

Scene conventions (see docs/ASSET_FORMAT.md for the full spec):
  * One mesh object per moving part. The object name is the part name (frame, cylinder, hammer...).
    Names used by animations must match. Put the parts in a collection named "gun", or every
    visible mesh in the scene is exported.
  * Each object's origin is its pivot (what it rotates around in animations).
  * Blender parenting becomes part parenting (a cylinder parented to a crane swings out with it).
  * Empties named muzzle, sight, grip and eject mark attachment points. muzzle and sight are
    required: tracers and the flash start at muzzle, and aiming centres sight on screen.
  * Orientation: in Front view (numpad 1) you see the gun the way the shooter does, barrel pointing
    away from you (+Y), top up (+Z), right side on the right (+X). The grip should sit at the world
    origin, since that is where the hand holds it.
  * Scale: 1 Blender unit = 1 block (= 1 metre in Minecraft terms). A pistol is around 0.3.
  * One texture for the whole gun. Every material should use the same image; UVs are exported as
    they are.

Existing first_person, muzzle_flash, icon and animations settings in the output presentation JSON
are kept, so you can tune those by hand and re-export the mesh freely.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
from pathlib import Path

import bpy  # type: ignore

NS = "aceofspades"
ATTACHMENT_NAMES = ("muzzle", "sight", "grip", "eject")


def parse_args():
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    ap = argparse.ArgumentParser(prog="export_gun.py")
    ap.add_argument("--gun", required=True, help="gun id, e.g. ace_of_spades")
    ap.add_argument("--out", required=True, help="resource pack root (folder containing assets/)")
    ap.add_argument("--texture", help="texture id, default aceofspades:gun/<gun>")
    ap.add_argument("--scale", type=float, default=1.0, help="blocks per Blender unit")
    ap.add_argument("--collection", default="gun")
    return ap.parse_args(argv)


def to_mod(v, scale):
    """Blender (x, y, z) with +Y forward, +Z up -> mod (x, y, z) with -Z forward, +Y up."""
    return [round(v[0] * scale, 5), round(v[2] * scale, 5), round(-v[1] * scale, 5)]


def safe_name(name):
    return re.sub(r"[^a-z0-9_]", "_", name.lower())


def gun_objects(collection_name):
    coll = bpy.data.collections.get(collection_name)
    objects = coll.all_objects if coll else bpy.context.scene.objects
    meshes = [o for o in objects if o.type == "MESH" and o.visible_get()]
    empties = {safe_name(o.name): o for o in bpy.context.scene.objects if o.type == "EMPTY"}
    return meshes, empties


def export_part(obj, path: Path, scale):
    bpy.ops.object.select_all(action="DESELECT")
    obj.select_set(True)
    bpy.context.view_layer.objects.active = obj
    bpy.ops.wm.obj_export(
        filepath=str(path),
        export_selected_objects=True,
        forward_axis="NEGATIVE_Z",
        up_axis="Y",
        global_scale=scale,
        apply_modifiers=True,
        export_uv=True,
        export_normals=True,
        export_materials=False,
        export_triangulated_mesh=True,
        export_object_groups=False,
    )


def rewrite_obj(path: Path, gun):
    """Points the OBJ at the shared material so Forge maps it to the '#gun' texture slot."""
    lines = path.read_text().splitlines()
    out = [f"mtllib {gun}.mtl"]
    used = False
    for line in lines:
        if line.startswith(("mtllib", "usemtl")):
            continue
        if line.startswith("f ") and not used:
            out.append("usemtl gun")
            used = True
        out.append(line)
    path.write_text("\n".join(out) + "\n")


def main():
    args = parse_args()
    gun = args.gun
    texture = args.texture or f"{NS}:gun/{gun}"
    root = Path(os.path.expanduser(args.out))
    assets = root / "assets" / NS
    model_dir = assets / "models" / "gun" / gun
    model_dir.mkdir(parents=True, exist_ok=True)

    if bpy.context.object and bpy.context.object.mode != "OBJECT":
        bpy.ops.object.mode_set(mode="OBJECT")
    meshes, empties = gun_objects(args.collection)
    if not meshes:
        raise SystemExit("no mesh objects to export")
    missing = [n for n in ("muzzle", "sight") if n not in empties]
    if missing:
        raise SystemExit(f"add empties named {', '.join(missing)} (see docs/ASSET_FORMAT.md)")

    (model_dir / f"{gun}.mtl").write_text("newmtl gun\nKd 1.0 1.0 1.0\nmap_Kd #gun\n")
    names = {o.name: safe_name(o.name) for o in meshes}
    parts = []
    for obj in meshes:
        name = names[obj.name]
        obj_path = model_dir / f"{name}.obj"
        export_part(obj, obj_path, args.scale)
        rewrite_obj(obj_path, gun)
        (model_dir / f"{name}.json").write_text(json.dumps({
            "loader": "forge:obj",
            "model": f"{NS}:models/gun/{gun}/{name}.obj",
            "flip_v": True,
            "automatic_culling": False,
            "shade_quads": True,
            "textures": {"gun": texture, "particle": texture},
        }, indent=2) + "\n")
        part = {
            "name": name,
            "model": f"{NS}:gun/{gun}/{name}",
            "pivot": to_mod(obj.matrix_world.translation, args.scale),
        }
        if obj.parent is not None and obj.parent.name in names:
            part["parent"] = names[obj.parent.name]
        if obj.get("fullbright"):
            part["fullbright"] = True
        parts.append(part)
        print(f"exported part {name}")

    # Parents before children keeps the file readable; the renderer doesn't depend on order.
    order = {p["name"]: i for i, p in enumerate(parts)}
    depth = {}

    def level(p):
        if p["name"] not in depth:
            parent = next((q for q in parts if q["name"] == p.get("parent")), None)
            depth[p["name"]] = 0 if parent is None else level(parent) + 1
        return depth[p["name"]]

    parts.sort(key=lambda p: (level(p), order[p["name"]]))

    attachments = {n: to_mod(empties[n].matrix_world.translation, args.scale) for n in ATTACHMENT_NAMES if n in empties}
    pres_path = assets / "guns" / f"{gun}.json"
    pres = json.loads(pres_path.read_text()) if pres_path.exists() else {}
    pres["parts"] = parts
    pres["attachments"] = attachments
    pres.setdefault("icon", f"{NS}:item/{gun}_icon")
    pres.setdefault("animations", f"{NS}:animations/{gun}.json")
    pres.setdefault("first_person", {
        "hip": {"translation": [0.19, -0.2, -0.38], "rotation": [1.5, 4.0, 0.0], "scale": 1.0},
        "ads": {"distance": 0.26, "rotation": [0.0, 0.0, 0.0], "scale": 1.0},
        "kick_back": 0.045, "kick_pitch": 10.0, "kick_seconds": 0.2, "equip_seconds": 0.3,
    })
    pres.setdefault("muzzle_flash", {"texture": f"{NS}:textures/effect/muzzle_flash.png", "size": 0.16, "ticks": 2})
    pres_path.parent.mkdir(parents=True, exist_ok=True)
    pres_path.write_text(json.dumps(pres, indent=2) + "\n")
    print(f"wrote {pres_path}")
    print("next: put the texture at assets/%s/textures/%s.png (tools/labpbr_pack.py), then run "
          "tools/validate_gun.py" % (texture.split(":")[0], texture.split(":")[1]))


if __name__ == "__main__":
    main()
