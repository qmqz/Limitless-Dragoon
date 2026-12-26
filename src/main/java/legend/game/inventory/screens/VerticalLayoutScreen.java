package legend.game.inventory.screens;

import it.unimi.dsi.fastutil.booleans.BooleanArrayList;
import it.unimi.dsi.fastutil.booleans.BooleanList;
import legend.core.MathHelper;
import legend.core.lang.TextComponent;
import legend.core.platform.input.InputAction;
import legend.game.inventory.screens.controls.Arrow;
import legend.game.inventory.screens.controls.Button;
import legend.game.inventory.screens.controls.Label;
import legend.game.inventory.screens.controls.Textbox;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

import static legend.game.sound.Audio.playMenuSound;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_BOTTOM;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_CONFIRM;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_DOWN;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_END;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_HOME;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_PAGE_DOWN;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_PAGE_UP;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_TOP;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_MENU_UP;

public class VerticalLayoutScreen extends MenuScreen {
  /** Points at the selected row */
  private final Arrow highlight;
  private int highlightedRow = -1;

  private int scroll;
  /** Allows list wrapping, but only on new input */
  private boolean allowWrapY = true;

  private final List<Label> rows = new ArrayList<>();
  private final List<Control> configControls = new ArrayList<>();
  private final BooleanList visible = new BooleanArrayList();

  protected final Arrow upArrow;
  protected final Arrow downArrow;

  public VerticalLayoutScreen() {
    this.highlight = this.addControl(new Arrow(Arrow.Direction.LEFT));

    this.upArrow = this.addControl(new Arrow(Arrow.Direction.UP));
    this.downArrow = this.addControl(new Arrow(Arrow.Direction.DOWN));
  }

  public void setRowVisible(final int index, final boolean visible) {
    if(this.visible.getBoolean(index) == visible) {
      return;
    }

    this.visible.set(index, visible);
    final int count = this.visibleRowCount();
    if(count == 0) {
      this.scroll = 0;
      this.highlightRow(-1);
    } else {
      // Keep the selection in view, choosing the next row (or the last) if it was hidden.
      final int selected = Math.min(this.findVisibleIndex(this.highlightedRow), count - 1);
      final int pageSize = Math.max(1, this.maxVisibleEntries());
      final int maxScroll = Math.max(0, count - pageSize);
      this.scroll = Math.min(this.scroll, Math.min(selected, maxScroll));
      this.scroll = Math.max(this.scroll, selected - pageSize + 1);
      this.highlightRow(this.findActualControlAtIndex(selected));
    }
    this.updateEntries();
  }

  protected float getSizeScale() {
    return this.getWidth() / 368.0f;
  }

  protected int getPadding() {
    return Math.round(32.0f * this.getSizeScale());
  }

  protected int getRowWidth() {
    return Math.round(320.0f * this.getSizeScale());
  }

  public <T extends Control> Label addRow(final TextComponent name, @Nullable final T control) {
    final Label label = this.addControl(new Label(name));
    label.setVerticalAlign(Label.VerticalAlign.CENTRE);
    label.setSize(this.getWidth() - this.getPadding() * 2, 11);
    label.setPos(this.getPadding(), 32 + this.rows.size() * 13);
    label.setScale(0.66f);

    if(control != null) {
      label.onGotFocus(() -> this.setFocus(control.isDisabled() ? null : control));

      control.setSize(Math.round(140 * this.getSizeScale()), 11);
      control.setPos(this.getWidth() - this.getPadding() * 2 - control.getWidth(), 0);
      control.setScale(0.66f);
      label.addControl(control);
      this.configControls.add(control);
    } else {
      this.configControls.add(null);
    }

    this.rows.add(label);
    this.visible.add(true);

    if(this.rows.size() == 1) {
      this.highlightRow(0);
    }

    this.updateEntries();
    return label;
  }

  @Nullable
  public Label getHighlightedRow() {
    return this.highlightedRow == -1 ? null : this.rows.get(this.highlightedRow);
  }

