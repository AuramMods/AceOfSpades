package art.arcane.aceofspades.network;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** Another player fired: where from, where each pellet ended and what it hit. */
public record ShotS2C(int shooter, Vec3 origin, List<Trace> traces, boolean empowered) {
  public static final byte KIND_MISS = 0;
  public static final byte KIND_BLOCK = 1;
  public static final byte KIND_ENTITY = 2;
  public static final byte KIND_PRECISION = 3;

  public record Trace(Vec3 end, byte kind) {}

  public void encode(FriendlyByteBuf buf) {
    buf.writeVarInt(shooter);
    writeVec(buf, origin);
    buf.writeVarInt(traces.size());
    for (Trace trace : traces) {
      writeVec(buf, trace.end);
      buf.writeByte(trace.kind);
    }
    buf.writeBoolean(empowered);
  }

  public static ShotS2C decode(FriendlyByteBuf buf) {
    int shooter = buf.readVarInt();
    Vec3 origin = readVec(buf);
    int count = Math.min(buf.readVarInt(), 64);
    List<Trace> traces = new ArrayList<>(count);
    for (int i = 0; i < count; i++) {
      traces.add(new Trace(readVec(buf), buf.readByte()));
    }
    return new ShotS2C(shooter, origin, traces, buf.readBoolean());
  }

  public void handle(Supplier<NetworkEvent.Context> context) {
    DistExecutor.unsafeRunWhenOn(
        Dist.CLIENT, () -> () -> art.arcane.aceofspades.client.ClientPacketHandlers.shot(this));
  }

  static void writeVec(FriendlyByteBuf buf, Vec3 vec) {
    buf.writeDouble(vec.x);
    buf.writeDouble(vec.y);
    buf.writeDouble(vec.z);
  }

  static Vec3 readVec(FriendlyByteBuf buf) {
    return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
  }
}
