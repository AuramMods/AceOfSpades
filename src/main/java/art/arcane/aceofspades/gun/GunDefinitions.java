package art.arcane.aceofspades.gun;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Loads every gun listed in {@code data/aceofspades/guns/index.json} from the jar at startup. Items
 * are registered per gun, so this can't wait for datapack reloads.
 */
public final class GunDefinitions {
  private static final String ROOT = "/data/aceofspades/guns/";
  private static final Map<String, GunDefinition> GUNS = new LinkedHashMap<>();

  private GunDefinitions() {}

  public static void load() {
    if (!GUNS.isEmpty()) {
      return;
    }
    JsonObject index = read(ROOT + "index.json");
    for (JsonElement id : index.getAsJsonArray("guns")) {
      String gunId = id.getAsString();
      GUNS.put(gunId, GunDefinition.parse(gunId, read(ROOT + gunId + ".json")));
    }
  }

  public static Collection<GunDefinition> all() {
    return Collections.unmodifiableCollection(GUNS.values());
  }

  public static GunDefinition get(String id) {
    return GUNS.get(id);
  }

  private static JsonObject read(String path) {
    try (InputStream in = GunDefinitions.class.getResourceAsStream(path)) {
      if (in == null) {
        throw new IllegalStateException("Missing gun resource " + path);
      }
      try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
        return JsonParser.parseReader(reader).getAsJsonObject();
      }
    } catch (IOException e) {
      throw new IllegalStateException("Failed to read " + path, e);
    }
  }
}
