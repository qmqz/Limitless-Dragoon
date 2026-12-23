package org.lwjgl.stb;

import org.lwjgl.system.MemoryStack;

/** See {@link STBVorbis}. */
public final class STBVorbisInfo {
  private STBVorbisInfo() { }

  public static STBVorbisInfo malloc(final MemoryStack stack) {
    return new STBVorbisInfo();
  }

  public int channels() {
    return 0;
  }

  public int sample_rate() {
    return 0;
  }
}
