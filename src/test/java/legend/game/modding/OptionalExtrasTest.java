package legend.game.modding;

import legend.game.saves.BoolConfigEntry;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigEntry;
import legend.game.inventory.IconSet;
import legend.game.inventory.IconSetConfigEntry;
import legend.game.inventory.ItemGroupSortMode;
import legend.game.inventory.ItemGroupSortModeConfigEntry;
import legend.game.modding.coremod.config.DabasMenuConfig;
import legend.game.modding.coremod.config.EncounterRateConfigEntry;
import legend.game.modding.coremod.config.QuickTextMode;
import legend.game.modding.coremod.config.QuickTextModeConfigEntry;
import legend.game.modding.coremod.config.RunByDefaultConfig;
import legend.game.modding.coremod.config.SaveAnywhereConfig;
import legend.game.modding.coremod.config.SecondaryCharacterXpMultiplierConfigEntry;
import legend.game.modding.coremod.config.UnlockPartyConfig;
import legend.game.modding.coremod.config.ElementIconConfig;
import legend.game.modding.coremod.config.EquipEffectsInDragoonConfig;
import legend.game.submap.EncounterRateMode;
import legend.lodmod.config.ExtendedDragoonActionsConfig;
import legend.turnorder.ShowTurnOrderConfig;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OptionalExtrasTest {
  @Test
  void extrasAreOffByDefault() {
    for(final BoolConfigEntry entry : List.of(new ShowTurnOrderConfig(), new ElementIconConfig(), new SaveAnywhereConfig(), new DabasMenuConfig(), new UnlockPartyConfig(), new EquipEffectsInDragoonConfig(), new ExtendedDragoonActionsConfig())) {
      assertEquals(ConfigCategory.EXTRAS, entry.category, entry.getClass().getSimpleName());
      assertFalse(entry.getDefaultValue(), entry.getClass().getSimpleName());
    }
  }

  @Test
  void otherGameplayDefaultsMatchTheOriginalGame() {
    assertFalse(new RunByDefaultConfig().getDefaultValue());
    assertDefault(QuickTextMode.HOLD, new QuickTextModeConfigEntry());
    assertDefault(EncounterRateMode.RETAIL, new EncounterRateConfigEntry());
    assertDefault(0.5f, new SecondaryCharacterXpMultiplierConfigEntry());
    assertDefault(IconSet.RETAIL, new IconSetConfigEntry());
    assertDefault(ItemGroupSortMode.RETAIL, new ItemGroupSortModeConfigEntry());
  }

  private static void assertDefault(final Object expected, final ConfigEntry<?> entry) {
    assertEquals(expected, entry.getDefaultValue());
  }

  @Test
  void retailEncounterRateKeepsTheSignedDistance() {
    assertEquals(-20.0f, EncounterRateMode.RETAIL.getDistance(-10.0f, -10.0f));
    assertEquals(0.0f, EncounterRateMode.RETAIL.getDistance(10.0f, -10.0f));
    assertEquals(20.0f, EncounterRateMode.AVERAGE.getDistance(-10.0f, -10.0f));
    assertEquals(20.0f, EncounterRateMode.INTENDED.getDistance(10.0f, -10.0f));
  }

  @Test
  void everyOptionHasAValidTooltip() throws IOException {
    final List<String> missing = new ArrayList<>();

    for(final String modId : List.of("lod_core", "lod", "turn_order")) {
      final Properties lang = new Properties();
      try(final Reader reader = new InputStreamReader(Objects.requireNonNull(this.getClass().getResourceAsStream('/' + modId + "/lang/en.lang")), StandardCharsets.UTF_8)) {
        lang.load(reader);
      }

      for(final String key : lang.stringPropertyNames()) {
        if(key.startsWith(modId + ".config.") && !key.contains(".category.") && key.endsWith(".label")) {
          final String help = lang.getProperty(key.substring(0, key.length() - ".label".length()) + ".help");

          if(help == null || help.isBlank()) {
            missing.add(key);
          } else {
            assertFalse(help.formatted().isBlank(), key); // Throws if a % isn't escaped
          }
        }
      }
    }

    assertTrue(missing.isEmpty(), "Options without a tooltip: " + missing);
  }
}
