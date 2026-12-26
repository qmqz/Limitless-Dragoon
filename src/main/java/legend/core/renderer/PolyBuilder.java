package legend.core.renderer;

import legend.core.gpu.Bpp;
import legend.game.tmd.TmdObjLoader;
import org.joml.Vector2f;
import org.joml.Vector2i;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.Arrays;

import static legend.core.GameEngine.RENDERER;
import static legend.core.MathHelper.makeClut;
import static legend.core.MathHelper.makeTpage;
import static legend.game.tmd.TmdObjLoader.CLUT_SIZE;
import static legend.game.tmd.TmdObjLoader.COLOUR_SIZE;
import static legend.game.tmd.TmdObjLoader.FLAGS_SIZE;
import static legend.game.tmd.TmdObjLoader.NORM_SIZE;
import static legend.game.tmd.TmdObjLoader.POS_SIZE;
import static legend.game.tmd.TmdObjLoader.TEXTURED_FLAG;
import static legend.game.tmd.TmdObjLoader.TPAGE_SIZE;
import static legend.game.tmd.TmdObjLoader.TRANSLUCENT_FLAG;
import static legend.game.tmd.TmdObjLoader.UV_SIZE;

public class PolyBuilder {
  private static final int VERTEX_SIZE = POS_SIZE + NORM_SIZE + UV_SIZE + TPAGE_SIZE + CLUT_SIZE + COLOUR_SIZE + FLAGS_SIZE;

  private final String name;
  private final VertexOrder vertexOrder;
  // Store dynamic trails, waves and particles in mesh layout instead of allocating
  // a Vertex and six vectors per point. The mesh owns a separate copy at build time.
  private float[] vertices = new float[4 * VERTEX_SIZE];
  private int[] pages;
  private int count;
  private int current = -VERTEX_SIZE;
  private BufferUsage bufferUsage = BufferUsage.STATIC;
  private Bpp bpp = Bpp.BITS_4;
  private Translucency translucency;
  private boolean disableBackfaceCulling;

  private int flags;

  public PolyBuilder(final String name) {
    this(name, VertexOrder.TRIANGLES);
  }

  public PolyBuilder(final String name, final VertexOrder vertexOrder) {
    this.name = name;
    this.vertexOrder = vertexOrder;
  }

  public PolyBuilder bufferUsage(final BufferUsage bufferUsage) {
    this.bufferUsage = bufferUsage;
    return this;
  }

  /** Reserve known-size effects up front to avoid growing and copying large vertex arrays. */
  public PolyBuilder reserve(final int vertices) {
    final int size = Math.multiplyExact(vertices, VERTEX_SIZE);
    if(size > this.vertices.length) {
      this.vertices = Arrays.copyOf(this.vertices, size);
      if(this.pages != null) {
        this.pages = Arrays.copyOf(this.pages, vertices);
      }
    }
    return this;
  }

  public int count() {
    return this.count;
  }

  public PolyBuilder addVertex(final Vector3f pos) {
    return this.addVertex(pos.x, pos.y, pos.z);
  }

  public PolyBuilder addVertex(final float x, final float y, final float z) {
    final int i = this.count * VERTEX_SIZE;
    if(i == this.vertices.length) {
      this.vertices = Arrays.copyOf(this.vertices, i * 2);
      if(this.pages != null) {
        this.pages = Arrays.copyOf(this.pages, this.count * 2);
      }
    }
    final float[] v = this.vertices;
    v[i] = x;
    v[i + 1] = y;
    v[i + 2] = z;
    if(this.count != 0) {
      // CLUT and RGB carry over. Position, normal and UV do not.
      System.arraycopy(v, this.current + 10, v, i + 10, 4);
      if(this.pages != null) {
        this.pages[this.count] = this.pages[this.count - 1];
      }
    }
    this.current = i;
    this.count++;
    return this;
  }

  public PolyBuilder normal(final float x, final float y, final float z) {
    this.vertices[this.current + 4] = x;
    this.vertices[this.current + 5] = y;
    this.vertices[this.current + 6] = z;
    this.flags |= TmdObjLoader.LIT_FLAG;
    return this;
  }

  public PolyBuilder uv(final Vector2f uv) {
    return this.uv(uv.x, uv.y);
  }

  public PolyBuilder uv(final float u, final float v) {
    this.vertices[this.current + 7] = u;
    this.vertices[this.current + 8] = v;
    this.flags |= TEXTURED_FLAG;
    return this;
  }

  public PolyBuilder vramPos(final Vector2i vramPos) {
    return this.vramPos(vramPos.x, vramPos.y);
  }

