package art.arcane.aceofspades.client.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * How a gun looks: its part models, pivots, attachment points and per-view transforms. Read from
 * {@code assets/aceofspades/guns/<id>.json}, so a resource pack can replace a gun's art without
 * touching code. Model space is in blocks, +Y up, barrel along -Z, origin at the grip. Third-person,
 * ground and item-frame placement come from the item model's standard {@code display} block.
 */
public record GunPresentation(
    List<Part> parts,
    Map<String, Vector3f> attachments,
    FirstPerson firstPerson,
    ResourceLocation icon,
    ResourceLocation animations,
    MuzzleFlash muzzleFlash) {

  public record Part(String name, ResourceLocation model, Vector3f pivot, String parent, boolean fullbright) {}

  public record Transform(Vector3f translation, Quaternionf rotation, float scale) {
    static final Transform IDENTITY = new Transform(new Vector3f(), new Quaternionf(), 1.0F);
  }

  /** Hip pose in camera space, and an ADS pose that centers the sight at {@code adsDistance}. */
  public record FirstPerson(
      Transform hip,
      float adsDistance,
      Quaternionf adsRotation,
      float adsScale,
      float kickBack,
      float kickPitch,
      float kickSeconds,
      float equipSeconds) {}

  public record MuzzleFlash(ResourceLocation texture, float size, int ticks) {}

  public Vector3f attachment(String name) {
    return attachments.getOrDefault(name, new Vector3f());
  }

  public static GunPresentation parse(String gunId, JsonObject json) {
    List<Part> parts = new ArrayList<>();
    for (JsonElement element : json.getAsJsonArray("parts")) {
      JsonObject part = element.getAsJsonObject();
      parts.add(
          new Part(
              part.get("name").getAsString(),
              new ResourceLocation(part.get("model").getAsString()),
              vec(part, "pivot", new Vector3f()),
              part.has("parent") ? part.get("parent").getAsString() : null,
              part.has("fullbright") && part.get("fullbright").getAsBoolean()));
    }
    Map<String, Vector3f> attachments = new HashMap<>();
    if (json.has("attachments")) {
      for (Map.Entry<String, JsonElement> entry : json.getAsJsonObject("attachments").entrySet()) {
        attachments.put(entry.getKey(), toVec(entry.getValue().getAsJsonArray()));
      }
    }
    JsonObject fp = json.has("first_person") ? json.getAsJsonObject("first_person") : new JsonObject();
    JsonObject ads = fp.has("ads") ? fp.getAsJsonObject("ads") : new JsonObject();
    FirstPerson firstPerson =
        new FirstPerson(
            fp.has("hip") ? transform(fp.getAsJsonObject("hip")) : Transform.IDENTITY,
            num(ads, "distance", 0.35F),
            euler(vec(ads, "rotation", new Vector3f())),
            num(ads, "scale", 1.0F),
            num(fp, "kick_back", 0.05F),
            num(fp, "kick_pitch", 8.0F),
            num(fp, "kick_seconds", 0.12F),
            num(fp, "equip_seconds", 0.3F));
    ResourceLocation icon =
        new ResourceLocation(
            json.has("icon") ? json.get("icon").getAsString() : "aceofspades:item/" + gunId + "_icon");
    JsonObject flash = json.has("muzzle_flash") ? json.getAsJsonObject("muzzle_flash") : new JsonObject();
    MuzzleFlash muzzleFlash =
        new MuzzleFlash(
            new ResourceLocation(
                flash.has("texture")
                    ? flash.get("texture").getAsString()
                    : "aceofspades:textures/effect/muzzle_flash.png"),
            num(flash, "size", 0.2F),
            Math.round(num(flash, "ticks", 2)));
    ResourceLocation animations =
        new ResourceLocation(
            json.has("animations")
                ? json.get("animations").getAsString()
                : "aceofspades:animations/" + gunId + ".json");
    return new GunPresentation(
        Collections.unmodifiableList(parts),
        Collections.unmodifiableMap(attachments),
        firstPerson,
        icon,
        animations,
        muzzleFlash);
  }

  private static Transform transform(JsonObject json) {
    return new Transform(
        vec(json, "translation", new Vector3f()),
        euler(vec(json, "rotation", new Vector3f())),
        num(json, "scale", 1.0F));
  }

  /** Degrees, applied X then Y then Z (same order as vanilla item display transforms). */
  static Quaternionf euler(Vector3f degrees) {
    return new Quaternionf()
        .rotateX((float) Math.toRadians(degrees.x))
        .rotateY((float) Math.toRadians(degrees.y))
        .rotateZ((float) Math.toRadians(degrees.z));
  }

  private static float num(JsonObject json, String key, float fallback) {
    return json.has(key) ? json.get(key).getAsFloat() : fallback;
  }

  private static Vector3f vec(JsonObject json, String key, Vector3f fallback) {
    return json.has(key) ? toVec(json.getAsJsonArray(key)) : fallback;
  }

  private static Vector3f toVec(JsonArray array) {
    return new Vector3f(array.get(0).getAsFloat(), array.get(1).getAsFloat(), array.get(2).getAsFloat());
  }
}
