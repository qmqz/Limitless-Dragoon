package legend.game.submap;

import legend.game.unpacker.Loader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Data-driven manifest describing high-resolution submap layer overrides aligned with the
 * registered-base and mask-bounded alternate-state rules:
 * <ul>
 *   <li>One registered full-resolution base texture per camera cut.</li>
 *   <li>Tight-cropped foreground cutouts placed in logical submap coordinates ({@code x, y, w, h})
 *       so small cutouts never allocate full 4K canvases.</li>
 *   <li>Named alternate states / reveal inserts keyed by script flag or foreground slot ID with
 *       explicit mask bounds and optional pixel alpha mask.</li>
 *   <li>Optional {@code skipRetailBackgroundUpload} flag to skip PS1 TIM VRAM uploads.</li>
 * </ul>
 *
 * <p>This class intentionally avoids LWJGL/OpenGL dependencies so manifest parsing, path
 * validation, hot-reload handling, and alternate-state pixel diffing stay fully headless-testable.
 */
public final class SubmapLayerManifest {
  private static final Logger LOGGER = LogManager.getFormatterLogger(SubmapLayerManifest.class);

  public static final int SCHEMA_VERSION = 1;
  public static final String MANIFEST_FILENAME = "manifest.json";
  public static final Path DEFAULT_MODS_ROOT = Path.of("mods");

  /** Tight-cropped foreground cutout override in logical submap coordinates. */
  public record ForegroundCutout(int slot, String id, String texture, int x, int y, int w, int h) { }

  /** Mask-bounded alternate-state / reveal insert keyed by script flag and/or foreground slot. */
  public record AlternateState(
    String id,
    @Nullable String scriptFlag,
    @Nullable Integer slot,
    String texture,
    @Nullable String mask,
    int x,
    int y,
    int w,
    int h
  ) { }

  /** Result of comparing an alternate-state image against its registered base image. */
  public record DiffResult(
    boolean valid,
    int changedPixelsTotal,
    int changedPixelsInsideMask,
    int changedPixelsOutsideMask,
    int firstViolationX,
    int firstViolationY
  ) {
    public boolean hasViolation() {
      return this.changedPixelsOutsideMask > 0;
    }
  }

  /** Outcome of a dev hot-reload attempt that preserves the previous manifest on failure. */
  public record ReloadResult(@Nullable SubmapLayerManifest manifest, boolean reloaded, @Nullable String error) { }

  private final int version;
  @Nullable
  private final Integer cut;
  @Nullable
  private final String base;
  @Nullable
  private final Integer baseWidth;
  @Nullable
  private final Integer baseHeight;
  private final boolean skipRetailBackgroundUpload;
  private final List<ForegroundCutout> foregrounds;
  private final List<AlternateState> alternateStates;
  private final Map<Integer, ForegroundCutout> foregroundsBySlot;
  private final Map<Integer, List<AlternateState>> statesBySlot;
  private final Map<String, List<AlternateState>> statesByFlag;
  private final Path rootDir;
  @Nullable
  private final Path manifestPath;

  private SubmapLayerManifest(
    final int version,
    @Nullable final Integer cut,
    @Nullable final String base,
    @Nullable final Integer baseWidth,
    @Nullable final Integer baseHeight,
    final boolean skipRetailBackgroundUpload,
    final List<ForegroundCutout> foregrounds,
    final List<AlternateState> alternateStates,
    final Path rootDir,
    @Nullable final Path manifestPath
  ) {
    this.version = version;
    this.cut = cut;
    this.base = base;
    this.baseWidth = baseWidth;
    this.baseHeight = baseHeight;
    this.skipRetailBackgroundUpload = skipRetailBackgroundUpload;
    this.foregrounds = Collections.unmodifiableList(foregrounds);
    this.alternateStates = Collections.unmodifiableList(alternateStates);
    this.rootDir = rootDir.toAbsolutePath().normalize();
    this.manifestPath = manifestPath != null ? manifestPath.toAbsolutePath().normalize() : null;

    final Map<Integer, ForegroundCutout> bySlot = new HashMap<>(foregrounds.size());
    for(final ForegroundCutout cutout : foregrounds) {
      bySlot.put(cutout.slot(), cutout);
    }
    this.foregroundsBySlot = Collections.unmodifiableMap(bySlot);

    final Map<Integer, List<AlternateState>> byStateSlot = new HashMap<>();
    final Map<String, List<AlternateState>> byStateFlag = new HashMap<>();
    for(final AlternateState state : alternateStates) {
      if(state.slot() != null) {
        byStateSlot.computeIfAbsent(state.slot(), ignored -> new ArrayList<>()).add(state);
      }
      if(state.scriptFlag() != null) {
        byStateFlag.computeIfAbsent(state.scriptFlag(), ignored -> new ArrayList<>()).add(state);
      }
    }

    final Map<Integer, List<AlternateState>> unmodByStateSlot = new HashMap<>(byStateSlot.size());
    for(final var entry : byStateSlot.entrySet()) {
      unmodByStateSlot.put(entry.getKey(), Collections.unmodifiableList(entry.getValue()));
    }
    this.statesBySlot = Collections.unmodifiableMap(unmodByStateSlot);

    final Map<String, List<AlternateState>> unmodByStateFlag = new HashMap<>(byStateFlag.size());
    for(final var entry : byStateFlag.entrySet()) {
      unmodByStateFlag.put(entry.getKey(), Collections.unmodifiableList(entry.getValue()));
    }
    this.statesByFlag = Collections.unmodifiableMap(unmodByStateFlag);
  }

