package legend.game.unpacker;

import legend.game.types.LodString;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * A translated release of the game whose discs can be added next to the US ones.
 *
 * @param code       The language code, the same as in the names of the .lang files
 * @param diskIds    The volume IDs of the four discs
 * @param characters The characters of the release's font, in the order of its character codes. '\0' marks characters we have not identified.
 * @param typos      Names that are misspelled on the discs
 */
public record LanguageDisc(String code, List<String> diskIds, String characters, Map<String, String> typos) {
  private static final char UNKNOWN = '\0';

  public static final LanguageDisc GERMAN = new LanguageDisc(
    "de",
    List.of("SCES03045", "SCES13045", "SCES23045", "SCES33045"),
    " !\"\0%&'()*,-./0123456789:;?\0ABCDEFGHIJKLMNOPQRSTUVWXYZ[]_abcdefghijklmnopqrstuvwxyz\0\0ÄÖÜßäöü\0@`□+",
    Map.of()
  );

  public static final LanguageDisc SPANISH = new LanguageDisc(
    "es",
    List.of("SCES03047", "SCES13047", "SCES23047", "SCES33047"),
    " !\"%&()*,-./0123456789:;?\0ABCDEFGHIJKLMNOPQRSTUVWXYZ[]_abcdefghijklmnopqrstuvwxyz\0¡\0\0¿Á\0ÉÍÓÚÜáéíñóúü\0@`\0+",
    Map.of("Oradera", "Pradera")
  );

  public static final List<LanguageDisc> ALL = List.of(GERMAN, SPANISH);

  @Nullable
  public static LanguageDisc byCode(final String code) {
    for(final LanguageDisc language : ALL) {
      if(language.code.equals(code)) {
        return language;
      }
    }

    return null;
  }

  /** Whether this is a character of the release's font, as opposed to a control code */
  public boolean isCharacter(final int code) {
    return code < this.characters.length();
  }

  /** Converts a character code of this release into the matching {@link LodString} code */
  public int toLodChar(final int code) {
    final char chr = this.characters.charAt(code);
    // LodString turns characters it does not know into question marks
    return chr == UNKNOWN ? LodString.toLodChar('?') : LodString.toLodChar(chr);
  }
}
