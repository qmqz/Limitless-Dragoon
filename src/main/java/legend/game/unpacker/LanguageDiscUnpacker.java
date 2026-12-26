package legend.game.unpacker;

import legend.core.IoHelper;
import legend.game.i18n.I18n;
import legend.game.tim.Tim;
import legend.game.types.LodString;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.annotation.Nullable;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Reads the text, voices, movies and pictures of translated releases of the game from the player's own discs. This is optional. The
 * US discs are always what the game runs from, everything here is stored separately and used on top of them.
 */
public final class LanguageDiscUnpacker {
  private LanguageDiscUnpacker() { }

  private static final Logger LOGGER = LogManager.getFormatterLogger(LanguageDiscUnpacker.class);

  /** Update this any time the contents of the unpacked language change */
  private static final int VERSION = 1;

  public static final String VERSION_FILE = "version";
  public static final String TEXT_FILE = "text";
  public static final String NAMES_FILE = "names";
  public static final String PICTURES_DIR = "pictures";
  public static final String VOICES_DIR = "voices";

  private static final int DISK_COUNT = 4;
  private static final int PVD_SECTOR = 16;
  private static final int SECTOR_DATA_SIZE = 0x800;
  private static final int MRG_HEADER_SIZE = 0x8;

  /** The overlays that contain names */
  private static final List<String> NAME_OVERLAYS = List.of("S_ITEM.OV_", "S_BTLD.OV_", "WMAP.OV_", "BTTL.OV_");

  /** The script that players use in combat is stored inside an overlay */
  private static final String PLAYER_SCRIPT_OVERLAY = "S_BTLD.OV_";
  private static final int PLAYER_SCRIPT_OFFSET = 0x4;
  private static final int PLAYER_SCRIPT_SIZE = 0x68d4;

  /** DRGN0 files with words drawn into the pictures */
  private static final int[] PICTURE_FILES = {4113, 5695, 5718, 6665, 6669};

  /** DRGN0 files with voices, start and end inclusive */
  private static final int[][] VOICE_FILES = {{752, 777}, {1162, 1217}, {1221, 1221}, {1290, 1326}, {1585, 1711}, {1897, 2048}, {2149, 2149}};

  /** XA files with voices. The fourth one only has music. */
  private static final String[] VOICE_XAS = {"LODXA00.XA", "LODXA01.XA", "LODXA02.XA"};

  public static Path getRoot(final LanguageDisc language) {
    return Unpacker.ROOT.resolve("lang").resolve(language.code());
  }

  public static boolean isUnpacked(final LanguageDisc language) {
    return isUnpacked(language, getRoot(language));
  }

  /** Setup can check a candidate language folder before the game data location is fixed. */
  public static boolean isUnpacked(final LanguageDisc language, final Path root) {
    try {
      final Path version = root.resolve(VERSION_FILE);
      final Path text = root.resolve(TEXT_FILE);
      final Path names = root.resolve(NAMES_FILE);
      final Path font = root.resolve("font.bin");
      // The marker can survive a lost file. Even empty maps need their count headers.
      return Files.isRegularFile(version) && Integer.toString(VERSION).equals(Files.readString(version).strip())
        && Files.isRegularFile(text) && Files.size(text) >= 2 * Integer.BYTES
        && Files.isRegularFile(names) && Files.size(names) >= Integer.BYTES
        && (language != LanguageDisc.JAPANESE || Files.isRegularFile(font) && Files.size(font) == LodString.JAPANESE_GLYPHS * 12L * 12L);
    } catch(final IOException e) {
      LOGGER.warn("Failed to check language files in %s", root, e);
      return false;
    }
  }

