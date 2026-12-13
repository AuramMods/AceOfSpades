package art.arcane.aceofspades.network;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** A player started reloading; drives the reload animation and sound on every client. */
public record ReloadS2C(int entity, int ticks) {
  public void encode(FriendlyByteBuf buf) {
    buf.writeVarInt(entity);
    buf.writeVarInt(ticks);
  }

  public static ReloadS2C decode(FriendlyByteBuf buf) {
    return new ReloadS2C(buf.readVarInt(), buf.readVarInt());
  }

  public void handle(Supplier<NetworkEvent.Context> context) {
    DistExecutor.unsafeRunWhenOn(
        Dist.CLIENT, () -> () -> art.arcane.aceofspades.client.ClientPacketHandlers.reload(this));
  }
}
