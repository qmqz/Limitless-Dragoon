package legend.game.unpacker;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.EOFException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.ClosedChannelException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileBackedFileDataTest {
  @TempDir
  Path tempDir;

  @AfterEach
  void cleanupHandles() {
    FileBackedFileData.closeAll();
  }

  private static byte[] patternBytes(final int length) {
    final byte[] data = new byte[length];
    for(int i = 0; i < length; i++) {
      data[i] = (byte)((i * 37 + 19) & 0xff);
    }
    return data;
  }

  private Path writeTempFile(final String name, final byte[] bytes) throws IOException {
    final Path path = this.tempDir.resolve(name);
    Files.write(path, bytes);
    return path;
  }

  @Test
  void readsAndWritesPrimitivesAndArrays() throws IOException {
    final byte[] initial = patternBytes(64);
    final Path file = this.writeTempFile("rw.bin", initial);

    try(final FileBackedFileData data = new FileBackedFileData(file, 0, initial.length)) {
      assertFalse(data.isReadOnly());
      assertArrayEquals(initial, data.getBytes());

      final byte[] out = new byte[16];
      data.read(10, out, 4, 8);
      assertArrayEquals(Arrays.copyOfRange(initial, 10, 18), Arrays.copyOfRange(out, 4, 12));

      data.writeByte(0, 0x5a);
      assertEquals((byte)0x5a, data.readByte(0));

      data.writeShort(2, (short)0x1234);
      assertEquals((short)0x1234, data.readShort(2));

      data.writeInt(4, 0x78563412);
      assertEquals(0x78563412, data.readInt(4));

      final byte[] replacement = {1, 2, 3, 4, 5};
      data.write(1, replacement, 20, 3);
      final byte[] verify = new byte[3];
      data.read(20, verify, 0, 3);
      assertArrayEquals(new byte[]{2, 3, 4}, verify);
    }
  }

  @Test
  void readOnlyModeAllowsReadsAndRejectsWrites() throws IOException {
    final byte[] initial = patternBytes(48);
    final Path file = this.writeTempFile("ro.bin", initial);
    final boolean markedReadOnly = file.toFile().setReadOnly();

    try(final FileBackedFileData data = new FileBackedFileData(file, 4, 32, true)) {
      assertTrue(data.isReadOnly());
      assertArrayEquals(Arrays.copyOfRange(initial, 4, 36), data.getBytes());
      assertThrows(UnsupportedOperationException.class, () -> data.writeByte(0, 1));
      assertThrows(UnsupportedOperationException.class, () -> data.writeShort(0, 1));
      assertThrows(UnsupportedOperationException.class, () -> data.writeInt(0, 1));
      assertThrows(UnsupportedOperationException.class, () -> data.write(0, new byte[]{1, 2}, 0, 2));

      final FileData slice = data.slice(4, 12);
      assertArrayEquals(Arrays.copyOfRange(initial, 8, 20), slice.getBytes());
      assertThrows(UnsupportedOperationException.class, () -> slice.writeByte(0, 9));
    } finally {
      if(markedReadOnly) {
        file.toFile().setWritable(true);
      }
    }
  }

  @Test
  void validatesSliceAndOperationBoundsWithoutOverflowOrLeaks() throws IOException {
    final byte[] initial = patternBytes(64);
    final Path file = this.writeTempFile("bounds.bin", initial);

    assertThrows(IndexOutOfBoundsException.class, () -> new FileBackedFileData(file, -1, 10));
    assertThrows(IndexOutOfBoundsException.class, () -> new FileBackedFileData(file, 0, -1));
    assertThrows(IndexOutOfBoundsException.class, () -> new FileBackedFileData(file, 60, 10));
    assertThrows(IndexOutOfBoundsException.class, () -> new FileBackedFileData(file, Long.MAX_VALUE, 1, true));
    assertThrows(IndexOutOfBoundsException.class, () -> new FileBackedFileData(file, 10L, Integer.MAX_VALUE, true));

    try(final FileBackedFileData parent = new FileBackedFileData(file, 8L, 32, true)) {
      final FileData nested = parent.slice(4, 16).slice(2, 8);
      assertArrayEquals(Arrays.copyOfRange(initial, 14, 22), nested.getBytes());

      final FileBackedFileData longSlice = parent.slice(6L, 10);
      assertArrayEquals(Arrays.copyOfRange(initial, 14, 24), longSlice.getBytes());

      assertArrayEquals(Arrays.copyOfRange(initial, 28, 40), parent.slice(20).getBytes());

      assertThrows(IndexOutOfBoundsException.class, () -> parent.slice(-1, 4));
      assertThrows(IndexOutOfBoundsException.class, () -> parent.slice(0, -1));
      assertThrows(IndexOutOfBoundsException.class, () -> parent.slice(20, 13));
      assertThrows(IndexOutOfBoundsException.class, () -> parent.slice(Integer.MAX_VALUE, 10));
      assertThrows(IndexOutOfBoundsException.class, () -> parent.slice(10L, 25));
      assertThrows(IndexOutOfBoundsException.class, () -> new FileBackedFileData(parent, 7, 4));
      assertThrows(IndexOutOfBoundsException.class, () -> new FileBackedFileData(parent, 8, 33));

      assertThrows(IndexOutOfBoundsException.class, () -> nested.read(7, new byte[4], 0, 2));
      assertThrows(IndexOutOfBoundsException.class, () -> nested.read(Integer.MAX_VALUE, new byte[4], 0, 4));
      assertThrows(IndexOutOfBoundsException.class, () -> nested.readByte(-1));
      assertThrows(IndexOutOfBoundsException.class, () -> nested.readByte(8));
      assertThrows(IndexOutOfBoundsException.class, () -> nested.readShort(7));
      assertThrows(IndexOutOfBoundsException.class, () -> nested.readInt(5));
    }

    // Verify failed bounds checks above did not leave an unclosed file handle on Windows
    assertTrue(Files.deleteIfExists(file));
  }

  @Test
  void readFullyDetectsExternalTruncation() throws IOException {
    final byte[] initial = patternBytes(64);
    final Path file = this.writeTempFile("truncate.bin", initial);

    try(final FileBackedFileData data = new FileBackedFileData(file, 0, 64, true)) {
      Files.write(file, Arrays.copyOf(initial, 10), StandardOpenOption.TRUNCATE_EXISTING);

      assertInstanceOf(EOFException.class, assertThrows(RuntimeException.class, data::getBytes).getCause());
      assertInstanceOf(EOFException.class, assertThrows(RuntimeException.class, () -> data.read(0, new byte[20], 0, 20)).getCause());
      assertInstanceOf(EOFException.class, assertThrows(RuntimeException.class, () -> data.readShort(9)).getCause());
      assertInstanceOf(EOFException.class, assertThrows(RuntimeException.class, () -> data.readInt(8)).getCause());
    }
  }

  @Test
  void closeIsIdempotentAndSliceCloseDoesNotCloseOwner() throws IOException {
    final byte[] initial = patternBytes(32);
    final Path file = this.writeTempFile("close.bin", initial);

    final FileBackedFileData owner = new FileBackedFileData(file, 0, 32, true);
    final FileBackedFileData slice = owner.slice(4L, 12);

    slice.close();
    assertFalse(owner.isClosed());
    assertArrayEquals(initial, owner.getBytes());

    owner.close();
    owner.close();
    assertTrue(owner.isClosed());
    assertTrue(slice.isClosed());

    assertInstanceOf(ClosedChannelException.class, assertThrows(UncheckedIOException.class, owner::getBytes).getCause());
    assertInstanceOf(ClosedChannelException.class, assertThrows(UncheckedIOException.class, slice::getBytes).getCause());

    assertTrue(Files.deleteIfExists(file));
  }

  @Test
  void concurrentSliceReadsAreThreadSafe() throws Exception {
    final byte[] initial = patternBytes(4096);
    final Path file = this.writeTempFile("concurrent-reads.bin", initial);

    final int threads = 8;
    final int iterations = 400;
    final CountDownLatch start = new CountDownLatch(1);

    try(final FileBackedFileData owner = new FileBackedFileData(file, 0, initial.length, true);
        final ExecutorService executor = Executors.newFixedThreadPool(threads)) {
      final List<Future<?>> futures = new ArrayList<>();
      for(int t = 0; t < threads; t++) {
        final int threadId = t;
        futures.add(executor.submit(() -> {
          final Random rng = new Random(1000L + threadId);
          start.await();
          for(int i = 0; i < iterations; i++) {
            final int sliceStart = rng.nextInt(initial.length - 64);
            final int sliceLen = 8 + rng.nextInt(56);
            final FileData slice = owner.slice(sliceStart, sliceLen);
            assertArrayEquals(Arrays.copyOfRange(initial, sliceStart, sliceStart + sliceLen), slice.getBytes());

            final int intOffset = rng.nextInt(sliceLen - 4);
            final FileData expectedData = new FileData(initial, sliceStart, sliceLen);
            assertEquals(expectedData.readInt(intOffset), slice.readInt(intOffset));
          }
          return null;
        }));
      }

      start.countDown();
      for(final Future<?> future : futures) {
        future.get(15, TimeUnit.SECONDS);
      }
    }
  }

  @Test
  void concurrentOpenCloseAndCloseAllAreThreadSafe() throws Exception {
    final byte[] initial = patternBytes(256);
    final Path file = this.writeTempFile("concurrent-close.bin", initial);

    final int workers = 6;
    final AtomicBoolean done = new AtomicBoolean();
    final CountDownLatch start = new CountDownLatch(1);

    try(final ExecutorService executor = Executors.newFixedThreadPool(workers + 1)) {
      final Future<?> closer = executor.submit(() -> {
        start.await();
        while(!done.get()) {
          FileBackedFileData.closeAll();
          Thread.onSpinWait();
        }
        return null;
      });

      final List<Future<?>> futures = new ArrayList<>();
      for(int w = 0; w < workers; w++) {
        futures.add(executor.submit(() -> {
          start.await();
          for(int i = 0; i < 150; i++) {
            try(final FileBackedFileData data = new FileBackedFileData(file, 0, initial.length, true)) {
              final FileData slice = data.slice(16, 32);
              assertArrayEquals(Arrays.copyOfRange(initial, 16, 48), slice.getBytes());
            } catch(final UncheckedIOException e) {
              assertInstanceOf(ClosedChannelException.class, e.getCause());
            }
          }
          return null;
        }));
      }

      start.countDown();
      for(final Future<?> future : futures) {
        future.get(15, TimeUnit.SECONDS);
      }
      done.set(true);
      closer.get(15, TimeUnit.SECONDS);
    }
  }
}
