package art.arcane.aceofspades.gun.perk;

import art.arcane.aceofspades.gun.GunDefinition;
import art.arcane.aceofspades.gun.GunState;
import com.google.gson.JsonObject;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Reloading within a short window after a kill loads empowered rounds. They deal bonus damage and
 * mark (glow) whatever they hit.
 */
public final class EmpoweredReloadPerk implements GunPerk {
  private final int windowTicks;
  private final int rounds;
  private final float damageBonus;
  private final int markTicks;

  EmpoweredReloadPerk(JsonObject params) {
    windowTicks =
        Math.round((params.has("window_seconds") ? params.get("window_seconds").getAsFloat() : 4) * 20);
    rounds = params.has("rounds") ? params.get("rounds").getAsInt() : 0;
    damageBonus = params.has("damage_bonus") ? params.get("damage_bonus").getAsFloat() : 0.25F;
    markTicks =
        Math.round((params.has("mark_seconds") ? params.get("mark_seconds").getAsFloat() : 5) * 20);
  }

  @Override
  public float modifyDamage(ShotContext shot, Entity target, boolean precision, float damage) {
    return shot.empowered() ? damage * (1.0F + damageBonus) : damage;
  }

  @Override
  public void onHit(ShotContext shot, Entity target, boolean precision) {
    if (shot.empowered() && target instanceof LivingEntity living && markTicks > 0) {
      living.addEffect(new MobEffectInstance(MobEffects.GLOWING, markTicks, 0, false, false));
    }
  }

  @Override
  public void onKill(ShotContext shot, Entity target, boolean precision) {
    GunState.setPrimedUntil(shot.stack(), shot.shooter().level().getGameTime() + windowTicks);
  }

  @Override
  public void onReloadComplete(ServerPlayer player, ItemStack stack, GunDefinition def) {
    long primed = GunState.primedUntil(stack);
    if (primed > 0 && player.level().getGameTime() <= primed) {
      GunState.setEmpowered(stack, rounds > 0 ? rounds : def.magazine());
    }
    GunState.setPrimedUntil(stack, 0);
  }
}
