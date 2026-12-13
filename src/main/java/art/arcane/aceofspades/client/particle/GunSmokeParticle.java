package art.arcane.aceofspades.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Soft grey puff that grows, drifts up and fades. Lit by the world, unlike the glow particles. */
public final class GunSmokeParticle extends TextureSheetParticle {
  private final float startSize;
  private final float startAlpha;

  public GunSmokeParticle(ClientLevel level, Vec3 pos, Vec3 velocity, float size, float alpha, SpriteSet sprites) {
    super(level, pos.x, pos.y, pos.z);
    this.xd = velocity.x;
    this.yd = velocity.y;
    this.zd = velocity.z;
    this.lifetime = 25 + level.random.nextInt(20);
    this.startSize = size;
    this.quadSize = size;
    this.startAlpha = alpha;
    this.alpha = alpha;
    this.gravity = -0.004F;
    this.friction = 0.94F;
    this.hasPhysics = false;
    float grey = 0.75F + level.random.nextFloat() * 0.15F;
    setColor(grey, grey, grey);
    this.roll = this.oRoll = level.random.nextFloat() * Mth.TWO_PI;
    pickSprite(sprites);
  }

  @Override
  public void tick() {
    super.tick();
    float t = Math.min(1.0F, (float) age / lifetime);
    quadSize = startSize * (1.0F + 2.0F * t);
    alpha = startAlpha * (1.0F - t);
    oRoll = roll;
    roll += 0.01F;
  }

  @Override
  public ParticleRenderType getRenderType() {
    return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
  }
}
