package legend.core.renderer;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static legend.core.GameEngine.RENDERER;

/**
 * Container parser for GPU-compressed DDS and KTX2 2D textures (BC1, BC3, BC7, and ASTC LDR).
 *
 * <p>Validates headers, dimensions, mipmap chains, and byte bounds strictly before returning
 * direct-buffer mip views suitable for {@code glCompressedTexImage2D}.
 */
public final class CompressedTextureLoader {
  private CompressedTextureLoader() { }

  private static final int MAX_DIMENSION = 16_384;

  // DDS constants
  private static final int DDS_MAGIC = 0x2053_4444; // "DDS " little-endian
  private static final int DDS_HEADER_SIZE = 124;
  private static final int DDS_PIXELFORMAT_SIZE = 32;
  private static final int DDS_DXT10_HEADER_SIZE = 20;
  private static final int DDS_DATA_OFFSET = 4 + DDS_HEADER_SIZE;
  private static final int DDSD_MIPMAPCOUNT = 0x2_0000;
  private static final int DDSCAPS2_CUBEMAP = 0x200;
  private static final int DDSCAPS2_VOLUME = 0x20_0000;
  private static final int DDPF_FOURCC = 0x4;
  private static final int D3D10_RESOURCE_DIMENSION_TEXTURE2D = 3;
  private static final int DDS_RESOURCE_MISC_TEXTURECUBE = 0x4;

  private static final int FOURCC_DXT1 = 0x3154_5844; // "DXT1"
  private static final int FOURCC_DXT5 = 0x3554_5844; // "DXT5"
  private static final int FOURCC_DX10 = 0x3031_5844; // "DX10"

  // DXGI format codes
  private static final int DXGI_FORMAT_BC1_TYPELESS = 70;
  private static final int DXGI_FORMAT_BC1_UNORM = 71;
  private static final int DXGI_FORMAT_BC1_UNORM_SRGB = 72;
  private static final int DXGI_FORMAT_BC3_TYPELESS = 76;
  private static final int DXGI_FORMAT_BC3_UNORM = 77;
  private static final int DXGI_FORMAT_BC3_UNORM_SRGB = 78;
  private static final int DXGI_FORMAT_BC7_TYPELESS = 97;
  private static final int DXGI_FORMAT_BC7_UNORM = 98;
  private static final int DXGI_FORMAT_BC7_UNORM_SRGB = 99;

  // KTX2 constants
  private static final byte[] KTX2_IDENTIFIER = {
    (byte)0xAB, 0x4B, 0x54, 0x58, 0x20, 0x32, 0x30, (byte)0xBB, 0x0D, 0x0A, 0x1A, 0x0A
  };
  private static final int KTX2_HEADER_SIZE = 80;
  private static final int KTX2_LEVEL_INDEX_ENTRY_SIZE = 24;
  private static final int KTX2_SUPERCOMPRESSION_NONE = 0;

  // Vulkan format codes used by KTX2
  private static final int VK_FORMAT_BC1_RGB_UNORM_BLOCK = 131;
  private static final int VK_FORMAT_BC1_RGB_SRGB_BLOCK = 132;
  private static final int VK_FORMAT_BC1_RGBA_UNORM_BLOCK = 133;
  private static final int VK_FORMAT_BC1_RGBA_SRGB_BLOCK = 134;
  private static final int VK_FORMAT_BC3_UNORM_BLOCK = 137;
  private static final int VK_FORMAT_BC3_SRGB_BLOCK = 138;
  private static final int VK_FORMAT_BC7_UNORM_BLOCK = 145;
  private static final int VK_FORMAT_BC7_SRGB_BLOCK = 146;
  private static final int VK_FORMAT_ASTC_4X4_UNORM_BLOCK = 157;

