package art.arcane.aceofspades.client.particle;

import art.arcane.aceofspades.registry.ModParticles;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;

/**
 * Sprite sets for the effect particles. Effects are spawned directly from code with extra
 * parameters (colors, end points); the registered providers exist so textures load and so the
 * particles also work from {@code /particle}.
 */
public final class GunParticles {
  public static SpriteSet spark;
  public static SpriteSet ember;
  public static SpriteSet smoke;
  public static SpriteSet flash;
  public static SpriteSet tracer;

  private GunParticles() {}

  public static void register(RegisterParticleProvidersEvent event) {
    event.registerSpriteSet(ModParticles.SPARK.get(), sprites -> {
      spark = sprites;
      return (type, level, x, y, z, vx, vy, vz) ->
          GlowParticle.spark(level, new Vec3(x, y, z), new Vec3(vx, vy, vz), 1.0F, 0.8F, 0.4F, sprites);
    });
    event.registerSpriteSet(ModParticles.EMBER.get(), sprites -> {
      ember = sprites;
      return (type, level, x, y, z, vx, vy, vz) ->
          GlowParticle.ember(level, new Vec3(x, y, z), new Vec3(vx, vy, vz), 1.0F, 0.5F, 0.15F, sprites);
    });
    event.registerSpriteSet(ModParticles.SMOKE.get(), sprites -> {
      smoke = sprites;
      return (type, level, x, y, z, vx, vy, vz) ->
          new GunSmokeParticle(level, new Vec3(x, y, z), new Vec3(vx, vy, vz), 0.2F, 0.4F, sprites);
    });
    event.registerSpriteSet(ModParticles.FLASH.get(), sprites -> {
      flash = sprites;
      return (type, level, x, y, z, vx, vy, vz) ->
          GlowParticle.flash(level, new Vec3(x, y, z), 0.5F, 1.0F, 0.8F, 0.45F, sprites);
    });
    event.registerSpriteSet(ModParticles.TRACER.get(), sprites -> {
      tracer = sprites;
      return (type, level, x, y, z, vx, vy, vz) ->
          new TracerParticle(level, new Vec3(x, y, z), new Vec3(vx, vy, vz), 1.0F, 0.86F, 0.6F, 0.045F, sprites);
    });
  }
}
