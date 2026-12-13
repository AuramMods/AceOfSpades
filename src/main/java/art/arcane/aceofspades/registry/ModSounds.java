package art.arcane.aceofspades.registry;

import art.arcane.aceofspades.AceOfSpades;
import art.arcane.aceofspades.gun.GunDefinition;
import art.arcane.aceofspades.gun.GunDefinitions;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Every gun gets the same set of sound events, named {@code <gun>.<slot>}. {@code fire} is the
 * shooter's own stereo shot; {@code fire_far} is the mono, positional shot everyone else hears.
 */
public final class ModSounds {
  public static final String[] GUN_SLOTS = {"fire", "fire_far", "reload", "dry", "equip"};

  private static final DeferredRegister<SoundEvent> SOUNDS =
      DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, AceOfSpades.MOD_ID);
  private static final Map<String, RegistryObject<SoundEvent>> BY_NAME = new HashMap<>();

  public static final RegistryObject<SoundEvent> HIT = sound("hit");
  public static final RegistryObject<SoundEvent> HIT_PRECISION = sound("hit_precision");
  public static final RegistryObject<SoundEvent> KILL = sound("kill");
  public static final RegistryObject<SoundEvent> EXPLOSION = sound("explosion");

  private ModSounds() {}

  public static void register(IEventBus bus) {
    for (GunDefinition def : GunDefinitions.all()) {
      for (String slot : GUN_SLOTS) {
        sound(def.id() + "." + slot);
      }
    }
    SOUNDS.register(bus);
  }

  public static SoundEvent gun(String gunId, String slot) {
    RegistryObject<SoundEvent> sound = BY_NAME.get(gunId + "." + slot);
    return sound == null ? null : sound.get();
  }

  private static RegistryObject<SoundEvent> sound(String name) {
    RegistryObject<SoundEvent> sound =
        SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(AceOfSpades.id(name)));
    BY_NAME.put(name, sound);
    return sound;
  }
}
