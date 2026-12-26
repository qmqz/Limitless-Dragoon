package legend.game.android;

import android.util.Log;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Arrays;

/**
 * Moves the extracted files/ tree between storage roots (internal ↔ SD
 * app dir). Copy-then-verify-then-delete, and safe to interrupt anywhere:
 * the unpacker's version file is copied last and deleted first, so a tree
 * that has one is never a half-copied or half-deleted one. Once a copy is
 * verified, the source is only leftovers and is never copied from again.
 */
public final class DataMigration {
  private static final String TAG = "SC-Migrate";
  private static final String VERSION_FILE = "version";

  public interface Progress {
    void update(long copiedBytes, long totalBytes);
  }

  /** Remembers across restarts which copy was verified. Must be on disk before {@link #set} returns. */
  public interface VerifiedMarker {
    String get();
    void set(String value) throws IOException;
  }

  public enum Result {
    /** The destination is complete and the source is gone. */
    DONE,
    /** The destination is complete, but some of the source couldn't be deleted. */
    LEFTOVERS,
    /** The verified copy isn't there (another SD card?) and the source is no longer complete. Nothing was touched. */
    COPY_MISSING,
  }

  private DataMigration() { }

  /** Whether the tree was completely unpacked and hasn't started to be deleted */
  public static boolean isComplete(final Path root) {
    return Files.isRegularFile(root.resolve(VERSION_FILE));
  }

  /**
   * Copy {@code src} to {@code dst}, verify file count and byte total, then
   * delete {@code src}, or finish an earlier move that was interrupted.
   * Throws on any copy or verification failure — the partial destination is
   * removed and {@code src} is untouched. Never throws once the copy is verified.
   */
  public static Result moveTree(final Path src, final Path dst, final VerifiedMarker marker, final Progress progress) throws IOException {
    if(src.toAbsolutePath().normalize().equals(dst.toAbsolutePath().normalize())) {
      throw new IOException("Refusing to move " + src + " onto itself");
    }

    // SD card paths contain the card's ID, so this also tells cards apart
    final String move = src.toAbsolutePath().normalize() + "\n" + dst.toAbsolutePath().normalize();
    final String verified = marker.get();

    final boolean sourceComplete = isComplete(src);
    final boolean destinationComplete = isComplete(dst);
    // A different card may have its own version file. For unmarked legacy
    // moves, verify every surviving file even if the version was deleted.
    if(destinationComplete && (move.equals(verified) || (verified == null || sourceComplete) && containsAll(src, dst))) {
      Log.i(TAG, "Copy at " + dst + " is already complete, removing what is left of " + src);
      return deleteSource(src);
    }

    if(!sourceComplete) {
      Log.w(TAG, "Verified copy is missing and " + src + " is incomplete, leaving both alone");
      return Result.COPY_MISSING;
    }

    copyTree(src, dst, progress);

    try {
      marker.set(move);
    } catch(final IOException e) {
      deleteTreeQuietly(dst);
      throw e;
    }

    return deleteSource(src);
  }

