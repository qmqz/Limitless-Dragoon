package legend.game.modding.coremod.config;

import legend.game.combat.effects.AdditionOverlaysEffect44;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigCollection;
import legend.game.saves.ConfigStorageLocation;
import legend.game.saves.EnumConfigEntry;

public class AutoAdditionPresetConfigEntry extends EnumConfigEntry<AdditionOverlaysEffect44.AutoAdditionPreset> {
  public AutoAdditionPresetConfigEntry() {
    super(AdditionOverlaysEffect44.AutoAdditionPreset.class, AdditionOverlaysEffect44.AutoAdditionPreset.OFF, ConfigStorageLocation.CAMPAIGN, ConfigCategory.GAMEPLAY);
  }

  @Override
  public boolean hasHelp() {
    return true;
  }

  @Override
  public void onChange(final ConfigCollection configCollection, final AdditionOverlaysEffect44.AutoAdditionPreset oldValue, final AdditionOverlaysEffect44.AutoAdditionPreset newValue) {
    super.onChange(configCollection, oldValue, newValue);
    AdditionOverlaysEffect44.setAutoAdditionPreset(newValue);
  }
}
