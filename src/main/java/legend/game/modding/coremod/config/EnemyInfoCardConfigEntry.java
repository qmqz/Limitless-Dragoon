package legend.game.modding.coremod.config;

import legend.game.combat.ui.BattleHud;
import legend.game.saves.BoolConfigEntry;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigCollection;
import legend.game.saves.ConfigStorageLocation;

public class EnemyInfoCardConfigEntry extends BoolConfigEntry {
  public EnemyInfoCardConfigEntry() {
    super(false, ConfigStorageLocation.CAMPAIGN, ConfigCategory.USER_INTERFACE);
  }

  @Override
  public boolean hasHelp() {
    return true;
  }

  @Override
  public void onChange(final ConfigCollection configCollection, final Boolean oldValue, final Boolean newValue) {
    super.onChange(configCollection, oldValue, newValue);
    BattleHud.setEnemyInfoVisible(Boolean.TRUE.equals(newValue));
  }
}
