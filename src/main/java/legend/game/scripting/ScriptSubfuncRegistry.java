package legend.game.scripting;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

/**
 * Dynamic registry for script subfunctions so mods can register custom IDs (including IDs &gt;= 1024)
 * without colliding in the fixed 1024-slot engine-state function arrays.
 */
@SuppressWarnings("rawtypes")
public class ScriptSubfuncRegistry {
  public static final int LEGACY_CAPACITY = 1024;
  public static final int DEFAULT_DYNAMIC_START_ID = LEGACY_CAPACITY;

  public static final ScriptSubfuncRegistry GLOBAL = new ScriptSubfuncRegistry();

  private final int dynamicStartId;
  private final AtomicInteger nextDynamicId;
  private final Map<Integer, Function<RunningScript, FlowControl>> functions = new ConcurrentHashMap<>();
  private final Map<String, Integer> namedIds = new ConcurrentHashMap<>();

  public ScriptSubfuncRegistry() {
    this(DEFAULT_DYNAMIC_START_ID);
  }

  public ScriptSubfuncRegistry(final int dynamicStartId) {
    if(dynamicStartId < 0) {
      throw new IllegalArgumentException("dynamicStartId must be non-negative: " + dynamicStartId);
    }

    this.dynamicStartId = dynamicStartId;
    this.nextDynamicId = new AtomicInteger(dynamicStartId);
  }

  /**
   * Allocates the next unused dynamic subfunction ID (&gt;= {@link #dynamicStartId}) and registers {@code function}.
   */
  public int registerDynamic(final Function<RunningScript, FlowControl> function) {
    Objects.requireNonNull(function, "function must not be null");

    while(true) {
      final int candidate = this.nextDynamicId.getAndIncrement();
      if(candidate < 0) {
        throw new IllegalStateException("Script subfunction dynamic ID space exhausted");
      }

      if(this.functions.putIfAbsent(candidate, function) == null) {
        return candidate;
      }
    }
  }

  /**
   * Registers a dynamically allocated subfunction under a human-readable mod-scoped name.
   */
  public int register(final String name, final Function<RunningScript, FlowControl> function) {
    Objects.requireNonNull(name, "name must not be null");
    Objects.requireNonNull(function, "function must not be null");

    if(name.isBlank()) {
      throw new IllegalArgumentException("Subfunction name must not be blank");
    }

    if(this.namedIds.containsKey(name)) {
      throw new IllegalArgumentException("Script subfunction name already registered: " + name);
    }

    final int id = this.registerDynamic(function);
    final Integer existing = this.namedIds.putIfAbsent(name, id);
    if(existing != null) {
      this.functions.remove(id);
      throw new IllegalArgumentException("Script subfunction name already registered: " + name);
    }

    return id;
  }

  /**
   * Registers a subfunction at an explicit non-negative ID, throwing on collision.
   */
  public void register(final int id, final Function<RunningScript, FlowControl> function) {
    validateId(id);
    Objects.requireNonNull(function, "function must not be null");

    if(this.functions.putIfAbsent(id, function) != null) {
      throw new IllegalArgumentException("Script subfunction ID already registered: " + id);
    }
  }

  /**
   * Registers or replaces a subfunction at {@code id}, returning the previous handler (if any).
   */
  @Nullable
  public Function<RunningScript, FlowControl> registerOrOverride(final int id, final Function<RunningScript, FlowControl> function) {
    validateId(id);
    Objects.requireNonNull(function, "function must not be null");
    return this.functions.put(id, function);
  }

  @Nullable
  public Function<RunningScript, FlowControl> unregister(final int id) {
    if(id < 0) {
      return null;
    }

    final Function<RunningScript, FlowControl> removed = this.functions.remove(id);
    if(removed != null) {
      this.namedIds.values().removeIf(mappedId -> mappedId == id);
    }
    return removed;
  }

  @Nullable
  public Function<RunningScript, FlowControl> get(final int id) {
    if(id < 0) {
      return null;
    }

    return this.functions.get(id);
  }

  @Nullable
  public Integer getId(final String name) {
    if(name == null) {
      return null;
    }

    return this.namedIds.get(name);
  }

  /**
   * Resolves a subfunction ID by checking dynamic/override registrations first, then safely bounds-checking
   * the legacy fixed-size table.
   */
  @Nullable
  public Function<RunningScript, FlowControl> resolve(final int id, @Nullable final Function<RunningScript, FlowControl>[] legacyTable) {
    if(id < 0) {
      return null;
    }

    final Function<RunningScript, FlowControl> registered = this.functions.get(id);
    if(registered != null) {
      return registered;
    }

    if(legacyTable != null && id < legacyTable.length) {
      return legacyTable[id];
    }

    return null;
  }

  public boolean contains(final int id) {
    return id >= 0 && this.functions.containsKey(id);
  }

  public int getDynamicStartId() {
    return this.dynamicStartId;
  }

  public int size() {
    return this.functions.size();
  }

  public void clear() {
    this.functions.clear();
    this.namedIds.clear();
    this.nextDynamicId.set(this.dynamicStartId);
  }

  private static void validateId(final int id) {
    if(id < 0) {
      throw new IllegalArgumentException("Script subfunction ID must be non-negative: " + id);
    }
  }
}
