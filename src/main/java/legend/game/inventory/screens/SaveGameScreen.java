package legend.game.inventory.screens;

import legend.core.IoHelper;
import legend.core.lang.I18nText;
import legend.core.lang.RawText;
import legend.core.lang.TextComponent;
import legend.game.i18n.I18n;
import legend.game.inventory.screens.controls.Background;
import legend.game.inventory.screens.controls.BigList;
import legend.game.inventory.screens.controls.BlankSaveCard;
import legend.game.inventory.screens.controls.Glyph;
import legend.game.inventory.screens.controls.InvalidSaveCard;
import legend.game.saves.Campaign;
import legend.game.saves.InvalidSaveException;
import legend.game.saves.InvalidSavedGame;
import legend.game.saves.SaveFailedException;
import legend.game.saves.SaveRenamer;
import legend.game.saves.SavedGame;
import legend.game.types.MessageBoxResult;
import legend.game.types.MessageBoxType;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;

import static legend.core.GameEngine.SAVES;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.FullScreenEffects.fullScreenEffect_800bb140;
import static legend.game.FullScreenEffects.startFadeEffect;
import static legend.game.Menus.deallocateRenderables;
import static legend.game.SItem.UI_TEXT_CENTERED;
import static legend.game.SItem.menuStack;
import static legend.game.Scus94491BpeSegment_800b.campaignType;
import static legend.game.Scus94491BpeSegment_800b.gameState_800babc8;
import static legend.game.Text.renderText;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_ADVANCED;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_BACK;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_DELETE;
import static legend.game.sound.Audio.playMenuSound;

public class SaveGameScreen extends MenuScreen {
  private static final Logger LOGGER = LogManager.getFormatterLogger(SaveGameScreen.class);

  private final BigList<CompletableFuture<SavedGame>> saveList;
  private Control saveCard;
  private final List<CompletableFuture<SavedGame>> saves;

  private final Runnable unload;
  private final boolean fadeOutOnClose;
  private boolean closing;

  private volatile boolean updateSave;

  public SaveGameScreen(final Runnable unload) {
    this(unload, false);
  }

  public SaveGameScreen(final Runnable unload, final boolean fadeOutOnClose) {
    this.unload = unload;
    this.fadeOutOnClose = fadeOutOnClose;

    deallocateRenderables(0xff);
    startFadeEffect(2, 10);

    this.addControl(new Background());

    // Bottom line
    this.addControl(Glyph.glyph(78)).setPos(26, 155);
    this.addControl(Glyph.glyph(79)).setPos(192, 155);

    this.saveList = this.addControl(new BigList<>(savedGame -> {
      if(savedGame == null) {
        return new I18nText("lod_core.ui.save_game.new_save");
      }

      return switch(savedGame.state()) {
        case RUNNING -> new I18nText("lod_core.ui.save_game.loading");
        case SUCCESS -> {
          final SavedGame resolved = savedGame.resultNow();
          yield resolved != null ? saveNameText(savedGame) : new I18nText("lod_core.ui.load_game.invalid_save");
        }
        case FAILED, CANCELLED -> new I18nText("lod_core.ui.load_game.invalid_save");
      };
    }));

    this.saveList.setPos(16, 16);
    this.saveList.setSize(360, 144);
    this.saveList.onHighlight(this::onHighlight);
    this.saveList.onSelection(save -> {
      if(save == null) {
        this.onSelection(null);
      } else {
        switch(save.state()) {
          case SUCCESS -> {
            final SavedGame resolved = save.resultNow();
            if(resolved != null) {
              this.onSelection(resolved);
            } else {
              playMenuSound(40);
            }
          }
          case FAILED -> {
            LOGGER.error("Failed to load save", save.exceptionNow());
            playMenuSound(40);
          }
          case RUNNING, CANCELLED -> playMenuSound(40);
        }
      }
    });
    this.setFocus(this.saveList);

    this.saveList.addEntry(null);

    this.saves = gameState_800babc8.campaign.loadAllSaves();
    for(final CompletableFuture<SavedGame> save : this.saves) {
      this.saveList.addEntry(save);
    }

    this.addHotkey(new I18nText("lod_core.ui.save_game.rename"), INPUT_ACTION_MENU_ADVANCED, this::menuRename);
    this.addHotkey(new I18nText("lod_core.ui.save_game.delete"), INPUT_ACTION_MENU_DELETE, this::menuDelete);
    this.addHotkey(new I18nText("lod_core.ui.save_game.back"), INPUT_ACTION_MENU_BACK, this::menuEscape);
  }

