package legend.game.inventory.screens;

import legend.core.platform.input.InputAction;
import legend.core.platform.input.InputMod;
import legend.game.saves.ConfigStorage;
import legend.game.saves.ConfigStorageLocation;

import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Set;

import static legend.core.GameEngine.CONFIG;
import static legend.game.FullScreenEffects.fullScreenEffect_800bb140;
import static legend.game.FullScreenEffects.startFadeEffect;
import static legend.game.Scus94491BpeSegment_800b.gameState_800babc8;
import static legend.game.sound.Audio.playMenuSound;

/** Options opened directly from the field or world map. There's no main menu underneath to return to, so it fades out before closing. */
public class StandaloneOptionsCategoryScreen extends OptionsCategoryScreen {
  private final Runnable onClosed;
  private boolean closing;

  public StandaloneOptionsCategoryScreen(final Runnable onClosed) {
    super(CONFIG, EnumSet.allOf(ConfigStorageLocation.class), () -> { });
    this.onClosed = onClosed;
  }

  @Override
  protected void back() {
    if(this.closing) {
      return;
    }

    playMenuSound(3);
    ConfigStorage.saveConfig(CONFIG, ConfigStorageLocation.GLOBAL, Path.of("config.dcnf"));
    ConfigStorage.saveConfig(CONFIG, ConfigStorageLocation.CAMPAIGN, gameState_800babc8.campaign.path.resolve("campaign_config.dcnf"));
    startFadeEffect(1, 10);
    this.closing = true;
  }

  @Override
  protected void render() {
    super.render();

    if(this.closing && fullScreenEffect_800bb140.currentColour_28 >= 0xff) {
      this.onClosed.run();
    }
  }

  @Override
  protected InputPropagation inputActionPressed(final InputAction action, final boolean repeat) {
    return this.closing ? InputPropagation.HANDLED : super.inputActionPressed(action, repeat);
  }

  @Override
  protected InputPropagation mouseClick(final double x, final double y, final int button, final Set<InputMod> mods) {
    return this.closing ? InputPropagation.HANDLED : super.mouseClick(x, y, button, mods);
  }
}
