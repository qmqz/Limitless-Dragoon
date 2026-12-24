package legend.game.android;

import java.util.function.IntToDoubleFunction;

/** Plays the automatic resolution changes on simulated devices. Rendering costs a fixed time plus time per pixel. */
public final class ResolutionCheck {
  private static final int[] SCREEN_1080 = {240, 480, 720, 960, 1080};

  private static long now;
  private static int failures;
  private static int changes;

  private ResolutionCheck() { }

  /** Frame time in ms by height, for a device that reaches this frame rate at 1080 lines */
  private static IntToDoubleFunction gpu(final double fpsAt1080, final double fixedMs) {
    final double pixels = 1000 / fpsAt1080 - fixedMs;
    return height -> fixedMs + pixels * height * height / (1080.0 * 1080.0);
  }

  /** @param strict every frame waits for the next refresh, otherwise buffering evens it out */
  private static long next(final double ms, final int limit, final boolean strict) {
    final double refresh = 1000.0 / Math.max(60, limit);
    final double shown = strict ? Math.ceil(ms / refresh - 0.0001) * refresh : ms;
    return (long)(Math.max(shown, 1000.0 / limit) * 1_000_000);
  }

  private static int fight(final FightResolution fights, final int arena, final int screen, final int limit, final IntToDoubleFunction device, final boolean strict, final int seconds) {
    fights.start(arena);
    changes = 0;
    for(final long end = now + seconds * 1_000_000_000L; now < end; ) {
      final long interval = next(device.applyAsDouble(fights.height(screen)), limit, strict);
      now += interval;
      if(fights.frame(now, interval, limit, screen)) {
        changes++;
      }
    }
    return fights.height(screen);
  }

  private static int scale(final ResolutionScaler scaler, final int[] heights, final int limit, final IntToDoubleFunction device, final boolean strict, final int seconds) {
    changes = 0;
    for(final long end = now + seconds * 1_000_000_000L; now < end; ) {
      final long interval = next(device.applyAsDouble(heights[scaler.index()]), limit, strict);
      now += interval;
      if(scaler.frame(now, interval, limit, "scene")) {
        changes++;
      }
    }
    return heights[scaler.index()];
  }

  private static void expect(final String what, final int expected, final int actual) {
    if(expected != actual) {
      failures++;
    }
    System.out.println((expected == actual ? "ok      " : "FAILED  ") + what + ": " + actual + (expected == actual ? "" : ", expected " + expected));
  }

