package legend.core.renderer.opengles;

import legend.core.lang.RawText;
import legend.core.renderer.CompressedTextureLoader;
import legend.core.renderer.GlCommonBase;
import legend.core.renderer.Texture;
import legend.core.renderer.TextureDataFormat;
import legend.core.renderer.TextureDataType;
import legend.core.renderer.TextureInternalFormat;
import legend.game.ui.GameOverlay;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.annotation.Nullable;
import java.nio.Buffer;
import java.nio.ByteBuffer;

import static legend.core.GameEngine.RENDERER;
import static org.lwjgl.opengles.EXTTextureCompressionBPTC.GL_COMPRESSED_RGBA_BPTC_UNORM_EXT;
import static org.lwjgl.opengles.EXTTextureCompressionBPTC.GL_COMPRESSED_SRGB_ALPHA_BPTC_UNORM_EXT;
import static org.lwjgl.opengles.EXTTextureCompressionS3TC.GL_COMPRESSED_RGBA_S3TC_DXT1_EXT;
import static org.lwjgl.opengles.EXTTextureCompressionS3TC.GL_COMPRESSED_RGBA_S3TC_DXT5_EXT;
import static org.lwjgl.opengles.EXTTextureCompressionS3TC.GL_COMPRESSED_RGB_S3TC_DXT1_EXT;
import static org.lwjgl.opengles.EXTTextureCompressionS3TCSRGB.GL_COMPRESSED_SRGB_ALPHA_S3TC_DXT1_EXT;
import static org.lwjgl.opengles.EXTTextureCompressionS3TCSRGB.GL_COMPRESSED_SRGB_ALPHA_S3TC_DXT5_EXT;
import static org.lwjgl.opengles.EXTTextureCompressionS3TCSRGB.GL_COMPRESSED_SRGB_S3TC_DXT1_EXT;
import static org.lwjgl.opengles.EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT;
import static org.lwjgl.opengles.GLES20.GL_CLAMP_TO_EDGE;
import static org.lwjgl.opengles.GLES20.GL_DEPTH_COMPONENT;
import static org.lwjgl.opengles.GLES20.GL_FLOAT;
import static org.lwjgl.opengles.GLES20.GL_LINEAR;
import static org.lwjgl.opengles.GLES20.GL_LINEAR_MIPMAP_LINEAR;
import static org.lwjgl.opengles.GLES20.GL_NEAREST;
import static org.lwjgl.opengles.GLES20.GL_REPEAT;
import static org.lwjgl.opengles.GLES20.GL_RGB;
import static org.lwjgl.opengles.GLES20.GL_RGBA;
import static org.lwjgl.opengles.GLES20.GL_TEXTURE;
import static org.lwjgl.opengles.GLES20.GL_TEXTURE0;
import static org.lwjgl.opengles.GLES20.GL_TEXTURE_2D;
import static org.lwjgl.opengles.GLES20.GL_TEXTURE_MAG_FILTER;
import static org.lwjgl.opengles.GLES20.GL_TEXTURE_MIN_FILTER;
import static org.lwjgl.opengles.GLES20.GL_TEXTURE_WRAP_S;
import static org.lwjgl.opengles.GLES20.GL_TEXTURE_WRAP_T;
import static org.lwjgl.opengles.GLES20.GL_UNPACK_ALIGNMENT;
import static org.lwjgl.opengles.GLES20.GL_UNSIGNED_BYTE;
import static org.lwjgl.opengles.GLES20.GL_UNSIGNED_INT;
import static org.lwjgl.opengles.GLES20.GL_UNSIGNED_SHORT;
import static org.lwjgl.opengles.GLES20.glActiveTexture;
import static org.lwjgl.opengles.GLES20.glBindTexture;
import static org.lwjgl.opengles.GLES20.glCompressedTexImage2D;
import static org.lwjgl.opengles.GLES20.glDeleteTextures;
import static org.lwjgl.opengles.GLES20.glGenTextures;
import static org.lwjgl.opengles.GLES20.glGenerateMipmap;
import static org.lwjgl.opengles.GLES20.glGetInteger;
import static org.lwjgl.opengles.GLES20.glPixelStorei;
import static org.lwjgl.opengles.GLES20.glTexImage2D;
import static org.lwjgl.opengles.GLES20.glTexParameterf;
import static org.lwjgl.opengles.GLES20.glTexParameteri;
import static org.lwjgl.opengles.GLES20.glTexSubImage2D;
import static org.lwjgl.opengles.GLES30.GL_DEPTH_COMPONENT24;
import static org.lwjgl.opengles.GLES30.GL_DEPTH_COMPONENT32F;
import static org.lwjgl.opengles.GLES30.GL_R16UI;
import static org.lwjgl.opengles.GLES30.GL_R32UI;
import static org.lwjgl.opengles.GLES30.GL_RED_INTEGER;
import static org.lwjgl.opengles.GLES30.GL_RGB8;
import static org.lwjgl.opengles.GLES30.GL_RGBA8;
import static org.lwjgl.opengles.GLES30.GL_TEXTURE_MAX_LEVEL;
import static org.lwjgl.opengles.GLES32.glObjectLabel;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_RGBA_ASTC_10x10_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_RGBA_ASTC_10x5_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_RGBA_ASTC_10x6_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_RGBA_ASTC_10x8_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_RGBA_ASTC_12x10_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_RGBA_ASTC_12x12_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_RGBA_ASTC_4x4_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_RGBA_ASTC_5x4_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_RGBA_ASTC_5x5_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_RGBA_ASTC_6x5_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_RGBA_ASTC_6x6_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_RGBA_ASTC_8x5_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_RGBA_ASTC_8x6_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_RGBA_ASTC_8x8_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_SRGB8_ALPHA8_ASTC_10x10_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_SRGB8_ALPHA8_ASTC_10x5_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_SRGB8_ALPHA8_ASTC_10x6_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_SRGB8_ALPHA8_ASTC_10x8_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_SRGB8_ALPHA8_ASTC_12x10_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_SRGB8_ALPHA8_ASTC_12x12_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_SRGB8_ALPHA8_ASTC_4x4_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_SRGB8_ALPHA8_ASTC_5x4_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_SRGB8_ALPHA8_ASTC_5x5_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_SRGB8_ALPHA8_ASTC_6x5_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_SRGB8_ALPHA8_ASTC_6x6_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_SRGB8_ALPHA8_ASTC_8x5_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_SRGB8_ALPHA8_ASTC_8x6_KHR;
import static org.lwjgl.opengles.KHRTextureCompressionASTCLDR.GL_COMPRESSED_SRGB8_ALPHA8_ASTC_8x8_KHR;
import static org.lwjgl.system.MemoryUtil.memAddress;

