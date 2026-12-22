package legend.game.modding.coremod.config;

import legend.game.saves.BoolConfigEntry;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigStorageLocation;

/**
 * Hidden compatibility config entry preserved for mods compiled against
 * pre-#2938 Severed Chains releases (such as ScreenFX and Transitions).
 * Automatically mirrored from {@link WidescreenModeConfig}.
 */
@Deprecated
public class AllowWidescreenConfigEntry extends BoolConfigEntry {
  public AllowWidescreenConfigEntry() {
    super(true, ConfigStorageLocation.GLOBAL, ConfigCategory.GRAPHICS);
    this.setEditControl(null);
  }
}
