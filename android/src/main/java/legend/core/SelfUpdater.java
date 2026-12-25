package legend.core;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import legend.core.lang.RawText;
import legend.core.lang.TextComponent;
import legend.game.android.AndroidEnv;
import legend.game.android.ApkInstallReceiver;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Android variant: downloads the release APK directly into an Android
 * {@link PackageInstaller.Session} on a background thread and commits it so
 * the system installer updates the app in place.
 *
 * <p>Always returns {@code false} from {@link #launchUpdater} so the title
 * screen stays open and renders live download/install status instead of
 * closing the window immediately like the desktop external-JAR updater does.
 */
public final class SelfUpdater {
  private SelfUpdater() { }

  private static final Logger LOGGER = LogManager.getFormatterLogger(SelfUpdater.class);

  private static final int CONNECT_TIMEOUT_MS = 15_000;
  private static final int READ_TIMEOUT_MS = 30_000;
  private static final int MAX_REDIRECTS = 5;
  private static final int BUFFER_SIZE = 32 * 1024;
  private static final long PROGRESS_INTERVAL_MS = 200;

  private static final AtomicBoolean ACTIVE = new AtomicBoolean(false);
  private static volatile Consumer<UpdateProgress> activeCallback;
  private static volatile Intent pendingConfirmIntent;

  public enum UpdateState {
    LAUNCHING_UPDATER,
    DONE,
    FAILED
  }

  /**
   * Progress info passed to the UI callback.
   */
  public record UpdateProgress(UpdateState state, TextComponent message) { }

  /**
   * Starts downloading and installing the Android APK in the background.
   *
   * @return always {@code false} so the title screen stays open to show progress
   */
  public static boolean launchUpdater(final String downloadUrl, final Consumer<UpdateProgress> progressCallback) {
    if(downloadUrl == null || !downloadUrl.startsWith("https://")) {
      LOGGER.warn("Refusing non-HTTPS update URL: %s", downloadUrl);
      report(progressCallback, UpdateState.FAILED, "Invalid update link.");
      return false;
    }

    final Context context = AndroidEnv.context();
    if(context == null) {
      report(progressCallback, UpdateState.FAILED, "Update unavailable.");
      return false;
    }

    if(!context.getPackageManager().canRequestPackageInstalls()) {
      LOGGER.info("Install-unknown-apps permission not granted; opening settings");
      final Intent settings = new Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:" + context.getPackageName())
      );
      AndroidEnv.startActivity(settings);
      report(progressCallback, UpdateState.FAILED, "Allow installs from this app, then tap Update again.");
      return false;
    }

    if(!ACTIVE.compareAndSet(false, true)) {
      activeCallback = progressCallback;
      final Intent confirm = pendingConfirmIntent;
      if(confirm != null) {
        LOGGER.info("Re-opening pending APK install confirmation");
        report(progressCallback, UpdateState.LAUNCHING_UPDATER, "Confirm update to install...");
        if(!AndroidEnv.startActivity(confirm)) {
          finishWithError("Could not open installer. Tap Update to try again.");
        }
        return false;
      }
      LOGGER.info("Update download already in progress");
      report(progressCallback, UpdateState.LAUNCHING_UPDATER, "Update already in progress...");
      return false;
    }

    pendingConfirmIntent = null;
    activeCallback = progressCallback;
    report(progressCallback, UpdateState.LAUNCHING_UPDATER, "Downloading update...");

    final Thread worker = new Thread(() -> runDownloadAndInstall(context, downloadUrl), "AndroidSelfUpdater");
    worker.setDaemon(true);
    worker.start();

    return false;
  }

  /**
   * Called by {@link ApkInstallReceiver} when Android's {@link PackageInstaller}
   * delivers the result of a committed install session.
   */
  public static void onInstallResult(final int status, final String statusMessage, final Intent confirmIntent) {
    final Consumer<UpdateProgress> callback = activeCallback;

    switch(status) {
      case PackageInstaller.STATUS_PENDING_USER_ACTION -> {
        if(confirmIntent == null) {
          LOGGER.warn("PackageInstaller requested user action without a confirmation intent");
          finishWithError("Could not open installer. Tap Update to try again.");
          return;
        }
        pendingConfirmIntent = confirmIntent;
        // Report FAILED so Ttle unlocks updateInProgress; if the OEM dismisses the installer
        // sheet without broadcasting STATUS_FAILURE_ABORTED, tapping Update re-opens confirmIntent.
        report(callback, UpdateState.FAILED, "Confirm update to install...");
        if(!AndroidEnv.startActivity(confirmIntent)) {
          finishWithError("Could not open installer. Tap Update to try again.");
        }
      }
      case PackageInstaller.STATUS_SUCCESS -> {
        LOGGER.info("APK update installed successfully");
        pendingConfirmIntent = null;
        activeCallback = null;
        ACTIVE.set(false);
        report(callback, UpdateState.DONE, "Update installed.");
      }
      case PackageInstaller.STATUS_FAILURE_ABORTED -> {
        LOGGER.info("APK update cancelled by user");
        finishWithError("Update cancelled. Tap Update to try again.");
      }
      case PackageInstaller.STATUS_FAILURE_STORAGE -> {
        LOGGER.warn("APK update failed: insufficient storage (%s)", statusMessage);
        finishWithError("Not enough storage space for update.");
      }
      case PackageInstaller.STATUS_FAILURE_CONFLICT -> {
        LOGGER.warn("APK update failed: package conflict/signature mismatch (%s)", statusMessage);
        finishWithError("Signature mismatch. Uninstall the old version first.");
      }
      case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
        LOGGER.warn("APK update failed: incompatible device (%s)", statusMessage);
        finishWithError("This update isn't compatible with your device.");
      }
      case PackageInstaller.STATUS_FAILURE_INVALID -> {
        LOGGER.warn("APK update failed: invalid APK (%s)", statusMessage);
        finishWithError("Downloaded update was damaged. Tap Update to retry.");
      }
      case PackageInstaller.STATUS_FAILURE_BLOCKED -> {
        LOGGER.warn("APK update blocked by device policy (%s)", statusMessage);
        finishWithError("Update blocked by device settings.");
      }
      default -> {
        LOGGER.warn("APK update failed (status=%d): %s", status, statusMessage);
        finishWithError("Install failed. Tap Update to try again.");
      }
    }
  }

  private static void runDownloadAndInstall(final Context context, final String downloadUrl) {
    final PackageInstaller installer = context.getPackageManager().getPackageInstaller();
    abandonStaleSessions(installer);

    HttpURLConnection conn = null;
    PackageInstaller.Session session = null;
    boolean committed = false;

    try {
      conn = openHttpsWithRedirects(downloadUrl);
      final int code = conn.getResponseCode();
      if(code != HttpURLConnection.HTTP_OK) {
        throw new IOException("Server returned HTTP " + code);
      }

      final long contentLength = conn.getContentLengthLong();
      final PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
      params.setAppPackageName(context.getPackageName());
      if(contentLength > 0) {
        params.setSize(contentLength);
      }
      if(Build.VERSION.SDK_INT >= 31) {
        params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
      }

      final int sessionId = installer.createSession(params);
      session = installer.openSession(sessionId);

      long downloaded = 0;
      long lastReportMs = 0;
      int lastPercent = -1;
      final byte[] buffer = new byte[BUFFER_SIZE];

      try(
        final InputStream in = conn.getInputStream();
        final OutputStream out = session.openWrite("Limitless_Dragoon_Android.apk", 0, contentLength > 0 ? contentLength : -1L)
      ) {
        int read;
        while((read = in.read(buffer)) != -1) {
          out.write(buffer, 0, read);
          downloaded += read;

          final long now = System.currentTimeMillis();
          final int percent = contentLength > 0 ? (int)Math.min(100, (downloaded * 100L) / contentLength) : -1;
          if(now - lastReportMs >= PROGRESS_INTERVAL_MS || (percent >= 0 && percent != lastPercent && percent == 100)) {
            lastReportMs = now;
            lastPercent = percent;
            report(activeCallback, UpdateState.LAUNCHING_UPDATER, formatProgress(downloaded, contentLength));
          }
        }

        if(downloaded == 0) {
          throw new IOException("Downloaded file was empty");
        }
        if(contentLength > 0 && downloaded != contentLength) {
          throw new IOException("Incomplete download (" + downloaded + " of " + contentLength + " bytes)");
        }

        session.fsync(out);
      }

      report(activeCallback, UpdateState.LAUNCHING_UPDATER, "Installing update...");

      final Intent resultIntent = new Intent(context, ApkInstallReceiver.class);
      resultIntent.setAction(ApkInstallReceiver.ACTION_INSTALL_RESULT);
      final int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
      final PendingIntent pendingIntent = PendingIntent.getBroadcast(context, sessionId, resultIntent, flags);

      session.commit(pendingIntent.getIntentSender());
      committed = true;
      LOGGER.info("Committed APK update session %d (%d bytes)", sessionId, downloaded);
    } catch(final IOException | RuntimeException e) {
      LOGGER.warn("Failed to download or stage Android update", e);
      if(session != null && !committed) {
        try {
          session.abandon();
        } catch(final RuntimeException ignored) {
        }
      }
      finishWithError("Update download failed. Tap Update to try again.");
    } finally {
      if(session != null) {
        try {
          session.close();
        } catch(final RuntimeException ignored) {
        }
      }
      if(conn != null) {
        conn.disconnect();
      }
    }
  }

  private static HttpURLConnection openHttpsWithRedirects(final String startUrl) throws IOException {
    URI current = URI.create(startUrl);
    for(int hop = 0; hop <= MAX_REDIRECTS; hop++) {
      if(!"https".equalsIgnoreCase(current.getScheme())) {
        throw new IOException("Refusing non-HTTPS redirect: " + current);
      }
      final HttpURLConnection conn = (HttpURLConnection)current.toURL().openConnection();
      conn.setInstanceFollowRedirects(false);
      conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
      conn.setReadTimeout(READ_TIMEOUT_MS);
      conn.setRequestProperty("User-Agent", "limitless-dragoon-android");
      conn.setRequestProperty("Accept-Encoding", "identity");

      final int code = conn.getResponseCode();
      if(code == HttpURLConnection.HTTP_MOVED_PERM
        || code == HttpURLConnection.HTTP_MOVED_TEMP
        || code == HttpURLConnection.HTTP_SEE_OTHER
        || code == 307
        || code == 308) {
        final String location = conn.getHeaderField("Location");
        conn.disconnect();
        if(location == null || location.isEmpty()) {
          throw new IOException("Redirect without Location header");
        }
        current = current.resolve(location);
        continue;
      }
      return conn;
    }
    throw new IOException("Too many redirects");
  }

  private static void abandonStaleSessions(final PackageInstaller installer) {
    try {
      for(final PackageInstaller.SessionInfo info : installer.getMySessions()) {
        try {
          installer.abandonSession(info.getSessionId());
        } catch(final RuntimeException ignored) {
        }
      }
    } catch(final RuntimeException ignored) {
    }
  }

  private static String formatProgress(final long downloaded, final long total) {
    final double doneMb = downloaded / (1024.0 * 1024.0);
    if(total > 0) {
      final int percent = (int)Math.min(100, (downloaded * 100L) / total);
      final double totalMb = total / (1024.0 * 1024.0);
      return String.format(Locale.US, "Downloading update... %d%% (%.1f / %.1f MB)", percent, doneMb, totalMb);
    }
    return String.format(Locale.US, "Downloading update... %.1f MB", doneMb);
  }

  private static void finishWithError(final String message) {
    final Consumer<UpdateProgress> callback = activeCallback;
    pendingConfirmIntent = null;
    activeCallback = null;
    ACTIVE.set(false);
    report(callback, UpdateState.FAILED, message);
  }

  private static void report(final Consumer<UpdateProgress> callback, final UpdateState state, final String message) {
    if(callback != null) {
      callback.accept(new UpdateProgress(state, new RawText(message)));
    }
  }
}
