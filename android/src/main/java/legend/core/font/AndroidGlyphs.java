package legend.core.font;

/** Direct UTF-16 lookup without fastutil collection views on Android 12. */
public final class AndroidGlyphs {
  private final Glyph[][] pages = new Glyph[256][];
  private int size;

  void put(final char chr, final Glyph glyph) {
    final int high = chr >>> 8;
    if(this.pages[high] == null) {
      this.pages[high] = new Glyph[256];
    }
    final int low = chr & 0xff;
    if(this.pages[high][low] == null) {
      this.size++;
    }
    this.pages[high][low] = glyph;
  }

  public Glyph get(final char chr) {
    final Glyph[] page = this.pages[chr >>> 8];
    return page == null ? null : page[chr & 0xff];
  }

  boolean containsKey(final char chr) {
    return this.get(chr) != null;
  }

  // Base text and HD dialogue must assign each character the same quad.
  public Glyph[] inMeshOrder() {
    final Glyph[] entries = new Glyph[this.size];
    int i = 0;
    for(final Glyph[] page : this.pages) {
      if(page != null) {
        for(final Glyph glyph : page) {
          if(glyph != null) {
            entries[i++] = glyph;
          }
        }
      }
    }
    return entries;
  }
}
