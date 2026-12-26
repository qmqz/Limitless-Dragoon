package legend.game.android;

import android.graphics.Bitmap;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.CharBuffer;
import java.nio.DoubleBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.nio.ShortBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import legend.game.unpacker.FileBackedFileData;
import legend.game.unpacker.FileData;

/**
 * Replacements for JDK APIs that exist on desktop Java but not on Android.
 * Upstream call sites are rewritten to this class when staging shared sources
 * (see stageSharedSources/patchStagedSources in android/build.gradle), keeping
 * the upstream files themselves untouched.
 */
public final class JdkCompat {
  private JdkCompat() { }

  /**
   * The process working directory is changed to the app files dir at startup
   * ({@link NativeOs#chdir} in {@link MainActivity}), so upstream's relative
   * {@code Path.of(...)}/{@code Paths.get(...)} calls resolve there directly.
   * {@code user.dir} still reports {@code /}, so {@code Path.toAbsolutePath()}
   * is wrong on Android — staged sources rewrite it to {@link #absolute}.
   */
  private static Path base = Paths.get("/");

  public static void setBaseDir(final Path dir) {
    base = dir.toAbsolutePath().normalize();
  }

  public static Path basePath() {
    return base;
  }

  /** {@code path.toAbsolutePath()} resolving relative paths against the app dir, not user.dir. */
  public static Path absolute(final Path path) {
    return path.isAbsolute() ? path : base.resolve(path).normalize();
  }

  /** Java 25 {@code Math.TAU}. */
  public static final double TAU = Math.PI * 2;

  /**
   * Nanos-granularity wait for the frame pacer. {@code Thread.sleep} is
   * millisecond-floored at the call site <em>and</em> overshoots, so the
   * staged PlatformManager loop calls this instead — {@code parkNanos}
   * wakes far closer to the deadline, which is what makes 60 Hz pacing
   * actually land on vsync boundaries.
   */
  public static void sleepNanos(final long nanos) {
    if(nanos > 0) {
      if(!PerfLog.enabled) {
        java.util.concurrent.locks.LockSupport.parkNanos(nanos);
        return;
      }
      final long start = System.nanoTime();
      java.util.concurrent.locks.LockSupport.parkNanos(nanos);
      PerfLog.sleepSample(nanos, System.nanoTime() - start);
    }
  }

  /** Java 21 {@code Math.clamp(long, int, int)}. */
  public static int clamp(final long value, final int min, final int max) {
    if(min > max) {
      throw new IllegalArgumentException(min + " > " + max);
    }

    return (int)Math.min(max, Math.max(value, min));
  }

  /** Java 21 {@code Math.clamp(long, long, long)}. */
  public static long clamp(final long value, final long min, final long max) {
    if(min > max) {
      throw new IllegalArgumentException(min + " > " + max);
    }

    return Math.min(max, Math.max(value, min));
  }

  /** Java 21 {@code Math.clamp(float, float, float)}. */
  public static float clamp(final float value, final float min, final float max) {
    if(!(min < max) && (Float.isNaN(min) || Float.isNaN(max) || Float.compare(min, max) > 0)) {
      throw new IllegalArgumentException(min + " > " + max);
    }

    if(Float.isNaN(value)) {
      return Float.NaN;
    }

    return Math.min(Math.max(value, min), max);
  }

  /** Java 21 {@code Math.clamp(double, double, double)}. */
  public static double clamp(final double value, final double min, final double max) {
    if(!(min < max) && (Double.isNaN(min) || Double.isNaN(max) || Double.compare(min, max) > 0)) {
      throw new IllegalArgumentException(min + " > " + max);
    }

    if(Double.isNaN(value)) {
      return Double.NaN;
    }

    return Math.min(Math.max(value, min), max);
  }

  /** Java 17 {@code RandomGenerator.nextFloat(bound)}. */
  public static float nextFloat(final Random random, final float bound) {
    if(!(bound > 0.0f && bound < Float.POSITIVE_INFINITY)) {
      throw new IllegalArgumentException("bound must be positive");
    }

    final float result = random.nextFloat() * bound;
    return result < bound ? result : Math.nextDown(bound);
  }

