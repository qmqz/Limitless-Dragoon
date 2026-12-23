package legend.core;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.regex.Pattern;

public class Updater {
  private static final Logger LOGGER = LogManager.getFormatterLogger(Updater.class);

  public static final String DEFAULT_UPDATE_REPO = "qmqz/Limitless-Dragoon";
  private static final String UPDATE_REPO_PROPERTY = "limitlessdragoon.updateRepo";
  private static final String UPDATE_REPO_ENV = "LIMITLESS_DRAGOON_UPDATE_REPO";
  private static final String GITHUB_RELEASES_URL_FORMAT = "https://api.github.com/repos/%s/releases";
  private static final Pattern UPDATE_REPO_PATTERN = Pattern.compile("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+");

  private HttpClient client;

  private CompletableFuture<?> activeCheck;

  public void delete() {
    if(this.client != null) {
      this.client.close();
    }
  }

  public static String resolveUpdateUrl() {
    final String configured = System.getProperty(UPDATE_REPO_PROPERTY);
    final String raw = configured != null ? configured : System.getenv(UPDATE_REPO_ENV);
    final String trimmed;
    if(raw == null) {
      trimmed = DEFAULT_UPDATE_REPO;
    } else {
      trimmed = raw.trim();
      if(trimmed.isEmpty() || "off".equalsIgnoreCase(trimmed) || "none".equalsIgnoreCase(trimmed)) {
        return null;
      }
    }

    if(!UPDATE_REPO_PATTERN.matcher(trimmed).matches()) {
      LOGGER.warn("Ignoring invalid update repository '%s' (expected 'owner/repo')", trimmed);
      return null;
    }

    final int slash = trimmed.indexOf('/');
    final String owner = trimmed.substring(0, slash);
    final String repo = trimmed.substring(slash + 1);
    if(".".equals(owner) || "..".equals(owner) || ".".equals(repo) || "..".equals(repo)) {
      LOGGER.warn("Ignoring invalid update repository '%s' (expected 'owner/repo')", trimmed);
      return null;
    }

    return GITHUB_RELEASES_URL_FORMAT.formatted(trimmed);
  }

  public void check(final Consumer<Release> onComplete) {
    synchronized(this) {
      if(this.activeCheck != null) {
        return;
      }

      final String updateUrl = resolveUpdateUrl();
      if(updateUrl == null) {
        LOGGER.info("Update check disabled (no update repository configured)");
        onComplete.accept(null);
        return;
      }

      //noinspection ConstantValue
      if(Version.TIMESTAMP == null) {
        // If the build timestamp is null, we're running in the IDE or using a custom build that was compiled manually
        LOGGER.info("Custom build, skipping update check");
        onComplete.accept(null);
        return;
      }

      if(this.client == null) {
        try {
          this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build();
        } catch(final Throwable r) {
          LOGGER.error("Failed to initialize updater", r);
        }

        if(this.client == null) {
          onComplete.accept(null);
          return;
        }
      }

      LOGGER.info("Checking for updates...");
      this.activeCheck = this.get(updateUrl, response -> this.onCheckComplete(response, onComplete));
    }
  }

  private void onCheckComplete(final HttpResponse<String> response, final Consumer<Release> onComplete) {
    Release release = null;
    boolean parseFailed = false;
    if(response != null && response.statusCode() >= 200 && response.statusCode() < 300) {
      try {
        release = findUpdate(parseReleases(new JSONArray(response.body())), Version.GAME_VERSION);
      } catch(final RuntimeException e) {
        parseFailed = true;
        LOGGER.warn("Failed to parse update response", e);
      }
    }

    synchronized(this) {
      this.activeCheck = null;
      if(release != null) {
        LOGGER.info("Found new release %s", release);
        onComplete.accept(release);
      } else {
        if(response != null && !parseFailed) {
          LOGGER.info("No updates found");
        }
        onComplete.accept(null);
      }
    }
  }

  /** The highest version that is newer than the installed one, or null. Release dates are ignored, see {@link ReleaseVersion#isNewer}. */
  static Release findUpdate(final List<Release> releases, final String installedVersion) {
    return releases
      .stream()
      .filter(r -> ReleaseVersion.isNewer(r.tag, installedVersion))
      .max(Comparator.comparing(r -> ReleaseVersion.parse(r.tag)))
      .orElse(null);
  }

  static List<Release> parseReleases(final JSONArray releasesJson) {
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

      final Release release = new Release(releaseJson.getString("tag_name"), releaseJson.getString("html_url"), ZonedDateTime.parse(releaseJson.getString("updated_at")), releaseJson.getBoolean("prerelease"), assetUrls);
      releases.add(release);
      LOGGER.info("Found release %s", release);
    }

    return releases;
  }

  private CompletableFuture<Void> get(final String url, final Consumer<HttpResponse<String>> listener) {
    final HttpRequest request = HttpRequest.newBuilder(URI.create(url)).GET().build();
    final CompletableFuture<HttpResponse<String>> responseFuture = this.client.sendAsync(request, HttpResponse.BodyHandlers.ofString());

    return responseFuture
      .handle((response, error) -> {
        if(error != null) {
          LOGGER.warn("Failed to check for updates", error);
          listener.accept(null);
          return null;
        }

        final int statusCode = response.statusCode();
        if(statusCode < 200 || statusCode >= 300) {
          LOGGER.warn("Request to %s failed: %d", response.uri(), statusCode);
          listener.accept(null);
          return null;
        }

        listener.accept(response);
        return null;
      });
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

    /**
     * returns the download URL for the archive script also determines OS dynamically or null if not found.
     */
    public String getPlatformDownloadUrl() {
      final String os = System.getProperty("os.name", "").toLowerCase(Locale.US);
      final String arch = System.getProperty("os.arch", "").toLowerCase(Locale.US);
      final boolean isArm = arch.startsWith("arm") || arch.startsWith("aarch64");

      final String keyword;
      if(os.contains("win")) {
        keyword = "Windows";
      } else if(os.contains("mac")) {
        keyword = isArm ? "MacOS_M1" : "MacOS_Intel";
      } else if(Version.isSteamDeck()) {
        keyword = "Steam_Deck";
      } else {
        keyword = isArm ? "Linux_ARM64" : "Linux";
      }

      for(final var entry : this.assetUrls.entrySet()) {
        if(entry.getKey().contains(keyword)) {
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
