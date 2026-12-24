package legend.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModHousekeepingTest {

  @Test
  void cleansDuplicateAndSuperseded4kPackMods(@TempDir final Path modsDir) throws Exception {
    // Bundled Limitless Dragoon mods
    for(final String name : new String[] {
      "ArenaHD-v14.jar", "HDMenus-v10.jar", "HDParty-v02.jar",
      "Transitions-v02.jar", "WaterFX-v05.jar", "WorldFX-v06.jar",
      "CustomUserMod.jar"
    }) {
      Files.writeString(modsDir.resolve(name), "new");
    }

    // Older mods dropped by extracting the 4K texture pack
    for(final String name : new String[] {
      "ArenaHD-v11.jar", "HDMenus-v09.jar", "OriginalDart-v05.jar",
      "PartyField-v01.jar", "Transitions-v01.jar", "WaterFX-v03.jar", "WorldFX-v01.jar"
    }) {
      Files.writeString(modsDir.resolve(name), "old");
    }

    final int removed = ModHousekeeping.cleanOutdatedMods(modsDir);
    assertEquals(7, removed);

    // Newer bundled mods + custom user mod remain
    assertTrue(Files.exists(modsDir.resolve("ArenaHD-v14.jar")));
    assertTrue(Files.exists(modsDir.resolve("HDMenus-v10.jar")));
    assertTrue(Files.exists(modsDir.resolve("HDParty-v02.jar")));
    assertTrue(Files.exists(modsDir.resolve("Transitions-v02.jar")));
    assertTrue(Files.exists(modsDir.resolve("WaterFX-v05.jar")));
    assertTrue(Files.exists(modsDir.resolve("WorldFX-v06.jar")));
    assertTrue(Files.exists(modsDir.resolve("CustomUserMod.jar")));

    // Older duplicate/superseded JARs are gone
    assertFalse(Files.exists(modsDir.resolve("ArenaHD-v11.jar")));
    assertFalse(Files.exists(modsDir.resolve("HDMenus-v09.jar")));
    assertFalse(Files.exists(modsDir.resolve("OriginalDart-v05.jar")));
    assertFalse(Files.exists(modsDir.resolve("PartyField-v01.jar")));
    assertFalse(Files.exists(modsDir.resolve("Transitions-v01.jar")));
    assertFalse(Files.exists(modsDir.resolve("WaterFX-v03.jar")));
    assertFalse(Files.exists(modsDir.resolve("WorldFX-v01.jar")));
  }

  @Test
  void keepsLegacyModsWhenReplacementAbsent(@TempDir final Path modsDir) throws Exception {
    Files.writeString(modsDir.resolve("OriginalDart-v05.jar"), "old");
    Files.writeString(modsDir.resolve("PartyField-v01.jar"), "old");

    assertEquals(0, ModHousekeeping.cleanOutdatedMods(modsDir));
    assertTrue(Files.exists(modsDir.resolve("OriginalDart-v05.jar")));
    assertTrue(Files.exists(modsDir.resolve("PartyField-v01.jar")));
  }

  @Test
  void updaterSyncsBundledModsAndPreservesUserMods(@TempDir final Path tempDir) throws Exception {
    final Path stagedMods = tempDir.resolve("staged/mods");
    final Path userMods = tempDir.resolve("game/mods");
    Files.createDirectories(stagedMods);
    Files.createDirectories(userMods);

    // Release ships the updated bundled mods
    for(final String name : new String[] {
      "ArenaHD-v14.jar", "HDMenus-v10.jar", "HDParty-v02.jar",
      "Transitions-v02.jar", "WaterFX-v05.jar", "WorldFX-v06.jar"
    }) {
      Files.writeString(stagedMods.resolve(name), "new-content");
    }

    // User has 1.0.8 bundled mods + a custom third-party mod
    for(final String name : new String[] {
      "ArenaHD-v13.jar", "HDMenus-v09.jar", "HDParty-v01.jar",
      "Transitions-v01.jar", "WaterFX-v04.jar", "WorldFX-v01.jar",
      "OriginalDart-v05.jar", "PartyField-v01.jar",
      "MyCustomMod-v01.jar", "AnotherMod.jar"
    }) {
      Files.writeString(userMods.resolve(name), "old-content");
    }

    final List<String> added = new ArrayList<>();
    final List<String> modified = new ArrayList<>();
    final List<String> cleaned = new ArrayList<>();

    UpdaterApplication.syncBundledMods(stagedMods, userMods, added, modified, cleaned);

    assertEquals(6, added.size());
    assertEquals(0, modified.size());
    assertEquals(8, cleaned.size());

    // All new bundled mods installed
    for(final String name : new String[] {
      "ArenaHD-v14.jar", "HDMenus-v10.jar", "HDParty-v02.jar",
      "Transitions-v02.jar", "WaterFX-v05.jar", "WorldFX-v06.jar"
    }) {
      assertEquals("new-content", Files.readString(userMods.resolve(name)));
    }

    // All user mods preserved untouched
    assertEquals("old-content", Files.readString(userMods.resolve("MyCustomMod-v01.jar")));
    assertEquals("old-content", Files.readString(userMods.resolve("AnotherMod.jar")));

    // All old bundled / superseded JARs removed
    assertFalse(Files.exists(userMods.resolve("ArenaHD-v13.jar")));
    assertFalse(Files.exists(userMods.resolve("HDMenus-v09.jar")));
    assertFalse(Files.exists(userMods.resolve("HDParty-v01.jar")));
    assertFalse(Files.exists(userMods.resolve("OriginalDart-v05.jar")));
    assertFalse(Files.exists(userMods.resolve("PartyField-v01.jar")));
  }
}
