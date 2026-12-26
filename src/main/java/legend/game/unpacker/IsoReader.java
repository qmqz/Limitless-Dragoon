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

  public byte[] readSectors(final int sector, final int length, final boolean raw) {
    if(length < 0) {
      throw new IllegalArgumentException("Negative read length: " + length);
    }

    if(length == 0) {
      return new byte[0];
    }

    try {
      this.seekSectorRaw(sector);
      if(raw) {
        // Movies and XA include entire consecutive sectors. Read straight into
        // the result, bounding native I/O buffers for large movies.
        final long sectorCount = ((long)length + FORM1_USER_DATA_SIZE - 1) / FORM1_USER_DATA_SIZE;
        final byte[] data = new byte[Math.toIntExact(SECTOR_SIZE * sectorCount)];
        int offset = 0;
        while(offset < data.length) {
          final int chunk = Math.min(256 * 1024, data.length - offset);
          this.read(data, offset, chunk);
          offset += chunk;
        }
        return data;
      }

      final byte[] sectorData = new byte[SECTOR_SIZE];
      final byte[] data = new byte[length];
      int dataRead = 0;
      while(dataRead < length) {
        this.read(sectorData);
        final boolean isForm2 = (sectorData[18] & 0x20) != 0;
        final int sectorSize = isForm2 ? FORM2_USER_DATA_SIZE : FORM1_USER_DATA_SIZE;
        final int toCopy = Math.min(sectorSize, length - dataRead);
        System.arraycopy(sectorData, USER_DATA_OFFSET, data, dataRead, toCopy);
        dataRead += toCopy;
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