  public PolyBuilder vramPos(final int x, final int y) {
    if(this.pages == null) {
      this.pages = new int[this.vertices.length / VERTEX_SIZE];
    }
    // Bpp and blend mode can be set after vertices have been added.
    this.pages[this.count - 1] = makeTpage(x, y, Bpp.BITS_4, null);
    this.flags |= TEXTURED_FLAG;
    return this;
  }

  public PolyBuilder clut(final Vector2i clut) {
    return this.clut(clut.x, clut.y);
  }

  public PolyBuilder clut(final int x, final int y) {
    this.vertices[this.current + 10] = makeClut(x, y);
    this.flags |= TEXTURED_FLAG;
    return this;
  }

  public PolyBuilder rgb(final Vector3f colour) {
    return this.rgb(colour.x, colour.y, colour.z);
  }

  public PolyBuilder rgb(final float r, final float g, final float b) {
    this.vertices[this.current + 11] = r;
    this.vertices[this.current + 12] = g;
    this.vertices[this.current + 13] = b;
    this.flags |= TmdObjLoader.COLOURED_FLAG;
    return this;
  }

  public PolyBuilder monochrome(final float shade) {
    return this.rgb(shade, shade, shade);
  }

  public PolyBuilder bpp(final Bpp bpp) {
    this.bpp = bpp;
    this.flags |= TmdObjLoader.TEXTURED_FLAG;
    return this;
  }

  public PolyBuilder translucency(final Translucency translucency) {
    this.translucency = translucency;
    this.flags |= TRANSLUCENT_FLAG;
    return this;
  }

  public PolyBuilder disableBackfaceCulling() {
    this.disableBackfaceCulling = true;
    return this;
  }

  private void writeVertices(final float[] out) {
    System.arraycopy(this.vertices, 0, out, 0, this.count * VERTEX_SIZE);
    final int format = makeTpage(0, 0, this.bpp, this.translucency);
    for(int i = 0, offset = 0; i < this.count; i++, offset += VERTEX_SIZE) {
      out[offset + 9] = format | (this.pages == null ? 0 : this.pages[i]);
      out[offset + 15] = this.flags;
    }
  }

  public MeshObj build() {
    final float[] vertices = new float[this.count * VERTEX_SIZE];
    this.writeVertices(vertices);

    final Mesh mesh = RENDERER.api().makeMesh(this.name, this.vertexOrder, vertices, this.count, (this.flags & TEXTURED_FLAG) != 0, this.translucency != null, this.translucency, this.bufferUsage);

    mesh.attribute(0, 0L, POS_SIZE, VERTEX_SIZE);

    int meshIndex = 1;
    int meshOffset = POS_SIZE;

    mesh.attribute(meshIndex, meshOffset, NORM_SIZE, VERTEX_SIZE);
    meshIndex++;
    meshOffset += NORM_SIZE;

    mesh.attribute(meshIndex, meshOffset, UV_SIZE, VERTEX_SIZE);
    meshIndex++;
    meshOffset += UV_SIZE;

    mesh.attribute(meshIndex, meshOffset, TPAGE_SIZE, VERTEX_SIZE);
    meshIndex++;
    meshOffset += TPAGE_SIZE;

    mesh.attribute(meshIndex, meshOffset, CLUT_SIZE, VERTEX_SIZE);
    meshIndex++;
    meshOffset += CLUT_SIZE;

    mesh.attribute(meshIndex, meshOffset, COLOUR_SIZE, VERTEX_SIZE);
    meshIndex++;
    meshOffset += COLOUR_SIZE;

    mesh.attribute(meshIndex, meshOffset, FLAGS_SIZE, VERTEX_SIZE);

    return new MeshObj(this.name, new Mesh[] { mesh }, (this.flags & TEXTURED_FLAG) != 0 && !this.disableBackfaceCulling);
  }

  /**
   * Reuses {@code existing} in place via {@link Mesh#update()} when its backing buffer and
   * render state are compatible, avoiding per-frame VAO/VBO allocation and deletion.
   * Callers should pass {@code .vertices(0, builder.count())} when queueing the returned object.
   */
  public MeshObj buildOrUpdate(@Nullable final MeshObj existing) {
    final int neededFloats = this.count * VERTEX_SIZE;
    final boolean textured = (this.flags & TEXTURED_FLAG) != 0;
    if(existing != null
      && !existing.deleted
      && existing.meshes.length == 1
      && existing.meshes[0].textured() == textured
      && existing.meshes[0].translucencyMode() == this.translucency
      && existing.meshes[0].vertices().length >= neededFloats) {
      this.writeVertices(existing.meshes[0].vertices());
      existing.meshes[0].update();
      return existing;
    }

    if(existing != null) {
      existing.delete();
    }

    return this.build();
  }
}
