package android.media;

public final class AudioFormat {
  public static final int ENCODING_PCM_16BIT = 2;
  public static final int ENCODING_PCM_8BIT = 3;
  public static final int CHANNEL_OUT_MONO = 4;
  public static final int CHANNEL_OUT_STEREO = 12;

  public static final class Builder {
    public Builder setEncoding(final int encoding) {
      return this;
    }

    public Builder setSampleRate(final int rate) {
      return this;
    }

    public Builder setChannelMask(final int mask) {
      return this;
    }

    public AudioFormat build() {
      return new AudioFormat();
    }
  }
}
