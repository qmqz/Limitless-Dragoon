package legend.game.saves;

import legend.core.lang.I18nText;
import legend.core.memory.types.IntRef;
import legend.core.tags.IntTag;
import legend.core.tags.ListTag;
import legend.core.tags.MapTag;
import legend.core.tags.RawTag;
import legend.core.tags.RegistryIdTag;
import legend.core.tags.StringTag;
import legend.game.modding.coremod.CoreMod;
import legend.game.modding.events.config.ConfigLoadedEvent;
import legend.game.ui.GameOverlay;
import legend.game.unpacker.ExpandableFileData;
import legend.game.unpacker.FileData;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.legendofdragoon.modloader.registries.Registry;
import org.legendofdragoon.modloader.registries.RegistryDelegate;
import org.legendofdragoon.modloader.registries.RegistryId;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import static legend.core.GameEngine.CONFIG;
import static legend.core.GameEngine.EVENTS;
import static legend.core.GameEngine.REGISTRIES;
import static legend.core.GameEngine.RENDERER;

public final class ConfigStorage {
  private ConfigStorage() { }

  private static final Logger LOGGER = LogManager.getFormatterLogger(ConfigStorage.class);

  public static void loadConfig(final ConfigCollection configs, final ConfigStorageLocation location, final Path file) {
    loadConfig(configs, location, file, REGISTRIES.config, true);
  }

  static void loadConfig(final ConfigCollection configs, final ConfigStorageLocation location, final Path file, final Registry<ConfigEntry<?>> registry, final boolean postEvents) {
    LOGGER.info("Loading config %s from %s", location, file);

    if(location == ConfigStorageLocation.GLOBAL) {
      configs.globalFileLoaded(false);
    }
    if(Files.notExists(file)) {
      configs.clearConfig(location, registry);
      if(location == ConfigStorageLocation.GLOBAL) {
        configs.globalFileLoaded(true);
      }
      return;
    }

    try {
      final FileData data = new FileData(Files.readAllBytes(file));
      loadConfig(configs, location, data, registry, postEvents);
      if(location == ConfigStorageLocation.GLOBAL) {
        configs.globalFileLoaded(true);
      }
    } catch(final Throwable e) {
      LOGGER.warn("Failed to load config file %s", file, e);
    }
  }

  public static void saveConfig(final ConfigCollection configs, final ConfigStorageLocation location, final Path file) {
    saveConfig(configs, location, file, REGISTRIES.config);
  }

  static void saveConfig(final ConfigCollection configs, final ConfigStorageLocation location, final Path file, final Registry<ConfigEntry<?>> registry) {
    LOGGER.info("Saving config %s to %s", location, file);

    final FileData data = new ExpandableFileData(0x100);
    final IntRef size = new IntRef();
    saveConfig(configs, location, data, size, registry);

    final byte[] out = new byte[size.get()];
    data.read(0, out, 0, out.length);

    try {
      SaveManager.writeFileAtomically(file, out);
      if(location == ConfigStorageLocation.GLOBAL) {
        configs.globalFileSaved();
      }
    } catch(final IOException e) {
      LOGGER.warn("Failed to save config file %s", file, e);
    }
  }

  public static void loadConfig(final ConfigCollection configs, final ConfigStorageLocation storageLocation, final FileData data) {
    loadConfig(configs, storageLocation, data, REGISTRIES.config, true);
  }

