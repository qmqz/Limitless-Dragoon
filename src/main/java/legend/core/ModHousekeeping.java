package legend.core;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Cleans up older duplicate or superseded bundled mod JARs in {@code mods/}
 * before the mod loader scans the directory. This lets players extract the
 * optional 4K texture pack (or an updated release archive) directly into their
 * game folder without manually skipping or deleting outdated JARs.
 */
public final class ModHousekeeping {
  private ModHousekeeping() { }

  private static final Logger LOGGER = LogManager.getFormatterLogger(ModHousekeeping.class);

  private static final Pattern VERSIONED_JAR = Pattern.compile("^([A-Za-z0-9_]+)-v(\\d+)\\.jar$", Pattern.CASE_INSENSITIVE);

  /**
   * Maps a bundled replacement mod's lowercase base name to the lowercase base
   * names of older separate mods it supersedes.
   */
  private static final Map<String, List<String>> SUPERSEDED_BY = Map.of(
    "hdparty", List.of("originaldart", "partyfield")
  );

  private record VersionedMod(Path path, String fileName, String key, int version) { }

  /**
   * Scans {@code modsDir} and deletes older versions of duplicate versioned
   * mod JARs (keeping the highest {@code -vN}) as well as legacy JARs
   * superseded by a newer bundled replacement present in the same directory.
   *
   * @return number of outdated mod JARs removed
   */
  public static int cleanOutdatedMods(final Path modsDir) {
    if(modsDir == null || !Files.isDirectory(modsDir)) {
      return 0;
    }

    final Map<String, List<VersionedMod>> byKey = new HashMap<>();
    try(final DirectoryStream<Path> stream = Files.newDirectoryStream(modsDir, "*.jar")) {
      for(final Path entry : stream) {
        if(!Files.isRegularFile(entry)) {
          continue;
        }
        final Path fileNamePath = entry.getFileName();
        if(fileNamePath == null) {
          continue;
        }
        final String fileName = fileNamePath.toString();
        final Matcher matcher = VERSIONED_JAR.matcher(fileName);
        if(!matcher.matches()) {
          continue;
        }
        final String key = matcher.group(1).toLowerCase(Locale.ROOT);
        final int version;
        try {
          version = Integer.parseInt(matcher.group(2));
        } catch(final NumberFormatException ignored) {
          continue;
        }
        byKey.computeIfAbsent(key, ignored -> new ArrayList<>())
          .add(new VersionedMod(entry, fileName, key, version));
      }
    } catch(final IOException e) {
      LOGGER.warn("Failed to scan mods directory %s for outdated JARs", modsDir, e);
      return 0;
    }

    int removed = 0;

    // 1. Keep only the highest -vN for any mod with multiple versions present.
    final Map<String, VersionedMod> keptByKey = new HashMap<>();
    for(final var entry : byKey.entrySet()) {
      final List<VersionedMod> list = entry.getValue();
      list.sort(Comparator.comparingInt(VersionedMod::version).reversed().thenComparing(VersionedMod::fileName));
      final VersionedMod newest = list.get(0);
      keptByKey.put(entry.getKey(), newest);

      for(int i = 1; i < list.size(); i++) {
        final VersionedMod older = list.get(i);
        if(deleteQuietly(older.path, older.fileName, newest.fileName)) {
          removed++;
        }
      }
    }

    // 2. Remove legacy mods whose bundled replacement is present.
    for(final var rule : SUPERSEDED_BY.entrySet()) {
      final VersionedMod replacement = keptByKey.get(rule.getKey());
      if(replacement == null) {
        continue;
      }
      for(final String legacyKey : rule.getValue()) {
        final List<VersionedMod> legacyList = byKey.get(legacyKey);
        if(legacyList == null) {
          continue;
        }
        for(final VersionedMod legacy : legacyList) {
          if(Files.exists(legacy.path) && deleteQuietly(legacy.path, legacy.fileName, replacement.fileName)) {
            removed++;
          }
        }
      }
    }

    return removed;
  }

  private static boolean deleteQuietly(final Path file, final String oldName, final String replacementName) {
    try {
      if(Files.deleteIfExists(file)) {
        LOGGER.info("Removed outdated mod %s (replaced by %s)", oldName, replacementName);
        return true;
      }
    } catch(final IOException e) {
      LOGGER.warn("Could not remove outdated mod %s", oldName, e);
    }
    return false;
  }
}
