package art.arcane.aceofspades.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** Per-player client options, stored in {@code config/aceofspades-client.toml}. */
public final class ClientConfig {
  public static final ForgeConfigSpec SPEC;
  public static final ForgeConfigSpec.BooleanValue SWAP_MOUSE_BUTTONS;
  public static final ForgeConfigSpec.DoubleValue ADS_SENSITIVITY;
  public static final ForgeConfigSpec.DoubleValue RECOIL_SCALE;
  public static final ForgeConfigSpec.BooleanValue HIT_SOUNDS;
  public static final ForgeConfigSpec.BooleanValue AMMO_HUD;

  static {
    ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
    SWAP_MOUSE_BUTTONS =
        builder
            .comment("false: use (right click) fires and attack (left click) aims. true: the reverse.")
            .define("swapMouseButtons", false);
    ADS_SENSITIVITY =
        builder
            .comment(
                "Mouse sensitivity while aiming, relative to what keeps on-screen motion the same as hip fire.")
            .defineInRange("adsSensitivity", 1.0, 0.1, 3.0);
    RECOIL_SCALE =
        builder.comment("Multiplier on camera recoil.").defineInRange("recoilScale", 1.0, 0.0, 3.0);
    HIT_SOUNDS = builder.comment("Play hit and kill confirmation sounds.").define("hitSounds", true);
    AMMO_HUD = builder.comment("Show the magazine counter next to the hotbar.").define("ammoHud", true);
    SPEC = builder.build();
  }

  private ClientConfig() {}
}
