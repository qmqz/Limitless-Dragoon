package legend.game.saves;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import legend.core.GameEngine;
import legend.core.IoHelper;
import legend.core.Latch;
import legend.core.memory.types.IntRef;
import legend.core.platform.input.InputBindings;
import legend.game.EngineState;
import legend.game.EngineStateType;
import legend.game.i18n.DiscLanguage;
import legend.game.i18n.I18n;
import legend.game.inventory.EquipmentTypes;
import legend.game.inventory.WhichMenu;
import legend.game.modding.coremod.CoreMod;
import legend.game.modding.events.gamestate.GameLoadedEvent;
import legend.game.types.GameState52c;
import legend.game.types.LodString;
import legend.game.unpacker.ExpandableFileData;
import legend.game.unpacker.FileData;
import legend.game.unpacker.Loader;
import legend.lodmod.LodEngineStateTypes;
import legend.lodmod.LodMod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static legend.core.GameEngine.CONFIG;
import static legend.core.GameEngine.EVENTS;
import static legend.core.GameEngine.REGISTRIES;
import static legend.core.GameEngine.bootMods;
import static legend.core.GameEngine.bootRegistries;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.EngineStates.engineStateData;
import static legend.game.Menus.whichMenu_800bdc38;
import static legend.game.SItem.chapterNames_80114248;
import static legend.game.SItem.submapNames_8011c108;
import static legend.game.SItem.worldMapNames_8011c1ec;
import static legend.game.Scus94491BpeSegment_8005.collidedPrimitiveIndex_80052c38;
import static legend.game.Scus94491BpeSegment_8005.submapCut_80052c30;
import static legend.game.Scus94491BpeSegment_800b.campaignType;
import static legend.game.Scus94491BpeSegment_800b.continentIndex_800bf0b0;
import static legend.game.Scus94491BpeSegment_800b.gameState_800babc8;
import static legend.game.Scus94491BpeSegment_800b.loadingNewGameState_800bdc34;
import static legend.game.Scus94491BpeSegment_800b.submapId_800bd808;

public final class SaveManager {
  private static final Logger LOGGER = LogManager.getFormatterLogger(SaveManager.class);

  private static final String[] REGIONS = {
    "BASCUS-94491drgn", // US
    "BESCESP03044drgn", // FR
    "BISCPSP10119drgn", // JP
    "BESCESP03045drgn", // DE
    "BESCESP03046drgn", // IT
    "BESCESP03043drgn", // EU
    "BESCESP03047drgn", // SP
  };

  private final Path dir;
  public static final PathMatcher SAVE_MATCHER = FileSystems.getDefault().getPathMatcher("glob:*.dsav");

  private final SaveVersion serializerVersion;
  private final SaveSerializer serializer;

  private final Latch<FileData> retailAtlas = new Latch<>(() -> Loader.loadFileSync("retail_atlas.png"));

  public SaveManager(final SaveVersion serializerVersion, final SaveSerializer serializer) {
    this(Paths.get("saves"), serializerVersion, serializer);
  }

  SaveManager(final Path dir, final SaveVersion serializerVersion, final SaveSerializer serializer) {
    this.dir = dir;
    this.serializerVersion = serializerVersion;
    this.serializer = serializer;
  }

  @FunctionalInterface
  public interface FileWriterAction {
    void write(OutputStream out) throws IOException;
  }

  /**
   * Writes {@code target} via a sibling temporary file and atomically moves it into place,
   * falling back to a standard replace move when atomic rename is unsupported.
   */
  public static void writeFileAtomically(final Path target, final FileWriterAction writer) throws IOException {
    writeFile(target, writer, true);
  }

