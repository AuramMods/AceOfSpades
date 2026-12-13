package art.arcane.aceofspades.client;

import art.arcane.aceofspades.AceOfSpades;
import art.arcane.aceofspades.client.render.GunAssets;
import art.arcane.aceofspades.client.render.GunPresentation;
import art.arcane.aceofspades.client.render.GunRenderContext;
import art.arcane.aceofspades.config.ClientConfig;
import art.arcane.aceofspades.gun.AmmoSource;
import art.arcane.aceofspades.gun.GunDefinition;
import art.arcane.aceofspades.gun.GunItem;
import art.arcane.aceofspades.gun.GunState;
import art.arcane.aceofspades.network.FireC2S;
import art.arcane.aceofspades.network.Network;
import art.arcane.aceofspades.network.ReloadC2S;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The local player's side of shooting: reads the fire, aim and reload keys, predicts shots so the
 * gun responds instantly, and drives recoil, aim-down-sights zoom and the reload timer. The server
 * re-checks everything; prediction only covers the gap until it answers.
 */
@Mod.EventBusSubscriber(modid = AceOfSpades.MOD_ID, value = Dist.CLIENT)
public final class ClientGunController {
  /** Semi-auto presses this early still fire when the gun is ready. */
  private static final int BUFFER_TICKS = 3;
  /** Unconfirmed predicted shots are forgotten after this long. */
  private static final int PREDICTION_TIMEOUT = 20;

  private static boolean aiming;
  private static float adsPrev;
  private static float ads;
  private static double nextFireTick;
  private static long bufferedUntil = -1;
  private static long nextDryTick;
  private static int pendingShots;
  private static long pendingSince;
  private static int lastSeenMag = -1;
  private static long localReloadStart = -1;
  private static int localReloadTicks;
  private static double lastShotTime = -1.0E9;
  private static int lastSlot = -1;
  private static Item lastItem;

  private static float recoilPitch;
  private static float recoilYaw;
  private static float recoverPitch;
  private static long recoverAfterNanos;
  private static long lastFrameNanos;

  private ClientGunController() {}

  public static GunItem heldGun(LocalPlayer player) {
    return player != null && player.getMainHandItem().getItem() instanceof GunItem gun ? gun : null;
  }

  private static KeyMapping fireKey() {
    Minecraft mc = Minecraft.getInstance();
    return ClientConfig.SWAP_MOUSE_BUTTONS.get() ? mc.options.keyAttack : mc.options.keyUse;
  }

  private static KeyMapping aimKey() {
    Minecraft mc = Minecraft.getInstance();
    return ClientConfig.SWAP_MOUSE_BUTTONS.get() ? mc.options.keyUse : mc.options.keyAttack;
  }

  public static float adsProgress(float partialTick) {
    return Mth.lerp(partialTick, adsPrev, ads);
  }

  public static boolean isAiming() {
    return aiming;
  }

  /** 0..1 kick curve: snaps up in the first 15% of {@code seconds}, eases back over the rest. */
  public static float kick(float partialTick, float seconds) {
    double t = (GunClientState.now() - lastShotTime) / (seconds * 20.0);
    if (t < 0 || t >= 1) {
      return 0.0F;
    }
    if (t < 0.15) {
      return (float) (t / 0.15);
    }
    double back = 1.0 - (t - 0.15) / 0.85;
    return (float) (back * back);
  }

  /** Mouse sensitivity multiplier, applied by the MouseHandler mixin. */
  public static double sensitivityScale() {
    LocalPlayer player = Minecraft.getInstance().player;
    GunItem gun = heldGun(player);
    if (gun == null) {
      return 1.0;
    }
    float t = adsProgress(Minecraft.getInstance().getFrameTime());
    double zoomed = ClientConfig.ADS_SENSITIVITY.get() / Math.max(1.0F, gun.def().adsZoom());
    return Mth.lerp(t, 1.0, zoomed);
  }

  public static int effectiveMag(ItemStack stack, GunDefinition def) {
    return Math.max(0, GunState.mag(stack, def) - pendingShots);
  }

