package android.media;

public final class AudioAttributes {
  public static final int USAGE_GAME = 14;
  public static final int CONTENT_TYPE_MUSIC = 2;

  public static final class Builder {
    public Builder setUsage(final int usage) {
      return this;
    }

    public Builder setContentType(final int type) {
      return this;
    }

    public AudioAttributes build() {
      return new AudioAttributes();
    }
  }
}
