package legend.game.textures;

import legend.core.gpu.Bpp;
import legend.core.gpu.Rect4i;
import legend.core.renderer.Obj;
import legend.core.renderer.QuadBuilder;
import legend.core.renderer.Texture;
import legend.core.renderer.TextureDataFormat;
import legend.core.renderer.TextureDataType;
import legend.core.renderer.TextureInternalFormat;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.legendofdragoon.modloader.registries.RegistryId;
import org.lwjgl.BufferUtils;
import org.lwjgl.stb.STBRPContext;
import org.lwjgl.stb.STBRPNode;
import org.lwjgl.stb.STBRPRect;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

import static org.lwjgl.stb.STBRectPack.stbrp_init_target;
import static org.lwjgl.stb.STBRectPack.stbrp_pack_rects;

public class TexturePacker {
  private static final Logger LOGGER = LogManager.getFormatterLogger(TexturePacker.class);

  /** Default extruded border padding (pixels on each side) to prevent linear/mipmap atlas bleed. */
  public static final int DEFAULT_PADDING = 1;

  public final String name;
  private final int padding;

  private final Map<RegistryId, Rect4i> entryToRect = new HashMap<>();
  private final Map<RegistryId, Image> entryToImage = new HashMap<>();

  public TexturePacker(final String name) {
    this(name, DEFAULT_PADDING);
  }

  public TexturePacker(final String name, final int padding) {
    this.name = name;
    this.padding = Math.max(0, padding);
  }

  public void add(final RegistryId id, final Image image) {
    final Rect4i rect = new Rect4i();
    rect.w = image.width;
    rect.h = image.height;
    this.entryToRect.put(id, rect);
    this.entryToImage.put(id, image);
  }

  public Rect4i getRect(final RegistryId id) {
    return this.entryToRect.get(id);
  }

  public byte[] packToBytes(final int width, final int height) {
    final ByteBuffer buffer = this.packToBuffer(width, height, 0);
    final byte[] out = new byte[buffer.remaining()];
    buffer.get(0, out);
    return out;
  }

  public ByteBuffer packToBuffer(final int width, final int height) {
    return this.packToBuffer(width, height, this.padding);
  }

  public ByteBuffer packToBuffer(final int width, final int height, final int requestedPadding) {
    final int sizeBytes = Math.multiplyExact(Math.multiplyExact(width, height), 4);
    final ByteBuffer buffer = BufferUtils.createByteBuffer(sizeBytes);
    this.packInto(buffer, width, height, requestedPadding);
    return buffer;
  }

  public TextureAtlas pack(final int width, final int height) {
    return this.pack(width, height, this.padding);
  }

  public TextureAtlas pack(final int width, final int height, final int requestedPadding) {
    final int sizeBytes = Math.multiplyExact(Math.multiplyExact(width, height), 4);
    final ByteBuffer buffer = MemoryUtil.memCalloc(sizeBytes);
    final Texture texture;
    try {
      this.packInto(buffer, width, height, requestedPadding);

      texture = Texture.create("Atlas " + this.name, builder -> {
        builder.internalFormat(TextureInternalFormat.RGBA_8);
        builder.dataFormat(TextureDataFormat.RGBA);
        builder.dataType(TextureDataType.UBYTE);
        builder.data(buffer, width, height);
      });
    } finally {
      MemoryUtil.memFree(buffer);
    }

    final Map<RegistryId, TextureAtlasIcon> icons = new HashMap<>();
    final QuadBuilder builder = new QuadBuilder("Atlas " + this.name);

    for(final var entry : this.entryToRect.entrySet()) {
      final Rect4i rect = entry.getValue();

      builder.add();
      builder.bpp(Bpp.BITS_24);
      builder.posSize(1.0f, 1.0f);
      builder.uv(rect.x / (float)width, rect.y / (float)height);
      builder.uvSize(rect.w / (float)width, rect.h / (float)height);
    }

    final Obj obj = builder.build();
    final TextureAtlas atlas = new TextureAtlas(texture, obj, icons);

    int i = 0;
    for(final var entry : this.entryToRect.entrySet()) {
      final RegistryId id = entry.getKey();
      final Rect4i rect = entry.getValue();

      icons.put(id, new TextureAtlasIcon(atlas, rect, i * 4));
      i++;
    }

    return atlas;
  }

