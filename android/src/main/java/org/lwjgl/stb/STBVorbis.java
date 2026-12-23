package org.lwjgl.stb;

import java.nio.IntBuffer;
import java.nio.ShortBuffer;

/**
 * Ogg Vorbis music overrides aren't supported on Android yet: opening one fails
 * with VORBIS_feature_not_supported, which the caller logs before falling back
 * to the original music. Opus overrides work.
 */
public final class STBVorbis {
  private static final int VORBIS_FEATURE_NOT_SUPPORTED = 4;

  private STBVorbis() { }

  public static long stb_vorbis_open_filename(final CharSequence filename, final IntBuffer error, final Object allocBuffer) {
    error.put(error.position(), VORBIS_FEATURE_NOT_SUPPORTED);
    return 0L;
  }

  public static void stb_vorbis_close(final long handle) { }

  public static STBVorbisInfo stb_vorbis_get_info(final long handle, final STBVorbisInfo info) {
    return info;
  }

  public static int stb_vorbis_stream_length_in_samples(final long handle) {
    return 0;
  }

  public static int stb_vorbis_get_samples_short_interleaved(final long handle, final int channels, final ShortBuffer buffer) {
    return 0;
  }

  public static boolean stb_vorbis_seek_start(final long handle) {
    return false;
  }

  public static boolean stb_vorbis_seek(final long handle, final int sample) {
    return false;
  }
}
