package legend.game.combat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import it.unimi.dsi.fastutil.ints.IntLinkedOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.ints.IntSets;
import legend.core.GameEngine;
import legend.game.combat.encounters.Encounter;
import legend.game.combat.encounters.PhasedEncounter;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;
import org.legendofdragoon.modloader.registries.RegistryDelegate;
import org.legendofdragoon.modloader.registries.RegistryId;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Encounter lookup, validation, unique-monster aggregation (with NO 3-unique-monster cap),
 * and JSON overlay loader supporting {@code mods/&lt;mod&gt;/data/encounters/*.json}.
 */
public final class EncounterLoader {
  private static final Logger LOGGER = LogManager.getFormatterLogger(EncounterLoader.class);
  private static final int MONSTER_ID_MASK = 0x1ff;

  private static final Map<String, EncounterDefinition> OVERLAY_DEFINITIONS = new ConcurrentHashMap<>();

  private EncounterLoader() { }

  public record EncounterDefinition(
    String id,
    int musicIndex,
    int escapeChance,
    int playerOpeningCamera,
    int monsterOpeningCamera,
    int[] cameraPosIndices,
    int postCombatSubmapCut,
    int postCombatSubmapScene,
    int introWaitTicks,
    @Nullable String phaseDirectoryName,
    List<Encounter.Monster> monsters
  ) {
    public EncounterDefinition {
      Objects.requireNonNull(id, "id must not be null");
      Objects.requireNonNull(cameraPosIndices, "cameraPosIndices must not be null");
      Objects.requireNonNull(monsters, "monsters must not be null");

      cameraPosIndices = cameraPosIndices.clone();
      monsters = List.copyOf(monsters);
      validateFields(id, cameraPosIndices, monsters);
    }

    public int[] copyCameraPosIndices() {
      return this.cameraPosIndices.clone();
    }

    /**
     * Returns all distinct monster IDs masked with {@code 0x1ff}, without enforcing the legacy 3-unique-monster limit.
     */
    public IntSet uniqueMonsterIds() {
      return extractUniqueMonsterIds(this.monsters);
    }

    /**
     * Converts this definition to a runtime {@link Encounter} instance.
     * Note: legacy {@link Encounter} still enforces &lt;= 3 unique monsters until updated separately.
     */
    public Encounter toEncounter() {
      final int uniqueCount = this.uniqueMonsterIds().size();
      if(uniqueCount > 3) {
        throw new IllegalStateException(
          "Encounter '" + this.id + "' defines " + uniqueCount
            + " unique monsters; legacy Encounter constructor still enforces a max of 3"
        );
      }

      final Encounter.Monster[] monsterArray = this.monsters.toArray(Encounter.Monster[]::new);
      if(this.phaseDirectoryName != null && !this.phaseDirectoryName.isBlank()) {
        return new PhasedEncounter(
          this.phaseDirectoryName,
          this.musicIndex,
          this.escapeChance,
          this.playerOpeningCamera,
          this.monsterOpeningCamera,
          this.cameraPosIndices[0],
          this.cameraPosIndices[1],
          this.cameraPosIndices[2],
          this.cameraPosIndices[3],
          this.postCombatSubmapCut,
          this.postCombatSubmapScene,
          monsterArray
        );
      }

      return new Encounter(
        this.musicIndex,
        this.escapeChance,
        this.playerOpeningCamera,
        this.monsterOpeningCamera,
        this.cameraPosIndices[0],
        this.cameraPosIndices[1],
        this.cameraPosIndices[2],
        this.cameraPosIndices[3],
        this.postCombatSubmapCut,
        this.postCombatSubmapScene,
        this.introWaitTicks,
        monsterArray
      );
    }
  }

  /**
   * Computes all distinct monster IDs masked with {@code 0x1ff}, preserving encounter order and lifting the 3-monster cap.
   */
  public static IntSet extractUniqueMonsterIds(@Nullable final Collection<Encounter.Monster> monsters) {
    if(monsters == null || monsters.isEmpty()) {
      return IntSets.EMPTY_SET;
    }

    final IntSet unique = new IntLinkedOpenHashSet();
    for(final Encounter.Monster monster : monsters) {
      if(monster != null) {
        unique.add(monster.id & MONSTER_ID_MASK);
      }
    }
    return IntSets.unmodifiable(unique);
  }

  public static IntSet extractUniqueMonsterIds(@Nullable final Encounter encounter) {
    if(encounter == null) {
      return IntSets.EMPTY_SET;
    }
    return extractUniqueMonsterIds(encounter.monsters);
  }

  public static int countUniqueMonsters(@Nullable final Collection<Encounter.Monster> monsters) {
    return extractUniqueMonsterIds(monsters).size();
  }

  public static void validateEncounter(final EncounterDefinition definition) {
    Objects.requireNonNull(definition, "definition must not be null");
    validateFields(definition.id(), definition.cameraPosIndices(), definition.monsters());
  }

  private static void validateFields(final String id, final int[] cameraPosIndices, final List<Encounter.Monster> monsters) {
    if(id.isBlank()) {
      throw new IllegalArgumentException("Encounter ID must not be blank");
    }

    if(cameraPosIndices.length != 4) {
      throw new IllegalArgumentException("Encounter '" + id + "' must specify exactly 4 camera position indices, got " + cameraPosIndices.length);
    }

    if(monsters.isEmpty()) {
      throw new IllegalArgumentException("Encounter '" + id + "' must contain at least one monster");
    }

    for(int i = 0; i < monsters.size(); i++) {
      final Encounter.Monster monster = monsters.get(i);
      if(monster == null) {
        throw new IllegalArgumentException("Encounter '" + id + "' contains null monster at index " + i);
      }
      if(monster.id < 0) {
        throw new IllegalArgumentException("Encounter '" + id + "' contains negative monster ID at index " + i + ": " + monster.id);
      }
      if(monster.pos == null || !Float.isFinite(monster.pos.x) || !Float.isFinite(monster.pos.y) || !Float.isFinite(monster.pos.z)) {
        throw new IllegalArgumentException("Encounter '" + id + "' contains invalid position for monster at index " + i);
      }
    }
  }

  public static void registerDefinition(final EncounterDefinition definition) {
    validateEncounter(definition);
    OVERLAY_DEFINITIONS.put(definition.id(), definition);
  }

  @Nullable
  public static EncounterDefinition getDefinition(@Nullable final String id) {
    if(id == null) {
      return null;
    }
    return OVERLAY_DEFINITIONS.get(id);
  }

  public static Map<String, EncounterDefinition> getAllDefinitions() {
    return Collections.unmodifiableMap(OVERLAY_DEFINITIONS);
  }

  public static void clearDefinitions() {
    OVERLAY_DEFINITIONS.clear();
  }

  @Nullable
  public static Encounter resolveEncounter(@Nullable final RegistryId id) {
    if(id == null) {
      return null;
    }

    final EncounterDefinition overlay = OVERLAY_DEFINITIONS.get(id.toString());
    if(overlay != null && overlay.uniqueMonsterIds().size() <= 3) {
      return overlay.toEncounter();
    }

    final RegistryDelegate<Encounter> delegate = GameEngine.REGISTRIES.encounters.getEntry(id);
    return delegate != null ? delegate.get() : null;
  }

  /**
   * Parses either a single encounter JSON object or a JSON array of encounter objects.
   */
  public static List<EncounterDefinition> parseEncountersJson(final String json, final String sourceName) {
    Objects.requireNonNull(json, "json must not be null");
    final JsonElement root = JsonParser.parseString(json);
    return parseEncountersElement(root, sourceName);
  }

  public static int loadOverlaysFromJson(final String json, final String sourceName) {
    final List<EncounterDefinition> parsed = parseEncountersJson(json, sourceName);
    for(final EncounterDefinition definition : parsed) {
      registerDefinition(definition);
    }
    return parsed.size();
  }

  public static int loadOverlaysFromStream(final InputStream stream, final String sourceName) throws IOException {
    Objects.requireNonNull(stream, "stream must not be null");
    try(final Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
      final JsonElement root = JsonParser.parseReader(reader);
      final List<EncounterDefinition> parsed = parseEncountersElement(root, sourceName);
      for(final EncounterDefinition definition : parsed) {
        registerDefinition(definition);
      }
      return parsed.size();
    }
  }

  public static int loadOverlaysFromDirectory(final Path encountersDir) {
    if(encountersDir == null || !Files.isDirectory(encountersDir)) {
      return 0;
    }

    int loaded = 0;
    try(final Stream<Path> paths = Files.walk(encountersDir)) {
      final List<Path> jsonFiles = paths
        .filter(path -> Files.isRegularFile(path) && path.getFileName().toString().endsWith(".json"))
        .sorted(Comparator.comparing(Path::toString))
        .toList();

      for(final Path file : jsonFiles) {
        try(final InputStream in = Files.newInputStream(file)) {
          loaded += loadOverlaysFromStream(in, file.toString());
        } catch(final Exception e) {
          LOGGER.error("Failed to load encounter overlay %s", file, e);
        }
      }
    } catch(final IOException e) {
      LOGGER.error("Failed to scan encounter overlay directory %s", encountersDir, e);
    }

    return loaded;
  }

  /**
   * Loads encounter overlays from {@code modsRoot/&lt;mod&gt;/data/encounters/*.json}.
   */
  public static int loadModOverlays(final Path modsRoot) {
    if(modsRoot == null || !Files.isDirectory(modsRoot)) {
      return 0;
    }

    int loaded = 0;
    try(final Stream<Path> modDirs = Files.list(modsRoot)) {
      final List<Path> sortedMods = modDirs
        .filter(Files::isDirectory)
        .sorted(Comparator.comparing(Path::toString))
        .toList();

      for(final Path modDir : sortedMods) {
        loaded += loadOverlaysFromDirectory(modDir.resolve("data").resolve("encounters"));
      }
    } catch(final IOException e) {
      LOGGER.error("Failed to scan mod directories under %s for encounter overlays", modsRoot, e);
    }

    return loaded;
  }

  private static List<EncounterDefinition> parseEncountersElement(final JsonElement root, final String sourceName) {
    final List<EncounterDefinition> results = new ArrayList<>();
    if(root.isJsonArray()) {
      for(final JsonElement item : root.getAsJsonArray()) {
        results.add(parseEncounterObject(item.getAsJsonObject(), sourceName));
      }
    } else if(root.isJsonObject()) {
      results.add(parseEncounterObject(root.getAsJsonObject(), sourceName));
    } else {
      throw new IllegalArgumentException("Expected JSON object or array in " + sourceName);
    }
    return results;
  }

  private static EncounterDefinition parseEncounterObject(final JsonObject obj, final String sourceName) {
    if(!obj.has("id") || obj.get("id").isJsonNull()) {
      throw new IllegalArgumentException("Encounter definition missing required 'id' field in " + sourceName);
    }

    final String id = obj.get("id").getAsString();
    final int musicIndex = readInt(obj, "musicIndex", 224);
    final int escapeChance = readInt(obj, "escapeChance", 50);
    final int playerOpeningCamera = readInt(obj, "playerOpeningCamera", 0);
    final int monsterOpeningCamera = readInt(obj, "monsterOpeningCamera", 0);
    final int postCombatSubmapCut = readInt(obj, "postCombatSubmapCut", 65535);
    final int postCombatSubmapScene = readInt(obj, "postCombatSubmapScene", 255);
    final int introWaitTicks = readInt(obj, "introWaitTicks", 0);
    final String phaseDirectoryName = obj.has("phaseDirectoryName") && !obj.get("phaseDirectoryName").isJsonNull()
      ? obj.get("phaseDirectoryName").getAsString()
      : null;

    final int[] cameraPosIndices = new int[] {0, 0, 0, 0};
    if(obj.has("cameraPosIndices") && obj.get("cameraPosIndices").isJsonArray()) {
      final JsonArray camArray = obj.getAsJsonArray("cameraPosIndices");
      if(camArray.size() != 4) {
        throw new IllegalArgumentException("Encounter '" + id + "' cameraPosIndices must have length 4 in " + sourceName);
      }
      for(int i = 0; i < 4; i++) {
        cameraPosIndices[i] = camArray.get(i).getAsInt();
      }
    }

    if(!obj.has("monsters") || !obj.get("monsters").isJsonArray()) {
      throw new IllegalArgumentException("Encounter '" + id + "' missing 'monsters' array in " + sourceName);
    }

    final List<Encounter.Monster> monsters = new ArrayList<>();
    for(final JsonElement monsterElem : obj.getAsJsonArray("monsters")) {
      final JsonObject m = monsterElem.getAsJsonObject();
      if(!m.has("id") || m.get("id").isJsonNull()) {
        throw new IllegalArgumentException("Monster entry missing 'id' in encounter '" + id + "' (" + sourceName + ')');
      }

      final int monsterId;
      try {
        monsterId = m.get("id").getAsJsonPrimitive().getAsBigDecimal().intValueExact();
      } catch(final ArithmeticException | NumberFormatException | IllegalStateException e) {
        throw new IllegalArgumentException("Invalid monster ID in encounter '" + id + "' (" + sourceName + ')', e);
      }
      final float x;
      final float y;
      final float z;
      if(m.has("pos") && m.get("pos").isJsonArray()) {
        final JsonArray pos = m.getAsJsonArray("pos");
        if(pos.size() != 3) {
          throw new IllegalArgumentException("Monster pos array must have 3 elements in encounter '" + id + "' (" + sourceName + ')');
        }
        x = pos.get(0).getAsFloat();
        y = pos.get(1).getAsFloat();
        z = pos.get(2).getAsFloat();
      } else {
        x = readFloat(m, "x", 0.0f);
        y = readFloat(m, "y", 0.0f);
        z = readFloat(m, "z", 0.0f);
      }

      monsters.add(new Encounter.Monster(monsterId, new Vector3f(x, y, z)));
    }

    return new EncounterDefinition(
      id,
      musicIndex,
      escapeChance,
      playerOpeningCamera,
      monsterOpeningCamera,
      cameraPosIndices,
      postCombatSubmapCut,
      postCombatSubmapScene,
      introWaitTicks,
      phaseDirectoryName,
      monsters
    );
  }

  private static int readInt(final JsonObject obj, final String key, final int fallback) {
    return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsInt() : fallback;
  }

  private static float readFloat(final JsonObject obj, final String key, final float fallback) {
    return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsFloat() : fallback;
  }
}
