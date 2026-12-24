package legend.game.unpacker;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import legend.core.Async;
import legend.core.DebugHelper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import java.util.stream.StreamSupport;

public final class Loader {
  private Loader() { }

  private static final Logger LOGGER = LogManager.getFormatterLogger(Loader.class);

  private static final Pattern MRG_ENTRY = Pattern.compile("[=;]");

  private static final AtomicInteger LOADING_COUNT = new AtomicInteger();

  private static final long DEFAULT_CACHE_BUDGET_BYTES = 64L * 1024 * 1024; // 64 MB
  private static final long DEFAULT_MAX_CACHE_ENTRY_BYTES = 8L * 1024 * 1024; // 8 MB

  private static final CopyOnWriteArrayList<Path> OVERRIDE_ROOTS = new CopyOnWriteArrayList<>();
  private static final Object CACHE_LOCK = new Object();
  private static final LinkedHashMap<Path, byte[]> FILE_CACHE = new LinkedHashMap<>(64, 0.75f, true);
  private static long cacheBudgetBytes = DEFAULT_CACHE_BUDGET_BYTES;
  private static long maxCacheEntryBytes = DEFAULT_MAX_CACHE_ENTRY_BYTES;
  private static long cachedBytes;

  /**
   * Registers a mod override root directory checked before {@link Unpacker#ROOT}.
   * Most recently registered roots take precedence. Clears the byte cache so subsequent
   * reads observe overridden assets immediately.
   */
  public static void registerOverrideRoot(final Path root) {
    final Path normalized = root.toAbsolutePath().normalize();
    OVERRIDE_ROOTS.remove(normalized);
    OVERRIDE_ROOTS.add(0, normalized);
    clearCache();
  }

  /** Registers an override root that is only used for files that no other override root has */
  public static void registerFallbackOverrideRoot(final Path root) {
    final Path normalized = root.toAbsolutePath().normalize();
    OVERRIDE_ROOTS.remove(normalized);
    OVERRIDE_ROOTS.add(normalized);
    clearCache();
  }

  public static void removeOverrideRoot(final Path root) {
    if(OVERRIDE_ROOTS.remove(root.toAbsolutePath().normalize())) {
      clearCache();
    }
  }

  public static void clearOverrideRoots() {
    OVERRIDE_ROOTS.clear();
    clearCache();
  }

  public static List<Path> getOverrideRoots() {
    return Collections.unmodifiableList(OVERRIDE_ROOTS);
  }

  public static void setCacheBudgetBytes(final long budgetBytes) {
    synchronized(CACHE_LOCK) {
      cacheBudgetBytes = Math.max(0L, budgetBytes);
      evictToBudgetLocked();
    }
  }

  public static long getCacheBudgetBytes() {
    synchronized(CACHE_LOCK) {
      return cacheBudgetBytes;
    }
  }

  public static long getCacheUsedBytes() {
    synchronized(CACHE_LOCK) {
      return cachedBytes;
    }
  }

  public static int getCacheEntryCount() {
    synchronized(CACHE_LOCK) {
      return FILE_CACHE.size();
    }
  }

  public static void setMaxCacheEntryBytes(final long maxEntryBytes) {
    synchronized(CACHE_LOCK) {
      maxCacheEntryBytes = Math.max(0L, maxEntryBytes);
    }
  }

  public static void invalidate(final Path path) {
    final Path key = path.toAbsolutePath().normalize();
    synchronized(CACHE_LOCK) {
      final byte[] removed = FILE_CACHE.remove(key);
      if(removed != null) {
        cachedBytes -= removed.length;
      }
    }
  }

  public static void clearCache() {
    synchronized(CACHE_LOCK) {
      FILE_CACHE.clear();
      cachedBytes = 0L;
    }
  }

  private static void evictToBudgetLocked() {
    if(cachedBytes <= cacheBudgetBytes) {
      return;
    }
    final Iterator<Map.Entry<Path, byte[]>> it = FILE_CACHE.entrySet().iterator();
    while(cachedBytes > cacheBudgetBytes && it.hasNext()) {
      final Map.Entry<Path, byte[]> entry = it.next();
      cachedBytes -= entry.getValue().length;
      it.remove();
    }
  }

