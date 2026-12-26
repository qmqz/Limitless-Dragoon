package legend.game.android;

/**
 * Decides when the Dynamic resolution option moves between the available
 * heights. It only sees the frame rate, which never goes above the limit, so
 * the one way to find out whether a higher resolution fits is to try it.
 */
final class ResolutionScaler {
  public enum Mode {
    OFF,
    MIN_1080P,
    QUALITY,
    BALANCED,
    PERFORMANCE,
  }

  private static final long WINDOW_NANOS = 2_000_000_000L;
  /** Loading, a pause or the app in the background, which says nothing about the resolution */
  private static final long STALL_NANOS = 250_000_000L;
  /** Every change reallocates the render buffers, which makes a few frames late */
  private static final long SETTLE_NANOS = 1_000_000_000L;

  /** Stay at a higher resolution as long as FPS stays within 15% of the goal */
  private static final double SLOW = 0.85;
  private static final double SMOOTH = 0.97;
  /** Less gain than this isn't a gain */
  private static final double GAIN = 1.05;
  /** Smooth windows before trying a higher resolution. Doubles each time that turns out to be too slow. */
  private static final int MIN_WAIT = 3;
  private static final int MAX_WAIT = 48;

  /** Ascending, the last one is what the player picked */
  private final int[] heights;
  private final Mode mode;
  private int index;

  private Object scene;
  private int fpsLimit;
  private long windowStart;
  private int frames;

  /** Where the current way down started and how fast it was there, -1 if the last change has been judged */
  private int descentFrom = -1;
  private double descentFps;
  /** A lower resolution didn't help here, something else is too slow */
  private boolean pointless;

  private boolean trying;
  private int smoothWindows;
  private int wait = MIN_WAIT;

  ResolutionScaler(final int[] heights) {
    this(heights, Mode.BALANCED);
  }

  ResolutionScaler(final int[] heights, final Mode mode) {
    this.heights = heights;
    this.mode = mode == null ? Mode.BALANCED : mode;
    this.index = heights.length - 1;
  }

  int index() {
    return this.index;
  }

  void reset() {
    this.index = this.heights.length - 1;
    this.scene = null;
    this.fpsLimit = 0;
    this.windowStart = 0;
    this.frames = 0;
    this.descentFrom = -1;
    this.pointless = false;
    this.trying = false;
    this.smoothWindows = 0;
    this.wait = MIN_WAIT;
  }

  private static final int MAX_TARGET_FPS = 120;

  /** Called for every frame, returns true if the index has changed */
  boolean frame(final long now, final long interval, final int fpsLimit, final Object scene) {
    final int limit = fpsLimit <= 0 ? 60 : Math.min(fpsLimit, MAX_TARGET_FPS);
    if(this.windowStart == 0 || scene != this.scene || limit != this.fpsLimit) {
      this.scene = scene;
      this.fpsLimit = limit;
      this.descentFrom = -1;
      this.pointless = false;
      this.trying = false;
      this.smoothWindows = 0;
      this.wait = MIN_WAIT;
      this.startWindow(now + SETTLE_NANOS);
      return false;
    }

    if(now < this.windowStart) {
      return false;
    }

    if(interval > STALL_NANOS) {
      this.startWindow(now);
      return false;
    }

    this.frames++;
    final long elapsed = now - this.windowStart;
    if(elapsed < WINDOW_NANOS) {
      return false;
    }

    final double fps = this.frames * 1_000_000_000.0 / elapsed;
    this.startWindow(now);
    return this.judge(fps, now);
  }

  private int goalForHeight(final int height) {
    return switch(this.mode) {
      case QUALITY -> {
        if(height < 720) {
          yield Math.min(this.fpsLimit, 45);
        }
        if(height < 1080) {
          yield Math.min(this.fpsLimit, 60);
        }
        yield Math.min(this.fpsLimit, 90);
      }
      case PERFORMANCE -> {
        if(height < 480) {
          yield Math.min(this.fpsLimit, 60);
        }
        if(height < 720) {
          yield Math.min(this.fpsLimit, 90);
        }
        yield this.fpsLimit;
      }
      default -> { // BALANCED, MIN_1080P
        if(height < 720) {
          yield Math.min(this.fpsLimit, 60);
        }
        if(height < 1080) {
          yield Math.min(this.fpsLimit, 90);
        }
        yield this.fpsLimit;
      }
    };
  }

  private boolean judge(final double fps, final long now) {
    final int currentGoal = this.goalForHeight(this.heights[this.index]);
    final int nextGoal = this.index > 0 ? this.goalForHeight(this.heights[this.index - 1]) : currentGoal;
    final boolean slowForCurrent = fps < currentGoal * SLOW;
    final boolean slowForNext = fps < nextGoal * SLOW;

    if(this.trying) {
      this.trying = false;
      if(slowForCurrent) {
        this.wait = Math.min(this.wait * 2, MAX_WAIT);
        return this.change(this.index - 1, now);
      }
    }

    if(this.descentFrom != -1) {
      if(!slowForCurrent || fps >= this.descentFps * GAIN) {
        this.descentFrom = -1;
      } else if(!slowForNext || this.index == 0 || this.pixels(this.index) <= this.pixels(this.descentFrom) / 2) {
        // No gain and we've reached the next step's lower goal, the smallest height or half the pixels.
        this.pointless = true;
        final int from = this.descentFrom;
        this.descentFrom = -1;
        return this.change(from, now);
      }
      // Otherwise the step may have been too small to show, vsync can hide a small gain completely
    }

    if(slowForNext) {
      this.smoothWindows = 0;
      if(this.pointless || this.index == 0) {
        return false;
      }

      if(this.descentFrom == -1) {
        this.descentFrom = this.index;
        this.descentFps = fps;
      }
      return this.change(this.lower(fps, nextGoal), now);
    }

    this.pointless = false;
    if(fps < currentGoal * SMOOTH) {
      this.smoothWindows = 0;
      return false;
    }

    if(this.index == this.heights.length - 1 || ++this.smoothWindows < this.wait) {
      return false;
    }

    this.trying = true;
    return this.change(this.index + 1, now);
  }

  /** The lowest height that should still be needed if only the number of pixels mattered, but at least one step */
  private int lower(final double fps, final int targetFps) {
    final double needed = this.heights[this.index] * Math.sqrt(fps / targetFps);
    int next = this.index - 1;
    while(next > 0 && this.heights[next - 1] >= needed && fps < this.goalForHeight(this.heights[next - 1]) * SLOW) {
      next--;
    }
    return next;
  }

  private long pixels(final int index) {
    return (long)this.heights[index] * this.heights[index];
  }

  private boolean change(final int index, final long now) {
    this.index = index;
    this.smoothWindows = 0;
    this.startWindow(now + SETTLE_NANOS);
    return true;
  }

  private void startWindow(final long start) {
    this.windowStart = start;
    this.frames = 0;
  }
}
