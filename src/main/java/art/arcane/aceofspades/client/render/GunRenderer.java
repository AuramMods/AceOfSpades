package art.arcane.aceofspades.client.render;

import art.arcane.aceofspades.client.GunClientState;
import art.arcane.aceofspades.gun.GunItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Draws a gun from its part models. Parts are posed by the active animation clip (bones match part
 * names, plus an optional {@code root} bone for the whole gun), and the muzzle flash is drawn at the
 * {@code muzzle} attachment. Uses vanilla render types so shader packs treat it like any item.
 */
public final class GunRenderer extends BlockEntityWithoutLevelRenderer {
  private static GunRenderer instance;

  private final GunAnimationSet.BonePose bone = new GunAnimationSet.BonePose();

  private GunRenderer() {
    super(
        Minecraft.getInstance().getBlockEntityRenderDispatcher(),
        Minecraft.getInstance().getEntityModels());
  }

  public static GunRenderer get() {
    if (instance == null) {
      instance = new GunRenderer();
    }
    return instance;
  }

  @Override
  public void renderByItem(
      ItemStack stack,
      ItemDisplayContext context,
      PoseStack pose,
      MultiBufferSource buffers,
      int light,
      int overlay) {
    if (!(stack.getItem() instanceof GunItem gun)) {
      return;
    }
    String gunId = gun.def().id();
    GunPresentation presentation = GunAssets.presentation(gunId);
    if (presentation == null) {
      return;
    }
    Minecraft mc = Minecraft.getInstance();
    ItemRenderer items = mc.getItemRenderer();

    if (context == ItemDisplayContext.GUI) {
      BakedModel icon = GunAssets.model(presentation.icon());
      items.renderModelLists(
          icon,
          stack,
          light,
          overlay,
          pose,
          ItemRenderer.getFoilBufferDirect(buffers, Sheets.cutoutBlockSheet(), true, stack.hasFoil()));
      return;
    }

    boolean firstPerson = context.firstPerson();
    Entity entity;
    if (firstPerson) {
      // The first-person renderer keeps its own copy of the held stack between equips, so match
      // by hand rather than by stack identity.
      boolean rightHand = context == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
      entity = mc.player != null && rightHand == (mc.player.getMainArm() == HumanoidArm.RIGHT) ? mc.player : null;
    } else {
      entity = GunRenderContext.entity();
      if (entity != null && !isHeldBy(entity, stack)) {
        entity = null;
      }
    }
    GunClientState.EntityAnim anim = entity == null ? null : GunClientState.peek(entity.getId());
    double now = GunClientState.now();

    GunAnimationSet.Clip clip = null;
    float clipTime = 0.0F;
    GunAnimationSet animations = GunAssets.animations(gunId);
    if (anim != null && anim.clip != null) {
      clip = animations.clip(anim.clip);
      clipTime = (float) ((now - anim.clipStart) / 20.0);
      if (clip != null && !clip.loop() && clipTime > clip.length()) {
        clip = null;
      }
    }
    if (clip == null && anim != null) {
      clip = animations.clip("idle");
      clipTime = (float) (now / 20.0);
    }

    pose.pushPose();
    pose.translate(0.5F, 0.5F, 0.5F);
    if (clip != null) {
      applyBone(pose, clip, "root", clipTime, new Vector3f());
    }

    VertexConsumer solid =
        ItemRenderer.getFoilBufferDirect(buffers, Sheets.cutoutBlockSheet(), true, stack.hasFoil());
    Map<String, GunPresentation.Part> byName = new HashMap<>();
    for (GunPresentation.Part part : presentation.parts()) {
      byName.put(part.name(), part);
    }
    for (GunPresentation.Part part : presentation.parts()) {
      pose.pushPose();
      applyChain(pose, part, byName, clip, clipTime, 0);
      items.renderModelLists(
          GunAssets.model(part.model()),
          stack,
          part.fullbright() ? LightTexture.FULL_BRIGHT : light,
          overlay,
          pose,
          solid);
      pose.popPose();
    }

    Vector3f muzzle = presentation.attachment("muzzle");
    if (entity != null) {
      recordMuzzle(entity, pose, muzzle, firstPerson, mc);
      if (anim != null) {
        double age = now - anim.lastShot;
        GunPresentation.MuzzleFlash flash = presentation.muzzleFlash();
        if (age >= 0 && age < flash.ticks()) {
          renderFlash(pose, buffers, flash, muzzle, anim, (float) (age / flash.ticks()));
        }
      }
    }
    pose.popPose();
  }

  private static boolean isHeldBy(Entity entity, ItemStack stack) {
    return entity instanceof LivingEntity living
        && (living.getMainHandItem() == stack || living.getOffhandItem() == stack);
  }

  private void applyChain(
      PoseStack pose,
      GunPresentation.Part part,
      Map<String, GunPresentation.Part> byName,
      GunAnimationSet.Clip clip,
      float time,
      int depth) {
    if (part.parent() != null && depth < 16) {
      GunPresentation.Part parent = byName.get(part.parent());
      if (parent != null) {
        applyChain(pose, parent, byName, clip, time, depth + 1);
      }
    }
    if (clip != null) {
      applyBone(pose, clip, part.name(), time, part.pivot());
    }
  }

