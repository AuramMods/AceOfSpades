package art.arcane.aceofspades.client;

import art.arcane.aceofspades.client.hud.GunHud;
import art.arcane.aceofspades.config.ClientConfig;
import art.arcane.aceofspades.gun.GunItem;
import art.arcane.aceofspades.network.ExplosionS2C;
import art.arcane.aceofspades.network.HitConfirmS2C;
import art.arcane.aceofspades.network.ReloadS2C;
import art.arcane.aceofspades.network.ShotS2C;
import art.arcane.aceofspades.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Client handlers for server packets. Only loaded on the client. */
public final class ClientPacketHandlers {
  private ClientPacketHandlers() {}

  public static void shot(ShotS2C packet) {
    GunEffects.remoteShot(packet);
  }

  public static void hitConfirm(HitConfirmS2C packet) {
    GunHud.onHit(packet.precision(), packet.kill());
    if (!ClientConfig.HIT_SOUNDS.get()) {
      return;
    }
    var sound = packet.kill() ? ModSounds.KILL.get() : packet.precision() ? ModSounds.HIT_PRECISION.get() : ModSounds.HIT.get();
    Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, 1.0F, 0.7F));
  }

  public static void reload(ReloadS2C packet) {
    Minecraft mc = Minecraft.getInstance();
    if (mc.level == null || mc.player == null) {
      return;
    }
    if (packet.entity() == mc.player.getId()) {
      ClientGunController.onServerReload(mc.player, packet.ticks());
      return;
    }
    Entity entity = mc.level.getEntity(packet.entity());
    if (entity instanceof LivingEntity living && living.getMainHandItem().getItem() instanceof GunItem gun) {
      GunClientState.play(entity.getId(), "reload");
      GunEffects.playAt(entity, gun.def().id(), "reload", 0.8F);
    }
  }

  public static void explosion(ExplosionS2C packet) {
    GunEffects.explosion(packet.center(), packet.radius());
  }
}