  public static boolean isReloading(ItemStack stack) {
    return GunState.isReloading(stack) || localReloadActive();
  }

  private static boolean localReloadActive() {
    return localReloadStart >= 0 && GunClientState.ticks() < localReloadStart + localReloadTicks;
  }

  /** Reload progress 0..1, or -1 when not reloading. */
  public static float reloadProgress(ItemStack stack, float partialTick) {
    if (localReloadActive()) {
      return Mth.clamp((GunClientState.ticks() - localReloadStart + partialTick) / localReloadTicks, 0.0F, 1.0F);
    }
    if (GunState.isReloading(stack) && Minecraft.getInstance().level != null) {
      long start = GunState.reloadStart(stack);
      long end = GunState.reloadEnd(stack);
      float now = Minecraft.getInstance().level.getGameTime() + partialTick;
      return end > start ? Mth.clamp((now - start) / (end - start), 0.0F, 1.0F) : 0.0F;
    }
    return -1.0F;
  }

  @SubscribeEvent
  public static void onClientTick(TickEvent.ClientTickEvent event) {
    if (event.phase == TickEvent.Phase.END) {
      GunClientState.tick();
      return;
    }
    Minecraft mc = Minecraft.getInstance();
    LocalPlayer player = mc.player;
    if (player == null || mc.level == null) {
      return;
    }
    trackRemoteEquips(mc);
    adsPrev = ads;
    ItemStack stack = player.getMainHandItem();
    GunItem gun = heldGun(player);
    long ticks = GunClientState.ticks();

    int slot = player.getInventory().selected;
    if (slot != lastSlot || stack.getItem() != lastItem) {
      lastSlot = slot;
      lastItem = stack.getItem();
      pendingShots = 0;
      lastSeenMag = -1;
      localReloadStart = -1;
      bufferedUntil = -1;
      if (gun != null) {
        onEquip(player, gun, ticks);
      }
    }

    if (gun == null) {
      aiming = false;
      ads = Math.max(0.0F, ads - 0.25F);
      return;
    }
    GunDefinition def = gun.def();
    syncPrediction(stack, def, ticks);

    KeyMapping fire = fireKey();
    KeyMapping aim = aimKey();
    int clicks = 0;
    while (fire.consumeClick()) {
      clicks++;
    }
    while (aim.consumeClick()) {
      // Swallowed so vanilla doesn't punch or place while the gun is out.
    }
    boolean screenOpen = mc.screen != null;
    boolean reloading = isReloading(stack);

    aiming = !screenOpen && aim.isDown() && !reloading && !player.isSpectator();
    if (aiming && player.isSprinting()) {
      player.setSprinting(false);
    }
    float adsStep = 1.0F / Math.max(1, def.adsTicks());
    ads = Mth.clamp(ads + (aiming ? adsStep : -adsStep), 0.0F, 1.0F);

    while (KeyBindings.RELOAD.consumeClick()) {
      requestReload(player, stack, def);
    }

    if (screenOpen || player.isSpectator()) {
      return;
    }
    if (def.fireMode() == GunDefinition.FireMode.AUTO) {
      if (fire.isDown()) {
        tryFire(player, stack, def, ticks);
      }
    } else {
      if (clicks > 0) {
        bufferedUntil = ticks + BUFFER_TICKS;
      }
      if (bufferedUntil >= ticks && tryFire(player, stack, def, ticks)) {
        bufferedUntil = -1;
      }
    }
  }

  private static void onEquip(LocalPlayer player, GunItem gun, long ticks) {
    GunClientState.play(player.getId(), "equip");
    GunClientState.anim(player.getId()).lastItem = gun;
    GunEffects.playLocal(gun.def().id(), "equip", 1.0F);
    GunPresentation presentation = GunAssets.presentation(gun.def().id());
    float equipSeconds = presentation == null ? 0.3F : presentation.firstPerson().equipSeconds();
    nextFireTick = Math.max(nextFireTick, ticks + equipSeconds * 20.0F * 0.75F);
  }

