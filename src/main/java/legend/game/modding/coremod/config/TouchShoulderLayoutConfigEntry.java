package legend.game.modding.coremod.config;

import legend.core.platform.input.TouchShoulderLayout;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigStorageLocation;
import legend.game.saves.EnumConfigEntry;

import static legend.core.GameEngine.PLATFORM;

public class TouchShoulderLayoutConfigEntry extends EnumConfigEntry<TouchShoulderLayout> {
  public TouchShoulderLayoutConfigEntry() {
    super(TouchShoulderLayout.class, TouchShoulderLayout.STACKED, ConfigStorageLocation.GLOBAL, ConfigCategory.CONTROLS);
  }

  @Override
  public boolean hasEditControl() {
    return PLATFORM.isAndroid() && super.hasEditControl();
  }

  @Override
  public boolean hasHelp() {
    return true;
  }
}
