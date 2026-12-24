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
 * Draws the letters and labels of the HD menus for legend.game.android.Awt, and for Letters on computers without the fonts.
 * Run on Windows, which has both fonts, and commit the result:
 * java android/tools/MenuLettering.java bundled-mods/src/HDMenus/lettering.mask
 * Then add it to HDMenus-v09.jar as seraphim/hdmenus/lettering.mask with tools/hdpack/rebuild_jar.py.
 * Android takes it from that jar
 */
public final class MenuLettering {
  /** Half again as large as TypeFace and Lettering draw them */
  private static final float SCALE = 2;

  /** Everything Lettering.print can return */
  private static final String[] LABELS = {
    "Next LV", "M-HIT", "M-AV", "Body", "Weapon", "Dragoon", "Magic", "DAM%", "Total", "Name", "ADD", "GOLD", "Ds", "LV", "D'LV", "SP",
    "Star", "Dust", "Menu", "ITEM", "HP", "MP", "EXP", "AT", "DF", "SPEED", "MAT", "MDF", "Spirit", "A-HIT", "A-AV",
    "Próx. NL", "Cuerpo", "Armas", "Magia", "Daño%", "Nombre", "Golpes", "ORO", "NL", "NLD", "PE", "P.", "Est.", "Menú", "OBJ.", "PS", "PM", "VELOC", "Espíritu",
    "Nchst LV", "Enrg.", "Waffe", "Magie", "SCHD%", "Gesamt", "WEIT.", "D-LV", "dust", "Menü", "Ggst.", "Erf", "Gschw.",
    "0", "1", "2", "3", "4", "5", "6", "7", "8", "9", ":", "/", "%",
  };

  /** Polish letters. The ones for the other languages are all below 0x100. */
  private static final String ACCENTS = "ĄąĆćĘęŁłŃńŚśŹźŻż";

  private record Entry(String face, String text, GlyphVector glyphs) { }

  public static void main(final String[] args) throws IOException {
    final List<Entry> entries = new ArrayList<>();
    final FontRenderContext letterContext = new FontRenderContext(null, true, true);
    final Font letters = font("Franklin Gothic Medium");
    IntStream.concat(IntStream.concat(IntStream.rangeClosed(33, 126), IntStream.rangeClosed(0xa1, 0xff)), ACCENTS.chars()).filter(letters::canDisplay).mapToObj(Character::toString)
      .forEach(text -> entries.add(new Entry(letters.getName(), text, letters.createGlyphVector(letterContext, text))));

    final var labelGraphics = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();
    labelGraphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    labelGraphics.scale(12, 12);
    final Font labels = font("Times New Roman");
    for(final String text : LABELS) {
      entries.add(new Entry(labels.getName(), text, labels.createGlyphVector(labelGraphics.getFontRenderContext(), text)));
    }

    try(final var out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(Path.of(args[0]))))) {
      out.writeInt(entries.size());
      for(final Entry entry : entries) {
        write(out, entry);
      }
    }
  }

  private static Font font(final String name) {
    final Font font = new Font(name, Font.PLAIN, 120);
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

    final var mask = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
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
    out.writeInt(w);
    out.writeInt(h);
    for(final int argb : mask.getRGB(0, 0, w, h, null, 0, w)) {
      out.writeByte(argb >>> 24);
    }
  }
}
