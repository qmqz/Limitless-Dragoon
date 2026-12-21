package legend.game.modding.coremod.config;

import legend.game.combat.effects.AdditionOverlaysEffect44;
import legend.game.saves.BoolConfigEntry;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigCollection;
import legend.game.saves.ConfigStorageLocation;

public class AdditionTimingFeedbackConfigEntry extends BoolConfigEntry {
  public AdditionTimingFeedbackConfigEntry() {
    super(false, ConfigStorageLocation.CAMPAIGN, ConfigCategory.USER_INTERFACE);
  }

  @Override
  public boolean hasHelp() {
    return true;
  }

  @Override
  public void onChange(final ConfigCollection configCollection, final Boolean oldValue, final Boolean newValue) {
    super.onChange(configCollection, oldValue, newValue);
    AdditionOverlaysEffect44.setTimingFeedbackEnabled(Boolean.TRUE.equals(newValue));
  }
}
