package legend.game.saves;

import legend.core.lang.TextComponent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.legendofdragoon.modloader.registries.RegistryId;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static legend.core.GameEngine.REGISTRIES;

/** Transient preset identity and immutable value baseline; never written to config files. */
final class ConfigPresetState {
  private static final Logger LOGGER = LogManager.getFormatterLogger(ConfigPresetState.class);

  final TextComponent name;
  private record Value(ConfigStorageLocation location, String type, int schema, byte[] data) {}

  private final Map<RegistryId, Value> values = new HashMap<>();
  private long checkedRevision;
  private boolean modified;

  ConfigPresetState(final TextComponent name, final ConfigCollection config, final long revision) {
    this.name = name;
    this.checkedRevision = revision;

    for(final RegistryId id : REGISTRIES.config) {
      try {
        final ConfigEntry<?> entry = REGISTRIES.config.getEntry(id).get();
        this.values.put(id, new Value(entry.storageLocation, entry.getPresetValueType(), entry.getPresetSchemaVersion(), serialize(config, entry).clone()));
      } catch(final RuntimeException exception) {
        // An unreadable setting cannot establish an exact preset match.
        this.values.put(id, null);
        this.modified = true;
        LOGGER.warn("Unable to track preset setting %s", id, exception);
      }
    }
  }

  boolean isModified(final ConfigCollection config, final long revision) {
    if(this.checkedRevision != revision) {
      this.modified = !this.matches(config);
      this.checkedRevision = revision;
    }

    return this.modified;
  }

  private boolean matches(final ConfigCollection config) {
    if(this.values.size() != REGISTRIES.config.size()) return false;

    for(final RegistryId id : REGISTRIES.config) {
      final Value original = this.values.get(id);
      if(original == null) return false;

      try {
        final ConfigEntry<?> entry = REGISTRIES.config.getEntry(id).get();
        // A reloaded mod can reuse an ID and the same bytes for an incompatible setting.
        if(original.location != entry.storageLocation || !original.type.equals(entry.getPresetValueType()) || original.schema != entry.getPresetSchemaVersion()) return false;
        if(!Arrays.equals(original.data, serialize(config, entry))) return false;
      } catch(final RuntimeException exception) {
        return false;
      }
    }

    return true;
  }

  private static <T> byte[] serialize(final ConfigCollection config, final ConfigEntry<T> entry) {
    return entry.serializer.apply(config.getConfig(entry));
  }
}
