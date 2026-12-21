package legend.game.modding.coremod.config;

import legend.game.combat.Battle;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigCollection;
import legend.game.saves.ConfigStorageLocation;
import legend.game.saves.IntConfigEntry;

public class CombatTurboConfigEntry extends IntConfigEntry {
  public CombatTurboConfigEntry() {
    super(Battle.MIN_COMBAT_TURBO, Battle.MIN_COMBAT_TURBO, Battle.MAX_COMBAT_TURBO, ConfigStorageLocation.CAMPAIGN, ConfigCategory.GAMEPLAY);
  }

  @Override
  public boolean hasHelp() {
    return true;
  }

  @Override
  public void onChange(final ConfigCollection configCollection, final Integer oldValue, final Integer newValue) {
    super.onChange(configCollection, oldValue, newValue);
    if(newValue != null) {
      Battle.setCombatTurboMultiplier(newValue);
    }
  }
}
