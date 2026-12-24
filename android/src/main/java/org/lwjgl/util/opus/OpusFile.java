package org.lwjgl.util.opus;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;

/**
 * Android replacement for LWJGL's opusfile bindings, backed by libopusfile
 * via the {@code scopus} JNI library (see lwjgl-opus 3.4.3 signatures).
 */
public final class OpusFile {
  static {
    System.loadLibrary("scopus");
  }

  private OpusFile() { }

  private static native long nop_open_memory(ByteBuffer data, IntBuffer error);

  /** The data buffer must stay alive for the life of the returned handle. */
  public static long op_open_memory(final ByteBuffer data, final IntBuffer error) {
    return nop_open_memory(data, error);
  }

  private static native long nop_open_file(byte[] path, IntBuffer error);

  public static long op_open_file(final CharSequence path, final IntBuffer error) {
    // Relative paths resolve against the game folder, not the process cwd
    final String absolute = legend.game.android.JdkCompat.absolute(java.nio.file.Path.of(path.toString())).toString();
    return nop_open_file((absolute + '\0').getBytes(java.nio.charset.StandardCharsets.UTF_8), error);
  }

  public static native int op_pcm_seek(long of, long pcm_offset);

  public static native void op_free(long of);

  public static native int op_channel_count(long of, int li);

  public static native long op_pcm_total(long of, int li);

  private static native int nop_read(long of, ShortBuffer pcm, int pcmPos, int pcmRem, IntBuffer li, int liPos);

  public static int op_read(final long of, final ShortBuffer pcm, final IntBuffer li) {
    return nop_read(of, pcm, pcm != null ? pcm.position() : 0, pcm != null ? pcm.remaining() : 0, li, li != null ? li.position() : 0);
  }
}
