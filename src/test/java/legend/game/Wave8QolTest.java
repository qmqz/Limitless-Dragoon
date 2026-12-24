package legend.game;

import legend.core.GameEngine;
import legend.core.platform.input.AxisInputActivation;
import legend.core.platform.input.ButtonInputActivation;
import legend.core.platform.input.InputActivation;
import legend.core.platform.input.InputAxis;
import legend.core.platform.input.InputAxisDirection;
import legend.core.platform.input.InputButton;
import legend.core.platform.input.InputKey;
import legend.core.platform.input.KeyInputActivation;
import legend.core.platform.input.ScancodeInputActivation;
import legend.game.combat.Battle;
import legend.game.combat.effects.AdditionOverlaysEffect44;
import legend.game.combat.effects.AdditionOverlaysEffect44.AutoAdditionPreset;
import legend.game.combat.effects.AdditionOverlaysEffect44.TimingFeedback;
import legend.game.combat.effects.AdditionOverlaysEffect44.TimingGrade;
import legend.game.combat.ui.BattleHud;
import legend.game.combat.ui.BattleHud.BattleItemSortMode;
import legend.game.i18n.I18n;
import legend.game.inventory.screens.KeybindsScreen;
import legend.game.inventory.screens.KeybindsScreen.BindingSection;
import legend.game.inventory.screens.SaveGameScreen;
import legend.game.submap.SMap;
import legend.game.submap.SMap.DialogueLogBuffer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Wave8QolTest {
  private static final Pattern FORMAT_SPEC = Pattern.compile("%(?:\\d+\\$)?[-#+ 0,(]*(?:\\d+)?(?:\\.\\d+)?[a-zA-Z%]");

  @Test
  void combatTurboClampsCyclesAndAutoThrottlesDuringAdditions() {
    assertEquals(1, Battle.clampCombatTurbo(-5));
    assertEquals(1, Battle.clampCombatTurbo(0));
    assertEquals(3, Battle.clampCombatTurbo(3));
    assertEquals(4, Battle.clampCombatTurbo(9));

    assertEquals(4, Battle.resolveCombatTickMultiplier(4, false));
    assertEquals(4, Battle.resolveCombatTickMultiplier(9, false));
    assertEquals(1, Battle.resolveCombatTickMultiplier(4, true));
    assertEquals(1, Battle.resolveCombatTickMultiplier(2, true));

    final int original = Battle.getCombatTurboMultiplier();
    try {
      Battle.setCombatTurboMultiplier(1);
      assertEquals(2, Battle.cycleCombatTurboMultiplier());
      assertEquals(3, Battle.cycleCombatTurboMultiplier());
      assertEquals(4, Battle.cycleCombatTurboMultiplier());
      assertEquals(1, Battle.cycleCombatTurboMultiplier());
    } finally {
      Battle.setCombatTurboMultiplier(original);
    }
  }

  @Test
  void additionTimingFeedbackAndAutoAdditionPresetsBehaveCorrectly() {
    final TimingFeedback earlyOutside = AdditionOverlaysEffect44.evaluateTimingFeedback(7, 10, 18, false);
    assertEquals(TimingGrade.EARLY, earlyOutside.grade());
    assertEquals(-3, earlyOutside.frameDelta());
    assertTrue(earlyOutside.label().startsWith("Early"));

    final TimingFeedback earlyInside = AdditionOverlaysEffect44.evaluateTimingFeedback(11, 10, 18, false);
    assertEquals(TimingGrade.EARLY, earlyInside.grade());
    assertEquals(-3, earlyInside.frameDelta());

    final TimingFeedback perfectExact = AdditionOverlaysEffect44.evaluateTimingFeedback(14, 10, 18, false);
    assertEquals(TimingGrade.PERFECT, perfectExact.grade());
    assertEquals(0, perfectExact.frameDelta());
    assertEquals("Perfect (0f)", perfectExact.label());

    final TimingFeedback perfectMargin = AdditionOverlaysEffect44.evaluateTimingFeedback(15, 10, 18, false);
    assertEquals(TimingGrade.PERFECT, perfectMargin.grade());
    assertEquals(1, perfectMargin.frameDelta());

    final TimingFeedback lateInside = AdditionOverlaysEffect44.evaluateTimingFeedback(17, 10, 18, false);
    assertEquals(TimingGrade.LATE, lateInside.grade());
    assertEquals(3, lateInside.frameDelta());

    final TimingFeedback lateOutside = AdditionOverlaysEffect44.evaluateTimingFeedback(21, 10, 18, false);
    assertEquals(TimingGrade.LATE, lateOutside.grade());
    assertEquals(3, lateOutside.frameDelta());
    assertTrue(lateOutside.label().startsWith("Late"));

    final TimingFeedback wrong = AdditionOverlaysEffect44.evaluateTimingFeedback(14, 10, 18, true);
    assertEquals(TimingGrade.WRONG_BUTTON, wrong.grade());

    assertEquals(0, AdditionOverlaysEffect44.resolveEffectiveAutoCompleteType(0, AutoAdditionPreset.OFF));
    assertEquals(2, AdditionOverlaysEffect44.resolveEffectiveAutoCompleteType(2, AutoAdditionPreset.OFF));
    assertEquals(2, AdditionOverlaysEffect44.resolveEffectiveAutoCompleteType(0, AutoAdditionPreset.AUTO_NORMAL));
    assertEquals(2, AdditionOverlaysEffect44.resolveEffectiveAutoCompleteType(0, AutoAdditionPreset.AUTO_ALL_AND_COUNTERS));

    assertFalse(AdditionOverlaysEffect44.shouldAutoCompleteHit(0, false, AutoAdditionPreset.OFF));
    assertTrue(AdditionOverlaysEffect44.shouldAutoCompleteHit(2, false, AutoAdditionPreset.OFF));
    assertTrue(AdditionOverlaysEffect44.shouldAutoCompleteHit(2, false, AutoAdditionPreset.AUTO_NORMAL));
    assertFalse(AdditionOverlaysEffect44.shouldAutoCompleteHit(2, true, AutoAdditionPreset.AUTO_NORMAL));
    assertTrue(AdditionOverlaysEffect44.shouldAutoCompleteHit(2, true, AutoAdditionPreset.AUTO_ALL_AND_COUNTERS));
  }

  @Test
  void battleItemWrapAroundSortingAndEnemyInfoFormattingWork() throws IOException {
    GameEngine.addLangOverrides(parseLangFile(Path.of("src/main/resources/lod/lang/en.lang")));

    assertEquals(0, BattleHud.wrapBattleListIndex(0, -1, 0));
    assertEquals(4, BattleHud.wrapBattleListIndex(0, -1, 5));
    assertEquals(0, BattleHud.wrapBattleListIndex(4, 1, 5));
    assertEquals(2, BattleHud.wrapBattleListIndex(0, 7, 5));

    record FakeItem(String name, String category, int qty) { }
    final List<FakeItem> items = List.of(
      new FakeItem("Spark Net", "Attack", 2),
      new FakeItem("Angel's Prayer", "Recovery", 1),
      new FakeItem("Healing Potion", "Recovery", 5),
      new FakeItem("Burn Out", "Attack", 3)
    );

    final List<String> alpha = BattleHud.sortBattleItems(items, BattleItemSortMode.ALPHABETICAL, FakeItem::name, FakeItem::category, FakeItem::qty)
      .stream().map(FakeItem::name).toList();
    assertEquals(List.of("Angel's Prayer", "Burn Out", "Healing Potion", "Spark Net"), alpha);

    final List<String> byCat = BattleHud.sortBattleItems(items, BattleItemSortMode.CATEGORY, FakeItem::name, FakeItem::category, FakeItem::qty)
      .stream().map(FakeItem::name).toList();
    assertEquals(List.of("Burn Out", "Spark Net", "Angel's Prayer", "Healing Potion"), byCat);

    final List<String> byQty = BattleHud.sortBattleItems(items, BattleItemSortMode.QUANTITY_DESC, FakeItem::name, FakeItem::category, FakeItem::qty)
      .stream().map(FakeItem::name).toList();
    assertEquals(List.of("Healing Potion", "Burn Out", "Spark Net", "Angel's Prayer"), byQty);

    final List<String> info = BattleHud.formatEnemyInfoLines(
      "Commander", 75, 200, "fire", List.of("water"), List.of("fire"), List.of("Phys"), List.of("Healing Potion (20%)")
    );
    assertEquals("Commander [fire]", info.get(0));
    assertEquals("HP: 75/200 (38%)", info.get(1));
    assertEquals("Weak: water", info.get(2));
    assertEquals("Resist: fire", info.get(3));
    assertEquals("Immune: Phys", info.get(4));
    assertEquals("Drops: Healing Potion (20%)", info.get(5));
  }

  @Test
  void encounterRateMultiplierAndBoatRockingAccessibilityClampProperly() {
    assertEquals(0.0f, SMap.clampEncounterRateMultiplier(-1.0f));
    assertEquals(5.0f, SMap.clampEncounterRateMultiplier(10.0f));
    assertEquals(1.0f, SMap.clampEncounterRateMultiplier(Float.NaN));
    assertEquals(2.5f, SMap.clampEncounterRateMultiplier(2.5f));

    assertEquals(0.0f, SMap.effectiveEncounterRateMultiplier(true, 0.0f));
    assertEquals(0.0f, SMap.effectiveEncounterRateMultiplier(false, 3.0f));
    assertEquals(3.5f, SMap.effectiveEncounterRateMultiplier(true, 3.5f));
    assertEquals(5.0f, SMap.effectiveEncounterRateMultiplier(true, 99.0f));

    assertEquals(0.0f, SMap.applyBoatRockingOffset(0.25f, true));
    assertEquals(0.25f, SMap.applyBoatRockingOffset(0.25f, false));
  }

  @Test
  void saveSlugificationRejectsTraversalAndRenameMovesAtomically(@TempDir final Path tempDir) throws IOException {
    assertEquals("seles_disc_1", SaveGameScreen.slugifySaveName("  Seles - Disc 1!  "));
    assertEquals("darts_save", SaveGameScreen.slugifySaveName("Dart's Save"));
    assertThrows(IllegalArgumentException.class, () -> SaveGameScreen.slugifySaveName(null));
    assertThrows(IllegalArgumentException.class, () -> SaveGameScreen.slugifySaveName("   "));
    assertThrows(IllegalArgumentException.class, () -> SaveGameScreen.slugifySaveName("../escape"));
    assertThrows(IllegalArgumentException.class, () -> SaveGameScreen.slugifySaveName("sub/dir"));
    assertThrows(IllegalArgumentException.class, () -> SaveGameScreen.slugifySaveName("sub\\dir"));
    assertThrows(IllegalArgumentException.class, () -> SaveGameScreen.slugifySaveName("C:drive"));
    assertThrows(IllegalArgumentException.class, () -> SaveGameScreen.slugifySaveName("bad\0name"));

    final Path source = tempDir.resolve("old_slot.dsav");
    final Path collision = tempDir.resolve("taken_slot.dsav");
    Files.writeString(source, "save-payload");
    Files.writeString(collision, "existing-payload");

    assertThrows(FileAlreadyExistsException.class, () -> SaveGameScreen.renameSaveFile(tempDir, "old_slot", "Taken Slot"));
    assertThrows(IllegalArgumentException.class, () -> SaveGameScreen.renameSaveFile(tempDir, "../evil", "Clean"));

    final Path renamed = SaveGameScreen.renameSaveFile(tempDir, "old_slot", "New Boss Slot");
    assertEquals(tempDir.resolve("new_boss_slot.dsav").toAbsolutePath().normalize(), renamed);
    assertFalse(Files.exists(source));
    assertEquals("save-payload", Files.readString(renamed));
  }

  @Test
  void dialogueLogRingBufferCapsAtMaxAndPreservesOrder() {
    assertEquals(100, SMap.MAX_DIALOGUE_LOG);
    final DialogueLogBuffer buffer = new DialogueLogBuffer(SMap.MAX_DIALOGUE_LOG);
    buffer.add(null);
    buffer.add("   ");
    for(int i = 1; i <= 125; i++) {
      buffer.add("Line " + i);
    }

    final List<String> entries = buffer.getEntries();
    assertEquals(100, entries.size());
    assertEquals("Line 26", entries.getFirst());
    assertEquals("Line 125", entries.getLast());

    buffer.clear();
    assertEquals(0, buffer.size());

    assertEquals(1, SMap.clampCutsceneFastForward(0));
    assertEquals(4, SMap.clampCutsceneFastForward(10));
    assertEquals(1, SMap.resolveEffectiveFastForwardMultiplier(false, 4));
    assertEquals(3, SMap.resolveEffectiveFastForwardMultiplier(true, 3));
  }

  @Test
  void keybindsSectionFilteringAndLocaleNormalizationWork() {
    final List<InputActivation> mixed = List.of(
      new KeyInputActivation(InputKey.RETURN),
      new ScancodeInputActivation(InputKey.W),
      new ButtonInputActivation(InputButton.A),
      new AxisInputActivation(InputAxis.LEFT_Y, InputAxisDirection.NEGATIVE)
    );

    assertEquals(4, KeybindsScreen.filterActivations(mixed, BindingSection.ALL).size());
    assertEquals(2, KeybindsScreen.filterActivations(mixed, BindingSection.KEYBOARD).size());
    assertEquals(2, KeybindsScreen.filterActivations(mixed, BindingSection.CONTROLLER).size());

    assertEquals(Locale.ITALIAN, I18n.normalizeLocale("it"));
    assertEquals("it", I18n.toLangFileCode(I18n.normalizeLocale("it")));
    assertEquals("pt_BR", I18n.toLangFileCode(I18n.normalizeLocale("pt-br")));
    assertEquals("en", I18n.toLangFileCode(I18n.normalizeLocale(null)));

    final List<Locale> discovered = I18n.discoverSupportedLocales(Path.of("src/main/resources/lod_core/lang"));
    assertTrue(discovered.stream().map(I18n::toLangFileCode).toList().containsAll(List.of("en", "it", "pt_BR")));
  }

  @Test
  void communityTranslationsMatchEveryEnglishKeyAndFormatSpecifier() throws IOException {
    final List<String[]> pairs = List.of(
      new String[] {"src/main/resources/lod/lang/en.lang", "src/main/resources/lod/lang/it.lang"},
      new String[] {"src/main/resources/lod/lang/en.lang", "src/main/resources/lod/lang/pt_BR.lang"},
      new String[] {"src/main/resources/lod_core/lang/en.lang", "src/main/resources/lod_core/lang/it.lang"},
      new String[] {"src/main/resources/lod_core/lang/en.lang", "src/main/resources/lod_core/lang/pt_BR.lang"},
      new String[] {"src/main/resources/turn_order/lang/en.lang", "src/main/resources/turn_order/lang/it.lang"},
      new String[] {"src/main/resources/turn_order/lang/en.lang", "src/main/resources/turn_order/lang/pt_BR.lang"},
      new String[] {"lang/unpacker.en.lang", "lang/unpacker.it.lang"},
      new String[] {"lang/unpacker.en.lang", "lang/unpacker.pt_BR.lang"},
      new String[] {"src/main/resources/lod/lang/en.lang", "src/main/resources/lod/lang/es.lang"},
      new String[] {"src/main/resources/lod_core/lang/en.lang", "src/main/resources/lod_core/lang/es.lang"},
      new String[] {"src/main/resources/turn_order/lang/en.lang", "src/main/resources/turn_order/lang/es.lang"},
      new String[] {"lang/unpacker.en.lang", "lang/unpacker.es.lang"}
    );

    for(final String[] pair : pairs) {
      final Path enPath = Path.of(pair[0]);
      final Path trPath = Path.of(pair[1]);
      assertTrue(Files.exists(trPath), "Missing translation file: " + trPath);

      final Map<String, String> enMap = parseLangFile(enPath);
      final Map<String, String> trMap = parseLangFile(trPath);

      if(trPath.endsWith(Path.of("lod", "lang", "es.lang"))) {
        // Names of items and so on come from the Spanish discs, so they must not be in our own file
        enMap.keySet().removeIf(key -> RETAIL_NAME.matcher(key).matches() && !trMap.containsKey(key));
      }

      assertEquals(enMap.keySet(), trMap.keySet(), "Key mismatch between " + enPath + " and " + trPath);
      for(final var entry : enMap.entrySet()) {
        final String key = entry.getKey();
        final List<String> enSpecs = extractFormatSpecs(entry.getValue());
        final List<String> trSpecs = extractFormatSpecs(trMap.get(key));
        assertEquals(enSpecs, trSpecs, "Format specifier mismatch for key '" + key + "' in " + trPath);
      }

      if(enMap.containsKey("unpacker.made_by_humans")) {
        assertEquals(enMap.get("unpacker.made_by_humans"), trMap.get("unpacker.made_by_humans"), "unpacker.made_by_humans must match verbatim in " + trPath);
      }
    }
  }

  private static final Pattern RETAIL_NAME = Pattern.compile("^lod\\.(?:equipment|items|goods|additions)\\..+");

  private static Map<String, String> parseLangFile(final Path path) throws IOException {
    final Map<String, String> map = new LinkedHashMap<>();
    for(final String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
      if(line.isBlank() || line.stripLeading().startsWith("#")) {
        continue;
      }

      final int eq = line.indexOf('=');
      if(eq <= 0) {
        continue;
      }

      map.put(line.substring(0, eq).trim(), line.substring(eq + 1));
    }
    return map;
  }

  private static List<String> extractFormatSpecs(final String value) {
    final List<String> specs = new ArrayList<>();
    final Matcher matcher = FORMAT_SPEC.matcher(value);
    while(matcher.find()) {
      specs.add(matcher.group());
    }
    return specs;
  }
}