  private static Path resolveRelative(final String relativePath) {
    if(!OVERRIDE_ROOTS.isEmpty()) {
      for(final Path root : OVERRIDE_ROOTS) {
        final Path candidate = root.resolve(relativePath).normalize();
        if(candidate.startsWith(root) && Files.exists(candidate)) {
          return candidate;
        }
      }
    }
    return Unpacker.ROOT.resolve(relativePath);
  }

  public static Path resolve(final String name) {
    return resolveRelative(fixPath(name));
  }

  public static Path resolve(final Path name) {
    if(name.isAbsolute()) {
      return name;
    }
    return resolveRelative(fixPath(name.toString()));
  }

  public static Path resolveRetail(final String name) {
    return Unpacker.ROOT.resolve(fixPath(name));
  }

  private static byte[] readBytesCached(final Path path) throws IOException {
    final Path key = path.toAbsolutePath().normalize();
    synchronized(CACHE_LOCK) {
      final byte[] cached = FILE_CACHE.get(key);
      if(cached != null) {
        LOGGER.debug("Cache hit for file %s (%d bytes)", path, cached.length);
        return cached.clone();
      }
    }

    final byte[] bytes = Files.readAllBytes(path);
    synchronized(CACHE_LOCK) {
      if(cacheBudgetBytes > 0L && bytes.length <= maxCacheEntryBytes && bytes.length <= cacheBudgetBytes) {
        final byte[] previous = FILE_CACHE.put(key, bytes);
        if(previous != null) {
          cachedBytes -= previous.length;
        }
        cachedBytes += bytes.length;
        evictToBudgetLocked();
        return bytes.clone();
      }
    }
    return bytes;
  }

  public static FileData loadFileSync(final Path path) {
    LOGGER.info("Loading file %s", path);

    try {
      return new FileData(readBytesCached(path));
    } catch(final IOException e) {
      throw new RuntimeException("Failed to load file " + path, e);
    }
  }

  public static FileData loadFileSync(final String name) {
    return loadFileSync(resolve(name));
  }

  public static CompletableFuture<FileData> loadFile(final Path path) {
    final int total = LOADING_COUNT.incrementAndGet();
    if(LOGGER.isDebugEnabled()) {
      final StackWalker.StackFrame frame = DebugHelper.getCallerFrame();
      LOGGER.debug("Queueing file %s (total queued: %d) from %s.%s(%s:%d)", path, total, frame.getClassName(), frame.getMethodName(), frame.getFileName(), frame.getLineNumber());
    } else {
      LOGGER.info("Queueing file %s (total queued: %d)", path, total);
    }

    return Async
      .run(() -> loadFileSync(path))
      .exceptionally(t -> onFileLoadingException(t, path.toString()))
      .whenComplete((result, exception) -> {
        final int remaining = LOADING_COUNT.decrementAndGet();
        LOGGER.info("File %s loaded (remaining queued: %d)", path, remaining);
      })
    ;
  }

  public static CompletableFuture<FileData> loadFile(final String name) {
    final int total = LOADING_COUNT.incrementAndGet();
    LOGGER.info("Queueing file %s (total queued: %d)", name, total);

    return Async
      .run(() -> loadFileSync(name))
      .exceptionally(t -> onFileLoadingException(t, name))
      .whenComplete((result, exception) -> {
        final int remaining = LOADING_COUNT.decrementAndGet();
        LOGGER.info("File %s loaded (remaining queued: %d)", name, remaining);
      })
    ;
  }

  public static CompletableFuture<List<FileData>> loadFiles(final String... files) {
    final int total = LOADING_COUNT.updateAndGet(i -> i + files.length);
    LOGGER.info("Queueing files %s (total queued: %d)", Arrays.toString(files), total);

    final FileData[] data = new FileData[files.length];
    final CompletableFuture<FileData>[] futures = new CompletableFuture[files.length];
    for(int i = 0; i < files.length; i++) {
      final int finalI = i;
      futures[i] = Async.run(() -> data[finalI] = loadFileSync(files[finalI]));
    }

    return CompletableFuture.allOf(futures)
      .thenApply(v -> List.of(data))
      .exceptionally(t -> onFileLoadingException(t, Arrays.toString(files)))
      .whenComplete((result, exception) -> {
        final int remaining = LOADING_COUNT.updateAndGet(i -> i - files.length);
        LOGGER.info("Files %s loaded (remaining queued: %d)", Arrays.toString(files), remaining);
      })
    ;
  }