  public int version() {
    return this.version;
  }

  @Nullable
  public Integer cut() {
    return this.cut;
  }

  @Nullable
  public String base() {
    return this.base;
  }

  @Nullable
  public Integer baseWidth() {
    return this.baseWidth;
  }

  @Nullable
  public Integer baseHeight() {
    return this.baseHeight;
  }

  public boolean skipRetailBackgroundUpload() {
    return this.skipRetailBackgroundUpload;
  }

  public List<ForegroundCutout> foregrounds() {
    return this.foregrounds;
  }

  public List<AlternateState> alternateStates() {
    return this.alternateStates;
  }

  public Path rootDir() {
    return this.rootDir;
  }

  @Nullable
  public Path manifestPath() {
    return this.manifestPath;
  }

  @Nullable
  public ForegroundCutout getForegroundForSlot(final int slot) {
    return this.foregroundsBySlot.get(slot);
  }

  public List<AlternateState> getAlternateStatesForSlot(final int slot) {
    return this.statesBySlot.getOrDefault(slot, List.of());
  }

  public List<AlternateState> getAlternateStatesForFlag(final String scriptFlag) {
    return this.statesByFlag.getOrDefault(scriptFlag, List.of());
  }

  @Nullable
  public Path resolveBaseTexturePath() {
    return this.base != null ? resolveSafeRelativePath(this.rootDir, this.base) : null;
  }

  public Path resolveTexturePath(final String relativePath) {
    return resolveSafeRelativePath(this.rootDir, relativePath);
  }

  @Nullable
  public Path resolveMaskPath(final AlternateState state) {
    Objects.requireNonNull(state, "state");
    return state.mask() != null ? resolveSafeRelativePath(this.rootDir, state.mask()) : null;
  }

  /**
   * Resolves a manifest relative path strictly inside {@code rootDir}, rejecting absolute paths,
   * drive prefixes, alternate data streams, null bytes, and parent-directory traversal.
   */
  public static Path resolveSafeRelativePath(final Path rootDir, final String relativePath) {
    Objects.requireNonNull(rootDir, "rootDir");
    if(relativePath == null || relativePath.isBlank()) {
      throw new IllegalArgumentException("Manifest path must not be null or blank");
    }
    if(relativePath.indexOf('\0') >= 0) {
      throw new IllegalArgumentException("Manifest path contains null byte: " + relativePath);
    }

    final String normalizedSlashes = relativePath.replace('\\', '/');
    if(normalizedSlashes.startsWith("/")) {
      throw new IllegalArgumentException("Manifest path must be relative: " + relativePath);
    }

    final String[] segments = normalizedSlashes.split("/");
    for(final String segment : segments) {
      if("..".equals(segment)) {
        throw new IllegalArgumentException("Manifest path traversal is not allowed: " + relativePath);
      }
      if(segment.indexOf(':') >= 0) {
        throw new IllegalArgumentException("Manifest path must not contain drive or stream separator: " + relativePath);
      }
    }

    final Path normalizedRoot = rootDir.toAbsolutePath().normalize();
    final Path resolved = normalizedRoot.resolve(normalizedSlashes).normalize();
    if(resolved.equals(normalizedRoot) || !resolved.startsWith(normalizedRoot)) {
      throw new IllegalArgumentException("Manifest path escapes root directory: " + relativePath);
    }
    return resolved;
  }

  public static SubmapLayerManifest parse(final String json, final Path rootDir) {
    return parse(json, rootDir, null);
  }