  private void packInto(final ByteBuffer target, final int width, final int height, final int requestedPadding) {
    if(this.entryToRect.isEmpty()) {
      return;
    }

    int appliedPadding = Math.max(0, requestedPadding);
    if(!this.tryPackRects(width, height, appliedPadding)) {
      if(appliedPadding > 0) {
        LOGGER.warn("Atlas %s (%dx%d) failed to pack with %dpx padding; retrying with 0px padding", this.name, width, height, appliedPadding);
        appliedPadding = 0;
        if(!this.tryPackRects(width, height, 0)) {
          throw new RuntimeException("Failed to pack texture atlas " + this.name);
        }
      } else {
        throw new RuntimeException("Failed to pack texture atlas " + this.name);
      }
    }

    for(final RegistryId entry : this.entryToRect.keySet()) {
      this.insertImage(target, width, entry, appliedPadding);
    }
  }

  private boolean tryPackRects(final int width, final int height, final int pad) {
    final int doublePad = pad * 2;
    try(
      final STBRPContext ctx = STBRPContext.malloc();
      final STBRPNode.Buffer nodes = STBRPNode.malloc(width); // documentation says that nodes should be >= width
      final STBRPRect.Buffer rectBuffer = STBRPRect.malloc(this.entryToRect.size())
    ) {
      int i = 0;
      for(final Rect4i icon : this.entryToRect.values()) {
        final STBRPRect rect = rectBuffer.get(i++);
        rect.x(0);
        rect.y(0);
        rect.w(icon.w + doublePad);
        rect.h(icon.h + doublePad);
      }

      stbrp_init_target(ctx, width, height, nodes);

      if(stbrp_pack_rects(ctx, rectBuffer) == 0) {
        return false;
      }

      i = 0;
      for(final Rect4i icon : this.entryToRect.values()) {
        final STBRPRect rect = rectBuffer.get(i++);
        icon.x = rect.x() + pad;
        icon.y = rect.y() + pad;
      }
      return true;
    }
  }

  private void insertImage(final ByteBuffer data, final int stride, final RegistryId entry, final int pad) {
    final Rect4i icon = this.entryToRect.get(entry);
    final Image image = this.entryToImage.get(entry);
    final int rowBytes = icon.w * 4;

    if(icon.w <= 0 || icon.h <= 0) {
      return;
    }

    for(int y = 0; y < icon.h; y++) {
      final int dstRowOffset = ((icon.y + y) * stride + icon.x) * 4;
      data.put(dstRowOffset, image.data, y * rowBytes, rowBytes);

      if(pad > 0) {
        final int leftPixel = data.getInt(dstRowOffset);
        final int rightPixel = data.getInt(dstRowOffset + rowBytes - 4);
        for(int p = 1; p <= pad; p++) {
          data.putInt(dstRowOffset - p * 4, leftPixel);
          data.putInt(dstRowOffset + rowBytes + (p - 1) * 4, rightPixel);
        }
      }
    }

    if(pad > 0) {
      final int paddedStartX = icon.x - pad;
      final int paddedRowBytes = (icon.w + pad * 2) * 4;
      final int topSrcOffset = (icon.y * stride + paddedStartX) * 4;
      final int bottomSrcOffset = ((icon.y + icon.h - 1) * stride + paddedStartX) * 4;

      for(int p = 1; p <= pad; p++) {
        data.put(((icon.y - p) * stride + paddedStartX) * 4, data, topSrcOffset, paddedRowBytes);
        data.put(((icon.y + icon.h - 1 + p) * stride + paddedStartX) * 4, data, bottomSrcOffset, paddedRowBytes);
      }
    }
  }
}
