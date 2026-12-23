package legend.game.modding;

import legend.game.modding.coremod.CoreMod;
import legend.game.saves.BoolConfigEntry;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigEntry;
import legend.game.saves.ConfigRegistryEvent;
import org.junit.jupiter.api.Test;
import org.legendofdragoon.modloader.registries.MutableRegistry;
import org.legendofdragoon.modloader.registries.RegistryDelegate;
import org.legendofdragoon.modloader.registries.RegistryId;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldEffectOptionsTest {
  private static final List<RegistryDelegate<BoolConfigEntry>> SWITCHES = List.of(
    CoreMod.GLOW_CONFIG,
    CoreMod.COLOURS_CONFIG,
    CoreMod.SMOOTH_EDGES_CONFIG,
    CoreMod.SHARPEN_CONFIG,
    CoreMod.FILM_LOOK_CONFIG,
    CoreMod.PLAYSTATION_LOOK_CONFIG
  );

  private static final List<RegistryDelegate<? extends ConfigEntry<?>>> SLIDERS = List.of(
    CoreMod.GLOW_STRENGTH_CONFIG,
    CoreMod.COLOURS_STRENGTH_CONFIG,
    CoreMod.SHARPEN_STRENGTH_CONFIG,
    CoreMod.FILM_LOOK_GRAIN_CONFIG,
    CoreMod.FILM_LOOK_CORNERS_CONFIG,
    CoreMod.PLAYSTATION_LOOK_LINES_CONFIG
  );

  @Test
  void worldEffectsAreOffByDefault() {
    // Neither delegates nor real registries work until mods are booted, so collect the options that the mod registers
    final Map<RegistryId, ConfigEntry<?>> options = new HashMap<>();
    CoreMod.registerConfig(new ConfigRegistryEvent(new MutableRegistry<>(new RegistryId("test", "config")) {
      @Override
      public ConfigEntry<?> register(final RegistryId id, final ConfigEntry<?> entry) {
        options.put(id, entry);
        return entry;
      }
    }));

    for(final RegistryDelegate<BoolConfigEntry> delegate : SWITCHES) {
      final BoolConfigEntry entry = assertInstanceOf(BoolConfigEntry.class, options.get(delegate.getId()), delegate.toString());
      assertEquals(ConfigCategory.POSTPROCESSING, entry.category, delegate.toString());
      assertFalse(entry.getDefaultValue(), delegate.toString());
    }
  }

  @Test
  void worldEffectOptionsAreTranslated() throws IOException {
    final List<RegistryDelegate<? extends ConfigEntry<?>>> options = new ArrayList<>(SWITCHES);
    options.addAll(SLIDERS);

    final List<String> missing = new ArrayList<>();

    for(final String language : List.of("en", "it", "pt_BR")) {
      final Properties lang = new Properties();
      try(final Reader reader = new InputStreamReader(Objects.requireNonNull(this.getClass().getResourceAsStream("/lod_core/lang/" + language + ".lang")), StandardCharsets.UTF_8)) {
        lang.load(reader);
      }

      for(final RegistryDelegate<? extends ConfigEntry<?>> option : options) {
        for(final String suffix : List.of("label", "help")) {
          final String key = option.getId().modId() + ".config." + option.getId().entryId() + '.' + suffix;
          final String text = lang.getProperty(key);

          if(text == null || text.isBlank()) {
            missing.add(language + ' ' + key);
          } else {
            assertFalse(text.formatted().isBlank(), key); // Throws if a % isn't escaped
          }
        }
      }
    }

    assertTrue(missing.isEmpty(), "Missing translations: " + missing);
  }
}