  public static SubmapLayerManifest parse(final String json, final Path rootDir, @Nullable final Path manifestPath) {
    Objects.requireNonNull(rootDir, "rootDir");
    if(json == null || json.isBlank()) {
      throw new IllegalArgumentException("Manifest JSON must not be null or blank");
    }

    final JSONObject root;
    try {
      root = new JSONObject(json);
    } catch(final JSONException e) {
      throw new IllegalArgumentException("Malformed submap layer manifest JSON: " + e.getMessage(), e);
    }

    final int version = root.has("version") ? requireInt(root, "version") : SCHEMA_VERSION;
    if(version != SCHEMA_VERSION) {
      throw new IllegalArgumentException("Unsupported submap layer manifest version: " + version + " (expected " + SCHEMA_VERSION + ')');
    }

    final Integer cut = root.has("cut") && !root.isNull("cut") ? requireInt(root, "cut") : null;
    if(cut != null && cut < 0) {
      throw new IllegalArgumentException("Manifest 'cut' must be non-negative: " + cut);
    }

    final String base;
    if(root.has("base") && !root.isNull("base")) {
      base = requireNonBlankString(root, "base");
      resolveSafeRelativePath(rootDir, base);
    } else {
      base = null;
    }

    final boolean hasBaseWidth = root.has("baseWidth") && !root.isNull("baseWidth");
    final boolean hasBaseHeight = root.has("baseHeight") && !root.isNull("baseHeight");
    if(hasBaseWidth != hasBaseHeight) {
      throw new IllegalArgumentException("Manifest must specify both 'baseWidth' and 'baseHeight' together");
    }

    final Integer baseWidth = hasBaseWidth ? requirePositiveInt(root, "baseWidth") : null;
    final Integer baseHeight = hasBaseHeight ? requirePositiveInt(root, "baseHeight") : null;

    final boolean skipRetailBackgroundUpload = root.has("skipRetailBackgroundUpload") && requireBoolean(root, "skipRetailBackgroundUpload");
    if(skipRetailBackgroundUpload && base == null) {
      throw new IllegalArgumentException("Manifest sets 'skipRetailBackgroundUpload' to true without a 'base' texture");
    }

    final List<ForegroundCutout> foregrounds = parseForegrounds(root, rootDir);
    final List<AlternateState> alternateStates = parseAlternateStates(root, rootDir, baseWidth, baseHeight);

    return new SubmapLayerManifest(
      version,
      cut,
      base,
      baseWidth,
      baseHeight,
      skipRetailBackgroundUpload,
      foregrounds,
      alternateStates,
      rootDir,
      manifestPath
    );
  }

  private static List<ForegroundCutout> parseForegrounds(final JSONObject root, final Path rootDir) {
    if(!root.has("foregrounds") || root.isNull("foregrounds")) {
      return List.of();
    }

    final Object raw = root.get("foregrounds");
    if(!(raw instanceof final JSONArray array)) {
      throw new IllegalArgumentException("Manifest field 'foregrounds' must be an array");
    }

    final List<ForegroundCutout> result = new ArrayList<>(array.length());
    final Set<Integer> seenSlots = new HashSet<>(array.length());
    final Set<String> seenIds = new HashSet<>(array.length());

    for(int i = 0; i < array.length(); i++) {
      final Object element = array.get(i);
      if(!(element instanceof final JSONObject obj)) {
        throw new IllegalArgumentException("foregrounds[" + i + "] must be an object");
      }

      final String prefix = "foregrounds[" + i + "].";
      final int slot = requireInt(obj, "slot", prefix);
      if(slot < 0) {
        throw new IllegalArgumentException(prefix + "slot must be non-negative: " + slot);
      }
      if(!seenSlots.add(slot)) {
        throw new IllegalArgumentException("Duplicate foreground slot in manifest: " + slot);
      }

      final String id = requireNonBlankString(obj, "id", prefix);
      if(!seenIds.add(id)) {
        throw new IllegalArgumentException("Duplicate foreground id in manifest: " + id);
      }

      final String texture = requireNonBlankString(obj, "texture", prefix);
      resolveSafeRelativePath(rootDir, texture);

      final int x = requireInt(obj, "x", prefix);
      final int y = requireInt(obj, "y", prefix);
      final int w = requirePositiveInt(obj, "w", prefix);
      final int h = requirePositiveInt(obj, "h", prefix);

      result.add(new ForegroundCutout(slot, id, texture, x, y, w, h));
    }

    return result;
  }

