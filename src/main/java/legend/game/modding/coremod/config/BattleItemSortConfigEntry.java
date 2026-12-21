package legend.game.modding.coremod.config;

import legend.game.combat.ui.BattleHud;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigCollection;
import legend.game.saves.ConfigStorageLocation;
import legend.game.saves.EnumConfigEntry;

public class BattleItemSortConfigEntry extends EnumConfigEntry<BattleHud.BattleItemSortMode> {
  public BattleItemSortConfigEntry() {
    super(BattleHud.BattleItemSortMode.class, BattleHud.BattleItemSortMode.DEFAULT, ConfigStorageLocation.CAMPAIGN, ConfigCategory.USER_INTERFACE);
  }

  @Override
  public boolean hasHelp() {
    return true;
  }

  @Override
  public void onChange(final ConfigCollection configCollection, final BattleHud.BattleItemSortMode oldValue, final BattleHud.BattleItemSortMode newValue) {
    super.onChange(configCollection, oldValue, newValue);
    BattleHud.setBattleItemSortMode(newValue);
  }
}
