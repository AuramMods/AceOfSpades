package art.arcane.aceofspades.gun;

import art.arcane.aceofspades.AceOfSpades;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = AceOfSpades.MOD_ID)
public final class CommonEvents {
  private CommonEvents() {}

  @SubscribeEvent
  public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
    HitscanService.forget(event.getEntity().getUUID());
  }
}
