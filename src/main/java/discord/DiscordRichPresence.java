package discord;

import de.jcm.discordgamesdk.Core;
import de.jcm.discordgamesdk.CreateParams;
import de.jcm.discordgamesdk.GameSDKException;
import de.jcm.discordgamesdk.LogLevel;
import de.jcm.discordgamesdk.activity.Activity;
import legend.core.Async;
import legend.core.Version;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.time.Instant;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class DiscordRichPresence {
  private static final Logger LOGGER = LogManager.getFormatterLogger(DiscordRichPresence.class);

  public static final String ENABLED_PROPERTY = "limitlessdragoon.discord.enabled";
  public static final String ENABLED_ENV = "LIMITLESS_DRAGOON_DISCORD_ENABLED";
  public static final String APP_ID_PROPERTY = "limitlessdragoon.discord.appId";
  public static final String APP_ID_ENV = "LIMITLESS_DRAGOON_DISCORD_APP_ID";
  public static final String LARGE_IMAGE_PROPERTY = "limitlessdragoon.discord.largeImage";
  public static final String LARGE_IMAGE_ENV = "LIMITLESS_DRAGOON_DISCORD_LARGE_IMAGE";

  /**
   * Discord Application ID for Limitless Dragoon Rich Presence.
   *
   * <p>Can be overridden at runtime via {@value #APP_ID_PROPERTY} or {@value #APP_ID_ENV}
   * (set to empty or {@code 0} to disable).
   */
  public static final long DEFAULT_APP_ID = 1584857546529972236L;
  public static final String DEFAULT_LARGE_IMAGE_URL = "";
  private static final long INIT_TIMEOUT_SECONDS = 10L;

  private static volatile boolean enabled = resolveEnabled();

  private Core core;
  private boolean destroyed;
  private CompletableFuture<Void> initFuture;
  private AtomicBoolean activeAttemptCancelled;
  private long initGeneration;
  public final Activity activity;

  public DiscordRichPresence() {
    this.activity = new Activity();
    this.activity.timestamps().setStart(Instant.now());

    final String largeImage = resolveLargeImageUrl();
    if(!largeImage.isEmpty()) {
      this.activity.assets().setLargeImage(largeImage);
      this.activity.assets().setLargeText(Version.GAME_NAME);
    }
  }

  public static boolean isEnabled() {
    return enabled;
  }

  public static void setEnabled(final boolean enabled) {
    DiscordRichPresence.enabled = enabled;
  }

  public void tick() {
    if(!isEnabled()) {
      return;
    }

    final Core activeCore;
    synchronized(this) {
      if(this.destroyed || this.core == null) {
        return;
      }
      activeCore = this.core;
    }

    if(!activeCore.isOpen()) {
      return;
    }

    try {
      activeCore.runCallbacks();
    } catch(final GameSDKException ignored) { }
  }

  public void updateActivity() {
    if(!isEnabled()) {
      return;
    }

    final Core activeCore;
    synchronized(this) {
      if(this.destroyed || this.core == null) {
        return;
      }
      activeCore = this.core;
    }

    if(!activeCore.isOpen()) {
      return;
    }

    try {
      activeCore.activityManager().updateActivity(this.activity);
    } catch(final GameSDKException ignored) { }
  }

  public void init() {
    if(!isEnabled()) {
      LOGGER.info("Discord rich presence is disabled");
      return;
    }

    final long appId = resolveAppId();
    if(appId <= 0L) {
      LOGGER.info("Discord rich presence skipped because no valid app ID is configured");
      return;
    }

    final long generation;
    final AtomicBoolean attemptCancelled = new AtomicBoolean(false);
    final CompletableFuture<Void> future;
    synchronized(this) {
      if(this.destroyed || this.core != null || (this.initFuture != null && !this.initFuture.isDone())) {
        return;
      }

      generation = ++this.initGeneration;
      future = Async.run(() -> {
        if(attemptCancelled.get() || !isEnabled()) {
          return;
        }

        try(final CreateParams params = new CreateParams()) {
          params.setClientID(appId);
          final long paramFlags = CreateParams.Flags.toLong(CreateParams.Flags.NO_REQUIRE_DISCORD, CreateParams.Flags.SUPPRESS_EXCEPTIONS);
          params.setFlags(paramFlags);

          final Core created = new Core(params);
          try {
            created.setLogHook(LogLevel.ERROR, (level, string) -> LOGGER.error(string));
            created.setLogHook(LogLevel.WARN, (level, string) -> LOGGER.warn(string));
            created.setLogHook(LogLevel.INFO, (level, string) -> LOGGER.info(string));
            created.setLogHook(LogLevel.DEBUG, (level, string) -> LOGGER.debug(string));
            created.setLogHook(LogLevel.VERBOSE, (level, string) -> LOGGER.trace(string));

            final boolean closeImmediately;
            synchronized(this) {
              if(this.destroyed || attemptCancelled.get() || this.initGeneration != generation || !isEnabled()) {
                closeImmediately = true;
              } else {
                this.core = created;
                closeImmediately = false;
              }
            }

            if(closeImmediately) {
              safeClose(created);
            }
          } catch(final Throwable t) {
            safeClose(created);
            throw t;
          }
        }
      });

      this.activeAttemptCancelled = attemptCancelled;
      this.initFuture = future;
    }

    future
      .orTimeout(INIT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
      .whenComplete((ignored, t) -> {
        if(t != null) {
          attemptCancelled.set(true);
        }

        Core coreToClose = null;
        final boolean suppressedCancel;
        synchronized(this) {
          suppressedCancel = t instanceof CancellationException && (this.destroyed || this.initGeneration != generation);
          if(this.initGeneration == generation) {
            this.initFuture = null;
            this.activeAttemptCancelled = null;
            if(t != null && this.core != null) {
              coreToClose = this.core;
              this.core = null;
            }
          }
        }

        if(coreToClose != null) {
          safeClose(coreToClose);
        }

        if(t != null && !suppressedCancel) {
          LOGGER.warn("Failed to initialize Discord rich presence", t);
        }
      });
  }

  public void destroy() {
    final Core coreToClose;
    final CompletableFuture<Void> futureToCancel;
    final AtomicBoolean attemptCancelledToSet;
    synchronized(this) {
      this.destroyed = true;
      this.initGeneration++;
      coreToClose = this.core;
      this.core = null;
      futureToCancel = this.initFuture;
      this.initFuture = null;
      attemptCancelledToSet = this.activeAttemptCancelled;
      this.activeAttemptCancelled = null;
    }

    if(attemptCancelledToSet != null) {
      attemptCancelledToSet.set(true);
    }
    if(futureToCancel != null) {
      futureToCancel.cancel(false);
    }
    if(coreToClose != null) {
      safeClose(coreToClose);
    }
  }

  private static void safeClose(final Core core) {
    try {
      core.close();
    } catch(final GameSDKException e) {
      LOGGER.debug("Ignoring Discord SDK error while closing core", e);
    } catch(final RuntimeException t) {
      LOGGER.warn("Failed to close Discord rich presence core", t);
    }
  }

  private static boolean resolveEnabled() {
    final String value = getSetting(ENABLED_PROPERTY, ENABLED_ENV);
    if(value == null || value.isBlank()) {
      return true;
    }
    return Boolean.parseBoolean(value.trim());
  }

  private static long resolveAppId() {
    final String value = getSetting(APP_ID_PROPERTY, APP_ID_ENV);
    if(value == null) {
      return DEFAULT_APP_ID;
    }
    final String trimmed = value.trim();
    if(trimmed.isEmpty()) {
      return 0L;
    }
    try {
      final long parsed = Long.parseLong(trimmed);
      if(parsed <= 0L) {
        LOGGER.warn("Invalid Discord app ID '%s'; disabling rich presence", trimmed);
        return 0L;
      }
      return parsed;
    } catch(final NumberFormatException e) {
      LOGGER.warn("Invalid Discord app ID '%s'; disabling rich presence", trimmed, e);
      return 0L;
    }
  }

  private static String resolveLargeImageUrl() {
    final String value = getSetting(LARGE_IMAGE_PROPERTY, LARGE_IMAGE_ENV);
    if(value == null) {
      return DEFAULT_LARGE_IMAGE_URL;
    }
    return value.trim();
  }

  private static String getSetting(final String propertyKey, final String envKey) {
    final String propertyValue = System.getProperty(propertyKey);
    if(propertyValue != null) {
      return propertyValue;
    }
    return System.getenv(envKey);
  }
}