  /** Other players: play their equip animation when they switch to a gun. */
  private static void trackRemoteEquips(Minecraft mc) {
    for (AbstractClientPlayer other : mc.level.players()) {
      if (other == mc.player) {
        continue;
      }
      Item held = other.getMainHandItem().getItem();
      GunClientState.EntityAnim anim = GunClientState.anim(other.getId());
      if (held != anim.lastItem) {
        anim.lastItem = held;
        if (held instanceof GunItem) {
          GunClientState.play(other.getId(), "equip");
        }
      }
    }
  }

  /** Reconciles predicted shots with the magazine count the server syncs back. */
  private static void syncPrediction(ItemStack stack, GunDefinition def, long ticks) {
    int mag = GunState.mag(stack, def);
    if (lastSeenMag >= 0) {
      if (mag < lastSeenMag) {
        pendingShots = Math.max(0, pendingShots - (lastSeenMag - mag));
      } else if (mag > lastSeenMag) {
        pendingShots = 0;
      }
    }
    lastSeenMag = mag;
    if (pendingShots > 0 && ticks - pendingSince > PREDICTION_TIMEOUT) {
      pendingShots = 0;
    }
  }

  private static boolean tryFire(LocalPlayer player, ItemStack stack, GunDefinition def, long ticks) {
    if (isReloading(stack) || ticks < nextFireTick) {
      return false;
    }
    if (effectiveMag(stack, def) <= 0) {
      if (ticks >= nextDryTick) {
        GunEffects.playLocal(def.id(), "dry", 1.0F);
        nextDryTick = ticks + 8;
      }
      requestReload(player, stack, def);
      return true;
    }
    double interval = def.fireIntervalTicks();
    nextFireTick = ticks - nextFireTick < interval ? nextFireTick + interval : ticks + interval;
    pendingShots++;
    pendingSince = ticks;
    boolean empowered = GunState.empowered(stack) > 0;
    Network.CHANNEL.sendToServer(new FireC2S(player.getYRot(), player.getXRot(), aiming));
    GunClientState.shot(player.getId(), empowered);
    lastShotTime = GunClientState.now();
    GunEffects.localShot(player, def, aiming, empowered);
    addRecoil(player, def);
    return true;
  }

  private static void requestReload(LocalPlayer player, ItemStack stack, GunDefinition def) {
    if (isReloading(stack) || effectiveMag(stack, def) >= def.magazine()) {
      return;
    }
    if (AmmoSource.reserveRounds(player, def) <= 0) {
      return;
    }
    Network.CHANNEL.sendToServer(new ReloadC2S());
    startLocalReload(player, def.id(), def.reloadTicks());
  }

  private static void startLocalReload(LocalPlayer player, String gunId, int ticks) {
    localReloadStart = GunClientState.ticks();
    localReloadTicks = ticks;
    aiming = false;
    GunClientState.play(player.getId(), "reload");
    GunEffects.playLocal(gunId, "reload", 1.0F);
  }

  /** The server confirmed a reload. Starts it locally if this client didn't predict one. */
  static void onServerReload(LocalPlayer player, int ticks) {
    GunItem gun = heldGun(player);
    if (gun != null && !localReloadActive()) {
      startLocalReload(player, gun.def().id(), ticks);
    }
  }

  private static void addRecoil(LocalPlayer player, GunDefinition def) {
    float scale = ClientConfig.RECOIL_SCALE.get().floatValue() * (aiming ? 0.8F : 1.0F);
    float pitch = def.recoil().pitch() * scale;
    recoilPitch += pitch;
    recoilYaw += (player.getRandom().nextFloat() * 2.0F - 1.0F) * def.recoil().yaw() * scale;
    recoverPitch += pitch * def.recoil().recovery();
    recoverAfterNanos = System.nanoTime() + 90_000_000L;
  }

