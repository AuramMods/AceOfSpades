package art.arcane.aceofspades.gun;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/** Pure shot math, kept free of world state so it can be unit tested. */
public final class Ballistics {
  private Ballistics() {}

  /** Damage multiplier for distance: 1 up to start, linear down to minScale at end. */
  public static float falloff(GunDefinition def, double distance) {
    if (distance <= def.falloffStart()) {
      return 1.0F;
    }
    if (distance >= def.falloffEnd() || def.falloffEnd() <= def.falloffStart()) {
      return def.falloffMinScale();
    }
    float t = (float) ((distance - def.falloffStart()) / (def.falloffEnd() - def.falloffStart()));
    return Mth.lerp(t, 1.0F, def.falloffMinScale());
  }

  /**
   * A hit counts as precision when it lands in the top band of the target: from eye height minus a
   * head half-height that scales with the target's size (0.25 blocks for a standing player).
   */
  public static boolean isPrecision(double hitY, double eyeY, float bbHeight) {
    double headHalf = Math.max(0.2, bbHeight * 0.14);
    return hitY >= eyeY - headHalf;
  }

  /** Random direction inside a cone of {@code spreadDegrees} around {@code dir}. */
  public static Vec3 spread(Vec3 dir, float spreadDegrees, RandomSource random) {
    if (spreadDegrees <= 0.0F) {
      return dir;
    }
    double angle = Math.toRadians(spreadDegrees) * Math.sqrt(random.nextDouble());
    double roll = random.nextDouble() * Math.PI * 2.0;
    Vec3 up = Math.abs(dir.y) > 0.99 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
    Vec3 right = dir.cross(up).normalize();
    Vec3 realUp = right.cross(dir).normalize();
    Vec3 offset = right.scale(Math.cos(roll)).add(realUp.scale(Math.sin(roll)));
    return dir.scale(Math.cos(angle)).add(offset.scale(Math.sin(angle))).normalize();
  }

  /** Angle in degrees between two unit vectors. */
  public static double angleBetween(Vec3 a, Vec3 b) {
    return Math.toDegrees(Math.acos(Mth.clamp(a.dot(b), -1.0, 1.0)));
  }
}
