package legend.game.android;

import legend.core.IoHelper;
import legend.core.lang.I18nText;
import legend.core.lang.TextComponent;
import legend.game.inventory.screens.controls.Dropdown;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigCollection;
import legend.game.saves.ConfigEntry;
import legend.game.saves.ConfigStorageLocation;

/**
 * Options &gt; Dynamic resolution dropdown. Mirrors the AndroidEnv pref the
 * {@link DynamicResolution} controller consults — the Resolution setting stays
 * the maximum, and the selected preset controls how aggressively internal
 * resolution scales down under sustained frame misses.
 */
public class DynamicResolutionConfigEntry extends ConfigEntry<ResolutionScaler.Mode> {
  public DynamicResolutionConfigEntry() {
    super(
      ResolutionScaler.Mode.OFF,
      ConfigStorageLocation.GLOBAL,
      ConfigCategory.GRAPHICS,
      IoHelper::enumToBytes,
      DynamicResolutionConfigEntry::decodeMode
    );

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

  private static ResolutionScaler.Mode decodeMode(final byte[] bytes) {
    // Migrate 2.1.3 and earlier 1-byte boolean config ("dynamic_resolution") cleanly
    if(bytes != null && bytes.length == 1) {
      return bytes[0] != 0 ? ResolutionScaler.Mode.BALANCED : ResolutionScaler.Mode.OFF;
    }
    return IoHelper.enumFromBytes(ResolutionScaler.Mode.class, bytes, ResolutionScaler.Mode.OFF);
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