  public static CompletableFuture<List<FileData>> loadFiles(final Path... files) {
    final int total = LOADING_COUNT.updateAndGet(i -> i + files.length);
    LOGGER.info("Queueing files %s (total queued: %d)", Arrays.toString(files), total);

    final FileData[] data = new FileData[files.length];
    final CompletableFuture<FileData>[] futures = new CompletableFuture[files.length];
    for(int i = 0; i < files.length; i++) {
      final int finalI = i;
      futures[i] = Async.run(() -> data[finalI] = loadFileSync(files[finalI]));
    }

    return CompletableFuture.allOf(futures)
      .thenApply(v -> List.of(data))
      .exceptionally(t -> onFileLoadingException(t, Arrays.toString(files)))
      .whenComplete((result, exception) -> {
        final int remaining = LOADING_COUNT.updateAndGet(i -> i - files.length);
        LOGGER.info("Files %s loaded (remaining queued: %d)", Arrays.toString(files), remaining);
      })
    ;
  }

  public static CompletableFuture<List<FileData>> loadDirectory(final String name) {
    final int total = LOADING_COUNT.incrementAndGet();
    LOGGER.info("Queueing directory %s (total queued: %d)", name, total);

    return Async
      .run(() -> loadDirectorySync(name))
      .exceptionally(t -> onFileLoadingException(t, name))
      .whenComplete((result, exception) -> {
        final int remaining = LOADING_COUNT.decrementAndGet();
        LOGGER.info("Directory %s loaded (remaining queued: %d)", name, remaining);
      })
    ;
  }

  public static CompletableFuture<List<FileData>> loadDirectory(final Path dir) {
    final int total = LOADING_COUNT.incrementAndGet();

    if(LOGGER.isDebugEnabled()) {
      final StackWalker.StackFrame frame = DebugHelper.getCallerFrame();
      LOGGER.debug("Queueing directory %s (total queued: %d) from %s.%s(%s:%d)", dir, total, frame.getClassName(), frame.getMethodName(), frame.getFileName(), frame.getLineNumber());
    } else {
      LOGGER.info("Queueing directory %s (total queued: %d)", dir, total);
    }

    return Async.run(() -> loadDirectorySync(dir))
      .exceptionally(t -> onFileLoadingException(t, dir.toString()))
      .whenComplete((result, exception) -> {
        final int remaining = LOADING_COUNT.decrementAndGet();
        LOGGER.info("Directory %s loaded (remaining queued: %d)", dir, remaining);
      })
    ;
  }

  private static <T> T onFileLoadingException(final Throwable t, final String path) {
    LOGGER.error("Failed to load " + path, t);
    return null;
  }

  public static List<FileData> loadDirectorySync(final String name) {
    return loadDirectorySync(resolve(name));
  }

