package legend.core.spu;

import legend.core.audio.AdpcmHelper;

import java.util.Arrays;

public final class XaAdpcm {
  private static final int BYTES_PER_HEADER = 24;
  private static final int PORTIONS_PER_SECTOR = 18;
  private static final int BLOCKS_PER_PORTION = 4;
  private static final int SAMPLES_PER_BLOCK = 28;
  private static final int STEREO_SAMPLES_PER_CHANNEL = PORTIONS_PER_SECTOR * BLOCKS_PER_PORTION * SAMPLES_PER_BLOCK;
  private static final int MONO_SAMPLES_PER_SECTOR = STEREO_SAMPLES_PER_CHANNEL * 2;

  private short oldL;
  private short olderL;
  private short oldR;
  private short olderR;
  private int sixStep = 6;
  private int resamplePointer;
  private final short[][] resampleRingBuffer = { new short[32], new short[32] };

  private static final int[] positiveXaAdpcmTable = { 0, 60, 115, 98, 122 };
  private static final int[] negativeXaAdpcmTable = { 0, 0, -52, -55, -60 };

  public XaAdpcm() { }

  public void reset() {
    this.oldL = 0;
    this.olderL = 0;
    this.oldR = 0;
    this.olderR = 0;
    this.sixStep = 6;
    this.resamplePointer = 0;
    Arrays.fill(this.resampleRingBuffer[0], (short)0);
    Arrays.fill(this.resampleRingBuffer[1], (short)0);
  }

  private static final short[][] zigZagTable = {
    new short[] {
            0,       0,       0,       0,       0, -0x0002,  0x000A, -0x0022,
       0x0041, -0x0054,  0x0034,  0x0009, -0x010A,  0x0400, -0x0A78,  0x234C,
       0x6794, -0x1780,  0x0BCD, -0x0623,  0x0350, -0x016D,  0x006B,  0x000A,
      -0x0010,  0x0011, -0x0008,  0x0003, -0x0001,
    },

    new short[] {
            0,       0,       0, -0x0002,       0,  0x0003, -0x0013,  0x003C,
      -0x004B,  0x00A2, -0x00E3,  0x0132, -0x0043, -0x0267,  0x0C9D,  0x74BB,
      -0x11B4,  0x09B8, -0x05BF,  0x0372, -0x01A8,  0x00A6, -0x001B,  0x0005,
       0x0006, -0x0008,  0x0003, -0x0001,       0,
    },

    new short[] {
            0,       0, -0x0001,  0x0003, -0x0002, -0x0005,  0x001F, -0x004A,
       0x00B3, -0x0192,  0x02B1, -0x039E,  0x04F8, -0x05A6,  0x7939, -0x05A6,
       0x04F8, -0x039E,  0x02B1, -0x0192,  0x00B3, -0x004A,  0x001F, -0x0005,
      -0x0002,  0x0003, -0x0001,       0,       0,
    },

    new short[] {
            0, -0x0001,  0x0003, -0x0008,  0x0006,  0x0005, -0x001B,  0x00A6,
      -0x01A8,  0x0372, -0x05BF,  0x09B8, -0x11B4,  0x74BB,  0x0C9D, -0x0267,
      -0x0043,  0x0132, -0x00E3,  0x00A2, -0x004B,  0x003C, -0x0013,  0x0003,
            0, -0x0002,       0,       0,       0,
    },

    new short[] {
      -0x0001,  0x0003, -0x0008,  0x0011, -0x0010,  0x000A,  0x006B, -0x016D,
       0x0350, -0x0623,  0x0BCD, -0x1780,  0x6794,  0x234C, -0x0A78,  0x0400,
      -0x010A,  0x0009,  0x0034, -0x0054,  0x0041, -0x0022,  0x000A, -0x0001,
            0,  0x0001,       0,       0,       0,
    },

    new short[] {
       0x0002, -0x0008,  0x0010, -0x0023,  0x002B,  0x001A, -0x00EB,  0x027B,
      -0x0548,  0x0AFA, -0x16FA,  0x53E0,  0x3C07, -0x1249,  0x080E, -0x0347,
       0x015B, -0x0044, -0x0017,  0x0046, -0x0023,  0x0011, -0x0005,       0,
            0,       0,       0,       0,       0,
    },

    new short[] {
      -0x0005,  0x0011, -0x0023,  0x0046, -0x0017, -0x0044,  0x015B, -0x0347,
       0x080E, -0x1249,  0x3C07,  0x53E0, -0x16FA,  0x0AFA, -0x0548,  0x027B,
      -0x00EB,  0x001A,  0x002B, -0x0023,  0x0010, -0x0008,  0x0002,       0,
            0,       0,       0,       0,       0,
    }
  };