  /**
   * Safely slugifies a save display name into a single filesystem-safe stem (Upstream #2053).
   * Rejects blank input and path traversal tokens.
   */
  public static String slugifySaveName(@Nullable final String rawName) {
    if(rawName == null) {
      throw new IllegalArgumentException("Save name must not be null");
    }

    final String trimmed = rawName.strip();
    if(trimmed.isEmpty()) {
      throw new IllegalArgumentException("Save name must not be blank");
    }

    if(trimmed.contains("..") || trimmed.indexOf('/') >= 0 || trimmed.indexOf('\\') >= 0 || trimmed.indexOf(':') >= 0 || trimmed.indexOf('\0') >= 0) {
      throw new IllegalArgumentException("Save name contains invalid path characters: " + rawName);
    }

    String slug = IoHelper.slugName(trimmed)
      .replaceAll("[^a-z0-9_]", "_")
      .replaceAll("_+", "_")
      .replaceAll("^_+|_+$", "");

    if(slug.length() > 64) {
      slug = slug.substring(0, 64).replaceAll("_+$", "");
    }

    if(slug.isEmpty()) {
      throw new IllegalArgumentException("Save name has no valid filename characters: " + rawName);
    }

    return slug;
  }

  private static void validateSaveFileStem(final String fileName) {
    if(fileName == null || fileName.isBlank()) {
      throw new IllegalArgumentException("Save filename must not be blank");
    }

    if(fileName.contains("..") || fileName.indexOf('/') >= 0 || fileName.indexOf('\\') >= 0 || fileName.indexOf(':') >= 0 || fileName.indexOf('\0') >= 0) {
      throw new IllegalArgumentException("Invalid save filename: " + fileName);
    }
  }

  /**
   * Renames {@code <oldFileName>.dsav} inside {@code campaignDir}, and the name stored in it, refusing path
   * traversal and collisions with another existing save (Upstream #2053).
   */
  public static Path renameSaveFile(final Path campaignDir, final String oldFileName, final String newDisplayName) throws IOException {
    if(campaignDir == null) {
      throw new IllegalArgumentException("Campaign directory must not be null");
    }

    validateSaveFileStem(oldFileName);
    slugifySaveName(newDisplayName); // Rejects names that can't be used
    final String newName = newDisplayName.strip();
    // Has to be the same filename that a new save with this name would get
    final String newFileName = IoHelper.slugName(newName);
    validateSaveFileStem(newFileName);
    final Path normalizedDir = campaignDir.toAbsolutePath().normalize();
    final Path source = normalizedDir.resolve(oldFileName + ".dsav").normalize();
    final Path target = normalizedDir.resolve(newFileName + ".dsav").normalize();

    if(!normalizedDir.equals(source.getParent()) || !normalizedDir.equals(target.getParent())) {
      throw new IllegalArgumentException("Save rename escapes campaign directory");
    }

    if(!Files.exists(source)) {
      throw new IOException("Save file does not exist: " + source.getFileName());
    }

    SaveRenamer.rename(source, target, newName);
    return target;
  }

  /** Renames a save and updates {@code save}, so that everything using it sees the new name and filename */
  static void renameSave(final Campaign campaign, final CompletableFuture<SavedGame> save, final String newName) throws IOException {
    final String fileName = renameSaveFile(campaign.path, save.resultNow().fileName, newName).getFileName().toString();
    final String stem = fileName.substring(0, fileName.lastIndexOf('.'));

    SavedGame renamed;
    try {
      renamed = campaign.loadGame(stem);
    } catch(final InvalidSaveException e) {
      renamed = new InvalidSavedGame(campaign, stem, e);
    }

    save.obtrudeValue(renamed);
  }

