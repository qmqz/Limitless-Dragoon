package legend.game.inventory.screens.controls;

import legend.core.lang.I18nText;
import legend.core.lang.RawText;
import legend.game.i18n.I18n;
import legend.game.inventory.screens.HorizontalAlign;
import legend.core.lang.TextComponent;
import org.legendofdragoon.modloader.ModNotLoadedException;

import java.util.Arrays;
import java.util.stream.Collectors;

public class InvalidSaveCard extends BlankSaveCard {
  public InvalidSaveCard() {
    this(null);
  }

  public InvalidSaveCard(final Throwable reason) {
    final Label invalidSave = this.addControl(new Label(text(reason)));
    invalidSave.setPos(258, 47);
    invalidSave.setWidth(0);
    invalidSave.getFontOptions().horizontalAlign(HorizontalAlign.CENTRE);
  }

  private static TextComponent text(final Throwable reason) {
    for(Throwable e = reason; e != null; e = e.getCause()) {
      // "mod_id:entry not found in Registry ..."
      if(e instanceof ModNotLoadedException && e.getMessage() != null && e.getMessage().indexOf(':') > 0) {
        final String mod = Arrays.stream(e.getMessage().substring(0, e.getMessage().indexOf(':')).split("_"))
          .filter(word -> !word.isEmpty())
          .map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1))
          .collect(Collectors.joining(" "));
        return new RawText(I18n.translate("lod_core.ui.load_game.missing_mod", mod));
      }
    }

    return new I18nText("lod_core.ui.load_game.invalid_save");
  }
}
