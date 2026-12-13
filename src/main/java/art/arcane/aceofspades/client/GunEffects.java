package art.arcane.aceofspades.client;

import art.arcane.aceofspades.client.particle.GlowParticle;
import art.arcane.aceofspades.client.particle.GunParticles;
import art.arcane.aceofspades.client.particle.GunSmokeParticle;
import art.arcane.aceofspades.client.particle.TracerParticle;
import art.arcane.aceofspades.gun.Ballistics;
import art.arcane.aceofspades.gun.GunDefinition;
import art.arcane.aceofspades.gun.HitscanService;
import art.arcane.aceofspades.network.ShotS2C;
import art.arcane.aceofspades.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Spawns shot effects: tracers, muzzle smoke, impacts and the precision-kill burst. All of it is
 * client-only and built from vanilla particle sheets so it stays cheap and shader-friendly.
 */
public final class GunEffects {
  private static final float[] TRACER_COLOR = {1.0F, 0.86F, 0.6F};
  private static final float[] EMPOWERED_COLOR = {1.0F, 0.55F, 0.2F};

  private GunEffects() {}

  /** Plays one of a gun's sound slots for the local player only, unpositioned (stereo). */
  public static void playLocal(String gunId, String slot, float volume) {
    SoundEvent sound = ModSounds.gun(gunId, slot);
    if (sound == null) {
      return;
    }
    RandomSource random = SoundInstance.createUnseededRandom();
    float pitch = "fire".equals(slot) ? 0.97F + random.nextFloat() * 0.06F : 1.0F;
    Minecraft.getInstance()
        .getSoundManager()
        .play(
            new SimpleSoundInstance(
                sound.getLocation(),
                SoundSource.PLAYERS,
                volume,
                pitch,
                random,
                false,
                0,
                SoundInstance.Attenuation.NONE,
                0.0,
                0.0,
                0.0,
                true));
  }

  /** A gun sound positioned at an entity, for what other players do. */
  public static void playAt(Entity entity, String gunId, String slot, float volume) {
    SoundEvent sound = ModSounds.gun(gunId, slot);
    ClientLevel level = Minecraft.getInstance().level;
    if (sound != null && level != null) {
      level.playLocalSound(entity.getX(), entity.getEyeY(), entity.getZ(), sound, SoundSource.PLAYERS, volume, 1.0F, false);
    }
  }

  /** The local player's predicted shot: sound, tracers and impacts from a client-side trace. */
  static void localShot(LocalPlayer player, GunDefinition def, boolean aiming, boolean empowered) {
    playLocal(def.id(), "fire", 1.0F);
    float partial = Minecraft.getInstance().getFrameTime();
    Vec3 eye = player.getEyePosition(partial);
    Vec3 look = Vec3.directionFromRotation(player.getXRot(), player.getYRot());
    Vec3 muzzle = GunClientState.muzzle(player, partial);
    float spread = aiming ? def.spreadAds() : def.spreadHip();
    for (int i = 0; i < def.pellets(); i++) {
      Vec3 dir = Ballistics.spread(look, spread, player.getRandom());
      HitscanService.Trace trace = HitscanService.trace(player, eye, dir, def.range());
      tracer(muzzle, trace.end(), empowered);
      byte kind = trace.entity() != null ? ShotS2C.KIND_ENTITY : trace.kind();
      impact(trace.end(), dir, kind, empowered);
    }
    muzzleSmoke(muzzle, look, false);
  }

  /** Another player's confirmed shot. Hits come from the server, so impacts are exact. */
  static void remoteShot(ShotS2C shot) {
    ClientLevel level = Minecraft.getInstance().level;
    if (level == null) {
      return;
    }
    float partial = Minecraft.getInstance().getFrameTime();
    Entity shooter = level.getEntity(shot.shooter());
    Vec3 muzzle = shooter != null ? GunClientState.muzzle(shooter, partial) : shot.origin();
    if (shooter != null) {
      GunClientState.shot(shooter.getId(), shot.empowered());
    }
    Vec3 forward = null;
    for (ShotS2C.Trace trace : shot.traces()) {
      Vec3 dir = trace.end().subtract(shot.origin()).normalize();
      forward = dir;
      tracer(muzzle, trace.end(), shot.empowered());
      impact(trace.end(), dir, trace.kind(), shot.empowered());
    }
    if (forward != null) {
      muzzleSmoke(muzzle, forward, true);
    }
  }

  private static void tracer(Vec3 from, Vec3 to, boolean empowered) {
    ClientLevel level = Minecraft.getInstance().level;
    if (level == null || GunParticles.tracer == null || from.distanceToSqr(to) < 1.0) {
      return;
    }
    float[] c = empowered ? EMPOWERED_COLOR : TRACER_COLOR;
    engine().add(new TracerParticle(level, from, to, c[0], c[1], c[2], empowered ? 0.07F : 0.045F, GunParticles.tracer));
  }

  private static void muzzleSmoke(Vec3 muzzle, Vec3 forward, boolean flash) {
    ClientLevel level = Minecraft.getInstance().level;
    if (level == null) {
      return;
    }
    ParticleEngine engine = engine();
    RandomSource random = level.random;
    if (flash && GunParticles.flash != null) {
      engine.add(GlowParticle.flash(level, muzzle.add(forward.scale(0.1)), 0.35F, 1.0F, 0.8F, 0.45F, GunParticles.flash));
    }
    if (GunParticles.smoke != null) {
      for (int i = 0; i < 2; i++) {
        Vec3 v = forward.scale(0.02 + random.nextDouble() * 0.03).add(jitter(random, 0.01));
        engine.add(new GunSmokeParticle(level, muzzle.add(forward.scale(0.05)), v, 0.12F, 0.35F, GunParticles.smoke));
      }
    }
  }

