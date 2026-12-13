package art.arcane.aceofspades.client.render;

import art.arcane.aceofspades.AceOfSpades;
import art.arcane.aceofspades.gun.GunDefinition;
import art.arcane.aceofspades.gun.GunDefinitions;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraftforge.client.event.ModelEvent;

/**
 * Loads each gun's presentation and animation JSON whenever resources reload, and registers the part
 * models so they get baked. Everything is read through the resource manager, so a resource pack that
 * ships the same paths replaces the gun's model, textures, animations and placement.
 */
public final class GunAssets {
  private static volatile Map<String, GunPresentation> presentations = Map.of();
  private static volatile Map<String, GunAnimationSet> animations = Map.of();

  private GunAssets() {}

  public static GunPresentation presentation(String gunId) {
    return presentations.get(gunId);
  }

  public static GunAnimationSet animations(String gunId) {
    return animations.getOrDefault(gunId, GunAnimationSet.EMPTY);
  }

  public static BakedModel model(ResourceLocation location) {
    return Minecraft.getInstance().getModelManager().getModel(location);
  }

  /** Fired on every resource reload, before models bake. */
  public static void onRegisterAdditional(ModelEvent.RegisterAdditional event) {
    ResourceManager resources = Minecraft.getInstance().getResourceManager();
    Map<String, GunPresentation> loadedPresentations = new HashMap<>();
    Map<String, GunAnimationSet> loadedAnimations = new HashMap<>();
    for (GunDefinition def : GunDefinitions.all()) {
      ResourceLocation location = AceOfSpades.id("guns/" + def.id() + ".json");
      try {
        JsonObject json = readJson(resources, location);
        if (json == null) {
          AceOfSpades.LOG.error("Gun {} has no presentation at {}", def.id(), location);
          continue;
        }
        GunPresentation presentation = GunPresentation.parse(def.id(), json);
        loadedPresentations.put(def.id(), presentation);
        for (GunPresentation.Part part : presentation.parts()) {
          event.register(part.model());
        }
        event.register(presentation.icon());
        JsonObject anims = readJson(resources, presentation.animations());
        if (anims != null) {
          loadedAnimations.put(def.id(), GunAnimationSet.parse(anims));
        }
      } catch (Exception e) {
        AceOfSpades.LOG.error("Failed to load presentation for gun {}", def.id(), e);
      }
    }
    presentations = Map.copyOf(loadedPresentations);
    animations = Map.copyOf(loadedAnimations);
  }

  private static JsonObject readJson(ResourceManager resources, ResourceLocation location) throws Exception {
    Optional<Resource> resource = resources.getResource(location);
    if (resource.isEmpty()) {
      return null;
    }
    try (Reader reader = resource.get().openAsReader()) {
      return JsonParser.parseReader(reader).getAsJsonObject();
    }
  }
}
