package legend.game.inventory.screens.controls;

import legend.game.inventory.screens.MenuScreen;

/** Resolve the focused editor and its caret on the game thread, after prior input. */
public record ImeDeletion(int before, int after, boolean codePoints) {
  public void apply(final MenuScreen screen) {
    if(screen != null && screen.getFocus() instanceof final Textbox textbox && !textbox.isDisabled()) {
      textbox.deleteSurroundingText(this.before, this.after, this.codePoints);
    }
  }
}