public final class GlesTexture extends Texture {
  private static final Logger LOGGER = LogManager.getFormatterLogger(GlesTexture.class);

  static void unbind() {
    for(int i = 0; i <= maxUsedTextureUnit; i++) {
      if(currentTextures[i] != 0) {
        currentTextures[i] = 0;
        glActiveTexture(GL_TEXTURE0 + i);
        glBindTexture(GL_TEXTURE_2D, 0);
      }
    }
    maxUsedTextureUnit = -1;
  }

  static void resetCachedBindings() {
    java.util.Arrays.fill(currentTextures, 0);
    maxUsedTextureUnit = -1;
  }

  private static final int[] currentTextures = new int[32];
  private static int maxUsedTextureUnit = -1;

  final int id;

  public final TextureInternalFormat internalFormat;
  public final TextureDataFormat dataFormat;
  public final TextureDataType dataType;

  public final boolean minFilter;
  public final boolean magFilter;
  public final boolean wrapS;
  public final boolean wrapT;

  private final boolean compressed;
  private final boolean r16ui;
  private boolean actuallyDeleted;

  GlesTexture(@Nullable final Buffer buffer, final String name, final int w, final int h, final TextureInternalFormat internalFormat, final TextureDataFormat dataFormat, final TextureDataType dataType, final boolean minFilter, final boolean magFilter, final boolean wrapS, final boolean wrapT) {
    this(buffer, name, w, h, internalFormat, dataFormat, dataType, minFilter, magFilter, wrapS, wrapT, false, 1.0f);
  }

