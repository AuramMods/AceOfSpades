package art.arcane.aceofspades.client;

import art.arcane.aceofspades.AceOfSpades;
import art.arcane.aceofspades.client.hud.GunHud;
import art.arcane.aceofspades.client.particle.GunParticles;
import art.arcane.aceofspades.client.render.GunAssets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Client-only registration on the mod bus. */
@Mod.EventBusSubscriber(modid = AceOfSpades.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
  private ClientSetup() {}

  @SubscribeEvent
  public static void onKeyMappings(RegisterKeyMappingsEvent event) {
    event.register(KeyBindings.RELOAD);
  }

  @SubscribeEvent
  public static void onOverlays(RegisterGuiOverlaysEvent event) {
    event.registerAbove(VanillaGuiOverlay.CROSSHAIR.id(), "gun_hud", GunHud::render);
  }

  @SubscribeEvent
  public static void onParticles(RegisterParticleProvidersEvent event) {
    GunParticles.register(event);
  }

  @SubscribeEvent
  public static void onRegisterModels(ModelEvent.RegisterAdditional event) {
    GunAssets.onRegisterAdditional(event);
  }
}