  private static final CompressedFormat[] ASTC_FORMATS_BY_VK_OFFSET = {
    CompressedFormat.ASTC_4x4, CompressedFormat.ASTC_4x4_SRGB,
    CompressedFormat.ASTC_5x4, CompressedFormat.ASTC_5x4_SRGB,
    CompressedFormat.ASTC_5x5, CompressedFormat.ASTC_5x5_SRGB,
    CompressedFormat.ASTC_6x5, CompressedFormat.ASTC_6x5_SRGB,
    CompressedFormat.ASTC_6x6, CompressedFormat.ASTC_6x6_SRGB,
    CompressedFormat.ASTC_8x5, CompressedFormat.ASTC_8x5_SRGB,
    CompressedFormat.ASTC_8x6, CompressedFormat.ASTC_8x6_SRGB,
    CompressedFormat.ASTC_8x8, CompressedFormat.ASTC_8x8_SRGB,
    CompressedFormat.ASTC_10x5, CompressedFormat.ASTC_10x5_SRGB,
    CompressedFormat.ASTC_10x6, CompressedFormat.ASTC_10x6_SRGB,
    CompressedFormat.ASTC_10x8, CompressedFormat.ASTC_10x8_SRGB,
    CompressedFormat.ASTC_10x10, CompressedFormat.ASTC_10x10_SRGB,
    CompressedFormat.ASTC_12x10, CompressedFormat.ASTC_12x10_SRGB,
    CompressedFormat.ASTC_12x12, CompressedFormat.ASTC_12x12_SRGB,
  };

  public enum CompressedFormat {
    BC1_RGB(4, 4, 8, false),
    BC1_RGB_SRGB(4, 4, 8, true),
    BC1_RGBA(4, 4, 8, false),
    BC1_RGBA_SRGB(4, 4, 8, true),
    BC3_RGBA(4, 4, 16, false),
    BC3_RGBA_SRGB(4, 4, 16, true),
    BC7_RGBA(4, 4, 16, false),
    BC7_RGBA_SRGB(4, 4, 16, true),

    ASTC_4x4(4, 4, 16, false),
    ASTC_4x4_SRGB(4, 4, 16, true),
    ASTC_5x4(5, 4, 16, false),
    ASTC_5x4_SRGB(5, 4, 16, true),
    ASTC_5x5(5, 5, 16, false),
    ASTC_5x5_SRGB(5, 5, 16, true),
    ASTC_6x5(6, 5, 16, false),
    ASTC_6x5_SRGB(6, 5, 16, true),
    ASTC_6x6(6, 6, 16, false),
    ASTC_6x6_SRGB(6, 6, 16, true),
    ASTC_8x5(8, 5, 16, false),
    ASTC_8x5_SRGB(8, 5, 16, true),
    ASTC_8x6(8, 6, 16, false),
    ASTC_8x6_SRGB(8, 6, 16, true),
    ASTC_8x8(8, 8, 16, false),
    ASTC_8x8_SRGB(8, 8, 16, true),
    ASTC_10x5(10, 5, 16, false),
    ASTC_10x5_SRGB(10, 5, 16, true),
    ASTC_10x6(10, 6, 16, false),
    ASTC_10x6_SRGB(10, 6, 16, true),
    ASTC_10x8(10, 8, 16, false),
    ASTC_10x8_SRGB(10, 8, 16, true),
    ASTC_10x10(10, 10, 16, false),
    ASTC_10x10_SRGB(10, 10, 16, true),
    ASTC_12x10(12, 10, 16, false),
    ASTC_12x10_SRGB(12, 10, 16, true),
    ASTC_12x12(12, 12, 16, false),
    ASTC_12x12_SRGB(12, 12, 16, true);

    public final int blockWidth;
    public final int blockHeight;
    public final int blockBytes;
    public final boolean srgb;

    CompressedFormat(final int blockWidth, final int blockHeight, final int blockBytes, final boolean srgb) {
      this.blockWidth = blockWidth;
      this.blockHeight = blockHeight;
      this.blockBytes = blockBytes;
      this.srgb = srgb;
    }

    public boolean isBc1() {
      return this == BC1_RGB || this == BC1_RGB_SRGB || this == BC1_RGBA || this == BC1_RGBA_SRGB;
    }

    public boolean isBc3() {
      return this == BC3_RGBA || this == BC3_RGBA_SRGB;
    }

    public boolean isBc7() {
      return this == BC7_RGBA || this == BC7_RGBA_SRGB;
    }

