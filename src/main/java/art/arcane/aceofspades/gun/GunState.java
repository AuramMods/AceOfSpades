package art.arcane.aceofspades.gun;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/** Per-stack gun state stored in NBT. A stack with no tag starts with a full magazine. */
public final class GunState {
  private static final String MAG = "Mag";
  private static final String RELOAD_END = "ReloadEnd";
  private static final String RELOAD_START = "ReloadStart";
  private static final String EMPOWERED = "Empowered";
  private static final String PRIMED_UNTIL = "PrimedUntil";

  private GunState() {}

  public static int mag(ItemStack stack, GunDefinition def) {
    CompoundTag tag = stack.getTag();
    return tag != null && tag.contains(MAG) ? tag.getInt(MAG) : def.magazine();
  }

  public static void setMag(ItemStack stack, int mag) {
    stack.getOrCreateTag().putInt(MAG, mag);
  }

  public static boolean isReloading(ItemStack stack) {
    CompoundTag tag = stack.getTag();
    return tag != null && tag.getLong(RELOAD_END) > 0;
  }

  public static long reloadEnd(ItemStack stack) {
    CompoundTag tag = stack.getTag();
    return tag == null ? 0 : tag.getLong(RELOAD_END);
  }

  public static long reloadStart(ItemStack stack) {
    CompoundTag tag = stack.getTag();
    return tag == null ? 0 : tag.getLong(RELOAD_START);
  }

  public static void startReload(ItemStack stack, long now, int ticks) {
    CompoundTag tag = stack.getOrCreateTag();
    tag.putLong(RELOAD_START, now);
    tag.putLong(RELOAD_END, now + ticks);
  }

  public static void clearReload(ItemStack stack) {
    CompoundTag tag = stack.getTag();
    if (tag != null) {
      tag.remove(RELOAD_END);
      tag.remove(RELOAD_START);
    }
  }

  public static int empowered(ItemStack stack) {
    CompoundTag tag = stack.getTag();
    return tag == null ? 0 : tag.getInt(EMPOWERED);
  }

  public static void setEmpowered(ItemStack stack, int rounds) {
    if (rounds <= 0) {
      CompoundTag tag = stack.getTag();
      if (tag != null) {
        tag.remove(EMPOWERED);
      }
    } else {
      stack.getOrCreateTag().putInt(EMPOWERED, rounds);
    }
  }

  public static long primedUntil(ItemStack stack) {
    CompoundTag tag = stack.getTag();
    return tag == null ? 0 : tag.getLong(PRIMED_UNTIL);
  }

  public static void setPrimedUntil(ItemStack stack, long until) {
    if (until <= 0) {
      CompoundTag tag = stack.getTag();
      if (tag != null) {
        tag.remove(PRIMED_UNTIL);
      }
    } else {
      stack.getOrCreateTag().putLong(PRIMED_UNTIL, until);
    }
  }
}
