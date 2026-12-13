package art.arcane.aceofspades.registry;

import art.arcane.aceofspades.AceOfSpades;
import art.arcane.aceofspades.gun.GunDefinition;
import art.arcane.aceofspades.gun.GunDefinitions;
import art.arcane.aceofspades.gun.GunItem;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModItems {
  private static final DeferredRegister<Item> ITEMS =
      DeferredRegister.create(ForgeRegistries.ITEMS, AceOfSpades.MOD_ID);
  private static final Map<String, RegistryObject<GunItem>> GUNS = new LinkedHashMap<>();

  private ModItems() {}

  public static void register(IEventBus bus) {
    for (GunDefinition def : GunDefinitions.all()) {
      GUNS.put(def.id(), ITEMS.register(def.id(), () -> new GunItem(def)));
    }
    ITEMS.register(bus);
    bus.addListener(ModItems::creativeTab);
  }

  public static Map<String, RegistryObject<GunItem>> guns() {
    return GUNS;
  }

  private static void creativeTab(BuildCreativeModeTabContentsEvent event) {
    if (event.getTabKey() == CreativeModeTabs.COMBAT) {
      GUNS.values().forEach(gun -> event.accept(gun.get()));
    }
  }
}