    public boolean isAstc() {
      return this.ordinal() >= ASTC_4x4.ordinal();
    }

    public long expectedLevelSize(final int width, final int height) {
      final long blocksX = Math.max(1L, ((long)width + this.blockWidth - 1L) / this.blockWidth);
      final long blocksY = Math.max(1L, ((long)height + this.blockHeight - 1L) / this.blockHeight);
      return blocksX * blocksY * this.blockBytes;
    }
  }

  public record MipLevel(int width, int height, ByteBuffer data) {
    public MipLevel {
      if(width <= 0 || height <= 0) {
        throw new IllegalArgumentException("Invalid mip dimensions: " + width + "x" + height);
      }
      if(!data.isDirect()) {
        throw new IllegalArgumentException("Compressed mip buffer must be direct");
      }
    }
  }

  public static final class CompressedTexture {
    public final int width;
    public final int height;
    public final CompressedFormat format;
    public final List<MipLevel> mipLevels;

    public CompressedTexture(final int width, final int height, final CompressedFormat format, final List<MipLevel> mipLevels) {
      this.width = width;
      this.height = height;
      this.format = format;
      this.mipLevels = Collections.unmodifiableList(new ArrayList<>(mipLevels));
    }

    public long totalCompressedBytes() {
      long total = 0L;
      for(final MipLevel mip : this.mipLevels) {
        total += mip.data.remaining();
      }
      return total;
    }

    public boolean isSupportedByCurrentRenderer() {
      return supportsFormat(this.format);
    }
  }

  public static boolean supportsFormat(final CompressedFormat format) {
    return RENDERER.api() != null && RENDERER.api().supportsCompressedFormat(format);
  }

