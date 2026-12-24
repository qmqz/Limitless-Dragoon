package legend.game.unpacker;

import java.io.EOFException;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Path;

public class IsoReader implements AutoCloseable {
  public static final int SECTOR_SIZE = 2352;
  public static final int SYNC_PATTER_SIZE = 12;
  public static final int USER_DATA_OFFSET = 24;
  public static final int FORM1_USER_DATA_SIZE = 0x800;
  public static final int FORM2_USER_DATA_SIZE = 0x914;

  private final Path path;
  private final RandomAccessFile file;
  private volatile boolean closed;

  public final int lba;

  public IsoReader(final Path path) throws IOException {
    this.path = path;
    this.file = new RandomAccessFile(path.toFile(), "r");
    try {
      this.lba = (int)(this.file.length() / SECTOR_SIZE);
    } catch(final IOException | RuntimeException e) {
      try {
        this.file.close();
      } catch(final IOException suppressed) {
        e.addSuppressed(suppressed);
      }
      throw e;
    }
  }

  @Override
  public void close() throws IOException {
    if(this.closed) {
      return;
    }

    synchronized(this) {
      if(this.closed) {
        return;
      }

      this.closed = true;
      this.file.close();
    }
  }

  public long getPos() throws IOException {
    return this.file.getFilePointer();
  }

  public void setPos(final long pos) throws IOException {
    this.file.seek(pos);
  }

  public void seekSector(final long sector) throws IOException {
    this.file.seek(sector * SECTOR_SIZE + SYNC_PATTER_SIZE);
  }

  public void seekSectorRaw(final long sector) throws IOException {
    this.file.seek(sector * SECTOR_SIZE);
  }

  public void advance(final int amount) throws IOException {
    final int skipped = this.file.skipBytes(amount);

    if(skipped != amount) {
      throw new RuntimeException("Skipped the wrong number of bytes. End of file? Negative amount? (requested: " + amount + ", actual: " + skipped + ')');
    }
  }

  private EOFException describeEof(final EOFException cause) {
    final String name = this.path.getFileName() != null ? this.path.getFileName().toString() : this.path.toString();
    long size = -1L;
    try {
      size = this.file.length();
    } catch(final IOException ignored) {
    }
    final String hint;
    if(size > 0 && size % FORM1_USER_DATA_SIZE == 0 && size % SECTOR_SIZE != 0) {
      hint = "appears to be a 2048-byte ISO instead of a 2352-byte raw PS1 BIN/CUE image";
    } else {
      hint = "disc image is truncated, incomplete, or corrupted (" + (size >= 0 ? size + " bytes" : "unknown size") + ")";
    }
    final EOFException detailed = new EOFException("Unexpected end of file reading " + name + " (" + hint + ")");
    detailed.initCause(cause);
    return detailed;
  }

  public void read(final byte[] out) throws IOException {
    try {
      this.file.readFully(out);
    } catch(final EOFException e) {
      throw this.describeEof(e);
    }
  }

  public void read(final byte[] out, final int offset, final int length) throws IOException {
    try {
      this.file.readFully(out, offset, length);
    } catch(final EOFException e) {
      throw this.describeEof(e);
    }
  }

  public byte[] readSectors(int sector, final int length, final boolean raw) {
    if(length < 0) {
      throw new IllegalArgumentException("Negative read length: " + length);
    }

    if(length == 0) {
      return new byte[0];
    }

    int sectorsRead = 0;
    int dataRead = 0;
    boolean endOfRecord = false;
    final long sectorCount = ((long)length + 0x7ffL) / 0x800L;

    try {
      final byte[] sectorData = new byte[SECTOR_SIZE];
      byte[] data = raw ? new byte[Math.toIntExact(SECTOR_SIZE * sectorCount)] : new byte[length];

      while(!endOfRecord) {
        this.seekSectorRaw(sector);
        this.read(sectorData);

        final int sectorSize;
        if(raw) {
          sectorSize = SECTOR_SIZE;
          System.arraycopy(sectorData, 0, data, dataRead, sectorSize);
          dataRead += sectorSize;
          sectorsRead++;
          endOfRecord = sectorsRead >= sectorCount;
        } else {
          final boolean isForm2 = ((sectorData[16 + 2] >>> 5) & 1) != 0;
          sectorSize = isForm2 ? FORM2_USER_DATA_SIZE : FORM1_USER_DATA_SIZE;
          final int toCopy = Math.min(sectorSize, length - dataRead);
          System.arraycopy(sectorData, USER_DATA_OFFSET, data, dataRead, toCopy);
          dataRead += toCopy;
          sectorsRead++;
          endOfRecord = dataRead >= length;
        }

        sector++;
      }

      return data;
    } catch(final IOException e) {
      throw new RuntimeException(e);
    }
  }

  @Override
  public String toString() {
    return "ISO Reader " + this.path;
  }
}
