package legend.game.types;

import legend.game.unpacker.FileData;

public class CContainerSubfile2 {
  /** Sometimes 7, sometimes 10 elements */
  public final short[][] _00 = new short[10][];

  public CContainerSubfile2(final FileData data, final int count) {
    for(int i = 0; i < count; i++) {
      final int subOffset = data.readInt(i * 0x4);

      this._00[i] = ClutAnimation.readStream(data, subOffset);
    }
  }
}
