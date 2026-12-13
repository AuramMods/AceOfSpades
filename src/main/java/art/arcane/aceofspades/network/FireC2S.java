package art.arcane.aceofspades.network;

import art.arcane.aceofspades.gun.HitscanService;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** The client fired. Carries its view angles at the moment of the shot and whether it was aiming. */
public record FireC2S(float yaw, float pitch, boolean aiming) {
  public void encode(FriendlyByteBuf buf) {
    buf.writeFloat(yaw);
    buf.writeFloat(pitch);
    buf.writeBoolean(aiming);
  }

  public static FireC2S decode(FriendlyByteBuf buf) {
    return new FireC2S(buf.readFloat(), buf.readFloat(), buf.readBoolean());
  }

  public void handle(Supplier<NetworkEvent.Context> context) {
    ServerPlayer player = context.get().getSender();
    if (player != null && Float.isFinite(yaw) && Float.isFinite(pitch)) {
      HitscanService.handleFire(player, yaw, pitch, aiming);
    }
  }
}