  private void highlightRow(final int index) {
    if(this.highlightedRow != index) {
      if(this.highlightedRow != -1 && this.configControls.get(this.highlightedRow) != null && this.configControls.get(this.highlightedRow).isHovered()) {
        this.configControls.get(this.highlightedRow).hoverOut();
      }

      this.highlightedRow = index;
      this.setFocus(null);
      if(index == -1) {
        return;
      }

      this.updateHighlightPosition();

      final Control current = this.configControls.get(this.highlightedRow);

      if(current != null && !current.isDisabled()) {
        current.hoverIn();

        if(!(current instanceof Textbox)) {
          current.focus();
        }
      }
    }
  }

  protected int maxVisibleEntries() {
    return (this.getHeight() - 44) / 14;
  }

  private int visibleRowCount() {
    int count = 0;
    for(int i = 0; i < this.visible.size(); i++) {
      if(this.visible.getBoolean(i)) {
        count++;
      }
    }
    return count;
  }

  private int findVisibleIndex(final int actualRow) {
    int visibleIndex = 0;
    for(int i = 0; i < actualRow && i < this.visible.size(); i++) {
      if(this.visible.getBoolean(i)) {
        visibleIndex++;
      }
    }
    return visibleIndex;
  }

  private int visibleEntries() {
    return Math.min(this.maxVisibleEntries(), Math.max(0, this.visibleRowCount() - this.scroll));
  }

  /// Finds the actual index of the control at this list index
  private int findActualControlAtIndex(final int index) {
    int visibleIndex = 0;
    for(int listIndex = 0; listIndex < this.rows.size(); listIndex++) {
      if(this.visible.getBoolean(listIndex)) {
        if(visibleIndex == index) {
          return listIndex;
        }
        visibleIndex++;
      }
    }

    return this.rows.size();
  }

  private void updateEntries() {
    for(int rowIndex = 0, visibleIndex = 0; rowIndex < this.rows.size(); rowIndex++) {
      final Control control = this.rows.get(rowIndex);
      final boolean visible = this.visible.getBoolean(rowIndex);

      if(!visible) {
        control.hide();
        continue;
      }

      if(visibleIndex >= this.scroll && visibleIndex < this.scroll + this.maxVisibleEntries()) {
        control.setY(32 + (visibleIndex - this.scroll) * 13);
        control.show();
      } else {
        control.hide();
      }

      visibleIndex++;
    }

    if(!this.rows.isEmpty() && this.highlightedRow != -1) {
      this.updateHighlightPosition();
      this.highlight.show();
    } else {
      this.highlight.hide();
    }

    this.upArrow.setVisibility(this.scroll > 0);
    this.downArrow.setVisibility(this.visibleRowCount() - this.scroll > this.maxVisibleEntries());
    this.updateArrowPositions();
  }

  /** Centre of the space between the controls and the right edge, used by the row and scroll arrows */
  protected int getArrowX() {
    return this.getWidth() - this.getPadding() + 7;
  }

  private void updateHighlightPosition() {
    final Label row = this.rows.get(this.highlightedRow);
    this.highlight.setCentre(this.getArrowX(), row.getY() + row.getHeight() / 2 + 1);
  }

  protected void updateArrowPositions() {
    this.upArrow.setCentre(this.getArrowX(), 22);
    this.downArrow.setCentre(this.getArrowX(), this.getHeight() - 18);
  }

  @Override
  protected void render() {

  }

  @Override
  protected InputPropagation mouseMove(final double x, final double y) {
    if(super.mouseMove(x, y) == InputPropagation.HANDLED) {
      return InputPropagation.HANDLED;
    }

    for(int i = 0; i < this.visibleEntries(); i++) {
      final int actualIndex = this.findActualControlAtIndex(this.scroll + i);

      if(actualIndex < this.rows.size() && MathHelper.inBox((int)x, (int)y, this.highlight.getX(), 30 + i * 13, this.highlight.getWidth(), 13) && this.highlightedRow != actualIndex) {
        playMenuSound(1);
        this.highlightRow(actualIndex);
        return InputPropagation.HANDLED;
      }
    }

    return InputPropagation.PROPAGATE;
  }

