package legend.core.audio;

import android.media.AudioTrack;
import org.lwjgl.openal.AL10;

import java.util.concurrent.locks.LockSupport;

/**
 * Plays the game's sound effect stream through the Android version of OpenAL, and fails if it can't be heard. The stream
 * waits for a few buffers before it starts, which never happened when AL10 handed them to a track that wasn't playing.
 */
public final class AudioCheck {
  private static final int SAMPLE_RATE = 48_000;
  private static final int TICKS_PER_SECOND = 60;

  private static volatile boolean ticking = true;
  private static boolean failed;

  private AudioCheck() { }

  public static void main(final String[] args) throws InterruptedException {
    // Same as in Spu
    final GenericSource source = new GenericSource(AL10.AL_FORMAT_STEREO16, SAMPLE_RATE, 3, "sound effects");
    synchronized(source) {
      source.init();
    }

    // Simulate the producer getting an entire ring ahead of the first tick.
    final short[] pcm = new short[SAMPLE_RATE / TICKS_PER_SECOND * 2];
    while(source.canBuffer()) {
      source.bufferOutput(pcm);
    }

    start("Audio thread", 2_000_000, () -> {
      synchronized(source) {
        if(source.canBuffer()) {
          source.tick();
        }

        source.handleProcessedBuffers();
      }
    });

    start("SFX", 1_000_000_000 / TICKS_PER_SECOND, () -> {
      if(ticking && source.canBuffer()) {
        source.bufferOutput(pcm);
      }
    });

    check("starting with a full ring");

    ticking = false;
    Thread.sleep(400);
    ticking = true;
    check("after running out of audio");

    AL10.pauseAll();
    Thread.sleep(400);
    AL10.resumeAll();
    check("after coming back to the app");

    AudioTrack.killNextTrack = true;
    check("after losing the AudioTrack");

    ticking = false;
    Thread.sleep(400);
    ticking = true;
    check("after running out of audio again");

    System.exit(failed ? 1 : 0);
  }

  private static void start(final String name, final long interval, final Runnable tick) {
    final Thread thread = new Thread(() -> {
      long time = System.nanoTime();
      while(true) {
        tick.run();
        time += interval;
        LockSupport.parkNanos(time - System.nanoTime());
      }
    }, name);
    thread.setDaemon(true);
    thread.start();
  }

  private static void check(final String when) throws InterruptedException {
    final int ms = 1000;
    final long before = AudioTrack.playedFrames;
    Thread.sleep(ms);
    final long percent = (AudioTrack.playedFrames - before) * 100 / (SAMPLE_RATE / 1000 * ms);

    System.out.printf("Sound effects %s: %d%% played%n", when, percent);

    // Lenient, build machines can be slow
    if(percent < 50) {
      System.err.println("Sound effects can't be heard " + when);
      failed = true;
    }
  }
}
