package legend.core.renderer;

import legend.core.Async;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

import static legend.core.IoHelper.pathToByteBuffer;
import static org.lwjgl.stb.STBImage.stbi_failure_reason;
import static org.lwjgl.stb.STBImage.stbi_image_free;
import static org.lwjgl.stb.STBImage.stbi_load_from_memory;
import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.system.MemoryUtil.memAlloc;
import static org.lwjgl.system.MemoryUtil.memCopy;
import static org.lwjgl.system.MemoryUtil.memFree;

/**
 * Pooled native staging buffers plus a FIFO render-thread texture upload queue with a
 * configurable per-frame time budget (default 3.0 ms/frame).
 *
 * <p>Worker threads decode PNG/DDS/KTX2 assets into pooled staging memory and enqueue upload
 * requests. {@link #processQueue()} executes uploads strictly on the render thread and always
 * completes at least one request per frame when non-empty to prevent starvation.
 */
public final class AsyncTextureUploader {
  private static final Logger LOGGER = LogManager.getFormatterLogger(AsyncTextureUploader.class);

  public static final long DEFAULT_FRAME_BUDGET_NANOS = 3_000_000L; // 3.0 ms
  private static final long MIN_FRAME_BUDGET_NANOS = 250_000L; // 0.25 ms
  private static final int MIN_STAGING_SIZE = 64 * 1024; // 64 KB
  private static final int MAX_POOLED_BUFFER_SIZE = 64 * 1024 * 1024; // 64 MB
  private static final long DEFAULT_POOL_BYTE_CAP = 64L * 1024 * 1024; // 64 MB

  private final StagingBufferPool stagingPool = new StagingBufferPool(DEFAULT_POOL_BYTE_CAP);
  private final ConcurrentLinkedQueue<UploadRequest> queue = new ConcurrentLinkedQueue<>();
  private final AtomicInteger pendingCount = new AtomicInteger();
  private volatile boolean shutdown;

  private volatile long frameBudgetNanos = DEFAULT_FRAME_BUDGET_NANOS;
  private volatile int lastFrameUploadCount;
  private volatile long lastFrameUploadNanos;

  public void setFrameBudgetMs(final double budgetMs) {
    final long nanos = Math.round(budgetMs * 1_000_000.0);
    this.frameBudgetNanos = Math.max(MIN_FRAME_BUDGET_NANOS, nanos);
  }

  public double getFrameBudgetMs() {
    return this.frameBudgetNanos / 1_000_000.0;
  }

  public void setPoolByteCap(final long maxBytes) {
    this.stagingPool.setMaxPooledBytes(Math.max(0L, maxBytes));
  }

  public long getPooledBytes() {
    return this.stagingPool.getPooledBytes();
  }

  public int getPendingCount() {
    return this.pendingCount.get();
  }

  public int getLastFrameUploadCount() {
    return this.lastFrameUploadCount;
  }

  public long getLastFrameUploadNanos() {
    return this.lastFrameUploadNanos;
  }

  public StagingBuffer acquireStagingBuffer(final int minBytes) {
    return this.stagingPool.acquire(minBytes);
  }

  public CompletableFuture<Texture> enqueueRgba(
    final String name,
    final int width,
    final int height,
    final boolean minFilter,
    final boolean magFilter,
    final boolean wrapS,
    final boolean wrapT,
    final boolean generateMipmaps,
    final float maxAnisotropy,
    final StagingBuffer staging,
    final int byteLength
  ) {
    final CompletableFuture<Texture> future = new CompletableFuture<>();
    this.enqueue(new RgbaUploadRequest(
      future, name, width, height, minFilter, magFilter, wrapS, wrapT, generateMipmaps, maxAnisotropy, staging, byteLength
    ));
    return future;
  }

  public CompletableFuture<Texture> enqueueCompressed(
    final String name,
    final CompressedTextureLoader.CompressedTexture compressed,
    final boolean minFilter,
    final boolean magFilter,
    final boolean wrapS,
    final boolean wrapT,
    final float maxAnisotropy
  ) {
    final CompletableFuture<Texture> future = new CompletableFuture<>();
    this.enqueue(new CompressedUploadRequest(
      future, name, compressed, minFilter, magFilter, wrapS, wrapT, maxAnisotropy
    ));
    return future;
  }

