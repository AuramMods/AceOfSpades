package art.arcane.aceofspades.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class GunAnimationSetTest {
  private static GunAnimationSet parse(String json) {
    return GunAnimationSet.parse(JsonParser.parseString(json).getAsJsonObject());
  }

  @Test
  void linearKeysInterpolateAndClampAtTheEnds() {
    GunAnimationSet set =
        parse(
            "{\"animations\":{\"a\":{\"animation_length\":1,\"bones\":{\"b\":{\"rotation\":"
                + "{\"0.0\":[0,0,0],\"0.5\":[10,20,30]}}}}}}");
    GunAnimationSet.BonePose pose = new GunAnimationSet.BonePose();
    GunAnimationSet.Clip clip = set.clip("a");
    assertTrue(clip.sample("b", 0.25F, pose));
    assertEquals(5.0F, pose.rotation.x, 1e-4);
    assertEquals(15.0F, pose.rotation.z, 1e-4);
    clip.sample("b", 0.9F, pose);
    assertEquals(20.0F, pose.rotation.y, 1e-4);
    assertFalse(clip.sample("missing", 0.1F, pose));
  }

  @Test
  void bedrockConventionNegatesXAndY() {
    GunAnimationSet set =
        parse(
            "{\"convention\":\"bedrock\",\"animations\":{\"a\":{\"bones\":{\"b\":{"
                + "\"rotation\":[10,20,30],\"position\":[1,2,3]}}}}}");
    GunAnimationSet.BonePose pose = new GunAnimationSet.BonePose();
    set.clip("a").sample("b", 0.0F, pose);
    assertEquals(-10.0F, pose.rotation.x, 1e-4);
    assertEquals(-20.0F, pose.rotation.y, 1e-4);
    assertEquals(30.0F, pose.rotation.z, 1e-4);
    assertEquals(-1.0F, pose.position.x, 1e-4);
    assertEquals(2.0F, pose.position.y, 1e-4);
  }

  @Test
  void lengthDefaultsToLastKeyframe() {
    GunAnimationSet set =
        parse("{\"animations\":{\"a\":{\"bones\":{\"b\":{\"position\":{\"0.0\":[0,0,0],\"0.75\":[0,1,0]}}}}}}");
    assertEquals(0.75F, set.clip("a").length(), 1e-6);
  }

  @Test
  void bundledAnimationsParse() throws Exception {
    try (var in = GunAnimationSetTest.class.getResourceAsStream("/assets/aceofspades/animations/ace_of_spades.json")) {
      GunAnimationSet set =
          GunAnimationSet.parse(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
      assertNotNull(set.clip("fire"));
      assertNotNull(set.clip("reload"));
      assertEquals(2.3F, set.clip("reload").length(), 1e-6);
      GunAnimationSet.BonePose pose = new GunAnimationSet.BonePose();
      set.clip("reload").sample("crane", 1.0F, pose);
      assertEquals(80.0F, pose.rotation.z, 1e-4);
    }
  }
}
