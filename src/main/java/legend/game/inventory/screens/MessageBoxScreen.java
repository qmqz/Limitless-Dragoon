package legend.game.inventory.screens;

import legend.core.MathHelper;
import legend.core.lang.I18nText;
import legend.core.lang.TextComponent;
import legend.core.platform.input.InputAction;
import legend.core.platform.input.InputMod;
import legend.game.inventory.screens.controls.Highlight;
import legend.game.inventory.screens.controls.Panel;
import legend.game.types.MessageBox20;
import legend.game.types.MessageBoxResult;
import legend.game.types.MessageBoxType;

import java.util.Set;
import java.util.function.Consumer;

import static legend.core.GameEngine.DEFAULT_FONT;
import static legend.game.sound.Audio.playMenuSound;
import static legend.game.SItem.UI_TEXT_CENTERED;
import static legend.game.SItem.UI_TEXT_SELECTED_CENTERED;
import static legend.game.SItem.menuStack;
import static legend.game.SItem.messageBox;
import static legend.game.SItem.setMessageBoxOptions;
import static legend.game.SItem.setMessageBoxText;
import static legend.game.Text.renderText;
import static legend.game.Text.textZ_800bdf00;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_BACK;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_CONFIRM;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_DOWN;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_UP;

public class MessageBoxScreen extends MenuScreen {
  private final MessageBox20 messageBox = new MessageBox20();
  private final Consumer<MessageBoxResult> onResult;
  private MessageBoxResult result;
  /** Allows list wrapping, but only on new input */
  private boolean allowWrapY = true;
  private Panel dynamicPanel;

  public MessageBoxScreen(final String text, final MessageBoxType type, final Consumer<MessageBoxResult> onResult) {
    this(text, new I18nText("lod_core.ui.message_box.yes"), new I18nText("lod_core.ui.message_box.no"), type, onResult);
  }

  public MessageBoxScreen(final String text, final TextComponent yes, final TextComponent no, final MessageBoxType type, final Consumer<MessageBoxResult> onResult) {
    setMessageBoxText(this.messageBox, text, type);
    setMessageBoxOptions(this.messageBox, yes, no);
    this.onResult = onResult;

    if(this.messageBox.text_00 != null) {
      int maxW = 0;
      for(final String line : this.messageBox.text_00) {
        maxW = Math.max(maxW, DEFAULT_FONT.textWidth(line));
      }
      if(this.messageBox.text_00.length > 2 || maxW > 148) {
        final int w = Math.max(170, Math.min(330, maxW + 32));
        final int h = this.messageBox.text_00.length * 12 + (type == MessageBoxType.CONFIRMATION ? 48 : 26);
        final int px = (368 - w) / 2;
        final int py = (240 - h) / 2;
        this.dynamicPanel = this.addControl(Panel.panel());
        this.dynamicPanel.setPos(px, py);
        this.dynamicPanel.setSize(w, h);
        this.dynamicPanel.setZ(32);
        this.messageBox.state_0c = 3;
      }
    }
  }

  private int selectionY() {
    if(this.dynamicPanel != null) {
      return this.dynamicPanel.getY() + 12 + this.messageBox.text_00.length * 12 + 5;
    }
    return this.messageBox.y_1e + 21 + this.messageBox.text_00.length * 12 / 2 - (this.messageBox.text_00.length - 1) * 3;
  }

  private int selectionCenterX() {
    if(this.dynamicPanel != null) {
      return this.dynamicPanel.getX() + this.dynamicPanel.getWidth() / 2;
    }
    return this.messageBox.x_1c + 60;
  }

  @Override
  protected void delete() {
    super.delete();
    this.messageBox.delete();
  }