  private static List<AlternateState> parseAlternateStates(
    final JSONObject root,
    final Path rootDir,
    @Nullable final Integer baseWidth,
    @Nullable final Integer baseHeight
  ) {
    if(!root.has("alternateStates") || root.isNull("alternateStates")) {
      return List.of();
    }

    final Object raw = root.get("alternateStates");
    if(!(raw instanceof final JSONArray array)) {
      throw new IllegalArgumentException("Manifest field 'alternateStates' must be an array");
    }

    final List<AlternateState> result = new ArrayList<>(array.length());
    final Set<String> seenIds = new HashSet<>(array.length());

    for(int i = 0; i < array.length(); i++) {
      final Object element = array.get(i);
      if(!(element instanceof final JSONObject obj)) {
        throw new IllegalArgumentException("alternateStates[" + i + "] must be an object");
      }

      final String prefix = "alternateStates[" + i + "].";
      final String id = requireNonBlankString(obj, "id", prefix);
      if(!seenIds.add(id)) {
        throw new IllegalArgumentException("Duplicate alternate state id in manifest: " + id);
      }

      final String scriptFlag = obj.has("scriptFlag") && !obj.isNull("scriptFlag")
        ? requireNonBlankString(obj, "scriptFlag", prefix)
        : null;

      final Integer slot = obj.has("slot") && !obj.isNull("slot")
        ? requireInt(obj, "slot", prefix)
        : null;
      if(slot != null && slot < 0) {
        throw new IllegalArgumentException(prefix + "slot must be non-negative: " + slot);
      }

      if(scriptFlag == null && slot == null) {
        throw new IllegalArgumentException("alternateStates[" + i + "] must specify 'scriptFlag' and/or 'slot'");
      }

      final String texture = requireNonBlankString(obj, "texture", prefix);
      resolveSafeRelativePath(rootDir, texture);

      final String mask;
      if(obj.has("mask") && !obj.isNull("mask")) {
        mask = requireNonBlankString(obj, "mask", prefix);
        resolveSafeRelativePath(rootDir, mask);
      } else {
        mask = null;
      }

      final int x = requireInt(obj, "x", prefix);
      final int y = requireInt(obj, "y", prefix);
      final int w = requirePositiveInt(obj, "w", prefix);
      final int h = requirePositiveInt(obj, "h", prefix);

      if(x < 0 || y < 0) {
        throw new IllegalArgumentException("alternateStates[" + i + "] mask origin must be non-negative: (" + x + ", " + y + ')');
      }
      if((long)x + w > Integer.MAX_VALUE || (long)y + h > Integer.MAX_VALUE) {
        throw new IllegalArgumentException("alternateStates[" + i + "] mask bounds overflow int range");
      }
      if(baseWidth != null && baseHeight != null && ((long)x + w > baseWidth || (long)y + h > baseHeight)) {
        throw new IllegalArgumentException(
          "alternateStates[" + i + "] mask bounds [" + x + ", " + y + ", " + w + ", " + h
            + "] exceed base dimensions " + baseWidth + "x" + baseHeight
        );
      }

      result.add(new AlternateState(id, scriptFlag, slot, texture, mask, x, y, w, h));
    }

    return result;
  }

  public static SubmapLayerManifest load(final Path manifestPath) throws IOException {
    Objects.requireNonNull(manifestPath, "manifestPath");
    final Path normalized = manifestPath.toAbsolutePath().normalize();
    if(!Files.isRegularFile(normalized)) {
      throw new IOException("Submap layer manifest does not exist or is not a file: " + normalized);
    }

    final Path parent = normalized.getParent();
    if(parent == null) {
      throw new IllegalArgumentException("Submap layer manifest has no parent directory: " + normalized);
    }

    final String json = Files.readString(normalized, StandardCharsets.UTF_8);
    return parse(json, parent, normalized);
  }

  /**
   * Attempts to reload {@code manifestPath}, returning the previous manifest and diagnostic error
   * message instead of throwing if the file is missing, unreadable, or malformed during live editing.
   */
  public static ReloadResult tryReload(final Path manifestPath, @Nullable final SubmapLayerManifest previous) {
    try {
      final SubmapLayerManifest reloaded = load(manifestPath);
      return new ReloadResult(reloaded, true, null);
    } catch(final IOException | IllegalArgumentException | JSONException e) {
      final String message = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
      LOGGER.warn("Failed to reload submap layer manifest %s (keeping previous): %s", manifestPath, message);
      return new ReloadResult(previous, false, message);
    }
  }

