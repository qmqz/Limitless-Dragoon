package legend.game.title;

import de.jcm.discordgamesdk.activity.Activity;
import legend.core.gpu.Rect4i;
import legend.core.gte.MV;
import legend.core.memory.Method;
import legend.core.renderer.McqBuilder;
import legend.core.renderer.Obj;
import legend.core.renderer.QueuedModelStandard;
import legend.core.tags.Tag;
import legend.game.EngineState;
import legend.game.combat.Battle;
import legend.game.i18n.I18n;
import legend.game.inventory.screens.FontOptions;
import legend.game.inventory.screens.HorizontalAlign;
import legend.game.inventory.screens.TextColour;
import legend.game.modding.coremod.CoreEngineStateTypes;
import legend.game.types.GameState52c;
import legend.game.types.GsRVIEW2;
import legend.game.types.McqHeader;
import legend.game.ui.UiBox;
import legend.game.unpacker.FileData;
import legend.game.unpacker.Loader;
import legend.lodmod.LodEngineStateTypes;

import static legend.core.GameEngine.CONFIG;
import static legend.core.GameEngine.GPU;
import static legend.core.GameEngine.PLATFORM;
import static legend.core.GameEngine.RENDERER;
import static legend.game.DrgnFiles.loadDrgnFile;
import static legend.game.EngineStates.engineStateOnceLoaded_8004dd24;
import static legend.game.FullScreenEffects.fullScreenEffect_800bb140;
import static legend.game.FullScreenEffects.startFadeEffect;
import static legend.game.Graphics.centreScreenX_1f8003dc;
import static legend.game.Graphics.centreScreenY_1f8003de;
import static legend.game.Graphics.resizeDisplay;
import static legend.game.Graphics.vsyncMode_8007a3b8;
import static legend.game.Menus.deallocateRenderables;
import static legend.game.Scus94491BpeSegment.resetSubmapToNewGame;
import static legend.game.Text.renderText;
import static legend.game.Text.textZ_800bdf00;
import static legend.game.modding.coremod.CoreMod.BATTLE_RETRY_CONFIG;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_BACK;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_CONFIRM;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_DOWN;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_UP;
import static legend.game.sound.Audio.playMenuSound;

public class GameOver extends EngineState<GameOver> {
  private static final FontOptions SELECTED_OPTION_FONT = new FontOptions()
    .colour(TextColour.GOLD)
    .shadowColour(TextColour.BLACK)
    .horizontalAlign(HorizontalAlign.CENTRE);
  private static final FontOptions UNSELECTED_OPTION_FONT = new FontOptions()
    .colour(TextColour.WHITE)
    .shadowColour(TextColour.BLACK)
    .horizontalAlign(HorizontalAlign.CENTRE);

  /** NOTE: same address as previous var */
  private McqHeader gameOverMcq_800bdc3c;

  private int loadingStage;
  private int selectedOption;
  private boolean retryRequested;
  private boolean submapReset;

  private Obj background;
  private UiBox promptBox;
  private final MV transforms = new MV();

  public GameOver() {
    super(LodEngineStateTypes.GAME_OVER.get());
  }

  @Override
  public Tag writeSaveData(final GameState52c gameState) {
    return null;
  }

  @Override
  public void readSaveData(final GameState52c gameState, final Tag tag) {

  }

  @Override
  public boolean advancesTime() {
    return false;
  }

  @Method(0x800c7558L)
  private void gameOverLoaded(final FileData data) {
    final McqHeader mcq = new McqHeader(data);

    final Rect4i rect = new Rect4i(640, 0, mcq.vramWidth_08, mcq.vramHeight_0a);
    this.gameOverMcq_800bdc3c = mcq;
    GPU.uploadData15(rect, mcq.imageData);
    this.loadingStage = 3;
  }

  @Method(0x800c75b4L)
  private void renderGameOver() {
    if(this.background == null) {
      this.background = new McqBuilder("Game over", this.gameOverMcq_800bdc3c)
        .vramOffset(640, 0)
        .build();
    }

    this.transforms.transfer.set(centreScreenX_1f8003dc - 320.0f, centreScreenY_1f8003de - 120.0f, 144.0f);
    RENDERER.queueOrthoModel(this.background, this.transforms, QueuedModelStandard.class);
  }

  private static boolean canRetry() {
    return CONFIG.getConfig(BATTLE_RETRY_CONFIG.get()) && Battle.canRetryBattle();
  }