  /** Unpacks every language that has all of its discs in the isos folder and that has not been unpacked yet. Problems never stop the game. */
  public static void unpack(final Path isos) {
    for(final LanguageDisc language : LanguageDisc.ALL) {
      if(isUnpacked(language)) {
        continue;
      }

      final IsoReader[] usReaders = new IsoReader[DISK_COUNT];
      final IsoReader[] readers = new IsoReader[DISK_COUNT];

      try {
        findDiscs(isos, language.diskIds(), readers);

        int found = 0;
        for(final IsoReader reader : readers) {
          found += reader == null ? 0 : 1;
        }

        if(found == 0) {
          continue;
        }

        if(found != DISK_COUNT) {
          LOGGER.warn("Found %d of %d discs for language %s, all of them are needed", found, DISK_COUNT, language.code());
          continue;
        }

        findDiscs(isos, Unpacker.DISK_IDS, usReaders);

        if(Arrays.asList(usReaders).contains(null)) {
          LOGGER.warn("Language %s needs the four US discs as well", language.code());
          continue;
        }

        final long start = System.nanoTime();
        LOGGER.info("Unpacking language %s...", language.code());
        unpack(language, usReaders, readers, getRoot(language));
        LOGGER.info("Language %s unpacked in %.2fs", language.code(), (System.nanoTime() - start) / 1_000_000_000.0f);
      } catch(final UnpackerStoppedRuntimeException e) {
        throw e;
      } catch(final Exception | OutOfMemoryError e) {
        LOGGER.error("Failed to unpack language %s", language.code(), e);
      } finally {
        close(usReaders);
        close(readers);
      }
    }
  }

  private static void unpack(final LanguageDisc language, final IsoReader[] usReaders, final IsoReader[] readers, final Path root) throws IOException {
    delete(root);
    Files.createDirectories(root);

    final DirectoryEntry[] us = new DirectoryEntry[DISK_COUNT];
    final DirectoryEntry[] translated = new DirectoryEntry[DISK_COUNT];
    for(int i = 0; i < DISK_COUNT; i++) {
      us[i] = Unpacker.loadRoot(usReaders[i], null);
      translated[i] = Unpacker.loadRoot(readers[i], null);
    }

    unpackText(language, us, translated, root);
    unpackNames(language, us[0], translated[0], root);
    unpackPictures(language, translated[0], root);
    unpackVoices(us, translated, root);

    // Written last, so that this starts over if it was interrupted
    Files.writeString(root.resolve(VERSION_FILE), Integer.toString(VERSION));
  }

  // Text

  private static void unpackText(final LanguageDisc language, final DirectoryEntry[] us, final DirectoryEntry[] translated, final Path root) throws IOException {
    final TextCollector text = new TextCollector(language);

    for(int disk = 0; disk < DISK_COUNT; disk++) {
      if(disk == 0) {
        collectText(text, us[disk], translated[disk], "DRGN0");
        collectText(text, us[disk], translated[disk], "DRGN1");

        final FileData usOverlay = getOverlay(us[disk], PLAYER_SCRIPT_OVERLAY);
        final FileData overlay = getOverlay(translated[disk], PLAYER_SCRIPT_OVERLAY);
        collectText(text, "player_combat_script", usOverlay.slice(PLAYER_SCRIPT_OFFSET, PLAYER_SCRIPT_SIZE), overlay.slice(PLAYER_SCRIPT_OFFSET, PLAYER_SCRIPT_SIZE));
      }

      collectText(text, us[disk], translated[disk], "DRGN2" + (disk + 1));
    }

    LOGGER.info("Found %d translated texts (%d different ones), %d without a translation", text.pairCount, text.all.size(), text.missingCount);
    text.write(root.resolve(TEXT_FILE));
  }

  private static void collectText(final TextCollector text, final DirectoryEntry us, final DirectoryEntry translated, final String archive) throws IOException {
    final Archive usArchive = new Archive(getFile(us, "SECT", archive + ".BIN"));
    final Archive translatedArchive = new Archive(getFile(translated, "SECT", archive + ".BIN"));

    // Japan lacks one duplicate before the DRGN1 combat scripts. Subsequent entries
    // are one earlier, even when neighbouring scripts happen to have the same call count.
    final boolean shifted = text.language == LanguageDisc.JAPANESE && archive.equals("DRGN1") && usArchive.count == translatedArchive.count + 1;
    for(int i = 0; i < usArchive.count; i++) {
      if(shifted && i == 253) {
        continue;
      }
      if((i & 0x3f) == 0) {
        Unpacker.setStatus(I18n.translate("unpacker.language.text", archive, i, usArchive.count));
        checkStopped();
      }

      final FileData usFile = usArchive.read(i);
      final FileData translatedFile = translatedArchive.read(shifted && i > 253 ? i - 1 : i);

      if(usFile != null && translatedFile != null) {
        collectText(text, archive + '/' + i, usFile, translatedFile);
      }
    }
  }

