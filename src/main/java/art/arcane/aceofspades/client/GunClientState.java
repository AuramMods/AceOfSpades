package art.arcane.aceofspades.client;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;

/**
 * Client-side presentation state per entity: which animation clip is playing, when it last fired
 * (for the muzzle flash) and where its muzzle was last drawn (so tracers start at the gun). Time is
 * measured in client ticks plus the frame's partial tick, and stops while the game is paused.
 */
public final class GunClientState {
  private static final Map<Integer, EntityAnim> ANIMS = new HashMap<>();
  private static final Map<Integer, Muzzle> MUZZLES = new HashMap<>();
  /** A recorded muzzle point is trusted for this many frames. */
  private static final int MUZZLE_FRAMES = 6;
  /** Recorded points further than this from the entity's eye are discarded as bogus. */
  private static final double MUZZLE_MAX_DISTANCE = 4.0;

  private static long ticks;
  private static long frames;

  private GunClientState() {}

  public static final class EntityAnim {
    public String clip;
    public double clipStart = -1.0E9;
    public double lastShot = -1.0E9;
    public boolean lastShotEmpowered;
    public float flashRoll;
    public Item lastItem;
  }

  private record Muzzle(Vec3 offsetFromEye, long frame) {}

  public static double now() {
    return ticks + Minecraft.getInstance().getFrameTime();
  }

  public static long ticks() {
    return ticks;
  }

  static void tick() {
    ticks++;
  }

  static void frame() {
    frames++;
  }

  public static EntityAnim anim(int entityId) {
    return ANIMS.computeIfAbsent(entityId, id -> new EntityAnim());
  }

  public static EntityAnim peek(int entityId) {
    return ANIMS.get(entityId);
  }

  public static void play(int entityId, String clip) {
    EntityAnim anim = anim(entityId);
    anim.clip = clip;
    anim.clipStart = now();
  }

  /** True while {@code clip} is the active clip and started less than {@code seconds} ago. */
  public static boolean isPlaying(int entityId, String clip, double seconds) {
    EntityAnim anim = ANIMS.get(entityId);
    return anim != null && clip.equals(anim.clip) && now() - anim.clipStart < seconds * 20.0;
  }

  public static void stop(int entityId, String clip) {
    EntityAnim anim = ANIMS.get(entityId);
    if (anim != null && clip.equals(anim.clip)) {
      anim.clip = null;
    }
  }

  public static void shot(int entityId, boolean empowered) {
    EntityAnim anim = anim(entityId);
    anim.lastShot = now();
    anim.lastShotEmpowered = empowered;
    anim.flashRoll = (float) (Math.random() * Math.PI * 2.0);
    anim.clip = "fire";
    anim.clipStart = anim.lastShot;
  }

  public static void recordMuzzle(Entity entity, Vec3 world, float partialTick) {
    Vec3 offset = world.subtract(entity.getEyePosition(partialTick));
    if (offset.lengthSqr() <= MUZZLE_MAX_DISTANCE * MUZZLE_MAX_DISTANCE) {
      MUZZLES.put(entity.getId(), new Muzzle(offset, frames));
    }
  }

  /** World position of the entity's muzzle: the last drawn point if fresh, else an estimate. */
  public static Vec3 muzzle(Entity entity, float partialTick) {
    Muzzle muzzle = MUZZLES.get(entity.getId());
    Vec3 eye = entity.getEyePosition(partialTick);
    if (muzzle != null && frames - muzzle.frame <= MUZZLE_FRAMES) {
      return eye.add(muzzle.offsetFromEye);
    }
    return estimateMuzzle(entity, partialTick);
  }

  /** Roughly where a gun held out along the look direction ends: shoulder plus arm plus barrel. */
  static Vec3 estimateMuzzle(Entity entity, float partialTick) {
    Vec3 eye = entity.getEyePosition(partialTick);
    Vec3 look = entity.getViewVector(partialTick);
    float bodyYaw =
        entity instanceof LivingEntity living
            ? Mth.lerp(partialTick, living.yBodyRotO, living.yBodyRot)
            : entity.getViewYRot(partialTick);
    double yaw = Math.toRadians(bodyYaw);
    Vec3 right = new Vec3(-Math.cos(yaw), 0.0, -Math.sin(yaw));
    if (entity instanceof LivingEntity living && living.getMainArm() == HumanoidArm.LEFT) {
      right = right.scale(-1.0);
    }
    return eye.add(0.0, -0.3, 0.0).add(right.scale(0.3)).add(look.scale(0.9));
  }

  public static void clear() {
    ANIMS.clear();
    MUZZLES.clear();
  }
}