  public static boolean isDds(final ByteBuffer buffer) {
    if(buffer.remaining() < 4) {
      return false;
    }
    final int pos = buffer.position();
    return buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN).getInt(pos) == DDS_MAGIC;
  }

  public static boolean isKtx2(final ByteBuffer buffer) {
    if(buffer.remaining() < KTX2_IDENTIFIER.length) {
      return false;
    }
    final int pos = buffer.position();
    for(int i = 0; i < KTX2_IDENTIFIER.length; i++) {
      if(buffer.get(pos + i) != KTX2_IDENTIFIER[i]) {
        return false;
      }
    }
    return true;
  }

  public static boolean isCompressedExtension(final Path path) {
    final String name = path.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
    return name.endsWith(".dds") || name.endsWith(".ktx2");
  }

  public static CompressedTexture load(final Path path) {
    final byte[] bytes;
    try {
      bytes = Files.readAllBytes(path);
    } catch(final IOException e) {
      throw new RuntimeException("Failed to read compressed texture " + path, e);
    }

    final ByteBuffer direct = ByteBuffer.allocateDirect(bytes.length);
    direct.put(bytes).flip();
    return parse(direct);
  }

  public static CompressedTexture loadDds(final Path path) {
    final byte[] bytes;
    try {
      bytes = Files.readAllBytes(path);
    } catch(final IOException e) {
      throw new RuntimeException("Failed to read DDS texture " + path, e);
    }

    final ByteBuffer direct = ByteBuffer.allocateDirect(bytes.length);
    direct.put(bytes).flip();
    return parseDds(direct);
  }

  public static CompressedTexture loadKtx2(final Path path) {
    final byte[] bytes;
    try {
      bytes = Files.readAllBytes(path);
    } catch(final IOException e) {
      throw new RuntimeException("Failed to read KTX2 texture " + path, e);
    }

    final ByteBuffer direct = ByteBuffer.allocateDirect(bytes.length);
    direct.put(bytes).flip();
    return parseKtx2(direct);
  }

  public static CompressedTexture parse(final ByteBuffer source) {
    if(isDds(source)) {
      return parseDds(source);
    }
    if(isKtx2(source)) {
      return parseKtx2(source);
    }
    throw new IllegalArgumentException("Unrecognized compressed texture container (expected DDS or KTX2 magic)");
  }

  public static CompressedTexture parseDds(final ByteBuffer source) {
    final ByteBuffer buf = source.slice().order(ByteOrder.LITTLE_ENDIAN);
    final int size = buf.remaining();
    if(size < DDS_DATA_OFFSET) {
      throw new IllegalArgumentException("Truncated DDS header: " + size + " bytes");
    }

    final int magic = buf.getInt(0);
    if(magic != DDS_MAGIC) {
      throw new IllegalArgumentException("Invalid DDS magic: 0x" + Integer.toHexString(magic));
    }

    final int headerSize = buf.getInt(4);
    if(headerSize != DDS_HEADER_SIZE) {
      throw new IllegalArgumentException("Invalid DDS header size: " + headerSize);
    }

    final int flags = buf.getInt(8);
    final int height = buf.getInt(12);
    final int width = buf.getInt(16);
    final int rawMipCount = buf.getInt(28);
    final int pfSize = buf.getInt(76);
    final int pfFlags = buf.getInt(80);
    final int fourCc = buf.getInt(84);
    final int caps2 = buf.getInt(112);

    validateDimensions(width, height, "DDS");

    if((caps2 & (DDSCAPS2_CUBEMAP | DDSCAPS2_VOLUME)) != 0) {
      throw new IllegalArgumentException("DDS cubemap and volume textures are not supported");
    }
    if(pfSize != DDS_PIXELFORMAT_SIZE) {
      throw new IllegalArgumentException("Invalid DDS pixel format size: " + pfSize);
    }
    if((pfFlags & DDPF_FOURCC) == 0) {
      throw new IllegalArgumentException("Unsupported uncompressed DDS texture (missing DDPF_FOURCC)");
    }

    int dataOffset = DDS_DATA_OFFSET;
    final CompressedFormat format;
    switch(fourCc) {
      case FOURCC_DXT1 -> format = CompressedFormat.BC1_RGBA;
      case FOURCC_DXT5 -> format = CompressedFormat.BC3_RGBA;
      case FOURCC_DX10 -> {
        if(size < DDS_DATA_OFFSET + DDS_DXT10_HEADER_SIZE) {
          throw new IllegalArgumentException("Truncated DDS DX10 extended header");
        }
        final int dxgiFormat = buf.getInt(DDS_DATA_OFFSET);
        final int resourceDimension = buf.getInt(DDS_DATA_OFFSET + 4);
        final int miscFlag = buf.getInt(DDS_DATA_OFFSET + 8);
        final int arraySize = buf.getInt(DDS_DATA_OFFSET + 12);
        dataOffset += DDS_DXT10_HEADER_SIZE;

        if(resourceDimension != D3D10_RESOURCE_DIMENSION_TEXTURE2D) {
          throw new IllegalArgumentException("Unsupported DDS DX10 resource dimension: " + resourceDimension);
        }
        if((miscFlag & DDS_RESOURCE_MISC_TEXTURECUBE) != 0) {
          throw new IllegalArgumentException("DDS cubemap textures are not supported");
        }
        if(arraySize != 1) {
          throw new IllegalArgumentException("Unsupported DDS DX10 array size: " + arraySize);
        }

        format = mapDxgiFormat(dxgiFormat);
      }
      default -> throw new IllegalArgumentException("Unsupported DDS FourCC: 0x" + Integer.toHexString(fourCc));
    }

    final int maxMips = GlCommonBase.computeMipLevelCount(width, height);
    final int mipCount = (flags & DDSD_MIPMAPCOUNT) != 0 && rawMipCount != 0 ? rawMipCount : 1;
    if(mipCount < 1 || mipCount > maxMips) {
      throw new IllegalArgumentException("Invalid DDS mip count " + mipCount + " for " + width + "x" + height + " (max " + maxMips + ")");
    }

    final List<MipLevel> levels = new ArrayList<>(mipCount);
    long cursor = dataOffset;
    int mipW = width;
    int mipH = height;

    for(int level = 0; level < mipCount; level++) {
      final long levelSize = format.expectedLevelSize(mipW, mipH);
      if(levelSize <= 0L || levelSize > Integer.MAX_VALUE || cursor + levelSize > size) {
        throw new IllegalArgumentException(
          "Truncated DDS mip level " + level + " (" + mipW + "x" + mipH + "): need " + levelSize + " bytes at offset " + cursor + " of " + size
        );
      }

      levels.add(new MipLevel(mipW, mipH, sliceDirect(buf, (int)cursor, (int)levelSize)));
      cursor += levelSize;
      mipW = Math.max(1, mipW >>> 1);
      mipH = Math.max(1, mipH >>> 1);
    }

    return new CompressedTexture(width, height, format, levels);
  }

  public static CompressedTexture parseKtx2(final ByteBuffer source) {
    final ByteBuffer buf = source.slice().order(ByteOrder.LITTLE_ENDIAN);
    final int size = buf.remaining();
    if(size < KTX2_HEADER_SIZE) {
      throw new IllegalArgumentException("Truncated KTX2 header: " + size + " bytes");
    }

    if(!isKtx2(buf)) {
      throw new IllegalArgumentException("Invalid KTX2 identifier");
    }

    final int vkFormat = buf.getInt(12);
    final int width = buf.getInt(20);
    final int height = buf.getInt(24);
    final int pixelDepth = buf.getInt(28);
    final int layerCount = buf.getInt(32);
    final int faceCount = buf.getInt(36);
    final int rawLevelCount = buf.getInt(40);
    final int supercompressionScheme = buf.getInt(44);

    validateDimensions(width, height, "KTX2");

    if(pixelDepth != 0) {
      throw new IllegalArgumentException("Unsupported 3D KTX2 texture (pixelDepth=" + pixelDepth + ")");
    }
    if(layerCount != 0) {
      throw new IllegalArgumentException("Unsupported KTX2 texture array (layerCount=" + layerCount + ")");
    }
    if(faceCount != 1) {
      throw new IllegalArgumentException("Unsupported KTX2 faceCount: " + faceCount);
    }
    if(supercompressionScheme != KTX2_SUPERCOMPRESSION_NONE) {
      throw new IllegalArgumentException("Unsupported KTX2 supercompression scheme: " + supercompressionScheme);
    }

    final CompressedFormat format = mapVkFormat(vkFormat);
    final int maxMips = GlCommonBase.computeMipLevelCount(width, height);
    final int levelCount = rawLevelCount == 0 ? 1 : rawLevelCount;
    if(levelCount < 1 || levelCount > maxMips) {
      throw new IllegalArgumentException("Invalid KTX2 levelCount " + levelCount + " for " + width + "x" + height + " (max " + maxMips + ")");
    }

    final long levelIndexEnd = (long)KTX2_HEADER_SIZE + (long)levelCount * KTX2_LEVEL_INDEX_ENTRY_SIZE;
    if(levelIndexEnd > size) {
      throw new IllegalArgumentException("Truncated KTX2 level index table");
    }

    final List<MipLevel> levels = new ArrayList<>(levelCount);
    int mipW = width;
    int mipH = height;

    for(int level = 0; level < levelCount; level++) {
      final int entryOffset = KTX2_HEADER_SIZE + level * KTX2_LEVEL_INDEX_ENTRY_SIZE;
      final long byteOffset = buf.getLong(entryOffset);
      final long byteLength = buf.getLong(entryOffset + 8);
      final long uncompressedByteLength = buf.getLong(entryOffset + 16);

      if(byteOffset < levelIndexEnd || byteLength <= 0L || byteLength > size || byteOffset > size - byteLength) {
        throw new IllegalArgumentException(
          "Invalid KTX2 mip level " + level + " range: offset=" + byteOffset + " length=" + byteLength + " fileSize=" + size
        );
      }
      for(int previous = KTX2_HEADER_SIZE; previous < entryOffset; previous += KTX2_LEVEL_INDEX_ENTRY_SIZE) {
        final long start = buf.getLong(previous);
        if(byteOffset < start + buf.getLong(previous + 8) && start < byteOffset + byteLength) {
          throw new IllegalArgumentException("KTX2 mip level " + level + " overlaps another level");
        }
      }
      if(uncompressedByteLength != byteLength) {
        throw new IllegalArgumentException("KTX2 mip level " + level + " has mismatched byteLength vs uncompressedByteLength");
      }

      final long expectedSize = format.expectedLevelSize(mipW, mipH);
      if(byteLength < expectedSize) {
        throw new IllegalArgumentException(
          "KTX2 mip level " + level + " (" + mipW + "x" + mipH + ") is smaller than expected: " + byteLength + " < " + expectedSize
        );
      }

      levels.add(new MipLevel(mipW, mipH, sliceDirect(buf, (int)byteOffset, (int)expectedSize)));
      mipW = Math.max(1, mipW >>> 1);
      mipH = Math.max(1, mipH >>> 1);
    }

    return new CompressedTexture(width, height, format, levels);
  }

  private static void validateDimensions(final int width, final int height, final String container) {
    if(width <= 0 || height <= 0 || width > MAX_DIMENSION || height > MAX_DIMENSION) {
      throw new IllegalArgumentException("Invalid " + container + " dimensions: " + width + "x" + height);
    }
  }

  private static CompressedFormat mapDxgiFormat(final int dxgiFormat) {
    return switch(dxgiFormat) {
      case DXGI_FORMAT_BC1_TYPELESS, DXGI_FORMAT_BC1_UNORM -> CompressedFormat.BC1_RGBA;
      case DXGI_FORMAT_BC1_UNORM_SRGB -> CompressedFormat.BC1_RGBA_SRGB;
      case DXGI_FORMAT_BC3_TYPELESS, DXGI_FORMAT_BC3_UNORM -> CompressedFormat.BC3_RGBA;
      case DXGI_FORMAT_BC3_UNORM_SRGB -> CompressedFormat.BC3_RGBA_SRGB;
      case DXGI_FORMAT_BC7_TYPELESS, DXGI_FORMAT_BC7_UNORM -> CompressedFormat.BC7_RGBA;
      case DXGI_FORMAT_BC7_UNORM_SRGB -> CompressedFormat.BC7_RGBA_SRGB;
      default -> throw new IllegalArgumentException("Unsupported DDS DXGI format: " + dxgiFormat);
    };
  }

  private static CompressedFormat mapVkFormat(final int vkFormat) {
    if(vkFormat >= VK_FORMAT_ASTC_4X4_UNORM_BLOCK && vkFormat < VK_FORMAT_ASTC_4X4_UNORM_BLOCK + ASTC_FORMATS_BY_VK_OFFSET.length) {
      return ASTC_FORMATS_BY_VK_OFFSET[vkFormat - VK_FORMAT_ASTC_4X4_UNORM_BLOCK];
    }

    return switch(vkFormat) {
      case VK_FORMAT_BC1_RGB_UNORM_BLOCK -> CompressedFormat.BC1_RGB;
      case VK_FORMAT_BC1_RGB_SRGB_BLOCK -> CompressedFormat.BC1_RGB_SRGB;
      case VK_FORMAT_BC1_RGBA_UNORM_BLOCK -> CompressedFormat.BC1_RGBA;
      case VK_FORMAT_BC1_RGBA_SRGB_BLOCK -> CompressedFormat.BC1_RGBA_SRGB;
      case VK_FORMAT_BC3_UNORM_BLOCK -> CompressedFormat.BC3_RGBA;
      case VK_FORMAT_BC3_SRGB_BLOCK -> CompressedFormat.BC3_RGBA_SRGB;
      case VK_FORMAT_BC7_UNORM_BLOCK -> CompressedFormat.BC7_RGBA;
      case VK_FORMAT_BC7_SRGB_BLOCK -> CompressedFormat.BC7_RGBA_SRGB;
      default -> throw new IllegalArgumentException("Unsupported KTX2 VkFormat: " + vkFormat);
    };
  }

  private static ByteBuffer sliceDirect(final ByteBuffer source, final int offset, final int length) {
    if(source.isDirect()) {
      return source.slice(offset, length);
    }
    final ByteBuffer copy = ByteBuffer.allocateDirect(length);
    final ByteBuffer view = source.duplicate();
    view.position(offset).limit(offset + length);
    copy.put(view).flip();
    return copy;
  }
}