  public static List<FileData> loadDirectorySync(final Path dir) {
    LOGGER.info("Loading directory %s", dir);

    final Path mrg = dir.resolve("mrg");

    if(Files.exists(mrg)) {
      try(final BufferedReader reader = Files.newBufferedReader(mrg)) {
        final Int2IntMap fileMap = new Int2IntOpenHashMap();
        fileMap.defaultReturnValue(-1);
        final Int2IntMap virtualSizeMap = new Int2IntOpenHashMap();
        int maxVirtual = -1;

        String line;
        while((line = reader.readLine()) != null) {
          if(line.isBlank()) {
            continue;
          }

          final String[] parts = MRG_ENTRY.split(line);

          if(parts.length != 3) {
            throw new RuntimeException("Invalid MRG entry! " + line);
          }

          final int virtual = Integer.parseInt(parts[0]);
          if(virtual < 0) {
            throw new RuntimeException("Invalid negative MRG virtual index " + virtual + " in " + dir);
          }
          if(virtual > maxVirtual) {
            maxVirtual = virtual;
          }

          // Indicates no file
          if(parts[1].isBlank()) {
            fileMap.put(virtual, -1);
            virtualSizeMap.put(virtual, 0);
            continue;
          }

          final int real = Integer.parseInt(parts[1]);
          if(real < -1) {
            throw new RuntimeException("Invalid negative MRG real index " + real + " in " + dir);
          }
          fileMap.put(virtual, real);
          virtualSizeMap.put(virtual, Integer.parseInt(parts[2]));
        }

        final List<FileData> files = maxVirtual < 0
          ? new ArrayList<>()
          : new ArrayList<>(Collections.nCopies(maxVirtual + 1, null));

        // Add real files indexed directly by virtual slot
        final IntSet regularFiles = new IntOpenHashSet();
        for(final var entry : fileMap.int2IntEntrySet()) {
          final int virtual = entry.getIntKey();
          final int real = entry.getIntValue();

          if(real == -1 || virtual != real) {
            continue;
          }

          try {
            final Path file = dir.resolve(String.valueOf(real));
            if(Files.isRegularFile(file)) {
              regularFiles.add(real);
              files.set(virtual, new FileData(readBytesCached(file)));
            } else if(Files.isDirectory(file)) {
              files.set(virtual, new FileData(new byte[0]));
            }
          } catch(final IOException e) {
            throw new RuntimeException("Failed to load directory " + dir, e);
          }
        }

        // Resolve virtual files with cycle and missing-target detection
        final IntSet visited = new IntOpenHashSet();
        for(final var entry : fileMap.int2IntEntrySet()) {
          final int virtual = entry.getIntKey();
          int real = entry.getIntValue();

          if(virtual == real || real == -1) {
            continue;
          }

          visited.clear();
          visited.add(virtual);

          while(real != -1) {
            if(!fileMap.containsKey(real)) {
              throw new RuntimeException("MRG entry " + virtual + " references missing entry " + real + " in " + dir);
            }
            if(!visited.add(real)) {
              throw new RuntimeException("Cycle detected in MRG file " + dir + " starting at entry " + virtual + " (revisited " + real + ")");
            }
            final int next = fileMap.get(real);
            if(next == real) {
              break;
            }
            real = next;
          }

          if(real == -1) {
            continue;
          }

          final FileData realData = real >= 0 && real < files.size() ? files.get(real) : null;
          if(realData != null && regularFiles.contains(real)) {
            files.set(virtual, FileData.virtual(realData, virtualSizeMap.get(virtual), real));
          }
        }

        return files;
      } catch(final IOException e) {
        throw new RuntimeException("Failed to load directory " + dir, e);
      }
    }

    try(final DirectoryStream<Path> ds = Files.newDirectoryStream(dir)) {
      final List<FileData> files = new ArrayList<>();

      StreamSupport.stream(ds.spliterator(), false)
        .filter(Files::isRegularFile)
        .sorted((path1, path2) -> {
          final String filename1 = path1.getFileName().toString();
          final String filename2 = path2.getFileName().toString();

          try {
            return Integer.compare(Integer.parseInt(filename1), Integer.parseInt(filename2));
          } catch(final NumberFormatException ignored) {
          }

          return String.CASE_INSENSITIVE_ORDER.compare(filename1, filename2);
        })
        .forEach(child -> {
          try {
            files.add(new FileData(readBytesCached(child)));
          } catch(final IOException e) {
            throw new RuntimeException("Failed to load directory " + dir, e);
          }
        });

      return files;
    } catch(final IOException e) {
      throw new RuntimeException("Failed to load directory " + dir, e);
    }
  }

  public static int getLoadingFileCount() {
    return LOADING_COUNT.get();
  }

  public static boolean exists(final String name) {
    return Files.exists(resolve(name));
  }

  public static boolean isDirectory(final String name) {
    return Files.isDirectory(resolve(name));
  }

  private static String fixPath(String name) {
    if(name.contains(";")) {
      name = name.substring(0, name.lastIndexOf(';'));
    }

    if(name.startsWith("\\") || name.startsWith("/")) {
      name = name.substring(1);
    }

    return name.replace('\\', '/');
  }
}
