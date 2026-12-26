package legend.game.inventory.screens.controls;

import legend.core.lang.TextComponent;
import legend.core.platform.input.InputAction;
import legend.game.inventory.screens.Control;
import legend.game.inventory.screens.InputPropagation;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;

import static legend.core.GameEngine.PLATFORM;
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

public class BigList<T> extends Control {
  private static final int ENTRY_HEIGHT = 24;
  private static final int MAX_VISIBLE_ENTRIES = 5;

  private final Function<T, TextComponent> entryToString;
  private final List<T> entries = new ArrayList<>();

  private int scroll;
  private int slot = -1;

  /** Allows list wrapping, but only on new input */
  private boolean allowWrapY = true;

  private final List<Label> labels = new ArrayList<>();
  private final SelectionBar highlight;

  private final Arrow marker;
  private final Arrow upArrow;
  private final Arrow downArrow;

  public BigList(final Function<T, TextComponent> entryToString) {
    this.entryToString = entryToString;

    this.highlight = this.addControl(new SelectionBar());
    this.highlight.setX(8);

    this.marker = this.addControl(new Arrow(Arrow.Direction.LEFT));

    this.upArrow = this.addControl(new Arrow(Arrow.Direction.UP));
    this.downArrow = this.addControl(new Arrow(Arrow.Direction.DOWN));
  }

  public void addEntry(final T entry) {
    this.entries.add(entry);
    final Label label = this.addLabel();
    this.labels.add(label);

    if(this.entries.size() == 1) {
      this.highlight(0);
    }

    this.updateEntries();

    if(entry instanceof final CompletionStage<?> future) {
      future.whenCompleteAsync((e, err) -> {
        final TextComponent text = this.entryToString.apply(entry);
        this.deferAction(() -> label.setText(text));
      });
    }
  }

  public void removeEntry(final T entry) {
    final int index = this.entries.indexOf(entry);

    if(index != -1) {
      this.entries.remove(index);
      this.removeControl(this.labels.get(index));
      this.labels.remove(index);

      if(this.entries.isEmpty()) {
        this.slot = -1;
        this.scroll = 0;
        this.updateEntries();
        if(this.highlightHandler != null) {
          this.highlightHandler.highlight(null);
        }
      } else {
        if(this.scroll > 0 && this.scroll + MAX_VISIBLE_ENTRIES > this.entries.size()) {
          this.scroll = Math.max(0, this.entries.size() - MAX_VISIBLE_ENTRIES);
        }

        if(index < this.slot) {
          this.slot--;
        }
        this.slot = Math.max(0, Math.min(this.slot, this.entries.size() - 1));
        this.updateEntries();
        this.moveHighlight(this.slot);

        if(this.highlightHandler != null) {
          this.highlightHandler.highlight(this.getSelected());
        }
      }
    }
  }

  private Label addLabel() {
    final int index = this.labels.size();

    final Label label = this.addControl(new Label(this.entryToString.apply(this.entries.get(index))));
    label.setVerticalAlign(Label.VerticalAlign.CENTRE);
    label.setX(16);
    label.setHeight(ENTRY_HEIGHT);
    label.acceptInput();
    label.hide();

    label.onMouseMove((x, y) -> {
      this.highlight(this.labels.indexOf(label));
      return InputPropagation.HANDLED;
    });

    label.onMouseClick((x, y, button, mods) -> {
      if(button == PLATFORM.getMouseButton(0) && mods.isEmpty()) {
        // A tap need not be preceded by a move, and deletion shifts the surviving rows.
        final int row = this.labels.indexOf(label);
        if(row >= 0) {
          this.highlight(row);
          this.confirmSelection();
        }
      }

      return InputPropagation.HANDLED;
    });

    return label;
  }

  public int size() {
    return this.entries.size();
  }

  public T getSelected() {
    if(this.slot < 0 || this.slot >= this.entries.size()) {
      return null;
    }

    return this.entries.get(this.slot);
  }

  private void confirmSelection() {
    // The New Save row has a valid index but a null value.
    if(this.slot < 0 || this.slot >= this.entries.size()) {
      playMenuSound(40);
    } else if(this.selectionHandler != null) {
      this.selectionHandler.selection(this.entries.get(this.slot));
    }
  }

  private int visibleEntries() {
    return Math.min(MAX_VISIBLE_ENTRIES, this.entries.size() - this.scroll);
  }

  private void updateEntries() {
    for(int i = 0; i < this.labels.size(); i++) {
      final Label save = this.labels.get(i);

      if(i >= this.scroll && i < this.scroll + MAX_VISIBLE_ENTRIES) {
        save.setY(8 + (i - this.scroll) * ENTRY_HEIGHT);
        save.setWidth(this.getWidth() - 48);
        save.show();
      } else {
        save.hide();
      }
    }

    if(!this.labels.isEmpty()) {
      this.highlight.setSize(this.getWidth() - 40, ENTRY_HEIGHT);
      this.moveHighlight(this.slot);
      this.highlight.show();
      this.marker.show();
    } else {
      this.highlight.hide();
      this.marker.hide();
    }

    this.upArrow.setVisibility(this.scroll > 0);
    this.upArrow.setCentre(this.getWidth() - 42, 3);

    this.downArrow.setVisibility(this.labels.size() - this.scroll > MAX_VISIBLE_ENTRIES);
    this.downArrow.setCentre(this.getWidth() - 42, this.getHeight() - 10);
  }

