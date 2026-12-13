package art.arcane.aceofspades.gun.perk;

import art.arcane.aceofspades.gun.GunDefinition.PerkConfig;
import java.util.ArrayList;
import java.util.List;

/** Builds perk instances from their JSON config. Add new perk types to the switch. */
public final class Perks {
  private Perks() {}

  public static List<GunPerk> create(String gunId, List<PerkConfig> configs) {
    List<GunPerk> perks = new ArrayList<>();
    for (PerkConfig config : configs) {
      perks.add(
          switch (config.type()) {
            case "explode_on_precision_kill" -> new ExplodeOnPrecisionKillPerk(config.params());
            case "empowered_reload" -> new EmpoweredReloadPerk(config.params());
            default ->
                throw new IllegalArgumentException(
                    "Gun '" + gunId + "' has unknown perk type '" + config.type() + "'");
          });
    }
    return List.copyOf(perks);
  }
}