  /** Reads the name each time it's drawn, because saves can be renamed */
  static TextComponent saveNameText(final CompletableFuture<SavedGame> save) {
    return () -> save.resultNow().saveName;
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
        renameSave(savedGame.campaign, selectedSave, newName);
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
          this.saveCard = this.addControl(new InvalidSaveCard());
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

  @Override
  public void setFocus(@Nullable final Control control) {
    super.setFocus(this.saveList);
  }

  @Override
  protected void render() {
    renderText(I18n.translate("lod_core.ui.save_game.save_game"), 188, 10, UI_TEXT_CENTERED);

    synchronized(this.saveList) {
      if(this.updateSave) {
        this.onHighlight(this.saveList.getSelected());
        this.updateSave = false;
      }
    }

    if(this.closing && fullScreenEffect_800bb140.currentColour_28 >= 0xff) {
      this.closing = false;
      this.unload.run();
    }
  }

  private void onSelection(@Nullable final SavedGame save) {
    if(this.closing) {
      return;
    }

    playMenuSound(2);

    if(save == null) {
      menuStack.pushScreen(new InputBoxScreen(new I18nText("lod_core.ui.save_game.save_name"), SAVES.generateSaveName(this.saves, gameState_800babc8), this::onNewSaveResult));
    } else {
      menuStack.pushScreen(new MessageBoxScreen(I18n.translate("lod_core.ui.save_game.overwrite_confirm"), MessageBoxType.CONFIRMATION, result -> this.onOverwriteResult(result, save)));
    }
  }

  private void onNewSaveResult(final MessageBoxResult result, final String name) {
    if(result == MessageBoxResult.YES) {
      if(name == null || IoHelper.slugName(name).isBlank()) {
        menuStack.pushScreen(new MessageBoxScreen(I18n.translate("lod_core.ui.save_game.save_failed"), MessageBoxType.ALERT, result1 -> { }));
        return;
      }

      if(gameState_800babc8.campaign.saveExists(name)) {
        menuStack.pushScreen(new MessageBoxScreen(I18n.translate("lod_core.ui.save_game.save_name_in_use"), MessageBoxType.ALERT, result1 -> { }));
        return;
      }

      try {
        SAVES.newSave(name, campaignType.get(), currentEngineState_8004dd04, gameState_800babc8);
        this.close();
      } catch(final SaveFailedException e) {
        menuStack.pushScreen(new MessageBoxScreen(I18n.translate("lod_core.ui.save_game.save_failed"), MessageBoxType.ALERT, r -> { }));
        LOGGER.error("Failed to save game", e);
      }
    }
  }

  private void onOverwriteResult(final MessageBoxResult result, final SavedGame save) {
    if(result == MessageBoxResult.YES) {
      try {
        SAVES.overwriteSave(save.fileName, save.saveName, campaignType.get(), currentEngineState_8004dd04, gameState_800babc8);
        this.close();
      } catch(final SaveFailedException e) {
        menuStack.pushScreen(new MessageBoxScreen(I18n.translate("lod_core.ui.save_game.save_failed"), MessageBoxType.ALERT, r -> { }));
        LOGGER.error("Failed to save game", e);
      }
    }
  }

  private void menuDelete() {
    if(this.closing) {
      return;
    }

    playMenuSound(40);

    final CompletableFuture<SavedGame> selectedSave = this.saveList.getSelected();
    if(selectedSave == null) {
      return;
    }

    // Account for the "New Save" entry at index 0
    if(this.saveList.size() <= 2) {
      menuStack.pushScreen(new MessageBoxScreen(I18n.translate("lod_core.ui.save_game.cannot_delete_last_save"), MessageBoxType.ALERT, result -> {}));
      return;
    }

    if(selectedSave.state() == Future.State.SUCCESS) {
      final SavedGame savedGame = selectedSave.resultNow();
      if(savedGame == null) {
        return;
      }

      menuStack.pushScreen(new MessageBoxScreen(I18n.translate("lod_core.ui.save_game.delete_confirm"), MessageBoxType.CONFIRMATION, result -> {
        if(result == MessageBoxResult.YES) {
          try {
            savedGame.campaign.deleteSave(savedGame.fileName);
            synchronized(this.saveList) {
              this.saves.removeIf(save -> save == selectedSave || (save.state() == Future.State.SUCCESS && save.resultNow() != null && save.resultNow().fileName.equals(savedGame.fileName)));
              this.saveList.removeEntry(selectedSave);
            }
          } catch(final IOException e) {
            LOGGER.error("Failed to delete save", e);
            this.deferAction(() -> menuStack.pushScreen(new MessageBoxScreen(I18n.translate("lod_core.ui.save_game.delete_fail"), MessageBoxType.ALERT, result1 -> {})));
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

    playMenuSound(3);
    this.close();
  }

  private void close() {
    if(this.fadeOutOnClose) {
      startFadeEffect(1, 10);
      this.closing = true;
    } else {
      this.unload.run();
    }
  }
}