  public CompletableFuture<Texture> enqueueSubImage(
    final Texture target,
    final int x,
    final int y,
    final int width,
    final int height,
    final TextureDataType dataType,
    final StagingBuffer staging,
    final int byteLength
  ) {
    final CompletableFuture<Texture> future = new CompletableFuture<>();
    this.enqueue(new SubImageUploadRequest(future, target, x, y, width, height, dataType, staging, byteLength));
    return future;
  }

  private void enqueue(final UploadRequest request) {
    // A decode may finish after shutdown has drained the queue.
    synchronized(this.queue) {
      if(!this.shutdown && !request.future.isDone()) {
        this.pendingCount.incrementAndGet();
        this.queue.add(request);
        return;
      }
    }
    request.release();
    request.future.cancel(false);
  }

  /**
   * Decodes a PNG, DDS, or KTX2 texture on the {@link Async} pool into pooled staging memory
   * and enqueues its GPU upload onto the render-thread FIFO queue.
   */
  public CompletableFuture<Texture> loadAsync(
    final String name,
    final Path path,
    final boolean minFilter,
    final boolean magFilter,
    final boolean wrapS,
    final boolean wrapT,
    final boolean generateMipmaps,
    final float maxAnisotropy
  ) {
    final CompletableFuture<Texture> result = new CompletableFuture<>();

    Async.run(() -> {
      try {
        if(CompressedTextureLoader.isCompressedExtension(path)) {
          final CompressedTextureLoader.CompressedTexture compressed = CompressedTextureLoader.load(path);
          this.enqueue(new CompressedUploadRequest(result, name, compressed, minFilter, magFilter, wrapS, wrapT, maxAnisotropy));
          return;
        }

        final ByteBuffer encoded = pathToByteBuffer(path);
        final StagingBuffer staging;
        final int width;
        final int height;
        final int byteLength;

        try(final MemoryStack stack = stackPush()) {
          final IntBuffer wBuf = stack.mallocInt(1);
          final IntBuffer hBuf = stack.mallocInt(1);
          final IntBuffer compBuf = stack.mallocInt(1);
          final ByteBuffer decoded = stbi_load_from_memory(encoded, wBuf, hBuf, compBuf, 4);
          if(decoded == null) {
            throw new RuntimeException("Failed to decode image " + path + ": " + stbi_failure_reason());
          }
          try {
            width = wBuf.get(0);
            height = hBuf.get(0);
            byteLength = Math.multiplyExact(Math.multiplyExact(width, height), 4);
            staging = this.stagingPool.acquire(byteLength);
            memCopy(MemoryUtil.memAddress(decoded), MemoryUtil.memAddress(staging.buffer()), byteLength);
          } finally {
            stbi_image_free(decoded);
          }
        }

        this.enqueue(new RgbaUploadRequest(result, name, width, height, minFilter, magFilter, wrapS, wrapT, generateMipmaps, maxAnisotropy, staging, byteLength));
      } catch(final IOException | RuntimeException e) {
        result.completeExceptionally(e);
      }
    });

    return result;
  }

  /**
   * Executes queued uploads on the render thread until the per-frame budget expires.
   * Always executes at least one upload if the queue is non-empty so oversized textures cannot starve.
   */
  public int processQueue() {
    final long startNanos = System.nanoTime();
    final long deadline = startNanos + this.frameBudgetNanos;
    int uploaded = 0;

    while(true) {
      final UploadRequest request = this.queue.poll();
      if(request == null) {
        break;
      }

      this.pendingCount.decrementAndGet();
      try {
        if(!request.future.isDone()) {
          uploaded++;
          final Texture tex = request.execute();
          // Cancellation can win during creation. Sub-images borrow their target.
          if(!request.future.complete(tex) && !(request instanceof SubImageUploadRequest)) {
            tex.delete();
          }
        }
      } catch(final Throwable t) {
        LOGGER.error("Async texture upload failed", t);
        request.future.completeExceptionally(t);
      } finally {
        request.release();
      }

      if(uploaded > 0 && System.nanoTime() >= deadline) {
        break;
      }
    }

    this.lastFrameUploadCount = uploaded;
    this.lastFrameUploadNanos = System.nanoTime() - startNanos;
    return uploaded;
  }

  public void clear() {
    UploadRequest request;
    while((request = this.queue.poll()) != null) {
      this.pendingCount.decrementAndGet();
      request.future.completeExceptionally(new CancellationException("Async texture uploader cleared"));
      request.release();
    }
  }

  public void shutdown() {
    synchronized(this.queue) {
      this.shutdown = true;
    }
    this.clear();
    this.stagingPool.freeAll();
  }

