package legend.game;

import it.unimi.dsi.fastutil.ints.IntSet;
import legend.game.characters.Element;
import legend.game.characters.ElementSet;
import legend.game.combat.CombatAssetManager;
import legend.game.combat.CombatDamageResolver;
import legend.game.combat.EncounterLoader;
import legend.game.combat.encounters.Encounter;
import legend.game.combat.types.AttackType;
import legend.game.scripting.FlowControl;
import legend.game.scripting.RunningScript;
import legend.game.scripting.ScriptManager;
import legend.game.scripting.ScriptSubfuncRegistry;
import legend.game.tim.Tim;
import legend.game.unpacker.FileData;
import legend.game.unpacker.Unpacker;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Wave8ArchitectureTest {
  private enum SampleElementKind {
    FIRE, WATER, WIND, EARTH
  }

  private static final class TestElement extends Element {
    private final String label;
    private Element strongAgainst;
    private Element weakAgainst;
    private Element boosts;

    TestElement(final String label) {
      super(new Vector3f(1.0f, 1.0f, 1.0f));
      this.label = label;
    }

    TestElement relations(final Element strongAgainst, final Element weakAgainst, final Element boosts) {
      this.strongAgainst = strongAgainst;
      this.weakAgainst = weakAgainst;
      this.boosts = boosts;
      return this;
    }

    @Override
    public boolean isStrongAgainst(final Element other) {
      return other != null && other == this.strongAgainst;
    }

    @Override
    public boolean isWeakAgainst(final Element other) {
      return other != null && other == this.weakAgainst;
    }

    @Override
    public boolean boostsElement(final Element other) {
      return other != null && other == this.boosts;
    }

    @Override
    public String toString() {
      return this.label;
    }
  }

  @AfterEach
  void cleanUpOverlays() {
    EncounterLoader.clearDefinitions();
  }

  // -------------------------------------------------------------------------
  // Unpacker.decompress(), getTimSize(), and directory entryLength guards
  // -------------------------------------------------------------------------

  @Test
  void unpackerDecompressHandlesLiteralsRecursivePairsAndMultiBlockBoundaries() {
    // Block 1: literal-only payload
    final byte[] literalPayload = "SeveredChains-BPE!".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    final byte[] block1 = encodeBpeBlock(literalPayload, Map.of());

    // Block 2: recursive 3-level pair expansion (0x80 -> [0x81, 'D'], 0x81 -> [0x82, 'C'], 0x82 -> ['A', 'B'])
    final Map<Integer, int[]> recursiveDict = Map.of(
      0x80, new int[] {0x81, 'D'},
      0x81, new int[] {0x82, 'C'},
      0x82, new int[] {'A', 'B'}
    );
    final byte[] block2Raw = new byte[] {(byte)0x80, (byte)0x80, '!'}; // expands to "ABCDABCD!" (9 bytes)
    final byte[] block2 = encodeBpeBlock(block2Raw, recursiveDict, 9);

    // Block 3: exact max block size 0x800
    final byte[] maxBlockPayload = new byte[0x800];
    for(int i = 0; i < maxBlockPayload.length; i++) {
      maxBlockPayload[i] = (byte)(i & 0x7f);
    }
    final byte[] block3 = encodeBpeBlock(maxBlockPayload, Map.of());

    final ByteArrayOutputStream expected = new ByteArrayOutputStream();
    expected.writeBytes(literalPayload);
    expected.writeBytes("ABCDABCD!".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    expected.writeBytes(maxBlockPayload);

    final byte[] archive = buildBpeArchive(expected.size(), block1, block2, block3);
    assertArrayEquals(expected.toByteArray(), Unpacker.decompress(new FileData(archive)));
  }

  @Test
  void unpackerDecompressRejectsInvalidHeadersBlockSizesAndCyclicDictionaries() {
    assertThrows(RuntimeException.class, () -> Unpacker.decompress(new FileData(new byte[4])));

    // Wrong magic
    final byte[] wrongMagic = new byte[16];
    assertThrows(RuntimeException.class, () -> Unpacker.decompress(new FileData(wrongMagic)));

    // Block size > 0x800
    final byte[] oversizedBlock = new byte[16];
    writeIntLE(oversizedBlock, 0, 0x801);
    writeIntLE(oversizedBlock, 4, 0x1a455042);
    writeIntLE(oversizedBlock, 8, 0x801);
    assertThrows(RuntimeException.class, () -> Unpacker.decompress(new FileData(oversizedBlock)));

    // Cyclic dictionary: 0x80 -> [0x81, 'x'], 0x81 -> [0x80, 'y']
    final byte[] cyclicBlock = encodeBpeBlock(
      new byte[] {(byte)0x80},
      Map.of(0x80, new int[] {0x81, 'x'}, 0x81, new int[] {0x80, 'y'}),
      4
    );
    final byte[] cyclicArchive = buildBpeArchive(4, cyclicBlock);
    assertThrows(RuntimeException.class, () -> Unpacker.decompress(new FileData(cyclicArchive)));
  }

  @Test
  void unpackerDirectoryEntryOffsetGuardsZeroAndOverflow() {
    assertEquals(-1, Unpacker.advanceDirectoryEntryOffset(0, 0, 2048));
    assertEquals(-1, Unpacker.advanceDirectoryEntryOffset(2040, 16, 2048));
    assertEquals(-1, Unpacker.advanceDirectoryEntryOffset(-1, 34, 2048));
    assertEquals(34, Unpacker.advanceDirectoryEntryOffset(0, 34, 2048));
    // Unsigned byte lengths 128..255 must advance forward rather than backward
    assertEquals(200, Unpacker.advanceDirectoryEntryOffset(0, (byte)200, 2048));
  }

  @Test
  void unpackerGetTimSizeHandlesNoClutAndClutTimsAccurately() {
    // No-CLUT TIM with pixel bytes that would mislead the old readUShort(0x14) bug
    final byte[] noClut = new byte[0x40];
    writeIntLE(noClut, 0x0, Tim.MAGIC);
    writeIntLE(noClut, 0x4, 0x2); // 16bpp, no CLUT
    writeIntLE(noClut, 0x8, 0x1c); // image block size: 12 header + 16 pixels -> total 0x24
    writeIntLE(noClut, 0x14, 0x0000ffff); // bogus pixel bytes at 0x14
    final FileData slicedNoClut = Unpacker.getTimSize(new FileData(noClut));
    assertEquals(0x24, slicedNoClut.size());

    // With-CLUT TIM
    final byte[] withClut = new byte[0x60];
    writeIntLE(withClut, 0x0, Tim.MAGIC);
    writeIntLE(withClut, 0x4, 0x8); // 4bpp, has CLUT
    writeIntLE(withClut, 0x8, 0x1c); // CLUT block size (image header at 0x24)
    writeIntLE(withClut, 0x24, 0x20); // image block size -> total 0x44
    final FileData slicedWithClut = Unpacker.getTimSize(new FileData(withClut));
    assertEquals(0x44, slicedWithClut.size());
  }

  // -------------------------------------------------------------------------
  // ScriptSubfuncRegistry & ScriptManager fault isolation
  // -------------------------------------------------------------------------

  @Test
  @SuppressWarnings({"rawtypes", "unchecked"})
  void scriptSubfuncRegistryRegistersPast1024WithoutCollisions() {
    final ScriptSubfuncRegistry registry = new ScriptSubfuncRegistry();
    final Function<RunningScript, FlowControl> f1 = s -> FlowControl.CONTINUE;
    final Function<RunningScript, FlowControl> f2 = s -> FlowControl.PAUSE;
    final Function<RunningScript, FlowControl> override = s -> FlowControl.PAUSE_AND_REWIND;

    final int id1 = registry.registerDynamic(f1);
    final int id2 = registry.register("testmod:custom_op", f2);

    assertEquals(ScriptSubfuncRegistry.LEGACY_CAPACITY, id1);
    assertEquals(ScriptSubfuncRegistry.LEGACY_CAPACITY + 1, id2);
    assertEquals(id2, registry.getId("testmod:custom_op"));
    assertSame(f1, registry.get(id1));
    assertSame(f2, registry.get(id2));
    assertNull(registry.get(-1));

    // Explicit collision rejected
    assertThrows(IllegalArgumentException.class, () -> registry.register(id1, override));
    assertThrows(IllegalArgumentException.class, () -> registry.register("testmod:custom_op", override));

    // Dynamic allocation skips manually claimed IDs
    registry.register(id2 + 1, f1);
    final int id3 = registry.registerDynamic(override);
    assertEquals(id2 + 2, id3);

    // Resolve checks dynamic overrides before legacy table, and bounds-checks legacy safely
    final Function<RunningScript, FlowControl>[] legacy = new Function[ScriptSubfuncRegistry.LEGACY_CAPACITY];
    legacy[5] = f1;
    assertSame(f1, registry.resolve(5, legacy));
    assertSame(f2, registry.resolve(id2, legacy));
    assertNull(registry.resolve(ScriptSubfuncRegistry.LEGACY_CAPACITY + 50, legacy));

    assertSame(f1, registry.registerOrOverride(id1, override));
    assertSame(override, registry.get(id1));

    assertSame(f2, registry.unregister(id2));
    assertNull(registry.getId("testmod:custom_op"));
    assertNull(registry.get(id2));
  }

  @Test
  void scriptManagerFaultIsolationDefaultsFailFastAndCanIsolate() {
    final ScriptManager manager = new ScriptManager(List.of(), Path.of("."));
    assertFalse(manager.isFaultIsolationEnabled());

    final AtomicBoolean dumped = new AtomicBoolean();
    assertThrows(RuntimeException.class, () -> manager.runWithFaultHandling("test script", () -> {
      throw new IllegalStateException("boom");
    }, () -> dumped.set(true)));
    assertTrue(dumped.get());

    dumped.set(false);
    manager.setFaultIsolationEnabled(true);
    final boolean succeeded = manager.runWithFaultHandling("test script", () -> {
      throw new IllegalStateException("boom");
    }, () -> dumped.set(true));
    assertFalse(succeeded);
    assertTrue(dumped.get());

    assertTrue(manager.runWithFaultHandling("healthy script", () -> { }, null));
  }

  // -------------------------------------------------------------------------
  // ElementSet non-bitflag operations
  // -------------------------------------------------------------------------

  @Test
  void elementSetSupportsLargeCustomSetsWithoutBitflagCollisions() {
    final List<TestElement> customElements = new ArrayList<>();
    for(int i = 0; i < 40; i++) {
      customElements.add(new TestElement("custom_" + i));
    }

    final ElementSet large = ElementSet.of(customElements);
    assertEquals(40, large.size());
    for(final TestElement element : customElements) {
      assertEquals(0, element.flag);
      assertTrue(large.contains(element));
    }

    final ElementSet subset = ElementSet.of(customElements.get(0), customElements.get(15), customElements.get(39), null);
    assertEquals(3, subset.size());
    assertTrue(large.containsAll(subset));
    assertTrue(large.containsAny(subset));

    final ElementSet retained = ElementSet.copyOf(large).retainAll(subset);
    assertEquals(subset, retained);

    final ElementSet removed = ElementSet.copyOf(large).removeAll(subset);
    assertEquals(37, removed.size());
    assertFalse(removed.containsAny(subset));

    assertThrows(UnsupportedOperationException.class, () -> retained.asUnmodifiableSet().add(customElements.get(5)));

    // EnumSet bridge round-trip
    final Map<SampleElementKind, TestElement> byKind = Map.of(
      SampleElementKind.FIRE, customElements.get(0),
      SampleElementKind.WATER, customElements.get(1)
    );
    final ElementSet fromEnum = ElementSet.fromEnumSet(EnumSet.of(SampleElementKind.FIRE, SampleElementKind.WATER), byKind::get);
    final EnumSet<SampleElementKind> backToEnum = fromEnum.toEnumSet(SampleElementKind.class, e -> {
      for(final Map.Entry<SampleElementKind, TestElement> entry : byKind.entrySet()) {
        if(entry.getValue() == e) {
          return entry.getKey();
        }
      }
      return null;
    });
    assertEquals(EnumSet.of(SampleElementKind.FIRE, SampleElementKind.WATER), backToEnum);
  }

  // -------------------------------------------------------------------------
  // CombatDamageResolver
  // -------------------------------------------------------------------------

  @Test
  void combatDamageResolverMatchesHitEvasionImmunityAndDragoonSpaceMath() {
    // Hit / evasion boundaries
    assertTrue(CombatDamageResolver.doesAttackHit(100, 0, 20, 0, 80, false));
    assertFalse(CombatDamageResolver.doesAttackHit(100, 0, 20, 0, 81, false));
    assertFalse(CombatDamageResolver.doesAttackHit(50, 0, 50, 0, 0, false)); // avoid == accuracy misses
    assertTrue(CombatDamageResolver.doesAttackHit(50, 0, 50, 0, 100, true)); // alwaysHit overrides
    assertTrue(CombatDamageResolver.doesAttackHit(80, 50, 40, 25, 70, false)); // 120 - 50 = 70

    // Power modifiers
    assertEquals(100, CombatDamageResolver.adjustDamageForPower(100, 0, 0));
    assertEquals(150, CombatDamageResolver.adjustDamageForPower(100, 1, 0));
    assertEquals(50, CombatDamageResolver.adjustDamageForPower(100, -1, 0));
    assertEquals(50, CombatDamageResolver.adjustDamageForPower(100, 0, 1));
    assertEquals(150, CombatDamageResolver.adjustDamageForPower(100, 0, -1));
    assertEquals(200, CombatDamageResolver.adjustDamageForPower(100, 1, -1));

    // Elemental interactions + Dragoon Space (non-swapped args) + immunity/resistance
    final TestElement fire = new TestElement("fire");
    final TestElement water = new TestElement("water");
    final TestElement wind = new TestElement("wind");
    fire.relations(water, wind, fire);
    water.relations(wind, fire, water);
    wind.relations(fire, water, wind);

    // Fire attacking Water (150%) in Fire Dragoon Space (150%) => 100 -> 150 -> 225
    assertEquals(225, CombatDamageResolver.resolveBaseMagicDamage(
      100, AttackType.DRAGOON_MAGIC_STATUS_ITEMS, fire, water, 0, 0, fire
    ));
    // Fire attacking neutral Wind (weak 50%) in Water Dragoon Space (50%) => 100 -> 50 -> 25
    assertEquals(25, CombatDamageResolver.resolveBaseMagicDamage(
      100, AttackType.DRAGOON_MAGIC_STATUS_ITEMS, fire, wind, 0, 0, water
    ));

    // Physical & elemental immunity / resistance
    assertEquals(0, CombatDamageResolver.resolvePhysicalDamage(
      100, ElementSet.of(fire), water, 0, 0, null, 1.0f, true, false, null
    ));
    assertEquals(75, CombatDamageResolver.resolvePhysicalDamage(
      100, ElementSet.of(fire), water, 0, 0, null, 1.0f, false, true, null
    ));
    assertEquals(0, CombatDamageResolver.resolveMagicDamage(
      100, AttackType.ITEM_MAGIC, fire, water, 0, 0, fire, false, false, ElementSet.of(fire)
    ));
    assertEquals(112, CombatDamageResolver.resolveMagicDamage(
      100, AttackType.ITEM_MAGIC, fire, water, 0, 0, fire, false, true, null
    ));
  }

  // -------------------------------------------------------------------------
  // EncounterLoader (>3 unique monsters + JSON parsing + validation)
  // -------------------------------------------------------------------------

  @Test
  void encounterLoaderSupportsMoreThanThreeUniqueMonstersAndParsesJson() {
    final String json = """
      {
        "id": "testmod:five_unique_boss_rush",
        "musicIndex": 240,
        "escapeChance": 0,
        "playerOpeningCamera": 12,
        "monsterOpeningCamera": 14,
        "cameraPosIndices": [1, 2, 3, 4],
        "monsters": [
          { "id": 10, "x": -3712.0, "y": 0.0, "z": 0.0 },
          { "id": 523, "pos": [-4000.0, 0.0, 500.0] },
          { "id": 12, "x": -4200.0, "y": 0.0, "z": -500.0 },
          { "id": 13, "x": -4400.0, "y": 0.0, "z": 800.0 },
          { "id": 14, "x": -4600.0, "y": 0.0, "z": -800.0 }
        ]
      }
      """;

    assertEquals(1, EncounterLoader.loadOverlaysFromJson(json, "test"));
    final EncounterLoader.EncounterDefinition def = EncounterLoader.getDefinition("testmod:five_unique_boss_rush");
    assertNotNull(def);

    // 523 & 0x1ff == 11, so unique IDs are [10, 11, 12, 13, 14]
    final IntSet uniqueIds = def.uniqueMonsterIds();
    assertEquals(5, uniqueIds.size());
    assertTrue(uniqueIds.contains(10));
    assertTrue(uniqueIds.contains(11));
    assertTrue(uniqueIds.contains(14));

    // Legacy Encounter conversion explicitly reports the 3-unique cap instead of silently truncating
    assertThrows(IllegalStateException.class, def::toEncounter);

    // <= 3 unique monsters converts cleanly to Encounter
    final EncounterLoader.EncounterDefinition small = new EncounterLoader.EncounterDefinition(
      "testmod:small_fight", 224, 50, 0, 1, new int[] {2, 3, 4, 5}, 65535, 255, 0, null,
      List.of(
        new Encounter.Monster(8, new Vector3f(0, 0, 0)),
        new Encounter.Monster(21, new Vector3f(100, 0, 100))
      )
    );
    final Encounter encounter = small.toEncounter();
    assertEquals(2, encounter.uniqueIds.size());
    assertEquals(224, encounter.musicIndex);

    // Validation catches bad definitions
    assertThrows(IllegalArgumentException.class, () -> new EncounterLoader.EncounterDefinition(
      " ", 224, 50, 0, 0, new int[] {0, 0, 0, 0}, 0, 0, 0, null,
      List.of(new Encounter.Monster(1, new Vector3f()))
    ));
    assertThrows(IllegalArgumentException.class, () -> new EncounterLoader.EncounterDefinition(
      "testmod:bad_cam", 224, 50, 0, 0, new int[] {0, 1, 2}, 0, 0, 0, null,
      List.of(new Encounter.Monster(1, new Vector3f()))
    ));
    assertThrows(IllegalArgumentException.class, () -> new EncounterLoader.EncounterDefinition(
      "testmod:nan_pos", 224, 50, 0, 0, new int[] {0, 1, 2, 3}, 0, 0, 0, null,
      List.of(new Encounter.Monster(1, new Vector3f(Float.NaN, 0, 0)))
    ));
  }

  // -------------------------------------------------------------------------
  // Tim header validation & 32-bit CLUT offset fix
  // -------------------------------------------------------------------------

  @Test
  void timValidatesHeadersAndReads32BitClutBlockSize() {
    assertThrows(IllegalArgumentException.class, () -> new Tim(null));
    assertThrows(IllegalArgumentException.class, () -> new Tim(new FileData(new byte[12])));

    final byte[] badMagic = new byte[0x20];
    writeIntLE(badMagic, 0x0, 0xdeadbeef);
    assertThrows(IllegalArgumentException.class, () -> new Tim(new FileData(badMagic)));

    // CLUT block larger than 65,535 bytes verifies readInt(0x8) replaces truncated readUShort(0x8)
    final int largeClutBlockSize = 0x10020; // > 0xffff
    final int imageBlockSize = 0x18;
    final byte[] largeTimBytes = new byte[0x08 + largeClutBlockSize + imageBlockSize];
    writeIntLE(largeTimBytes, 0x0, Tim.MAGIC);
    writeIntLE(largeTimBytes, 0x4, 0x8); // has CLUT
    writeIntLE(largeTimBytes, 0x8, largeClutBlockSize);
    writeIntLE(largeTimBytes, 0x08 + largeClutBlockSize, imageBlockSize);

    final Tim largeTim = new Tim(new FileData(largeTimBytes));
    assertEquals(largeClutBlockSize, largeTim.getImageDataOffset());
    assertEquals(largeClutBlockSize - 0x0c, largeTim.getClutData().size());
    assertEquals(imageBlockSize - 0x0c, largeTim.getImageData().size());

    // Out-of-bounds CLUT block size throws cleanly
    final byte[] badClutTim = new byte[0x24];
    writeIntLE(badClutTim, 0x0, Tim.MAGIC);
    writeIntLE(badClutTim, 0x4, 0x8);
    writeIntLE(badClutTim, 0x8, 0x50); // past end
    final Tim invalidClut = new Tim(new FileData(badClutTim));
    assertThrows(IllegalStateException.class, invalidClut::getImageDataOffset);
    assertThrows(IllegalStateException.class, invalidClut::getClutData);

    // Out-of-bounds image block size throws cleanly
    final byte[] badImgTim = new byte[0x20];
    writeIntLE(badImgTim, 0x0, Tim.MAGIC);
    writeIntLE(badImgTim, 0x4, 0x2); // no CLUT
    writeIntLE(badImgTim, 0x8, 0x100); // past end
    final Tim invalidImg = new Tim(new FileData(badImgTim));
    assertThrows(IllegalStateException.class, invalidImg::getImageData);
  }

  // -------------------------------------------------------------------------
  // CombatAssetManager
  // -------------------------------------------------------------------------

  @Test
  void combatAssetManagerCachesCommonTimsAndRejectsCancelledAsyncCompletions() {
    final CombatAssetManager assets = new CombatAssetManager();
    final AtomicInteger loadCalls = new AtomicInteger();
    final byte[] rawTim = new byte[0x20];
    writeIntLE(rawTim, 0x0, Tim.MAGIC);
    writeIntLE(rawTim, 0x4, 0x2);
    writeIntLE(rawTim, 0x8, 0x18);

    final Tim first = assets.getOrLoadTim("shadow.tim", () -> {
      loadCalls.incrementAndGet();
      return new Tim(new FileData(rawTim));
    });
    final Tim second = assets.getOrLoadTim("shadow.tim", () -> {
      loadCalls.incrementAndGet();
      return new Tim(new FileData(rawTim));
    });

    assertSame(first, second);
    assertEquals(1, loadCalls.get());

    final int token1 = assets.beginBattle();
    assets.allocateSlot("monster_0");
    assets.cancel();

    final AtomicBoolean callbackRan = new AtomicBoolean();
    assertFalse(assets.runIfCurrent(token1, () -> callbackRan.set(true)));
    assertFalse(assets.completeSlot(token1, "monster_0", new FileData(new byte[4])));
    assertFalse(callbackRan.get());

    final int token2 = assets.beginBattle();
    assertTrue(token2 != token1);
    assertFalse(assets.completeSlot(token1, "monster_0", new FileData(new byte[4])));
    assertTrue(assets.completeSlot(token2, "monster_0", new FileData(new byte[8])));
    assertEquals(CombatAssetManager.STATE_LOADED, assets.getSlot("monster_0").state_04);
    assertEquals(8, assets.getSlot("monster_0").data_00.size());
  }

  // -------------------------------------------------------------------------
  // Synthetic BPE encoder helpers
  // -------------------------------------------------------------------------

  private static byte[] encodeBpeBlock(final byte[] payload, final Map<Integer, int[]> pairs) {
    return encodeBpeBlock(payload, pairs, payload.length);
  }

  private static byte[] encodeBpeBlock(final byte[] payload, final Map<Integer, int[]> pairs, final int expandedLength) {
    final ByteArrayOutputStream out = new ByteArrayOutputStream();
    writeIntLE(out, expandedLength);

    // Emit adaptive dictionary entries in ascending key order
    int key = 0;
    for(final int targetKey : pairs.keySet().stream().sorted().toList()) {
      while(targetKey - key > 0x80) {
        out.write(0xff);
        key += 0x80;
        // Skip byte >= 0x80 always reads one entry at the target key when key < 0x100; emit a literal identity entry.
        out.write(key);
        key++;
      }

      final int skip = targetKey - key;
      if(skip > 0) {
        out.write(0x7f + skip);
        key += skip;
      } else {
        // Sequential run length 0 => read 1 entry at current key
        out.write(0);
      }

      final int[] pair = pairs.get(targetKey);
      out.write(pair[0]);
      out.write(pair[1]);
      key++;
    }

    // Finish dictionary cleanly when key < 256
    while(0x100 - key > 0x80) {
      out.write(0xff);
      key += 0x80;
      out.write(key);
      key++;
    }
    if(key < 0x100) {
      out.write(0x7f + (0x100 - key));
    }

    out.writeBytes(payload);

    // Word-align block end
    while((out.size() & 3) != 0) {
      out.write(0);
    }

    return out.toByteArray();
  }

  private static byte[] buildBpeArchive(final int totalDecompressedSize, final byte[]... blocks) {
    final ByteArrayOutputStream out = new ByteArrayOutputStream();
    writeIntLE(out, totalDecompressedSize);
    writeIntLE(out, 0x1a455042); // "BPE\u001a" little-endian
    for(final byte[] block : blocks) {
      out.writeBytes(block);
    }
    writeIntLE(out, 0); // terminator block
    return out.toByteArray();
  }

  private static void writeIntLE(final byte[] data, final int offset, final int value) {
    data[offset] = (byte)value;
    data[offset + 1] = (byte)(value >>> 8);
    data[offset + 2] = (byte)(value >>> 16);
    data[offset + 3] = (byte)(value >>> 24);
  }

  private static void writeIntLE(final ByteArrayOutputStream out, final int value) {
    out.write(value & 0xff);
    out.write((value >>> 8) & 0xff);
    out.write((value >>> 16) & 0xff);
    out.write((value >>> 24) & 0xff);
  }
}
