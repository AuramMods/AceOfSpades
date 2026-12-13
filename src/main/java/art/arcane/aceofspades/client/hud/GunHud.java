package art.arcane.aceofspades.client.hud;

import art.arcane.aceofspades.client.ClientGunController;
import art.arcane.aceofspades.client.GunClientState;
import art.arcane.aceofspades.config.ClientConfig;
import art.arcane.aceofspades.gun.AmmoSource;
import art.arcane.aceofspades.gun.GunDefinition;
import art.arcane.aceofspades.gun.GunItem;
import art.arcane.aceofspades.gun.GunState;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.client.gui.overlay.ForgeGui;

/** Hit markers, the reload bar and the magazine counter beside the hotbar. */
public final class GunHud {
  private static final int MARKER_TICKS = 7;
  private static double hitTime = -1.0E9;
  private static boolean hitPrecision;
  private static boolean hitKill;

  private GunHud() {}

  public static void onHit(boolean precision, boolean kill) {
    double now = GunClientState.now();
    boolean recent = now - hitTime < MARKER_TICKS;
    hitTime = now;
    hitPrecision = precision || (recent && hitPrecision);
    hitKill = kill || (recent && hitKill);
  }

  public static void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int width, int height) {
    Minecraft mc = Minecraft.getInstance();
    LocalPlayer player = mc.player;
    if (player == null || mc.options.hideGui) {
      return;
    }
    GunItem gun = ClientGunController.heldGun(player);
    int cx = width / 2;
    int cy = height / 2;
    renderHitMarker(graphics, cx, cy);
    if (gun == null) {
      return;
    }
    ItemStack stack = player.getMainHandItem();
    GunDefinition def = gun.def();
    float reload = ClientGunController.reloadProgress(stack, partialTick);
    if (reload >= 0) {
      int w = 40;
      int x = cx - w / 2;
      int y = cy + 12;
      graphics.fill(x - 1, y - 1, x + w + 1, y + 3, 0x90000000);
      graphics.fill(x, y, x + Math.round(w * reload), y + 2, 0xFFFFD27F);
    }
    if (ClientConfig.AMMO_HUD.get()) {
      renderAmmo(graphics, mc.font, player, stack, def, cx, height);
    }
  }

  private static void renderHitMarker(GuiGraphics graphics, int cx, int cy) {
    double age = GunClientState.now() - hitTime;
    if (age < 0 || age >= MARKER_TICKS) {
      return;
    }
    float t = (float) (age / MARKER_TICKS);
    int alpha = Math.round(255 * (1.0F - t * t));
    int rgb = hitKill ? 0xFF4A3D : hitPrecision ? 0xFFD23F : 0xFFFFFF;
    int color = (alpha << 24) | rgb;
    int gap = 3 + Math.round(2 * t);
    int len = hitKill ? 6 : 4;
    var pose = graphics.pose();
    for (int i = 0; i < 4; i++) {
      pose.pushPose();
      pose.translate(cx + 0.5F, cy + 0.5F, 0.0F);
      pose.mulPose(Axis.ZP.rotationDegrees(45.0F + 90.0F * i));
      graphics.fill(gap, 0, gap + len, 1, color);
      pose.popPose();
    }
  }

  private static void renderAmmo(GuiGraphics graphics, Font font, LocalPlayer player, ItemStack stack, GunDefinition def, int cx, int height) {
    int mag = ClientGunController.effectiveMag(stack, def);
    int reserve = AmmoSource.reserveRounds(player, def);
    boolean empowered = GunState.empowered(stack) > 0;
    int x = cx + 98;
    int y = height - 21;
    int magColor = empowered ? 0xFFFF8A3D : mag == 0 ? 0xFFFF5040 : 0xFFFFFFFF;
    var pose = graphics.pose();
    pose.pushPose();
    pose.translate(x, y, 0.0F);
    pose.scale(1.5F, 1.5F, 1.0F);
    graphics.drawString(font, Integer.toString(mag), 0, 0, magColor, true);
    pose.popPose();
    int magWidth = Math.round(font.width(Integer.toString(mag)) * 1.5F);
    String reserveText = reserve == Integer.MAX_VALUE ? "∞" : Integer.toString(reserve);
    Item ammo = AmmoSource.ammoItem(def);
    int rx = x + magWidth + 4;
    if (ammo != Items.AIR) {
      pose.pushPose();
      pose.translate(rx, y + 2, 0.0F);
      pose.scale(0.5F, 0.5F, 1.0F);
      graphics.renderItem(new ItemStack(ammo), 0, 0);
      pose.popPose();
      rx += 10;
    }
    graphics.drawString(font, reserveText, rx, y + 4, 0xFFB0B0B0, true);
  }
}
