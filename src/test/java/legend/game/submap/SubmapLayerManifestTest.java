package legend.game.submap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SubmapLayerManifestTest {
  @TempDir
  Path tempDir;

  @Test
  void parsesValidManifestWithBaseCutoutsAndAlternateStates() {
    final String json = """
      {
        "version": 1,
        "cut": 201,
        "base": "base.png",
        "baseWidth": 3840,
        "baseHeight": 2160,
        "skipRetailBackgroundUpload": true,
        "foregrounds": [
          {
            "slot": 0,
            "id": "archway_left",
            "texture": "fg/archway_left.png",
            "x": -160,
            "y": -120,
            "w": 64,
            "h": 112
          },
          {
            "slot": 2,
            "id": "lantern",
            "texture": "fg/lantern.dds",
            "x": 48,
            "y": 12,
            "w": 24,
            "h": 36
          }
        ],
        "alternateStates": [
          {
            "id": "door_open",
            "scriptFlag": "fletz_201_door_open",
            "slot": 1,
            "texture": "states/door_open.png",
            "mask": "states/door_open_mask.png",
            "x": 1200,
            "y": 800,
            "w": 320,
            "h": 640
          },
          {
            "id": "banner_torn",
            "scriptFlag": "fletz_201_banner_torn",
            "texture": "states/banner_torn.png",
            "x": 100,
            "y": 200,
            "w": 150,
            "h": 300
          }
        ]
      }
      """;

    final SubmapLayerManifest manifest = SubmapLayerManifest.parse(json, this.tempDir);
    assertEquals(1, manifest.version());
    assertEquals(201, manifest.cut());
    assertEquals("base.png", manifest.base());
    assertEquals(3840, manifest.baseWidth());
    assertEquals(2160, manifest.baseHeight());
    assertTrue(manifest.skipRetailBackgroundUpload());
    assertEquals(this.tempDir.toAbsolutePath().normalize().resolve("base.png"), manifest.resolveBaseTexturePath());

    assertEquals(2, manifest.foregrounds().size());
    final SubmapLayerManifest.ForegroundCutout fg0 = manifest.getForegroundForSlot(0);
    assertNotNull(fg0);
    assertEquals("archway_left", fg0.id());
    assertEquals(-160, fg0.x());
    assertEquals(-120, fg0.y());
    assertEquals(64, fg0.w());
    assertEquals(112, fg0.h());
    assertNull(manifest.getForegroundForSlot(1));

    assertEquals(2, manifest.alternateStates().size());
    assertEquals(1, manifest.getAlternateStatesForSlot(1).size());
    assertEquals(1, manifest.getAlternateStatesForFlag("fletz_201_door_open").size());
    final SubmapLayerManifest.AlternateState banner = manifest.getAlternateStatesForFlag("fletz_201_banner_torn").getFirst();
    assertNull(banner.slot());
    assertNull(banner.mask());
    assertEquals(
      this.tempDir.toAbsolutePath().normalize().resolve("states/door_open_mask.png"),
      manifest.resolveMaskPath(manifest.getAlternateStatesForSlot(1).getFirst())
    );
  }

  @Test
  void rejectsMalformedAndInvalidManifestEntries() {
    assertThrows(IllegalArgumentException.class, () -> SubmapLayerManifest.parse("{not valid json", this.tempDir));
    assertThrows(IllegalArgumentException.class, () -> SubmapLayerManifest.parse("", this.tempDir));

    // Unsupported schema version
    assertThrows(IllegalArgumentException.class, () -> SubmapLayerManifest.parse("""
      {"version": 2, "base": "base.png"}
      """, this.tempDir));

    // skipRetailBackgroundUpload without base
    assertThrows(IllegalArgumentException.class, () -> SubmapLayerManifest.parse("""
      {"skipRetailBackgroundUpload": true}
      """, this.tempDir));

    // Partial base dimensions
    assertThrows(IllegalArgumentException.class, () -> SubmapLayerManifest.parse("""
      {"base": "base.png", "baseWidth": 3840}
      """, this.tempDir));

    // Fractional coordinate
    assertThrows(IllegalArgumentException.class, () -> SubmapLayerManifest.parse("""
      {
        "base": "base.png",
        "foregrounds": [{"slot": 0, "id": "a", "texture": "a.png", "x": 12.5, "y": 0, "w": 16, "h": 16}]
      }
      """, this.tempDir));

    // Duplicate foreground slot
    assertThrows(IllegalArgumentException.class, () -> SubmapLayerManifest.parse("""
      {
        "base": "base.png",
        "foregrounds": [
          {"slot": 0, "id": "a", "texture": "a.png", "x": 0, "y": 0, "w": 16, "h": 16},
          {"slot": 0, "id": "b", "texture": "b.png", "x": 0, "y": 0, "w": 16, "h": 16}
        ]
      }
      """, this.tempDir));

    // Non-positive foreground size
    assertThrows(IllegalArgumentException.class, () -> SubmapLayerManifest.parse("""
      {
        "base": "base.png",
        "foregrounds": [{"slot": 0, "id": "a", "texture": "a.png", "x": 0, "y": 0, "w": 0, "h": 16}]
      }
      """, this.tempDir));

    // Alternate state missing both scriptFlag and slot
    assertThrows(IllegalArgumentException.class, () -> SubmapLayerManifest.parse("""
      {
        "base": "base.png",
        "alternateStates": [{"id": "s", "texture": "s.png", "x": 0, "y": 0, "w": 8, "h": 8}]
      }
      """, this.tempDir));

    // Alternate state exceeding baseWidth/baseHeight
    assertThrows(IllegalArgumentException.class, () -> SubmapLayerManifest.parse("""
      {
        "base": "base.png",
        "baseWidth": 64,
        "baseHeight": 64,
        "alternateStates": [{"id": "s", "slot": 0, "texture": "s.png", "x": 40, "y": 0, "w": 25, "h": 10}]
      }
      """, this.tempDir));

    // Negative alternate state origin
    assertThrows(IllegalArgumentException.class, () -> SubmapLayerManifest.parse("""
      {
        "base": "base.png",
        "alternateStates": [{"id": "s", "scriptFlag": "f", "texture": "s.png", "x": -1, "y": 0, "w": 8, "h": 8}]
      }
      """, this.tempDir));
  }

  @Test
  void rejectsPathTraversalAndAbsoluteManifestPaths() {
    final List<String> forbidden = List.of(
      "../secret.png",
      "fg/../../evil.png",
      "/etc/passwd",
      "\\\\server\\share\\file.png",
      "C:/windows/system32/x.png",
      "fg/texture.png:stream",
      "fg/bad\0name.png",
      ".",
      "   "
    );

    for(final String path : forbidden) {
      assertThrows(IllegalArgumentException.class, () -> SubmapLayerManifest.resolveSafeRelativePath(this.tempDir, path), "Expected rejection for: " + path);
    }

    assertThrows(IllegalArgumentException.class, () -> SubmapLayerManifest.parse("""
      {"base": "../outside.png"}
      """, this.tempDir));

    assertThrows(IllegalArgumentException.class, () -> SubmapLayerManifest.parse("""
      {
        "base": "base.png",
        "alternateStates": [{"id": "s", "scriptFlag": "flag", "texture": "states/ok.png", "mask": "../escape.png", "x": 0, "y": 0, "w": 4, "h": 4}]
      }
      """, this.tempDir));
  }

  @Test
  void diffValidatorAcceptsChangesInsideMaskBoundsAndCatchesSingleOutsidePixel() {
    final int width = 8;
    final int height = 6;
    final int[] base = new int[width * height];
    final int[] state = base.clone();

    // Mask bounds: x=2, y=1, w=3, h=2 -> valid x in [2..4], y in [1..2]
    state[1 * width + 2] = 0xFF112233;
    state[2 * width + 4] = 0xFF445566;

    final SubmapLayerManifest.DiffResult ok = SubmapLayerManifest.validateAlternateStateDiff(base, state, width, height, null, 2, 1, 3, 2);
    assertTrue(ok.valid());
    assertFalse(ok.hasViolation());
    assertEquals(2, ok.changedPixelsTotal());
    assertEquals(2, ok.changedPixelsInsideMask());
    assertEquals(0, ok.changedPixelsOutsideMask());
    assertEquals(-1, ok.firstViolationX());
    assertEquals(-1, ok.firstViolationY());

    // Single pixel changed immediately outside bounds (x=5, y=1)
    state[1 * width + 5] = 0xFFFFFFFF;
    final SubmapLayerManifest.DiffResult bad = SubmapLayerManifest.validateAlternateStateDiff(base, state, width, height, null, 2, 1, 3, 2);
    assertFalse(bad.valid());
    assertTrue(bad.hasViolation());
    assertEquals(3, bad.changedPixelsTotal());
    assertEquals(2, bad.changedPixelsInsideMask());
    assertEquals(1, bad.changedPixelsOutsideMask());
    assertEquals(5, bad.firstViolationX());
    assertEquals(1, bad.firstViolationY());
  }

  @Test
  void diffValidatorHonorsCroppedAndFullCanvasAlphaMasks() {
    final int width = 6;
    final int height = 6;
    final int[] base = new int[width * height];
    final int[] state = base.clone();

    // Cropped 3x3 mask at (1, 1): only center pixel (2, 2) is allowed
    final int[] croppedMask = {
      0, 0, 0,
      0, 255, 0,
      0, 0, 0
    };
    state[2 * width + 2] = 0xFFAA0000;
    assertTrue(SubmapLayerManifest.validateAlternateStateDiff(base, state, width, height, croppedMask, 1, 1, 3, 3).valid());

    // Flip 1 pixel inside bounding box where cropped mask alpha is 0 -> must fail!
    state[1 * width + 1] = 0xFF00AA00;
    final SubmapLayerManifest.DiffResult croppedFail = SubmapLayerManifest.validateAlternateStateDiff(base, state, width, height, croppedMask, 1, 1, 3, 3);
    assertFalse(croppedFail.valid());
    assertEquals(1, croppedFail.changedPixelsOutsideMask());
    assertEquals(1, croppedFail.firstViolationX());
    assertEquals(1, croppedFail.firstViolationY());

    // Full-canvas mask with the exact same single allowed pixel at (2, 2)
    final int[] fullMask = new int[width * height];
    fullMask[2 * width + 2] = 255;
    final SubmapLayerManifest.DiffResult fullFail = SubmapLayerManifest.validateAlternateStateDiff(base, state, width, height, fullMask, 1, 1, 3, 3);
    assertFalse(fullFail.valid());
    assertEquals(1, fullFail.changedPixelsOutsideMask());
    assertEquals(1, fullFail.firstViolationX());
    assertEquals(1, fullFail.firstViolationY());

    // Reset disallowed pixel -> full mask passes cleanly
    state[1 * width + 1] = 0;
    assertTrue(SubmapLayerManifest.validateAlternateStateDiff(base, state, width, height, fullMask, 1, 1, 3, 3).valid());

    // Reject invalid bounds and mismatched mask length
    assertThrows(IllegalArgumentException.class, () -> SubmapLayerManifest.validateAlternateStateDiff(base, state, width, height, null, 4, 0, 3, 2));
    assertThrows(IllegalArgumentException.class, () -> SubmapLayerManifest.validateAlternateStateDiff(base, state, width, height, new int[5], 1, 1, 3, 3));
  }

  @Test
  void hotReloadKeepsPreviousManifestOnMalformedJsonAndRecoversWhenFixed() throws Exception {
    final Path cutDir = this.tempDir.resolve("cut_201");
    Files.createDirectories(cutDir);
    final Path manifestFile = cutDir.resolve("manifest.json");

    Files.writeString(manifestFile, """
      {"cut": 201, "base": "base_v1.png", "skipRetailBackgroundUpload": true}
      """, StandardCharsets.UTF_8);

    final SubmapLayerManifest initial = SubmapLayerManifest.load(manifestFile);
    assertEquals("base_v1.png", initial.base());

    // Corrupt file during live edit -> must not throw and must keep initial manifest
    Files.writeString(manifestFile, "{broken json", StandardCharsets.UTF_8);
    final SubmapLayerManifest.ReloadResult failed = SubmapLayerManifest.tryReload(manifestFile, initial);
    assertFalse(failed.reloaded());
    assertNotNull(failed.error());
    assertSame(initial, failed.manifest());
    assertSame(initial, SubmapLayerManifest.reloadOrKeep(manifestFile, initial));

    // Fix file -> reload succeeds with updated base texture
    Files.writeString(manifestFile, """
      {"cut": 201, "base": "base_v2.png", "skipRetailBackgroundUpload": true}
      """, StandardCharsets.UTF_8);
    final SubmapLayerManifest.ReloadResult recovered = SubmapLayerManifest.tryReload(manifestFile, initial);
    assertTrue(recovered.reloaded());
    assertNull(recovered.error());
    assertNotNull(recovered.manifest());
    assertEquals("base_v2.png", recovered.manifest().base());
  }

  @Test
  void findManifestPathPrefersSubmapsCutThenDirectCutThenDrgnPath() throws Exception {
    final Path root = this.tempDir.resolve("mod_a");
    final Path drgnManifest = root.resolve("SECT/DRGN21.BIN/10/manifest.json");
    final Path directManifest = root.resolve("cut_201/manifest.json");
    final Path submapsManifest = root.resolve("submaps/cut_201/manifest.json");

    Files.createDirectories(drgnManifest.getParent());
    Files.writeString(drgnManifest, "{}", StandardCharsets.UTF_8);
    assertEquals(drgnManifest.toAbsolutePath().normalize(), SubmapLayerManifest.findManifestPath(List.of(root), 1, 10, 201));

    Files.createDirectories(directManifest.getParent());
    Files.writeString(directManifest, "{}", StandardCharsets.UTF_8);
    assertEquals(directManifest.toAbsolutePath().normalize(), SubmapLayerManifest.findManifestPath(List.of(root), 1, 10, 201));

    Files.createDirectories(submapsManifest.getParent());
    Files.writeString(submapsManifest, "{}", StandardCharsets.UTF_8);
    assertEquals(submapsManifest.toAbsolutePath().normalize(), SubmapLayerManifest.findManifestPath(List.of(root), 1, 10, 201));
  }
}
