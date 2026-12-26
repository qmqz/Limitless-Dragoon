package legend.game.android;

import legend.core.GameEngine;
import legend.game.saves.BoolConfigEntry;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigCollection;
import legend.game.saves.ConfigStorageLocation;

/** One device-wide preference. Leave the player's per-orientation limits intact. */
public final class BatterySaverConfigEntry extends BoolConfigEntry {
  public BatterySaverConfigEntry() {
    super(false, ConfigStorageLocation.GLOBAL, ConfigCategory.GRAPHICS);
  }

  @Override
  public void onChange(final ConfigCollection config, final Boolean oldValue, final Boolean newValue) {
    if(config == GameEngine.CONFIG) FrameCap.setBatterySaver(newValue);
  }
}
