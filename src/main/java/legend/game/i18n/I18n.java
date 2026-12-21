package legend.game.i18n;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.legendofdragoon.modloader.registries.RegistryDelegate;
import org.legendofdragoon.modloader.registries.RegistryEntry;

import java.util.IllegalFormatException;

import static legend.core.GameEngine.LANG;

public final class I18n {
  private I18n() { }

  private static final Logger LOGGER = LogManager.getFormatterLogger(I18n.class);

  public static String translate(final String key) {
    return translateImpl(key, false, null);
  }

  public static String translate(final String key, final Object... args) {
    return translateImpl(key, true, args);
  }

  public static String translate(final RegistryEntry key) {
    return translate(key.getTranslationKey());
  }

  public static String translate(final RegistryEntry key, final Object... args) {
    return translate(key.getTranslationKey(), args);
  }

  public static String translate(final RegistryDelegate<?> key) {
    return translate(key.getTranslationKey());
  }

  public static String translate(final RegistryDelegate<?> key, final Object... args) {
    return translate(key.getTranslationKey(), args);
  }

  private static String translateImpl(final String key, final boolean formatted, final Object[] args) {
    try {
      return formatted ? LANG.getTranslation(key, args) : LANG.getTranslation(key);
    } catch(final IllegalFormatException e) {
      LOGGER.error("Invalid String.format string %s", key, e);
      return key;
    }
  }
}
