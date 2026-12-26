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

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.List;

import static legend.core.GameEngine.RENDERER;
import static legend.core.MathHelper.colour15To24;
import static legend.game.Graphics.centreScreenX_1f8003dc;
import static legend.game.Graphics.centreScreenY_1f8003de;

public class Gpu implements AutoCloseable {
  private static final Logger LOGGER = LogManager.getFormatterLogger(Gpu.class);

  private static final int STANDARD_VRAM_WIDTH = 1024;
  private static final int STANDARD_VRAM_HEIGHT = 512;
  private static final int MAX_DIRTY_RECTS = 8;

  private final Object vramLock = new Object();
  private final int[] vram24 = new int[STANDARD_VRAM_WIDTH * STANDARD_VRAM_HEIGHT];
  private final short[] vram15 = new short[STANDARD_VRAM_WIDTH * STANDARD_VRAM_HEIGHT];

  public Texture vramTexture15;
  private Texture vramTexture24;
  private boolean vram15Dirty;
  private final Rect4i[] vram15DirtyRects = new Rect4i[MAX_DIRTY_RECTS];
  private int vram15DirtyCount;
  private boolean vram24Dirty;
  private boolean vram24OutOfSync;
  private final Rect4i vram24DirtyRect = new Rect4i();
  private boolean useR16ui;
  private ByteBuffer vram15UploadBuffer;
  private ShortBuffer vram15UploadShortBuffer;
  private ByteBuffer vram24UploadBuffer;
  private int[] vram15FallbackUpload;

  public Gpu() {
    for(int i = 0; i < MAX_DIRTY_RECTS; i++) {
      this.vram15DirtyRects[i] = new Rect4i();
    }
  }

  private Shader<SimpleShaderOptions> vramShader;
  private SimpleShaderOptions vramShaderOptions;
  private ShaderUniformBuffer transforms2Uniform;
  private final FloatBuffer transforms2Buffer = BufferUtils.createFloatBuffer(4 * 4 + 4);
  private final Matrix4f transforms = new Matrix4f();

  private Mesh displayMesh;

  private final List<GpuCommandCopyVramToVram> vramCopyQueue = new ArrayList<>();
  private final List<GpuCommand> legacyCommandQueue = new ArrayList<>();
  /** Legacy compatibility view for mods inspecting zQueues[1] (VRAM copy queue). */
  @SuppressWarnings("unused")
  private final List<?>[] zQueues = new List<?>[] { this.legacyCommandQueue, this.vramCopyQueue };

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

