package legend.core.font;

import it.unimi.dsi.fastutil.chars.Char2ObjectMap;
import legend.core.gpu.Bpp;
import legend.core.gte.MV;
import legend.core.lang.TextComponent;
import legend.core.memory.Method;
import legend.core.renderer.Obj;
import legend.core.renderer.QuadBuilder;
import legend.core.renderer.QueuedModelStandard;
import legend.core.renderer.Texture;

import java.nio.file.Path;

import static legend.core.GameEngine.RENDERER;

public class Font {
  public final Path path;
  public final TextComponent name;
  private final Char2ObjectMap<Glyph> glyphs;

  private Texture texture;
  private Obj obj;

  public Font(final Path path, final TextComponent name, final Char2ObjectMap<Glyph> glyphs) {
    this.path = path;
    this.name = name;
    this.glyphs = glyphs;
  }

  protected Texture loadTexture() {
    final String fontName = this.path.getFileName().toString();
    return Texture.png("Font " + fontName, this.path.resolveSibling(fontName.substring(0, fontName.lastIndexOf('.')) + ".png"));
  }

  public void init() {
    if(this.path == null) {
      return;
    }

    if(this.texture == null) {
      this.texture = this.loadTexture();
      this.texture.persistent = true;
    }

    if(this.obj == null) {
      final QuadBuilder builder = new QuadBuilder("Font " + this.name);

      for(final Glyph glyph : this.glyphs.values()) {
        glyph.index = builder.currentQuadIndex();

        builder
          .add()
          .bpp(Bpp.BITS_24)
          .uv(glyph.texU / (float)this.texture.width, glyph.texV / (float)this.texture.height)
          .uvSize(glyph.texW / (float)this.texture.width, glyph.texH / (float)this.texture.height)
          .pos(glyph.x, glyph.y, 0.0f)
          .posSize(glyph.w, glyph.h)
        ;
      }

      this.obj = builder.build();
      this.obj.persistent = true;
    }
  }

  public QueuedModelStandard queueChar(final char chr, final MV transforms) {
    // Menus normally load the font first, but dialogue must not depend on that
    this.init();

    final Glyph glyph = this.glyphs.get(chr);

    if(glyph == null) {
      final Font fallback = JapaneseFont.forChar(chr);
      if(fallback != null) {
        return fallback.queueChar(chr, transforms);
      }
      final MV mv = new MV(transforms);
      mv.scale(5.0f, 5.0f, 1.0f);
      mv.transfer.x += 5.0f;
      mv.transfer.y += 5.0f;
      return RENDERER.queueOrthoModel(RENDERER.lineBox, mv, QueuedModelStandard.class);
    }

    return RENDERER.queueOrthoModel(this.obj, transforms, QueuedModelStandard.class)
      .texture(this.texture)
      .vertices(glyph.index * 4, 4)
    ;
  }

  // Fallback lookup must not call hasGlyph(), which would try the same fallback again.
  boolean hasOwnGlyph(final char chr) {
    return this.glyphs.containsKey(chr);
  }

  public boolean hasGlyph(final char chr) {
    if(!this.glyphs.containsKey(chr)) {
      return JapaneseFont.forChar(chr) != null;
    }

    return true;
  }

  public boolean usesColour(final char chr) {
    final Glyph glyph = this.glyphs.get(chr);
    return glyph == null ? JapaneseFont.forChar(chr) != null : glyph.colour;
  }

  public int charWidth(final char chr) {
    final Glyph glyph = this.glyphs.get(chr);
    if(glyph != null) {
      return glyph.w;
    }
    return fallbackWidth(chr);
  }

  private static int fallbackWidth(final char chr) {
    final Font fallback = JapaneseFont.forChar(chr);
    return fallback == null ? 8 : fallback.charWidth(chr);
  }

  /** Measures the width of a single line (up to the first linebreak encountered) */
  public int lineWidth(final String text) {
    return this.lineWidth(text, 0);
  }

  /** Measures the width of a single line (up to the first linebreak encountered) */
  public int lineWidth(final String text, final int start) {
    int width = 0;
    for(int index = start; index < text.length(); index++) {
      final char c = text.charAt(index);

      if(c == '\n') {
        break;
      }

      final Glyph glyph = this.glyphs.get(c);

      // The renderer advances even when drawing the missing-glyph box.
      width += glyph == null ? fallbackWidth(c) : glyph.w;
    }

    return width;
  }

  /** Measures the width of the whole string, taking linebreaks into account. The width will be the width of the widest line. */
  @Method(0x8002a59cL)
  public int textWidth(final String text) {
    int width = 0;
    int currentWidth = 0;
    for(int index = 0; index < text.length(); index++) {
      final char c = text.charAt(index);
      if(c == '\n') {
        currentWidth = 0;
        continue;
      }

      currentWidth += this.charWidth(c);

      if(currentWidth > width) {
        width = currentWidth;
      }
    }

    return width;
  }

  public int textHeight(final String text) {
    int lines = 1;
    int newlinePos = -1;
    while((newlinePos = text.indexOf('\n', newlinePos + 1)) != -1) {
      lines++;
    }

    return lines * 12;
  }
}