  public final class StagingBuffer implements AutoCloseable {
    private ByteBuffer buffer;
    private final int capacity;
    private boolean released;

    StagingBuffer(final ByteBuffer buffer, final int capacity) {
      this.buffer = buffer;
      this.capacity = capacity;
    }

    public ByteBuffer buffer() {
      if(this.released || this.buffer == null) {
        throw new IllegalStateException("StagingBuffer already released");
      }
      return this.buffer;
    }

    public int capacity() {
      return this.capacity;
    }

    public synchronized void release() {
      if(this.released) {
        return;
      }
      this.released = true;
      final ByteBuffer buf = this.buffer;
      this.buffer = null;
      if(buf != null) {
        AsyncTextureUploader.this.stagingPool.release(buf, this.capacity);
      }
    }

    @Override
    public void close() {
      this.release();
    }
  }

  private final class StagingBufferPool {
    private final TreeMap<Integer, Deque<ByteBuffer>> buckets = new TreeMap<>();
    private long pooledBytes;
    private long maxPooledBytes;

    StagingBufferPool(final long maxPooledBytes) {
      this.maxPooledBytes = maxPooledBytes;
    }

    synchronized void setMaxPooledBytes(final long maxPooledBytes) {
      this.maxPooledBytes = maxPooledBytes;
      this.trim();
    }

    synchronized long getPooledBytes() {
      return this.pooledBytes;
    }

    StagingBuffer acquire(final int minBytes) {
      if(minBytes < 0) {
        throw new IllegalArgumentException("Negative staging buffer size: " + minBytes);
      }
      final int bucketSize = computeBucketSize(minBytes);
      ByteBuffer buffer = null;

      synchronized(this) {
        final Map.Entry<Integer, Deque<ByteBuffer>> entry = this.buckets.ceilingEntry(bucketSize);
        if(entry != null) {
          final Deque<ByteBuffer> deque = entry.getValue();
          buffer = deque.pollFirst();
          if(buffer != null) {
            this.pooledBytes -= entry.getKey();
            if(deque.isEmpty()) {
              this.buckets.remove(entry.getKey());
            }
            buffer.clear();
            return new StagingBuffer(buffer, entry.getKey());
          }
        }
      }

      buffer = memAlloc(bucketSize);
      return new StagingBuffer(buffer, bucketSize);
    }

    synchronized void release(final ByteBuffer buffer, final int capacity) {
      if(AsyncTextureUploader.this.shutdown || capacity > MAX_POOLED_BUFFER_SIZE || this.pooledBytes + capacity > this.maxPooledBytes) {
        memFree(buffer);
        return;
      }

      buffer.clear();
      this.buckets.computeIfAbsent(capacity, ignored -> new ArrayDeque<>()).addFirst(buffer);
      this.pooledBytes += capacity;
    }

    synchronized void trim() {
      while(this.pooledBytes > this.maxPooledBytes && !this.buckets.isEmpty()) {
        final Map.Entry<Integer, Deque<ByteBuffer>> largest = this.buckets.lastEntry();
        final Deque<ByteBuffer> deque = largest.getValue();
        final ByteBuffer buf = deque.pollLast();
        if(buf != null) {
          memFree(buf);
          this.pooledBytes -= largest.getKey();
        }
        if(deque.isEmpty()) {
          this.buckets.remove(largest.getKey());
        }
      }
    }

    synchronized void freeAll() {
      for(final Deque<ByteBuffer> deque : this.buckets.values()) {
        ByteBuffer buf;
        while((buf = deque.pollFirst()) != null) {
          memFree(buf);
        }
      }
      this.buckets.clear();
      this.pooledBytes = 0L;
    }

    private static int computeBucketSize(final int minBytes) {
      if(minBytes <= MIN_STAGING_SIZE) {
        return MIN_STAGING_SIZE;
      }
      final int highest = Integer.highestOneBit(minBytes - 1);
      final long next = (long)highest << 1;
      if(next > Integer.MAX_VALUE) {
        return minBytes;
      }
      return (int)next;
    }
  }

  private abstract static class UploadRequest {
    final CompletableFuture<Texture> future;

    UploadRequest(final CompletableFuture<Texture> future) {
      this.future = future;
    }

    abstract Texture execute();
    abstract void release();
  }