  private static void copyTree(final Path src, final Path dst, final Progress progress) throws IOException {
    final long[] total = measure(src);
    Log.i(TAG, "Moving " + total[0] + " files (" + total[1] + " bytes) from " + src + " to " + dst);

    // What an interrupted copy left behind would fail the verification
    deleteTree(dst);

    try {
      final Path version = src.resolve(VERSION_FILE);
      Files.walkFileTree(src, new SimpleFileVisitor<>() {
        private long copied;
        private long lastUpdate = System.nanoTime();

        @Override
        public FileVisitResult preVisitDirectory(final Path dir, final BasicFileAttributes attrs) throws IOException {
          Files.createDirectories(dst.resolve(src.relativize(dir).toString()));
          return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFile(final Path file, final BasicFileAttributes attrs) throws IOException {
          if(file.equals(version)) {
            return FileVisitResult.CONTINUE;
          }

          Files.copy(file, dst.resolve(src.relativize(file).toString()), StandardCopyOption.REPLACE_EXISTING);
          this.copied += attrs.size();
          // Each update queues a UI task. Coalesce bursts of small files.
          final long now = System.nanoTime();
          if(progress != null && now - this.lastUpdate >= 50_000_000L && this.copied < total[1]) {
            this.lastUpdate = now;
            progress.update(this.copied, total[1]);
          }
          return FileVisitResult.CONTINUE;
        }
      });

      if(Files.exists(version)) {
        Files.copy(version, dst.resolve(VERSION_FILE), StandardCopyOption.REPLACE_EXISTING);
      }

      // Verify the copy before the source is touched: file count and byte
      // total must match the pre-scan.
      final long[] result = measure(dst);
      if(!Arrays.equals(result, total)) {
        throw new IOException("Verification failed: copied " + result[0] + "/" + total[0]
          + " files, " + result[1] + "/" + total[1] + " bytes");
      }
      if(progress != null) {
        progress.update(result[1], total[1]);
      }
    } catch(final IOException | RuntimeException e) {
      deleteTreeQuietly(dst);
      throw e instanceof IOException ? (IOException)e : new IOException(e);
    }
  }

  /** Never fails the move: the copy is complete, so what can't be deleted only wastes space. */
  private static Result deleteSource(final Path src) {
    try {
      deleteTree(src);
      Log.i(TAG, "Migration complete, source removed");
      return Result.DONE;
    } catch(final IOException | RuntimeException e) {
      Log.w(TAG, "Couldn't remove all of " + src + ", trying again next start", e);
      return Result.LEFTOVERS;
    }
  }

  /** File count and byte total */
  private static long[] measure(final Path root) throws IOException {
    final long[] total = {0, 0};
    Files.walkFileTree(root, new SimpleFileVisitor<>() {
      @Override
      public FileVisitResult visitFile(final Path file, final BasicFileAttributes attrs) {
        total[0]++;
        total[1] += attrs.size();
        return FileVisitResult.CONTINUE;
      }
    });
    return total;
  }

  /** Version 2.0 kept no marker and deleted in any order. If the copy has every file the source has, the source is leftovers. */
  private static boolean containsAll(final Path src, final Path dst) throws IOException {
    final boolean[] same = {true};
    Files.walkFileTree(src, new SimpleFileVisitor<>() {
      private final byte[] original = new byte[32768];
      private final byte[] replica = new byte[32768];

      @Override
      public FileVisitResult visitFile(final Path file, final BasicFileAttributes attrs) throws IOException {
        final Path copy = dst.resolve(src.relativize(file).toString());
        same[0] = attrs.isRegularFile() && Files.isRegularFile(copy) && Files.size(copy) == attrs.size();
        if(same[0]) {
          try(final DataInputStream in = new DataInputStream(Files.newInputStream(file));
              final DataInputStream out = new DataInputStream(Files.newInputStream(copy))) {
            long remaining = attrs.size();
            while(remaining > 0) {
              final int count = (int)Math.min(remaining, this.original.length);
              in.readFully(this.original, 0, count);
              out.readFully(this.replica, 0, count);
              if(!Arrays.equals(this.original, this.replica)) {
                same[0] = false;
                break;
              }
              remaining -= count;
            }
          }
        }
        return same[0] ? FileVisitResult.CONTINUE : FileVisitResult.TERMINATE;
      }
    });
    return same[0];
  }

  /** Deletes the version file first, and nothing else if that fails. Then deletes all it can before throwing. */
  private static void deleteTree(final Path root) throws IOException {
    if(!Files.exists(root)) {
      return;
    }

    Files.deleteIfExists(root.resolve(VERSION_FILE));

    final IOException[] failure = {null};
    Files.walkFileTree(root, new SimpleFileVisitor<>() {
      private void delete(final Path path) {
        try {
          Files.delete(path);
        } catch(final IOException e) {
          if(failure[0] == null) {
            failure[0] = e;
          }
        }
      }

      @Override
      public FileVisitResult visitFile(final Path file, final BasicFileAttributes attrs) {
        this.delete(file);
        return FileVisitResult.CONTINUE;
      }

      @Override
      public FileVisitResult visitFileFailed(final Path file, final IOException e) {
        if(failure[0] == null) {
          failure[0] = e;
        }
        return FileVisitResult.CONTINUE;
      }

      @Override
      public FileVisitResult postVisitDirectory(final Path dir, final IOException e) {
        this.delete(dir);
        return FileVisitResult.CONTINUE;
      }
    });

    if(failure[0] != null) {
      throw failure[0];
    }
  }

  private static void deleteTreeQuietly(final Path root) {
    try {
      deleteTree(root);
    } catch(final IOException | RuntimeException e) {
      Log.w(TAG, "Failed to clean up " + root, e);
    }
  }
}
