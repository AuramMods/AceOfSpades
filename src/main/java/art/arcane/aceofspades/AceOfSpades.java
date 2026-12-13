package art.arcane.aceofspades;

import art.arcane.aceofspades.config.ClientConfig;
import art.arcane.aceofspades.gun.GunDefinitions;
import art.arcane.aceofspades.network.Network;
import art.arcane.aceofspades.registry.ModItems;
import art.arcane.aceofspades.registry.ModParticles;
import art.arcane.aceofspades.registry.ModSounds;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

/** Entry point. Gun definitions load from the jar first because items are registered per gun. */
@Mod(AceOfSpades.MOD_ID)
public final class AceOfSpades {
  public static final String MOD_ID = "aceofspades";
  public static final Logger LOG = LogUtils.getLogger();

  public AceOfSpades() {
    IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
    GunDefinitions.load();
    ModItems.register(bus);
    ModSounds.register(bus);
    ModParticles.register(bus);
    Network.register();
    ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
  }

  public static ResourceLocation id(String path) {
    return new ResourceLocation(MOD_ID, path);
  }
}
