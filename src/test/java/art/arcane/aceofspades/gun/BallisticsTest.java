package art.arcane.aceofspades.gun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class BallisticsTest {
  private static GunDefinition def() {
    return GunDefinition.parse(
        "test",
        JsonParser.parseString(
                "{\"falloff_start\": 20, \"falloff_end\": 40, \"falloff_min_scale\": 0.5}")
            .getAsJsonObject());
  }

  @Test
  void falloffIsFullUpToStartThenLinearToMinimum() {
    GunDefinition def = def();
    assertEquals(1.0F, Ballistics.falloff(def, 5));
    assertEquals(1.0F, Ballistics.falloff(def, 20));
    assertEquals(0.75F, Ballistics.falloff(def, 30), 1e-5);
    assertEquals(0.5F, Ballistics.falloff(def, 40));
    assertEquals(0.5F, Ballistics.falloff(def, 400));
  }

  @Test
  void precisionBandCoversTheHeadOfAStandingPlayer() {
    double eye = 65.62;
    assertTrue(Ballistics.isPrecision(eye + 0.2, eye, 1.8F));
    assertTrue(Ballistics.isPrecision(eye - 0.2, eye, 1.8F));
    assertFalse(Ballistics.isPrecision(eye - 0.6, eye, 1.8F));
  }

  @Test
  void spreadStaysInsideTheCone() {
    RandomSource random = RandomSource.create(42);
    Vec3 dir = new Vec3(0.3, -0.2, 1).normalize();
    for (int i = 0; i < 500; i++) {
      Vec3 shot = Ballistics.spread(dir, 2.0F, random);
      assertEquals(1.0, shot.length(), 1e-6);
      assertTrue(Ballistics.angleBetween(dir, shot) <= 2.0 + 1e-6);
    }
    assertEquals(dir, Ballistics.spread(dir, 0.0F, random));
  }
}
