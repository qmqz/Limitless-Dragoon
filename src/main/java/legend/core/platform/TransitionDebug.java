package legend.core.platform;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Lightweight opt-in trace logger for diagnosing battle-transition hangs or stalls
 * (e.g. Linux / Steam Deck graphics driver issues).
 */
public final class TransitionDebug {
  private static final Logger LOGGER = LogManager.getFormatterLogger(TransitionDebug.class);
  private static final String ENV_VAR = "transition_debug";
  private static final String SYS_PROP = "limitlessdragoon.transitionDebug";
  private static final boolean ENV_ENABLED = "true".equalsIgnoreCase(System.getenv(ENV_VAR));

  private TransitionDebug() { }

  public static boolean isEnabled() {
    return ENV_ENABLED || Boolean.getBoolean(SYS_PROP);
  }

  public static void trace(final String phase) {
    if(isEnabled()) {
      LOGGER.info("[transition_debug] %s (t=%d ns, thread=%s)", phase, System.nanoTime(), Thread.currentThread().getName());
    }
  }

  public static void trace(final String format, final Object... args) {
    if(isEnabled()) {
      LOGGER.info("[transition_debug] " + format + " (t=%d ns, thread=%s)", appendMeta(args));
    }
  }

  private static Object[] appendMeta(final Object[] args) {
    final Object[] combined = new Object[args.length + 2];
    System.arraycopy(args, 0, combined, 0, args.length);
    combined[args.length] = System.nanoTime();
    combined[args.length + 1] = Thread.currentThread().getName();
    return combined;
  }
}
