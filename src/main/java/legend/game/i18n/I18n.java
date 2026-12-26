package legend.game.i18n;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.legendofdragoon.modloader.registries.RegistryDelegate;
import org.legendofdragoon.modloader.registries.RegistryEntry;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IllegalFormatException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

import static legend.core.GameEngine.LANG;

public final class I18n {
  private I18n() { }

  private static final Logger LOGGER = LogManager.getFormatterLogger(I18n.class);

  public static String translate(final String key) {
    return translateImpl(key, false, null);
  }

  public static String translate(final String key, final Object... args) {
    return translateImpl(key, true, args);
  }

  public static String translate(final RegistryEntry key) {
    return translate(key.getTranslationKey());
  }

  public static String translate(final RegistryEntry key, final Object... args) {
    return translate(key.getTranslationKey(), args);
  }

  public static String translate(final RegistryDelegate<?> key) {
    return translate(key.getTranslationKey());
  }

  public static String translate(final RegistryDelegate<?> key, final Object... args) {
    return translate(key.getTranslationKey(), args);
  }

  /** Normalizes locale tags such as {@code "pt-BR"}, {@code "pt_br"}, or {@code "it_IT"} into a {@link Locale}. */
  public static Locale normalizeLocale(@Nullable final String rawTag) {
    if(rawTag == null || rawTag.isBlank()) {
      return Locale.ENGLISH;
    }

    final String normalized = rawTag.trim().replace('-', '_');
    final String[] parts = normalized.split("_", 3);
    final String language = parts[0].toLowerCase(Locale.ROOT);
    if(language.isEmpty()) {
      return Locale.ENGLISH;
    }

    if(parts.length >= 2 && !parts[1].isBlank()) {
      return Locale.of(language, parts[1].toUpperCase(Locale.ROOT));
    }

    return Locale.of(language);
  }

  /** Formats a locale as the repository {@code .lang} filename code (e.g. {@code "it"} or {@code "pt_BR"}). */
  public static String toLangFileCode(@Nullable final Locale locale) {
    if(locale == null || locale.getLanguage().isBlank()) {
      return "en";
    }

    final String language = locale.getLanguage().toLowerCase(Locale.ROOT);
    final String country = locale.getCountry().toUpperCase(Locale.ROOT);
    return country.isEmpty() ? language : language + "_" + country;
  }

  /** Discovers {@code *.lang} locales inside {@code langDir} (supports {@code <locale>.lang} and {@code <prefix>.<locale>.lang}). */
  public static List<Locale> discoverSupportedLocales(@Nullable final Path langDir) {
    if(langDir == null || !Files.isDirectory(langDir)) {
      return List.of();
    }

    final Set<Locale> found = new LinkedHashSet<>();
    try(final Stream<Path> entries = Files.list(langDir)) {
      entries
        .filter(Files::isRegularFile)
        .map(path -> path.getFileName().toString())
        .filter(name -> name.endsWith(".lang"))
        .forEach(name -> {
          final String stem = name.substring(0, name.length() - ".lang".length());
          final int dot = stem.lastIndexOf('.');
          final String tag = dot >= 0 ? stem.substring(dot + 1) : stem;
          found.add(normalizeLocale(tag));
        });
    } catch(final IOException e) {
      LOGGER.warn("Failed to scan language directory %s", langDir, e);
      return List.of();
    }

    final List<Locale> sorted = new ArrayList<>(found);
    sorted.sort(Comparator.comparing(I18n::toLangFileCode));
    return List.copyOf(sorted);
  }

  private static String translateImpl(final String key, final boolean formatted, final Object[] args) {
    try {
      return formatted ? LANG.getTranslation(key, args) : LANG.getTranslation(key);
    } catch(final IllegalFormatException e) {
      LOGGER.error("Invalid String.format string %s", key, e);
      return key;
    }
  }
}