  private static final class RgbaUploadRequest extends UploadRequest {
    private final String name;
    private final int width;
    private final int height;
    private final boolean minFilter;
    private final boolean magFilter;
    private final boolean wrapS;
    private final boolean wrapT;
    private final boolean generateMipmaps;
    private final float maxAnisotropy;
    @Nullable
    private StagingBuffer staging;
    private final int byteLength;

    RgbaUploadRequest(
      final CompletableFuture<Texture> future,
      final String name,
      final int width,
      final int height,
      final boolean minFilter,
      final boolean magFilter,
      final boolean wrapS,
      final boolean wrapT,
      final boolean generateMipmaps,
      final float maxAnisotropy,
      final StagingBuffer staging,
      final int byteLength
    ) {
      super(future);
      this.name = name;
      this.width = width;
      this.height = height;
      this.minFilter = minFilter;
      this.magFilter = magFilter;
      this.wrapS = wrapS;
      this.wrapT = wrapT;
      this.generateMipmaps = generateMipmaps;
      this.maxAnisotropy = maxAnisotropy;
      this.staging = staging;
      this.byteLength = byteLength;
    }

    @Override
    Texture execute() {
      if(this.staging == null) {
        throw new IllegalStateException("Staging buffer missing for " + this.name);
      }
      final ByteBuffer view = this.staging.buffer().slice(0, this.byteLength);
      return Texture.create(this.name, builder -> {
        builder.internalFormat(TextureInternalFormat.RGBA_8);
        builder.dataFormat(TextureDataFormat.RGBA);
        builder.dataType(TextureDataType.UBYTE);
        builder.minFilter(this.minFilter);
        builder.magFilter(this.magFilter);
        builder.wrapS(this.wrapS);
        builder.wrapT(this.wrapT);
        builder.generateMipmaps(this.generateMipmaps);
        builder.maxAnisotropy(this.maxAnisotropy);
        builder.data(view, this.width, this.height);
      });
    }

    @Override
    void release() {
      if(this.staging != null) {
        this.staging.release();
        this.staging = null;
      }
    }
  }

  private static final class CompressedUploadRequest extends UploadRequest {
    private final String name;
    private final CompressedTextureLoader.CompressedTexture compressed;
    private final boolean minFilter;
    private final boolean magFilter;
    private final boolean wrapS;
    private final boolean wrapT;
    private final float maxAnisotropy;

    CompressedUploadRequest(
      final CompletableFuture<Texture> future,
      final String name,
      final CompressedTextureLoader.CompressedTexture compressed,
      final boolean minFilter,
      final boolean magFilter,
      final boolean wrapS,
      final boolean wrapT,
      final float maxAnisotropy
    ) {
      super(future);
      this.name = name;
      this.compressed = compressed;
      this.minFilter = minFilter;
      this.magFilter = magFilter;
      this.wrapS = wrapS;
      this.wrapT = wrapT;
      this.maxAnisotropy = maxAnisotropy;
    }

    @Override
    Texture execute() {
      return Texture.create(this.name, builder -> {
        builder.minFilter(this.minFilter);
        builder.magFilter(this.magFilter);
        builder.wrapS(this.wrapS);
        builder.wrapT(this.wrapT);
        builder.maxAnisotropy(this.maxAnisotropy);
        builder.compressed(this.compressed);
      });
    }

    @Override
    void release() {
      // Compressed mip buffers are owned by GC-managed direct ByteBuffers.
    }
  }

  private static final class SubImageUploadRequest extends UploadRequest {
    private final Texture target;
    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private final TextureDataType dataType;
    @Nullable
    private StagingBuffer staging;
    private final int byteLength;

    SubImageUploadRequest(
      final CompletableFuture<Texture> future,
      final Texture target,
      final int x,
      final int y,
      final int width,
      final int height,
      final TextureDataType dataType,
      final StagingBuffer staging,
      final int byteLength
    ) {
      super(future);
      this.target = target;
      this.x = x;
      this.y = y;
      this.width = width;
      this.height = height;
      this.dataType = dataType;
      this.staging = staging;
      this.byteLength = byteLength;
    }

    @Override
    Texture execute() {
      if(this.staging == null) {
        throw new IllegalStateException("Staging buffer missing for sub-image upload on " + this.target.name);
      }
      final ByteBuffer view = this.staging.buffer().slice(0, this.byteLength);
      this.target.data(this.x, this.y, this.width, this.height, this.dataType, view);
      return this.target;
    }

    @Override
    void release() {
      if(this.staging != null) {
        this.staging.release();
        this.staging = null;
      }
    }
  }
}
