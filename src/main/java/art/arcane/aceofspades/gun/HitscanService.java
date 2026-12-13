package art.arcane.aceofspades.gun;

import art.arcane.aceofspades.gun.perk.GunPerk;
import art.arcane.aceofspades.network.HitConfirmS2C;
import art.arcane.aceofspades.network.Network;
import art.arcane.aceofspades.network.ReloadS2C;
import art.arcane.aceofspades.network.ShotS2C;
import art.arcane.aceofspades.registry.ModDamageTypes;
import art.arcane.aceofspades.registry.ModSounds;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.network.PacketDistributor;

/**
 * Server side of shooting. The server owns every hit: it validates fire rate and magazine, traces
 * each pellet, applies damage and perks, then tells everyone else what happened.
 */
public final class HitscanService {
  /** Client look may differ from the server's last known rotation by up to this many degrees. */
  private static final double MAX_LOOK_DRIFT = 25.0;
  /** Extra hitbox padding so near misses on moving targets still land. */
  private static final double HIT_GRACE = 0.1;
  /** Shots allowed back to back after idling, to absorb network jitter. */
  private static final double BURST_TOKENS = 2.0;

  private static final Map<UUID, double[]> FIRE_TOKENS = new HashMap<>();

  private HitscanService() {}

  public static void handleFire(ServerPlayer player, float yaw, float pitch, boolean aiming) {
    ItemStack stack = player.getMainHandItem();
    if (!(stack.getItem() instanceof GunItem gun) || player.isSpectator() || !player.isAlive()) {
      return;
    }
    GunDefinition def = gun.def();
    ServerLevel level = player.serverLevel();
    long now = level.getGameTime();
    if (GunState.isReloading(stack)) {
      return;
    }
    int mag = GunState.mag(stack, def);
    if (mag <= 0 || !takeFireToken(player, def, now)) {
      return;
    }

    Vec3 serverLook = player.getLookAngle();
    Vec3 clientLook = Vec3.directionFromRotation(pitch, yaw);
    Vec3 look = Ballistics.angleBetween(serverLook, clientLook) <= MAX_LOOK_DRIFT ? clientLook : serverLook;

    GunState.setMag(stack, mag - 1);
    int empoweredRounds = GunState.empowered(stack);
    boolean empowered = empoweredRounds > 0;
    if (empowered) {
      GunState.setEmpowered(stack, empoweredRounds - 1);
    }

    GunPerk.ShotContext shot = new GunPerk.ShotContext(player, stack, def, empowered);
    Vec3 eye = player.getEyePosition();
    float spread = aiming ? def.spreadAds() : def.spreadHip();
    List<ShotS2C.Trace> traces = new ArrayList<>(def.pellets());
    boolean anyHit = false;
    boolean anyPrecision = false;
    boolean anyKill = false;

    for (int i = 0; i < def.pellets(); i++) {
      Vec3 dir = Ballistics.spread(look, spread, player.getRandom());
      Trace trace = trace(player, eye, dir, def.range());
      byte kind = trace.kind;
      if (trace.entity != null) {
        HitOutcome outcome = applyHit(shot, gun, eye, trace);
        if (outcome.hurt) {
          anyHit = true;
          anyPrecision |= outcome.precision;
          anyKill |= outcome.killed;
          kind = outcome.precision ? ShotS2C.KIND_PRECISION : ShotS2C.KIND_ENTITY;
        }
      }
      traces.add(new ShotS2C.Trace(trace.end, kind));
    }

    SoundEvent far = ModSounds.gun(def.id(), "fire_far");
    if (far != null) {
      level.playSound(
          player,
          player.getX(),
          player.getEyeY(),
          player.getZ(),
          far,
          SoundSource.PLAYERS,
          4.0F,
          0.96F + player.getRandom().nextFloat() * 0.08F);
    }
    Network.CHANNEL.send(
        PacketDistributor.TRACKING_ENTITY.with(() -> player),
        new ShotS2C(player.getId(), eye, traces, empowered));
    if (anyHit) {
      Network.CHANNEL.send(
          PacketDistributor.PLAYER.with(() -> player), new HitConfirmS2C(anyPrecision, anyKill));
    }
  }

