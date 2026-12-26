package legend.game.i18n;

import legend.core.GameEngine;
import legend.core.font.JapaneseFont;
import legend.game.types.LodString;
import legend.game.unpacker.LanguageDisc;
import legend.game.unpacker.LanguageDiscUnpacker;
import legend.game.unpacker.Loader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.annotation.Nullable;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The official translation of the game, read from the player's own discs by {@link LanguageDiscUnpacker}. Everything here gives back
 * the English original if there is no translation, so it is always safe to use.
 */
public final class DiscLanguage {
  private DiscLanguage() { }

  private static final Logger LOGGER = LogManager.getFormatterLogger(DiscLanguage.class);

  /** Menu, items, equipment, goods, additions, chapters, and places as they are shown on save files */
  public static final String MENU = "S_ITEM";
  public static final String MONSTERS = "S_BTLD";
  public static final String WORLD_MAP = "WMAP";
  public static final String BATTLE = "BTTL";

  /** The only lang entries that have the same text as the original game. Everything else is translated in the lang files. */
  private static final Pattern RETAIL_KEYS = Pattern.compile("^lod\\.(?:equipment|items|goods|additions)\\..+\\.(?:name|description)$");

  /** Names that are different in our lang file and on the US discs */
  private static final Map<String, String> RENAMED = Map.of(
    "ferry of styx", "flurry of styx",
    "5-ring shattering", "5 ring shattering",
    "non-elemental attack for all (multi).", "unbased attack for all (multi).",
    "non-elemental attack for all (multi) (repeat).", "unbased attack for all (multi) (repeat)."
  );

  private static final Pattern WHITESPACE = Pattern.compile("\\s+");
  private static final Pattern SCRIPT_PATH = Pattern.compile("DRGN\\d+/\\d+(?:/\\d+)*");

  private record Translation(Map<String, String> text, Map<String, Map<String, String>> textOverrides, Map<String, Map<String, String>> names) { }

  /** Size of a text in characters and lines */
  public record TextSize(int width, int height) { }

  /** @param text The translated text, or the original if it is not translated */
  public record ScriptText(LodString original, LodString text) {
    /** Scripts have the size of the textbox built in, so it has to change along with the text */
    public int width(final int originalWidth) {
      if(this.original == this.text) {
        return originalWidth;
      }

      final int width = measure(this.text).width;
      return measure(this.original).width == originalWidth ? width : Math.max(width, originalWidth);
    }

    public int height(final int originalHeight) {
      if(this.original == this.text) {
        return originalHeight;
      }

      final int height = measure(this.text).height;
      return measure(this.original).height == originalHeight ? height : Math.max(height, originalHeight);
    }
  }

  @Nullable
  private static volatile Translation translation;
  @Nullable
  private static Path picturesRoot;
  @Nullable
  private static Path voicesRoot;

  /** Loads the translation for a language, if the player has the discs for it. Must be called after the lang files are loaded. */
  public static synchronized void load(final Locale locale, final boolean voices) {
    final LanguageDisc language = LanguageDisc.byCode(locale.getLanguage());
    Translation loaded = null;
    Path root = null;

    if(language != null && LanguageDiscUnpacker.isUnpacked(language)) {
      root = LanguageDiscUnpacker.getRoot(language);

      try {
        if(language == LanguageDisc.JAPANESE) {
          JapaneseFont.loadDisc(root);
        }
        loaded = read(root);
      } catch(final IOException | RuntimeException e) {
        LOGGER.error("Failed to load language %s", language.code(), e);
        root = null;
      }
    }

    translation = loaded;
    picturesRoot = replaceRoot(picturesRoot, root == null ? null : root.resolve(LanguageDiscUnpacker.PICTURES_DIR));
    voicesRoot = replaceRoot(voicesRoot, root == null || !voices ? null : root.resolve(LanguageDiscUnpacker.VOICES_DIR));

    if(loaded != null) {
      GameEngine.addLangOverrides(createLangOverrides(loaded));
      LOGGER.info("Using language %s from discs", language.code());
    }
  }

  public static boolean isActive() {
    return translation != null;
  }

  @Nullable
  private static Path replaceRoot(@Nullable final Path oldRoot, @Nullable final Path newRoot) {
    if(oldRoot != null && !oldRoot.equals(newRoot)) {
      Loader.removeOverrideRoot(oldRoot);
    }

    if(newRoot != null && !newRoot.equals(oldRoot)) {
      // Mods that replace the same files take priority
      Loader.registerFallbackOverrideRoot(newRoot);
    }

    return newRoot;
  }

