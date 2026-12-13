package art.arcane.aceofspades.gun.perk;

import art.arcane.aceofspades.gun.GunDefinition;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/**
 * Server-side hooks a gun perk can implement. Perks are configured per gun in the gameplay JSON and
 * shared between guns, so a new gun can reuse an existing perk with different numbers.
 */
public interface GunPerk {
  default float modifyDamage(ShotContext shot, Entity target, boolean precision, float damage) {
    return damage;
  }

  default void onHit(ShotContext shot, Entity target, boolean precision) {}

  default void onKill(ShotContext shot, Entity target, boolean precision) {}

  default void onReloadComplete(ServerPlayer player, ItemStack stack, GunDefinition def) {}

  /** What a single shot knows about itself while its hooks run. */
  record ShotContext(ServerPlayer shooter, ItemStack stack, GunDefinition def, boolean empowered) {}
}
