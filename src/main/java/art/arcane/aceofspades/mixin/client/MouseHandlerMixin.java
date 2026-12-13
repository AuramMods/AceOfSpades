package art.arcane.aceofspades.mixin.client;

import art.arcane.aceofspades.client.ClientGunController;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Scales mouse look while aiming down sights so zooming in doesn't make aim twitchy. Uses
 * {@code @ModifyArg} rather than a redirect so it stacks with the many other mods that touch
 * {@code turnPlayer}; if another mod has replaced the call, this quietly does nothing.
 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
  @ModifyArg(
      method = "turnPlayer",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"),
      index = 0,
      require = 0)
  private double aceofspades$scaleYaw(double yaw) {
    return yaw * ClientGunController.sensitivityScale();
  }

  @ModifyArg(
      method = "turnPlayer",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"),
      index = 1,
      require = 0)
  private double aceofspades$scalePitch(double pitch) {
    return pitch * ClientGunController.sensitivityScale();
  }
}
