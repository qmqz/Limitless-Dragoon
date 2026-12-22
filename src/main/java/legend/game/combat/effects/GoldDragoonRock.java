package legend.game.combat.effects;

import legend.core.IoHelper;
import legend.core.gpu.Bpp;
import legend.core.renderer.Obj;
import legend.core.renderer.Texture;
import legend.core.renderer.TextureDataFormat;
import legend.core.renderer.TextureDataType;
import legend.core.renderer.TextureInternalFormat;
import legend.game.tmd.TmdObjLoader;
import legend.game.tmd.TmdObjTable1c;
import org.joml.Math;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;

import javax.annotation.Nullable;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import static legend.core.GameEngine.GPU;

/**
 * Smoother version of the molten rocks in the Gold Dragoon transformation. The retail rock is a box with 8 vertices and a 64x64 texture. This
 * splits each of its sides into a grid, turns the box into a lumpy rock, and resamples the texture at a higher resolution.
 */
public final class GoldDragoonRock {
  private GoldDragoonRock() { }

  /** Unlit, textured, gouraud-shaded, opaque quad */
  private static final int SUPPORTED_PRIMITIVE = 0x3d;
  private static final int PRIMITIVE_SIZE = 40;

  private static final int GRID_SIZE = 10;
  private static final int TEXTURE_SCALE = 8;
  /** How much of the box shape is rounded off */
  private static final float ROUNDNESS = 0.55f;

  private record Quad(int[] vertices, int[] u, int[] v, Vector3f[] colours, int tpage, int clut) { }

  public record Rock(Obj obj, Texture texture) { }

  /** @return null if the model isn't the retail rock, in which case it has to be rendered as it is */
  @Nullable
  public static Rock build(final String name, final TmdObjTable1c objTable) {
    final List<Quad> quads = new ArrayList<>();

    for(final TmdObjTable1c.Primitive primitive : objTable.primitives_10) {
      if(primitive.header() >>> 24 != SUPPORTED_PRIMITIVE) {
        return null;
      }

      for(final byte[] data : primitive.data()) {
        if(data.length < PRIMITIVE_SIZE) {
          return null;
        }

        quads.add(readQuad(data));
      }
    }

    if(quads.isEmpty()) {
      return null;
    }

    int minU = 0xff;
    int minV = 0xff;
    int maxU = 0;
    int maxV = 0;

    for(final Quad quad : quads) {
      // They all have to use the same 4-bit texture
      if(quad.tpage != quads.getFirst().tpage || quad.clut != quads.getFirst().clut || Bpp.of(quad.tpage >>> 7 & 0b11) != Bpp.BITS_4) {
        return null;
      }

      for(int i = 0; i < 4; i++) {
        minU = Math.min(minU, quad.u[i]);
        minV = Math.min(minV, quad.v[i]);
        maxU = Math.max(maxU, quad.u[i]);
        maxV = Math.max(maxV, quad.v[i]);
      }
    }

    final int width = maxU - minU + 1;
    final int height = maxV - minV + 1;
    return new Rock(buildObj(name, objTable, quads, minU, minV, width, height), buildTexture(name, quads.getFirst(), minU, minV, width, height));
  }

  private static Quad readQuad(final byte[] data) {
    final int[] vertices = new int[4];
    final int[] u = new int[4];
    final int[] v = new int[4];
    final Vector3f[] colours = new Vector3f[4];

    for(int i = 0; i < 4; i++) {
      u[i] = IoHelper.readUByte(data, i * 4);
      v[i] = IoHelper.readUByte(data, i * 4 + 1);
      // 0xff is 200% for textured primitives
      colours[i] = new Vector3f(IoHelper.readUByte(data, 16 + i * 4), IoHelper.readUByte(data, 17 + i * 4), IoHelper.readUByte(data, 18 + i * 4)).div(255.0f / 2.0f);
      vertices[i] = IoHelper.readUShort(data, 32 + i * 2);
    }

    return new Quad(vertices, u, v, colours, IoHelper.readUShort(data, 6), IoHelper.readUShort(data, 2));
  }

