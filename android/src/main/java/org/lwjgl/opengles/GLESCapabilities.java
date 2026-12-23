package org.lwjgl.opengles;

import java.util.Set;

/** The extension flags the shared renderer checks, read from the live context. */
public final class GLESCapabilities {
  public final boolean GL_EXT_texture_compression_s3tc;
  public final boolean GL_EXT_texture_compression_dxt1;
  public final boolean GL_EXT_texture_compression_s3tc_srgb;
  public final boolean GL_EXT_texture_compression_bptc;
  public final boolean GL_KHR_texture_compression_astc_ldr;
  public final boolean GL_OES_texture_compression_astc;
  public final boolean GL_EXT_texture_filter_anisotropic;

  GLESCapabilities(final Set<String> extensions) {
    this.GL_EXT_texture_compression_s3tc = extensions.contains("GL_EXT_texture_compression_s3tc");
    this.GL_EXT_texture_compression_dxt1 = extensions.contains("GL_EXT_texture_compression_dxt1");
    this.GL_EXT_texture_compression_s3tc_srgb = extensions.contains("GL_EXT_texture_compression_s3tc_srgb");
    this.GL_EXT_texture_compression_bptc = extensions.contains("GL_EXT_texture_compression_bptc");
    this.GL_KHR_texture_compression_astc_ldr = extensions.contains("GL_KHR_texture_compression_astc_ldr");
    this.GL_OES_texture_compression_astc = extensions.contains("GL_OES_texture_compression_astc");
    this.GL_EXT_texture_filter_anisotropic = extensions.contains("GL_EXT_texture_filter_anisotropic");
  }
}
