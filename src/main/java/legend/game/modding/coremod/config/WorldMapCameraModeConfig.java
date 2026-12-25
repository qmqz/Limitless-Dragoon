package legend.game.modding.coremod.config;

import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigStorageLocation;
import legend.game.saves.EnumConfigEntry;
import legend.game.wmap.WorldMapCameraMode;

public class WorldMapCameraModeConfig extends EnumConfigEntry<WorldMapCameraMode> {
  public WorldMapCameraModeConfig() {
    super(WorldMapCameraMode.class, WorldMapCameraMode.CLASSIC, ConfigStorageLocation.GLOBAL, ConfigCategory.GRAPHICS);
  }

  @Override
  public boolean hasHelp() {
    return true;
  }
}