  private static void collectText(final TextCollector text, final String path, final FileData compressedUs, final FileData compressedTranslated) {
    final FileData us = decompress(compressedUs);
    final FileData translated = decompress(compressedTranslated);

    if(isMrg(us)) {
      if(isMrg(translated)) {
        final int count = Math.min(us.readInt(0x4), translated.readInt(0x4));

        for(int i = 0; i < count; i++) {
          final FileData usChild = getMrgEntry(us, i);
          final FileData translatedChild = getMrgEntry(translated, i);

          if(usChild != null && translatedChild != null) {
            collectText(text, path + '/' + i, usChild, translatedChild);
          }
        }
      }

      return;
    }

    final List<ScriptTextExtractor.TextCall> usCalls = ScriptTextExtractor.extract(us);

    if(!usCalls.isEmpty()) {
      final List<ScriptTextExtractor.TextCall> translatedCalls = ScriptTextExtractor.extract(translated);

      if(!isSameScript(usCalls, translatedCalls)) {
        LOGGER.warn("Text of %s can't be matched (%d, %d)", path, usCalls.size(), translatedCalls.size());
        return;
      }

      final List<ScriptTextExtractor.TextCall> patchedCalls = getPatchedCalls(path);
      final boolean patched = patchedCalls.size() == usCalls.size();

      for(int i = 0; i < Math.min(usCalls.size(), translatedCalls.size()); i++) {
        text.add(path, usCalls.get(i).texts(), translatedCalls.get(i).texts());

        if(patched) {
          text.addPatched(path, usCalls.get(i).texts(), patchedCalls.get(i).texts(), translatedCalls.get(i).texts());
        }
      }
    }
  }

  /** Some scripts of other releases show text one more time at the end, everything before that has to match */
  private static boolean isSameScript(final List<ScriptTextExtractor.TextCall> us, final List<ScriptTextExtractor.TextCall> translated) {
    if(Math.abs(us.size() - translated.size()) > 1) {
      return false;
    }

    for(int i = 0; i < Math.min(us.size(), translated.size()); i++) {
      if(us.get(i).function() != translated.get(i).function() || us.get(i).paramType() != translated.get(i).paramType()) {
        return us.size() == translated.size();
      }
    }

    return true;
  }

  /** Our script patches change some of the US text, so the game looks up the patched text */
  private static List<ScriptTextExtractor.TextCall> getPatchedCalls(final String path) {
    final int separator = path.indexOf('/');
    final String file = separator == -1 ? path : "SECT/" + path.substring(0, separator) + ".BIN" + path.substring(separator);

    if(!Files.isRegularFile(Unpacker.ROOT.resolve("patches/backups").resolve(file))) {
      return List.of();
    }

    try {
      return ScriptTextExtractor.extract(new FileData(Files.readAllBytes(Unpacker.ROOT.resolve(file))));
    } catch(final IOException e) {
      LOGGER.warn("Failed to read patched script %s", file, e);
      return List.of();
    }
  }

  // Names

