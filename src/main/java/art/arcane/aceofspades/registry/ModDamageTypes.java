package art.arcane.aceofspades.registry;

import art.arcane.aceofspades.AceOfSpades;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/**
 * Damage types are data-driven (see data/aceofspades/damage_type). Both are tagged
 * bypasses_cooldown so fast guns aren't eaten by the 10-tick hurt invulnerability.
 */
public final class ModDamageTypes {
  public static final ResourceKey<DamageType> BULLET = key("bullet");
  public static final ResourceKey<DamageType> GUN_EXPLOSION = key("gun_explosion");

  private ModDamageTypes() {}

  public static DamageSource source(Level level, ResourceKey<DamageType> type, Entity attacker) {
    return new DamageSource(
        level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type),
        attacker,
        attacker);
  }

  private static ResourceKey<DamageType> key(String name) {
    return ResourceKey.create(Registries.DAMAGE_TYPE, AceOfSpades.id(name));
  }
}
