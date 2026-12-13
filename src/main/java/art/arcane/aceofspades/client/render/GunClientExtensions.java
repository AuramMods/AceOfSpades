package art.arcane.aceofspades.client.render;

import art.arcane.aceofspades.client.ClientGunController;
import art.arcane.aceofspades.gun.GunItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Hooks a gun into item rendering: custom renderer, first-person placement and third-person arms. */
public final class GunClientExtensions implements IClientItemExtensions {
  /** Both arms raised along the look direction, the off arm angled in to support the grip. */
  public static final HumanoidModel.ArmPose AIM_POSE =
      HumanoidModel.ArmPose.create(
          "ACEOFSPADES_GUN",
          true,
          (model, entity, arm) -> {
            float pitch = model.head.xRot;
            float yaw = model.head.yRot;
            boolean right = arm == HumanoidArm.RIGHT;
            var main = right ? model.rightArm : model.leftArm;
            var off = right ? model.leftArm : model.rightArm;
            main.xRot = -Mth.HALF_PI + pitch;
            main.yRot = yaw;
            main.zRot = 0.0F;
            off.xRot = -Mth.HALF_PI + pitch + 0.1F;
            off.yRot = yaw + (right ? 0.55F : -0.55F);
            off.zRot = 0.0F;
          });

  @Override
  public BlockEntityWithoutLevelRenderer getCustomRenderer() {
    return GunRenderer.get();
  }

  @Override
  public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
    return hand == InteractionHand.MAIN_HAND ? AIM_POSE : HumanoidModel.ArmPose.ITEM;
  }

  /**
   * Sets the whole camera-space placement. Hip and aim poses come from the presentation; the aim
   * pose is solved so the {@code sight} attachment sits on the view axis.
   */
  @Override
  public boolean applyForgeHandTransform(
      PoseStack pose,
      LocalPlayer player,
      HumanoidArm arm,
      ItemStack stack,
      float partialTick,
      float equipProcess,
      float swingProcess) {
    if (!(stack.getItem() instanceof GunItem gun)) {
      return false;
    }
    GunPresentation presentation = GunAssets.presentation(gun.def().id());
    if (presentation == null) {
      return false;
    }
    GunPresentation.FirstPerson fp = presentation.firstPerson();
    boolean main = arm == player.getMainArm();
    float ads = main ? smooth(ClientGunController.adsProgress(partialTick)) : 0.0F;

    Vector3f adsTranslation =
        new Vector3f(presentation.attachment("sight"))
            .mul(fp.adsScale())
            .rotate(fp.adsRotation())
            .negate()
            .add(0.0F, 0.0F, -fp.adsDistance());
    Vector3f translation = new Vector3f(fp.hip().translation()).lerp(adsTranslation, ads);
    Quaternionf rotation = new Quaternionf(fp.hip().rotation()).slerp(fp.adsRotation(), ads);
    float scale = Mth.lerp(ads, fp.hip().scale(), fp.adsScale());
    if (arm == HumanoidArm.LEFT) {
      translation.x = -translation.x;
      rotation.set(rotation.x, -rotation.y, -rotation.z, rotation.w);
    }

    pose.translate(translation.x, translation.y - 0.6F * equipProcess, translation.z);
    pose.mulPose(rotation);
    if (main) {
      float kick = ClientGunController.kick(partialTick, fp.kickSeconds());
      pose.translate(0.0F, 0.0F, fp.kickBack() * kick * (1.0F - 0.5F * ads));
      pose.mulPose(Axis.XP.rotationDegrees(fp.kickPitch() * kick * (1.0F - 0.4F * ads)));
    }
    pose.scale(scale, scale, scale);
    return true;
  }

  private static float smooth(float t) {
    return t * t * (3.0F - 2.0F * t);
  }
}
