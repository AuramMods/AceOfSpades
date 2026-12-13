# Ace of Spades

Data-driven hitscan guns for the Auram modpack (Forge 1.20.1).

The first gun is the `ace_of_spades` hand cannon: semi-auto at 140 RPM with a 13-round magazine. It has two perks:

- A precision kill makes the target explode.
- Reloading right after a kill loads empowered rounds that deal bonus damage and mark targets.

Its model, textures and sounds are original placeholders, and every piece can be replaced with a resource pack.

## Playing

| Input | Action |
|---|---|
| Right click (use) | Fire. Semi-auto guns buffer a press made just before the gun is ready. |
| Left click (attack), hold | Aim down sights: zoom, tighter spread, slower movement, scaled mouse sensitivity |
| R | Reload. Firing on an empty magazine also reloads. |

Swap the mouse buttons, change ADS sensitivity, scale camera recoil, or turn off the hit sounds and ammo counter in `config/aceofspades-client.toml`.

The gun uses Terramity gold rounds as ammo when Terramity is installed, and iron nuggets otherwise. Creative mode has unlimited ammo.

## How it works

- **Server-authoritative hits.** The client predicts the shot for instant feedback: sound, tracer, recoil and animation. The server re-checks fire rate, magazine and aim, traces the shot, and applies damage, falloff, the precision multiplier and perks. Other players get the shot from the server, with exact impact points.
- **PvP.** Bullets use their own damage types (`aceofspades:bullet`, `aceofspades:gun_explosion`). They skip the hit cooldown, so every shot lands.
- **Rendering.** One OBJ per moving part is drawn with vanilla render types, so Iris and LabPBR shader packs work. Parts animate from Blockbench-style keyframe JSON. The same model renders in first person, third person, held by other players, on the ground and in item frames.
- **Effects.** Muzzle flash on the gun model, tracers from the muzzle, impact sparks and debris, and a blast for precision kills. The HUD adds hit markers (white for a hit, yellow for precision, red for a kill), a reload bar, and a magazine and reserve counter.

## Replacing the art

See [docs/ASSET_FORMAT.md](docs/ASSET_FORMAT.md). In short:

1. Model the gun in Blender, with one object per moving part and empties for `muzzle` and `sight`.
2. Export it with `tools/blender/export_gun.py` into a resource pack folder.
3. Build the textures with `tools/labpbr_pack.py`, and add your own OGG sounds.
4. Check the pack with `python3 tools/validate_gun.py src/main/resources <pack> ace_of_spades`.
5. Load the pack above the mod and press F3+T.

## Building

```
./gradlew build                 # jar in build/libs (reobfuscated)
./gradlew test                  # unit tests
python3 tools/validate_gun.py src/main/resources ace_of_spades
python3 tools/placeholder/build_placeholder.py --sounds   # regenerate placeholder art (needs numpy, pillow, soundfile)
```
