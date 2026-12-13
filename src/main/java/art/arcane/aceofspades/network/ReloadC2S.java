package art.arcane.aceofspades.network;

import art.arcane.aceofspades.gun.HitscanService;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public record ReloadC2S() {
  public void encode(FriendlyByteBuf buf) {}

  public static ReloadC2S decode(FriendlyByteBuf buf) {
    return new ReloadC2S();
  }

  public void handle(Supplier<NetworkEvent.Context> context) {
    ServerPlayer player = context.get().getSender();
    if (player != null) {
      HitscanService.handleReload(player);
    }
  }
}
