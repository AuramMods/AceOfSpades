package art.arcane.aceofspades.gun;

import art.arcane.aceofspades.client.render.GunClientExtensions;
import art.arcane.aceofspades.gun.perk.GunPerk;
import art.arcane.aceofspades.gun.perk.Perks;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

/**
 * One item class for every gun; behavior comes from its {@link GunDefinition}. Firing and aiming are
 * driven by the client input controller and validated on the server, so vanilla use/attack is
 * suppressed here.
 */
public class GunItem extends Item {
  private final GunDefinition def;
  private final List<GunPerk> perks;

  public GunItem(GunDefinition def) {
    super(new Item.Properties().stacksTo(1));
    this.def = def;
    this.perks = Perks.create(def.id(), def.perks());
  }

  public GunDefinition def() {
    return def;
  }

  public List<GunPerk> perks() {
    return perks;
  }

  @Override
  public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
    return InteractionResultHolder.fail(player.getItemInHand(hand));
  }

  @Override
  public UseAnim getUseAnimation(ItemStack stack) {
    return UseAnim.NONE;
  }

  @Override
  public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
    return false;
  }

  @Override
  public boolean onLeftClickEntity(ItemStack stack, Player player, Entity entity) {
    return true;
  }

  @Override
  public boolean onEntitySwing(ItemStack stack, LivingEntity entity) {
    return true;
  }

  /** Magazine and reload state live in NBT; changing them must not replay the equip animation. */
  @Override
  public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
    return slotChanged || !ItemStack.isSameItem(oldStack, newStack);
  }

  @Override
  public boolean shouldCauseBlockBreakReset(ItemStack oldStack, ItemStack newStack) {
    return !ItemStack.isSameItem(oldStack, newStack);
  }

  @Override
  public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
    if (level.isClientSide || !(entity instanceof ServerPlayer player)) {
      return;
    }
    long end = GunState.reloadEnd(stack);
    if (end <= 0) {
      return;
    }
    if (!selected) {
      GunState.clearReload(stack);
      return;
    }
    if (level.getGameTime() >= end) {
      completeReload(player, stack);
    }
  }

  private void completeReload(ServerPlayer player, ItemStack stack) {
    int mag = GunState.mag(stack, def);
    int taken = AmmoSource.take(player, def, def.magazine() - mag);
    GunState.setMag(stack, mag + taken);
    GunState.clearReload(stack);
    for (GunPerk perk : perks) {
      perk.onReloadComplete(player, stack, def);
    }
  }

  @Override
  public boolean isBarVisible(ItemStack stack) {
    return GunState.mag(stack, def) < def.magazine();
  }

  @Override
  public int getBarWidth(ItemStack stack) {
    return Math.round(13.0F * GunState.mag(stack, def) / def.magazine());
  }

  @Override
  public int getBarColor(ItemStack stack) {
    return GunState.empowered(stack) > 0 ? 0xFF8A3D : Mth.hsvToRgb(0.12F, 0.2F, 1.0F);
  }

  @Override
  public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
    tooltip.add(
        Component.translatable(
                "tooltip.aceofspades.magazine", GunState.mag(stack, def), def.magazine())
            .withStyle(ChatFormatting.GRAY));
    tooltip.add(
        Component.translatable(
                "tooltip.aceofspades.stats",
                String.format("%.1f", def.damage()),
                Math.round(def.rpm()))
            .withStyle(ChatFormatting.DARK_GRAY));
    tooltip.add(
        Component.translatable(
                "tooltip.aceofspades.ammo", AmmoSource.ammoItem(def).getDescription())
            .withStyle(ChatFormatting.DARK_GRAY));
    if (GunState.empowered(stack) > 0) {
      tooltip.add(
          Component.translatable("tooltip.aceofspades.empowered", GunState.empowered(stack))
              .withStyle(ChatFormatting.GOLD));
    }
  }

  @Override
  public void initializeClient(Consumer<IClientItemExtensions> consumer) {
    consumer.accept(new GunClientExtensions());
  }
}