  @Override
  protected void render() {
    if(this.dynamicPanel != null) {
      if(this.messageBox.state_0c == 4) {
        this.messageBox.state_0c = 0;
      }
      if(this.messageBox.state_0c == 0) {
        menuStack.popScreen();
        this.onResult.accept(this.result);
        return;
      }
      final int centerX = this.selectionCenterX();
      int y = this.dynamicPanel.getY() + 12;
      textZ_800bdf00 = 31;
      for(final String line : this.messageBox.text_00) {
        renderText(line, centerX, y, UI_TEXT_CENTERED);
        y += 12;
      }
      if(this.messageBox.type_15 == MessageBoxType.CONFIRMATION) {
        final int selY = this.selectionY();
        if(this.messageBox.highlightRenderable_04 == null) {
          this.messageBox.highlightRenderable_04 = new Highlight();
          final int hw = Math.max(DEFAULT_FONT.textWidth(this.messageBox.yes.get()), DEFAULT_FONT.textWidth(this.messageBox.no.get())) + 12;
          this.messageBox.highlightRenderable_04.setSize(hw, DEFAULT_FONT.textHeight(this.messageBox.yes.get()));
          this.messageBox.highlightRenderable_04.setPos(centerX - hw / 2, this.messageBox.menuIndex_18 == 0 ? selY - 2 : selY + 12);
          this.messageBox.highlightRenderable_04.setZ(31);
        }
        this.messageBox.highlightRenderable_04.render(this.messageBox.highlightRenderable_04.getX(), this.messageBox.highlightRenderable_04.getY() + 2);
        textZ_800bdf00 = 30;
        renderText(this.messageBox.yes.get(), centerX, selY, this.messageBox.menuIndex_18 == 0 ? UI_TEXT_SELECTED_CENTERED : UI_TEXT_CENTERED);
        renderText(this.messageBox.no.get(), centerX, selY + 14, this.messageBox.menuIndex_18 == 0 ? UI_TEXT_CENTERED : UI_TEXT_SELECTED_CENTERED);
      }
      textZ_800bdf00 = 33;
      return;
    }

    messageBox(this.messageBox);

    if(this.messageBox.state_0c == 0) {
      menuStack.popScreen();
      this.onResult.accept(this.result);
    }
  }

  @Override
  protected InputPropagation mouseMove(final double x, final double y) {
    if(super.mouseMove(x, y) == InputPropagation.HANDLED) {
      return InputPropagation.HANDLED;
    }

    if(this.messageBox.state_0c != 3) {
      return InputPropagation.PROPAGATE;
    }

    // Yes/no
    if(this.messageBox.type_15 == MessageBoxType.CONFIRMATION) {
      final int selectionY = this.selectionY();
      final int boxX = this.selectionCenterX() - 56;

      if(this.messageBox.menuIndex_18 != 0 && MathHelper.inBox((int)x, (int)y, boxX, selectionY, 112, 14)) {
        playMenuSound(1);
        this.messageBox.menuIndex_18 = 0;

        if(this.messageBox.highlightRenderable_04 != null) {
          this.messageBox.highlightRenderable_04.setY(selectionY - 2);
        }
      } else if(this.messageBox.menuIndex_18 != 1 && MathHelper.inBox((int)x, (int)y, boxX, selectionY + 14, 112, 14)) {
        playMenuSound(1);
        this.messageBox.menuIndex_18 = 1;

        if(this.messageBox.highlightRenderable_04 != null) {
          this.messageBox.highlightRenderable_04.setY(selectionY + 12);
        }
      }
    }

    return InputPropagation.PROPAGATE;
  }

  @Override
  protected InputPropagation mouseClick(final double x, final double y, final int button, final Set<InputMod> mods) {
    if(super.mouseClick(x, y, button, mods) == InputPropagation.HANDLED) {
      return InputPropagation.HANDLED;
    }

    if(this.messageBox.state_0c != 3) {
      return InputPropagation.PROPAGATE;
    }

    if(this.messageBox.type_15 == MessageBoxType.ALERT) {
      playMenuSound(2);
      this.result = MessageBoxResult.YES;
      this.messageBox.state_0c = 4;
    } else if(this.messageBox.type_15 == MessageBoxType.CONFIRMATION) {
      // Yes/no
      final int selectionY = this.selectionY();
      final int boxX = this.selectionCenterX() - 56;

      if(MathHelper.inBox((int)x, (int)y, boxX, selectionY, 112, 14)) {
        playMenuSound(2);
        this.messageBox.menuIndex_18 = 0;

        if(this.messageBox.highlightRenderable_04 != null) {
          this.messageBox.highlightRenderable_04.setY(selectionY - 2);
        }

        this.result = MessageBoxResult.YES;
        this.messageBox.state_0c = 4;
      } else if(MathHelper.inBox((int)x, (int)y, boxX, selectionY + 14, 112, 14)) {
        playMenuSound(2);
        this.messageBox.menuIndex_18 = 1;

        if(this.messageBox.highlightRenderable_04 != null) {
          this.messageBox.highlightRenderable_04.setY(selectionY + 12);
        }

        this.result = MessageBoxResult.NO;
        this.messageBox.state_0c = 4;
      }
    }

    return InputPropagation.PROPAGATE;
  }