  private void renderRetryPrompt() {
    final int boxWidth = 180;
    final int boxHeight = 36;
    final int boxX = centreScreenX_1f8003dc - boxWidth / 2;
    final int boxY = centreScreenY_1f8003de + 56;

    if(this.promptBox == null) {
      this.promptBox = new UiBox(boxX, boxY, boxWidth, boxHeight);
      this.promptBox.setZ(132.0f);
    } else {
      this.promptBox.setPos(boxX, boxY);
      this.promptBox.setSize(boxWidth, boxHeight);
    }

    this.promptBox.render();

    final int prevTextZ = textZ_800bdf00;
    textZ_800bdf00 = 32;
    try {
      final String retryText = (this.selectedOption == 0 ? "> " : "") + I18n.translate("lod.ui.game_over.retry_battle");
      final String titleText = (this.selectedOption == 1 ? "> " : "") + I18n.translate("lod.ui.game_over.title_screen");
      renderText(retryText, centreScreenX_1f8003dc, boxY + 6, this.selectedOption == 0 ? SELECTED_OPTION_FONT : UNSELECTED_OPTION_FONT);
      renderText(titleText, centreScreenX_1f8003dc, boxY + 20, this.selectedOption == 1 ? SELECTED_OPTION_FONT : UNSELECTED_OPTION_FONT);
    } finally {
      textZ_800bdf00 = prevTextZ;
    }
  }

  private void cleanupBackground() {
    if(this.background != null) {
      this.background.delete();
      this.background = null;
    }

    this.gameOverMcq_800bdc3c = null;
  }

  @Override
  public void destroy() {
    this.cleanupBackground();
    this.promptBox = null;
  }

  @Override
  @Method(0x800c75fcL)
  public void tick() {
    super.tick();

    switch(this.loadingStage) {
      case 0 -> {
        if(Loader.getLoadingFileCount() == 0) {
          // Resetting unloads all items, monsters, etc., which a retry still needs
          if(!canRetry()) {
            resetSubmapToNewGame();
            this.submapReset = true;
          }

          resizeDisplay(640, 240);
          this.loadingStage = 1;
        }
      }

      case 1 -> {
        this.loadingStage = 2;
        loadDrgnFile(0, 6667).thenAccept(this::gameOverLoaded);
      }

      case 3 -> {
        deallocateRenderables(0xff);
        startFadeEffect(2, 10);
        this.loadingStage = 4;
      }

      // Game Over Screen
      case 4 -> {
        final boolean canRetry = canRetry();

        if(canRetry) {
          if(PLATFORM.isActionPressed(INPUT_ACTION_MENU_UP.get()) || PLATFORM.isActionPressed(INPUT_ACTION_MENU_DOWN.get())) {
            this.selectedOption ^= 1;
            playMenuSound(1);
          } else if(PLATFORM.isActionPressed(INPUT_ACTION_MENU_CONFIRM.get())) {
            this.retryRequested = this.selectedOption == 0;
            playMenuSound(2);
            this.loadingStage = 5;
            startFadeEffect(1, 10);
          } else if(PLATFORM.isActionPressed(INPUT_ACTION_MENU_BACK.get())) {
            this.selectedOption = 1;
            this.retryRequested = false;
            playMenuSound(3);
            this.loadingStage = 5;
            startFadeEffect(1, 10);
          }
        } else if(PLATFORM.isActionPressed(INPUT_ACTION_MENU_CONFIRM.get()) || PLATFORM.isActionPressed(INPUT_ACTION_MENU_BACK.get())) {
          this.retryRequested = false;
          playMenuSound(2);
          this.loadingStage = 5;
          startFadeEffect(1, 10);
        }

        this.renderGameOver();
        if(canRetry) {
          this.renderRetryPrompt();
        }
      }

      case 5 -> {
        if(fullScreenEffect_800bb140.currentColour_28 >= 0xff) {
          this.loadingStage = 6;
        }

        //LAB_800c7740
        this.renderGameOver();
        if(canRetry()) {
          this.renderRetryPrompt();
        }
      }

      case 6 -> {
        this.loadingStage = 7;
        deallocateRenderables(0xff);
        this.cleanupBackground();
        vsyncMode_8007a3b8 = 2;

        if(this.retryRequested && Battle.retryBattle()) {
          return;
        }

        if(!this.submapReset) {
          resetSubmapToNewGame();
          this.submapReset = true;
        }

        engineStateOnceLoaded_8004dd24 = CoreEngineStateTypes.TITLE.get();
      }
    }

    //LAB_800c7788
  }

  @Override
  public void updateDiscordRichPresence(final GameState52c gameState, final Activity activity) {
    activity.setDetails("Game Over");
    activity.setState(null);
  }

  @Override
  public GsRVIEW2 getCamera() {
    return null;
  }
}