  @Override
  protected InputPropagation mouseScroll(final int deltaX, final int deltaY) {
    if(super.mouseScroll(deltaX, deltaY) == InputPropagation.HANDLED) {
      return InputPropagation.HANDLED;
    }

    final int visibleCount = this.visibleRowCount();
    if(visibleCount == 0) {
      return InputPropagation.HANDLED;
    }

    if(deltaY > 0 && this.scroll > 0) {
      playMenuSound(1);
      final int targetVis = Math.max(0, this.findVisibleIndex(this.highlightedRow) - 1);
      this.scroll--;
      this.updateEntries();
      final int actual = this.findActualControlAtIndex(targetVis);
      if(actual < this.rows.size()) {
        this.highlightRow(actual);
      }
    }

    if(deltaY < 0 && this.scroll < visibleCount - this.maxVisibleEntries()) {
      playMenuSound(1);
      final int targetVis = Math.min(visibleCount - 1, this.findVisibleIndex(this.highlightedRow) + 1);
      this.scroll++;
      this.updateEntries();
      final int actual = this.findActualControlAtIndex(targetVis);
      if(actual < this.rows.size()) {
        this.highlightRow(actual);
      }
    }

    return InputPropagation.HANDLED;
  }

  private void menuNavigateUp() {
    final int visibleCount = this.visibleRowCount();
    if(visibleCount == 0) {
      return;
    }

    final int curVis = this.findVisibleIndex(this.highlightedRow);
    if(curVis > this.scroll) {
      playMenuSound(1);
      this.highlightRow(this.findActualControlAtIndex(curVis - 1));
    } else if(this.scroll > 0) {
      playMenuSound(1);
      this.scroll--;
      this.updateEntries();
      this.highlightRow(this.findActualControlAtIndex(this.scroll));
    } else if(visibleCount > 1 && this.allowWrapY) {
      playMenuSound(1);
      this.scroll = Math.max(0, visibleCount - this.maxVisibleEntries());
      this.updateEntries();
      this.highlightRow(this.findActualControlAtIndex(visibleCount - 1));
    }
  }

  private void menuNavigateDown() {
    final int visibleCount = this.visibleRowCount();
    if(visibleCount == 0) {
      return;
    }

    final int curVis = this.findVisibleIndex(this.highlightedRow);
    final int visibleOnScreen = this.visibleEntries();
    if(curVis + 1 < this.scroll + visibleOnScreen) {
      playMenuSound(1);
      this.highlightRow(this.findActualControlAtIndex(curVis + 1));
    } else if(curVis + 1 < visibleCount) {
      playMenuSound(1);
      this.scroll++;
      this.updateEntries();
      this.highlightRow(this.findActualControlAtIndex(curVis + 1));
    } else if(visibleCount > 1 && this.allowWrapY) {
      playMenuSound(1);
      this.scroll = 0;
      this.updateEntries();
      this.highlightRow(this.findActualControlAtIndex(0));
    }
  }

  private void menuNavigatePageUp() {
    final int visibleCount = this.visibleRowCount();
    if(visibleCount == 0) {
      return;
    }

    final int curVis = this.findVisibleIndex(this.highlightedRow);
    if(this.scroll - this.maxVisibleEntries() > 0) {
      playMenuSound(1);
      final int targetVis = Math.max(0, curVis - this.maxVisibleEntries());
      this.scroll -= this.maxVisibleEntries();
      this.updateEntries();
      this.highlightRow(this.findActualControlAtIndex(targetVis));
    } else if(this.scroll != 0) {
      playMenuSound(1);
      final int targetVis = Math.max(0, curVis - this.scroll);
      this.scroll = 0;
      this.updateEntries();
      this.highlightRow(this.findActualControlAtIndex(targetVis));
    }
  }

