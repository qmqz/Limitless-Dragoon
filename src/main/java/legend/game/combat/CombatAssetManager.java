package legend.game.combat;

import legend.game.combat.types.BattleAsset08;
import legend.game.tim.Tim;
import legend.game.unpacker.FileData;
import legend.game.unpacker.Loader;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Reusable shadow/common battle asset cache and cancellation-aware async asset slot tracker.
 * Designed as an incremental extraction foundation for {@link Battle}.
 */
public class CombatAssetManager {
  public static final int STATE_UNUSED = 0;
  public static final int STATE_ALLOCATED = 1;
  public static final int STATE_LOADED = 2;
  public static final int STATE_MANUAL = 3;

  public static final String SHADOW_TIM_KEY = "shadow.tim";

  public static final CombatAssetManager SHARED = new CombatAssetManager();

  private final Map<String, Tim> commonTimCache = new ConcurrentHashMap<>();
  private final Map<String, BattleAsset08> assetSlots = new ConcurrentHashMap<>();
  private final AtomicBoolean cancelled = new AtomicBoolean(false);
  private final AtomicInteger generation = new AtomicInteger(0);

  /**
   * Returns a cached {@link Tim} for {@code key}, invoking {@code loader} at most once per cache miss.
   */
  public Tim getOrLoadTim(final String key, final Supplier<Tim> loader) {
    Objects.requireNonNull(key, "key must not be null");
    Objects.requireNonNull(loader, "loader must not be null");
    return this.commonTimCache.computeIfAbsent(key, ignored -> Objects.requireNonNull(loader.get(), "TIM loader returned null for " + key));
  }

  public Tim getShadowTim() {
    return this.getOrLoadTim(SHADOW_TIM_KEY, () -> new Tim(Loader.loadFileSync(SHADOW_TIM_KEY)));
  }

  @Nullable
  public Tim getCachedTim(final String key) {
    if(key == null) {
      return null;
    }
    return this.commonTimCache.get(key);
  }

  public void clearTimCache() {
    this.commonTimCache.clear();
  }

  public int getCachedTimCount() {
    return this.commonTimCache.size();
  }

  /**
   * Begins a new battle lifecycle epoch, clearing prior per-battle asset slots and invalidating
   * callbacks captured from earlier battles.
   */
  public synchronized int beginBattle() {
    final int token = this.generation.incrementAndGet();
    this.cancelled.set(false);
    this.clearSlots();
    return token;
  }

  /**
   * Cancels the active battle epoch so in-flight async asset completions are discarded cleanly.
   */
  public synchronized void cancel() {
    this.cancelled.set(true);
    this.generation.incrementAndGet();
  }

  public boolean isCancelled() {
    return this.cancelled.get();
  }

  public int getGenerationToken() {
    return this.generation.get();
  }

  public synchronized boolean isCurrent(final int token) {
    return !this.cancelled.get() && this.generation.get() == token;
  }

  /**
   * Executes {@code callback} under the battle lifecycle lock only if {@code token} still corresponds to the active, non-cancelled epoch.
   */
  public synchronized boolean runIfCurrent(final int token, final Runnable callback) {
    Objects.requireNonNull(callback, "callback must not be null");
    if(!this.isCurrent(token)) {
      return false;
    }

    callback.run();
    return true;
  }

  public synchronized BattleAsset08 allocateSlot(final String slotKey) {
    Objects.requireNonNull(slotKey, "slotKey must not be null");
    final BattleAsset08 asset = new BattleAsset08();
    asset.state_04 = STATE_ALLOCATED;
    this.assetSlots.put(slotKey, asset);
    return asset;
  }

  /**
   * Marks {@code slotKey} as loaded with {@code data} only if {@code token} is still current.
   */
  public synchronized boolean completeSlot(final int token, final String slotKey, final FileData data) {
    Objects.requireNonNull(slotKey, "slotKey must not be null");
    if(!this.isCurrent(token)) {
      return false;
    }

    final BattleAsset08 asset = this.assetSlots.computeIfAbsent(slotKey, ignored -> new BattleAsset08());
    asset.data_00 = data;
    asset.state_04 = STATE_LOADED;
    return true;
  }

  public synchronized void markManualSlot(final String slotKey, final FileData data) {
    Objects.requireNonNull(slotKey, "slotKey must not be null");
    final BattleAsset08 asset = this.assetSlots.computeIfAbsent(slotKey, ignored -> new BattleAsset08());
    asset.data_00 = data;
    asset.state_04 = STATE_MANUAL;
  }

  @Nullable
  public synchronized BattleAsset08 getSlot(final String slotKey) {
    if(slotKey == null) {
      return null;
    }
    return this.assetSlots.get(slotKey);
  }

  public synchronized void releaseSlot(final String slotKey) {
    if(slotKey == null) {
      return;
    }
    final BattleAsset08 removed = this.assetSlots.remove(slotKey);
    if(removed != null) {
      removed.data_00 = null;
      removed.state_04 = STATE_UNUSED;
    }
  }

  public synchronized void clearSlots() {
    for(final BattleAsset08 asset : this.assetSlots.values()) {
      asset.data_00 = null;
      asset.state_04 = STATE_UNUSED;
    }
    this.assetSlots.clear();
  }

  public synchronized int getActiveSlotCount() {
    return this.assetSlots.size();
  }

  public void clearAll() {
    synchronized(this) {
      this.cancel();
      this.clearSlots();
    }
    this.clearTimCache();
  }
}
