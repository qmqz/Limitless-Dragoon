package legend.game.modding.coremod.config;

import legend.game.saves.BoolConfigEntry;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigStorageLocation;

/** Shows the button for the Dabas digging minigame ("Diiig") in the main menu */
public class DabasMenuConfig extends BoolConfigEntry {
  public DabasMenuConfig() {
    super(false, ConfigStorageLocation.CAMPAIGN, ConfigCategory.EXTRAS);
  }

  @Override
  public boolean hasHelp() {
    return true;
  }
}
