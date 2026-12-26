package legend.core.font;

import it.unimi.dsi.fastutil.chars.Char2ObjectMap;
import it.unimi.dsi.fastutil.chars.Char2ObjectMaps;

public final class AndroidGlyphs {
  private AndroidGlyphs() { }

  // Both meshes must use exactly the same quad order. Avoid the values()
  // Collection bridge that failed in Font.init on Android 12.
  public static Glyph[] inMeshOrder(final Char2ObjectMap<Glyph> glyphs) {
    final Glyph[] entries = new Glyph[glyphs.size()];
    final var iterator = Char2ObjectMaps.fastIterator(glyphs);
    for(int i = 0; i < entries.length; i++) {
      entries[i] = iterator.next().getValue();
    }
    return entries;
  }
}