  private void menuNavigatePageDown() {
    final int visibleCount = this.visibleRowCount();
    if(visibleCount == 0) {
      return;
    }

    final int curVis = this.findVisibleIndex(this.highlightedRow);
    final int maxScroll = Math.max(0, visibleCount - this.maxVisibleEntries());
    if(this.scroll + this.maxVisibleEntries() < maxScroll) {
      playMenuSound(1);
      final int targetVis = Math.min(visibleCount - 1, curVis + this.maxVisibleEntries());
      this.scroll += this.maxVisibleEntries();
      this.updateEntries();
      this.highlightRow(this.findActualControlAtIndex(targetVis));
    } else if(this.scroll < maxScroll) {
      playMenuSound(1);
      final int delta = maxScroll - this.scroll;
      final int targetVis = Math.min(visibleCount - 1, curVis + delta);
      this.scroll = maxScroll;
      this.updateEntries();
      this.highlightRow(this.findActualControlAtIndex(targetVis));
    }
  }

  private void menuNavigateTop() {
    if(this.visibleRowCount() == 0) {
      return;
    }

    final int targetRow = this.findActualControlAtIndex(this.scroll);
    if(targetRow < this.rows.size() && this.highlightedRow != targetRow) {
      playMenuSound(1);
      this.highlightRow(targetRow);
    }
  }

  private void menuNavigateBottom() {
    final int visibleOnScreen = this.visibleEntries();
    if(visibleOnScreen <= 0) {
      return;
    }

    final int targetRow = this.findActualControlAtIndex(this.scroll + visibleOnScreen - 1);
    if(targetRow < this.rows.size() && this.highlightedRow != targetRow) {
      playMenuSound(1);
      this.highlightRow(targetRow);
    }
  }

  private void menuNavigateHome() {
    if(this.visibleRowCount() == 0) {
      return;
    }

    final int firstRow = this.findActualControlAtIndex(0);
    if(firstRow < this.rows.size() && (this.highlightedRow != firstRow || this.scroll != 0)) {
      playMenuSound(1);
      this.scroll = 0;
      this.updateEntries();
      this.highlightRow(firstRow);
    }
  }

  private void menuNavigateEnd() {
    final int visibleCount = this.visibleRowCount();
    if(visibleCount == 0) {
      return;
    }

    final int lastRow = this.findActualControlAtIndex(visibleCount - 1);
    final int maxScroll = Math.max(0, visibleCount - this.maxVisibleEntries());
    if(lastRow < this.rows.size() && (this.highlightedRow != lastRow || this.scroll != maxScroll)) {
      playMenuSound(1);
      this.scroll = maxScroll;
      this.updateEntries();
      this.highlightRow(lastRow);
    }
  }

  @Override
  protected InputPropagation inputActionPressed(final InputAction action, final boolean repeat) {
    if(super.inputActionPressed(action, repeat) == InputPropagation.HANDLED) {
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

    if(action == INPUT_ACTION_MENU_TOP.get()) {
      this.menuNavigateTop();
      return InputPropagation.HANDLED;
    }

    if(action == INPUT_ACTION_MENU_BOTTOM.get()) {
      this.menuNavigateBottom();
      return InputPropagation.HANDLED;
    }

    if(action == INPUT_ACTION_MENU_HOME.get()) {
      this.menuNavigateHome();
      return InputPropagation.HANDLED;
    }

    if(action == INPUT_ACTION_MENU_END.get()) {
      this.menuNavigateEnd();
      return InputPropagation.HANDLED;
    }

    if(action == INPUT_ACTION_MENU_PAGE_UP.get()) {
      this.menuNavigatePageUp();
      return InputPropagation.HANDLED;
    }

    if(action == INPUT_ACTION_MENU_PAGE_DOWN.get()) {
      this.menuNavigatePageDown();
      return InputPropagation.HANDLED;
    }

    if(action == INPUT_ACTION_MENU_CONFIRM.get() && !repeat) {
      if(this.highlightedRow >= 0 && this.highlightedRow < this.configControls.size()) {
        final Control control = this.configControls.get(this.highlightedRow);
        if(control != null && !control.isDisabled()) {
          if(control instanceof final Button button) {
            this.deferAction(button::press);
          } else {
            this.deferAction(control::focus);
          }

          return InputPropagation.HANDLED;
        }
      }
    }

    return InputPropagation.PROPAGATE;
  }

  @Override
  protected InputPropagation inputActionReleased(final InputAction action) {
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