  private void applyBone(PoseStack pose, GunAnimationSet.Clip clip, String name, float time, Vector3f pivot) {
    if (!clip.sample(name, time, bone)) {
      return;
    }
    pose.translate(pivot.x + bone.position.x / 16.0F, pivot.y + bone.position.y / 16.0F, pivot.z + bone.position.z / 16.0F);
    if (bone.rotation.z != 0 || bone.rotation.y != 0 || bone.rotation.x != 0) {
      pose.mulPose(
          new Quaternionf()
              .rotationZYX(
                  (float) Math.toRadians(bone.rotation.z),
                  (float) Math.toRadians(bone.rotation.y),
                  (float) Math.toRadians(bone.rotation.x)));
    }
    if (bone.scale.x != 1 || bone.scale.y != 1 || bone.scale.z != 1) {
      pose.scale(bone.scale.x, bone.scale.y, bone.scale.z);
    }
    pose.translate(-pivot.x, -pivot.y, -pivot.z);
  }

  private static void recordMuzzle(Entity entity, PoseStack pose, Vector3f muzzle, boolean firstPerson, Minecraft mc) {
    Vector3f view = pose.last().pose().transformPosition(new Vector3f(muzzle));
    float partial = mc.getFrameTime();
    if (firstPerson) {
      if (entity == mc.player && mc.options.getCameraType().isFirstPerson()) {
        GunClientState.recordMuzzle(
            entity, GunRenderContext.handViewToWorld(view, mc.gameRenderer.getMainCamera()), partial);
      }
    } else if (GunRenderContext.inLevelPass()) {
      GunClientState.recordMuzzle(entity, GunRenderContext.levelViewToWorld(view), partial);
    }
  }

  /** Three crossed additive quads: one facing forward, two along the barrel. */
  private static void renderFlash(
      PoseStack pose,
      MultiBufferSource buffers,
      GunPresentation.MuzzleFlash flash,
      Vector3f muzzle,
      GunClientState.EntityAnim anim,
      float progress) {
    float fade = 1.0F - progress;
    float r = 1.0F;
    float g = anim.lastShotEmpowered ? 0.55F : 0.82F;
    float b = anim.lastShotEmpowered ? 0.2F : 0.5F;
    float size = flash.size() * (0.8F + 0.4F * progress);
    VertexConsumer vc = buffers.getBuffer(RenderType.eyes(flash.texture()));
    pose.pushPose();
    pose.translate(muzzle.x, muzzle.y, muzzle.z);
    pose.mulPose(Axis.ZP.rotation(anim.flashRoll));
    Matrix4f m = pose.last().pose();
    Matrix3f n = pose.last().normal();
    float cr = r * fade;
    float cg = g * fade;
    float cb = b * fade;
    float h = size * 0.5F;
    float len = size * 1.6F;
    float w = size * 0.35F;
    // Front burst, left half of the texture.
    quad(vc, m, n, -h, -h, -0.02F, h, -h, -0.02F, h, h, -0.02F, -h, h, -0.02F, 0.0F, 0.5F, cr, cg, cb);
    // Side plumes, right half of the texture, stretching forward along -Z.
    quad(vc, m, n, -w, 0, 0, w, 0, 0, w, 0, -len, -w, 0, -len, 0.5F, 1.0F, cr, cg, cb);
    quad(vc, m, n, 0, -w, 0, 0, w, 0, 0, w, -len, 0, -w, -len, 0.5F, 1.0F, cr, cg, cb);
    pose.popPose();
  }

  private static void quad(
      VertexConsumer vc, Matrix4f m, Matrix3f n,
      float x0, float y0, float z0, float x1, float y1, float z1,
      float x2, float y2, float z2, float x3, float y3, float z3,
      float u0, float u1, float r, float g, float b) {
    vertex(vc, m, n, x0, y0, z0, u0, 1, r, g, b);
    vertex(vc, m, n, x1, y1, z1, u1, 1, r, g, b);
    vertex(vc, m, n, x2, y2, z2, u1, 0, r, g, b);
    vertex(vc, m, n, x3, y3, z3, u0, 0, r, g, b);
    vertex(vc, m, n, x3, y3, z3, u0, 0, r, g, b);
    vertex(vc, m, n, x2, y2, z2, u1, 0, r, g, b);
    vertex(vc, m, n, x1, y1, z1, u1, 1, r, g, b);
    vertex(vc, m, n, x0, y0, z0, u0, 1, r, g, b);
  }

  private static void vertex(
      VertexConsumer vc, Matrix4f m, Matrix3f n, float x, float y, float z, float u, float v, float r, float g, float b) {
    vc.vertex(m, x, y, z)
        .color(r, g, b, 1.0F)
        .uv(u, v)
        .overlayCoords(OverlayTexture.NO_OVERLAY)
        .uv2(LightTexture.FULL_BRIGHT)
        .normal(n, 0.0F, 0.0F, 1.0F)
        .endVertex();
  }
}
