package legend.game.modding.coremod.config;

import legend.game.saves.BoolConfigEntry;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigCollection;
import legend.game.saves.ConfigStorageLocation;
import legend.game.submap.RetailSubmap;

public class SubmapDebugOverlayConfigEntry extends BoolConfigEntry {
  public SubmapDebugOverlayConfigEntry() {
    super(false, ConfigStorageLocation.GLOBAL, ConfigCategory.USER_INTERFACE);
  }

  @Override
  public boolean hasHelp() {
    return true;
  }

  @Override
  public void onChange(final ConfigCollection configCollection, final Boolean oldValue, final Boolean newValue) {
    super.onChange(configCollection, oldValue, newValue);
    RetailSubmap.showDebugOverlay = Boolean.TRUE.equals(newValue);
  }
}
