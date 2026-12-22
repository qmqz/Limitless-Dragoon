package legend.game.modding.coremod.config;

import legend.core.renderer.SubmapWidescreenMode;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigStorageLocation;
import legend.game.saves.EnumConfigEntry;

/**
 * Hidden compatibility config entry preserved for mods compiled against
 * pre-#2938 Severed Chains releases (such as Transitions).
 * Automatically mirrored from {@link WidescreenModeConfig}.
 */
@Deprecated
public class LegacyWidescreenModeConfig extends EnumConfigEntry<SubmapWidescreenMode> {
  public LegacyWidescreenModeConfig() {
    super(SubmapWidescreenMode.class, SubmapWidescreenMode.EXPANDED, ConfigStorageLocation.GLOBAL, ConfigCategory.GRAPHICS);
    this.setEditControl(null);
  }
}
