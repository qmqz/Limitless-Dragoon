package legend.game.saves;

import legend.core.memory.types.IntRef;
import legend.game.modding.coremod.config.EnabledModsConfigEntry;
import legend.game.unpacker.ExpandableFileData;
import legend.game.unpacker.FileData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.legendofdragoon.modloader.registries.Registry;
import org.legendofdragoon.modloader.registries.RegistryEntry;
import org.legendofdragoon.modloader.registries.RegistryId;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigStorageTest {
  @Test
  void importedModAliasesCollapseBeforeOpeningCampaign() {
    final var entry = new EnabledModsConfigEntry();
    final byte[] stored = entry.serializer.apply(new String[] {"lod-core", "lod", "lod_core", "lod"});
    assertArrayEquals(new String[] {"lod_core", "lod"}, entry.deserializer.apply(stored));
  }

  @TempDir
  Path tempDir;

  private static final class TestConfigRegistry extends ConfigRegistry {
    private static final Method SET_REGISTRY;

    static {
      try {
        SET_REGISTRY = RegistryEntry.class.getDeclaredMethod("setRegistry", Registry.class, RegistryId.class);
        SET_REGISTRY.setAccessible(true);
      } catch(final ReflectiveOperationException e) {
        throw new ExceptionInInitializerError(e);
      }
    }

    @Override
    public ConfigEntry<?> register(final RegistryId id, final ConfigEntry<?> entry) {
      this.entries.put(id, entry);
      try {
        SET_REGISTRY.invoke(entry, this, id);
      } catch(final ReflectiveOperationException e) {
        throw new RuntimeException(e);
      }
      return entry;
    }
  }

  private static FileData serializeConfigs(final ConfigCollection configs, final ConfigStorageLocation location, final ConfigRegistry registry) {
    final ExpandableFileData data = new ExpandableFileData(0x40);
    final IntRef size = new IntRef();
    ConfigStorage.saveConfig(configs, location, data, size, registry);
    final byte[] out = new byte[size.get()];
    data.read(0, out, 0, out.length);
    return new FileData(out);
  }

  private static FileData rawSingleEntry(final String id, final byte[] valueBytes, final int declaredValueLength) {
    final ExpandableFileData data = new ExpandableFileData(0x40);
    final IntRef offset = new IntRef();
    data.writeInt(offset, 1);
    data.writeAscii(offset, id);
    data.writeInt(offset, declaredValueLength);
    data.write(0, valueBytes, offset, valueBytes.length);
    final byte[] out = new byte[offset.get()];
    data.read(0, out, 0, out.length);
    return new FileData(out);
  }

  private static byte[] rawEntryBytes(final String id, final byte[] valueBytes) {
    final ExpandableFileData data = new ExpandableFileData(0x40);
    final IntRef offset = new IntRef();
    data.writeAscii(offset, id);
    data.writeInt(offset, valueBytes.length);
    data.write(0, valueBytes, offset, valueBytes.length);
    final byte[] out = new byte[offset.get()];
    data.read(0, out, 0, out.length);
    return out;
  }

  @Test
  void roundTripsMultibyteUtf8ConfigValuesInMemoryAndOnDisk() throws IOException {
    final ConfigRegistry registry = new TestConfigRegistry();
    final StringConfigEntry greeting = new StringConfigEntry("default", 2, ConfigStorageLocation.GLOBAL, ConfigCategory.GAMEPLAY);
    registry.register(new RegistryId("test_mod", "greeting"), greeting);
    final BoolConfigEntry flag = new BoolConfigEntry(false, ConfigStorageLocation.GLOBAL, ConfigCategory.GAMEPLAY);
    registry.register(new RegistryId("test_mod", "after_greeting"), flag);

    final String multibyte = "Héllo 世界 — Dragoon 龍";
    final ConfigCollection src = new ConfigCollection(false);
    src.setConfig(greeting, multibyte);
    src.setConfig(flag, true);

    final FileData encoded = serializeConfigs(src, ConfigStorageLocation.GLOBAL, registry);
    final ConfigCollection loaded = new ConfigCollection(false);
    ConfigStorage.loadConfig(loaded, ConfigStorageLocation.GLOBAL, encoded, registry, false);

    assertEquals(multibyte, loaded.getConfig(greeting));
    assertTrue(loaded.getConfig(flag));

    final Path file = this.tempDir.resolve("sub/config.dcnf");
    ConfigStorage.saveConfig(src, ConfigStorageLocation.GLOBAL, file, registry);
    try(final Stream<Path> files = Files.list(file.getParent())) {
      assertEquals(List.of(file), files.toList());
    }

    final ConfigCollection fromDisk = new ConfigCollection(false);
    ConfigStorage.loadConfig(fromDisk, ConfigStorageLocation.GLOBAL, file, registry, false);
    assertEquals(multibyte, fromDisk.getConfig(greeting));
    assertTrue(fromDisk.getConfig(flag));
  }

  @Test
  void disablingModBeforeSavingRetainsItsGraphicsPreference() {
    final RegistryId id = new RegistryId("hd_menus", "hd_portraits");
    final ConfigRegistry full = new TestConfigRegistry();
    final ConfigRegistry reduced = new TestConfigRegistry();
    final BoolConfigEntry portraits = new BoolConfigEntry(true, ConfigStorageLocation.GLOBAL, ConfigCategory.GRAPHICS);
    full.register(id, portraits);
    final ConfigCollection config = new ConfigCollection(false);
    final Path file = this.tempDir.resolve("config.dcnf");
    ConfigStorage.loadConfig(config, ConfigStorageLocation.GLOBAL, file, full, false);
    config.setConfig(portraits, false);
    assertTrue(config.hasUnsavedGlobals());

    config.restoreModGlobals(reduced, config.snapshotModGlobals(full));
    ConfigStorage.saveConfig(config, ConfigStorageLocation.GLOBAL, file, reduced);
    assertFalse(config.hasUnsavedGlobals());
    config.restoreModGlobals(full, config.snapshotModGlobals(reduced));
    assertFalse(config.getConfig(portraits));
    final ConfigCollection restarted = new ConfigCollection(false);
    ConfigStorage.loadConfig(restarted, ConfigStorageLocation.GLOBAL, file, full, false);
    assertFalse(restarted.getConfig(portraits));
  }

  @Test
  void reloadedModDecodesItsGlobalAgainAndDoesNotLeakItIntoCampaigns() {
    final RegistryId id = new RegistryId("test_mod", "option");
    final ConfigRegistry old = new TestConfigRegistry();
    final ConfigRegistry updated = new TestConfigRegistry();
    final ConfigRegistry migrated = new TestConfigRegistry();
    final ConfigEntry<Integer> number = new ConfigEntry<>(0, ConfigStorageLocation.GLOBAL, ConfigCategory.GRAPHICS,
      value -> new byte[]{value.byteValue()}, bytes -> (int)bytes[0]);
    final BoolConfigEntry toggle = new BoolConfigEntry(false, ConfigStorageLocation.GLOBAL, ConfigCategory.GRAPHICS);
    final BoolConfigEntry campaign = new BoolConfigEntry(false, ConfigStorageLocation.CAMPAIGN, ConfigCategory.GRAPHICS);
    old.register(id, number);
    updated.register(id, toggle);
    migrated.register(id, campaign);
    final ConfigCollection config = new ConfigCollection(false);
    config.setConfig(number, 1);
    config.restoreModGlobals(updated, config.snapshotModGlobals(old));
    assertTrue(config.getConfig(toggle));
    config.restoreModGlobals(migrated, config.snapshotModGlobals(updated));
    assertFalse(config.getConfig(campaign));
    assertArrayEquals(new byte[]{1}, config.getUnknownConfigs(ConfigStorageLocation.GLOBAL).get(id));
  }

  @Test
  void failedLoadDoesNotArmShutdownSave() throws IOException {
    final ConfigRegistry registry = new TestConfigRegistry();
    final BoolConfigEntry flag = new BoolConfigEntry(true, ConfigStorageLocation.GLOBAL, ConfigCategory.GRAPHICS);
    registry.register(new RegistryId("test_mod", "flag"), flag);
    final ConfigCollection config = new ConfigCollection(false);
    final Path file = this.tempDir.resolve("config.dcnf");
    Files.write(file, new byte[]{1});
    ConfigStorage.loadConfig(config, ConfigStorageLocation.GLOBAL, file, registry, false);
    config.setConfig(flag, false);
    assertFalse(config.hasUnsavedGlobals());
  }

  @Test
  void boundsChecksMalformedConfigHeadersAndValueLengthsWithoutWipingExistingValues() {
    final ConfigRegistry registry = new TestConfigRegistry();
    final StringConfigEntry greeting = new StringConfigEntry("default", 2, ConfigStorageLocation.GLOBAL, ConfigCategory.GAMEPLAY);
    registry.register(new RegistryId("test_mod", "greeting"), greeting);

    final ConfigCollection configs = new ConfigCollection(false);
    configs.setConfig(greeting, "keep-me");

    // Truncated header
    assertThrows(IllegalArgumentException.class, () ->
      ConfigStorage.loadConfig(configs, ConfigStorageLocation.GLOBAL, new FileData(new byte[]{1, 2}), registry, false));

    // Negative entry count
    final ExpandableFileData negCount = new ExpandableFileData(4);
    negCount.writeInt(0, -1);
    assertThrows(IllegalArgumentException.class, () ->
      ConfigStorage.loadConfig(configs, ConfigStorageLocation.GLOBAL, negCount, registry, false));

    // Truncated ID length prefix
    final ExpandableFileData truncIdLen = new ExpandableFileData(6);
    truncIdLen.writeInt(0, 1);
    assertThrows(IllegalArgumentException.class, () ->
      ConfigStorage.loadConfig(configs, ConfigStorageLocation.GLOBAL, new FileData(truncIdLen.getBytes(), 0, 6), registry, false));

    // Negative, overflowing, and out-of-bounds value lengths on known entry
    assertThrows(IllegalArgumentException.class, () ->
      ConfigStorage.loadConfig(configs, ConfigStorageLocation.GLOBAL, rawSingleEntry("test_mod:greeting", new byte[0], -1), registry, false));
    assertThrows(IllegalArgumentException.class, () ->
      ConfigStorage.loadConfig(configs, ConfigStorageLocation.GLOBAL, rawSingleEntry("test_mod:greeting", new byte[0], Integer.MAX_VALUE), registry, false));
    assertThrows(IllegalArgumentException.class, () ->
      ConfigStorage.loadConfig(configs, ConfigStorageLocation.GLOBAL, rawSingleEntry("test_mod:greeting", new byte[]{1, 2}, 3), registry, false));

    // Out-of-bounds and overflowing value lengths on unknown mod entry
    assertThrows(IllegalArgumentException.class, () ->
      ConfigStorage.loadConfig(configs, ConfigStorageLocation.GLOBAL, rawSingleEntry("disabled_mod:opt", new byte[]{1, 2}, 10), registry, false));
    assertThrows(IllegalArgumentException.class, () ->
      ConfigStorage.loadConfig(configs, ConfigStorageLocation.GLOBAL, rawSingleEntry("disabled_mod:opt", new byte[]{1, 2}, Integer.MAX_VALUE), registry, false));

    // Truncated value length header
    final ExpandableFileData truncValLen = new ExpandableFileData(0x40);
    final IntRef off = new IntRef();
    truncValLen.writeInt(off, 1);
    truncValLen.writeAscii(off, "test_mod:greeting");
    truncValLen.writeShort(off, (short)0);
    assertThrows(IllegalArgumentException.class, () ->
      ConfigStorage.loadConfig(configs, ConfigStorageLocation.GLOBAL, new FileData(truncValLen.getBytes(), 0, off.get()), registry, false));

    // Existing valid config must remain intact after failed loads
    assertEquals("keep-me", configs.getConfig(greeting));
  }

  @Test
  void oneUnreadableSettingGoesBackToItsDefaultAndTheOthersStillLoad() {
    final ConfigRegistry registry = new TestConfigRegistry();
    final StringConfigEntry before = new StringConfigEntry("default", 2, ConfigStorageLocation.GLOBAL, ConfigCategory.GAMEPLAY);
    registry.register(new RegistryId("test_mod", "before"), before);
    final ConfigEntry<Integer> broken = new ConfigEntry<>(7, ConfigStorageLocation.GLOBAL, ConfigCategory.GAMEPLAY, v -> new byte[] {v.byteValue()}, b -> {
      throw new ArrayIndexOutOfBoundsException("unreadable");
    });
    registry.register(new RegistryId("test_mod", "broken"), broken);
    final BoolConfigEntry after = new BoolConfigEntry(false, ConfigStorageLocation.GLOBAL, ConfigCategory.GAMEPLAY);
    registry.register(new RegistryId("test_mod", "after"), after);

    final ConfigCollection saved = new ConfigCollection(false);
    saved.setConfig(before, "kept");
    saved.setConfig(broken, 3);
    saved.setConfig(after, true);
    final FileData encoded = serializeConfigs(saved, ConfigStorageLocation.GLOBAL, registry);

    final ConfigCollection loaded = new ConfigCollection(false);
    loaded.setConfig(broken, 5);
    ConfigStorage.loadConfig(loaded, ConfigStorageLocation.GLOBAL, encoded, registry, false);

    assertEquals("kept", loaded.getConfig(before));
    assertTrue(loaded.getConfig(after));
    assertEquals(7, loaded.getConfig(broken));

    final RegistryId id = new RegistryId("test_mod", "broken");
    final ConfigCollection restarted = new ConfigCollection(false);
    loaded.setConfig(after, false);
    ConfigStorage.loadConfig(restarted, ConfigStorageLocation.GLOBAL, serializeConfigs(loaded, ConfigStorageLocation.GLOBAL, registry), registry, false);
    assertArrayEquals(new byte[]{3}, restarted.getUnknownConfigs(ConfigStorageLocation.GLOBAL).get(id));
    loaded.setConfig(broken, 7);
    ConfigStorage.loadConfig(restarted, ConfigStorageLocation.GLOBAL, serializeConfigs(loaded, ConfigStorageLocation.GLOBAL, registry), registry, false);
    assertArrayEquals(new byte[]{7}, restarted.getUnknownConfigs(ConfigStorageLocation.GLOBAL).get(id));
  }

  @Test
  void preservesUnknownModConfigsAcrossOtherLocationClearsCopyAndSaveReload() {
    final ConfigRegistry fullRegistry = new TestConfigRegistry();
    final StringConfigEntry knownGlobal = new StringConfigEntry("def", 1, ConfigStorageLocation.GLOBAL, ConfigCategory.GAMEPLAY);
    fullRegistry.register(new RegistryId("core_test", "known_global"), knownGlobal);
    final BoolConfigEntry knownAfter = new BoolConfigEntry(false, ConfigStorageLocation.GLOBAL, ConfigCategory.GAMEPLAY);
    fullRegistry.register(new RegistryId("core_test", "known_after"), knownAfter);
    final RegistryId unknownGlobalId = new RegistryId("disabled_mod", "raw_blob");
    final byte[] expectedRaw = {0x01, (byte)0x80, (byte)0xff, 0x42};
    final ConfigEntry<byte[]> disabledGlobal = new ConfigEntry<>(new byte[0], ConfigStorageLocation.GLOBAL, ConfigCategory.GAMEPLAY, b -> b, b -> b);
    fullRegistry.register(unknownGlobalId, disabledGlobal);

    final ConfigRegistry reducedRegistry = new TestConfigRegistry();
    final StringConfigEntry reducedKnownGlobal = new StringConfigEntry("def", 1, ConfigStorageLocation.GLOBAL, ConfigCategory.GAMEPLAY);
    reducedRegistry.register(new RegistryId("core_test", "known_global"), reducedKnownGlobal);
    final BoolConfigEntry reducedKnownAfter = new BoolConfigEntry(false, ConfigStorageLocation.GLOBAL, ConfigCategory.GAMEPLAY);
    reducedRegistry.register(new RegistryId("core_test", "known_after"), reducedKnownAfter);

    final ConfigCollection original = new ConfigCollection(false);
    original.setConfig(knownGlobal, "hello");
    original.setConfig(knownAfter, true);
    original.setConfig(disabledGlobal, expectedRaw);

    final FileData encoded = serializeConfigs(original, ConfigStorageLocation.GLOBAL, fullRegistry);

    // Load with disabled_mod missing
    final ConfigCollection reloaded = new ConfigCollection(false);
    ConfigStorage.loadConfig(reloaded, ConfigStorageLocation.GLOBAL, encoded, reducedRegistry, false);
    assertEquals("hello", reloaded.getConfig(reducedKnownGlobal));
    assertTrue(reloaded.getConfig(reducedKnownAfter));
    assertArrayEquals(expectedRaw, reloaded.getUnknownConfigs(ConfigStorageLocation.GLOBAL).get(unknownGlobalId));

    // Clearing SAVE / CAMPAIGN must not wipe GLOBAL unknown entries
    reloaded.clearConfig(ConfigStorageLocation.SAVE, reducedRegistry);
    reloaded.clearConfig(ConfigStorageLocation.CAMPAIGN, reducedRegistry);
    assertArrayEquals(expectedRaw, reloaded.getUnknownConfigs(ConfigStorageLocation.GLOBAL).get(unknownGlobalId));

    // Copying selected locations must ignore unknown IDs in configValues without throwing and copy unknown entries for matching locations
    final ConfigCollection directUnknownHolder = new ConfigCollection(false);
    directUnknownHolder.setConfigQuietly(disabledGlobal, expectedRaw);
    directUnknownHolder.clearConfig(ConfigStorageLocation.SAVE, reducedRegistry);
    assertTrue(directUnknownHolder.hasConfig(disabledGlobal));

    final ConfigCollection copied = new ConfigCollection(false);
    copied.copyConfigFrom(reloaded, EnumSet.of(ConfigStorageLocation.GLOBAL), reducedRegistry);
    copied.copyConfigFrom(directUnknownHolder, EnumSet.of(ConfigStorageLocation.GLOBAL), reducedRegistry);
    assertArrayEquals(expectedRaw, copied.getUnknownConfigs(ConfigStorageLocation.GLOBAL).get(unknownGlobalId));

    // Saving while disabled_mod is still missing must retain disabled_mod's raw bytes
    final FileData savedWhileDisabled = serializeConfigs(copied, ConfigStorageLocation.GLOBAL, reducedRegistry);
    final ConfigCollection reEnabled = new ConfigCollection(false);
    ConfigStorage.loadConfig(reEnabled, ConfigStorageLocation.GLOBAL, savedWhileDisabled, fullRegistry, false);

    assertEquals("hello", reEnabled.getConfig(knownGlobal));
    assertTrue(reEnabled.getConfig(knownAfter));
    assertArrayEquals(expectedRaw, reEnabled.getConfig(disabledGlobal));
    assertFalse(reEnabled.getUnknownConfigs(ConfigStorageLocation.GLOBAL).containsKey(unknownGlobalId));
  }

  @Test
  void advancesBySerializedIdByteLengthForLegacyNormalizedId() {
    final ConfigRegistry registry = new TestConfigRegistry();
    final BoolConfigEntry afterFlag = new BoolConfigEntry(false, ConfigStorageLocation.GLOBAL, ConfigCategory.GAMEPLAY);
    registry.register(new RegistryId("test_mod", "after_flag"), afterFlag);

    final byte[] legacyEntry = rawEntryBytes("lod-core:legacy_opt", new byte[]{1, 2, 3});
    final byte[] flagEntry = rawEntryBytes("test_mod:after_flag", new byte[]{1});

    final ExpandableFileData data = new ExpandableFileData(0x40);
    final IntRef offset = new IntRef();
    data.writeInt(offset, 2);
    data.write(0, legacyEntry, offset, legacyEntry.length);
    data.write(0, flagEntry, offset, flagEntry.length);

    final byte[] bytes = new byte[offset.get()];
    data.read(0, bytes, 0, bytes.length);

    final ConfigCollection loaded = new ConfigCollection(false);
    ConfigStorage.loadConfig(loaded, ConfigStorageLocation.GLOBAL, new FileData(bytes), registry, false);

    assertTrue(loaded.getConfig(afterFlag));
    assertArrayEquals(new byte[]{1, 2, 3}, loaded.getUnknownConfigs(ConfigStorageLocation.GLOBAL).get(new RegistryId("lod_core", "legacy_opt")));
  }
}