  /** Java 17 {@code RandomGenerator.nextFloat(origin, bound)}. */
  public static float nextFloat(final Random random, final float origin, final float bound) {
    if(!(Float.NEGATIVE_INFINITY < origin && origin < bound && bound < Float.POSITIVE_INFINITY)) {
      throw new IllegalArgumentException("bound must be greater than origin");
    }

    final float sample = random.nextFloat();
    final float range = bound - origin;
    // Finite endpoints can still yield an infinite range.
    final float result = range < Float.POSITIVE_INFINITY
      ? origin + sample * range
      : (origin * 0.5f + sample * (bound * 0.5f - origin * 0.5f)) * 2.0f;
    return result < bound ? result : Math.nextDown(bound);
  }

  /** Java 19 {@code Locale.of(language)} — absent from ART before API 34. */
  public static java.util.Locale localeOf(final String language) {
    return new java.util.Locale(language);
  }

  /** Java 19 {@code Locale.of(language, country)} — absent from ART before API 34. */
  public static java.util.Locale localeOf(final String language, final String country) {
    return new java.util.Locale(language, country);
  }

  /** Java 21 {@code StringBuilder.repeat(CharSequence, int)} — absent from ART. */
  public static StringBuilder sbRepeat(final StringBuilder sb, final CharSequence cs, final int count) {
    for(int i = 0; i < count; i++) {
      sb.append(cs);
    }
    return sb;
  }

  /** Java 21 {@code StringBuilder.repeat(int, int)} — absent from ART. */
  public static StringBuilder sbRepeat(final StringBuilder sb, final int codePoint, final int count) {
    for(int i = 0; i < count; i++) {
      sb.appendCodePoint(codePoint);
    }
    return sb;
  }

  /** Java 11 {@code String.repeat(int)} — routed explicitly rather than relying on desugaring coverage. */
  public static String strRepeat(final CharSequence cs, final int count) {
    final StringBuilder sb = new StringBuilder(cs.length() * Math.max(count, 0));
    for(int i = 0; i < count; i++) {
      sb.append(cs);
    }
    return sb.toString();
  }

  /**
   * Java 19 {@code Future.resultNow()}, with the same contract: the result of a
   * task that completed normally, otherwise IllegalStateException. Missing from
   * ART (crashed the save/load screens and title-screen Continue on Android 15),
   * and coreLibraryDesugaring doesn't cover it.
   */
  public static <T> T resultNow(final Future<T> future) {
    if(!future.isDone()) {
      throw new IllegalStateException("Task has not completed");
    }

    boolean interrupted = false;
    try {
      while(true) {
        try {
          return future.get();
        } catch(final InterruptedException e) {
          interrupted = true;
        } catch(final ExecutionException e) {
          throw new IllegalStateException("Task completed with exception");
        } catch(final CancellationException e) {
          throw new IllegalStateException("Task was cancelled");
        }
      }
    } finally {
      if(interrupted) {
        Thread.currentThread().interrupt();
      }
    }
  }

  /** Java 13 {@code ByteBuffer.get(int, byte[])}. */
  public static ByteBuffer get(final ByteBuffer buffer, final int index, final byte[] dst) {
    return get(buffer, index, dst, 0, dst.length);
  }

  /** Java 13 {@code ByteBuffer.get(int, byte[], int, int)}. */
  public static ByteBuffer get(final ByteBuffer buffer, final int index, final byte[] dst, final int offset, final int length) {
    final ByteBuffer dup = buffer.duplicate();
    dup.position(index);
    return dup.get(dst, offset, length);
  }

  /** Java 16 {@code ByteBuffer.put(int, byte[], int, int)}. */
  public static ByteBuffer put(final ByteBuffer buffer, final int index, final byte[] src, final int offset, final int length) {
    final ByteBuffer dup = buffer.duplicate();
    dup.position(index);
    return dup.put(src, offset, length);
  }

  /** Java 16 {@code IntBuffer.put(int, int[])}. */
  public static IntBuffer put(final IntBuffer buffer, final int index, final int[] src) {
    return put(buffer, index, src, 0, src.length);
  }

  /** Java 16 {@code IntBuffer.put(int, int[], int, int)}. */
  public static IntBuffer put(final IntBuffer buffer, final int index, final int[] src, final int offset, final int length) {
    final IntBuffer dup = buffer.duplicate();
    dup.position(index);
    return dup.put(src, offset, length);
  }

  // Absolute indexed single-element and bulk get/put on the typed buffers.
  // These overloads were added to ART's core-oj in API 34; on older releases
  // the virtual calls fail to resolve. duplicate()+position() keeps the
  // receiver's position/limit/mark untouched, matching JDK semantics; the
  // helpers return the receiver itself (not the duplicate) so chaining
  // behaves exactly like the JDK methods.