  @Nullable
  public static SubmapLayerManifest reloadOrKeep(final Path manifestPath, @Nullable final SubmapLayerManifest previous) {
    return tryReload(manifestPath, previous).manifest();
  }

  /**
   * Discovers and loads a manifest for the given submap cut across registered {@link Loader}
   * override roots and child mod folders under {@link #DEFAULT_MODS_ROOT}.
   * Returns {@code null} when no manifest exists or if a discovered manifest fails validation.
   */
  @Nullable
  public static SubmapLayerManifest findForCut(final int drgnIndex, final int fileIndex, final int cut) {
    final List<Path> searchRoots = new ArrayList<>();
    searchRoots.addAll(Loader.getOverrideRoots());
    if(Files.isDirectory(DEFAULT_MODS_ROOT)) {
      try(final Stream<Path> children = Files.list(DEFAULT_MODS_ROOT)) {
        children
          .filter(Files::isDirectory)
          .sorted(Comparator.comparing(path -> path.getFileName().toString()))
          .forEach(searchRoots::add);
      } catch(final IOException e) {
        LOGGER.warn("Failed to enumerate mods directory %s", DEFAULT_MODS_ROOT, e);
      }
    }

    final Path found = findManifestPath(searchRoots, drgnIndex, fileIndex, cut);
    if(found == null) {
      return null;
    }

    return reloadOrKeep(found, null);
  }

  @Nullable
  public static Path findManifestPath(final Collection<Path> searchRoots, final int drgnIndex, final int fileIndex, final int cut) {
    if(cut < 0) {
      return null;
    }

    final String cutDir = "cut_" + cut;
    final String drgnDir = "DRGN2" + drgnIndex + ".BIN";
    final String fileDir = Integer.toString(fileIndex);

    for(final Path root : searchRoots) {
      if(root == null || !Files.isDirectory(root)) {
        continue;
      }

      final Path submapsCut = root.resolve("submaps").resolve(cutDir).resolve(MANIFEST_FILENAME);
      if(Files.isRegularFile(submapsCut)) {
        return submapsCut.toAbsolutePath().normalize();
      }

      final Path directCut = root.resolve(cutDir).resolve(MANIFEST_FILENAME);
      if(Files.isRegularFile(directCut)) {
        return directCut.toAbsolutePath().normalize();
      }

      final Path drgnCut = root.resolve("SECT").resolve(drgnDir).resolve(fileDir).resolve(MANIFEST_FILENAME);
      if(Files.isRegularFile(drgnCut)) {
        return drgnCut.toAbsolutePath().normalize();
      }
    }

    return null;
  }

  /**
   * Validates that every pixel difference between {@code baseArgb} and {@code stateArgb} lies
   * strictly inside the bounds {@code [x, x + w) x [y, y + h)} and, when {@code maskAlpha} is
   * provided, strictly on pixels where {@code maskAlpha != 0}.
   *
   * <p>{@code maskAlpha} may be either full-canvas ({@code width * height} elements) or
   * tight-cropped to the mask bounds ({@code w * h} elements).
   */
  public static DiffResult validateAlternateStateDiff(
    final int[] baseArgb,
    final int[] stateArgb,
    final int width,
    final int height,
    @Nullable final int[] maskAlpha,
    final AlternateState state
  ) {
    Objects.requireNonNull(state, "state");
    return validateAlternateStateDiff(baseArgb, stateArgb, width, height, maskAlpha, state.x(), state.y(), state.w(), state.h());
  }

