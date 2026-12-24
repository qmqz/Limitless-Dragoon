package legend.game.android;

import legend.core.renderer.Resolution;
import legend.game.EngineStates;
import legend.game.combat.Battle;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.List;

import static legend.game.Scus94491BpeSegment_800b.battleStage_800bb0f4;

/**
 * Lowers the engine's internal render resolution when frames take too long.
 * With the Dynamic resolution option on, {@link ResolutionScaler} moves
 * between the {@link Resolution} values up to the one that the player picked.
 * With it off, {@link FightResolution} takes care of fights, but only while
 * the resolution is on native.
 */
public final class DynamicResolution {
  private static final Logger LOGGER = LogManager.getFormatterLogger(DynamicResolution.class);

  private static final String PREF = "dynamic_resolution";

  private static final FightResolution FIGHTS = new FightResolution();
  /** Whether the current resolution was chosen for a fight */
  private static boolean fight;

  private static ResolutionScaler scaler;
  private static Resolution[] rungs;
  private static Resolution cap;
  private static int capHeight;
  private static long lastFrameNanos;
  private static volatile boolean enabled;
  private static volatile boolean initialized;
  private static volatile boolean togglePending;

  private DynamicResolution() { }

  public static boolean enabled() {
    if(!initialized) {
      enabled = AndroidEnv.prefs().getBoolean(PREF, false);
      initialized = true;
    }
    return enabled;
  }

  public static void setEnabled(final boolean enabled) {
    final boolean prev = enabled();
    DynamicResolution.enabled = enabled;
    initialized = true;
    AndroidEnv.prefs().edit().putBoolean(PREF, enabled).apply();
    if(prev != enabled) {
      if(scaler != null) {
        scaler.reset();
      }
      togglePending = true;
    }
  }

  /**
   * Resolution the engine should actually allocate for. Called by the staged
   * transform on {@code RenderEngine.onResize}, {@code targetHeight} is the
   * window height.
   */
  public static Resolution effective(final Resolution configured, final int targetHeight) {
    rebuildIfCapChanged(configured, targetHeight);
    if(enabled()) {
      return rungs[scaler.index()];
    }

    updateFight();
    if(fight && configured == Resolution.NATIVE) {
      final int height = FIGHTS.height(targetHeight);
      if(height < targetHeight) {
        return forHeight(height);
      }
    }
    return configured;
  }

  private static Resolution forHeight(final int height) {
    for(final Resolution resolution : Resolution.values()) {
      if(resolution.verticalResolution == height) {
        return resolution;
      }
    }
    throw new IllegalArgumentException("No resolution with " + height + " lines");
  }

  /** Returns true if a fight has just started or ended */
  private static boolean updateFight() {
    if(fight == EngineStates.currentEngineState_8004dd04 instanceof Battle) {
      return false;
    }

    fight = !fight;
    if(fight) {
      FIGHTS.start(battleStage_800bb0f4);
    }
    return true;
  }

  private static int fightHeight() {
    return fight ? FIGHTS.height(capHeight) : capHeight;
  }

  /**
   * Called once per rendered frame from {@code AndroidWindow.tick}. Returns
   * true when the resolution has to change, the caller must then re-fire the
   * window-resize event so the engine re-allocates.
   */
  public static boolean pollFrame(final int fpsLimit) {
    final long now = System.nanoTime();
    final long interval = now - lastFrameNanos;
    lastFrameNanos = now;

    // Nothing has been allocated yet
    if(rungs == null) {
      return false;
    }

    if(togglePending) {
      togglePending = false;
      return true;
    }

    final int displayCap = Math.max(60, AndroidEnv.maxRefreshRate());
    final int effectiveFpsLimit = fpsLimit <= 0 ? 60 : Math.min(fpsLimit, displayCap);

    if(enabled()) {
      final Object scene = EngineStates.currentEngineState_8004dd04 == null ? null : EngineStates.currentEngineState_8004dd04.getClass();
      if(!scaler.frame(now, interval, effectiveFpsLimit, scene)) {
        return false;
      }
      LOGGER.info("Dynamic resolution changes to %s", rungs[scaler.index()]);
      return true;
    }

    if(cap != Resolution.NATIVE) {
      return false;
    }

    final int height = fightHeight();
    if(updateFight()) {
      return fightHeight() != height;
    }

    if(!fight || !FIGHTS.frame(now, interval, effectiveFpsLimit, capHeight)) {
      return false;
    }

    LOGGER.info("Fight in arena %d changes to %d lines", battleStage_800bb0f4, FIGHTS.height(capHeight));
    return true;
  }

  /** Every resolution below the configured one, and that one on top. Native stands for the window height. */
  private static void rebuildIfCapChanged(final Resolution configured, final int targetHeight) {
    if(rungs != null && cap == configured && capHeight == targetHeight) {
      return;
    }

    cap = configured;
    capHeight = targetHeight;
    final int top = configured == Resolution.NATIVE ? targetHeight : configured.verticalResolution;
    final List<Resolution> list = new ArrayList<>();
    for(final Resolution resolution : Resolution.values()) {
      if(resolution != Resolution.NATIVE && resolution.verticalResolution < top) {
        list.add(resolution);
      }
    }
    list.add(configured);
    rungs = list.toArray(new Resolution[0]);

    final int[] heights = new int[rungs.length];
    for(int i = 0; i < heights.length; i++) {
      heights[i] = rungs[i] == Resolution.NATIVE ? targetHeight : rungs[i].verticalResolution;
    }
    scaler = new ResolutionScaler(heights);
  }
}
