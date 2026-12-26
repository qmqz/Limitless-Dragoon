package legend.core.audio;

import java.nio.ByteBuffer;

public class GenericSource extends AudioSource {
  private final int format;
  private final int sampleRate;
  private final int prebufferCount;
  private final String underrunName;

  public GenericSource(final int format, final int sampleRate) {
    this(format, sampleRate, 1, null);
  }

  /** For continuous streams: waits for prebufferCount buffers before (re)starting, and logs dropouts under the given name */
  public GenericSource(final int format, final int sampleRate, final int prebufferCount, final String underrunName) {
    super(16);
    this.format = format;
    this.sampleRate = sampleRate;
    this.prebufferCount = prebufferCount;
    this.underrunName = underrunName;
  }

  /** Audio is pushed in by another thread */
  @Override
  protected boolean generatesAudio() {
    return false;
  }

  @Override
  protected int getPrebufferCount() {
    return this.prebufferCount;
  }

  @Override
  protected String getUnderrunName() {
    return this.underrunName;
  }

  @Override
  protected void init() {
    this.setActive(true);
    super.init();
  }

  @Override
  public synchronized boolean canBuffer() {
    return super.canBuffer();
  }

  public synchronized void bufferOutput(final ByteBuffer buffer) {
    this.setActive(true);
    super.bufferOutput(this.format, buffer, this.sampleRate);
    this.startIfFull();
  }

  public synchronized void bufferOutput(final short[] buffer) {
    this.setActive(true);
    super.bufferOutput(this.format, buffer, this.sampleRate);
    this.startIfFull();
  }

  // AudioThread only calls tick() when a buffer is free. A producer that fills
  // the ring before the first tick would otherwise wait forever for playback.
  private void startIfFull() {
    if(this.isInitialized() && !this.canBuffer()) {
      this.play();
    }
  }
}
