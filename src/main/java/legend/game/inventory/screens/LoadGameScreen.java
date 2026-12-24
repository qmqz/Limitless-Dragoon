package legend.game.inventory.screens;

import legend.core.lang.I18nText;
import legend.core.lang.RawText;
import legend.game.i18n.I18n;
import legend.game.inventory.screens.controls.Background;
import legend.game.inventory.screens.controls.BigList;
import legend.game.inventory.screens.controls.BlankSaveCard;
import legend.game.inventory.screens.controls.Glyph;
import legend.game.inventory.screens.controls.InvalidSaveCard;
import legend.game.saves.Campaign;
import legend.game.saves.SavedGame;
import legend.game.types.MessageBoxResult;
import legend.game.types.MessageBoxType;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.function.Consumer;

import static legend.game.sound.Audio.playMenuSound;
import static legend.game.FullScreenEffects.fullScreenEffect_800bb140;
import static legend.game.FullScreenEffects.startFadeEffect;
import static legend.game.Menus.deallocateRenderables;
import static legend.game.SItem.UI_TEXT_CENTERED;
import static legend.game.SItem.menuStack;
import static legend.game.Text.renderText;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_ADVANCED;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_BACK;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_DELETE;

public class LoadGameScreen extends MenuScreen {
  private static final Logger LOGGER = LogManager.getFormatterLogger(LoadGameScreen.class);
  private static final String LOAD_GAME_TITLE_KEY = "lod_core.ui.load_game.load_game";

  private final Campaign campaign;
  private final BigList<CompletableFuture<SavedGame>> saveList;
  private Control saveCard;
  private final Consumer<SavedGame> saveSelected;
  private final Runnable closed;
  private boolean closing;

  private volatile boolean updateSave;

  public LoadGameScreen(final List<CompletableFuture<SavedGame>> saves, final Consumer<SavedGame> saveSelected, final Runnable closed, final Campaign campaign) {
    this.saveSelected = saveSelected;
    this.closed = closed;
    this.campaign = campaign;

    deallocateRenderables(0xff);

    this.addControl(new Background());

    // Bottom line
    this.addControl(Glyph.glyph(78)).setPos(26, 155);
    this.addControl(Glyph.glyph(79)).setPos(192, 155);

    this.saveList = this.addControl(new BigList<>(savedGame -> {
      if(savedGame == null) {
        return new I18nText("lod_core.ui.load_game.invalid_save");
      }

      return switch(savedGame.state()) {
        case RUNNING -> new I18nText("lod_core.ui.load_game.loading");
        case SUCCESS -> {
          final SavedGame resolved = savedGame.resultNow();
          yield resolved != null ? SaveGameScreen.saveNameText(savedGame) : new I18nText("lod_core.ui.load_game.invalid_save");
        }
        case FAILED, CANCELLED -> new I18nText("lod_core.ui.load_game.invalid_save");
      };
    }));

    this.saveList.setPos(16, 16);
    this.saveList.setSize(360, 144);
    this.saveList.onHighlight(this::onHighlight);
    this.saveList.onSelection(save -> {
      if(save == null) {
        playMenuSound(40);
        return;
      }

      switch(save.state()) {
        case SUCCESS -> {
          final SavedGame resolved = save.resultNow();
          if(resolved != null) {
            this.onSelection(resolved);
          } else {
            playMenuSound(4);
            menuStack.pushScreen(new MessageBoxScreen(I18n.translate("lod_core.ui.load_game.load_fail"), MessageBoxType.ALERT, result -> { }));
          }
        }
        case FAILED -> {
          LOGGER.error("Failed to load save", save.exceptionNow());
          playMenuSound(4);
          menuStack.pushScreen(new MessageBoxScreen(I18n.translate("lod_core.ui.load_game.load_fail"), MessageBoxType.ALERT, result -> { }));
        }
        case CANCELLED -> {
          playMenuSound(4);
          menuStack.pushScreen(new MessageBoxScreen(I18n.translate("lod_core.ui.load_game.load_fail"), MessageBoxType.ALERT, result -> { }));
        }
        case RUNNING -> playMenuSound(40);
      }
    });
    this.setFocus(this.saveList);

    for(final CompletableFuture<SavedGame> save : saves) {
      this.saveList.addEntry(save);
    }

    this.addHotkey(new I18nText("lod_core.ui.save_game.rename"), INPUT_ACTION_MENU_ADVANCED, this::menuRename);
    this.addHotkey(new I18nText("lod_core.ui.load_game.delete"), INPUT_ACTION_MENU_DELETE, this::menuDelete);
    this.addHotkey(new I18nText("lod_core.ui.load_game.back"), INPUT_ACTION_MENU_BACK, this::menuEscape);
  }

