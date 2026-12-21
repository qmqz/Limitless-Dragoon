package legend.core.gpu;

import legend.core.MathHelper;
import legend.core.renderer.Mesh;
import legend.core.renderer.ProjectionMode;
import legend.core.renderer.RenderEngine;
import legend.core.renderer.Shader;
import legend.core.renderer.ShaderManager;
import legend.core.renderer.ShaderUniformBuffer;
import legend.core.renderer.SimpleShaderOptions;
import legend.core.renderer.Texture;
import legend.core.renderer.TextureDataFormat;
import legend.core.renderer.TextureDataType;
import legend.core.renderer.TextureInternalFormat;
import legend.core.renderer.VertexOrder;
import legend.game.unpacker.FileData;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

import static legend.core.GameEngine.RENDERER;
import static legend.core.MathHelper.colour15To24;

public class Gpu implements AutoCloseable {
  private static final Logger LOGGER = LogManager.getFormatterLogger(Gpu.class);

  private static final int STANDARD_VRAM_WIDTH = 1024;
  private static final int STANDARD_VRAM_HEIGHT = 512;

  private final Object vramLock = new Object();
  private final int[] vram24 = new int[STANDARD_VRAM_WIDTH * STANDARD_VRAM_HEIGHT];
  private final int[] vram15 = new int[STANDARD_VRAM_WIDTH * STANDARD_VRAM_HEIGHT];

  public Texture vramTexture15;
  private Texture vramTexture24;
  private boolean vramDirty;

  private Shader<SimpleShaderOptions> vramShader;
  private SimpleShaderOptions vramShaderOptions;
  private ShaderUniformBuffer transforms2Uniform;
  private final FloatBuffer transforms2Buffer = BufferUtils.createFloatBuffer(4 * 4 + 4);
  private final Matrix4f transforms = new Matrix4f();

  private Mesh displayMesh;

  private final List<GpuCommandCopyVramToVram> vramCopyQueue = new ArrayList<>();

  public void init() {
    this.vramShader = ShaderManager.getShader(RenderEngine.SIMPLE_SHADER);
    this.vramShaderOptions = this.vramShader.makeOptions();

    this.transforms2Uniform = ShaderManager.getUniformBuffer("transforms2");

    this.initVram();

    this.vramTexture24 = Texture.create("VRAM 24", builder -> {
      builder.size(STANDARD_VRAM_WIDTH, STANDARD_VRAM_HEIGHT);
      builder.internalFormat(TextureInternalFormat.RGBA_8);
      builder.dataFormat(TextureDataFormat.RGBA);
      builder.dataType(TextureDataType.UBYTE);
    });
    this.vramTexture24.persistent = true;

    this.displayMesh = RENDERER.api().makeMesh("GPU display mesh", VertexOrder.TRIANGLE_STRIP, new float[] {
      0.0f, 0.0f, 1.0f, 0, 0,
      0.0f, 1.0f, 1.0f, 0, 1,
      1.0f, 0.0f, 1.0f, 1, 0,
      1.0f, 1.0f, 1.0f, 1, 1,
    }, 4);
    this.displayMesh.attribute(0, 0L, 3, 5);
    this.displayMesh.attribute(1, 3L, 2, 5);
  }

  public void initVram() {
    synchronized(this.vramLock) {
      if(this.vramTexture15 != null) {
        this.vramTexture15.delete();
      }

      this.vramTexture15 = Texture.create("VRAM 15", builder -> {
        builder.size(STANDARD_VRAM_WIDTH, STANDARD_VRAM_HEIGHT);
        builder.internalFormat(TextureInternalFormat.R_32_UINT);
        builder.dataFormat(TextureDataFormat.RED_INT);
        builder.dataType(TextureDataType.UINT);
      });
      this.vramTexture15.persistent = true;
    }
  }

  public void dispose() {
    synchronized(this.vramLock) {
      if(this.vramTexture15 != null) {
        this.vramTexture15.delete();
        this.vramTexture15 = null;
      }

      if(this.vramTexture24 != null) {
        this.vramTexture24.delete();
        this.vramTexture24 = null;
      }

      if(this.displayMesh != null) {
        this.displayMesh.delete();
        this.displayMesh = null;
      }

      this.vramCopyQueue.clear();
      this.vramDirty = false;
    }
  }