  static void loadConfig(final ConfigCollection configs, final ConfigStorageLocation storageLocation, final FileData data, final Registry<ConfigEntry<?>> registry, final boolean postEvents) {
    int offset = 0;

    if(data.size() < 4) {
      throw new IllegalArgumentException("Truncated config header (size: " + data.size() + ')');
    }

    final int configCount = data.readInt(offset);
    offset += 4;
    if(configCount < 0) {
      throw new IllegalArgumentException("Negative config count: " + configCount);
    }

    final Map<ConfigEntry<?>, Object> parsedKnown = new HashMap<>();
    final Map<RegistryId, byte[]> parsedUnknown = new HashMap<>();

    for(int configIndex = 0; configIndex < configCount; configIndex++) {
      if(data.size() - offset < 3) {
        throw new IllegalArgumentException("Truncated config ID length at entry " + configIndex);
      }

      final int idByteLength = data.readUByte(offset) | (data.readUByte(offset + 1) << 8) | (data.readUByte(offset + 2) << 16);
      if(idByteLength < 0 || idByteLength > data.size() - offset - 3) {
        throw new IllegalArgumentException("Invalid config ID length " + idByteLength + " at entry " + configIndex + " (remaining: " + (data.size() - offset - 3) + ')');
      }

      final RegistryId configId = data.readRegistryId(offset);
      offset += 3 + idByteLength;

      if(data.size() - offset < 4) {
        throw new IllegalArgumentException("Truncated config value length for " + configId);
      }

      final int configValueLength = data.readInt(offset);
      offset += 4;

      if(configValueLength < 0 || configValueLength > data.size() - offset) {
        throw new IllegalArgumentException("Invalid config value length " + configValueLength + " for " + configId + " (remaining: " + (data.size() - offset) + ')');
      }

      final byte[] configValueRaw = data.slice(offset, configValueLength).getBytes();
      offset += configValueLength;

      final RegistryDelegate<ConfigEntry<?>> delegate = registry.getEntry(configId);

      if(delegate.isValid()) {
        //noinspection rawtypes
        final ConfigEntry configEntry = delegate.get();

        if(configEntry != null) {
          if(configEntry.storageLocation == storageLocation) {
            try {
              //noinspection unchecked
              parsedKnown.put(configEntry, Objects.requireNonNull(configEntry.deserializer.apply(
                storageLocation == ConfigStorageLocation.GLOBAL ? configValueRaw.clone() : configValueRaw)));
              parsedUnknown.remove(configId);
            } catch(final RuntimeException e) {
              // This one goes back to its default, the other settings are still fine
              if(storageLocation == ConfigStorageLocation.GLOBAL && !parsedKnown.containsKey(configEntry)) {
                parsedUnknown.put(configId, configValueRaw);
              }
              LOGGER.warn("Skipping unreadable config %s", configId, e);
            }
          } else if(storageLocation == ConfigStorageLocation.GLOBAL) {
            parsedUnknown.put(configId, configValueRaw);
          }
        } else {
          LOGGER.warn("Unknown config ID %s", configId);
          parsedUnknown.put(configId, configValueRaw);
        }
      } else {
        LOGGER.warn("Unknown mod ID %s", configId);
        parsedUnknown.put(configId, configValueRaw);
      }
    }

    configs.clearConfig(storageLocation, registry);

    for(final var entry : parsedKnown.entrySet()) {
      //noinspection unchecked, rawtypes
      configs.setConfigQuietly((ConfigEntry)entry.getKey(), entry.getValue());
    }

    for(final var entry : parsedUnknown.entrySet()) {
      configs.setUnknownConfig(storageLocation, entry.getKey(), entry.getValue());
    }

    if(postEvents) {
      EVENTS.postEvent(new ConfigLoadedEvent(configs, storageLocation));
      if(storageLocation == ConfigStorageLocation.GLOBAL && configs == CONFIG) {
        RENDERER.setFrameSkipOption(CONFIG.getConfig(CoreMod.FRAME_SKIP_CONFIG.get()));
      }
    }
  }

  public static void saveConfig(final ConfigCollection configs, final ConfigStorageLocation storageLocation, final FileData data, final IntRef offset) {
    saveConfig(configs, storageLocation, data, offset, REGISTRIES.config);
  }

  static void saveConfig(final ConfigCollection configs, final ConfigStorageLocation storageLocation, final FileData data, final IntRef offset, final Registry<ConfigEntry<?>> registry) {
    final Map<RegistryId, byte[]> config = new HashMap<>();

    // Preserve unknown / temporarily-disabled mod config entries for this storage location
    for(final var entry : configs.getUnknownConfigs(storageLocation).entrySet()) {
      final RegistryId configId = entry.getKey();
      if(storageLocation == ConfigStorageLocation.GLOBAL || !registry.getEntry(configId).isValid()) {
        config.put(configId, entry.getValue());
      }
    }

    for(final RegistryId configId : registry) {
      // A global decoder may reject a newer schema. Keep its bytes until an explicit edit.
      if(config.containsKey(configId)) continue;
      final RegistryDelegate<ConfigEntry<?>> delegate = registry.getEntry(configId);
      if(!delegate.isValid()) {
        continue;
      }

      //noinspection rawtypes
      final ConfigEntry configEntry = delegate.get();

      if(configEntry != null && configEntry.storageLocation == storageLocation) {
        //noinspection unchecked
        final Object value = configs.getConfig(configEntry);

        if(value != null) {
          //noinspection unchecked
          config.put(configId, (byte[])configEntry.serializer.apply(value));
        } else {
          LOGGER.warn("Unknown config ID %s", configId);
        }
      }
    }

    data.writeInt(offset, config.size());

    for(final var entry : config.entrySet()) {
      data.writeRegistryId(offset, entry.getKey());
      data.writeInt(offset, entry.getValue().length);
      data.write(0, entry.getValue(), offset, entry.getValue().length);
    }
  }