  public static byte get(final ByteBuffer buffer, final int index) {
    return buffer.get(index);
  }

  public static ByteBuffer put(final ByteBuffer buffer, final int index, final byte value) {
    return buffer.put(index, value);
  }

  public static ByteBuffer put(final ByteBuffer buffer, final int index, final byte[] src) {
    return put(buffer, index, src, 0, src.length);
  }

  public static ByteBuffer put(final ByteBuffer buffer, final int index, final ByteBuffer src) {
    final ByteBuffer dup = buffer.duplicate();
    dup.position(index);
    dup.put(src);
    return buffer;
  }

  /** Java 16 {@code ByteBuffer.put(int, ByteBuffer, int, int)}. {@code src} may be the buffer itself. */
  public static ByteBuffer put(final ByteBuffer buffer, final int index, final ByteBuffer src, final int offset, final int length) {
    final ByteBuffer from = src.duplicate();
    from.clear();
    from.limit(offset + length);
    from.position(offset);
    return put(buffer, index, from);
  }

  public static short get(final ShortBuffer buffer, final int index) {
    return buffer.get(index);
  }

  public static ShortBuffer put(final ShortBuffer buffer, final int index, final short value) {
    return buffer.put(index, value);
  }

  public static ShortBuffer put(final ShortBuffer buffer, final int index, final short[] src) {
    return put(buffer, index, src, 0, src.length);
  }

  public static ShortBuffer put(final ShortBuffer buffer, final int index, final short[] src, final int offset, final int length) {
    final ShortBuffer dup = buffer.duplicate();
    dup.position(index);
    dup.put(src, offset, length);
    return buffer;
  }

  public static ShortBuffer put(final ShortBuffer buffer, final int index, final ShortBuffer src) {
    final ShortBuffer dup = buffer.duplicate();
    dup.position(index);
    dup.put(src);
    return buffer;
  }

  public static ShortBuffer get(final ShortBuffer buffer, final int index, final short[] dst) {
    return get(buffer, index, dst, 0, dst.length);
  }

  public static ShortBuffer get(final ShortBuffer buffer, final int index, final short[] dst, final int offset, final int length) {
    final ShortBuffer dup = buffer.duplicate();
    dup.position(index);
    dup.get(dst, offset, length);
    return buffer;
  }

  public static int get(final IntBuffer buffer, final int index) {
    return buffer.get(index);
  }

  public static IntBuffer put(final IntBuffer buffer, final int index, final int value) {
    return buffer.put(index, value);
  }

  public static IntBuffer put(final IntBuffer buffer, final int index, final IntBuffer src) {
    final IntBuffer dup = buffer.duplicate();
    dup.position(index);
    dup.put(src);
    return buffer;
  }

  public static IntBuffer get(final IntBuffer buffer, final int index, final int[] dst) {
    return get(buffer, index, dst, 0, dst.length);
  }

  public static IntBuffer get(final IntBuffer buffer, final int index, final int[] dst, final int offset, final int length) {
    final IntBuffer dup = buffer.duplicate();
    dup.position(index);
    dup.get(dst, offset, length);
    return buffer;
  }

  public static long get(final LongBuffer buffer, final int index) {
    return buffer.get(index);
  }

  public static LongBuffer put(final LongBuffer buffer, final int index, final long value) {
    return buffer.put(index, value);
  }

  public static LongBuffer put(final LongBuffer buffer, final int index, final long[] src) {
    return put(buffer, index, src, 0, src.length);
  }

  public static LongBuffer put(final LongBuffer buffer, final int index, final long[] src, final int offset, final int length) {
    final LongBuffer dup = buffer.duplicate();
    dup.position(index);
    dup.put(src, offset, length);
    return buffer;
  }

  public static LongBuffer put(final LongBuffer buffer, final int index, final LongBuffer src) {
    final LongBuffer dup = buffer.duplicate();
    dup.position(index);
    dup.put(src);
    return buffer;
  }

  public static LongBuffer get(final LongBuffer buffer, final int index, final long[] dst) {
    return get(buffer, index, dst, 0, dst.length);
  }

  public static LongBuffer get(final LongBuffer buffer, final int index, final long[] dst, final int offset, final int length) {
    final LongBuffer dup = buffer.duplicate();
    dup.position(index);
    dup.get(dst, offset, length);
    return buffer;
  }