  /**
   * Validates that every pixel difference between {@code baseArgb} and {@code stateArgb} lies
   * strictly inside the bounds {@code [x, x + w) x [y, y + h)} and, when {@code maskAlpha} is
   * provided, strictly on pixels where {@code maskAlpha != 0}.
   *
   * <p>{@code maskAlpha} may be either full-canvas ({@code width * height} elements) or
   * tight-cropped to the mask bounds ({@code w * h} elements).
   */
  public static DiffResult validateAlternateStateDiff(
    final int[] baseArgb,
    final int[] stateArgb,
    final int width,
    final int height,
    @Nullable final int[] maskAlpha,
    final int x,
    final int y,
    final int w,
    final int h
  ) {
    if(baseArgb == null || stateArgb == null) {
      throw new IllegalArgumentException("Base and state pixel buffers must not be null");
    }
    if(width <= 0 || height <= 0) {
      throw new IllegalArgumentException("Image dimensions must be positive: " + width + "x" + height);
    }

    final int pixelCount = Math.multiplyExact(width, height);
    if(baseArgb.length != pixelCount || stateArgb.length != pixelCount) {
      throw new IllegalArgumentException(
        "Pixel buffer length mismatch (expected " + pixelCount + ", got base=" + baseArgb.length + ", state=" + stateArgb.length + ')'
      );
    }

    if(x < 0 || y < 0 || w <= 0 || h <= 0 || (long)x + w > width || (long)y + h > height) {
      throw new IllegalArgumentException(
        "Mask bounds [" + x + ", " + y + ", " + w + ", " + h + "] exceed image dimensions " + width + "x" + height
      );
    }

    final boolean fullCanvasMask;
    if(maskAlpha == null) {
      fullCanvasMask = false;
    } else if(maskAlpha.length == pixelCount) {
      fullCanvasMask = true;
    } else if(maskAlpha.length == Math.multiplyExact(w, h)) {
      fullCanvasMask = false;
    } else {
      throw new IllegalArgumentException(
        "maskAlpha length " + maskAlpha.length + " matches neither full canvas (" + pixelCount + ") nor crop (" + (w * h) + ')'
      );
    }

    final int right = x + w;
    final int bottom = y + h;

    int changedTotal = 0;
    int changedInside = 0;
    int changedOutside = 0;
    int firstViolationX = -1;
    int firstViolationY = -1;

    for(int py = 0; py < height; py++) {
      final int rowOffset = py * width;
      final boolean inY = py >= y && py < bottom;
      for(int px = 0; px < width; px++) {
        final int idx = rowOffset + px;
        if(baseArgb[idx] == stateArgb[idx]) {
          continue;
        }

        changedTotal++;
        final boolean inBounds = inY && px >= x && px < right;
        final boolean allowed;
        if(!inBounds) {
          allowed = false;
        } else if(maskAlpha == null) {
          allowed = true;
        } else if(fullCanvasMask) {
          allowed = maskAlpha[idx] != 0;
        } else {
          allowed = maskAlpha[(py - y) * w + (px - x)] != 0;
        }

        if(allowed) {
          changedInside++;
        } else {
          changedOutside++;
          if(firstViolationX == -1) {
            firstViolationX = px;
            firstViolationY = py;
          }
        }
      }
    }

    return new DiffResult(changedOutside == 0, changedTotal, changedInside, changedOutside, firstViolationX, firstViolationY);
  }

  private static String requireNonBlankString(final JSONObject obj, final String key) {
    return requireNonBlankString(obj, key, "");
  }

  private static String requireNonBlankString(final JSONObject obj, final String key, final String prefix) {
    if(!obj.has(key) || obj.isNull(key)) {
      throw new IllegalArgumentException("Missing required string field '" + prefix + key + '\'');
    }
    final Object value = obj.get(key);
    if(!(value instanceof final String str) || str.isBlank()) {
      throw new IllegalArgumentException("Field '" + prefix + key + "' must be a non-blank string");
    }
    return str.trim();
  }

  private static boolean requireBoolean(final JSONObject obj, final String key) {
    final Object value = obj.get(key);
    if(!(value instanceof final Boolean bool)) {
      throw new IllegalArgumentException("Field '" + key + "' must be a boolean");
    }
    return bool;
  }

  private static int requireInt(final JSONObject obj, final String key) {
    return requireInt(obj, key, "");
  }

  private static int requireInt(final JSONObject obj, final String key, final String prefix) {
    if(!obj.has(key) || obj.isNull(key)) {
      throw new IllegalArgumentException("Missing required integer field '" + prefix + key + '\'');
    }
    final Object value = obj.get(key);
    if(value instanceof final Integer i) {
      return i;
    }
    if(value instanceof final Long l && l >= Integer.MIN_VALUE && l <= Integer.MAX_VALUE) {
      return l.intValue();
    }
    if(value instanceof final Short s) {
      return s;
    }
    if(value instanceof final Byte b) {
      return b;
    }
    throw new IllegalArgumentException("Field '" + prefix + key + "' must be an integer");
  }

  private static int requirePositiveInt(final JSONObject obj, final String key) {
    return requirePositiveInt(obj, key, "");
  }

  private static int requirePositiveInt(final JSONObject obj, final String key, final String prefix) {
    final int value = requireInt(obj, key, prefix);
    if(value <= 0) {
      throw new IllegalArgumentException("Field '" + prefix + key + "' must be positive: " + value);
    }
    return value;
  }
}