  private static Translation read(final Path root) throws IOException {
    final Map<String, String> text;
    final Map<String, Map<String, String>> overrides = new HashMap<>();
    final Map<String, Map<String, String>> names = new HashMap<>();

    try(final DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(root.resolve(LanguageDiscUnpacker.TEXT_FILE))))) {
      text = readMap(in);
      final int count = in.readInt();
      for(int i = 0; i < count; i++) {
        final String path = in.readUTF();
        overrides.put(path, readMap(in));
      }
    }

    try(final DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(root.resolve(LanguageDiscUnpacker.NAMES_FILE))))) {
      final int count = in.readInt();
      for(int i = 0; i < count; i++) {
        final String section = in.readUTF();
        final Map<String, String> normalized = new HashMap<>();
        readMap(in).forEach((us, name) -> normalized.putIfAbsent(normalize(us), name.strip()));
        names.put(section, normalized);
      }
    }

    return new Translation(text, overrides, names);
  }

  private static Map<String, String> readMap(final DataInputStream in) throws IOException {
    final int count = in.readInt();
    final Map<String, String> map = new HashMap<>();
    for(int i = 0; i < count; i++) {
      final String key = in.readUTF();
      map.put(key, in.readUTF());
    }

    return map;
  }

  private static String normalize(final String text) {
    return WHITESPACE.matcher(text).replaceAll(" ").strip().toLowerCase(Locale.ROOT);
  }

  private static Map<String, String> createLangOverrides(final Translation translation) {
    final Map<String, String> names = translation.names.getOrDefault(MENU, Map.of());
    final Properties english = new Properties();

    try(final InputStream in = DiscLanguage.class.getClassLoader().getResourceAsStream("lod/lang/en.lang")) {
      if(in == null) {
        LOGGER.warn("English lang file not found");
        return Map.of();
      }

      english.load(new InputStreamReader(in, StandardCharsets.UTF_8));
    } catch(final IOException e) {
      LOGGER.warn("Failed to load English lang file", e);
      return Map.of();
    }

    final Map<String, String> overrides = new HashMap<>();
    for(final String key : english.stringPropertyNames()) {
      if(RETAIL_KEYS.matcher(key).matches()) {
        final String us = normalize(english.getProperty(key).replace("%%", "%"));
        final String name = names.get(RENAMED.getOrDefault(us, us));

        if(name != null) {
          overrides.put(key, name.replace("%", "%%"));
        }
      }
    }

    LOGGER.info("Using %d names and descriptions from discs", overrides.size());
    return overrides;
  }

  /** Translates a name that is not in the lang files */
  public static String name(final String section, @Nullable final String english) {
    final Translation current = translation;
    if(current == null || english == null) {
      return english;
    }

    return current.names.getOrDefault(section, Map.of()).getOrDefault(normalize(english), english);
  }

  /** Same as {@link #name}, but on a single line */
  public static String nameOnOneLine(final String section, @Nullable final String english) {
    final String name = name(section, english);
    return name == null || name.equals(english) ? name : WHITESPACE.matcher(name).replaceAll(" ");
  }

  /** @param scriptName The name of the script that shows this text. Some lines are translated differently depending on who says them. */
  public static ScriptText scriptText(final String scriptName, final LodString original) {
    final Translation current = translation;
    if(current == null) {
      return new ScriptText(original, original);
    }

    final int length = original.length() + 1;
    final char[] chars = new char[length];
    for(int i = 0; i < length; i++) {
      chars[i] = (char)original.charAt(i);
    }

    final String key = new String(chars);
    final Matcher path = SCRIPT_PATH.matcher(scriptName);
    String text = path.find() ? current.textOverrides.getOrDefault(path.group(), Map.of()).get(key) : null;

    if(text == null) {
      text = current.text.get(key);
    }

    if(text == null) {
      LOGGER.debug("No translation for \"%s\" in %s", original, scriptName);
      return new ScriptText(original, original);
    }

    final int[] codes = new int[text.length()];
    for(int i = 0; i < codes.length; i++) {
      codes[i] = text.charAt(i);
    }

    return new ScriptText(original, new LodString(codes));
  }

  /** Whether a file with voices, such as a movie, comes from the discs of the current language */
  public static synchronized boolean hasVoiceFile(final String file) {
    return voicesRoot != null && Files.isRegularFile(voicesRoot.resolve(file));
  }

  public static TextSize measure(final LodString text) {
    int width = 0;
    int maxWidth = 0;
    int height = 1;
    int maxHeight = 1;

    for(int i = 0; i <= text.length(); i++) {
      final int code = text.charAt(i);

      switch(code >>> 8) {
        case 0xa0 -> {
          return new TextSize(maxWidth, maxHeight);
        }

        case 0xa1 -> {
          width = 0;
          height++;
          maxHeight = Math.max(maxHeight, height);
        }

        // Continues in an empty textbox
        case 0xa3 -> {
          width = 0;
          height = 1;
        }

        // Name of an input action, shown as a button
        case 0xc0 -> {
          width++;
          maxWidth = Math.max(maxWidth, width);
          i += ((code & 0xff) + 1) / 2;
        }

        default -> {
          if(code < 0xa000) {
            width++;
            maxWidth = Math.max(maxWidth, width);
          }
        }
      }
    }

    return new TextSize(maxWidth, maxHeight);
  }

}