  @Override
  public void close() {
    this.dispose();
  }

  public void updateVramTexture() {
    synchronized(this.vramLock) {
      if(this.vramDirty) {
        this.vramTexture15.data(0, 0, STANDARD_VRAM_WIDTH, STANDARD_VRAM_HEIGHT, TextureDataType.UINT, this.vram15);
        this.vramDirty = false;
      }
    }
  }

  public void startFrame() {
    this.updateVramTexture();
  }

  public void endFrame() {
    this.tick();
  }

  public void useVramTexture() {
    this.vramTexture15.use(1);
  }

  private void tick() {
    if(RenderEngine.vramViewer) {
      this.drawVram();
    }

    synchronized(this.vramLock) {
      for(int i = 0; i < this.vramCopyQueue.size(); i++) {
        final GpuCommandCopyVramToVram copy = this.vramCopyQueue.get(i);
        this.copyVramToVram(copy.sourceX, copy.sourceY, copy.destX, copy.destY, copy.width, copy.height);
      }

      this.vramCopyQueue.clear();
    }
  }

  public void uploadData15(final Rect4i rect, final FileData data) {
    final int rectX = rect.x;
    final int rectY = rect.y;
    final int rectW = rect.w;
    final int rectH = rect.h;

    if(LOGGER.isDebugEnabled()) {
      LOGGER.debug("Copying (%d, %d, %d, %d) from CPU to VRAM", rectX, rectY, rectW, rectH);
    }

    synchronized(this.vramLock) {
      int i = 0;
      for(int y = rectY; y < rectY + rectH; y++) {
        for(int x = rectX; x < rectX + rectW; x++) {
          // Sometimes the rect is larger than the data (see: the DEFF stuff where animations are loaded into VRAM for some reason)
          if(i + 1 >= data.size()) {
            break;
          }

          final int packed = data.readUShort(i);
          final int unpacked = MathHelper.colour15To24(packed);

          this.setVramPixel(x, y, unpacked, packed);

          i += 2;
        }
      }

      this.vramDirty = true;
    }
  }

  public void uploadData15(final Rect4i rect, final int[] data) {
    final int rectX = rect.x;
    final int rectY = rect.y;
    final int rectW = rect.w;
    final int rectH = rect.h;

    if(LOGGER.isDebugEnabled()) {
      LOGGER.debug("Copying (%d, %d, %d, %d) from CPU to VRAM", rectX, rectY, rectW, rectH);
    }

    synchronized(this.vramLock) {
      int i = 0;
      for(int y = rectY; y < rectY + rectH; y++) {
        for(int x = rectX; x < rectX + rectW; x++) {
          this.setVramPixel(x, y, colour15To24(data[i]), data[i]);
          i++;
        }
      }

      this.vramDirty = true;
    }
  }

  public void downloadData15(final Rect4i rect, final FileData out) {
    final int rectX = rect.x;
    final int rectY = rect.y;
    final int rectW = rect.w;
    final int rectH = rect.h;

    if(LOGGER.isDebugEnabled()) {
      LOGGER.debug("Copying (%d, %d, %d, %d) from VRAM to byte array", rectX, rectY, rectW, rectH);
    }

    synchronized(this.vramLock) {
      int i = 0;
      for(int y = rectY; y < rectY + rectH; y++) {
        for(int x = rectX; x < rectX + rectW; x++) {
          final int pixel = this.getPixel15(x, y);
          out.writeByte(i, (byte)(pixel & 0xff));
          out.writeByte(i + 1, (byte)(pixel >>> 8));
          i += 2;
        }
      }
    }
  }

  public void downloadData15(final Rect4i rect, final int[] out) {
    final int rectX = rect.x;
    final int rectY = rect.y;
    final int rectW = rect.w;
    final int rectH = rect.h;

    if(LOGGER.isDebugEnabled()) {
      LOGGER.debug("Copying (%d, %d, %d, %d) from VRAM to byte array", rectX, rectY, rectW, rectH);
    }

    synchronized(this.vramLock) {
      int i = 0;
      for(int y = rectY; y < rectY + rectH; y++) {
        for(int x = rectX; x < rectX + rectW; x++) {
          out[i++] = this.getPixel15(x, y);
        }
      }
    }
  }

