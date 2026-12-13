package art.arcane.aceofspades.gun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class GunDefinitionTest {
  @Test
  void bundledAceOfSpadesParses() throws Exception {
    try (var in = GunDefinitionTest.class.getResourceAsStream("/data/aceofspades/guns/ace_of_spades.json")) {
      JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
      GunDefinition def = GunDefinition.parse("ace_of_spades", json);
      assertEquals(GunDefinition.FireMode.SEMI, def.fireMode());
      assertEquals(140.0F, def.rpm());
      assertEquals(46, def.reloadTicks());
      assertEquals(1200.0 / 140.0, def.fireIntervalTicks(), 1e-6);
      assertEquals(2, def.perks().size());
    }
  }

  @Test
  void defaultsFillMissingKeys() {
    GunDefinition def = GunDefinition.parse("x", new JsonObject());
    assertEquals(GunDefinition.Archetype.HITSCAN, def.archetype());
    assertEquals(1, def.pellets());
  }

  @Test
  void rejectsBadValues() {
    assertThrows(
        IllegalArgumentException.class,
        () -> GunDefinition.parse("x", JsonParser.parseString("{\"rpm\": 0}").getAsJsonObject()));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            GunDefinition.parse(
                "x",
                JsonParser.parseString("{\"falloff_start\": 50, \"falloff_end\": 10}").getAsJsonObject()));
  }
}
