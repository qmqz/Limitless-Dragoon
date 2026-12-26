package legend.game.saves;

import legend.core.IoHelper;
import legend.game.modding.coremod.CoreMod;
import legend.game.unpacker.FileData;
import org.apache.commons.io.FileUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.legendofdragoon.modloader.registries.Registry;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

public final class Campaign {
  private static final Logger LOGGER = LogManager.getFormatterLogger(Campaign.class);

  private final SaveManager manager;
  public final ConfigCollection config = new ConfigCollection();
  public final Path path;
  public final String name;
  public final SavedGame latestSave;
  /** Why the newest save could not be loaded */
  @Nullable
  public Throwable saveError;

  public static Campaign load(final SaveManager manager, final Path path) {
    return new Campaign(manager, path);
  }

  /** Package-private overload allowing headless tests to avoid initializing {@code GameEngine}. */
  static Campaign load(final SaveManager manager, final Path path, final Registry<ConfigEntry<?>> configRegistry, @Nullable final ConfigEntry<String> campaignNameEntry) {
    return new Campaign(manager, path, configRegistry, campaignNameEntry);
  }

  public static Campaign create(final SaveManager manager, final String name) {
    return new Campaign(manager, name);
  }

  private Campaign(final SaveManager manager, final Path path) {
    this.manager = manager;
    this.path = path;
    this.latestSave = this.loadFirstValidSave();
    ConfigStorage.loadConfig(this.config, ConfigStorageLocation.CAMPAIGN, this.path.resolve("campaign_config.dcnf"));
    final String campaignName = this.config.getConfig(CoreMod.CAMPAIGN_NAME.get());

    if(campaignName != null && !campaignName.isBlank()) {
      this.name = campaignName;
    } else {
      this.name = path.getFileName().toString();
    }
  }

  private Campaign(final SaveManager manager, final Path path, final Registry<ConfigEntry<?>> configRegistry, @Nullable final ConfigEntry<String> campaignNameEntry) {
    this.manager = manager;
    this.path = path;
    this.latestSave = this.loadFirstValidSave();
    ConfigStorage.loadConfig(this.config, ConfigStorageLocation.CAMPAIGN, this.path.resolve("campaign_config.dcnf"), configRegistry, false);
    final String campaignName = campaignNameEntry != null ? this.config.getConfig(campaignNameEntry) : "";

    if(campaignName != null && !campaignName.isBlank()) {
      this.name = campaignName;
    } else {
      this.name = path.getFileName().toString();
    }
  }

  private Campaign(final SaveManager manager, final String name) {
    this.manager = manager;
    this.path = manager.resolve(IoHelper.slugName(name));
    this.name = name;
    this.latestSave = null;
    this.config.setConfig(CoreMod.CAMPAIGN_NAME.get(), name);
  }

  public void loadConfigInto(final ConfigCollection config) {
    config.copyConfigFrom(this.config);
  }

  public boolean exists() {
    return Files.exists(this.path);
  }

  public boolean hasSave() {
    return this.latestSave != null;
  }

  public boolean saveExists(final String saveName) {
    final String stem = IoHelper.slugName(saveName);
    return Files.exists(this.path.resolve((stem.isBlank() ? "save" : stem) + ".dsav"));
  }

  private Path resolveSavePath(final String saveName) {
    if(saveName == null || saveName.isBlank()) {
      throw new IllegalArgumentException("Save name must not be blank");
    }

    if(saveName.indexOf('/') >= 0 || saveName.indexOf('\\') >= 0 || saveName.indexOf(':') >= 0 || saveName.indexOf('\0') >= 0) {
      throw new IllegalArgumentException("Invalid save name: " + saveName);
    }

    final Path campaignDir = this.path.toAbsolutePath().normalize();
    final Path resolved = campaignDir.resolve(saveName + ".dsav").normalize();
    if(!campaignDir.equals(resolved.getParent())) {
      throw new IllegalArgumentException("Save path escapes campaign directory: " + saveName);
    }

    return resolved;
  }

  public void deleteSave(final String saveName) throws IOException {
    Files.deleteIfExists(this.resolveSavePath(saveName));
  }

  public void delete() throws IOException {
    FileUtils.deleteDirectory(this.path.toFile());
  }

  private SavedGame loadFirstValidSave() {
    if(!this.exists()) {
      return null;
    }

    try(final Stream<Path> children = IoHelper.childrenSortedByDate(this.path, SaveManager.SAVE_MATCHER)) {
      return children
        .map(Path::getFileName)
        .map(Path::toString)
        .map(s -> {
          final int dotIndex = s.lastIndexOf('.');
          return dotIndex >= 0 ? s.substring(0, dotIndex) : s;
        })
        .map(filename -> {
          try {
            return this.loadGame(filename);
          } catch(final InvalidSaveException e) {
            LOGGER.info("Failed to load save", e);
            if(this.saveError == null) {
              this.saveError = e;
            }
            return null;
          }
        })
        .filter(save -> save != null && save.isValid())
        .findFirst()
        .orElse(null);
    } catch(final Throwable e) {
      LOGGER.info("Failed to load save", e);
      return null;
    }
  }

  public boolean hasSaves() {
    if(!Files.isDirectory(this.path)) {
      return false;
    }

    try(final Stream<Path> children = Files.list(this.path)) {
      return children.anyMatch(child -> !Files.isDirectory(child) && child.getFileName() != null && SaveManager.SAVE_MATCHER.matches(child.getFileName()));
    } catch(final IOException e) {
      return false;
    }
  }

  public List<CompletableFuture<SavedGame>> loadAllSaves() {
    final List<CompletableFuture<SavedGame>> saves = new ArrayList<>();

    for(final Path child : this.getSaves()) {
      final String filename = child.getFileName().toString();
      final String name = filename.substring(0, filename.lastIndexOf('.'));

      saves.add(new CompletableFuture<SavedGame>().completeAsync(() -> {
        try {
          return this.loadGame(name);
        } catch(final InvalidSaveException e) {
          LOGGER.warn("Failed to load save " + filename, e);
          return new InvalidSavedGame(this, name, e);
        }
      }));
    }

    return saves;
  }

  public SavedGame loadGame(final String filename) throws InvalidSaveException {
    final Path file = this.path.resolve(filename + ".dsav");

    if(!Files.exists(file)) {
      throw new InvalidSaveException("No saved game " + filename);
    }

    final FileData data;
    try {
      data = new FileData(Files.readAllBytes(file));
      return this.manager.loadData(this, filename, data);
    } catch(final Throwable e) {
      throw new InvalidSaveException("Failed to load saved game " + filename, e);
    }
  }

  private List<Path> getSaves() {
    final Path campaignPath = this.path;

    try {
      Files.createDirectories(campaignPath);
    } catch(final IOException e) {
      throw new RuntimeException(e);
    }

    try(final Stream<Path> children = IoHelper.childrenSortedByDate(campaignPath, SaveManager.SAVE_MATCHER)) {
      return children
        .map(Path::getFileName)
        .toList();
    } catch(final IOException e) {
      throw new RuntimeException(e);
    }
  }
}