  static void writeFile(final Path target, final FileWriterAction writer, final boolean replace) throws IOException {
    final Path normalizedTarget = target.toAbsolutePath().normalize();
    final Path parent = normalizedTarget.getParent();
    if(parent != null) {
      Files.createDirectories(parent);
    }

    final String tempPrefix = normalizedTarget.getFileName().toString() + ".tmp-";
    final Path tempFile = Files.createTempFile(parent, tempPrefix, ".part");
    boolean moved = false;
    try {
      try(final OutputStream out = Files.newOutputStream(tempFile, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
        writer.write(out);
      }

      if(replace) {
        try {
          Files.move(tempFile, normalizedTarget, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch(final AtomicMoveNotSupportedException ignored) {
          Files.move(tempFile, normalizedTarget, StandardCopyOption.REPLACE_EXISTING);
        }
      } else {
        // ATOMIC_MOVE can replace an existing target even without REPLACE_EXISTING.
        Files.move(tempFile, normalizedTarget);
      }
      moved = true;
    } finally {
      if(!moved) {
        try {
          Files.deleteIfExists(tempFile);
        } catch(final IOException deleteEx) {
          LOGGER.warn("Failed to clean up temporary file %s", tempFile, deleteEx);
        }
      }
    }
  }

  public static void writeFileAtomically(final Path target, final byte[] bytes) throws IOException {
    writeFileAtomically(target, out -> out.write(bytes));
  }

  public FileData getRetailAtlas() {
    return this.retailAtlas.get();
  }

  public String generateCampaignName() {
    final String name = I18n.translate("lod_core.ui.new_campaign.default_name");

    if(!Files.exists(this.dir.resolve(IoHelper.slugName(name)))) {
      return name;
    }

    for(int i = 2; ; i++) {
      if(!Files.exists(this.dir.resolve(IoHelper.slugName(name + ' ' + i)))) {
        return name + ' ' + i;
      }
    }
  }

  public Path resolve(final String path) {
    return this.dir.resolve(path);
  }

  /** Checks if a campaign exists and has at least one valid save */
  public boolean campaignExists(final String campaign) {
    return Campaign.load(this, this.dir.resolve(IoHelper.slugName(campaign))).hasSave();
  }

  private static final Pattern SAVE_NUMBER_PATTERN = Pattern.compile("^(.+?)\\s(\\d+)$");

  private static String safeLookupName(final String[] names, final int index, final String fallbackPrefix) {
    if(index >= 0 && index < names.length && names[index] != null && !names[index].isBlank()) {
      final String localized = DiscLanguage.nameOnOneLine(DiscLanguage.MENU, names[index]);
      // Disc-only Japanese glyphs cannot travel with a save to another installation.
      return localized.chars().anyMatch(c -> c >= LodString.JAPANESE_START && c < LodString.JAPANESE_START + LodString.JAPANESE_GLYPHS)
        ? names[index] : localized;
    }

    LOGGER.warn("Save location index %d out of bounds for %s (length %d)", index, fallbackPrefix, names.length);
    return fallbackPrefix + ' ' + index;
  }

  public String generateSaveName(final List<CompletableFuture<SavedGame>> existingSaves, final GameState52c state) {
    final String location;
    if(currentEngineState_8004dd04.is(LodEngineStateTypes.WORLD_MAP.get())) {
      location = safeLookupName(worldMapNames_8011c1ec, continentIndex_800bf0b0, "World Map");
    } else if(whichMenu_800bdc38 == WhichMenu.RENDER_SAVE_GAME_MENU_19) {
      location = safeLookupName(chapterNames_80114248, state.chapterIndex_98, "Chapter");
    } else {
      location = safeLookupName(submapNames_8011c108, submapId_800bd808, "Location");
    }

    return this.generateSaveName(existingSaves, location);
  }

  public String generateSaveName(final List<CompletableFuture<SavedGame>> existingSaves, final String name) {
    long highestSaveNumber = 0;

    for(final Future<SavedGame> save : existingSaves) {
      final SavedGame loaded;
      try {
        loaded = save.get();
      } catch(final InterruptedException e) {
        Thread.currentThread().interrupt();
        LOGGER.warn("Interrupted while loading save", e);
        break;
      } catch(final ExecutionException e) {
        LOGGER.warn("Failed to load save", e);
        continue;
      }

      if(loaded == null || loaded.saveName == null) {
        continue;
      }

      final Matcher matcher = SAVE_NUMBER_PATTERN.matcher(loaded.saveName);
      if(matcher.matches() && matcher.group(1).equals(name)) {
        final String digits = matcher.group(2);
        final long saveNumber;
        try {
          saveNumber = Long.parseLong(digits);
        } catch(final NumberFormatException e) {
          LOGGER.warn("Ignoring invalid save number '%s' in save '%s'", digits, loaded.saveName);
          continue;
        }

        if(highestSaveNumber < saveNumber) {
          highestSaveNumber = saveNumber;
        }
      }
    }

    final long nextSaveNumber = highestSaveNumber < Long.MAX_VALUE ? highestSaveNumber + 1 : Long.MAX_VALUE;
    return name + ' ' + nextSaveNumber;
  }

  /** Look for saves from before campaigns were a thing */
  public List<Path> findUncategorizedSaves() {
    try(final Stream<Path> stream = Files.list(this.dir)) {
      return stream
        .filter(file -> !Files.isDirectory(file) && SAVE_MATCHER.matches(file.getFileName()))
        .toList();
    } catch(final IOException e) {
      LOGGER.error("Failed to list uncategorized saves", e);
    }

    return List.of();
  }

  public List<Path> findMemcards() {
    try(final Stream<Path> stream = Files.list(this.dir)) {
      return stream
        .filter(file -> !Files.isDirectory(file) && this.isMemcard(file))
        .sorted()
        .toList();
    } catch(final IOException e) {
      LOGGER.error("Failed to list memcards", e);
    }

    return List.of();
  }

  private static boolean isSupportedRegion(final String regionCode) {
    for(final String region : REGIONS) {
      if(region.equalsIgnoreCase(regionCode)) {
        return true;
      }
    }

    return false;
  }

  private boolean isMemcard(final Path path) {
    final FileData data;
    try {
      // This runs on every file in the save root when the title opens.
      if(Files.size(path) != 0x2_0000) {
        return false;
      }
      final byte[] directory = new byte[16 * 0x80];
      try(final DataInputStream in = new DataInputStream(Files.newInputStream(path))) {
        in.readFully(directory);
      }
      data = new FileData(directory);
    } catch(final IOException e) {
      LOGGER.warn("Failed to read file %s while checking for memcard", path, e);
      return false;
    }

    if(data.readUShort(0x0) != 0x434d) { // MC
      return false;
    }

    for(int i = 1; i <= 15; i++) {
      final int offset = i * 0x80;

      if(data.readByte(offset) == 0x51) {
        final String readRegion = data.readFixedLengthAscii(offset + 0xa, 0x10);
        if(isSupportedRegion(readRegion)) {
          return true;
        }
      }
    }

    return false;
  }

  public void moveCategorizedSaves(final List<Path> saves, final String campaignName) throws IOException {
    if(!saves.isEmpty()) {
      LOGGER.info("Upgrading legacy saves to campaign");

      final Path campaignDir = this.dir.resolve(IoHelper.slugName(campaignName));
      Files.createDirectories(campaignDir);

      for(final Path save : saves) {
        Files.move(save, campaignDir.resolve(save.getFileName()));
      }
    }
  }

  public void splitMemcards(final List<Path> memcards, final String campaignName, final boolean deleteFile) throws IOException, InvalidSaveException, SaveFailedException {
    if(!memcards.isEmpty()) {
      LOGGER.info("Converting memcards to campaign");

      bootMods(Set.of());
      bootRegistries();

      final Campaign campaign = Campaign.create(this, campaignName);
      final List<MemcardSavedGame> saves = new ArrayList<>();

      for(final Path memcard : memcards) {
        this.splitMemcard(campaign, new FileData(Files.readAllBytes(memcard)), saves);
      }

      Files.createDirectories(campaign.path);

      saves.sort(Comparator.comparingInt(save -> save.timestamp));
      final Object2IntMap<String> indices = new Object2IntOpenHashMap<>();

      final CampaignType campaignType = LodMod.RETAIL_CAMPAIGN_TYPE.get();
      final Instant now = Instant.now();

      final WhichMenu oldMenu = whichMenu_800bdc38;
      final int oldContinentIndex = continentIndex_800bf0b0;
      final int oldCollidedPrimitiveIndex = collidedPrimitiveIndex_80052c38;
      final int oldSubmapCut = submapCut_80052c30;
      final int oldSubmapId = submapId_800bd808;

      try {
        for(int i = 0; i < saves.size(); i++) {
          final MemcardSavedGame save = saves.get(i);
          final EngineStateType<?> engineState;

          whichMenu_800bdc38 = oldMenu;
          continentIndex_800bf0b0 = oldContinentIndex;
          collidedPrimitiveIndex_80052c38 = oldCollidedPrimitiveIndex;
          submapCut_80052c30 = oldSubmapCut;
          submapId_800bd808 = oldSubmapId;

          if(save.locationType == 1) {
            continentIndex_800bf0b0 = save.locationIndex;
            engineState = LodEngineStateTypes.WORLD_MAP.get();
          } else if(save.locationType == 3) {
            whichMenu_800bdc38 = WhichMenu.RENDER_SAVE_GAME_MENU_19;
            collidedPrimitiveIndex_80052c38 = save.submapScene;
            submapCut_80052c30 = save.submapCut;
            engineState = LodEngineStateTypes.SUBMAP.get();
          } else {
            submapId_800bd808 = save.locationIndex;
            collidedPrimitiveIndex_80052c38 = save.submapScene;
            submapCut_80052c30 = save.submapCut;
            engineState = LodEngineStateTypes.SUBMAP.get();
          }

          indices.mergeInt(save.locationName, 1, Integer::sum);

          final Path file = this.newSave(save.locationName + ' ' + indices.getInt(save.locationName), campaignType, engineState.constructor_00.get(), save.createGameState());
          Files.setLastModifiedTime(file, FileTime.from(now.minus(saves.size() - i, ChronoUnit.SECONDS)));
        }
      } finally {
        whichMenu_800bdc38 = oldMenu;
        continentIndex_800bf0b0 = oldContinentIndex;
        collidedPrimitiveIndex_80052c38 = oldCollidedPrimitiveIndex;
        submapCut_80052c30 = oldSubmapCut;
        submapId_800bd808 = oldSubmapId;
      }

      campaign.config.setConfig(CoreMod.CAMPAIGN_NAME.get(), campaignName);
      ConfigStorage.saveConfig(campaign.config, ConfigStorageLocation.CAMPAIGN, campaign.path.resolve("campaign_config.dcnf"));

      if(deleteFile) {
        for(final Path memcard : memcards) {
          Files.delete(memcard);
        }
      }
    }
  }

  private void splitMemcard(final Campaign campaign, final FileData memcard, final List<MemcardSavedGame> saves) throws InvalidSaveException {
    for(int i = 1; i <= 15; i++) {
      final int offset = i * 0x80;
      if(memcard.readByte(offset) == 0x51) {
        final String regionCode = memcard.readFixedLengthAscii(offset + 0xa, 0x10);

        if(isSupportedRegion(regionCode)) {
          final SavedGame loaded = this.loadData(campaign, "", memcard.slice(i * 0x2000, 0x720));
          if(loaded instanceof final MemcardSavedGame memcardSave) {
            saves.add(memcardSave);
          }
        }
      }
    }
  }

  private Stream<Path> campaignDirectories() throws IOException {
    Files.createDirectories(this.dir);
    return Files.list(this.dir).filter(Files::isDirectory);
  }

  private static Stream<Path> campaignSaves(final Path path) {
    try {
      return Files.list(path).filter(child -> SAVE_MATCHER.matches(child.getFileName()) && !Files.isDirectory(child));
    } catch(final IOException e) {
      LOGGER.warn("Skipping unreadable campaign directory %s", path, e);
      return Stream.empty();
    }
  }

  private List<Path> getCampaignPaths() {
    // Read each timestamp once. Listing and sorting a folder inside the
    // comparator is particularly expensive on shared Android storage.
    record CampaignPath(Path path, long latest) { }
    final List<CampaignPath> paths = new ArrayList<>();
    try(final Stream<Path> dirs = this.campaignDirectories()) {
      dirs.forEach(path -> {
        try(final Stream<Path> saves = campaignSaves(path)) {
          saves.mapToLong(save -> {
            try {
              return IoHelper.getModifiedTime(save);
            } catch(final RuntimeException e) {
              LOGGER.warn("Failed to read save timestamp for %s", save, e);
              return 0L;
            }
          }).max().ifPresent(latest -> paths.add(new CampaignPath(path, latest)));
        }
      });
    } catch(final IOException e) {
      throw new RuntimeException("Failed to get save files", e);
    }
    paths.sort(Comparator.comparingLong(CampaignPath::latest).reversed());
    return paths.stream().map(CampaignPath::path).toList();
  }

  public boolean hasCampaigns() {
    try(final Stream<Path> dirs = this.campaignDirectories()) {
      return dirs.anyMatch(path -> {
        try(final Stream<Path> saves = campaignSaves(path)) {
          return saves.findAny().isPresent();
        }
      });
    } catch(final IOException e) {
      throw new RuntimeException("Failed to get save files", e);
    }
  }

  public List<Campaign> loadAllCampaigns() {
    final List<Campaign> campaigns = new ArrayList<>();

    for(final Path campaignPath : this.getCampaignPaths()) {
      campaigns.add(Campaign.load(this, campaignPath));
    }

    return campaigns;
  }

  public Path overwriteSave(final String fileName, final String saveName, final CampaignType campaignType, final EngineState<?> engineState, final GameState52c gameState) throws SaveFailedException {
    return this.writeSave(fileName, saveName, campaignType, engineState, gameState, true);
  }

  private Path writeSave(final String fileName, final String saveName, final CampaignType campaignType, final EngineState<?> engineState, final GameState52c gameState, final boolean replace) throws SaveFailedException {
    try {
      final FileData data = new ExpandableFileData(0x1);
      final IntRef offset = new IntRef();
      data.writeInt(offset, this.serializerVersion.code);
      this.serializer.serialize(saveName, data, offset, campaignType, engineState, gameState);
      final byte[] bytes = new byte[offset.get()];
      data.read(0, bytes, 0, offset.get());

      // Different display names can normalize to the same filename, including during imports.
      for(int suffix = 1; ; suffix++) {
        final String stem = suffix == 1 ? fileName : fileName + '_' + suffix;
        final Path file = gameState.campaign.path.resolve(stem + ".dsav");
        try {
          writeFile(file, out -> out.write(bytes), replace);
          return file;
        } catch(final FileAlreadyExistsException e) {
          if(replace || !Files.exists(file)) {
            throw e;
          }
        }
      }
    } catch(final IOException e) {
      throw new SaveFailedException("Failed to save game", e);
    }
  }

  public Path newSave(final String saveName, final CampaignType campaignType, final EngineState<?> engineState, final GameState52c gameState) throws SaveFailedException {
    final String stem = IoHelper.slugName(saveName);
    return this.writeSave(stem.isBlank() ? "save" : stem, saveName, campaignType, engineState, gameState, false);
  }

  public Path newSave(final CampaignType campaignType, final EngineState<?> engineState, final GameState52c gameState) throws SaveFailedException {
    final List<CompletableFuture<SavedGame>> existingSaves = gameState.campaign.loadAllSaves();
    final String saveName = this.generateSaveName(existingSaves, gameState);
    return this.newSave(saveName, campaignType, engineState, gameState);
  }

  public SavedGame loadData(final Campaign campaign, final String filename, final FileData data) throws InvalidSaveException {
    if(data == null || data.size() < 4) {
      throw new InvalidSaveException("Invalid or truncated save data " + filename);
    }

    //LAB_80109e38
    for(final SaveVersion version : SaveVersion.values()) {
      final FileData slice = version.match(data);

      if(slice != null) {
        try {
          return version.deserialize(campaign, filename, slice);
        } catch(final Throwable e) {
          throw new InvalidSaveException("Failed to load " + version + " saved game " + filename, e);
        }
      }
    }

    throw new InvalidSaveException("Invalid save data " + filename);
  }

  public void loadGameState(final SavedGame save) {
    this.loadGameState(save, true);
  }

  /**
   * @param fullBoot If true, boots registries
   */
  public void loadGameState(final SavedGame save, final boolean fullBoot) {
    CONFIG.clearConfig(ConfigStorageLocation.SAVE);
    CONFIG.copyConfigFrom(save.config);

    if(fullBoot) {
      GameEngine.bootRegistries();
      InputBindings.initBindings();
      InputBindings.loadBindings(CONFIG);
    }

    final GameState52c gameState = save.createGameState();
    this.loadGameState(gameState);

    if(currentEngineState_8004dd04 != null && currentEngineState_8004dd04.is(save.engineState)) {
      currentEngineState_8004dd04.readSaveData(gameState, save.engineStateData);
    } else {
      engineStateData = save.engineStateData;
    }

    if(save.modData != null) {
      EVENTS.postEvent(new ReadSaveDataEvent(save.modData));
    }

    campaignType = REGISTRIES.campaignTypes.getEntry(save.campaignType);
    campaignType.get().setUpLoadedGame(gameState);
  }

  public void loadGameState(final GameState52c state) {
    final GameLoadedEvent event = EVENTS.postEvent(new GameLoadedEvent(state));
    gameState_800babc8 = event.gameState;

    EquipmentTypes.loadEquipmentTypes();

    loadingNewGameState_800bdc34 = true;
    whichMenu_800bdc38 = WhichMenu.UNLOAD;
  }
}
