package legend.game.modding.coremod.config;

import legend.core.lang.I18nText;
import legend.game.inventory.screens.controls.Button;
import legend.game.modding.coremod.CoreMod;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigEntry;
import legend.game.saves.ConfigStorageLocation;

import static legend.core.GameEngine.PLATFORM;

/** Opens the editor that moves and resizes the on-screen touch controls. The layout itself is in {@link CoreMod#TOUCH_LAYOUT_CONFIGS}. */
public class TouchLayoutConfigEntry extends ConfigEntry<Boolean> {
  public TouchLayoutConfigEntry() {
    super(false, ConfigStorageLocation.GLOBAL, ConfigCategory.CONTROLS, value -> new byte[0], bytes -> false);

    this.setEditControl((current, configCollection) -> {
      final Button button = new Button(new I18nText(CoreMod.MOD_ID + ".config.touch_layout.edit"));
      button.onPressed(PLATFORM::editTouchControls);
      return button;
    });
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
