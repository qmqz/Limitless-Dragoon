package legend.game.modding.coremod.config;

import legend.game.combat.Battle;
import legend.game.saves.BoolConfigEntry;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigCollection;
import legend.game.saves.ConfigStorageLocation;

public class ShowStatusMissConfigEntry extends BoolConfigEntry {
  public ShowStatusMissConfigEntry() {
    super(false, ConfigStorageLocation.CAMPAIGN, ConfigCategory.USER_INTERFACE);
  }

  @Override
  public boolean hasHelp() {
    return true;
  }

  @Override
  public void onChange(final ConfigCollection configCollection, final Boolean oldValue, final Boolean newValue) {
    super.onChange(configCollection, oldValue, newValue);
    Battle.setShowStatusMissText(Boolean.TRUE.equals(newValue));
  }
}
