package legend.game.android;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/** Extract selected stacks from Android 12+ debuggerd/proto/tombstone.proto.
 *  Never copy raw memory, registers, command lines or system log buffers into logs. */
final class NativeCrashTrace {
  private NativeCrashTrace() { }

  static String describe(final InputStream input) throws IOException {
    final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    final byte[] block = new byte[8192];
    for(int n; (n = input.read(block)) != -1;) {
      if(bytes.size() + n > 4 * 1024 * 1024) {
        throw new IOException("Oversized native trace");
      }
      bytes.write(block, 0, n);
    }

    final ByteBuffer root = ByteBuffer.wrap(bytes.toByteArray());
    final long tid = number(root, 6);
    if(tid == 0) {
      throw new IOException("Missing faulting thread");
    }
    final ByteBuffer signal = field(root, 10);
    final StringBuilder out = new StringBuilder("Native crash: ").append(text(signal, 2))
      .append(' ').append(text(signal, 4)).append(" pid=").append(number(root, 5))
      .append(" tid=").append(tid).append(" uptime=").append(number(root, 20)).append("s");
    if(number(signal, 8) != 0) {
      out.append(" address=0x").append(Long.toHexString(number(signal, 9)));
    }
    out.append('\n');
    final String abort = text(root, 14);
    if(!abort.isEmpty()) out.append("Abort: ").append(abort).append('\n');
    final String cause = text(field(root, 15), 1);
    if(!cause.isEmpty()) out.append("Cause: ").append(cause).append('\n');
    final StringBuilder related = new StringBuilder();
    // threads is a map keyed by tid. The crashing thread need not be first.
    for(ByteBuffer entry; (entry = next(root, 16, 2)) != null;) {
      final long id = number(entry, 1);
      final boolean fault = id == tid;
      final ByteBuffer thread = field(entry, 2);
      final String threadName = text(thread, 2);
      if(!fault && (related.length() > 24000 ||
        !(id == number(root, 5) || relevant(threadName)))) {
        continue;
      }
      final StringBuilder stack = fault ? out : related;
      stack.append(fault ? "Faulting thread: " : "Related thread: ").append(threadName)
        .append(" tid=").append(id).append('\n');
      final String note = text(thread, 7);
      if(!note.isEmpty()) stack.append(note).append('\n');
      for(int i = 0; i < (fault ? 64 : 12); i++) {
        final ByteBuffer frame = next(thread, 4, 2);
        if(frame == null) {
          break;
        }
        final String file = text(frame, 6);
        stack.append("  #").append(i).append(" pc ").append(Long.toHexString(number(frame, 1)))
          .append(' ').append(file.substring(file.lastIndexOf('/') + 1));
        final String name = text(frame, 4);
        if(!name.isEmpty()) {
          stack.append(" (").append(name).append('+').append(number(frame, 5)).append(')');
        }
        if(fault) {
          final String build = text(frame, 8);
          if(!build.isEmpty()) stack.append(" build=").append(build);
          final long offset = number(frame, 7);
          if(offset != 0) stack.append(" mapOffset=0x").append(Long.toHexString(offset));
        }
        stack.append('\n');
      }
    }
    if(out.indexOf("Faulting thread: ") < 0) out.append("Faulting thread missing from trace\n");
    return out.append(related).toString();
  }

  static boolean relevant(final String name) {
    return name.startsWith("GameEngine") || name.startsWith("Audio") || name.startsWith("AL-Source")
      || name.startsWith("RenderThread") || name.startsWith("HeapTask") || name.startsWith("Jit thread")
      || name.startsWith("mali") || name.startsWith("Mali") || name.equals("main");
  }

  private static long number(final ByteBuffer data, final int id) throws IOException {
    final ByteBuffer value = next(data.duplicate(), id, 0);
    return value == null ? 0 : varint(value);
  }

  private static ByteBuffer field(final ByteBuffer data, final int id) throws IOException {
    final ByteBuffer value = next(data.duplicate(), id, 2);
    return value == null ? ByteBuffer.allocate(0) : value;
  }

  private static String text(final ByteBuffer data, final int id) throws IOException {
    final ByteBuffer value = field(data, id);
    value.limit(Math.min(256, value.remaining()));
    return StandardCharsets.UTF_8.decode(value).toString().replace('\n', ' ').replace('\r', ' ');
  }

  // Skip unknown protobuf fields in place, without materialising memory dumps.
  private static ByteBuffer next(final ByteBuffer data, final int id, final int wire) throws IOException {
    while(data.hasRemaining()) {
      final long tag = varint(data);
      final boolean match = tag == (id << 3 | wire);
      final long size;
      switch((int)(tag & 7)) {
        case 0:
          if(match) return data.slice();
          varint(data);
          continue;
        case 1: size = 8; break;
        case 2: size = varint(data); break;
        case 5: size = 4; break;
        default: throw new IOException("Unsupported trace field");
      }
      if(size < 0 || size > data.remaining()) throw new IOException("Truncated trace");
      final ByteBuffer value = match ? data.slice() : null;
      data.position(data.position() + (int)size);
      if(match) {
        value.limit((int)size);
        return value;
      }
    }
    return null;
  }

  private static long varint(final ByteBuffer data) throws IOException {
    long value = 0;
    for(int shift = 0; shift < 64 && data.hasRemaining(); shift += 7) {
      final byte b = data.get();
      value |= (long)(b & 0x7f) << shift;
      if(b >= 0) return value;
    }
    throw new IOException("Invalid trace integer");
  }
}
