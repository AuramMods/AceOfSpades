package art.arcane.aceofspades.network;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** Tells the shooter their shot landed, for the hit marker and hit sounds. */
public record HitConfirmS2C(boolean precision, boolean kill) {
  public void encode(FriendlyByteBuf buf) {
    buf.writeBoolean(precision);
    buf.writeBoolean(kill);
  }

  public static HitConfirmS2C decode(FriendlyByteBuf buf) {
    return new HitConfirmS2C(buf.readBoolean(), buf.readBoolean());
  }

  public void handle(Supplier<NetworkEvent.Context> context) {
    DistExecutor.unsafeRunWhenOn(
        Dist.CLIENT, () -> () -> art.arcane.aceofspades.client.ClientPacketHandlers.hitConfirm(this));
  }
}
