package legend.core.audio;

/**
 * Shared PlayStation ADPCM decoding utilities used across sequencer, SPU, and XA decoders.
 */
public final class AdpcmHelper {
  private static final int SHIFT_MASK = 0x0f;
  private static final int MAX_VALID_SHIFT_RANGE = 12;
  private static final int INVALID_SHIFT_REMAP = 9;

  private AdpcmHelper() {}

  /**
   * Decodes the 4-bit PSX ADPCM shift range field (0..15).
   * Per PlayStation SPU/XA hardware behavior, invalid shift ranges 13..15 are remapped to 9
   * (yielding a left shift of {@code 12 - 9 = 3} instead of wrapping negative).
   *
   * @param rawShift header byte or shift nibble containing the 4-bit shift range in bits 0..3
   * @return normalized shift range in {@code 0..12}; compute sample left-shift as {@code 12 - decodeShift(rawShift)}
   */
  public static int decodeShift(final int rawShift) {
    final int range = rawShift & SHIFT_MASK;
    return range > MAX_VALID_SHIFT_RANGE ? INVALID_SHIFT_REMAP : range;
  }

  /**
   * Clamps a decoded integer PCM sample to the signed 16-bit range {@code [-32768, 32767]}.
   */
  public static short clampSample(final int sample) {
    return (short)Math.clamp(sample, Short.MIN_VALUE, Short.MAX_VALUE);
  }

  /**
   * Sign-extends the low 4 bits of {@code value} into a signed integer in {@code [-8, 7]}.
   */
  public static int signed4bit(final int value) {
    return (value << 28) >> 28;
  }

  /**
   * Decodes and clamps a single PSX ADPCM nibble using the given filter coefficients and history samples.
   *
   * @param rawNibble 4-bit ADPCM nibble in bits 0..3
   * @param rawShift header byte or shift nibble (remapped via {@link #decodeShift(int)})
   * @param filterPositive positive predictor coefficient ({@code f0})
   * @param filterNegative negative predictor coefficient ({@code f1})
   * @param old previous decoded sample ({@code s[n-1]})
   * @param older sample before previous ({@code s[n-2]})
   * @return clamped signed 16-bit PCM sample
   */
  public static short decodeSample(final int rawNibble, final int rawShift, final int filterPositive, final int filterNegative, final int old, final int older) {
    final int shift = MAX_VALID_SHIFT_RANGE - decodeShift(rawShift);
    final int t = signed4bit(rawNibble);
    final int rawSample = (t << shift) + (old * filterPositive + older * filterNegative + 32) / 64;
    return clampSample(rawSample);
  }
}
