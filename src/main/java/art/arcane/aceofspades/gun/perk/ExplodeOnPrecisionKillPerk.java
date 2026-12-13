package art.arcane.aceofspades.gun.perk;

import art.arcane.aceofspades.network.ExplosionS2C;
import art.arcane.aceofspades.network.Network;
import art.arcane.aceofspades.registry.ModDamageTypes;
import art.arcane.aceofspades.registry.ModSounds;
import com.google.gson.JsonObject;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

/**
 * A precision kill detonates the target. Damage falls off linearly to the edge of the radius. The
 * shooter is never hurt, and blast kills don't chain further detonations.
 */
public final class ExplodeOnPrecisionKillPerk implements GunPerk {
  private final float radius;
  private final float damage;
  private final float knockback;

  ExplodeOnPrecisionKillPerk(JsonObject params) {
    radius = params.has("radius") ? params.get("radius").getAsFloat() : 3.5F;
    damage = params.has("damage") ? params.get("damage").getAsFloat() : 8.0F;
    knockback = params.has("knockback") ? params.get("knockback").getAsFloat() : 0.4F;
  }

  @Override
  public void onKill(ShotContext shot, Entity target, boolean precision) {
    if (!precision) {
      return;
    }
    ServerLevel level = shot.shooter().serverLevel();
    Vec3 center = target.position().add(0, target.getBbHeight() * 0.5, 0);
    DamageSource source = ModDamageTypes.source(level, ModDamageTypes.GUN_EXPLOSION, shot.shooter());
    AABB area = new AABB(center, center).inflate(radius);
    for (Entity entity : level.getEntities(target, area, e -> e instanceof LivingEntity)) {
      if (entity == shot.shooter() || !entity.isAlive()) {
        continue;
      }
      double distance = entity.getBoundingBox().getCenter().distanceTo(center);
      if (distance > radius) {
        continue;
      }
      float scale = (float) (1.0 - distance / radius);
      entity.hurt(source, damage * scale);
      Vec3 push = entity.position().subtract(center).normalize().scale(knockback * scale);
      entity.push(push.x, push.y * 0.5 + 0.1 * scale, push.z);
    }
    level.playSound(
        null,
        center.x,
        center.y,
        center.z,
        ModSounds.EXPLOSION.get(),
        SoundSource.PLAYERS,
        3.0F,
        0.9F + level.random.nextFloat() * 0.2F);
    Network.CHANNEL.send(
        PacketDistributor.NEAR.with(
            () -> new PacketDistributor.TargetPoint(center.x, center.y, center.z, 96, level.dimension())),
        new ExplosionS2C(center, radius));
  }
}
