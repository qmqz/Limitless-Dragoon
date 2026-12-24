package org.lwjgl.system;

import org.lwjgl.BufferUtils;
import org.lwjgl.PointerBuffer;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.nio.ShortBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Android replacement for LWJGL MemoryStack backed by a per-thread reusable
 * direct ByteBuffer bump allocator, eliminating per-frame direct-buffer native
 * malloc/free and Cleaner churn. Oversized allocations fall back to heap-owned
 * direct buffers via {@link BufferUtils}.
 */
public class MemoryStack implements AutoCloseable {
  private static final int DEFAULT_CAPACITY = 64 * 1024;
  private static final ThreadLocal<MemoryStack> TLS = ThreadLocal.withInitial(() -> new MemoryStack(DEFAULT_CAPACITY));

  private final ByteBuffer buffer;
  private int pointer;
  private int[] frames = new int[64];
  private int frameIndex;

  protected MemoryStack() {
    this(DEFAULT_CAPACITY);
  }

  private MemoryStack(final int capacity) {
    this.buffer = ByteBuffer.allocateDirect(capacity).order(ByteOrder.nativeOrder());
  }

  public static MemoryStack stackPush() {
    return TLS.get().push();
  }

  public MemoryStack push() {
    if(this.frameIndex == this.frames.length) {
      this.frames = Arrays.copyOf(this.frames, this.frames.length * 2);
    }
    this.frames[this.frameIndex++] = this.pointer;
    return this;
  }

  public void pop() {
    if(this.frameIndex > 0) {
      this.pointer = this.frames[--this.frameIndex];
    }
  }

  @Override
  public void close() {
    this.pop();
  }

  public ByteBuffer malloc(final int size) {
    if(size < 0) {
      throw new IllegalArgumentException("Negative size: " + size);
    }
    final int aligned = (this.pointer + 7) & ~7;
    if(aligned + size <= this.buffer.capacity()) {
      this.pointer = aligned + size;
      this.buffer.limit(this.pointer).position(aligned);
      final ByteBuffer slice = this.buffer.slice().order(ByteOrder.nativeOrder());
      this.buffer.clear();
      return slice;
    }
    return BufferUtils.createByteBuffer(size);
  }

  public IntBuffer mallocInt(final int size) {
    return this.malloc(size * Integer.BYTES).asIntBuffer();
  }

  public FloatBuffer mallocFloat(final int size) {
    return this.malloc(size * Float.BYTES).asFloatBuffer();
  }

  public ShortBuffer mallocShort(final int size) {
    return this.malloc(size * Short.BYTES).asShortBuffer();
  }

  public LongBuffer mallocLong(final int size) {
    return this.malloc(size * Long.BYTES).asLongBuffer();
  }

  public PointerBuffer mallocPointer(final int size) {
    return PointerBuffer.allocateDirect(size);
  }

  public ByteBuffer UTF8(final CharSequence text) {
    final byte[] bytes = text.toString().getBytes(StandardCharsets.UTF_8);
    final ByteBuffer out = this.malloc(bytes.length + 1);
    out.put(bytes).put((byte)0).flip();
    return out;
  }
}