  /** Applies recoil smoothly per frame: a fast kick up, then a slower partial return. */
  @SubscribeEvent
  public static void onRenderTick(TickEvent.RenderTickEvent event) {
    if (event.phase != TickEvent.Phase.START) {
      return;
    }
    GunClientState.frame();
    long nanos = System.nanoTime();
    float dt = lastFrameNanos == 0 ? 0.0F : Math.min(0.1F, (nanos - lastFrameNanos) / 1.0E9F);
    lastFrameNanos = nanos;
    Minecraft mc = Minecraft.getInstance();
    LocalPlayer player = mc.player;
    if (player == null || mc.isPaused() || dt <= 0) {
      return;
    }
    float kickStep = 1.0F - (float) Math.exp(-dt / 0.035F);
    float dPitch = recoilPitch * kickStep;
    float dYaw = recoilYaw * kickStep;
    recoilPitch -= dPitch;
    recoilYaw -= dYaw;
    float recover = 0.0F;
    if (nanos > recoverAfterNanos) {
      recover = recoverPitch * (1.0F - (float) Math.exp(-dt / 0.16F));
      recoverPitch -= recover;
    }
    float pitchDelta = -dPitch + recover;
    if (Math.abs(pitchDelta) > 1.0E-4F || Math.abs(dYaw) > 1.0E-4F) {
      player.turn(dYaw / 0.15F, pitchDelta / 0.15F);
    }
  }

  @SubscribeEvent
  public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
    if (heldGun(Minecraft.getInstance().player) != null && !event.isPickBlock()) {
      event.setCanceled(true);
      event.setSwingHand(false);
    }
  }

  @SubscribeEvent
  public static void onComputeFov(ViewportEvent.ComputeFov event) {
    if (!event.usedConfiguredFov()) {
      return;
    }
    GunItem gun = heldGun(Minecraft.getInstance().player);
    if (gun == null) {
      return;
    }
    float t = adsProgress((float) event.getPartialTick());
    t = t * t * (3.0F - 2.0F * t);
    event.setFOV(event.getFOV() / Mth.lerp(t, 1.0F, Math.max(1.0F, gun.def().adsZoom())));
  }

  /** Records the final field of view so first-person muzzle points map to the world correctly. */
  @SubscribeEvent(priority = EventPriority.LOWEST)
  public static void recordFov(ViewportEvent.ComputeFov event) {
    GunRenderContext.setFov(event.getFOV(), event.usedConfiguredFov());
  }

  @SubscribeEvent
  public static void onMovementInput(MovementInputUpdateEvent event) {
    if (aiming && heldGun(Minecraft.getInstance().player) != null) {
      event.getInput().forwardImpulse *= 0.6F;
      event.getInput().leftImpulse *= 0.6F;
    }
  }

  @SubscribeEvent
  public static void onRenderOverlay(RenderGuiOverlayEvent.Pre event) {
    if (event.getOverlay().id().equals(VanillaGuiOverlay.CROSSHAIR.id())
        && heldGun(Minecraft.getInstance().player) != null
        && adsProgress(event.getPartialTick()) > 0.6F) {
      event.setCanceled(true);
    }
  }

  @SubscribeEvent
  public static void onRenderLivingPre(RenderLivingEvent.Pre<?, ?> event) {
    GunRenderContext.setEntity(event.getEntity());
  }

  @SubscribeEvent
  public static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event) {
    GunRenderContext.setEntity(null);
  }

  @SubscribeEvent
  public static void onRenderLevelStage(RenderLevelStageEvent event) {
    if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
      GunRenderContext.beginLevel(event.getPoseStack(), event.getCamera());
    } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
      GunRenderContext.endLevel();
    }
  }

  @SubscribeEvent
  public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
    GunClientState.clear();
    pendingShots = 0;
    lastSeenMag = -1;
    localReloadStart = -1;
    lastSlot = -1;
    lastItem = null;
    aiming = false;
    ads = adsPrev = 0.0F;
    recoilPitch = recoilYaw = recoverPitch = 0.0F;
    nextFireTick = 0;
  }
}