  private static void impact(Vec3 at, Vec3 dir, byte kind, boolean empowered) {
    ClientLevel level = Minecraft.getInstance().level;
    if (level == null) {
      return;
    }
    RandomSource random = level.random;
    ParticleEngine engine = engine();
    Vec3 back = dir.scale(-1.0);
    switch (kind) {
      case ShotS2C.KIND_BLOCK -> {
        BlockPos pos = BlockPos.containing(at.add(dir.scale(0.05)));
        BlockState state = level.getBlockState(pos);
        if (!state.isAir() && state.getRenderShape() != RenderShape.INVISIBLE) {
          for (int i = 0; i < 6; i++) {
            Vec3 v = back.scale(0.08 + random.nextDouble() * 0.1).add(jitter(random, 0.08));
            level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state).setPos(pos), at.x, at.y, at.z, v.x, v.y + 0.05, v.z);
          }
        }
        sparks(engine, level, at, back, 4, 1.0F, 0.75F, 0.4F);
        if (GunParticles.smoke != null) {
          engine.add(new GunSmokeParticle(level, at.add(back.scale(0.05)), back.scale(0.015), 0.1F, 0.3F, GunParticles.smoke));
        }
      }
      case ShotS2C.KIND_ENTITY -> sparks(engine, level, at, back, 3, 1.0F, 0.95F, 0.85F);
      case ShotS2C.KIND_PRECISION -> {
        sparks(engine, level, at, back, 7, 1.0F, 0.8F, 0.25F);
        if (GunParticles.flash != null) {
          engine.add(GlowParticle.flash(level, at, 0.25F, 1.0F, 0.85F, 0.3F, GunParticles.flash));
        }
      }
      default -> {}
    }
    if (empowered && kind != ShotS2C.KIND_MISS && GunParticles.ember != null) {
      for (int i = 0; i < 3; i++) {
        engine.add(GlowParticle.ember(level, at, jitter(random, 0.05).add(0, 0.03, 0), 1.0F, 0.5F, 0.15F, GunParticles.ember));
      }
    }
  }

  private static void sparks(ParticleEngine engine, ClientLevel level, Vec3 at, Vec3 back, int count, float r, float g, float b) {
    if (GunParticles.spark == null) {
      return;
    }
    for (int i = 0; i < count; i++) {
      Vec3 v = back.scale(0.12 + level.random.nextDouble() * 0.15).add(jitter(level.random, 0.12));
      engine.add(GlowParticle.spark(level, at, v, r, g, b, GunParticles.spark));
    }
  }

  /** Precision-kill burst: a flash, a ring of embers and sparks, and lingering smoke. */
  static void explosion(Vec3 center, float radius) {
    ClientLevel level = Minecraft.getInstance().level;
    if (level == null) {
      return;
    }
    ParticleEngine engine = engine();
    RandomSource random = level.random;
    float scale = Math.max(0.5F, radius / 3.5F);
    if (GunParticles.flash != null) {
      engine.add(GlowParticle.flash(level, center, 1.8F * scale, 1.0F, 0.7F, 0.3F, GunParticles.flash));
    }
    if (GunParticles.ember != null) {
      for (int i = 0; i < 36; i++) {
        Vec3 v = randomUnit(random).scale((0.15 + random.nextDouble() * 0.25) * scale);
        engine.add(GlowParticle.ember(level, center, v, 1.0F, 0.45F + random.nextFloat() * 0.3F, 0.12F, GunParticles.ember));
      }
    }
    if (GunParticles.spark != null) {
      for (int i = 0; i < 24; i++) {
        Vec3 v = randomUnit(random).scale((0.35 + random.nextDouble() * 0.35) * scale);
        engine.add(GlowParticle.spark(level, center, v, 1.0F, 0.85F, 0.5F, GunParticles.spark));
      }
    }
    if (GunParticles.smoke != null) {
      for (int i = 0; i < 10; i++) {
        Vec3 v = randomUnit(random).scale(0.04 * scale).add(0, 0.02, 0);
        engine.add(new GunSmokeParticle(level, center.add(randomUnit(random).scale(0.4 * scale)), v, 0.5F * scale, 0.45F, GunParticles.smoke));
      }
    }
  }

  private static ParticleEngine engine() {
    return Minecraft.getInstance().particleEngine;
  }

  private static Vec3 jitter(RandomSource random, double amount) {
    return new Vec3(
        (random.nextDouble() - 0.5) * 2.0 * amount,
        (random.nextDouble() - 0.5) * 2.0 * amount,
        (random.nextDouble() - 0.5) * 2.0 * amount);
  }

  private static Vec3 randomUnit(RandomSource random) {
    double z = random.nextDouble() * 2.0 - 1.0;
    double a = random.nextDouble() * Math.PI * 2.0;
    double r = Math.sqrt(1.0 - z * z);
    return new Vec3(r * Math.cos(a), z, r * Math.sin(a));
  }
}
