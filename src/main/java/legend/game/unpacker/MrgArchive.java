package legend.game.unpacker;

import java.util.HashMap;
import java.util.Iterator;

public class MrgArchive implements Iterable<MrgArchive.Entry> {
  public static final int MAGIC = 0x1a47524d;

  private final Entry[] entries;

  public MrgArchive(final FileData data, final boolean sectorAligned) {
    final int count = data.readInt(0x4);
    if(count < 0 || count > (data.size() - 8) / 8) {
      throw new IllegalArgumentException("Invalid MRG entry count: " + count);
    }
    this.entries = new Entry[count];
    final HashMap<Integer, Integer> parents = new HashMap<>();

    // Load non-virtual files
    for(int i = 0; i < this.entries.length; i++) {
      final int size = data.readInt(0x8 + i * 0x8 + 0x4);
      final int offset = data.readInt(0x8 + i * 0x8);
      final long resolvedOffset = sectorAligned ? offset * 0x800L : offset;
      if(size < 0 || resolvedOffset < 0 || resolvedOffset > data.size()) {
        throw new IllegalArgumentException("Invalid MRG entry: " + i);
      }
      final int start = (int)resolvedOffset;
      final Integer parent = size == 0 ? null : parents.putIfAbsent(start, i);
      if(parent == null && size > data.size() - start) {
        throw new IllegalArgumentException("MRG entry exceeds archive: " + i);
      }
      this.entries[i] = new Entry(start, size, size, parent == null ? -1 : parent);
    }

    // Load virtual files
    for(int i = 0; i < this.entries.length; i++) {
      final Entry entry = this.entries[i];
      if(entry.size == 0) {
        final Integer parentIndex = parents.putIfAbsent(entry.offset, i);
        if(parentIndex != null) {
          this.entries[i] = new Entry(entry.offset, this.entries[parentIndex].size, 0, parentIndex);
        }
      }
    }
  }

  public int getCount() {
    return this.entries.length;
  }

  public Entry getEntry(final int index) {
    return this.entries[index];
  }

  @Override
  public Iterator<Entry> iterator() {
    return new Iterator<>() {
      private int i;

      @Override
      public boolean hasNext() {
        return this.i < MrgArchive.this.entries.length;
      }

      @Override
      public Entry next() {
        return MrgArchive.this.entries[this.i++];
      }
    };
  }

  public record Entry(int offset, int size, int virtualSize, int parent) {
    public Entry(final int offset, final int size) {
      this(offset, size, size, -1);
    }

    public boolean virtual() {
      return this.parent != -1;
    }
  }
}