  GlesTexture(@Nullable final Buffer buffer, final String name, final int w, final int h, final TextureInternalFormat internalFormat, final TextureDataFormat dataFormat, final TextureDataType dataType, final boolean minFilter, final boolean magFilter, final boolean wrapS, final boolean wrapT, final boolean generateMipmaps, final float maxAnisotropy) {
    super(name, w, h);
    this.id = glGenTextures();
    this.internalFormat = internalFormat;
    this.dataFormat = dataFormat;
    this.dataType = dataType;
    this.minFilter = minFilter;
    this.magFilter = magFilter;
    this.wrapS = wrapS;
    this.wrapT = wrapT;
    this.compressed = false;
    this.r16ui = false;
    this.use();

    if(RENDERER.api().debugEnabled()) {
      glObjectLabel(GL_TEXTURE, this.id, name);
    }

    final boolean canMipmap = generateMipmaps && (internalFormat == TextureInternalFormat.RGB_8 || internalFormat == TextureInternalFormat.RGBA_8);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, canMipmap && minFilter ? GL_LINEAR_MIPMAP_LINEAR : (minFilter ? GL_LINEAR : GL_NEAREST));
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, magFilter ? GL_LINEAR : GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, wrapS ? GL_REPEAT : GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, wrapT ? GL_REPEAT : GL_CLAMP_TO_EDGE);

    final int internalFormatVal = switch(internalFormat) {
      case RGB_8 -> GL_RGB8;
      case RGBA_8 -> GL_RGBA8;
      case R_32_UINT -> GL_R32UI;
      case DEPTH_COMPONENT -> switch(dataType) {
        case FLOAT -> GL_DEPTH_COMPONENT32F;
        case UINT -> GL_DEPTH_COMPONENT24;
        default -> GL_DEPTH_COMPONENT;
      };
    };

    if(buffer != null) {
      final int alignment = GlCommonBase.computeUnpackAlignment(w, dataFormat, dataType);
      if(alignment != 4) {
        glPixelStorei(GL_UNPACK_ALIGNMENT, alignment);
      }
      try {
        glTexImage2D(GL_TEXTURE_2D, 0, internalFormatVal, w, h, 0, this.getDataFormat(dataFormat), this.getDataType(dataType), memAddress(buffer));
      } finally {
        if(alignment != 4) {
          glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
        }
      }
    } else {
      glTexImage2D(GL_TEXTURE_2D, 0, internalFormatVal, w, h, 0, this.getDataFormat(dataFormat), this.getDataType(dataType), (ByteBuffer)null);
    }

    if(canMipmap) {
      glGenerateMipmap(GL_TEXTURE_2D);
    }
    this.applyAnisotropy(maxAnisotropy);
  }

  /** Creates a 16-bit unsigned integer ({@code GL_R16UI}) texture for PS1 15-bit VRAM backing. */
  GlesTexture(final String name, final int w, final int h) {
    super(name, w, h);
    this.id = glGenTextures();
    this.internalFormat = TextureInternalFormat.R_32_UINT;
    this.dataFormat = TextureDataFormat.RED_INT;
    this.dataType = TextureDataType.UINT;
    this.minFilter = false;
    this.magFilter = false;
    this.wrapS = false;
    this.wrapT = false;
    this.compressed = false;
    this.r16ui = true;
    this.use();

    if(RENDERER.api().debugEnabled()) {
      glObjectLabel(GL_TEXTURE, this.id, name);
    }

    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_R16UI, w, h, 0, GL_RED_INTEGER, GL_UNSIGNED_SHORT, (ByteBuffer)null);
  }

  /** Creates a GPU-compressed texture directly from parsed DDS/KTX2 mip levels. */
  GlesTexture(final CompressedTextureLoader.CompressedTexture texture, final String name, final boolean minFilter, final boolean magFilter, final boolean wrapS, final boolean wrapT, final float maxAnisotropy, final GlesApi api) {
    super(name, texture.width, texture.height);
    if(!api.supportsCompressedFormat(texture.format)) {
      throw new UnsupportedOperationException("OpenGLES context does not support compressed format " + texture.format);
    }

    this.id = glGenTextures();
    this.internalFormat = TextureInternalFormat.RGBA_8;
    this.dataFormat = TextureDataFormat.RGBA;
    this.dataType = TextureDataType.UBYTE;
    this.minFilter = minFilter;
    this.magFilter = magFilter;
    this.wrapS = wrapS;
    this.wrapT = wrapT;
    this.compressed = true;
    this.r16ui = false;
    this.use();

    if(api.debugEnabled()) {
      glObjectLabel(GL_TEXTURE, this.id, name);
    }

    final int glFormat = toGlesCompressedFormat(texture.format);
    final int mipCount = texture.mipLevels.size();
    final boolean hasMips = mipCount > 1;
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, mipCount - 1);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, hasMips && minFilter ? GL_LINEAR_MIPMAP_LINEAR : (minFilter ? GL_LINEAR : GL_NEAREST));
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, magFilter ? GL_LINEAR : GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, wrapS ? GL_REPEAT : GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, wrapT ? GL_REPEAT : GL_CLAMP_TO_EDGE);

    for(int level = 0; level < mipCount; level++) {
      final CompressedTextureLoader.MipLevel mip = texture.mipLevels.get(level);
      glCompressedTexImage2D(GL_TEXTURE_2D, level, glFormat, mip.width(), mip.height(), 0, mip.data());
    }

    this.applyAnisotropy(maxAnisotropy);
  }

  private void applyAnisotropy(final float requested) {
    if(!(RENDERER.api() instanceof final GlesApi api) || !api.supportsAnisotropy()) {
      return;
    }
    final float clamped = GlCommonBase.clampAnisotropy(requested, api.getHardwareMaxAnisotropy());
    if(clamped > 1.0f) {
      glTexParameterf(GL_TEXTURE_2D, GL_TEXTURE_MAX_ANISOTROPY_EXT, clamped);
    }
  }

  public boolean isCompressed() {
    return this.compressed;
  }

  public boolean isR16ui() {
    return this.r16ui;
  }

  private static int toGlesCompressedFormat(final CompressedTextureLoader.CompressedFormat format) {
    return switch(format) {
      case BC1_RGB -> GL_COMPRESSED_RGB_S3TC_DXT1_EXT;
      case BC1_RGB_SRGB -> GL_COMPRESSED_SRGB_S3TC_DXT1_EXT;
      case BC1_RGBA -> GL_COMPRESSED_RGBA_S3TC_DXT1_EXT;
      case BC1_RGBA_SRGB -> GL_COMPRESSED_SRGB_ALPHA_S3TC_DXT1_EXT;
      case BC3_RGBA -> GL_COMPRESSED_RGBA_S3TC_DXT5_EXT;
      case BC3_RGBA_SRGB -> GL_COMPRESSED_SRGB_ALPHA_S3TC_DXT5_EXT;
      case BC7_RGBA -> GL_COMPRESSED_RGBA_BPTC_UNORM_EXT;
      case BC7_RGBA_SRGB -> GL_COMPRESSED_SRGB_ALPHA_BPTC_UNORM_EXT;
      case ASTC_4x4 -> GL_COMPRESSED_RGBA_ASTC_4x4_KHR;
      case ASTC_4x4_SRGB -> GL_COMPRESSED_SRGB8_ALPHA8_ASTC_4x4_KHR;
      case ASTC_5x4 -> GL_COMPRESSED_RGBA_ASTC_5x4_KHR;
      case ASTC_5x4_SRGB -> GL_COMPRESSED_SRGB8_ALPHA8_ASTC_5x4_KHR;
      case ASTC_5x5 -> GL_COMPRESSED_RGBA_ASTC_5x5_KHR;
      case ASTC_5x5_SRGB -> GL_COMPRESSED_SRGB8_ALPHA8_ASTC_5x5_KHR;
      case ASTC_6x5 -> GL_COMPRESSED_RGBA_ASTC_6x5_KHR;
      case ASTC_6x5_SRGB -> GL_COMPRESSED_SRGB8_ALPHA8_ASTC_6x5_KHR;
      case ASTC_6x6 -> GL_COMPRESSED_RGBA_ASTC_6x6_KHR;
      case ASTC_6x6_SRGB -> GL_COMPRESSED_SRGB8_ALPHA8_ASTC_6x6_KHR;
      case ASTC_8x5 -> GL_COMPRESSED_RGBA_ASTC_8x5_KHR;
      case ASTC_8x5_SRGB -> GL_COMPRESSED_SRGB8_ALPHA8_ASTC_8x5_KHR;
      case ASTC_8x6 -> GL_COMPRESSED_RGBA_ASTC_8x6_KHR;
      case ASTC_8x6_SRGB -> GL_COMPRESSED_SRGB8_ALPHA8_ASTC_8x6_KHR;
      case ASTC_8x8 -> GL_COMPRESSED_RGBA_ASTC_8x8_KHR;
      case ASTC_8x8_SRGB -> GL_COMPRESSED_SRGB8_ALPHA8_ASTC_8x8_KHR;
      case ASTC_10x5 -> GL_COMPRESSED_RGBA_ASTC_10x5_KHR;
      case ASTC_10x5_SRGB -> GL_COMPRESSED_SRGB8_ALPHA8_ASTC_10x5_KHR;
      case ASTC_10x6 -> GL_COMPRESSED_RGBA_ASTC_10x6_KHR;
      case ASTC_10x6_SRGB -> GL_COMPRESSED_SRGB8_ALPHA8_ASTC_10x6_KHR;
      case ASTC_10x8 -> GL_COMPRESSED_RGBA_ASTC_10x8_KHR;
      case ASTC_10x8_SRGB -> GL_COMPRESSED_SRGB8_ALPHA8_ASTC_10x8_KHR;
      case ASTC_10x10 -> GL_COMPRESSED_RGBA_ASTC_10x10_KHR;
      case ASTC_10x10_SRGB -> GL_COMPRESSED_SRGB8_ALPHA8_ASTC_10x10_KHR;
      case ASTC_12x10 -> GL_COMPRESSED_RGBA_ASTC_12x10_KHR;
      case ASTC_12x10_SRGB -> GL_COMPRESSED_SRGB8_ALPHA8_ASTC_12x10_KHR;
      case ASTC_12x12 -> GL_COMPRESSED_RGBA_ASTC_12x12_KHR;
      case ASTC_12x12_SRGB -> GL_COMPRESSED_SRGB8_ALPHA8_ASTC_12x12_KHR;
    };
  }

  private int getDataFormat(final TextureDataFormat format) {
    return switch(format) {
      case RGB -> GL_RGB;
      case RGBA -> GL_RGBA;
      case RED_INT -> GL_RED_INTEGER;
      case DEPTH_COMPONENT -> GL_DEPTH_COMPONENT;
    };
  }

  private int getDataType(final TextureDataType type) {
    return switch(type) {
      case UBYTE -> GL_UNSIGNED_BYTE;
      case UINT -> GL_UNSIGNED_INT;
      case FLOAT -> GL_FLOAT;
    };
  }

  private int prepareUpload(final int w, final int h, final TextureDataType dataType, final long availableBytes) {
    if(this.actuallyDeleted) {
      throw new IllegalStateException("Cannot update deleted texture " + this.name);
    }
    if(this.compressed) {
      throw new UnsupportedOperationException("Cannot upload uncompressed sub-image into compressed texture " + this.name);
    }
    final int alignment = GlCommonBase.validateUpload(w, h, this.dataFormat, dataType, this.r16ui, availableBytes);
    // Sampling only requires a binding, but glTexSubImage2D writes to the active unit.
    if(currentTextures[0] == this.id) {
      glActiveTexture(GL_TEXTURE0);
    } else {
      this.use();
    }
    return alignment;
  }

  @Override
  public void data(final int x, final int y, final int w, final int h, final TextureDataType dataType, final ByteBuffer data) {
    final int alignment = this.prepareUpload(w, h, dataType, data.remaining());
    final int glType = this.r16ui ? GL_UNSIGNED_SHORT : this.getDataType(dataType);
    if(alignment != 4) {
      glPixelStorei(GL_UNPACK_ALIGNMENT, alignment);
    }
    try {
      glTexSubImage2D(GL_TEXTURE_2D, 0, x, y, w, h, this.getDataFormat(this.dataFormat), glType, data);
    } finally {
      if(alignment != 4) {
        glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
      }
    }
  }

  @Override
  public void data(final int x, final int y, final int w, final int h, final TextureDataType dataType, final int[] data) {
    if(this.r16ui) {
      throw new UnsupportedOperationException("Use ByteBuffer 16-bit upload for R16UI texture " + this.name);
    }
    final int alignment = this.prepareUpload(w, h, dataType, (long)data.length * Integer.BYTES);
    if(alignment != 4) {
      glPixelStorei(GL_UNPACK_ALIGNMENT, alignment);
    }
    try {
      glTexSubImage2D(GL_TEXTURE_2D, 0, x, y, w, h, this.getDataFormat(this.dataFormat), this.getDataType(dataType), data);
    } finally {
      if(alignment != 4) {
        glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
      }
    }
  }

  @Override
  public void use(final int activeTexture) {
    GlCommonBase.validateTextureUnit(activeTexture);

    if(this.actuallyDeleted) {
      LOGGER.warn("%s used after being deleted", this.name);
      GameOverlay.addNotification(3, new RawText("Texture " + this.name + " used after being deleted"));
    }

    if(currentTextures[activeTexture] != this.id) {
      currentTextures[activeTexture] = this.id;
      if(activeTexture > maxUsedTextureUnit) {
        maxUsedTextureUnit = activeTexture;
      }
      glActiveTexture(GL_TEXTURE0 + activeTexture);
      glBindTexture(GL_TEXTURE_2D, this.id);
    }
  }

  @Override
  public void use() {
    this.use(0);
  }

  @Override
  public TextureInternalFormat internalFormat() {
    return this.internalFormat;
  }

  @Override
  public TextureDataFormat dataFormat() {
    return this.dataFormat;
  }

  @Override
  public TextureDataType dataType() {
    return this.dataType;
  }

  @Override
  public boolean minFilter() {
    return this.minFilter;
  }

  @Override
  public boolean magFilter() {
    return this.magFilter;
  }

  @Override
  public boolean wrapS() {
    return this.wrapS;
  }

  @Override
  public boolean wrapT() {
    return this.wrapT;
  }

  @Override
  protected void performDelete() {
    this.actuallyDeleted = true;
    for(int i = 0; i <= maxUsedTextureUnit; i++) {
      if(currentTextures[i] == this.id) {
        currentTextures[i] = 0;
      }
    }
    glDeleteTextures(this.id);
  }
}
