package art.arcane.aceofspades.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Fullbright billboard used for sparks, embers and flashes. */
public final class GlowParticle extends TextureSheetParticle {
  private final SpriteSet sprites;
  private final float startSize;
  private final float endSize;
  private final boolean flicker;

  private GlowParticle(
      ClientLevel level, Vec3 pos, Vec3 velocity, SpriteSet sprites, int lifetime,
      float startSize, float endSize, float gravity, float friction, boolean flicker) {
    super(level, pos.x, pos.y, pos.z);
    this.sprites = sprites;
    this.xd = velocity.x;
    this.yd = velocity.y;
    this.zd = velocity.z;
    this.lifetime = lifetime;
    this.startSize = startSize;
    this.endSize = endSize;
    this.quadSize = startSize;
    this.gravity = gravity;
    this.friction = friction;
    this.flicker = flicker;
    this.hasPhysics = gravity > 0;
    setSpriteFromAge(sprites);
  }

  public static GlowParticle spark(ClientLevel level, Vec3 pos, Vec3 velocity, float r, float g, float b, SpriteSet sprites) {
    GlowParticle p = new GlowParticle(level, pos, velocity, sprites, 5 + level.random.nextInt(5), 0.035F, 0.01F, 0.9F, 0.86F, false);
    p.setColor(r, g, b);
    return p;
  }

  public static GlowParticle ember(ClientLevel level, Vec3 pos, Vec3 velocity, float r, float g, float b, SpriteSet sprites) {
    GlowParticle p = new GlowParticle(level, pos, velocity, sprites, 18 + level.random.nextInt(18), 0.06F, 0.0F, -0.01F, 0.9F, true);
    p.setColor(r, g, b);
    return p;
  }

  public static GlowParticle flash(ClientLevel level, Vec3 pos, float size, float r, float g, float b, SpriteSet sprites) {
    GlowParticle p = new GlowParticle(level, pos, Vec3.ZERO, sprites, 3, size * 0.6F, size, 0.0F, 1.0F, false);
    p.setColor(r, g, b);
    p.roll = p.oRoll = level.random.nextFloat() * Mth.TWO_PI;
    return p;
  }

  @Override
  public void tick() {
    super.tick();
    setSpriteFromAge(sprites);
    float t = Math.min(1.0F, (float) age / lifetime);
    quadSize = Mth.lerp(t, startSize, endSize);
    alpha = 1.0F - t * t;
    if (flicker && random.nextInt(4) == 0) {
      alpha *= 0.5F;
    }
  }

  @Override
  protected int getLightColor(float partialTick) {
    return LightTexture.FULL_BRIGHT;
  }

  @Override
  public ParticleRenderType getRenderType() {
    return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
  }
}
