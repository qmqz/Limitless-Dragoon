package legend.game.android;

import java.util.HashMap;
import java.util.Map;

/**
 * Picks how many lines fights are drawn at while the resolution is on native.
 * The HD arenas cost far more per pixel than anything else. At the full height
 * of a dense screen they miss 60 FPS, and the difference to 1080 lines is hard
 * to see. A fight that is still too slow drops to 720, and to 480 if it stays
 * far too slow and that helps. The result is remembered for each arena until
 * the app closes, so that only the first fight there starts out slow.
 */
final class FightResolution {
  private static final int[] HEIGHTS = {1080, 720, 480};
  /** How much of the wanted frame rate a fight has to reach to stay out of each height. The last one costs a lot of detail. */
  private static final double[] SLOW = {0, 0.9, 0.75};
  /** What the lowest height has to gain to be worth it */
  private static final double WORTH_IT = 1.1;

  private static final long WINDOW_NANOS = 2_000_000_000L;
  /** Loading or a pause, which says nothing about the arena */
  private static final long STALL_NANOS = 250_000_000L;
  /** Changing the resolution makes a few frames late */
  private static final long SETTLE_NANOS = 500_000_000L;

  private final Map<Integer, Integer> arenas = new HashMap<>();
  private int arena;
  private int level;
  /** Frame rate before the last drop to the lowest height, 0 once that's been judged */
  private double fpsBefore;
  private boolean settled;

  private long windowStart;
  private int frames;
  private int slowWindows;

  void start(final int arena) {
    this.arena = arena;
    this.level = this.arenas.getOrDefault(arena, 0);
    this.fpsBefore = 0;
    this.settled = false;
    this.windowStart = 0;
  }

  /** Lines to draw on a screen of this height */
  int height(final int screenHeight) {
    return Math.min(screenHeight, HEIGHTS[this.level]);
  }

  /** Called for every frame of a fight, returns true if the height has changed */
  boolean frame(final long now, final long interval, final int fpsLimit, final int screenHeight) {
    if(this.settled) {
      return false;
    }

    if(this.windowStart == 0 || interval > STALL_NANOS) {
      this.startWindow(now);
      this.slowWindows = 0;
      return false;
    }

    if(now < this.windowStart) {
      return false;
    }

    this.frames++;
    final long elapsed = now - this.windowStart;
    if(elapsed < WINDOW_NANOS) {
      return false;
    }

    final double fps = this.frames * 1_000_000_000.0 / elapsed;
    this.startWindow(now);

    if(this.fpsBefore != 0) {
      final boolean worthIt = fps >= this.fpsBefore * WORTH_IT;
      this.fpsBefore = 0;
      this.settled = true;
      return !worthIt && this.change(this.level - 1, now);
    }

    int next = this.level + 1;
    while(next < HEIGHTS.length && HEIGHTS[next] >= screenHeight) {
      next++;
    }

    if(next >= HEIGHTS.length) {
      this.settled = true;
      return false;
    }

    final int goalCap = HEIGHTS[next] < 720 ? 60 : HEIGHTS[next] < 1080 ? 90 : 120;
    final int limit = fpsLimit <= 0 ? 60 : Math.min(fpsLimit, goalCap);
    // Two slow windows in a row, so that a short hitch isn't mistaken for a slow arena
    this.slowWindows = fps < limit * SLOW[next] ? this.slowWindows + 1 : 0;
    if(this.slowWindows < 2) {
      return false;
    }

    if(next == HEIGHTS.length - 1) {
      this.fpsBefore = fps;
    }

    return this.change(next, now);
  }

  private boolean change(final int level, final long now) {
    this.level = level;
    this.arenas.put(this.arena, level);
    this.startWindow(now + SETTLE_NANOS);
    this.slowWindows = 0;
    return true;
  }

  private void startWindow(final long start) {
    this.windowStart = start;
    this.frames = 0;
  }
}
