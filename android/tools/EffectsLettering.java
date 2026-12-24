import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.image.BufferedImage;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.zip.GZIPOutputStream;

/**
 * Generates glyph masks for HDDialogue, Prompts, BattleText and AdditionFX on Android.
 * Same binary format as MenuLettering.java, loaded by legend.game.android.Awt.Font.
 *
 * Run on Windows:
 * java android/tools/EffectsLettering.java android/src/hdpack/resources/seraphim/effects/lettering.mask
 */
public final class EffectsLettering {
  private static final float SCALE = 2;

  private static final String[] FRANKLIN_LABELS = {
    "LV", "D'", "EXP.", "GOLD", "ITEMS", "\u2013",
  };

  private static final String[] FRANKLIN_BOLD_LABELS = {
    "SEL", "LB", "LT", "RB", "RT", "LS", "RS",
  };

  private static final String[] IMPACT_LABELS = {
    "Miss", "points",
  };

  private static final String ACCENTS = "ĄąĆćĘęŁłŃńŚśŹźŻż";

  private record Entry(String face, String text, GlyphVector glyphs) { }

  public static void main(final String[] args) throws IOException {
    final List<Entry> entries = new ArrayList<>();
    final FontRenderContext frc = new FontRenderContext(null, true, true);

    final Font franklin = font("Franklin Gothic Medium", Font.PLAIN);
    for(final String text : FRANKLIN_LABELS) {
      entries.add(new Entry("Franklin Gothic Medium", text, franklin.createGlyphVector(frc, text)));
    }

    final Font franklinBold = franklin.deriveFont(Font.BOLD);
    IntStream.concat(IntStream.concat(IntStream.rangeClosed(33, 126), IntStream.rangeClosed(0xa1, 0xff)), ACCENTS.chars())
      .filter(franklinBold::canDisplay)
      .mapToObj(Character::toString)
      .forEach(text -> entries.add(new Entry("Franklin Gothic Medium Bold", text, franklinBold.createGlyphVector(frc, text))));
    for(final String text : FRANKLIN_BOLD_LABELS) {
      entries.add(new Entry("Franklin Gothic Medium Bold", text, franklinBold.createGlyphVector(frc, text)));
    }

    final Font impact = font("Impact", Font.PLAIN);
    IntStream.concat(IntStream.rangeClosed(33, 126), IntStream.rangeClosed(0xa1, 0xff))
      .filter(impact::canDisplay)
      .mapToObj(Character::toString)
      .forEach(text -> entries.add(new Entry("Impact", text, impact.createGlyphVector(frc, text))));
    for(final String text : IMPACT_LABELS) {
      entries.add(new Entry("Impact", text, impact.createGlyphVector(frc, text)));
    }

    final Path outPath = Path.of(args[0]);
    Files.createDirectories(outPath.getParent());
    try(final var out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(outPath)))) {
      out.writeInt(entries.size());
      for(final Entry entry : entries) {
        write(out, entry);
      }
    }
    System.out.println("Wrote " + entries.size() + " glyphs to " + outPath);
  }

  private static Font font(final String name, final int style) {
    final Font font = new Font(name, style, 120);
    if(!font.getFamily().equals(name)) {
      throw new IllegalStateException(name + " isn't installed");
    }
    return font;
  }

  private static void write(final DataOutputStream out, final Entry entry) throws IOException {
    final var outline = entry.glyphs.getOutline();
    final var bounds = outline.getBounds2D();
    final int x = (int)Math.floor(bounds.getX() * SCALE) - 1;
    final int y = (int)Math.floor(bounds.getY() * SCALE) - 1;
    final int w = (int)Math.ceil(bounds.getMaxX() * SCALE) + 1 - x + 3 & ~3;
    final int h = (int)Math.ceil(bounds.getMaxY() * SCALE) + 1 - y;

    final var mask = new BufferedImage(Math.max(4, w), Math.max(1, h), BufferedImage.TYPE_INT_ARGB);
    final var g = mask.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.translate(-x, -y);
    g.scale(SCALE, SCALE);
    g.fill(outline);
    g.dispose();

    out.writeUTF(entry.face);
    out.writeUTF(entry.text);
    out.writeFloat(entry.glyphs.getGlyphMetrics(0).getAdvance());
    for(final double side : new double[] {bounds.getX(), bounds.getY(), bounds.getWidth(), bounds.getHeight()}) {
      out.writeFloat((float)side);
    }
    out.writeFloat(SCALE);
    out.writeInt(x);
    out.writeInt(y);
    out.writeInt(mask.getWidth());
    out.writeInt(mask.getHeight());
    for(final int argb : mask.getRGB(0, 0, mask.getWidth(), mask.getHeight(), null, 0, mask.getWidth())) {
      out.writeByte(argb >>> 24);
    }
  }
}
