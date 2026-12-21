package legend.game.modding.coremod.config;

import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigCollection;
import legend.game.saves.ConfigStorageLocation;
import legend.game.saves.FloatConfigEntry;
import legend.game.submap.SMap;

public class EncounterRateMultiplierConfigEntry extends FloatConfigEntry {
  public EncounterRateMultiplierConfigEntry() {
    super(1.0f, 0.1f, 0.5f, SMap.MIN_ENCOUNTER_RATE_MULTIPLIER, SMap.MAX_ENCOUNTER_RATE_MULTIPLIER, ConfigStorageLocation.CAMPAIGN, ConfigCategory.GAMEPLAY);
  }

  @Override
  public boolean hasHelp() {
    return true;
  }

  @Override
  public void onChange(final ConfigCollection configCollection, final Float oldValue, final Float newValue) {
    super.onChange(configCollection, oldValue, newValue);
    if(newValue != null) {
      SMap.setEncounterRateMultiplier(newValue);
    }
  }
}
