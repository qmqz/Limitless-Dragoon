package legend.game.unpacker;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.EOFException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IsoReaderTest {
  private static final byte[] SYNC_PATTERN = {
    0x00, (byte)0xff, (byte)0xff, (byte)0xff, (byte)0xff, (byte)0xff,
    (byte)0xff, (byte)0xff, (byte)0xff, (byte)0xff, (byte)0xff, 0x00
  };
  private static final byte[] FORM2_EDC_SENTINEL = {(byte)0xde, (byte)0xad, (byte)0xbe, (byte)0xef};

  @TempDir
  Path tempDir;

  private static byte[] patternBytes(final int length, final int seed) {
    final byte[] out = new byte[length];
    for(int i = 0; i < length; i++) {
      out[i] = (byte)((i * 31 + seed) & 0xff);
    }
    return out;
  }

  private static void writeSector(final byte[] image, final int sectorIndex, final boolean form2, final byte[] userData, final byte[] trailer) {
    final int base = sectorIndex * IsoReader.SECTOR_SIZE;
    System.arraycopy(SYNC_PATTERN, 0, image, base, SYNC_PATTERN.length);
    image[base + 12] = 0x00;
    image[base + 13] = 0x02;
    image[base + 14] = (byte)sectorIndex;
    image[base + 15] = 0x02; // Mode 2

    final byte submode = form2 ? (byte)0x20 : 0x00;
    image[base + 16 + 2] = submode;
    image[base + 20 + 2] = submode;

    System.arraycopy(userData, 0, image, base + IsoReader.USER_DATA_OFFSET, userData.length);
    if(trailer != null) {
      System.arraycopy(trailer, 0, image, base + IsoReader.USER_DATA_OFFSET + userData.length, trailer.length);
    }
  }

  @Test
  void readsForm1NonRawSingleAndMultiSector() throws IOException {
    final byte[] sector0Data = patternBytes(IsoReader.FORM1_USER_DATA_SIZE, 11);
    final byte[] sector1Data = patternBytes(IsoReader.FORM1_USER_DATA_SIZE, 73);
    final byte[] image = new byte[IsoReader.SECTOR_SIZE * 2];
    writeSector(image, 0, false, sector0Data, patternBytes(IsoReader.SECTOR_SIZE - IsoReader.USER_DATA_OFFSET - IsoReader.FORM1_USER_DATA_SIZE, 5));
    writeSector(image, 1, false, sector1Data, patternBytes(IsoReader.SECTOR_SIZE - IsoReader.USER_DATA_OFFSET - IsoReader.FORM1_USER_DATA_SIZE, 9));

    final Path iso = this.tempDir.resolve("form1.bin");
    Files.write(iso, image);

    try(final IsoReader reader = new IsoReader(iso)) {
      assertEquals(2, reader.lba);
      assertArrayEquals(sector0Data, reader.readSectors(0, IsoReader.FORM1_USER_DATA_SIZE, false));

      final int multiLength = IsoReader.FORM1_USER_DATA_SIZE + 257;
      final byte[] expectedMulti = new byte[multiLength];
      System.arraycopy(sector0Data, 0, expectedMulti, 0, sector0Data.length);
      System.arraycopy(sector1Data, 0, expectedMulti, sector0Data.length, 257);
      assertArrayEquals(expectedMulti, reader.readSectors(0, multiLength, false));
    }
  }

  @Test
  void readsForm1RawSingleAndMultiSector() throws IOException {
    final byte[] image = new byte[IsoReader.SECTOR_SIZE * 2];
    writeSector(image, 0, false, patternBytes(IsoReader.FORM1_USER_DATA_SIZE, 3), patternBytes(280, 17));
    writeSector(image, 1, false, patternBytes(IsoReader.FORM1_USER_DATA_SIZE, 29), patternBytes(280, 41));

    final Path iso = this.tempDir.resolve("form1-raw.bin");
    Files.write(iso, image);

    try(final IsoReader reader = new IsoReader(iso)) {
      assertArrayEquals(Arrays.copyOfRange(image, 0, IsoReader.SECTOR_SIZE), reader.readSectors(0, 0x800, true));
      assertArrayEquals(image, reader.readSectors(0, 0x801, true));
    }
  }

  @Test
  void readsForm2NonRawWith0x914UserDataSize() throws IOException {
    final byte[] sector0Data = patternBytes(IsoReader.FORM2_USER_DATA_SIZE, 53);
    final byte[] singleImage = new byte[IsoReader.SECTOR_SIZE];
    writeSector(singleImage, 0, true, sector0Data, FORM2_EDC_SENTINEL);

    final Path singleIso = this.tempDir.resolve("form2-single.bin");
    Files.write(singleIso, singleImage);

    // Must succeed on a single Form2 sector without attempting to read a nonexistent second sector or leaking EDC bytes
    try(final IsoReader reader = new IsoReader(singleIso)) {
      assertArrayEquals(sector0Data, reader.readSectors(0, IsoReader.FORM2_USER_DATA_SIZE, false));
    }

    final byte[] sector1Data = patternBytes(IsoReader.FORM2_USER_DATA_SIZE, 97);
    final byte[] multiImage = new byte[IsoReader.SECTOR_SIZE * 2];
    writeSector(multiImage, 0, true, sector0Data, FORM2_EDC_SENTINEL);
    writeSector(multiImage, 1, true, sector1Data, FORM2_EDC_SENTINEL);

    final Path multiIso = this.tempDir.resolve("form2-multi.bin");
    Files.write(multiIso, multiImage);

    try(final IsoReader reader = new IsoReader(multiIso)) {
      // Previously threw ArrayIndexOutOfBoundsException because non-raw Form2 used 0x930 instead of 0x914
      final byte[] crossBoundary = reader.readSectors(0, IsoReader.SECTOR_SIZE, false);
      final byte[] expectedCross = new byte[IsoReader.SECTOR_SIZE];
      System.arraycopy(sector0Data, 0, expectedCross, 0, IsoReader.FORM2_USER_DATA_SIZE);
      System.arraycopy(sector1Data, 0, expectedCross, IsoReader.FORM2_USER_DATA_SIZE, IsoReader.SECTOR_SIZE - IsoReader.FORM2_USER_DATA_SIZE);
      assertArrayEquals(expectedCross, crossBoundary);

      final byte[] expectedAll = new byte[IsoReader.FORM2_USER_DATA_SIZE * 2];
      System.arraycopy(sector0Data, 0, expectedAll, 0, IsoReader.FORM2_USER_DATA_SIZE);
      System.arraycopy(sector1Data, 0, expectedAll, IsoReader.FORM2_USER_DATA_SIZE, IsoReader.FORM2_USER_DATA_SIZE);
      assertArrayEquals(expectedAll, reader.readSectors(0, IsoReader.FORM2_USER_DATA_SIZE * 2, false));
    }
  }

  @Test
  void readsForm2RawFullSector() throws IOException {
    final byte[] image = new byte[IsoReader.SECTOR_SIZE];
    writeSector(image, 0, true, patternBytes(IsoReader.FORM2_USER_DATA_SIZE, 13), FORM2_EDC_SENTINEL);

    final Path iso = this.tempDir.resolve("form2-raw.bin");
    Files.write(iso, image);

    try(final IsoReader reader = new IsoReader(iso)) {
      assertArrayEquals(image, reader.readSectors(0, 0x800, true));
    }
  }

  @Test
  void handlesZeroAndNegativeLengths() throws IOException {
    final Path iso = this.tempDir.resolve("empty-read.bin");
    Files.write(iso, new byte[IsoReader.SECTOR_SIZE]);

    try(final IsoReader reader = new IsoReader(iso)) {
      assertEquals(0, reader.readSectors(0, 0, false).length);
      assertEquals(0, reader.readSectors(0, 0, true).length);
      assertThrows(IllegalArgumentException.class, () -> reader.readSectors(0, -1, false));
    }
  }

  @Test
  void throwsEofOnTruncatedSectorReads() throws IOException {
    final Path truncated = this.tempDir.resolve("truncated.bin");
    Files.write(truncated, patternBytes(1000, 7));

    try(final IsoReader reader = new IsoReader(truncated)) {
      assertThrows(EOFException.class, () -> reader.read(new byte[IsoReader.SECTOR_SIZE]));

      reader.setPos(0);
      assertThrows(EOFException.class, () -> reader.read(new byte[1200], 0, 1200));

      final RuntimeException ex = assertThrows(RuntimeException.class, () -> reader.readSectors(0, 100, false));
      assertInstanceOf(EOFException.class, ex.getCause());
    }
  }

  @Test
  void closeIsIdempotentAndReleasesFileHandle() throws IOException {
    final Path iso = this.tempDir.resolve("closeable.bin");
    Files.write(iso, patternBytes(IsoReader.SECTOR_SIZE, 21));

    try(final IsoReader reader = new IsoReader(iso)) {
      reader.close();
      reader.close();
      assertThrows(IOException.class, () -> reader.read(new byte[1]));
    }

    assertTrue(Files.deleteIfExists(iso));
  }
}