  public static void main(final String[] args) {
    now = 1_000_000_000L;

    for(final boolean strict : new boolean[] {false, true}) {
      final String sync = strict ? ", strict vsync" : "";
      expect("Fight, 1080 screen, fast" + sync, 1080, fight(new FightResolution(), 1, 1080, 60, gpu(90, 2), strict, 60));
      expect("Fight, 1080 screen, 40 FPS" + sync, 720, fight(new FightResolution(), 1, 1080, 60, gpu(40, 2), strict, 60));
      expect("Fight, 1080 screen, 18 FPS" + sync, 480, fight(new FightResolution(), 1, 1080, 60, gpu(18, 2), strict, 60));
      expect("Fight, 1440 screen, fast" + sync, 1080, fight(new FightResolution(), 1, 1440, 60, gpu(90, 2), strict, 60));
      expect("Fight, 720 screen, 18 FPS at 1080" + sync, 480, fight(new FightResolution(), 1, 720, 60, gpu(18, 2), strict, 60));
      expect("Fight, slow for another reason" + sync, 720, fight(new FightResolution(), 1, 1080, 60, h -> 50, strict, 60));
      expect("Fight, original 20 FPS" + sync, 1080, fight(new FightResolution(), 1, 1080, 20, gpu(30, 2), strict, 60));

      expect("Dynamic, fast" + sync, 1080, scale(new ResolutionScaler(SCREEN_1080), SCREEN_1080, 60, gpu(90, 2), strict, 60));
      expect("Dynamic, 18 FPS" + sync, 480, scale(new ResolutionScaler(SCREEN_1080), SCREEN_1080, 60, gpu(18, 2), strict, 20));
      expect("Dynamic, 40 FPS" + sync, 720, scale(new ResolutionScaler(SCREEN_1080), SCREEN_1080, 60, gpu(40, 2), strict, 20));
      expect("Dynamic, slow for another reason" + sync, 1080, scale(new ResolutionScaler(SCREEN_1080), SCREEN_1080, 60, h -> 50, strict, 60));
      expect("Dynamic, 30 FPS menu" + sync, 1080, scale(new ResolutionScaler(SCREEN_1080), SCREEN_1080, 30, gpu(40, 2), strict, 60));

      final ResolutionScaler recovering = new ResolutionScaler(SCREEN_1080);
      scale(recovering, SCREEN_1080, 60, gpu(18, 2), strict, 20);
      expect("Dynamic, fast again after 18 FPS" + sync, 1080, scale(recovering, SCREEN_1080, 60, gpu(90, 2), strict, 60));

      final ResolutionScaler steady = new ResolutionScaler(SCREEN_1080);
      scale(steady, SCREEN_1080, 60, gpu(40, 2), strict, 300);
      expect("Dynamic, tries of a higher resolution in minutes 6 to 10 stay rare" + sync, 1, scale(steady, SCREEN_1080, 60, gpu(40, 2), strict, 300) <= 720 && changes <= 8 ? 1 : 0);
    }

    final FightResolution fights = new FightResolution();
    fight(fights, 1, 1080, 60, gpu(18, 2), false, 60);
    fight(fights, 1, 1080, 60, gpu(18, 2), false, 60);
    expect("Second fight in an arena, changes", 0, changes);
    fights.start(2);
    expect("Fight in another arena starts at", 1080, fights.height(1080));

    // 120 FPS goal with quality floors, 15% step-up tolerance, & presets:
    expect("Fight 120Hz, 95 FPS at 1080 stays at 1080", 1080, fight(new FightResolution(), 1, 1080, 120, gpu(95, 2), false, 60));
    expect("Dynamic Balanced 120Hz, 95 FPS at 1080 stays at 1080", 1080, scale(new ResolutionScaler(SCREEN_1080, ResolutionScaler.Mode.BALANCED), SCREEN_1080, 120, gpu(95, 2), false, 20));
    expect("Dynamic Quality 120Hz, 65 FPS at 1080 stays at 1080", 1080, scale(new ResolutionScaler(SCREEN_1080, ResolutionScaler.Mode.QUALITY), SCREEN_1080, 120, gpu(65, 2), false, 20));
    expect("Dynamic Performance 120Hz, 95 FPS at 1080 drops to 960", 960, scale(new ResolutionScaler(SCREEN_1080, ResolutionScaler.Mode.PERFORMANCE), SCREEN_1080, 120, gpu(95, 2), false, 20));
    expect("Fight 120Hz, 65 FPS at 1080 drops to 720", 720, fight(new FightResolution(), 1, 1080, 120, gpu(65, 2), false, 60));
    expect("Dynamic Balanced 120Hz, 65 FPS at 1080 drops to 960", 960, scale(new ResolutionScaler(SCREEN_1080, ResolutionScaler.Mode.BALANCED), SCREEN_1080, 120, gpu(65, 2), false, 20));
    expect("Dynamic Balanced 120Hz, heavy GPU stops at 480 (not 240)", 480, scale(new ResolutionScaler(SCREEN_1080, ResolutionScaler.Mode.BALANCED), SCREEN_1080, 120, gpu(18, 2), false, 20));
    // 15% tolerance when stepping up: 1344p at 105 FPS (12.5% below 120) sticks instead of dropping back to 1080p
    final int[] screen1344 = {480, 720, 1080, 1344};
    final ResolutionScaler upScaler = new ResolutionScaler(screen1344, ResolutionScaler.Mode.BALANCED);
    scale(upScaler, screen1344, 120, gpu(95, 2), false, 10); // drops 1344 -> 1080
    expect("Dynamic 120Hz, steps back up to 1344 when <= 15% FPS drop", 1344, scale(upScaler, screen1344, 120, h -> h <= 1080 ? 7.0 : 9.5, false, 30));

    if(failures != 0) {
      System.err.println(failures + " resolution checks failed");
      System.exit(1);
    }
  }
}
