package legend.core.audio.sequencer;

import legend.core.audio.AdpcmHelper;

import java.util.Arrays;

public final class SoundBankEntry {
  private static final int[] POSITIVE_SPU_ADPCM_TABLE = {0, 60, 115, 98, 122};
  private static final int[] NEGATIVE_SPU_ADPCM_TABLE = {0, 0, -52, -55, -60};

  private static final int BLOCK_SIZE = 16;
  private static final int SAMPLES_PER_BLOCK = 28;

  private byte[] data;
  private int index;
  private int repeatIndex;
  private boolean end;

  private int old;
  private int older;

  public void load(final byte[] data) {
    this.data = data;
    this.index = 0;
    this.repeatIndex = 0;
    this.end = false;
    this.old = 0;
    this.older = 0;
  }

  public void loadSamples(final float[] samples) {
    System.arraycopy(samples, SAMPLES_PER_BLOCK, samples, 0, Voice.EMPTY.length);

    if(this.data == null || this.index < 0 || this.index + BLOCK_SIZE > this.data.length) {
      Arrays.fill(samples, Voice.EMPTY.length, samples.length, 0.0f);
      this.end = true;
      return;
    }

    switch(this.data[this.index + 1]) {
      case 0, 2 -> this.index += BLOCK_SIZE;
      case 1 -> {
        this.index = 0;
        this.end = true;
      }
      case 3 -> this.index = this.repeatIndex;
      case 4, 6 -> {
        this.repeatIndex = this.index;
        this.index += BLOCK_SIZE;
      }
      case 7 -> {
      }
      default -> throw new RuntimeException("Unknown Sound Bank Flag " + this.data[this.index + 1] + " !");
    }

    if(this.index < 0 || this.index + BLOCK_SIZE > this.data.length) {
      Arrays.fill(samples, Voice.EMPTY.length, samples.length, 0.0f);
      this.end = true;
      return;
    }

    final int shift = 12 - AdpcmHelper.decodeShift(this.data[this.index]);
    final int filter = Math.min((this.data[this.index] & 0x70) >> 4, 4); // Crash Bandicoot sets this to 7 at the end of the first level and overflows the filter
    final int f0 = POSITIVE_SPU_ADPCM_TABLE[filter];
    final int f1 = NEGATIVE_SPU_ADPCM_TABLE[filter];

    int position = 2; // Skip shift and flags
    int nibble = 1;
    for(int i = 0; i < SAMPLES_PER_BLOCK; i++) {
      nibble = (nibble + 1) & 0x1;

      final int t = AdpcmHelper.signed4bit((this.data[this.index + position] >> (nibble * 4)) & 0x0f);
      final int rawSample = (t << shift) + (this.old * f0 + this.older * f1 + 32) / 64;
      final short sample = AdpcmHelper.clampSample(rawSample);

      samples[Voice.EMPTY.length + i] = sample / 32_768.0f;

      this.older = this.old;
      this.old = sample;

      position += nibble;
    }
  }

  public boolean isEnd() {
    return this.end;
  }
}