  /**
   * Compatibility entry point that decodes a single sector using a fresh decoder instance
   * so filter state never bleeds across unrelated calls or FMVs.
   * Stream callers should reuse an {@link XaAdpcm} instance via {@link #decodeSector(byte[], byte)}.
   */
  public static short[] decode(final byte[] xaadpcm, final byte codingInfo) {
    return new XaAdpcm().decodeSector(xaadpcm, codingInfo);
  }

  public short[] decodeSector(final byte[] xaadpcm, final byte codingInfo) {
    final boolean isStereo = (codingInfo & 0x1) != 0;
    // Note: 18900 Hz and 8-bit XA modes are not yet implemented here; LoD FMVs use 37800 Hz 4-bit ADPCM.

    final short[] decoded = new short[(isStereo ? STEREO_SAMPLES_PER_CHANNEL : MONO_SAMPLES_PER_SECTOR) * 2];
    int position = BYTES_PER_HEADER; // Skip sync, header and subheader
    int outIndex = 0;

    for(int i = 0; i < PORTIONS_PER_SECTOR; i++) { // Each sector consists of 12h 128-byte portions (=900h bytes) (the remaining 14h bytes of the sectors 914h-byte data region are 00h filled).
      for(int blk = 0; blk < BLOCKS_PER_PORTION; blk++) {
        if(isStereo) {
          this.decodeNibbles(xaadpcm, position, blk, 0, decoded, outIndex, true, false);
          this.decodeNibbles(xaadpcm, position, blk, 1, decoded, outIndex + 1, false, false);
          outIndex += SAMPLES_PER_BLOCK * 2;
        } else {
          outIndex = this.decodeNibbles(xaadpcm, position, blk, 0, decoded, outIndex, true, true);
          outIndex = this.decodeNibbles(xaadpcm, position, blk, 1, decoded, outIndex, true, true);
        }
      }

      position += 128;
    }

    return decoded;
  }

  @SuppressWarnings("unused")
  private short[] resampleTo44100Hz(final short[] samples, final boolean is18900hz, final int channel) {
    // todo handle 18900hz
    final short[] resamples = new short[(samples.length / 6) * 7];
    int outIndex = 0;

    for(final short sample : samples) {
      this.resampleRingBuffer[channel][this.resamplePointer++ & 0x1F] = sample;

      this.sixStep--;
      if(this.sixStep == 0) {
        this.sixStep = 6;
        for(int table = 0; table < 7; table++) {
          resamples[outIndex++] = this.zigZagInterpolate(this.resamplePointer, table, channel);
        }
      }
    }

    return outIndex == resamples.length ? resamples : Arrays.copyOf(resamples, outIndex);
  }

  private short zigZagInterpolate(final int resamplePointer, final int table, final int channel) {
    int sum = 0;
    for(int i = 0; i < 29; i++) {
      sum += this.resampleRingBuffer[channel][resamplePointer - i & 0x1F] * zigZagTable[table][i] / 0x8000;
    }

    return AdpcmHelper.clampSample(sum);
  }

  private int decodeNibbles(final byte[] xaadpcm, final int position, final int blk, final int nibble, final short[] out, int outIndex, final boolean leftChannel, final boolean duplicateMono) {
    final int headerByte = xaadpcm[position + 4 + blk * 2 + nibble];
    final int shift = 12 - AdpcmHelper.decodeShift(headerByte & 0x0F);
    final int filter = (headerByte & 0x30) >> 4;

    final int f0 = positiveXaAdpcmTable[filter];
    final int f1 = negativeXaAdpcmTable[filter];

    short old = leftChannel ? this.oldL : this.oldR;
    short older = leftChannel ? this.olderL : this.olderR;

    for(int i = 0; i < SAMPLES_PER_BLOCK; i++) {
      final int t = signed4bit((byte)(xaadpcm[position + 16 + blk + i * 4] >> nibble * 4 & 0x0F));
      final int s = (t << shift) + (old * f0 + older * f1 + 32) / 64;
      final short sample = AdpcmHelper.clampSample(s);

      out[outIndex] = sample;
      if(duplicateMono) {
        out[outIndex + 1] = sample;
      }
      outIndex += 2;

      older = old;
      old = sample;
    }

    if(leftChannel) {
      this.oldL = old;
      this.olderL = older;
    } else {
      this.oldR = old;
      this.olderR = older;
    }

    return outIndex;
  }

  public static int signed4bit(final byte value) {
    return value << 28 >> 28;
  }
}
