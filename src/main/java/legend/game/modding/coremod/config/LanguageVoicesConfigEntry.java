package legend.game.modding.coremod.config;

import legend.core.GameEngine;
import legend.game.saves.BoolConfigEntry;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigCollection;
import legend.game.saves.ConfigStorageLocation;

/** Voices and movies from the discs of another language. Does nothing unless the player uses a language that they have the discs for. */
public class LanguageVoicesConfigEntry extends BoolConfigEntry {
  public LanguageVoicesConfigEntry() {
    super(true, ConfigStorageLocation.GLOBAL, ConfigCategory.AUDIO);
  }

  @Override
  public void onChange(final ConfigCollection config, final Boolean oldValue, final Boolean newValue) {
    super.onChange(config, oldValue, newValue);
    GameEngine.loadLang();
  }

  @Override
  public boolean hasHelp() {
    return true;
  }
}
