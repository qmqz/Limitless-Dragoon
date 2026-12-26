package legend.game.types;

import legend.game.unpacker.FileData;

import java.util.Arrays;

public class ClutAnimation {
  public final short clutIndex_02;
  public final short[] dataStream_04;

  public ClutAnimation(final FileData data) {
    this.clutIndex_02 = data.readShort(0x2);

    this.dataStream_04 = readStream(data, 4);
  }

  /** Both animation formats include the -1 terminator in the decoded stream. */
  static short[] readStream(final FileData data, final int offset) {
    short[] stream = new short[16];
    for(int i = 0; ; i++) {
      final short val = data.readShort(offset + i * 2);
      if(val == -1) {
        // Do not double the buffer just to append a terminator.
        if(i + 1 != stream.length) stream = Arrays.copyOf(stream, i + 1);
        stream[i] = val;
        return stream;
      }
      if(i == stream.length) stream = Arrays.copyOf(stream, i * 2);
      stream[i] = val;
    }
  }
}
