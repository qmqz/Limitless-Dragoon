package legend.game.unpacker;

import legend.core.MathHelper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.nio.channels.ClosedChannelException;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public class FileBackedFileData extends FileData implements AutoCloseable {
  private static final Logger LOGGER = LogManager.getFormatterLogger(FileBackedFileData.class);
  private static final Set<SharedFile> closeMe = ConcurrentHashMap.newKeySet();

  private static final class SharedFile {
    final RandomAccessFile file;
    final boolean readOnly;
    final AtomicBoolean closed = new AtomicBoolean();

    SharedFile(final RandomAccessFile file, final boolean readOnly) {
      this.file = file;
      this.readOnly = readOnly;
    }

    void close() {
      synchronized(this.file) {
        if(this.closed.compareAndSet(false, true)) {
          closeMe.remove(this);
          try {
            this.file.close();
          } catch(final IOException e) {
            LOGGER.warn("Failed to close file-backed data handle", e);
          }
        }
      }
    }
  }

  public static void closeAll() {
    for(final var iterator = closeMe.iterator(); iterator.hasNext(); ) {
      final SharedFile handle = iterator.next();
      iterator.remove();
      handle.close();
    }
  }

  private final SharedFile shared;
  private final Path path;
  private final long fileOffset;
  private final boolean ownsFile;

  private final byte[] buffer = new byte[4];

  public FileBackedFileData(final Path path, final int offset, final int size) throws FileNotFoundException {
    super(null, 0, validateNonNegative(offset, size));
    this.shared = openForLegacyConstructor(path, offset, size);
    this.path = path;
    this.fileOffset = offset;
    this.ownsFile = true;
  }

  public FileBackedFileData(final Path path, final int offset, final int size, final boolean readOnly) throws IOException {
    this(path, (long)offset, size, readOnly);
  }

  public FileBackedFileData(final Path path, final long offset, final int size) throws IOException {
    this(path, offset, size, false);
  }

  public FileBackedFileData(final Path path, final long offset, final int size, final boolean readOnly) throws IOException {
    super(null, 0, validateNonNegative(offset, size));
    this.shared = openAndValidate(path, offset, size, readOnly);
    this.path = path;
    this.fileOffset = offset;
    this.ownsFile = true;
  }

  public FileBackedFileData(final FileBackedFileData data, final int offset, final int size) {
    this(data, (long)offset, size);
  }

  public FileBackedFileData(final FileBackedFileData data, final long offset, final int size) {
    super(null, 0, validateSlice(data, offset, size));
    this.shared = data.shared;
    this.path = data.path;
    this.fileOffset = offset;
    this.ownsFile = false;
  }

  private static int validateNonNegative(final long offset, final int size) {
    if(offset < 0) {
      throw new IndexOutOfBoundsException("Negative offset " + offset);
    }

    if(size < 0) {
      throw new IndexOutOfBoundsException("Negative size " + size);
    }

    return size;
  }

  private static void validateFileBounds(final long fileLength, final long offset, final int size) {
    if(offset > fileLength || (long)size > fileLength - offset) {
      throw new IndexOutOfBoundsException("File slice [" + offset + ", +" + size + "] out of bounds for file length " + fileLength);
    }
  }

  private static int validateSlice(final FileBackedFileData data, final long offset, final int size) {
    validateNonNegative(offset, size);

    if(offset < data.fileOffset) {
      throw new IndexOutOfBoundsException("Slice offset " + offset + " before parent offset " + data.fileOffset);
    }

    final long relativeOffset = offset - data.fileOffset;
    if(relativeOffset > (long)data.size() - size) {
      throw new IndexOutOfBoundsException("Slice end " + (relativeOffset + size) + " out of bounds " + data.size());
    }

    return size;
  }

  private static SharedFile openForLegacyConstructor(final Path path, final long offset, final int size) throws FileNotFoundException {
    try {
      return openAndValidate(path, offset, size, false);
    } catch(final FileNotFoundException e) {
      throw e;
    } catch(final IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static SharedFile openAndValidate(final Path path, final long offset, final int size, final boolean readOnly) throws IOException {
    final RandomAccessFile raf = new RandomAccessFile(path.toFile(), readOnly ? "r" : "rw");
    try {
      validateFileBounds(raf.length(), offset, size);
    } catch(final IOException | RuntimeException e) {
      try {
        raf.close();
      } catch(final IOException suppressed) {
        e.addSuppressed(suppressed);
      }
      throw e;
    }

    final SharedFile handle = new SharedFile(raf, readOnly);
    closeMe.add(handle);
    return handle;
  }

  public boolean isReadOnly() {
    return this.shared.readOnly;
  }

  public boolean isClosed() {
    return this.shared.closed.get();
  }

  /**
   * Closes the underlying file handle if this instance owns it (constructed from a {@link Path}).
   * Calling {@code close()} on a slice view is a no-op so it does not invalidate the owner or sibling slices.
   * Safe to call multiple times.
   */
  @Override
  public void close() {
    if(this.ownsFile) {
      this.shared.close();
    }
  }

  @Override
  protected void checkBounds(final int offset, final int size) {
    if(offset < 0) {
      throw new IndexOutOfBoundsException("Negative offset " + offset);
    }

    if(size < 0) {
      throw new IndexOutOfBoundsException("Negative size " + size);
    }

    if((long)offset + (long)size > this.size()) {
      throw new IndexOutOfBoundsException("Read end " + ((long)offset + (long)size) + " out of bounds " + this.size());
    }
  }

  private void ensureOpen() {
    if(this.shared.closed.get()) {
      throw new UncheckedIOException(new ClosedChannelException());
    }
  }

  private void ensureWritable() {
    if(this.shared.readOnly) {
      throw new UnsupportedOperationException("Cannot write to read-only FileBackedFileData: " + this.path);
    }
  }

  @Override
  public FileData slice(final int offset, final int size) {
    this.checkBounds(offset, size);
    return new FileBackedFileData(this, this.fileOffset + offset, size);
  }

  public FileBackedFileData slice(final long offset, final int size) {
    validateNonNegative(offset, size);

    if(offset > (long)this.size() - size) {
      throw new IndexOutOfBoundsException("Slice end " + (offset + size) + " out of bounds " + this.size());
    }

    return new FileBackedFileData(this, this.fileOffset + offset, size);
  }

  @Override
  public byte[] getBytes() {
    synchronized(this.shared.file) {
      this.ensureOpen();
      try {
        this.shared.file.seek(this.fileOffset);
        final byte[] data = new byte[this.size()];
        this.shared.file.readFully(data);
        return data;
      } catch(final IOException e) {
        throw new RuntimeException(e);
      }
    }
  }

  @Override
  public void read(final int srcOffset, final byte[] dest, final int destOffset, final int size) {
    this.checkBounds(srcOffset, size);
    synchronized(this.shared.file) {
      this.ensureOpen();
      try {
        this.shared.file.seek(this.fileOffset + srcOffset);
        this.shared.file.readFully(dest, destOffset, size);
      } catch(final IOException e) {
        throw new RuntimeException(e);
      }
    }
  }

  void copyTo(final int srcOffset, final FileBackedFileData dest, final int destOffset, final int size) {
    this.ensureOpen();
    dest.ensureWritable();
    dest.ensureOpen();
    // Compare absolute positions so overlapping slices work even through separate file handles.
    final long distance = dest.fileOffset + destOffset - (this.fileOffset + srcOffset);
    final boolean backwards = distance > 0 && distance < size;
    final byte[] chunk = new byte[Math.min(size, 64 * 1024)];
    for(int remaining = size; remaining > 0; ) {
      final int count = Math.min(remaining, chunk.length);
      final int offset = backwards ? remaining - count : size - remaining;
      this.read(srcOffset + offset, chunk, 0, count);
      dest.write(0, chunk, destOffset + offset, count);
      remaining -= count;
    }
  }

  @Override
  public void write(final int srcOffset, final byte[] src, final int destOffset, final int size) {
    this.ensureWritable();
    this.checkBounds(destOffset, size);
    synchronized(this.shared.file) {
      this.ensureOpen();
      try {
        this.shared.file.seek(this.fileOffset + destOffset);
        this.shared.file.write(src, srcOffset, size);
      } catch(final IOException e) {
        throw new RuntimeException(e);
      }
    }
  }

  @Override
  public byte readByte(final int offset) {
    this.checkBounds(offset, 1);
    synchronized(this.shared.file) {
      this.ensureOpen();
      try {
        this.shared.file.seek(this.fileOffset + offset);
        return this.shared.file.readByte();
      } catch(final IOException e) {
        throw new RuntimeException(e);
      }
    }
  }

  @Override
  public void writeByte(final int offset, final int val) {
    this.ensureWritable();
    this.checkBounds(offset, 1);
    synchronized(this.shared.file) {
      this.ensureOpen();
      try {
        this.shared.file.seek(this.fileOffset + offset);
        this.shared.file.write(val);
      } catch(final IOException e) {
        throw new RuntimeException(e);
      }
    }
  }

  @Override
  public short readShort(final int offset) {
    this.checkBounds(offset, 2);
    synchronized(this.shared.file) {
      this.ensureOpen();
      try {
        this.shared.file.seek(this.fileOffset + offset);
        this.shared.file.readFully(this.buffer, 0, 2);
        return MathHelper.getShort(this.buffer, 0);
      } catch(final IOException e) {
        throw new RuntimeException(e);
      }
    }
  }

  @Override
  public void writeShort(final int offset, final int val) {
    this.ensureWritable();
    this.checkBounds(offset, 2);
    synchronized(this.shared.file) {
      this.ensureOpen();
      try {
        this.shared.file.seek(this.fileOffset + offset);
        MathHelper.setShort(this.buffer, 0, (short)val);
        this.shared.file.write(this.buffer, 0, 2);
      } catch(final IOException e) {
        throw new RuntimeException(e);
      }
    }
  }

  @Override
  public int readInt(final int offset) {
    this.checkBounds(offset, 4);
    synchronized(this.shared.file) {
      this.ensureOpen();
      try {
        this.shared.file.seek(this.fileOffset + offset);
        this.shared.file.readFully(this.buffer, 0, 4);
        return MathHelper.getInt(this.buffer, 0);
      } catch(final IOException e) {
        throw new RuntimeException(e);
      }
    }
  }

  @Override
  public void writeInt(final int offset, final int val) {
    this.ensureWritable();
    this.checkBounds(offset, 4);
    synchronized(this.shared.file) {
      this.ensureOpen();
      try {
        this.shared.file.seek(this.fileOffset + offset);
        MathHelper.setInt(this.buffer, 0, val);
        this.shared.file.write(this.buffer, 0, 4);
      } catch(final IOException e) {
        throw new RuntimeException(e);
      }
    }
  }

  @Override
  public void writeAscii(final int offset, final String val, final int lengthSize) {
    throw new RuntimeException("No can do");
  }

  @Override
  public String readAscii(final int offset, final int lengthSize) {
    throw new RuntimeException("No can do");
  }

  @Override
  public String readFixedLengthAscii(final int offset, final int length) {
    throw new RuntimeException("No can do");
  }

  @Override
  public void write(final OutputStream out) throws IOException {
    out.write(this.getBytes());
  }
}