  private static Obj buildObj(final String name, final TmdObjTable1c objTable, final List<Quad> quads, final int minU, final int minV, final int width, final int height) {
    final Vector3f[] corners = objTable.vert_top_00;

    final Vector3f centre = new Vector3f();
    for(final Vector3f corner : corners) {
      centre.add(corner);
    }
    centre.div(corners.length);

    float radius = 0.0f;
    for(final Vector3f corner : corners) {
      radius += corner.distance(centre);
    }
    radius /= corners.length;

    // Sides that share a corner have slightly different colours there, which would show as a line along the edge
    final Vector3f[] cornerColours = new Vector3f[corners.length];
    final int[] cornerUses = new int[corners.length];
    for(final Quad quad : quads) {
      for(int i = 0; i < 4; i++) {
        final int corner = quad.vertices[i];
        if(cornerColours[corner] == null) {
          cornerColours[corner] = new Vector3f();
        }
        cornerColours[corner].add(quad.colours[i]);
        cornerUses[corner]++;
      }
    }
    for(int i = 0; i < corners.length; i++) {
      if(cornerUses[i] != 0) {
        cornerColours[i].div(cornerUses[i]);
      }
    }

    final int stride = GRID_SIZE + 1;
    final float[] vertices = new float[quads.size() * stride * stride * TmdObjLoader.VERTEX_SIZE];
    final int[] indices = new int[quads.size() * GRID_SIZE * GRID_SIZE * 12];
    int vertexOffset = 0;
    int indexOffset = 0;
    int firstVertex = 0;

    final Vector3f pos = new Vector3f();
    final Vector3f colour = new Vector3f();
    final Vector3f direction = new Vector3f();

    for(final Quad quad : quads) {
      for(int y = 0; y < stride; y++) {
        for(int x = 0; x < stride; x++) {
          // Quads are in triangle strip order
          final float fx = (float)x / GRID_SIZE;
          final float fy = (float)y / GRID_SIZE;
          final float[] weights = {(1.0f - fx) * (1.0f - fy), fx * (1.0f - fy), (1.0f - fx) * fy, fx * fy};

          pos.zero();
          colour.zero();
          float u = 0.0f;
          float v = 0.0f;
          for(int i = 0; i < 4; i++) {
            pos.add(corners[quad.vertices[i]].x * weights[i], corners[quad.vertices[i]].y * weights[i], corners[quad.vertices[i]].z * weights[i]);
            colour.add(cornerColours[quad.vertices[i]].x * weights[i], cornerColours[quad.vertices[i]].y * weights[i], cornerColours[quad.vertices[i]].z * weights[i]);
            u += quad.u[i] * weights[i];
            v += quad.v[i] * weights[i];
          }

          // Only depends on the position, so sides that share an edge stay connected
          pos.sub(centre);
          final float distance = pos.length();
          direction.set(pos).div(Math.max(distance, 0.001f));
          final float lumps = noise(direction.x * 1.7f, direction.y * 1.7f, direction.z * 1.7f) - 0.5f;
          final float bumps = noise(direction.x * 5.0f + 9.0f, direction.y * 5.0f, direction.z * 5.0f) - 0.5f;
          final float newDistance = Math.lerp(distance, radius, ROUNDNESS) * (1.0f + lumps * 0.35f + bumps * 0.14f);
          pos.set(direction).mul(newDistance).add(centre);

          // Dents are darker
          colour.mul(1.0f + bumps * 0.7f + lumps * 0.3f);

          vertices[vertexOffset++] = pos.x;
          vertices[vertexOffset++] = pos.y;
          vertices[vertexOffset++] = pos.z;
          vertices[vertexOffset++] = firstVertex + y * stride + x;
          vertexOffset += TmdObjLoader.NORM_SIZE;
          vertices[vertexOffset++] = (u - minU + 0.5f) / width;
          vertices[vertexOffset++] = (v - minV + 0.5f) / height;
          vertices[vertexOffset++] = Bpp.BITS_24.ordinal() << 7;
          vertices[vertexOffset++] = 0.0f;
          vertices[vertexOffset++] = colour.x;
          vertices[vertexOffset++] = colour.y;
          vertices[vertexOffset++] = colour.z;
          vertices[vertexOffset++] = 1.0f;
          vertices[vertexOffset++] = TmdObjLoader.TEXTURED_FLAG | TmdObjLoader.COLOURED_FLAG | TmdObjLoader.QUAD_FLAG;
        }
      }

      for(int y = 0; y < GRID_SIZE; y++) {
        for(int x = 0; x < GRID_SIZE; x++) {
          final int v0 = firstVertex + y * stride + x;
          final int v1 = v0 + 1;
          final int v2 = v0 + stride;
          final int v3 = v2 + 1;

          // Every other vertex is the adjacency, see TmdObjLoader
          final int[] cell = {v2, v3, v1, v3, v0, v3, v1, v0, v2, v0, v3, v0};
          System.arraycopy(cell, 0, indices, indexOffset, cell.length);
          indexOffset += cell.length;
        }
      }

      firstVertex += stride * stride;
    }

    return TmdObjLoader.fromVertices(name, vertices, indices);
  }