  public static float get(final FloatBuffer buffer, final int index) {
    return buffer.get(index);
  }

  public static FloatBuffer put(final FloatBuffer buffer, final int index, final float value) {
    return buffer.put(index, value);
  }

  public static FloatBuffer put(final FloatBuffer buffer, final int index, final float[] src) {
    return put(buffer, index, src, 0, src.length);
  }

  public static FloatBuffer put(final FloatBuffer buffer, final int index, final float[] src, final int offset, final int length) {
    final FloatBuffer dup = buffer.duplicate();
    dup.position(index);
    dup.put(src, offset, length);
    return buffer;
  }

  public static FloatBuffer put(final FloatBuffer buffer, final int index, final FloatBuffer src) {
    final FloatBuffer dup = buffer.duplicate();
    dup.position(index);
    dup.put(src);
    return buffer;
  }

  public static FloatBuffer get(final FloatBuffer buffer, final int index, final float[] dst) {
    return get(buffer, index, dst, 0, dst.length);
  }

  public static FloatBuffer get(final FloatBuffer buffer, final int index, final float[] dst, final int offset, final int length) {
    final FloatBuffer dup = buffer.duplicate();
    dup.position(index);
    dup.get(dst, offset, length);
    return buffer;
  }

  public static double get(final DoubleBuffer buffer, final int index) {
    return buffer.get(index);
  }

  public static DoubleBuffer put(final DoubleBuffer buffer, final int index, final double value) {
    return buffer.put(index, value);
  }

  public static DoubleBuffer put(final DoubleBuffer buffer, final int index, final double[] src) {
    return put(buffer, index, src, 0, src.length);
  }

  public static DoubleBuffer put(final DoubleBuffer buffer, final int index, final double[] src, final int offset, final int length) {
    final DoubleBuffer dup = buffer.duplicate();
    dup.position(index);
    dup.put(src, offset, length);
    return buffer;
  }

  public static DoubleBuffer put(final DoubleBuffer buffer, final int index, final DoubleBuffer src) {
    final DoubleBuffer dup = buffer.duplicate();
    dup.position(index);
    dup.put(src);
    return buffer;
  }

  public static DoubleBuffer get(final DoubleBuffer buffer, final int index, final double[] dst) {
    return get(buffer, index, dst, 0, dst.length);
  }

  public static DoubleBuffer get(final DoubleBuffer buffer, final int index, final double[] dst, final int offset, final int length) {
    final DoubleBuffer dup = buffer.duplicate();
    dup.position(index);
    dup.get(dst, offset, length);
    return buffer;
  }

  public static char get(final CharBuffer buffer, final int index) {
    return buffer.get(index);
  }

  public static CharBuffer put(final CharBuffer buffer, final int index, final char value) {
    return buffer.put(index, value);
  }

  public static CharBuffer put(final CharBuffer buffer, final int index, final char[] src) {
    return put(buffer, index, src, 0, src.length);
  }

  public static CharBuffer put(final CharBuffer buffer, final int index, final char[] src, final int offset, final int length) {
    final CharBuffer dup = buffer.duplicate();
    dup.position(index);
    dup.put(src, offset, length);
    return buffer;
  }

  public static CharBuffer put(final CharBuffer buffer, final int index, final CharBuffer src) {
    final CharBuffer dup = buffer.duplicate();
    dup.position(index);
    dup.put(src);
    return buffer;
  }

  public static CharBuffer get(final CharBuffer buffer, final int index, final char[] dst) {
    return get(buffer, index, dst, 0, dst.length);
  }

  public static CharBuffer get(final CharBuffer buffer, final int index, final char[] dst, final int offset, final int length) {
    final CharBuffer dup = buffer.duplicate();
    dup.position(index);
    dup.get(dst, offset, length);
    return buffer;
  }

  /**
   * Java 21 {@code Executors.newVirtualThreadPerTaskExecutor()}. Android has no
   * virtual threads; a bounded pool is the functional equivalent. An unbounded
   * cached pool spawns a platform thread (~1MB stack) per task and exhausts
   * native memory when the unpacker submits thousands of tasks.
   */
  public static CloseableExecutor newVirtualThreadPerTaskExecutor() {
    return new CloseableExecutor();
  }

  /** ExecutorService that is also AutoCloseable so upstream try-with-resources works. */
  public static final class CloseableExecutor extends ThreadPoolExecutor {
    private static final ThreadFactory DAEMON = runnable -> {
      final Thread thread = new Thread(runnable);
      thread.setDaemon(true);
      return thread;
    };

