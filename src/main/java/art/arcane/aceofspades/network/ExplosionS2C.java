package art.arcane.aceofspades.network;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** Visual-only blast effect; damage was already applied on the server. */
public record ExplosionS2C(Vec3 center, float radius) {
  public void encode(FriendlyByteBuf buf) {
    ShotS2C.writeVec(buf, center);
    buf.writeFloat(radius);
  }

  public static ExplosionS2C decode(FriendlyByteBuf buf) {
    return new ExplosionS2C(ShotS2C.readVec(buf), buf.readFloat());
  }

  public void handle(Supplier<NetworkEvent.Context> context) {
    DistExecutor.unsafeRunWhenOn(
        Dist.CLIENT, () -> () -> art.arcane.aceofspades.client.ClientPacketHandlers.explosion(this));
  }
}