  private static Texture buildTexture(final String name, final Quad quad, final int minU, final int minV, final int width, final int height) {
    final int pageX = (quad.tpage & 0xf) * 64;
    final int pageY = (quad.tpage & 0x10) != 0 ? 256 : 0;
    final int clutX = (quad.clut & 0x3f) * 16;
    final int clutY = quad.clut >>> 6;

    final float[] texels = new float[width * height * 3];
    for(int y = 0; y < height; y++) {
      for(int x = 0; x < width; x++) {
        final int u = minU + x;
        final int index = GPU.getPixel15(pageX + (u >> 2), pageY + minV + y) >>> (u & 0x3) * 4 & 0xf;
        final int pixel = GPU.getPixel15(clutX + index, clutY);
        final int offset = (y * width + x) * 3;
        texels[offset] = (pixel & 0x1f) / 31.0f;
        texels[offset + 1] = (pixel >>> 5 & 0x1f) / 31.0f;
        texels[offset + 2] = (pixel >>> 10 & 0x1f) / 31.0f;
      }
    }

    final int newWidth = width * TEXTURE_SCALE;
    final int newHeight = height * TEXTURE_SCALE;
    final ByteBuffer buffer = MemoryUtil.memAlloc(newWidth * newHeight * 4);

    try {
      final float[] rgb = new float[3];
      for(int y = 0; y < newHeight; y++) {
        for(int x = 0; x < newWidth; x++) {
          sample(texels, width, height, (x + 0.5f) / TEXTURE_SCALE - 0.5f, (y + 0.5f) / TEXTURE_SCALE - 0.5f, rgb);

          // Adds back the fine grain that gets lost by enlarging the texture
          final float grain = 0.72f + 0.34f * noise(x / 9.0f, y / 9.0f, 0.0f) + 0.22f * noise(x / 3.5f, y / 3.5f, 5.0f);

          for(int i = 0; i < 3; i++) {
            buffer.put((byte)Math.round(Math.clamp(0.0f, 1.0f, rgb[i] * grain) * 255.0f));
          }
          buffer.put((byte)0xff);
        }
      }
      buffer.flip();

      return Texture.create(name, builder -> {
        builder.data(buffer, newWidth, newHeight);
        builder.internalFormat(TextureInternalFormat.RGBA_8);
        builder.dataFormat(TextureDataFormat.RGBA);
        builder.dataType(TextureDataType.UBYTE);
        builder.minFilter(true);
        builder.magFilter(true);
      });
    } finally {
      MemoryUtil.memFree(buffer);
    }
  }

  /** Smooth (cubic B-spline) sampling, clamped to the edges */
  private static void sample(final float[] texels, final int width, final int height, final float x, final float y, final float[] out) {
    final int x0 = (int)Math.floor(x);
    final int y0 = (int)Math.floor(y);

    out[0] = 0.0f;
    out[1] = 0.0f;
    out[2] = 0.0f;

    for(int offsetY = -1; offsetY <= 2; offsetY++) {
      final int row = Math.clamp(0, height - 1, y0 + offsetY);
      final float weightY = spline(y - y0 - offsetY);

      for(int offsetX = -1; offsetX <= 2; offsetX++) {
        final int column = Math.clamp(0, width - 1, x0 + offsetX);
        final float weight = weightY * spline(x - x0 - offsetX);
        final int offset = (row * width + column) * 3;
        out[0] += texels[offset] * weight;
        out[1] += texels[offset + 1] * weight;
        out[2] += texels[offset + 2] * weight;
      }
    }
  }

  private static float spline(final float value) {
    final float x = Math.abs(value);

    if(x < 1.0f) {
      return (4.0f - 6.0f * x * x + 3.0f * x * x * x) / 6.0f;
    }

    if(x < 2.0f) {
      return (2.0f - x) * (2.0f - x) * (2.0f - x) / 6.0f;
    }

    return 0.0f;
  }

  /** Value noise, 0..1 */
  private static float noise(final float x, final float y, final float z) {
    final int x0 = (int)Math.floor(x);
    final int y0 = (int)Math.floor(y);
    final int z0 = (int)Math.floor(z);
    final float fx = smooth(x - x0);
    final float fy = smooth(y - y0);
    final float fz = smooth(z - z0);

    return Math.lerp(
      Math.lerp(Math.lerp(hash(x0, y0, z0), hash(x0 + 1, y0, z0), fx), Math.lerp(hash(x0, y0 + 1, z0), hash(x0 + 1, y0 + 1, z0), fx), fy),
      Math.lerp(Math.lerp(hash(x0, y0, z0 + 1), hash(x0 + 1, y0, z0 + 1), fx), Math.lerp(hash(x0, y0 + 1, z0 + 1), hash(x0 + 1, y0 + 1, z0 + 1), fx), fy),
      fz
    );
  }

  private static float smooth(final float value) {
    return value * value * (3.0f - 2.0f * value);
  }

  private static float hash(final int x, final int y, final int z) {
    int hash = x * 0x1f123bb5 ^ y * 0x5f356495 ^ z * 0x2c1b3c6d;
    hash = (hash ^ hash >>> 15) * 0x2545f491;
    hash = (hash ^ hash >>> 13) * 0x4f6cdd1d;
    return (hash >>> 8 & 0xffff) / (float)0xffff;
  }
}