  private static void unpackNames(final LanguageDisc language, final DirectoryEntry us, final DirectoryEntry translated, final Path root) throws IOException {
    final Map<String, Map<String, String>> sections = new LinkedHashMap<>();

    for(final String overlay : NAME_OVERLAYS) {
      final List<String> usNames = extractNames(getOverlay(us, overlay), 0x57, LodString::fromLodChar);
      final List<String> translatedNames = extractNames(getOverlay(translated, overlay), language.characters().length(), code -> LodString.fromLodChar(language.toLodChar(code)));

      // The lists have the same order, but text at the very start can be missing if the data before it looks like text
      final int shift = translatedNames.size() - usNames.size();
      final Map<String, String> names = new TreeMap<>();

      for(int i = 0; i < usNames.size(); i++) {
        int index = i + shift;
        if(language == LanguageDisc.JAPANESE && overlay.equals("S_ITEM.OV_")) {
          index = japaneseMenuIndex(i, usNames.size(), translatedNames.size());
        }
        if(index < 0 || index >= translatedNames.size()) {
          continue;
        }
        final String usName = usNames.get(i);
        final String name = translatedNames.get(index);

        if(!usName.isBlank() && !name.isBlank()) {
          names.putIfAbsent(usName, language.typos().getOrDefault(name, name));
        }
      }

      LOGGER.info("Found %d translated names in %s", names.size(), overlay);
      sections.put(overlay.substring(0, overlay.indexOf('.')), names);
    }

    try(final DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(root.resolve(NAMES_FILE))))) {
      out.writeInt(sections.size());
      for(final Map.Entry<String, Map<String, String>> section : sections.entrySet()) {
        out.writeUTF(section.getKey());
        writeMap(out, section.getValue());
      }
    }
  }

  // SCPS10119 has PocketStation prompts and a different number of empty menu strings.
  // Map only verified runs. Unmatched labels retain their .lang translations.
  private static int japaneseMenuIndex(final int us, final int usCount, final int jpCount) {
    if(usCount != 825 || jpCount != 866) {
      return -1;
    }
    if(us >= 1 && us <= 514) return us + 1; // gear, items and additions
    if(us >= 516 && us <= 659) return us; // goods
    if(us >= 680 && us <= 693) return us + 6; // shop and party
    if(us >= 724 && us <= 738) return us + 24; // chapters
    if(us >= 753 && us <= 808) return us + 34; // places
    if(us >= 817 && us <= 824) return us + 36; // continents
    return -1;
  }

  @FunctionalInterface
  private interface CharacterDecoder {
    char decode(int code);
  }

  /** Overlays have no list of their text, so this finds everything that looks like it */
  private static List<String> extractNames(final FileData overlay, final int characterCount, final CharacterDecoder decoder) {
    final List<String> names = new ArrayList<>();
    int previousWidth = -1;
    int offset = 0;

    while(offset + 3 < overlay.size()) {
      final List<Integer> codes = new ArrayList<>();
      int position = offset;
      boolean valid = false;

      while(position + 1 < overlay.size()) {
        final int code = overlay.readUShort(position);

        if(code == ScriptTextExtractor.TEXT_END) {
          valid = true;
          break;
        }

        if(code >= characterCount && code != 0xa1ff && (code >>> 8 < 0xa2 || code >>> 8 > 0xb2)) {
          break;
        }

        codes.add(code);
        position += 2;
      }

      int printed = 0;
      for(final int code : codes) {
        printed += code > 0 && code < characterCount ? 1 : 0;
      }

      if(!valid || printed < 2) {
        offset += 4;
        continue;
      }

      // Each text is followed by its width and height, which then look like they are the start of the next text
      // (empty texts are not found, but they have a size too, which is 1 by 1). If the size of the previous text was not
      // recognized, then that text seems to be two characters longer than it is.
      final int sizeDifference = codes.get(0) - previousWidth;
      final boolean hasSize = previousWidth != -1 && codes.get(1) > 0 && codes.get(1) <= 8 && (sizeDifference >= -3 && sizeDifference <= 1 || codes.get(0) <= 1 && codes.get(1) == 1);
      final StringBuilder name = new StringBuilder();
      int width = 0;
      previousWidth = 0;

      for(int i = hasSize ? 2 : 0; i < codes.size(); i++) {
        final int code = codes.get(i);

        if(code == 0xa1ff) {
          name.append('\n');
          width = 0;
        } else if(code < characterCount) {
          name.append(decoder.decode(code));
          // Zeroes in front of a text are data that belongs to something else
          if(code != 0 || width != 0) {
            width++;
          }

          previousWidth = Math.max(previousWidth, width);
        }
      }

      names.add(name.toString());
      offset = position + 2 + 3 & ~3;
    }

    return names;
  }

  // Pictures, voices and movies

  private static void unpackPictures(final LanguageDisc language, final DirectoryEntry translated, final Path root) throws IOException {
    Unpacker.setStatus(I18n.translate("unpacker.language.pictures"));

    final Archive archive = new Archive(getFile(translated, "SECT", "DRGN0.BIN"));
    final Map<String, FileData> input = new LinkedHashMap<>();

    for(final int file : PICTURE_FILES) {
      if(file == 6669 && language == LanguageDisc.JAPANESE) {
        // Japan has 15 entries here instead of five. Keep US frame/arrow indices intact.
        Files.write(root.resolve("font.bin"), japaneseFont(archive.read(file)));
        continue;
      }
      putArchiveFile(input, archive, file);
    }

    // The menu picture also contains portraits and icons that are extracted along with it, which are no different
    Unpacker.unpackTo(root.resolve(PICTURES_DIR), input, path -> path.startsWith("SECT/"));
  }

  /** Each 4-bit TIM stores four independent monochrome fonts, one per bit plane. */
  static byte[] japaneseFont(final FileData archive) throws IOException {
    final byte[] pixels = new byte[LodString.JAPANESE_GLYPHS * 12 * 12];
    int glyph = 0;
    for(int page = 0; page <= 10; page++) {
      final FileData entry = getMrgEntry(archive, page);
      if(entry == null) {
        throw new IOException("Missing Japanese font page " + page);
      }
      final Tim tim = new Tim(entry);
      final FileData data = tim.getImageData();
      final int rows = page == 0 ? 13 : 1;
      if(tim.getImageRect().w != 64 || tim.getImageRect().h < rows * 12) {
        throw new IOException("Unexpected Japanese font dimensions");
      }
      for(int plane = 0; plane < 4; plane++) {
        for(int cell = 0; cell < rows * 16; cell++, glyph++) {
          for(int y = 0; y < 12; y++) {
            final int src = (cell / 16 * 12 + y) * 128 + cell % 16 * 8;
            final int dst = (glyph / 32 * 12 + y) * 384 + glyph % 32 * 12;
            for(int x = 0; x < 12; x++) {
              final int bit = plane + (x & 1) * 4;
              pixels[dst + x] = (byte)(data.readUByte(src + x / 2) >>> bit & 1);
            }
          }
        }
      }
    }
    return pixels;
  }

  private static void unpackVoices(final DirectoryEntry[] us, final DirectoryEntry[] translated, final Path root) throws IOException {
    final Path voices = root.resolve(VOICES_DIR);
    final Archive archive = new Archive(getFile(translated[0], "SECT", "DRGN0.BIN"));

    Unpacker.setStatus(I18n.translate("unpacker.language.voices"));

    for(final int[] range : VOICE_FILES) {
      final Map<String, FileData> input = new LinkedHashMap<>();
      for(int file = range[0]; file <= range[1]; file++) {
        putArchiveFile(input, archive, file);
      }

      Unpacker.unpackTo(voices, input, path -> true);
      checkStopped();
    }

    for(final String xa : VOICE_XAS) {
      final DirectoryEntry file = getFile(translated[0], "XA", xa);
      Unpacker.unpackTo(voices, Map.of("XA/" + xa, new FileData(file.reader().readSectors(file.sector(), file.length(), true))), path -> true);
      checkStopped();
    }

    // Only movies with voices or words. The others have nothing to translate and look the same as on the US discs.
    final Set<String> movies = Set.of("OPENH.IKI", "WAR1H.IKI", "TVRH.IKI", "ROZEH.IKI", "BLACKH.IKI", "DEIASH.IKI", "TREEH.IKI", "WAR2H.IKI", "ENDING1H.IKI", "MOONH.IKI");
    final Path moviesDir = voices.resolve("STR");
    Files.createDirectories(moviesDir);
    int done = 0;

    for(final DirectoryEntry disk : translated) {
      final DirectoryEntry str = disk.children().get("STR");
      if(str == null) {
        continue;
      }

      for(final DirectoryEntry movie : str.children().values()) {
        final Path output = moviesDir.resolve(movie.name());

        if(!movies.contains(movie.name()) || Files.exists(output)) {
          continue;
        }

        done++;
        Unpacker.setStatus(I18n.translate("unpacker.language.movies", done, movies.size()));
        checkStopped();
        copyRaw(movie, output);
      }
    }

    LOGGER.info("Unpacked %d of %d movies", done, movies.size());
  }

  /** Movies can be over 100 MB, so they are copied in pieces */
  private static void copyRaw(final DirectoryEntry file, final Path output) throws IOException {
    final int sectorsPerPiece = 512;
    final int sectors = (file.length() + SECTOR_DATA_SIZE - 1) / SECTOR_DATA_SIZE;

    try(final var out = Files.newOutputStream(output)) {
      for(int sector = 0; sector < sectors; sector += sectorsPerPiece) {
        out.write(file.reader().readSectors(file.sector() + sector, Math.min(sectorsPerPiece, sectors - sector) * SECTOR_DATA_SIZE, true));
      }
    }
  }

  private static void putArchiveFile(final Map<String, FileData> input, final Archive archive, final int file) {
    final FileData data = archive.read(file);

    if(data != null) {
      input.put("SECT/DRGN0.BIN/" + file, data);
    }
  }

  // Discs

  private static void findDiscs(final Path isos, final List<String> ids, final IsoReader[] readers) throws IOException {
    if(!Files.isDirectory(isos)) {
      return;
    }

    final List<Path> files = new ArrayList<>();
    try(final Stream<Path> found = Files.walk(isos, 2)) {
      found.filter(Files::isRegularFile).sorted().forEach(files::add);
    }

    for(final Path file : files) {
      if(Files.size(file) < (long)(PVD_SECTOR + 1) * IsoReader.SECTOR_SIZE) {
        continue;
      }

      IsoReader reader = null;
      try {
        reader = new IsoReader(file);
        final String id = getDiskId(reader);
        final int disk = id == null ? -1 : ids.indexOf(id);

        if(disk != -1 && readers[disk] == null) {
          LOGGER.info("Found disc %s: %s", ids.get(disk), file);
          readers[disk] = reader;
          reader = null;
        }
      } catch(final IOException | RuntimeException e) {
        LOGGER.warn("Failed to read %s", file, e);
      } finally {
        if(reader != null) {
          reader.close();
        }
      }
    }
  }

  @Nullable
  private static String getDiskId(final IsoReader reader) throws IOException {
    final byte[] sector = new byte[SECTOR_DATA_SIZE];
    reader.seekSector(PVD_SECTOR);
    reader.advance(IsoReader.SYNC_PATTER_SIZE);
    reader.read(sector);

    final ByteBuffer buffer = ByteBuffer.wrap(sector);
    if(buffer.get() != 1 || !"CD001".equals(IoHelper.readString(buffer, 5)) || buffer.get() != 1) {
      return null;
    }
    buffer.position(8); // Byte 7 is reserved. The system and volume IDs start at 8 and 40.
    if(!"PLAYSTATION".equals(IoHelper.readString(buffer, 32).trim())) {
      return null;
    }

    return IoHelper.readString(buffer, 32).trim();
  }

  private static void close(final IsoReader[] readers) {
    for(final IsoReader reader : readers) {
      if(reader != null) {
        try {
          reader.close();
        } catch(final IOException e) {
          LOGGER.warn("Failed to close %s", reader, e);
        }
      }
    }
  }

  private static DirectoryEntry getFile(final DirectoryEntry root, final String... path) throws IOException {
    DirectoryEntry entry = root;
    for(final String name : path) {
      entry = entry.children().get(name);

      if(entry == null) {
        throw new IOException("Missing file " + String.join("/", path));
      }
    }

    return entry;
  }

  private static FileData getOverlay(final DirectoryEntry root, final String name) throws IOException {
    final DirectoryEntry file = getFile(root, "OVL", name);
    return decompress(new FileData(file.reader().readSectors(file.sector(), file.length(), false)));
  }

  private static FileData decompress(final FileData data) {
    return data.size() >= 8 && data.readInt(0x4) == 0x1a455042 ? new FileData(Unpacker.decompress(data)) : data;
  }

  private static boolean isMrg(final FileData data) {
    return data.size() >= 8 && data.readInt(0x0) == MrgArchive.MAGIC;
  }

  @Nullable
  private static FileData getMrgEntry(final FileData mrg, final int index) {
    final int header = MRG_HEADER_SIZE + index * 8;
    if(header + 8 > mrg.size()) {
      return null;
    }

    final int offset = mrg.readInt(header);
    final int size = mrg.readInt(header + 4);
    return size <= 0 || offset < 0 || offset + size > mrg.size() ? null : mrg.slice(offset, size);
  }

  /** One of the large DRGN archives. Files are read one at a time since the archives are too big to load on a phone. */
  private static final class Archive {
    private final DirectoryEntry entry;
    private final FileData header;
    private final int count;

    private Archive(final DirectoryEntry entry) throws IOException {
      this.entry = entry;

      final FileData start = new FileData(entry.reader().readSectors(entry.sector(), SECTOR_DATA_SIZE, false));
      if(!isMrg(start)) {
        throw new IOException("Not an archive: " + entry.name());
      }

      this.count = start.readInt(0x4);
      this.header = new FileData(entry.reader().readSectors(entry.sector(), MRG_HEADER_SIZE + this.count * 8, false));
    }

    @Nullable
    private FileData read(final int index) {
      if(index >= this.count) {
        return null;
      }

      final int sector = this.header.readInt(MRG_HEADER_SIZE + index * 8);
      final int size = this.header.readInt(MRG_HEADER_SIZE + index * 8 + 4);
      return size <= 0 ? null : new FileData(this.entry.reader().readSectors(this.entry.sector() + sector, size, false));
    }
  }

  // Output

  private static void writeMap(final DataOutputStream out, final Map<String, String> map) throws IOException {
    out.writeInt(map.size());
    for(final Map.Entry<String, String> entry : map.entrySet()) {
      out.writeUTF(entry.getKey());
      out.writeUTF(entry.getValue());
    }
  }

  private static void delete(final Path root) throws IOException {
    if(!Files.exists(root)) {
      return;
    }

    final List<Path> files = new ArrayList<>();
    try(final Stream<Path> found = Files.walk(root)) {
      found.sorted(Comparator.reverseOrder()).forEach(files::add);
    }

    for(final Path file : files) {
      Files.delete(file);
    }
  }

  private static void checkStopped() {
    if(Unpacker.isStopping()) {
      throw new UnpackerStoppedRuntimeException("Unpacking cancelled");
    }
  }

  /** Matches US text to its translation. Text is stored as raw character codes, which are 16 bits just like Java's characters. */
  private static final class TextCollector {
    private static final Set<Character> PATCHED_SYMBOLS = Set.of((char)LodString.toLodChar('`'), (char)LodString.toLodChar('@'), (char)LodString.toLodChar('+'));
    private static final char SQUARE = (char)LodString.toLodChar('□');

    private final LanguageDisc language;
    /** US text -> translation -> number of times it is used */
    private final Map<String, Map<String, Integer>> all = new HashMap<>();
    /** File -> US text -> translation -> number of times it is used */
    private final Map<String, Map<String, Map<String, Integer>>> byFile = new TreeMap<>();
    private int pairCount;
    private int missingCount;

    private TextCollector(final LanguageDisc language) {
      this.language = language;
    }

    private void add(final String path, final List<char[]> us, final List<char[]> translated) {
      for(int i = 0; i < us.size(); i++) {
        if(!isText(us.get(i), 0x57)) {
          continue;
        }

        if(i >= translated.size() || !isText(translated.get(i), this.language.characters().length())) {
          this.missingCount++;
          continue;
        }

        this.add(path, new String(us.get(i)), this.convert(translated.get(i)));
      }
    }

    private void add(final String path, final String us, final String translated) {
      this.pairCount++;
      this.all.computeIfAbsent(us, k -> new HashMap<>()).merge(translated, 1, Integer::sum);
      this.byFile.computeIfAbsent(path, k -> new TreeMap<>()).computeIfAbsent(us, k -> new HashMap<>()).merge(translated, 1, Integer::sum);
    }

    private void addPatched(final String path, final List<char[]> us, final List<char[]> patched, final List<char[]> translated) {
      for(int i = 0; i < Math.min(us.size(), Math.min(patched.size(), translated.size())); i++) {
        if(isText(us.get(i), 0x57) && isText(patched.get(i), 0x57) && isText(translated.get(i), this.language.characters().length()) && !Arrays.equals(us.get(i), patched.get(i))) {
          this.add(path, new String(patched.get(i)), replaceSymbols(this.convert(translated.get(i)), us.get(i), patched.get(i)));
        }
      }
    }

    /** Patches replace the PS1 buttons with the ones that the player uses. This does the same in the translation. */
    private static String replaceSymbols(final String translated, final char[] us, final char[] patched) {
      final List<Character> symbols = new ArrayList<>();
      for(final char code : us) {
        if(PATCHED_SYMBOLS.contains(code)) {
          symbols.add(code);
        }
      }

      final List<String> replacements = new ArrayList<>();
      for(int i = 0; i < patched.length; i++) {
        final int length = ScriptTextExtractor.getActionNameLength(patched[i]);

        if(length != 0 || patched[i] == SQUARE || PATCHED_SYMBOLS.contains(patched[i])) {
          replacements.add(new String(patched, i, length + 1));
          i += length;
        }
      }

      if(symbols.size() != replacements.size()) {
        return translated;
      }

      String text = translated;
      for(int i = 0; i < symbols.size(); i++) {
        text = text.replace(String.valueOf(symbols.get(i)), replacements.get(i));
      }

      return text;
    }

    private static boolean isText(@Nullable final char[] text, final int characterCount) {
      if(text == null || text.length < 2) {
        return false;
      }

      for(int i = 0; i < text.length; i++) {
        if(text[i] >= characterCount && !ScriptTextExtractor.isControlCode(text[i])) {
          return false;
        }

        i += ScriptTextExtractor.getActionNameLength(text[i]);
      }

      return true;
    }

    private String convert(final char[] text) {
      final char[] converted = text.clone();
      for(int i = 0; i < converted.length; i++) {
        if(this.language.isCharacter(converted[i])) {
          converted[i] = (char)this.language.toLodChar(converted[i]);
        }
      }

      return new String(converted);
    }

    private static String getMostUsed(final Map<String, Integer> translations) {
      return Collections.max(translations.entrySet(), Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey())).getKey();
    }

    private void write(final Path file) throws IOException {
      final Map<String, String> global = new TreeMap<>();
      this.all.forEach((us, translations) -> global.put(us, getMostUsed(translations)));

      // Only files that translate something differently from the rest of the game need their own entries
      final Map<String, Map<String, String>> overrides = new TreeMap<>();
      this.byFile.forEach((path, texts) -> texts.forEach((us, translations) -> {
        final String text = getMostUsed(translations);
        if(!text.equals(global.get(us))) {
          overrides.computeIfAbsent(path, k -> new TreeMap<>()).put(us, text);
        }
      }));

      try(final DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file)))) {
        writeMap(out, global);
        out.writeInt(overrides.size());
        for(final Map.Entry<String, Map<String, String>> entry : overrides.entrySet()) {
          out.writeUTF(entry.getKey());
          writeMap(out, entry.getValue());
        }
      }
    }
  }
}
