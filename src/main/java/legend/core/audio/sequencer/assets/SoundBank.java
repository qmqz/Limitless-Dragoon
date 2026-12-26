package legend.core.audio.sequencer.assets;

import legend.game.unpacker.FileData;

import java.util.Arrays;

final class SoundBank {
  private final int[] offsets;
  private final byte[][] entries;

  SoundBank(final FileData data) {
    this.offsets = findSounds(data);
    this.entries = new byte[this.offsets.length][];

    int lastOffset = data.size();
    for(int entry = this.offsets.length - 1; entry >= 0; entry--) {
      final int offset = this.offsets[entry];
      final int size = lastOffset - offset;
      this.entries[entry] = new byte[size];
      data.read(offset, this.entries[entry], 0, size);
      lastOffset = offset;
    }
  }

  byte[] getEntry(final int offset) {
    final int index = Arrays.binarySearch(this.offsets, offset);
    return index < 0 ? null : this.entries[index];
  }

  // Sounds are discovered in ascending order and never inserted later.
  private static int[] findSounds(final FileData haystack) {
    int[] offsets = new int[16];
    int count = 0;
    final int limit = haystack.size() - 16;

    for (int index = 0; index <= limit; index += 16) {
      if (haystack.isZero16(index)) {
        if(count == offsets.length) offsets = Arrays.copyOf(offsets, count * 2);
        offsets[count++] = index;
      }
    }

    return count == offsets.length ? offsets : Arrays.copyOf(offsets, count);
  }
}
