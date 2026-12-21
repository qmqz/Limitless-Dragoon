package legend.game.modding.coremod.config;

import legend.core.platform.SdlWindow;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigCollection;
import legend.game.saves.ConfigStorageLocation;
import legend.game.saves.EnumConfigEntry;

import static legend.core.GameEngine.RENDERER;

public class VsyncModeConfigEntry extends EnumConfigEntry<SdlWindow.VsyncMode> {
  public VsyncModeConfigEntry() {
    super(SdlWindow.VsyncMode.class, SdlWindow.VsyncMode.OFF, ConfigStorageLocation.GLOBAL, ConfigCategory.GRAPHICS);
  }

  @Override
  public boolean hasHelp() {
    return true;
  }

  @Override
  public void onChange(final ConfigCollection configCollection, final SdlWindow.VsyncMode oldValue, final SdlWindow.VsyncMode newValue) {
    super.onChange(configCollection, oldValue, newValue);
    if(RENDERER != null && newValue != null) {
      RENDERER.setVsyncMode(newValue);
    }
  }
}
