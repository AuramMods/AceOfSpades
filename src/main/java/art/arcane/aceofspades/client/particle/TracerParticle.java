package art.arcane.aceofspades.client.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.phys.Vec3;

/**
 * A bright streak that races from the muzzle to the hit point. Drawn as a camera-facing ribbon
 * between its head and tail; the head moves {@link #SPEED} blocks per tick.
 */
public final class TracerParticle extends Particle {
  private static final double SPEED = 24.0;
  private static final double STREAK = 7.0;
  private static final int FADE_TICKS = 2;

  private final Vec3 start;
  private final Vec3 dir;
  private final double length;
  private final float width;
  private final TextureAtlasSprite sprite;

  public TracerParticle(ClientLevel level, Vec3 from, Vec3 to, float r, float g, float b, float width, SpriteSet sprites) {
    super(level, from.x, from.y, from.z);
    this.start = from;
    Vec3 delta = to.subtract(from);
    this.length = delta.length();
    this.dir = length > 1.0E-6 ? delta.scale(1.0 / length) : new Vec3(0, 0, 1);
    this.width = width;
    this.sprite = sprites.get(0, 1);
    this.lifetime = (int) Math.ceil(length / SPEED) + FADE_TICKS;
    this.hasPhysics = false;
    this.gravity = 0.0F;
    setColor(r, g, b);
  }

  @Override
  public void tick() {
    if (age++ >= lifetime) {
      remove();
    }
  }

  @Override
  public boolean shouldCull() {
    return false;
  }

  @Override
  public void render(VertexConsumer consumer, Camera camera, float partialTick) {
    double t = age + partialTick;
    double head = Math.min(length, t * SPEED);
    double tail = Math.max(0.0, head - STREAK);
    if (tail >= length - 1.0E-3) {
      return;
    }
    double arrive = length / SPEED;
    float fade = t <= arrive ? 1.0F : (float) Math.max(0.0, 1.0 - (t - arrive) / FADE_TICKS);
    if (fade <= 0) {
      return;
    }
    Vec3 cam = camera.getPosition();
    Vec3 h = start.add(dir.scale(head)).subtract(cam);
    Vec3 tl = start.add(dir.scale(tail)).subtract(cam);
    Vec3 mid = h.add(tl).scale(0.5);
    Vec3 side = dir.cross(mid);
    if (side.lengthSqr() < 1.0E-8) {
      side = dir.cross(new Vec3(0, 1, 0));
      if (side.lengthSqr() < 1.0E-8) {
        side = new Vec3(1, 0, 0);
      }
    }
    side = side.normalize().scale(width * 0.5);
    float u0 = sprite.getU0();
    float u1 = sprite.getU1();
    float v0 = sprite.getV0();
    float v1 = sprite.getV1();
    float a = alpha * fade;
    int light = LightTexture.FULL_BRIGHT;
    vertex(consumer, tl.subtract(side), u0, v1, a, light);
    vertex(consumer, tl.add(side), u0, v0, a, light);
    vertex(consumer, h.add(side), u1, v0, a, light);
    vertex(consumer, h.subtract(side), u1, v1, a, light);
    vertex(consumer, h.subtract(side), u1, v1, a, light);
    vertex(consumer, h.add(side), u1, v0, a, light);
    vertex(consumer, tl.add(side), u0, v0, a, light);
    vertex(consumer, tl.subtract(side), u0, v1, a, light);
  }

  private void vertex(VertexConsumer consumer, Vec3 p, float u, float v, float a, int light) {
    consumer.vertex(p.x, p.y, p.z).uv(u, v).color(rCol, gCol, bCol, a).uv2(light).endVertex();
  }

  @Override
  public ParticleRenderType getRenderType() {
    return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
  }
}