  private void menuRename() {
    if(this.closing) {
      return;
    }

    final CompletableFuture<SavedGame> selectedSave = this.saveList.getSelected();
    if(selectedSave == null || selectedSave.state() != Future.State.SUCCESS) {
      playMenuSound(40);
      return;
    }

    final SavedGame savedGame = selectedSave.resultNow();
    if(savedGame == null) {
      playMenuSound(40);
      return;
    }

    playMenuSound(2);
    menuStack.pushScreen(new InputBoxScreen(new I18nText("lod_core.ui.save_game.rename_save"), savedGame.saveName, (result, newName) -> {
      if(result != MessageBoxResult.YES) {
        return;
      }

      try {
        SaveGameScreen.renameSave(this.campaign, selectedSave, newName);
        this.updateSave = true;
        this.deferAction(() -> menuStack.pushScreen(new MessageBoxScreen("Save renamed", MessageBoxType.ALERT, r -> { })));
      } catch(final FileAlreadyExistsException e) {
        this.deferAction(() -> menuStack.pushScreen(new MessageBoxScreen(I18n.translate("lod_core.ui.save_game.save_name_in_use"), MessageBoxType.ALERT, r -> { })));
      } catch(final IllegalArgumentException | IOException e) {
        LOGGER.error("Failed to rename save", e);
        this.deferAction(() -> menuStack.pushScreen(new MessageBoxScreen("Failed to rename save", MessageBoxType.ALERT, r -> { })));
      }
    }));
  }

  private void onHighlight(@Nullable final CompletableFuture<SavedGame> save) {
    synchronized(this.saveList) {
      if(this.saveCard != null) {
        this.removeControl(this.saveCard);
      }

      if(save != null && save.state() == Future.State.SUCCESS) {
        final SavedGame resolved = save.resultNow();
        if(resolved != null) {
          this.saveCard = this.addControl(resolved.createSaveCard());
          this.saveCard.alwaysReceiveInput();
        } else {
          this.saveCard = this.addControl(new InvalidSaveCard(save.exceptionNow()));
        }
      } else if(save != null && save.state() == Future.State.FAILED) {
        LOGGER.error("Failed to load save", save.exceptionNow());
        this.saveCard = this.addControl(new InvalidSaveCard());
      } else if(save != null && save.state() == Future.State.CANCELLED) {
        this.saveCard = this.addControl(new InvalidSaveCard());
      } else {
        this.saveCard = this.addControl(new BlankSaveCard());

        if(save != null) {
          save.whenCompleteAsync((f, err) -> {
            synchronized(this.saveList) {
              if(this.saveList.getSelected() == save) {
                this.updateSave = true;
              } else if(err != null) {
                LOGGER.error("Failed to load save", err);
              }
            }
          });
        }
      }

      this.saveCard.setPos(16, 160);
    }
  }

  private void onSelection(final SavedGame save) {
    if(this.closing) {
      return;
    }

    if(save.isValid()) {
      playMenuSound(2);
      menuStack.pushScreen(new MessageBoxScreen(I18n.translate("lod_core.ui.load_game.load_confirm"), MessageBoxType.CONFIRMATION, result -> this.onMessageboxResult(result, save)));
    } else {
      playMenuSound(4);
      menuStack.pushScreen(new MessageBoxScreen(I18n.translate("lod_core.ui.load_game.load_fail"), MessageBoxType.ALERT, result -> { }));
    }
  }

  private void onMessageboxResult(final MessageBoxResult result, final SavedGame save) {
    if(result == MessageBoxResult.YES) {
      this.saveSelected.accept(save);
    }
  }

  @Override
  public void setFocus(@Nullable final Control control) {
    super.setFocus(this.saveList);
  }

  @Override
  protected void render() {
    final String title = I18n.translate(LOAD_GAME_TITLE_KEY);
    renderText(title == null || title.equals(LOAD_GAME_TITLE_KEY) ? "Load Game" : title, 188, 10, UI_TEXT_CENTERED);

    synchronized(this.saveList) {
      if(this.updateSave) {
        this.onHighlight(this.saveList.getSelected());
        this.updateSave = false;
      }
    }

    if(this.closing && fullScreenEffect_800bb140.currentColour_28 >= 0xff) {
      this.closing = false;
      this.closed.run();
    }
  }

  private void menuDelete() {
    if(this.closing) {
      return;
    }

    playMenuSound(40);

    if(this.saveList.size() == 1) {
      menuStack.pushScreen(new MessageBoxScreen(I18n.translate("lod_core.ui.load_game.cannot_delete_last_save"), MessageBoxType.ALERT, result -> {}));
      return;
    }

    final CompletableFuture<SavedGame> selectedSave = this.saveList.getSelected();
    if(selectedSave == null) {
      return;
    }

    if(selectedSave.state() == Future.State.SUCCESS) {
      final SavedGame savedGame = selectedSave.resultNow();
      if(savedGame == null) {
        return;
      }

      menuStack.pushScreen(new MessageBoxScreen(I18n.translate("lod_core.ui.load_game.delete_confirm"), MessageBoxType.CONFIRMATION, result -> {
        if(result == MessageBoxResult.YES) {
          try {
            this.campaign.deleteSave(savedGame.fileName);
            synchronized(this.saveList) {
              this.saveList.removeEntry(selectedSave);
            }
          } catch(final IOException e) {
            LOGGER.error("Failed to delete save", e);
            this.deferAction(() -> menuStack.pushScreen(new MessageBoxScreen(I18n.translate("lod_core.ui.load_game.delete_fail"), MessageBoxType.ALERT, result1 -> {})));
          }
        }
      }));
    } else if(selectedSave.state() == Future.State.FAILED) {
      LOGGER.error("Failed to load save", selectedSave.exceptionNow());
    }
  }

  private void menuEscape() {
    if(this.closing) {
      return;
    }

    startFadeEffect(1, 5);
    playMenuSound(3);
    this.closing = true;
  }
}
