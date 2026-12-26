package android.media;

/**
 * Stands in for the real one in AudioCheck, for 48 kHz 16-bit stereo. Like in Android's AudioTrack.cpp, writing only waits
 * for room while the track is playing. Otherwise, it takes what fits and returns.
 */
public final class AudioTrack {
  public static final int MODE_STREAM = 1;
  public static final int STATE_INITIALIZED = 1;
  public static final int PLAYSTATE_PAUSED = 2;
  public static final int PLAYSTATE_PLAYING = 3;

  private static final int BYTES_PER_FRAME = 4;
  private static final int FRAMES_PER_MS = 48;
  private static final int MIX_MS = 10;

  /** Frames that came out of the speaker */
  public static volatile long playedFrames;
  public static volatile boolean killNextTrack;
  private boolean dead;

  private final int capacity;
  private int available;
  private int head;
  private int state = PLAYSTATE_PAUSED;
  private boolean released;

  private AudioTrack(final int bufferSize) {
    this.capacity = bufferSize / BYTES_PER_FRAME;

    final Thread mixer = new Thread(this::mix, "Mixer");
    mixer.setDaemon(true);
    mixer.start();
  }

  private void mix() {
    long time = System.nanoTime();

    while(true) {
      time += MIX_MS * 1_000_000L;
      java.util.concurrent.locks.LockSupport.parkNanos(time - System.nanoTime());

      synchronized(this) {
        if(this.released) {
          return;
        }

        if(this.state == PLAYSTATE_PLAYING) {
          final int frames = Math.min(MIX_MS * FRAMES_PER_MS, this.available);
          this.available -= frames;
          this.head += frames;
          playedFrames += frames;
          this.notifyAll();
        }
      }
    }
  }

  public static int getMinBufferSize(final int rate, final int channels, final int encoding) {
    return 20 * FRAMES_PER_MS * BYTES_PER_FRAME;
  }

  public synchronized int write(final byte[] data, final int offset, final int size) {
    if(killNextTrack) {
      killNextTrack = false;
      this.dead = true;
    }
    if(this.dead) {
      return -6; // ERROR_DEAD_OBJECT persists until the track is recreated
    }
    int written = 0;

    while(!this.released) {
      final int frames = Math.min(this.capacity - this.available, (size - written) / BYTES_PER_FRAME);
      this.available += frames;
      written += frames * BYTES_PER_FRAME;

      if(written >= size || this.state != PLAYSTATE_PLAYING) {
        break;
      }

      try {
        this.wait();
      } catch(final InterruptedException ignored) { }
    }

    return written;
  }

  public synchronized void play() {
    this.state = PLAYSTATE_PLAYING;
    this.notifyAll();
  }

  public synchronized void pause() {
    this.state = PLAYSTATE_PAUSED;
    this.notifyAll();
  }

  public synchronized void release() {
    this.released = true;
    this.notifyAll();
  }

  public int setVolume(final float gain) {
    return 0;
  }

  public int setStartThresholdInFrames(final int frames) {
    return frames;
  }

  public synchronized int getPlaybackHeadPosition() {
    return this.head;
  }

  public synchronized int getPlayState() {
    return this.state;
  }

  public int getState() {
    return STATE_INITIALIZED;
  }

  public int getUnderrunCount() {
    return 0;
  }

  public static final class Builder {
    private int bufferSize;

    public Builder setAudioAttributes(final AudioAttributes attributes) {
      return this;
    }

    public Builder setAudioFormat(final AudioFormat format) {
      return this;
    }

    public Builder setBufferSizeInBytes(final int bufferSize) {
      this.bufferSize = bufferSize;
      return this;
    }

    public Builder setTransferMode(final int mode) {
      return this;
    }

    public AudioTrack build() {
      return new AudioTrack(this.bufferSize);
    }
  }
}
