package legend.game.modding.coremod.config;

import legend.game.saves.BoolConfigEntry;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigStorageLocation;

/** Shows the name of the button to press, and the arrow pointing at it, during additions */
public class AdditionButtonPromptsConfig extends BoolConfigEntry {
  public AdditionButtonPromptsConfig() {
    super(false, ConfigStorageLocation.CAMPAIGN, ConfigCategory.USER_INTERFACE);
  }

  @Override
  public boolean hasHelp() {
    return true;
  }
}