  private void menuNavigateUp() {
    if(this.messageBox.menuIndex_18 != 0) {
      playMenuSound(1);
      this.messageBox.menuIndex_18 = 0;
    } else if(this.allowWrapY) {
      playMenuSound(1);
      this.messageBox.menuIndex_18 = 1;
    }

    final int selectionY = this.selectionY();
    if(this.messageBox.highlightRenderable_04 != null) {
      this.messageBox.highlightRenderable_04.setY(this.messageBox.menuIndex_18 == 0 ? selectionY - 2 : selectionY + 12);
    }
  }

  private void menuNavigateDown() {
    if(this.messageBox.menuIndex_18 != 1) {
      playMenuSound(1);
      this.messageBox.menuIndex_18 = 1;
    } else if(this.allowWrapY) {
      playMenuSound(1);
      this.messageBox.menuIndex_18 = 0;
    }

    final int selectionY = this.selectionY();
    if(this.messageBox.highlightRenderable_04 != null) {
      this.messageBox.highlightRenderable_04.setY(this.messageBox.menuIndex_18 == 0 ? selectionY - 2 : selectionY + 12);
    }
  }

  private void menuSelect() {
    playMenuSound(2);

    if(this.messageBox.menuIndex_18 == 0) {
      this.result = MessageBoxResult.YES;
    } else {
      this.result = MessageBoxResult.NO;
    }

    this.messageBox.state_0c = 4;
  }

  private void menuCancel() {
    playMenuSound(3);

    this.result = MessageBoxResult.CANCEL;

    this.messageBox.state_0c = 4;
  }

  private boolean skipInput() {
    return this.messageBox.state_0c != 3;
  }

  @Override
  protected boolean propagateRender() {
    return true;
  }

  @Override
  public InputPropagation inputActionPressed(final InputAction action, final boolean repeat) {
    if(super.inputActionPressed(action, repeat) == InputPropagation.HANDLED) {
      return InputPropagation.HANDLED;
    }

    if(this.skipInput()) {
      return InputPropagation.PROPAGATE;
    }

    if(this.messageBox.type_15 == MessageBoxType.ALERT) {
      if((action == INPUT_ACTION_MENU_CONFIRM.get() || action == INPUT_ACTION_MENU_BACK.get()) && !repeat) {
        playMenuSound(2);
        this.result = MessageBoxResult.YES;
        this.messageBox.state_0c = 4;
      }
      return InputPropagation.HANDLED;
    }

    if(this.messageBox.type_15 == MessageBoxType.CONFIRMATION) {
      if(action == INPUT_ACTION_MENU_CONFIRM.get() && !repeat) {
        this.menuSelect();
        return InputPropagation.HANDLED;
      }

      if(action == INPUT_ACTION_MENU_BACK.get() && !repeat) {
        this.menuCancel();
        return InputPropagation.HANDLED;
      }

      if(action == INPUT_ACTION_MENU_UP.get()) {
        this.menuNavigateUp();
        this.allowWrapY = false;
        return InputPropagation.HANDLED;
      }

      if(action == INPUT_ACTION_MENU_DOWN.get()) {
        this.menuNavigateDown();
        this.allowWrapY = false;
        return InputPropagation.HANDLED;
      }
    }

    return InputPropagation.PROPAGATE;
  }

  @Override
  public InputPropagation inputActionReleased(final InputAction action) {
    if(super.inputActionReleased(action) == InputPropagation.HANDLED) {
      return InputPropagation.HANDLED;
    }

    if(action == INPUT_ACTION_MENU_UP.get() || action == INPUT_ACTION_MENU_DOWN.get()) {
      this.allowWrapY = true;
      return InputPropagation.HANDLED;
    }

    return InputPropagation.PROPAGATE;
  }
}
