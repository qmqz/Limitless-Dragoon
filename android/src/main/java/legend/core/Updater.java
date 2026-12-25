package legend.core;

import android.content.pm.ApplicationInfo;
import legend.game.android.AndroidEnv;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Android variant: checks this repo's GitHub releases on a background thread
 * via HttpURLConnection (java.net.http doesn't exist before API 33). Public
 * surface matches upstream Updater; {@link Release#getPlatformDownloadUrl()}
 * returns the release's Android APK URL so {@link SelfUpdater} can download
 * and install it in-app (falling back to the release page in a browser if a
 * release has no APK asset).
 */
public class Updater {
  private static final Logger LOGGER = LogManager.getFormatterLogger(Updater.class);

  private static final String UPDATE_URL = "https://api.github.com/repos/qmqz/Limitless-Dragoon/releases";

  private static final long MAX_WAIT_MS = 5_000;

  private Thread activeCheck;

  public void delete() {
  }

  public void check(final Consumer<Release> onComplete) {
    synchronized(this) {
      if(this.activeCheck != null) {
        return;
      }

      // The Android build has no build timestamp, so unlike on PC, only debug builds count as custom builds
      if((AndroidEnv.context().getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
        LOGGER.info("Debug build, skipping update check");
        onComplete.accept(null);
        return;
      }

      LOGGER.info("Checking for updates...");
      this.activeCheck = new Thread(() -> this.runCheck(onComplete), "Updater");
      this.activeCheck.setDaemon(true);
      this.activeCheck.start();
    }

    // The title screen waits for an answer. A bad connection mustn't hold up the game, and looking up
    // the host has no timeout of its own, so answer "no update" first when the check takes too long.
    final Thread deadline = new Thread(() -> {
      try {
        Thread.sleep(MAX_WAIT_MS);
      } catch(final InterruptedException e) {
        return;
      }

      this.answer(null, onComplete, true);
    }, "Updater deadline");
    deadline.setDaemon(true);
    deadline.start();
  }

  /** A late result still counts, it is shown the next time the title screen opens */
  private void answer(final Release release, final Consumer<Release> onComplete, final boolean timedOut) {
    synchronized(this) {
      if(timedOut) {
        if(this.activeCheck == null) {
          return;
        }

        LOGGER.info("The update check is slow, starting without it");
      } else {
        this.activeCheck = null;
      }

      onComplete.accept(release);
    }
  }

  private void runCheck(final Consumer<Release> onComplete) {
    Release release = null;

    try {
      final HttpURLConnection conn = (HttpURLConnection)URI.create(UPDATE_URL).toURL().openConnection();
      conn.setConnectTimeout(10_000);
      conn.setReadTimeout(15_000);
      conn.setRequestProperty("Accept", "application/vnd.github+json");
      conn.setRequestProperty("User-Agent", "limitless-dragoon-android");

      if(conn.getResponseCode() / 100 != 2) {
        LOGGER.warn("Update check failed: %d", conn.getResponseCode());
      } else {
        // API 26 lacks InputStream.readAllBytes; read in chunks.
        final ByteArrayOutputStream body = new ByteArrayOutputStream();
        final byte[] chunk = new byte[8192];
        try(final InputStream in = conn.getInputStream()) {
          int read;
          while((read = in.read(chunk)) != -1) {
            body.write(chunk, 0, read);
          }
        }

        release = findUpdate(this.parseReleases(new JSONArray(new String(body.toByteArray(), StandardCharsets.UTF_8))), Version.GAME_VERSION);
      }

      conn.disconnect();
    } catch(final IOException | org.json.JSONException | RuntimeException e) {
      LOGGER.warn("Failed to check for updates", e);
    }

    if(release != null) {
      LOGGER.info("Found new release %s", release);
    } else {
      LOGGER.info("No updates found");
    }

    this.answer(release, onComplete, false);
  }

  /** The highest version that is newer than the installed one, or null. Release dates are ignored, see {@link ReleaseVersion#isNewer}. */
  static Release findUpdate(final List<Release> releases, final String installedVersion) {
    return releases
      .stream()
      .filter(r -> ReleaseVersion.isNewer(r.tag, installedVersion))
      .max(Comparator.comparing(r -> ReleaseVersion.parse(r.tag)))
      .orElse(null);
  }

  private List<Release> parseReleases(final JSONArray releasesJson) throws org.json.JSONException {
    final List<Release> releases = new ArrayList<>();

    for(int releaseIndex = 0; releaseIndex < releasesJson.length(); releaseIndex++) {
      final JSONObject releaseJson = releasesJson.getJSONObject(releaseIndex);

      // get asset download URLs from release
      final Map<String, String> assetUrls = new HashMap<>();
      if(releaseJson.has("assets")) {
        final JSONArray assets = releaseJson.getJSONArray("assets");
        for(int assetIndex = 0; assetIndex < assets.length(); assetIndex++) {
          final JSONObject asset = assets.getJSONObject(assetIndex);
          assetUrls.put(asset.getString("name"), asset.getString("browser_download_url"));
        }
      }

      releases.add(new Release(releaseJson.getString("tag_name"), releaseJson.getString("html_url"), ZonedDateTime.parse(releaseJson.getString("updated_at")), releaseJson.getBoolean("prerelease"), assetUrls));
    }

    return releases;
  }

  public static class Release {
    public final String tag;
    public final String uri;
    public final ZonedDateTime timestamp;
    public final boolean prerelease;
    public final Map<String, String> assetUrls;

    private Release(final String tag, final String uri, final ZonedDateTime timestamp, final boolean prerelease, final Map<String, String> assetUrls) {
      this.tag = tag;
      this.uri = uri;
      this.timestamp = timestamp;
      this.prerelease = prerelease;
      this.assetUrls = assetUrls;
    }

    private static final String ANDROID_APK_ASSET = "Limitless_Dragoon_Android.apk";

    /**
     * Returns the download URL for the Android APK asset in this release, or
     * {@code null} if the release has no APK (so the caller falls back to
     * opening the release page in a browser).
     */
    public String getPlatformDownloadUrl() {
      final String exact = this.assetUrls.get(ANDROID_APK_ASSET);
      if(exact != null) {
        return exact;
      }

      for(final Map.Entry<String, String> entry : this.assetUrls.entrySet()) {
        if(entry.getKey().toLowerCase(java.util.Locale.ROOT).endsWith(".apk")) {
          return entry.getValue();
        }
      }

      return null;
    }

    @Override
    public String toString() {
      return this.tag + ' ' + this.timestamp + (this.prerelease ? " (prerelease)" : "");
    }
  }
}
