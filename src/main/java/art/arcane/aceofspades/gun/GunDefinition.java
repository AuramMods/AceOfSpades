package art.arcane.aceofspades.gun;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Gameplay stats for one gun, read from {@code data/aceofspades/guns/<id>.json}. Everything that
 * changes how a gun plays lives here so new guns are data, not code.
 */
public record GunDefinition(
    String id,
    Archetype archetype,
    FireMode fireMode,
    float rpm,
    int magazine,
    int reloadTicks,
    float damage,
    float precisionMultiplier,
    float range,
    float falloffStart,
    float falloffEnd,
    float falloffMinScale,
    int pellets,
    float spreadHip,
    float spreadAds,
    Recoil recoil,
    float adsZoom,
    int adsTicks,
    Ammo ammo,
    List<PerkConfig> perks) {

  public enum Archetype {
    HITSCAN
  }

  public enum FireMode {
    SEMI,
    AUTO
  }

  /** Camera recoil in degrees per shot. {@code recovery} is the fraction of pitch returned. */
  public record Recoil(float pitch, float yaw, float recovery) {}

  /** Ammo item id, a fallback used when that item isn't registered, and rounds per item. */
  public record Ammo(String item, String fallback, int roundsPerItem) {}

  public record PerkConfig(String type, JsonObject params) {}

  /** Ticks between shots; fractional so 140 RPM is 8.57 ticks rather than 8 or 9. */
  public float fireIntervalTicks() {
    return 1200.0F / rpm;
  }

  public static GunDefinition parse(String id, JsonObject json) {
    JsonObject recoil = obj(json, "recoil");
    JsonObject ammo = obj(json, "ammo");
    List<PerkConfig> perks = new ArrayList<>();
    if (json.has("perks")) {
      for (JsonElement element : json.getAsJsonArray("perks")) {
        JsonObject perk = element.getAsJsonObject();
        perks.add(new PerkConfig(perk.get("type").getAsString(), perk));
      }
    }
    GunDefinition def =
        new GunDefinition(
            id,
            Archetype.valueOf(str(json, "archetype", "hitscan").toUpperCase(Locale.ROOT)),
            FireMode.valueOf(str(json, "fire_mode", "semi").toUpperCase(Locale.ROOT)),
            num(json, "rpm", 140),
            (int) num(json, "magazine", 8),
            Math.round(num(json, "reload_seconds", 2.0F) * 20.0F),
            num(json, "damage", 8),
            num(json, "precision_multiplier", 1.6F),
            num(json, "range", 96),
            num(json, "falloff_start", 24),
            num(json, "falloff_end", 48),
            num(json, "falloff_min_scale", 0.6F),
            (int) num(json, "pellets", 1),
            num(json, "spread_hip", 0.5F),
            num(json, "spread_ads", 0.05F),
            new Recoil(
                num(recoil, "pitch", 4), num(recoil, "yaw", 1), num(recoil, "recovery", 0.6F)),
            num(json, "ads_zoom", 1.3F),
            Math.max(1, Math.round(num(json, "ads_seconds", 0.2F) * 20.0F)),
            new Ammo(
                str(ammo, "item", "minecraft:iron_nugget"),
                str(ammo, "fallback", "minecraft:iron_nugget"),
                (int) num(ammo, "rounds_per_item", 1)),
            List.copyOf(perks));
    def.validate();
    return def;
  }

  private void validate() {
    require(rpm > 0, "rpm must be positive");
    require(magazine > 0, "magazine must be positive");
    require(pellets > 0, "pellets must be positive");
    require(range > 0, "range must be positive");
    require(falloffEnd >= falloffStart, "falloff_end must be >= falloff_start");
    require(ammo.roundsPerItem() > 0, "ammo.rounds_per_item must be positive");
  }

  private void require(boolean condition, String message) {
    if (!condition) {
      throw new IllegalArgumentException("Gun '" + id + "': " + message);
    }
  }

  private static JsonObject obj(JsonObject json, String key) {
    return json.has(key) ? json.getAsJsonObject(key) : new JsonObject();
  }

  static float num(JsonObject json, String key, float fallback) {
    return json.has(key) ? json.get(key).getAsFloat() : fallback;
  }

  static String str(JsonObject json, String key, String fallback) {
    return json.has(key) ? json.get(key).getAsString() : fallback;
  }

  static float[] vec3(JsonObject json, String key, float[] fallback) {
    if (!json.has(key)) {
      return fallback;
    }
    JsonArray array = json.getAsJsonArray(key);
    return new float[] {array.get(0).getAsFloat(), array.get(1).getAsFloat(), array.get(2).getAsFloat()};
  }
}
