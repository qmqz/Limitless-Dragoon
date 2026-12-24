package legend.game.android;

import legend.core.lang.I18nText;
import legend.core.lang.TextComponent;
import legend.game.inventory.screens.controls.Dropdown;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigCollection;
import legend.game.saves.ConfigStorageLocation;
import legend.game.saves.EnumConfigEntry;

/**
 * Options &gt; Dynamic resolution dropdown. Mirrors the AndroidEnv pref the
 * {@link DynamicResolution} controller consults — the Resolution setting stays
 * the maximum, and the selected preset controls how aggressively internal
 * resolution scales down under sustained frame misses.
 */
public class DynamicResolutionConfigEntry extends EnumConfigEntry<ResolutionScaler.Mode> {
  public DynamicResolutionConfigEntry() {
    super(ResolutionScaler.Mode.class, ResolutionScaler.Mode.OFF, ConfigStorageLocation.GLOBAL, ConfigCategory.GRAPHICS);

    this.setEditControl((current, gameState) -> {
      final ResolutionScaler.Mode effective = DynamicResolution.mode();

      final Dropdown<TextComponent> dropdown = new Dropdown<>((index, e) -> e);
      dropdown.onSelection(index -> gameState.setConfig(this, ResolutionScaler.Mode.values()[index]));

      for(final ResolutionScaler.Mode mode : ResolutionScaler.Mode.values()) {
        dropdown.addOption(new I18nText("lod_core.config.dynamic_resolution." + mode.name()));
        if(mode == effective) {
          dropdown.setSelectedIndex(dropdown.size() - 1);
        }
      }

      return dropdown;
    });
  }

  @Override
  public boolean hasHelp() {
    return true;
  }

  @Override
  public boolean availableInBattle() {
    return false;
  }

  @Override
  public void onChange(final ConfigCollection configCollection, final ResolutionScaler.Mode oldValue, final ResolutionScaler.Mode newValue) {
    super.onChange(configCollection, oldValue, newValue);
    DynamicResolution.setMode(newValue);
  }
}