    CloseableExecutor() {
      super(Math.max(2, Math.min(8, Runtime.getRuntime().availableProcessors())),
        Integer.MAX_VALUE, 60L, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), DAEMON);
    }

    /** Mirrors {@code ExecutorService.close()}: shutdown then await termination. */
    @Override
    public void close() {
      this.shutdown();

      boolean terminated = false;
      while(!terminated) {
        try {
          terminated = this.awaitTermination(1L, TimeUnit.DAYS);
        } catch(final InterruptedException e) {
          Thread.currentThread().interrupt();
          throw new RuntimeException(e);
        }
      }
    }
  }

  /**
   * FileBackedFileData serves every read through a synchronized
   * lseek+read syscall pair; the unpacker's per-byte loops turn that into a
   * syscall storm on Android flash. Each spilled tmp file is mapped once and
   * read through the page cache instead — absolute ByteBuffer reads are
   * lock-free and live outside the Java heap. Writes stay on the
   * RandomAccessFile, which is coherent with the shared mapping.
   */
  private static final java.util.Map<RandomAccessFile, ByteBuffer> MAPPED_UNPACK_FILES = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
  private static final ByteBuffer EMPTY_BUFFER = ByteBuffer.allocate(0);

  private static ByteBuffer mappedUnpackFile(final RandomAccessFile file) throws IOException {
    synchronized(MAPPED_UNPACK_FILES) {
      ByteBuffer buf = MAPPED_UNPACK_FILES.get(file);
      if(buf == null) {
        final long length = file.length();
        buf = length == 0
          ? EMPTY_BUFFER
          : file.getChannel().map(FileChannel.MapMode.READ_ONLY, 0, length).order(ByteOrder.nativeOrder());
        MAPPED_UNPACK_FILES.put(file, buf);
      }
      return buf;
    }
  }

  /** Bulk-reads {@code size} bytes at {@code fileOffset}; backing for FileBackedFileData.getBytes(). */
  public static byte[] mmapGetBytes(final RandomAccessFile file, final int fileOffset, final int size) {
    try {
      final byte[] data = new byte[size];
      get(mappedUnpackFile(file), fileOffset, data);
      return data;
    } catch(final IOException e) {
      throw new RuntimeException(e);
    }
  }

  /** Bulk-reads into {@code dest}; backing for FileBackedFileData.read(). */
  public static void mmapRead(final RandomAccessFile file, final int fileOffset, final byte[] dest, final int destOffset, final int size) {
    try {
      get(mappedUnpackFile(file), fileOffset, dest, destOffset, size);
    } catch(final IOException e) {
      throw new RuntimeException(e);
    }
  }

  public static byte mmapReadByte(final RandomAccessFile file, final int fileOffset) {
    try {
      return mappedUnpackFile(file).get(fileOffset);
    } catch(final IOException e) {
      throw new RuntimeException(e);
    }
  }

  /** Matches {@code MathHelper.getShort} — native (little-endian on Android) order. */
  public static short mmapReadShort(final RandomAccessFile file, final int fileOffset) {
    try {
      return mappedUnpackFile(file).getShort(fileOffset);
    } catch(final IOException e) {
      throw new RuntimeException(e);
    }
  }

  /** Matches {@code MathHelper.getInt} — native (little-endian on Android) order. */
  public static int mmapReadInt(final RandomAccessFile file, final int fileOffset) {
    try {
      return mappedUnpackFile(file).getInt(fileOffset);
    } catch(final IOException e) {
      throw new RuntimeException(e);
    }
  }

  /**
   * When a PathNode's data spans an entire spilled tmp file, renames it to
   * the destination instead of streaming a copy — saves ~1.4 GB of write+read
   * for the untouched STR/XA files. Returns false for slices and heap data
   * so the caller falls back to a normal write.
   */
  private static Field fbPath, fbOffset, fbSize, fbFile;

  public static boolean moveFileData(final FileData data, final Path dest) throws IOException {
    if(!(data instanceof FileBackedFileData)) {
      return false;
    }

    try {
      if(fbPath == null) {
        fbPath = FileBackedFileData.class.getDeclaredField("path");
        fbOffset = FileBackedFileData.class.getDeclaredField("offset");
        fbSize = FileBackedFileData.class.getDeclaredField("size");
        fbFile = FileBackedFileData.class.getDeclaredField("file");
        fbPath.setAccessible(true);
        fbOffset.setAccessible(true);
        fbSize.setAccessible(true);
        fbFile.setAccessible(true);
      }

      final RandomAccessFile raf = (RandomAccessFile)fbFile.get(data);
      if(fbOffset.getInt(data) != 0 || fbSize.getInt(data) != raf.length()) {
        return false;
      }

      try {
        Files.move((Path)fbPath.get(data), dest, StandardCopyOption.REPLACE_EXISTING);
      } catch(final IOException e) {
        return false; // rename is atomic; fall back to streaming a copy
      }

      return true;
    } catch(final ReflectiveOperationException | RuntimeException e) {
      return false;
    }
  }

  /** Replaces awt {@code ImageIO.write(BufferedImage)}: ARGB int[] -> PNG. */
  public static void writePng(final int[] argbPixels, final int width, final int height, final File output) throws IOException {
    final Bitmap bitmap = Bitmap.createBitmap(argbPixels, width, height, Bitmap.Config.ARGB_8888);
    try(final OutputStream out = new FileOutputStream(output)) {
      bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
    } finally {
      bitmap.recycle();
    }
  }

  // Java 21 SequencedCollection default methods invoked on List-typed
  // receivers (list.getFirst(), list.addLast(e), ...). Desugaring does not
  // backport SequencedCollection, so these invoke the platform method and only
  // resolve where ART's libcore is new enough (Mainline-updated devices).
  // Keep native Deque operations and match the List defaults on empty lists.
  private static void requireNonEmpty(final List<?> list) {
    if(list.isEmpty()) {
      throw new java.util.NoSuchElementException();
    }
  }

  @SuppressWarnings("unchecked")
  public static <T> T first(final List<T> list) {
    if(list instanceof Deque) {
      return ((Deque<T>)list).getFirst();
    }
    requireNonEmpty(list);
    return list.get(0);
  }

  @SuppressWarnings("unchecked")
  public static <T> T last(final List<T> list) {
    if(list instanceof Deque) {
      return ((Deque<T>)list).getLast();
    }
    requireNonEmpty(list);
    return list.get(list.size() - 1);
  }

  @SuppressWarnings("unchecked")
  public static <T> T removeFirst(final List<T> list) {
    if(list instanceof Deque) {
      return ((Deque<T>)list).removeFirst();
    }
    requireNonEmpty(list);
    return list.remove(0);
  }

  @SuppressWarnings("unchecked")
  public static <T> T removeLast(final List<T> list) {
    if(list instanceof Deque) {
      return ((Deque<T>)list).removeLast();
    }
    requireNonEmpty(list);
    return list.remove(list.size() - 1);
  }

  @SuppressWarnings("unchecked")
  public static <T> void addFirst(final List<T> list, final T element) {
    if(list instanceof Deque) {
      ((Deque<T>)list).addFirst(element);
      return;
    }
    list.add(0, element);
  }

  @SuppressWarnings("unchecked")
  public static <T> void addLast(final List<T> list, final T element) {
    if(list instanceof Deque) {
      ((Deque<T>)list).addLast(element);
      return;
    }
    list.add(element);
  }

  public static <T> T first(final java.util.ArrayDeque<T> deque) { return deque.getFirst(); }
  public static <T> T last(final java.util.ArrayDeque<T> deque) { return deque.getLast(); }
  public static <T> T removeFirst(final java.util.ArrayDeque<T> deque) { return deque.removeFirst(); }
  public static <T> T removeLast(final java.util.ArrayDeque<T> deque) { return deque.removeLast(); }
  public static <T> void addFirst(final java.util.ArrayDeque<T> deque, final T element) { deque.addFirst(element); }
  public static <T> void addLast(final java.util.ArrayDeque<T> deque, final T element) { deque.addLast(element); }

  /** {@code JSONObject.get} with Android's checked JSONException turned into an unchecked one. */
  public static Object jsonGet(final JSONObject json, final String key) {
    try {
      return json.get(key);
    } catch(final org.json.JSONException e) {
      throw new IllegalArgumentException(e.getMessage(), e);
    }
  }

  /** {@code JSONArray.get}, see {@link #jsonGet(JSONObject, String)}. */
  public static Object jsonGet(final org.json.JSONArray json, final int index) {
    try {
      return json.get(index);
    } catch(final org.json.JSONException e) {
      throw new IllegalArgumentException(e.getMessage(), e);
    }
  }

  /** org.json {@code JSONObject.keySet()} is missing on Android; wrap keys(). */
  public static Iterable<String> keySet(final JSONObject json) {
    return new Iterable<>() {
      @Override
      public Iterator<String> iterator() {
        return json.keys();
      }
    };
  }

  /**
   * {@code java.lang.StackWalker.StackFrame} substitute — StackWalker was only
   * added to Android in API 34, so shared-source call sites are rewritten to
   * this type (see the DebugHelper/ConfigCollection transforms).
   */
  public static final class CallerFrame {
    private final StackTraceElement element;

    private CallerFrame(final StackTraceElement element) {
      this.element = element;
    }

    public String getClassName() {
      return this.element.getClassName();
    }

    public String getMethodName() {
      return this.element.getMethodName();
    }

    public String getFileName() {
      return this.element.getFileName();
    }

    public int getLineNumber() {
      return this.element.getLineNumber();
    }
  }

  private static boolean isRuntimeFrame(final String className) {
    return className.equals(JdkCompat.class.getName())
      || className.startsWith("java.lang.")
      || className.startsWith("dalvik.system.")
      || className.startsWith("libcore.")
      || className.startsWith("com.android.");
  }

  /**
   * {@code DebugHelper.getCallerFrame()}: first stack frame that isn't a
   * runtime frame and isn't in {@code excludedClasses} — same exclusions
   * upstream's StackWalker filter applies.
   */
  public static CallerFrame callerFrame(final String... excludedClasses) {
    final java.util.List<String> excluded = java.util.Arrays.asList(excludedClasses);
    for(final StackTraceElement element : Thread.currentThread().getStackTrace()) {
      final String className = element.getClassName();
      if(!isRuntimeFrame(className) && !excluded.contains(className)) {
        return new CallerFrame(element);
      }
    }
    return new CallerFrame(new StackTraceElement("", "", null, -1));
  }

  /**
   * {@code StackWalker.getInstance(RETAIN_CLASS_REFERENCE).getCallerClass()}:
   * the class of the frame above the method that called this — i.e. the
   * caller's caller, matching StackWalker's semantics for lockConfig.
   */
  /** Math.fma (API 33) - plain multiply-add, the same fallback joml uses. */
  public static float fma(final float a, final float b, final float c) {
    return a * b + c;
  }

  /** Math.fma (API 33). */
  public static double fma(final double a, final double b, final double c) {
    return a * b + c;
  }

  /** ByteArrayOutputStream.writeBytes (API 33). */
  public static void writeBytes(final ByteArrayOutputStream out, final byte[] b) {
    out.write(b, 0, b.length);
  }

  /** String.lines (API 33) - same line-terminator set: \n, \r, \r\n. */
  public static java.util.stream.Stream<String> lines(final String s) {
    return new java.io.BufferedReader(new java.io.StringReader(s)).lines();
  }

  /** CompletableFuture.completeAsync (API 31) - common-pool overload. */
  public static <T> java.util.concurrent.CompletableFuture<T> completeAsync(final java.util.concurrent.CompletableFuture<T> cf, final java.util.function.Supplier<? extends T> supplier) {
    return completeAsync(cf, supplier, java.util.concurrent.ForkJoinPool.commonPool());
  }

  /** CompletableFuture.completeAsync(supplier, executor) (API 31). */
  public static <T> java.util.concurrent.CompletableFuture<T> completeAsync(final java.util.concurrent.CompletableFuture<T> cf, final java.util.function.Supplier<? extends T> supplier, final java.util.concurrent.Executor executor) {
    executor.execute(() -> {
      try {
        cf.complete(supplier.get());
      } catch(final Throwable t) {
        cf.completeExceptionally(t);
      }
    });
    return cf;
  }

  /** InputStream.readAllBytes (API 33). */
  public static byte[] readAllBytes(final java.io.InputStream in) throws IOException {
    final ByteArrayOutputStream out = new ByteArrayOutputStream();
    final byte[] buf = new byte[8192];
    int n;
    while((n = in.read(buf)) != -1) {
      out.write(buf, 0, n);
    }
    return out.toByteArray();
  }

  /** ByteArrayInputStream.readAllBytes (API 33). */
  public static byte[] readAllBytes(final java.io.ByteArrayInputStream in) {
    final byte[] out = new byte[in.available()];
    in.read(out, 0, out.length);
    return out;
  }

  /** DataInputStream.readNBytes (API 33). */
  public static byte[] readNBytes(final java.io.DataInputStream in, final int count) throws IOException {
    if(count <= 0) return new byte[0];
    if(count <= 8192) {
      final byte[] bytes = new byte[count];
      int offset = 0;
      while(offset < count) {
        final int n = in.read(bytes, offset, count - offset);
        if(n < 0) return java.util.Arrays.copyOf(bytes, offset);
        if(n == 0) {
          final int next = in.read();
          if(next < 0) return java.util.Arrays.copyOf(bytes, offset);
          bytes[offset++] = (byte)next;
        } else {
          offset += n;
        }
      }
      return bytes;
    }
    final ByteArrayOutputStream out = new ByteArrayOutputStream();
    final byte[] buf = new byte[8192];
    int n;
    while(out.size() < count && (n = in.read(buf, 0, Math.min(buf.length, count - out.size()))) != -1) {
      out.write(buf, 0, n);
    }
    return out.toByteArray();
  }

  /** InputStream.skipNBytes (API 34). */
  public static void skipNBytes(final java.io.InputStream in, long count) throws IOException {
    while(count > 0) {
      final long skipped = in.skip(count);
      if(skipped > 0) {
        count -= skipped;
      } else if(in.read() == -1) {
        throw new java.io.EOFException();
      } else {
        count--;
      }
    }
  }

  /** StringBuilder.isEmpty (API 35). */
  public static boolean isEmpty(final StringBuilder sb) {
    return sb.length() == 0;
  }

  /** ByteBuffer.slice(index, length) (API 34). */
  public static ByteBuffer slice(final ByteBuffer buffer, final int index, final int length) {
    java.util.Objects.checkFromIndexSize(index, length, buffer.limit());
    final ByteBuffer view = buffer.duplicate();
    view.limit(index + length).position(index);
    return view.slice();
  }

  /** Arrays.equals over two ranges (API 33). */
  public static boolean equals(final int[] a, final int aFrom, final int aTo, final int[] b, final int bFrom, final int bTo) {
    if(aTo - aFrom != bTo - bFrom) {
      return false;
    }
    for(int i = aFrom, j = bFrom; i < aTo; i++, j++) {
      if(a[i] != b[j]) {
        return false;
      }
    }
    return true;
  }

  /** CompletableFuture.state (API 36). */
  public static FutureState state(final java.util.concurrent.CompletableFuture<?> future) {
    if(!future.isDone()) {
      return FutureState.RUNNING;
    }
    if(future.isCancelled()) {
      return FutureState.CANCELLED;
    }
    return future.isCompletedExceptionally() ? FutureState.FAILED : FutureState.SUCCESS;
  }

  /** CompletableFuture.exceptionNow (API 36). */
  public static Throwable exceptionNow(final java.util.concurrent.CompletableFuture<?> future) {
    if(state(future) != FutureState.FAILED) {
      throw new IllegalStateException("Task has not failed");
    }
    try {
      future.join();
      throw new IllegalStateException("Task completed with a result");
    } catch(final java.util.concurrent.CompletionException e) {
      return e.getCause() == null ? e : e.getCause();
    }
  }

  /** Random.nextInt(origin, bound) (API 35), mirroring the JDK range checks. */
  public static int nextInt(final Random random, final int origin, final int bound) {
    if(origin >= bound) {
      throw new IllegalArgumentException("bound must be greater than origin");
    }
    final int n = bound - origin;
    if(n > 0) {
      return random.nextInt(n) + origin;
    }
    // bound - origin overflowed; rejection-sample like the JDK does
    int r;
    do {
      r = random.nextInt();
    } while(r < origin || r >= bound);
    return r;
  }

  /** BigInteger.longValueExact (API 31). */
  public static long longValueExact(final java.math.BigInteger value) {
    final long v = value.longValue();
    if(java.math.BigInteger.valueOf(v).equals(value)) {
      return v;
    }
    throw new ArithmeticException("BigInteger out of long range");
  }

  public static Class<?> callerClass() {
    boolean foundHelperCaller = false;
    for(final StackTraceElement element : Thread.currentThread().getStackTrace()) {
      final String className = element.getClassName();
      if(isRuntimeFrame(className)) {
        continue;
      }

      if(!foundHelperCaller) {
        foundHelperCaller = true;
        continue;
      }

      try {
        return Class.forName(className);
      } catch(final ClassNotFoundException ignored) {
      }
    }
    return null;
  }
}