  public void copyVramToVram(final int sourceX, final int sourceY, final int destX, final int destY, final int width, final int height) {
    if(LOGGER.isDebugEnabled()) {
      LOGGER.debug("COPY VRAM VRAM from %d %d to %d %d size %d %d", sourceX, sourceY, destX, destY, width, height);
    }

    if(width <= 0 || height <= 0 || (sourceX == destX && sourceY == destY)) {
      return;
    }

    if(sourceX < 0 || sourceY < 0 || destX < 0 || destY < 0
      || sourceX + (long)width > STANDARD_VRAM_WIDTH || sourceY + (long)height > STANDARD_VRAM_HEIGHT
      || destX + (long)width > STANDARD_VRAM_WIDTH || destY + (long)height > STANDARD_VRAM_HEIGHT) {
      LOGGER.warn("Clipping out-of-bounds VRAM copy (%d, %d) -> (%d, %d) size %dx%d to %dx%d",
        sourceX, sourceY, destX, destY, width, height, STANDARD_VRAM_WIDTH, STANDARD_VRAM_HEIGHT);
    }

    final int startY = destY > sourceY ? height - 1 : 0;
    final int endY = destY > sourceY ? -1 : height;
    final int stepY = destY > sourceY ? -1 : 1;

    final int startX = destX > sourceX ? width - 1 : 0;
    final int endX = destX > sourceX ? -1 : width;
    final int stepX = destX > sourceX ? -1 : 1;

    synchronized(this.vramLock) {
      boolean copied = false;
      for(int y = startY; y != endY; y += stepY) {
        final int sy = sourceY + y;
        final int dy = destY + y;
        if(sy < 0 || sy >= STANDARD_VRAM_HEIGHT || dy < 0 || dy >= STANDARD_VRAM_HEIGHT) {
          continue;
        }

        for(int x = startX; x != endX; x += stepX) {
          final int sx = sourceX + x;
          final int dx = destX + x;
          if(sx < 0 || sx >= STANDARD_VRAM_WIDTH || dx < 0 || dx >= STANDARD_VRAM_WIDTH) {
            continue;
          }

          final int colour15 = this.getPixel15(sx, sy);
          final int colour24 = this.getPixel(sx, sy);
          this.setVramPixel(dx, dy, colour24, colour15);
          copied = true;
        }
      }

      if(copied) {
        this.vramDirty = true;
      }
    }
  }

  public void queueVramCopy(final GpuCommandCopyVramToVram command) {
    synchronized(this.vramLock) {
      this.vramCopyQueue.add(command);
    }
  }

  /**
   * GP1(01h) - Reset Command Buffer
   */
  public void resetCommandBuffer() {
    synchronized(this.vramLock) {
      this.vramCopyQueue.clear();
    }
  }

  public void drawVram() {
    RENDERER.setProjectionMode(ProjectionMode._2D);
    RENDERER.api().translucency(null);

    this.transforms.scaling(STANDARD_VRAM_WIDTH, STANDARD_VRAM_HEIGHT, 1.0f);
    this.transforms.get(this.transforms2Buffer);
    this.transforms2Uniform.set(this.transforms2Buffer);

    this.vramShader.use();
    this.vramShaderOptions.recolour(1.0f, 1.0f, 1.0f, 1.0f);
    this.vramShaderOptions.apply();
    this.vramTexture24.use();
    this.vramTexture24.data(0, 0, STANDARD_VRAM_WIDTH, STANDARD_VRAM_HEIGHT, TextureDataType.UBYTE, this.vram24);
    this.displayMesh.draw();
  }

  public int getPixel(final int x, final int y) {
    return this.vram24[y * STANDARD_VRAM_WIDTH + x];
  }

  public int getPixel15(final int x, final int y) {
    return this.vram15[y * STANDARD_VRAM_WIDTH + x];
  }

  private void setVramPixel(final int x, final int y, final int pixel24, final int pixel15) {
    final int index = y * STANDARD_VRAM_WIDTH + x;
    this.vram24[index] = pixel24;
    this.vram15[index] = pixel15;
  }
}
