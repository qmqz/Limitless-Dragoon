package legend.game.android;

import android.util.Log;
import legend.game.unpacker.LanguageDisc;
import legend.game.unpacker.LanguageDiscUnpacker;
import legend.game.unpacker.Unpacker;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The optional discs of translated releases, which are added next to the US
 * discs. The game always works without them, so nothing here may stop it.
 */
final class LanguageDiscs {
  private LanguageDiscs() { }

  private static final String TAG = "SC-Lang";

  /** What one unpacked language takes, about 510 MB, and some room */
  static final long UNPACKED_SIZE = 600L * 1024 * 1024;

  enum State {
    /** None of the discs are there */
    NONE,
    /** Some of the discs are there */
    INCOMPLETE,
    /** All of the discs are there, but the text can only be read together with the US discs */
    NEEDS_US,
    /** Gets unpacked when the game starts */
    READY,
    /** Unpacked, the discs aren't needed anymore */
    INSTALLED,
  }

  /** The files that can be disc images: those in the disc folders and one folder below, like the language unpacker looks for them. */
  static List<File> files() {
    final List<File> files = new ArrayList<>();

    for(final Path dir : AndroidEnv.isoDirs()) {
      addFiles(dir.toFile(), files, true);
    }

    return files;
  }

  private static void addFiles(final File dir, final List<File> files, final boolean folders) {
    final File[] children = dir.listFiles();
    if(children == null) {
      return;
    }

    for(final File child : children) {
      if(child.isFile()) {
        // Still being copied
        if(!child.getName().endsWith(".part")) {
          files.add(child);
        }
      } else if(folders) {
        addFiles(child, files, false);
      }
    }
  }

  /** @param found Volume IDs of all discs that were found */
  static State state(final LanguageDisc language, final Set<String> found, final boolean installed) {
    if(installed) {
      return State.INSTALLED;
    }

    final int missing = missing(language, found).size();
    if(missing == language.diskIds().size()) {
      return State.NONE;
    }
    if(missing != 0) {
      return State.INCOMPLETE;
    }
    return found.containsAll(DiscImage.US_IDS) ? State.READY : State.NEEDS_US;
  }

  /** Numbers of the discs that weren't found */
  static List<Integer> missing(final LanguageDisc language, final Set<String> found) {
    final List<Integer> missing = new ArrayList<>();
    for(int i = 0; i < language.diskIds().size(); i++) {
      if(!found.contains(language.diskIds().get(i))) {
        missing.add(i + 1);
      }
    }
    return missing;
  }

  static Set<String> findVolumeIds() {
    final Set<String> found = new HashSet<>();
    for(final File file : files()) {
      final String id = DiscImage.detect(file.toPath()).volumeId();
      if(id != null) {
        found.add(id);
      }
    }
    return found;
  }

  /**
   * Pass the current folder explicitly because setup can still change the game data location.
   */
  static boolean installed(final LanguageDisc language) {
    return LanguageDiscUnpacker.isUnpacked(language, root(language));
  }

  private static Path root(final LanguageDisc language) {
    return AndroidEnv.gameFilesDir().resolve("lang").resolve(language.code());
  }

  /** Space for the languages that get unpacked when the game starts */
  static long neededSpace(final Set<String> found) {
    long needed = 0;
    for(final LanguageDisc language : LanguageDisc.ALL) {
      if(state(language, found, installed(language)) == State.READY) {
        needed += UNPACKED_SIZE;
      }
    }
    return needed;
  }

  static String name(final LanguageDisc language) {
    return new Locale(language.code()).getDisplayLanguage(Locale.ENGLISH);
  }

  /** Game thread, once the game itself is unpacked. Tells the player what happened, the game starts either way. */
  static void unpack() {
    final List<LanguageDisc> open = new ArrayList<>();
    for(final LanguageDisc language : LanguageDisc.ALL) {
      clearIfDamaged(language);
      if(!LanguageDiscUnpacker.isUnpacked(language)) {
        open.add(language);
      }
    }
    if(open.isEmpty()) {
      return;
    }

    final Set<String> found = findVolumeIds();
    final List<LanguageDisc> ready = new ArrayList<>();
    for(final LanguageDisc language : open) {
      final State state = state(language, found, false);
      Log.i(TAG, name(language) + " discs: " + state);
      if(state == State.READY) {
        ready.add(language);
      } else if(state == State.NEEDS_US) {
        AndroidEnv.toast("To add " + name(language) + ", the four US discs are needed too. Please add them again.");
      }
    }
    if(ready.isEmpty()) {
      return;
    }

    final long missing = ready.size() * UNPACKED_SIZE - AndroidEnv.freeBytes(Unpacker.ROOT);
    if(missing > 0) {
      AndroidEnv.toast("Not enough space to add " + name(ready.get(0)) + ". Please free up " + HdArtService.gb(missing + (1L << 30) / 10) + " GB and start the game again.");
      return;
    }

    // Looks through all disc folders, see the staged transform
    LanguageDiscUnpacker.unpack(Unpacker.ROOT.resolveSibling("isos"));

    for(final LanguageDisc language : ready) {
      AndroidEnv.toast(LanguageDiscUnpacker.isUnpacked(language)
        ? name(language) + " is ready. Choose it under Language in the options."
        : "Couldn't read the " + name(language) + " discs. The game starts without them.");
    }
  }

  /** The files can get lost after they were unpacked, for example on an SD card. Without the text nothing else is used either. */
  private static void clearIfDamaged(final LanguageDisc language) {
    final Path root = root(language);
    final Path version = root.resolve(LanguageDiscUnpacker.VERSION_FILE);
    if(!Files.isRegularFile(version)) {
      return;
    }

    final File damaged = damagedFile(language, root);
    if(damaged != null) {
      Log.w(TAG, damaged + " is missing or invalid, unpacking " + name(language) + " again");
      try {
        Files.deleteIfExists(version);
      } catch(final IOException | RuntimeException e) {
        Log.w(TAG, "Failed to clear the version of " + name(language), e);
      }
    }
  }

  private static File damagedFile(final LanguageDisc language, final Path root) {
    final List<String> required = new ArrayList<>(List.of(LanguageDiscUnpacker.TEXT_FILE, LanguageDiscUnpacker.NAMES_FILE));
    if(language == LanguageDisc.JAPANESE) {
      required.add("font.bin");
    }
    for(final String name : required) {
      final File file = root.resolve(name).toFile();
      if(!file.isFile() || file.length() == 0 || name.equals("font.bin") && file.length() != language.characters().length() * 144L) {
        return file;
      }
    }
    return null;
  }
}