  public static void loadConfig(final ConfigCollection configs, final ConfigStorageLocation storageLocation, final MapTag tag) {
    configs.clearConfig(storageLocation);

    final ListTag locationTag = tag.get(storageLocation.name()).asList();
    int skipped = 0;

    for(int configIndex = 0; configIndex < locationTag.size(); configIndex++) {
      RegistryId configId = null;
      try {
        final MapTag configTag = locationTag.get(configIndex).asMap();
        configId = configTag.get("configId").asRegistryId().get();
        final RegistryDelegate<ConfigEntry<?>> delegate = REGISTRIES.config.getEntry(configId);

        if(!delegate.isValid()) {
          throw new IllegalArgumentException("Unknown config ID " + configId);
        }

        final ConfigEntry<?> configEntry = delegate.get();
        if(configEntry.storageLocation != storageLocation) {
          throw new IllegalArgumentException("Incorrect storage location for " + configId);
        }

        loadConfigValue(configs, configEntry, configTag, tag.has("formatVersion"));
      } catch(final RuntimeException e) {
        skipped++;
        LOGGER.warn("Skipping preset setting %s at %s[%d]", configId, storageLocation, configIndex, e);
      }
    }

    if(skipped != 0) {
      GameOverlay.addNotification(5, new I18nText("lod_core.ui.options_presets.skipped_settings", skipped));
    }

    EVENTS.postEvent(new ConfigLoadedEvent(configs, storageLocation));
    if(storageLocation == ConfigStorageLocation.GLOBAL && configs == CONFIG) {
      RENDERER.setFrameSkipOption(CONFIG.getConfig(CoreMod.FRAME_SKIP_CONFIG.get()));
    }
  }

  private static <T> void loadConfigValue(final ConfigCollection configs, final ConfigEntry<T> configEntry, final MapTag configTag, final boolean requireSchema) {
    if(requireSchema || configTag.has("valueType") || configTag.has("schemaVersion")) {
      final String valueType = configTag.get("valueType").asString().get();
      final int schemaVersion = configTag.get("schemaVersion").asInt().get();
      if(!configEntry.getPresetValueType().equals(valueType) || schemaVersion <= 0 || schemaVersion != configEntry.getPresetSchemaVersion()) {
        throw new IllegalArgumentException("Incompatible preset type/schema " + valueType + '/' + schemaVersion + " for " + configEntry.getRegistryId());
      }
    }

    final byte[] data = configTag.get("data").asRaw().get();
    final T value = Objects.requireNonNull(configEntry.deserializer.apply(data), "Config deserializer returned null");
    configs.setConfigQuietly(configEntry, value);
  }

  public static void saveConfig(final ConfigCollection configs, final ConfigStorageLocation storageLocation, final MapTag tag) {
    final ListTag locationTag = new ListTag();
    tag.set(storageLocation.name(), locationTag);

    for(final RegistryId configId : REGISTRIES.config) {
      final RegistryDelegate<ConfigEntry<?>> delegate = REGISTRIES.config.getEntry(configId);
      if(!delegate.isValid()) {
        continue;
      }

      //noinspection rawtypes
      final ConfigEntry configEntry = delegate.get();

      if(configEntry != null && configEntry.storageLocation == storageLocation) {
        //noinspection unchecked
        final Object value = configs.getConfig(configEntry);

        if(value != null) {
          final MapTag configTag = new MapTag();
          locationTag.add(configTag);

          configTag.set("configId", new RegistryIdTag(configId));
          saveConfigSchema(configEntry, configTag);
          //noinspection unchecked
          configTag.set("data", new RawTag((byte[])configEntry.serializer.apply(value)));
        } else {
          LOGGER.warn("Unknown config ID %s", configId);
        }
      }
    }
  }

  private static void saveConfigSchema(final ConfigEntry<?> configEntry, final MapTag configTag) {
    final String valueType = configEntry.getPresetValueType();
    final int schemaVersion = configEntry.getPresetSchemaVersion();
    if(valueType == null || valueType.isBlank() || schemaVersion <= 0) {
      throw new IllegalArgumentException("Invalid preset schema for " + configEntry.getRegistryId());
    }

    configTag.set("valueType", new StringTag(valueType));
    configTag.set("schemaVersion", new IntTag(schemaVersion));
  }
}
