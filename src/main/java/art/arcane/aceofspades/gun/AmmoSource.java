package art.arcane.aceofspades.gun;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Finds and spends reserve ammo in a player's inventory. The ammo item is resolved by id so guns can
 * use Terramity rounds without a compile-time dependency; if it isn't registered the fallback is.
 */
public final class AmmoSource {
  private AmmoSource() {}

  public static Item ammoItem(GunDefinition def) {
    Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(def.ammo().item()));
    if (item == null || item == Items.AIR) {
      item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(def.ammo().fallback()));
    }
    return item == null ? Items.AIR : item;
  }

  /** Rounds available in reserve. Creative players have unlimited ammo. */
  public static int reserveRounds(Player player, GunDefinition def) {
    if (player.getAbilities().instabuild) {
      return Integer.MAX_VALUE;
    }
    Item item = ammoItem(def);
    if (item == Items.AIR) {
      return 0;
    }
    Inventory inventory = player.getInventory();
    long rounds = 0;
    for (int i = 0; i < inventory.getContainerSize(); i++) {
      ItemStack stack = inventory.getItem(i);
      if (stack.is(item)) {
        rounds += (long) stack.getCount() * def.ammo().roundsPerItem();
      }
    }
    return (int) Math.min(Integer.MAX_VALUE, rounds);
  }

  /**
   * Takes up to {@code wanted} rounds and returns how many were taken. Partial items round up, so a
   * 5-round item spent for 2 rounds is consumed whole.
   */
  public static int take(Player player, GunDefinition def, int wanted) {
    if (wanted <= 0) {
      return 0;
    }
    if (player.getAbilities().instabuild) {
      return wanted;
    }
    Item item = ammoItem(def);
    int perItem = def.ammo().roundsPerItem();
    int itemsNeeded = (wanted + perItem - 1) / perItem;
    int itemsTaken = 0;
    Inventory inventory = player.getInventory();
    for (int i = 0; i < inventory.getContainerSize() && itemsTaken < itemsNeeded; i++) {
      ItemStack stack = inventory.getItem(i);
      if (stack.is(item)) {
        int take = Math.min(stack.getCount(), itemsNeeded - itemsTaken);
        stack.shrink(take);
        itemsTaken += take;
      }
    }
    return Math.min(wanted, itemsTaken * perItem);
  }
}
