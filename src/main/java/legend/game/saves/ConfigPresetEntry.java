package legend.game.saves;

import legend.core.IoHelper;
import legend.core.lang.I18nText;
import legend.core.lang.TextComponent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.annotation.Nullable;
import java.nio.file.Path;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

public class ConfigPresetEntry {
  private static final Logger LOGGER = LogManager.getFormatterLogger(ConfigPresetEntry.class);

  public final Path path;
  /** The name to use while this preset is still loading */
  private final TextComponent temporaryName;
  private final CompletableFuture<ConfigPreset> resolver;
  public final boolean editable;

  public ConfigPresetEntry(@Nullable final Path path, final TextComponent temporaryName, final CompletableFuture<ConfigPreset> resolver, final boolean editable) {
    this.path = path;
    this.temporaryName = temporaryName;
    this.resolver = resolver;
    this.editable = editable;
  }

  public TextComponent getName() {
    if(this.resolver.isDone() && !this.resolver.isCompletedExceptionally()) {
      final ConfigPreset preset = this.resolver.getNow(null);
      if(preset != null) return preset.name;
    }

    return this.temporaryName;
  }

  /** Built-in display names change with the selected language. */
  public String selectionKey() {
    if(!this.editable && this.temporaryName instanceof I18nText translated) {
      return "builtin:" + translated.getTranslationKey();
    }
    return IoHelper.slugName(this.getName().get());
  }

  public boolean matchesSelection(final String key) {
    // Older config.conf files stored the localized name's slug.
    return this.selectionKey().equals(key) || !this.editable && IoHelper.slugName(this.getName().get()).equals(key);
  }

  public @Nullable ConfigPreset getPreset() {
    try {
      return this.resolver.get();
    } catch(final InterruptedException e) {
      Thread.currentThread().interrupt();
      LOGGER.warn("Interrupted while loading preset " + this.temporaryName, e);
    } catch(final ExecutionException | CancellationException e) {
      LOGGER.warn("Failed to load preset " + this.temporaryName, e);
    }

    return null;
  }
}
