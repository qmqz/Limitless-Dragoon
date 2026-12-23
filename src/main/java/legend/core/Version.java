package legend.core;

import java.io.IOException;
import java.io.InputStream;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Properties;

public final class Version {
  private Version() { }

  private static final String RESOURCE_NAME = "version.properties";
  private static final Properties PROPERTIES = loadProperties();

  /** Name shown to players */
  public static final String GAME_NAME = "Limitless Dragoon";
  /** Version shown to players. Independent of {@link #VERSION}, which is what mods declare compatibility with. */
  public static final String GAME_VERSION = "2.0.1";

  public static final String MAJOR = getProperty("major", "3");
  public static final String MINOR = getProperty("minor", "0");
  public static final String REVISION = getProperty("revision", "0");
  public static final String BUILD = getProperty("build", "SNAPSHOT");
  public static final String HASH = getProperty("hash", "COMMIT");
  public static final String CHANNEL = getProperty("channel", "CHANNEL");
  /** Engine/mod API version. Mods declare the version they support (e.g. ^3.0.0), so changing the major version stops existing mods from loading. */
  public static final String VERSION = MAJOR + '.' + MINOR + '.' + REVISION;
  public static final String FULL_VERSION = GAME_VERSION + '-' + BUILD + '-' + CHANNEL;
  public static final ZonedDateTime TIMESTAMP = parseTimestamp(getProperty("timestamp", ""));

  private static Properties loadProperties() {
    final Properties props = new Properties();
    try(InputStream stream = Version.class.getResourceAsStream(RESOURCE_NAME)) {
      if(stream != null) {
        props.load(stream);
      }
    } catch(final IOException ignored) {
      // Fall back to default development constants when version metadata is unavailable
    }
    return props;
  }

  private static String getProperty(final String key, final String defaultValue) {
    final String value = PROPERTIES.getProperty(key);
    return value == null || value.isBlank() ? defaultValue : value.trim();
  }

  private static ZonedDateTime parseTimestamp(final String raw) {
    if(raw == null || raw.isBlank()) {
      return null;
    }
    try {
      return ZonedDateTime.parse(raw);
    } catch(final DateTimeParseException ignored) {
      return null;
    }
  }

  /** Whether this is the Steam Deck download, which has its own launcher */
  public static boolean isSteamDeck() {
    return "steamdeck".equals(getProperty("package", ""));
  }

  public static boolean isMac() {
    final String os = System.getProperty("os.name").toLowerCase(Locale.US);
    return os.contains("mac os x") || os.contains("darwin") || os.contains("osx");
  }

  public static boolean isRelease() {
    return "release".equals(CHANNEL);
  }
}
