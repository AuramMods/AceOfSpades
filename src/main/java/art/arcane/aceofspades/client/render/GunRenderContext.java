package art.arcane.aceofspades.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * What the item renderer can't see on its own: which entity is being drawn, and how to turn a
 * point in the current render pose back into world space. Set from render events.
 */
public final class GunRenderContext {
  private static Entity entity;
  private static boolean inLevelPass;
  private static final Matrix4f INVERSE_VIEW = new Matrix4f();
  private static Vec3 cameraPos = Vec3.ZERO;
  private static double worldFov = 70.0;
  private static double handFov = 70.0;

  private GunRenderContext() {}

  public static Entity entity() {
    return entity;
  }

  public static void setEntity(Entity value) {
    entity = value;
  }

  /** Called at the start of the level pass with the camera-rotation-only pose. */
  public static void beginLevel(PoseStack levelPose, Camera camera) {
    INVERSE_VIEW.set(levelPose.last().pose()).invert();
    cameraPos = camera.getPosition();
    inLevelPass = true;
  }

  public static void endLevel() {
    inLevelPass = false;
  }

  public static boolean inLevelPass() {
    return inLevelPass;
  }

  public static void setFov(double fov, boolean world) {
    if (world) {
      worldFov = fov;
    } else {
      handFov = fov;
    }
  }

  /** A point in the level pass's view space (camera-relative, view-rotated) to world space. */
  public static Vec3 levelViewToWorld(Vector3f view) {
    Vector3f p = INVERSE_VIEW.transformPosition(new Vector3f(view));
    return cameraPos.add(p.x, p.y, p.z);
  }

  /**
   * A point drawn in the first-person hand pass to the world point that appears at the same spot on
   * screen. The hand pass uses its own field of view, so x and y are rescaled to the world's.
   */
  public static Vec3 handViewToWorld(Vector3f view, Camera camera) {
    double k =
        Math.tan(Math.toRadians(worldFov) / 2.0) / Math.tan(Math.toRadians(handFov) / 2.0);
    Vector3f forward = camera.getLookVector();
    Vector3f up = camera.getUpVector();
    Vector3f left = camera.getLeftVector();
    double x = view.x * k;
    double y = view.y * k;
    double z = -view.z;
    Vec3 base = camera.getPosition();
    return base.add(
        -left.x * x + up.x * y + forward.x * z,
        -left.y * x + up.y * y + forward.y * z,
        -left.z * x + up.z * y + forward.z * z);
  }
}
