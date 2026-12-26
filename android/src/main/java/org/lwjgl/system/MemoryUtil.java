package org.lwjgl.system;

import org.lwjgl.BufferUtils;

import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Minimal Android replacement for LWJGL MemoryUtil. memAddress() maps a NIO
 * buffer to a synthetic address so pointer-style GL APIs (e.g.
 * glTexImage2D(..., long)) can resolve the buffer again inside the shim layer.
 */
public final class MemoryUtil {
  public static final long NULL = 0L;

  private static final AtomicLong NEXT_ADDRESS = new AtomicLong(0x1_0000_0000L);
  private static final Map<Long, Buffer> BUFFERS = new ConcurrentHashMap<>();

  private MemoryUtil() { }

  public static ByteBuffer memAlloc(final int size) {
    return BufferUtils.createByteBuffer(size);
  }

  /** Direct buffers are always zeroed on Android. */
  public static ByteBuffer memCalloc(final int size) {
    return BufferUtils.createByteBuffer(size);
  }

  /**
   * Addresses are one-shot handles here, not pointers: both arguments must come
   * straight from memAddress(), with no arithmetic. Copies from each buffer's
   * current position and leaves both positions alone, like the real one.
   */
  public static void memCopy(final long src, final long dst, final long bytes) {
    final Buffer from = bufferForAddress(src);
    final Buffer to = bufferForAddress(dst);
    if(from == null || !(to instanceof final ByteBuffer out)) {
      throw new IllegalArgumentException("memCopy needs unmodified memAddress() handles");
    }

    final int count = Math.toIntExact(bytes);
    final ByteBuffer target = out.duplicate().order(out.order());
    target.limit(target.position() + count);

    if(from instanceof final ByteBuffer in) {
      final ByteBuffer source = in.duplicate();
      source.limit(source.position() + count);
      target.put(source);
    } else if(from instanceof final java.nio.ShortBuffer in) {
      final java.nio.ShortBuffer source = in.duplicate();
      source.limit(source.position() + count / Short.BYTES);
      target.order(in.order()).asShortBuffer().put(source);
    } else {
      throw new IllegalArgumentException("Unsupported buffer type: " + from.getClass());
    }
  }

  public static IntBuffer memAllocInt(final int size) {
    return BufferUtils.createIntBuffer(size);
  }

  public static FloatBuffer memAllocFloat(final int size) {
    return BufferUtils.createFloatBuffer(size);
  }

  /** Direct buffers are GC-managed on Android; nothing to free. */
  public static void memFree(final Buffer buffer) {
  }

  public static ByteBuffer memByteBuffer(final long address, final int capacity) {
    final Buffer buffer = BUFFERS.get(address);
    return (ByteBuffer)buffer;
  }

  public static long memAddress(final Buffer buffer) {
    if(buffer == null) {
      return NULL;
    }

    final long address = NEXT_ADDRESS.getAndIncrement();
    BUFFERS.put(address, buffer);
    return address;
  }

  public static long memAddressSafe(final Buffer buffer) {
    return memAddress(buffer);
  }

  /**
   * Used by the GL shims to resolve a synthetic address back to its buffer.
   * Removes the entry: every memAddress() call site resolves exactly once, and
   * without removal the map would grow forever (called per texture/message).
   */
  public static Buffer bufferForAddress(final long address) {
    return BUFFERS.remove(address);
  }

  public static <T extends Buffer> T memSlice(final T buffer) {
    // Buffer.slice() is the Java 9 covariant overload (API 34+); the concrete
    // per-type slice() methods exist on every Android release.
    final Buffer slice;
    if(buffer instanceof final ByteBuffer bytes) {
      slice = bytes.slice().order(bytes.order());
    } else if(buffer instanceof IntBuffer) {
      slice = ((IntBuffer)buffer).slice();
    } else if(buffer instanceof FloatBuffer) {
      slice = ((FloatBuffer)buffer).slice();
    } else if(buffer instanceof java.nio.ShortBuffer) {
      slice = ((java.nio.ShortBuffer)buffer).slice();
    } else if(buffer instanceof java.nio.LongBuffer) {
      slice = ((java.nio.LongBuffer)buffer).slice();
    } else if(buffer instanceof java.nio.DoubleBuffer) {
      slice = ((java.nio.DoubleBuffer)buffer).slice();
    } else if(buffer instanceof java.nio.CharBuffer) {
      slice = ((java.nio.CharBuffer)buffer).slice();
    } else {
      throw new IllegalArgumentException("Unsupported buffer type: " + buffer.getClass());
    }
    @SuppressWarnings("unchecked")
    final T typed = (T)slice;
    return typed;
  }
}