  private void highlight(final int index) {
    if(index < 0) {
      throw new IllegalArgumentException("Index must be > 0");
    }

    if(index != this.slot) {
      if(this.slot != -1) {
        playMenuSound(1);
      }

      this.slot = index;

      if(this.highlightHandler != null) {
        this.highlightHandler.highlight(this.getSelected());
      }
    }

    this.moveHighlight(index);
  }

  private void moveHighlight(final int index) {
    if(index < 0 || index >= this.labels.size()) {
      return;
    }

    this.highlight.setY(this.labels.get(index).getY());
    this.marker.setCentre(this.highlight.getX() + this.highlight.getWidth() - 10, this.highlight.getY() + ENTRY_HEIGHT / 2);
  }

  @Override
  protected void onResize() {
    super.onResize();
    this.updateEntries();
  }

  @Override
  protected InputPropagation mouseScroll(final int deltaX, final int deltaY) {
    if(super.mouseScroll(deltaX, deltaY) == InputPropagation.HANDLED) {
      return InputPropagation.HANDLED;
    }

    if(deltaY > 0 && this.scroll > 0) {
      this.scroll--;
      this.updateEntries();
      this.highlight(this.slot - 1);
    }

    if(deltaY < 0 && this.scroll < this.entries.size() - MAX_VISIBLE_ENTRIES) {
      this.scroll++;
      this.updateEntries();
      this.highlight(this.slot + 1);
    }

    return InputPropagation.HANDLED;
  }

  private void menuNavigateUp() {
    final int entryCount = this.entries.size();
    if(this.slot > this.scroll) {
      this.highlight(this.slot - 1);
    } else if(this.scroll > 0) {
      this.scroll--;
      this.updateEntries();
      this.highlight(this.slot - 1);
    } else if(entryCount > 1 && this.allowWrapY) {
      this.scroll = entryCount > MAX_VISIBLE_ENTRIES ? entryCount - MAX_VISIBLE_ENTRIES : 0;
      this.updateEntries();
      this.highlight(entryCount - 1);
    }
  }

  private void menuNavigateDown() {
    final int entryCount = this.entries.size();
    if(this.slot < this.scroll + this.visibleEntries() - 1) {
      this.highlight(this.slot + 1);
    } else if(this.scroll + MAX_VISIBLE_ENTRIES < entryCount) {
      this.scroll++;
      this.updateEntries();
      this.highlight(this.slot + 1);
    } else if(entryCount > 1 && this.allowWrapY) {
      this.scroll = 0;
      this.updateEntries();
      this.highlight(0);
    }
  }

  private void menuNavigateTop() {
    if(this.entries.isEmpty()) {
      return;
    }

    if(this.scroll == 0 && this.slot != 0) {
      this.highlight(0);
    } else if(this.slot != this.scroll) {
      this.highlight(this.scroll);
    }
  }

  private void menuNavigateBottom() {
    if(!this.entries.isEmpty()) {
      this.highlight(this.scroll + this.visibleEntries() - 1);
    }
  }

  private void menuNavigatePageUp() {
    if(this.scroll - MAX_VISIBLE_ENTRIES >= 0) {
      this.highlight(this.slot - MAX_VISIBLE_ENTRIES);
      this.scroll -= MAX_VISIBLE_ENTRIES;
      this.updateEntries();
    } else if(this.scroll != 0) {
      this.highlight(this.slot - this.scroll);
      this.scroll = 0;
      this.updateEntries();
    }
  }

  private void menuNavigatePageDown() {
    final int count = this.entries.size();
    if(this.scroll + MAX_VISIBLE_ENTRIES <= count - MAX_VISIBLE_ENTRIES) {
      this.highlight(this.slot + MAX_VISIBLE_ENTRIES);
      this.scroll += MAX_VISIBLE_ENTRIES;
      this.updateEntries();
    } else if(count > MAX_VISIBLE_ENTRIES && this.scroll != count - MAX_VISIBLE_ENTRIES) {
      this.highlight(this.slot + (count - MAX_VISIBLE_ENTRIES - this.scroll));
      this.scroll = count - MAX_VISIBLE_ENTRIES;
      this.updateEntries();
    }
  }

  private void menuNavigateHome() {
    if(!this.entries.isEmpty() && this.slot != 0) {
      this.scroll = 0;
      this.updateEntries();
      this.highlight(0);
    }
  }

  private void menuNavigateEnd() {
    final int count = this.entries.size();
    if(count > 0 && this.slot != count - 1) {
      this.scroll = Math.max(0, count - MAX_VISIBLE_ENTRIES);
      this.updateEntries();
      this.highlight(count - 1);
    }
  }

  @Override
  protected InputPropagation inputActionPressed(final InputAction action, final boolean repeat) {
    if(super.inputActionPressed(action, repeat) == InputPropagation.HANDLED) {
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

    if(action == INPUT_ACTION_MENU_TOP.get()) {
      this.menuNavigateTop();
      return InputPropagation.HANDLED;
    }

    if(action == INPUT_ACTION_MENU_BOTTOM.get()) {
      this.menuNavigateBottom();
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

    if(action == INPUT_ACTION_MENU_CONFIRM.get() && !repeat) {
      this.confirmSelection();
      return InputPropagation.HANDLED;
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

  @Override
  protected void render(final int x, final int y) {

  }

  public void onHighlight(final OnHighlight<T> handler) {
    this.highlightHandler = handler;
  }

  public void onSelection(final OnSelection<T> handler) {
    this.selectionHandler = handler;
  }

  private OnHighlight<T> highlightHandler;
  private OnSelection<T> selectionHandler;

  @FunctionalInterface public interface OnHighlight<T> { void highlight(T type); }
  @FunctionalInterface public interface OnSelection<T> { void selection(T type); }
}