      this.useR16ui = RENDERER.api().supportsR16uiTexture();
      if(this.useR16ui) {
        this.vramTexture15 = RENDERER.api().makeR16uiTexture("VRAM 15", STANDARD_VRAM_WIDTH, STANDARD_VRAM_HEIGHT);
      } else {
        this.vramTexture15 = Texture.create("VRAM 15", builder -> {
          builder.size(STANDARD_VRAM_WIDTH, STANDARD_VRAM_HEIGHT);
          builder.internalFormat(TextureInternalFormat.R_32_UINT);
          builder.dataFormat(TextureDataFormat.RED_INT);
          builder.dataType(TextureDataType.UINT);
        });
      }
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
      this.legacyCommandQueue.clear();
      this.vram15Dirty = false;
      this.vram15DirtyCount = 0;
      this.vram24Dirty = false;
      this.vram24OutOfSync = false;
      this.vram15UploadBuffer = null;
      this.vram15UploadShortBuffer = null;
      this.vram24UploadBuffer = null;
      this.vram15FallbackUpload = null;
    }
  }

  @Override
  public void close() {
    this.dispose();
  }

  public void updateVramTexture() {
    synchronized(this.vramLock) {
      if(!this.vram15Dirty || this.vramTexture15 == null) {
        return;
      }

      for(int r = 0; r < this.vram15DirtyCount; r++) {
        final Rect4i dirtyRect = this.vram15DirtyRects[r];
        final int dx = dirtyRect.x;
        final int dy = dirtyRect.y;
        final int dw = dirtyRect.w;
        final int dh = dirtyRect.h;

        if(dw <= 0 || dh <= 0) {
          continue;
        }

        if(this.useR16ui) {
          final int requiredBytes = dw * dh * Short.BYTES;
          if(this.vram15UploadBuffer == null || this.vram15UploadBuffer.capacity() < requiredBytes) {
            final int allocBytes = Math.max(requiredBytes, Math.min(STANDARD_VRAM_WIDTH * STANDARD_VRAM_HEIGHT * Short.BYTES, Math.max(requiredBytes, 64 * 1024)));
            this.vram15UploadBuffer = ByteBuffer.allocateDirect(allocBytes).order(ByteOrder.nativeOrder());
            this.vram15UploadShortBuffer = this.vram15UploadBuffer.asShortBuffer();
          }

          final ShortBuffer out = this.vram15UploadShortBuffer;
          out.clear();
          for(int row = 0; row < dh; row++) {
            final int srcOffset = (dy + row) * STANDARD_VRAM_WIDTH + dx;
            out.put(this.vram15, srcOffset, dw);
          }
          this.vram15UploadBuffer.position(0).limit(requiredBytes);
          try {
            this.vramTexture15.data(dx, dy, dw, dh, TextureDataType.UINT, this.vram15UploadBuffer);
          } finally {
            this.vram15UploadBuffer.clear();
          }
        } else {
          final int pixelCount = dw * dh;
          if(this.vram15FallbackUpload == null || this.vram15FallbackUpload.length < pixelCount) {
            this.vram15FallbackUpload = new int[pixelCount];
          }
          int outIdx = 0;
          for(int row = 0; row < dh; row++) {
            final int srcOffset = (dy + row) * STANDARD_VRAM_WIDTH + dx;
            for(int col = 0; col < dw; col++) {
              this.vram15FallbackUpload[outIdx++] = this.vram15[srcOffset + col] & 0xFFFF;
            }
          }
          this.vramTexture15.data(dx, dy, dw, dh, TextureDataType.UINT, this.vram15FallbackUpload);
        }
      }

      this.vram15DirtyCount = 0;
      this.vram15Dirty = false;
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

    final List<GpuCommand> commandsToRun;
    synchronized(this.vramLock) {
      if(this.legacyCommandQueue.isEmpty()) {
        commandsToRun = List.of();
      } else {
        commandsToRun = new ArrayList<>(this.legacyCommandQueue);
        this.legacyCommandQueue.clear();
      }

      // Copies are queued in PS1 ordering table order, so the last one queued has to run first. Scrolling textures rely on
      // this: they queue the copy back from the scratch area at (960, 256) before the copies that fill it.
      for(int i = this.vramCopyQueue.size() - 1; i >= 0; i--) {
        final GpuCommandCopyVramToVram copy = this.vramCopyQueue.get(i);
        this.copyVramToVram(copy.sourceX, copy.sourceY, copy.destX, copy.destY, copy.width, copy.height);
      }

      this.vramCopyQueue.clear();
    }

    for(int i = 0; i < commandsToRun.size(); i++) {
      commandsToRun.get(i).render(this);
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
      final boolean updateVram24 = RenderEngine.vramViewer;
      int minX = STANDARD_VRAM_WIDTH;
      int minY = STANDARD_VRAM_HEIGHT;
      int maxX = -1;
      int maxY = -1;

      int i = 0;
      for(int y = rectY; y < rectY + rectH; y++) {
        for(int x = rectX; x < rectX + rectW; x++) {
          // Sometimes the rect is larger than the data (see: the DEFF stuff where animations are loaded into VRAM for some reason)
          if(i + 1 >= data.size()) {
            break;
          }

          if(x >= 0 && x < STANDARD_VRAM_WIDTH && y >= 0 && y < STANDARD_VRAM_HEIGHT) {
            final int packed = data.readUShort(i);
            final int index = y * STANDARD_VRAM_WIDTH + x;
            this.vram15[index] = (short)packed;
            if(updateVram24) {
              this.vram24[index] = MathHelper.colour15To24(packed);
            }
            if(x < minX) minX = x;
            if(x > maxX) maxX = x;
            if(y < minY) minY = y;
            if(y > maxY) maxY = y;
          }

          i += 2;
        }
      }

      if(maxX >= minX && maxY >= minY) {
        if(!updateVram24) {
          this.vram24OutOfSync = true;
        }
        this.markDirty(minX, minY, maxX - minX + 1, maxY - minY + 1);
      }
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
      final boolean updateVram24 = RenderEngine.vramViewer;
      int minX = STANDARD_VRAM_WIDTH;
      int minY = STANDARD_VRAM_HEIGHT;
      int maxX = -1;
      int maxY = -1;

      int i = 0;
      for(int y = rectY; y < rectY + rectH; y++) {
        for(int x = rectX; x < rectX + rectW; x++) {
          if(i >= data.length) {
            break;
          }
          if(x >= 0 && x < STANDARD_VRAM_WIDTH && y >= 0 && y < STANDARD_VRAM_HEIGHT) {
            final int packed = data[i];
            final int index = y * STANDARD_VRAM_WIDTH + x;
            this.vram15[index] = (short)packed;
            if(updateVram24) {
              this.vram24[index] = colour15To24(packed);
            }
            if(x < minX) minX = x;
            if(x > maxX) maxX = x;
            if(y < minY) minY = y;
            if(y > maxY) maxY = y;
          }
          i++;
        }
      }

      if(maxX >= minX && maxY >= minY) {
        if(!updateVram24) {
          this.vram24OutOfSync = true;
        }
        this.markDirty(minX, minY, maxX - minX + 1, maxY - minY + 1);
      }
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
          if(i + 1 >= out.size()) {
            break;
          }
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
          if(i >= out.length) {
            break;
          }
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

    final long clipLeft = Math.max(0L, -(long)Math.min(sourceX, destX));
    final long clipTop = Math.max(0L, -(long)Math.min(sourceY, destY));
    final long clipRight = Math.min(width, (long)STANDARD_VRAM_WIDTH - Math.max(sourceX, destX));
    final long clipBottom = Math.min(height, (long)STANDARD_VRAM_HEIGHT - Math.max(sourceY, destY));
    if(clipRight <= clipLeft || clipBottom <= clipTop) {
      return;
    }

    final int copyW = (int)(clipRight - clipLeft);
    final int copyH = (int)(clipBottom - clipTop);
    final int sx0 = (int)(sourceX + clipLeft);
    final int sy0 = (int)(sourceY + clipTop);
    final int dx0 = (int)(destX + clipLeft);
    final int dy0 = (int)(destY + clipTop);

    final int startY = dy0 > sy0 ? copyH - 1 : 0;
    final int endY = dy0 > sy0 ? -1 : copyH;
    final int stepY = dy0 > sy0 ? -1 : 1;

    synchronized(this.vramLock) {
      final boolean updateVram24 = RenderEngine.vramViewer;
      for(int y = startY; y != endY; y += stepY) {
        final int srcOffset = (sy0 + y) * STANDARD_VRAM_WIDTH + sx0;
        final int dstOffset = (dy0 + y) * STANDARD_VRAM_WIDTH + dx0;
        System.arraycopy(this.vram15, srcOffset, this.vram15, dstOffset, copyW);
        if(updateVram24) {
          System.arraycopy(this.vram24, srcOffset, this.vram24, dstOffset, copyW);
        }
      }

      if(!updateVram24) {
        this.vram24OutOfSync = true;
      }
      this.markDirty(dx0, dy0, copyW, copyH);
    }
  }

  public void queueCommand(final int z, final GpuCommand command) {
    if(command == null) {
      return;
    }

    synchronized(this.vramLock) {
      this.legacyCommandQueue.add(command);
    }
  }

  public int getOffsetX() {
    return centreScreenX_1f8003dc;
  }

  public int getOffsetY() {
    return centreScreenY_1f8003de;
  }

  public void queueVramCopy(final GpuCommandCopyVramToVram command) {
    if(command == null) {
      return;
    }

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
      this.legacyCommandQueue.clear();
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
    synchronized(this.vramLock) {
      if(this.vram24OutOfSync) {
        for(int i = 0; i < this.vram15.length; i++) {
          this.vram24[i] = colour15To24(this.vram15[i] & 0xFFFF);
        }
        this.vram24OutOfSync = false;
        this.vram24DirtyRect.set(0, 0, STANDARD_VRAM_WIDTH, STANDARD_VRAM_HEIGHT);
        this.vram24Dirty = true;
      }

      if(this.vram24Dirty) {
        final int dx = this.vram24DirtyRect.x;
        final int dy = this.vram24DirtyRect.y;
        final int dw = this.vram24DirtyRect.w;
        final int dh = this.vram24DirtyRect.h;

        if(dw > 0 && dh > 0) {
          final int requiredBytes = dw * dh * Integer.BYTES;
          if(this.vram24UploadBuffer == null || this.vram24UploadBuffer.capacity() < requiredBytes) {
            this.vram24UploadBuffer = ByteBuffer.allocateDirect(requiredBytes).order(ByteOrder.nativeOrder());
          }
          final IntBuffer out = this.vram24UploadBuffer.asIntBuffer();
          out.clear();
          for(int row = 0; row < dh; row++) {
            final int srcOffset = (dy + row) * STANDARD_VRAM_WIDTH + dx;
            out.put(this.vram24, srcOffset, dw);
          }
          this.vram24UploadBuffer.position(0).limit(requiredBytes);
          try {
            this.vramTexture24.data(dx, dy, dw, dh, TextureDataType.UBYTE, this.vram24UploadBuffer);
          } finally {
            this.vram24UploadBuffer.clear();
          }
        }
        this.vram24Dirty = false;
      }
    }
    this.displayMesh.draw();
  }

  public int getPixel(final int x, final int y) {
    if(x < 0 || x >= STANDARD_VRAM_WIDTH || y < 0 || y >= STANDARD_VRAM_HEIGHT) {
      return 0;
    }
    final int index = y * STANDARD_VRAM_WIDTH + x;
    if(this.vram24OutOfSync) {
      return colour15To24(this.vram15[index] & 0xFFFF);
    }
    return this.vram24[index];
  }

  public int getPixel15(final int x, final int y) {
    if(x < 0 || x >= STANDARD_VRAM_WIDTH || y < 0 || y >= STANDARD_VRAM_HEIGHT) {
      return 0;
    }
    return this.vram15[y * STANDARD_VRAM_WIDTH + x] & 0xFFFF;
  }

  private void markDirty(final int x, final int y, final int w, final int h) {
    final int x0 = Math.max(0, x);
    final int y0 = Math.max(0, y);
    final int x1 = Math.min(STANDARD_VRAM_WIDTH, x + w);
    final int y1 = Math.min(STANDARD_VRAM_HEIGHT, y + h);
    if(x1 <= x0 || y1 <= y0) {
      return;
    }

    // Merge into overlapping/adjacent dirty rect if any, cascading merges
    int mergedIdx = -1;
    for(int i = 0; i < this.vram15DirtyCount; i++) {
      final Rect4i r = this.vram15DirtyRects[i];
      if(x0 <= r.x + r.w && x1 >= r.x && y0 <= r.y + r.h && y1 >= r.y) {
        if(mergedIdx < 0) {
          expandRect(r, x0, y0, x1, y1);
          mergedIdx = i;
        } else {
          final Rect4i target = this.vram15DirtyRects[mergedIdx];
          expandRect(target, r.x, r.y, r.x + r.w, r.y + r.h);
          this.vram15DirtyCount--;
          if(i < this.vram15DirtyCount) {
            this.vram15DirtyRects[i].set(this.vram15DirtyRects[this.vram15DirtyCount]);
            i--;
          }
        }
      }
    }

    if(mergedIdx < 0) {
      if(this.vram15DirtyCount < MAX_DIRTY_RECTS) {
        this.vram15DirtyRects[this.vram15DirtyCount++].set(x0, y0, x1 - x0, y1 - y0);
      } else {
        // Merge into the existing rect that adds the least bounding-box area
        int bestIdx = 0;
        int bestDelta = Integer.MAX_VALUE;
        for(int i = 0; i < this.vram15DirtyCount; i++) {
          final Rect4i r = this.vram15DirtyRects[i];
          final int minX = Math.min(r.x, x0);
          final int minY = Math.min(r.y, y0);
          final int maxX = Math.max(r.x + r.w, x1);
          final int maxY = Math.max(r.y + r.h, y1);
          final int delta = (maxX - minX) * (maxY - minY) - r.w * r.h;
          if(delta < bestDelta) {
            bestDelta = delta;
            bestIdx = i;
          }
        }
        expandRect(this.vram15DirtyRects[bestIdx], x0, y0, x1, y1);
      }
    }
    this.vram15Dirty = true;

    if(RenderEngine.vramViewer) {
      if(!this.vram24Dirty) {
        this.vram24DirtyRect.set(x0, y0, x1 - x0, y1 - y0);
        this.vram24Dirty = true;
      } else {
        expandRect(this.vram24DirtyRect, x0, y0, x1, y1);
      }
    }
  }

  private static void expandRect(final Rect4i rect, final int x0, final int y0, final int x1, final int y1) {
    final int minX = Math.min(rect.x, x0);
    final int minY = Math.min(rect.y, y0);
    final int maxX = Math.max(rect.x + rect.w, x1);
    final int maxY = Math.max(rect.y + rect.h, y1);
    rect.set(minX, minY, maxX - minX, maxY - minY);
  }
}
