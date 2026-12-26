package legend.core.font;

import it.unimi.dsi.fastutil.chars.Char2ObjectOpenHashMap;
import legend.core.lang.RawText;
import legend.core.renderer.Texture;
import legend.game.types.LodString;
import org.apache.logging.log4j.LogManager;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;

/** Extra glyphs shared by both base fonts. Upload only on the first draw. */
public final class JapaneseFont {
  private JapaneseFont() { }

  private static volatile Font discFont;

  /** Validate the optional font before activating the translation, never during a draw. */
  public static void loadDisc(final Path root) throws IOException {
    if(discFont == null) {
      final Path path = root.resolve("font.bin");
      final byte[] pixels = Files.readAllBytes(path);
      if(pixels.length != LodString.JAPANESE_GLYPHS * 144) {
        throw new IOException("Invalid Japanese font size");
      }
      discFont = createDiscFont(path, pixels);
    }
  }

  private static final class Menu {
    private static final Path PATH = Path.of("gfx", "fonts", "ja.txt");
    private static final String CHARS = readChars();
    private static final Font FONT = create();

    private static String readChars() {
      try {
        return Files.readString(PATH).strip();
      } catch(final IOException e) {
        LogManager.getLogger(JapaneseFont.class).warn("Cannot read Japanese menu font", e);
        return "";
      }
    }

    private static Font create() {
      final var glyphs = new Char2ObjectOpenHashMap<Glyph>();
      for(int i = 0; i < CHARS.length(); i++) {
        final char c = CHARS.charAt(i);
        glyphs.put(c, new Glyph(c, i % 32 * 32, i / 32 * 32, 32, 32, 0, 1, 11, 11, true));
      }
      return new Font(PATH, new RawText("Japanese menus"), glyphs);
    }
  }

  private static Font createDiscFont(final Path path, final byte[] pixels) {
    final var glyphs = new Char2ObjectOpenHashMap<Glyph>();
    for(int i = 0; i < LodString.JAPANESE_GLYPHS; i++) {
      final char c = (char)(LodString.JAPANESE_START + i);
      glyphs.put(c, new Glyph(c, i % 32 * 12, i / 32 * 12, 12, 12, 0, 1, 8, 12, true));
    }
    return new Font(path, new RawText("Japanese dialogue"), glyphs) {
      @Override
      protected Texture loadTexture() {
        final ByteBuffer rgba = ByteBuffer.allocateDirect(pixels.length * 4);
        for(final byte pixel : pixels) {
          rgba.putInt(pixel == 0 ? 0 : -1);
        }
        rgba.flip();
        return Texture.create("Japanese dialogue", builder -> builder.data(rgba, 384, pixels.length / 384));
      }
    };
  }

  @Nullable
  static Font forChar(final char c) {
    if(c >= LodString.JAPANESE_START && c < LodString.JAPANESE_START + LodString.JAPANESE_GLYPHS) {
      return discFont;
    }
    if(c >= 0x2000 && (c < 0xe000 || c >= 0xff00) && Menu.CHARS.indexOf(c) >= 0) {
      return Menu.FONT;
    }
    return null;
  }
}