  public static void handleReload(ServerPlayer player) {
    ItemStack stack = player.getMainHandItem();
    if (!(stack.getItem() instanceof GunItem gun) || GunState.isReloading(stack)) {
      return;
    }
    GunDefinition def = gun.def();
    if (GunState.mag(stack, def) >= def.magazine() || AmmoSource.reserveRounds(player, def) <= 0) {
      return;
    }
    GunState.startReload(stack, player.level().getGameTime(), def.reloadTicks());
    ReloadS2C packet = new ReloadS2C(player.getId(), def.reloadTicks());
    Network.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), packet);
  }

  public static void forget(UUID player) {
    FIRE_TOKENS.remove(player);
  }

  /** Token bucket: refills at one token per fire interval, capped at {@link #BURST_TOKENS}. */
  private static boolean takeFireToken(ServerPlayer player, GunDefinition def, long now) {
    double[] state = FIRE_TOKENS.computeIfAbsent(player.getUUID(), id -> new double[] {now, BURST_TOKENS});
    double tokens = Math.min(BURST_TOKENS, state[1] + (now - state[0]) / def.fireIntervalTicks());
    state[0] = now;
    if (tokens < 1.0) {
      state[1] = tokens;
      return false;
    }
    state[1] = tokens - 1.0;
    return true;
  }

  private static HitOutcome applyHit(GunPerk.ShotContext shot, GunItem gun, Vec3 eye, Trace trace) {
    Entity target = trace.entity;
    Entity body = target instanceof PartEntity<?> part ? part.getParent() : target;
    boolean precision =
        target instanceof LivingEntity living
            && Ballistics.isPrecision(trace.end.y, living.getEyeY(), living.getBbHeight());
    GunDefinition def = shot.def();
    float damage =
        def.damage()
            * Ballistics.falloff(def, eye.distanceTo(trace.end))
            * (precision ? def.precisionMultiplier() : 1.0F);
    for (GunPerk perk : gun.perks()) {
      damage = perk.modifyDamage(shot, body, precision, damage);
    }
    boolean wasAlive = body.isAlive();
    DamageSource source = ModDamageTypes.source(shot.shooter().level(), ModDamageTypes.BULLET, shot.shooter());
    boolean hurt = target.hurt(source, damage);
    if (!hurt) {
      return new HitOutcome(false, false, false);
    }
    for (GunPerk perk : gun.perks()) {
      perk.onHit(shot, body, precision);
    }
    boolean killed = wasAlive && (!body.isAlive() || body instanceof LivingEntity l && l.isDeadOrDying());
    if (killed) {
      for (GunPerk perk : gun.perks()) {
        perk.onKill(shot, body, precision);
      }
    }
    return new HitOutcome(true, precision, killed);
  }

  /**
   * Nearest entity along the ray, stopping at the first solid block. Shared with the client, which
   * runs the same trace to place its predicted tracer and impact effects.
   */
  public static Trace trace(Entity shooter, Vec3 from, Vec3 dir, double range) {
    Level level = shooter.level();
    Vec3 to = from.add(dir.scale(range));
    BlockHitResult block =
        level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shooter));
    boolean hitBlock = block.getType() != HitResult.Type.MISS;
    Vec3 end = hitBlock ? block.getLocation() : to;

    Entity root = shooter.getRootVehicle();
    Predicate<Entity> filter =
        e -> e.isPickable() && !e.isSpectator() && e.isAlive() && e.getRootVehicle() != root;
    Entity best = null;
    Vec3 bestHit = null;
    double bestDistance = from.distanceToSqr(end);
    for (Entity entity : level.getEntities(shooter, new AABB(from, end).inflate(1.0), filter)) {
      AABB box = entity.getBoundingBox().inflate(entity.getPickRadius() + HIT_GRACE);
      Optional<Vec3> hit = box.contains(from) ? Optional.of(from) : box.clip(from, end);
      if (hit.isPresent()) {
        double distance = from.distanceToSqr(hit.get());
        if (distance < bestDistance) {
          best = entity;
          bestHit = hit.get();
          bestDistance = distance;
        }
      }
    }
    if (best != null) {
      return new Trace(bestHit, best, ShotS2C.KIND_ENTITY);
    }
    return new Trace(end, null, hitBlock ? ShotS2C.KIND_BLOCK : ShotS2C.KIND_MISS);
  }

  public record Trace(Vec3 end, Entity entity, byte kind) {}

  private record HitOutcome(boolean hurt, boolean precision, boolean killed) {}
}
