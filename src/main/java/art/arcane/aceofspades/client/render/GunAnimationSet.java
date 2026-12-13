package art.arcane.aceofspades.client.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * Keyframe clips in the Bedrock animation JSON layout that Blockbench exports. Rotations are in
 * degrees around the part pivot, applied Z then Y then X; positions are in 1/16 block. With
 * {@code "convention": "bedrock"} at the top level, X/Y rotation and X position are negated to match
 * Blockbench's Bedrock export, the same way GeckoLib reads it.
 */
public final class GunAnimationSet {
  public static final GunAnimationSet EMPTY = new GunAnimationSet(Map.of());

  private final Map<String, Clip> clips;

  private GunAnimationSet(Map<String, Clip> clips) {
    this.clips = clips;
  }

  public Clip clip(String name) {
    return clips.get(name);
  }

  public static GunAnimationSet parse(JsonObject json) {
    boolean bedrock = json.has("convention") && "bedrock".equals(json.get("convention").getAsString());
    Map<String, Clip> clips = new HashMap<>();
    JsonObject animations = json.getAsJsonObject("animations");
    for (Map.Entry<String, JsonElement> entry : animations.entrySet()) {
      clips.put(entry.getKey(), Clip.parse(entry.getValue().getAsJsonObject(), bedrock));
    }
    return new GunAnimationSet(Collections.unmodifiableMap(clips));
  }

  /** Sampled pose of one bone. */
  public static final class BonePose {
    public final Vector3f rotation = new Vector3f();
    public final Vector3f position = new Vector3f();
    public final Vector3f scale = new Vector3f(1, 1, 1);

    void reset() {
      rotation.zero();
      position.zero();
      scale.set(1, 1, 1);
    }
  }

  public record Clip(float length, boolean loop, Map<String, BoneTrack> bones) {
    static Clip parse(JsonObject json, boolean bedrock) {
      float length = json.has("animation_length") ? json.get("animation_length").getAsFloat() : 0;
      boolean loop = json.has("loop") && json.get("loop").isJsonPrimitive()
          && json.get("loop").getAsJsonPrimitive().isBoolean() && json.get("loop").getAsBoolean();
      Map<String, BoneTrack> bones = new HashMap<>();
      if (json.has("bones")) {
        for (Map.Entry<String, JsonElement> bone : json.getAsJsonObject("bones").entrySet()) {
          JsonObject b = bone.getValue().getAsJsonObject();
          Track rotation = Track.parse(b.get("rotation"), bedrock ? new float[] {-1, -1, 1} : null);
          Track position = Track.parse(b.get("position"), bedrock ? new float[] {-1, 1, 1} : null);
          Track scale = Track.parse(b.get("scale"), null);
          bones.put(bone.getKey(), new BoneTrack(rotation, position, scale));
          if (length <= 0) {
            length = Math.max(length, Math.max(rotation.end(), Math.max(position.end(), scale.end())));
          }
        }
      }
      return new Clip(length, loop, Collections.unmodifiableMap(bones));
    }

    /** Writes the pose of {@code bone} at {@code time} seconds into {@code out}. */
    public boolean sample(String bone, float time, BonePose out) {
      out.reset();
      BoneTrack track = bones.get(bone);
      if (track == null) {
        return false;
      }
      float t = loop && length > 0 ? time % length : Math.min(time, length);
      track.rotation.sample(t, out.rotation);
      track.position.sample(t, out.position);
      if (!track.scale.isEmpty()) {
        track.scale.sample(t, out.scale);
      }
      return true;
    }
  }

  public record BoneTrack(Track rotation, Track position, Track scale) {}

  record Keyframe(float time, Vector3f pre, Vector3f post, boolean smooth, boolean step) {}

  /** A sorted keyframe list. A bare array value means a constant. */
  record Track(List<Keyframe> keys) {
    static final Track EMPTY = new Track(List.of());

    boolean isEmpty() {
      return keys.isEmpty();
    }

    float end() {
      return keys.isEmpty() ? 0 : keys.get(keys.size() - 1).time;
    }

    static Track parse(JsonElement element, float[] sign) {
      if (element == null || element.isJsonNull()) {
        return EMPTY;
      }
      List<Keyframe> keys = new ArrayList<>();
      if (element.isJsonArray() || element.isJsonPrimitive()) {
        Vector3f v = value(element, sign);
        keys.add(new Keyframe(0, v, v, false, false));
      } else {
        for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
          float time = Float.parseFloat(entry.getKey());
          JsonElement value = entry.getValue();
          if (value.isJsonObject()) {
            JsonObject obj = value.getAsJsonObject();
            String lerp = obj.has("lerp_mode") ? obj.get("lerp_mode").getAsString() : "linear";
            Vector3f post =
                value(obj.has("post") ? obj.get("post") : obj.has("vector") ? obj.get("vector") : obj.get("pre"), sign);
            Vector3f pre = obj.has("pre") ? value(obj.get("pre"), sign) : post;
            keys.add(new Keyframe(time, pre, post, "catmullrom".equals(lerp), "step".equals(lerp)));
          } else {
            Vector3f v = value(value, sign);
            keys.add(new Keyframe(time, v, v, false, false));
          }
        }
        keys.sort((a, b) -> Float.compare(a.time, b.time));
      }
      return new Track(List.copyOf(keys));
    }

    private static Vector3f value(JsonElement element, float[] sign) {
      Vector3f v;
      if (element.isJsonPrimitive()) {
        float f = element.getAsFloat();
        v = new Vector3f(f, f, f);
      } else {
        JsonArray array = element.getAsJsonArray();
        v = new Vector3f(array.get(0).getAsFloat(), array.get(1).getAsFloat(), array.get(2).getAsFloat());
      }
      if (sign != null) {
        v.mul(sign[0], sign[1], sign[2]);
      }
      return v;
    }

    void sample(float time, Vector3f out) {
      if (keys.isEmpty()) {
        return;
      }
      if (time <= keys.get(0).time) {
        out.set(keys.get(0).pre);
        return;
      }
      int last = keys.size() - 1;
      if (time >= keys.get(last).time) {
        out.set(keys.get(last).post);
        return;
      }
      int i = 0;
      while (keys.get(i + 1).time <= time) {
        i++;
      }
      Keyframe a = keys.get(i);
      Keyframe b = keys.get(i + 1);
      if (a.step) {
        out.set(a.post);
        return;
      }
      float t = (time - a.time) / (b.time - a.time);
      if (a.smooth || b.smooth) {
        Vector3f p0 = i > 0 ? keys.get(i - 1).post : a.post;
        Vector3f p3 = i + 2 <= last ? keys.get(i + 2).pre : b.pre;
        out.set(
            catmull(p0.x, a.post.x, b.pre.x, p3.x, t),
            catmull(p0.y, a.post.y, b.pre.y, p3.y, t),
            catmull(p0.z, a.post.z, b.pre.z, p3.z, t));
      } else {
        out.set(Mth.lerp(t, a.post.x, b.pre.x), Mth.lerp(t, a.post.y, b.pre.y), Mth.lerp(t, a.post.z, b.pre.z));
      }
    }

    private static float catmull(float p0, float p1, float p2, float p3, float t) {
      float t2 = t * t;
      float t3 = t2 * t;
      return 0.5F * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
    }
  }
}
