package art.arcane.aceofspades.network;

import art.arcane.aceofspades.AceOfSpades;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public final class Network {
  private static final String VERSION = "1";
  public static final SimpleChannel CHANNEL =
      NetworkRegistry.newSimpleChannel(AceOfSpades.id("main"), () -> VERSION, VERSION::equals, VERSION::equals);

  private Network() {}

  public static void register() {
    int id = 0;
    CHANNEL.messageBuilder(FireC2S.class, id++, NetworkDirection.PLAY_TO_SERVER)
        .encoder(FireC2S::encode).decoder(FireC2S::decode).consumerMainThread(FireC2S::handle).add();
    CHANNEL.messageBuilder(ReloadC2S.class, id++, NetworkDirection.PLAY_TO_SERVER)
        .encoder(ReloadC2S::encode).decoder(ReloadC2S::decode).consumerMainThread(ReloadC2S::handle).add();
    CHANNEL.messageBuilder(ShotS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT)
        .encoder(ShotS2C::encode).decoder(ShotS2C::decode).consumerMainThread(ShotS2C::handle).add();
    CHANNEL.messageBuilder(HitConfirmS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT)
        .encoder(HitConfirmS2C::encode).decoder(HitConfirmS2C::decode).consumerMainThread(HitConfirmS2C::handle).add();
    CHANNEL.messageBuilder(ReloadS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT)
        .encoder(ReloadS2C::encode).decoder(ReloadS2C::decode).consumerMainThread(ReloadS2C::handle).add();
    CHANNEL.messageBuilder(ExplosionS2C.class, id++, NetworkDirection.PLAY_TO_CLIENT)
        .encoder(ExplosionS2C::encode).decoder(ExplosionS2C::decode).consumerMainThread(ExplosionS2C::handle).add();
  }
}
