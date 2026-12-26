package legend.core.renderer;

import legend.core.gpu.Rect4i;
import legend.core.lang.RawText;
import legend.game.ui.GameOverlay;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.Logger;

import javax.annotation.Nullable;
import java.nio.FloatBuffer;

import static legend.core.GameEngine.CONFIG;
import static legend.game.modding.coremod.CoreMod.WIDESCREEN_MODE_CONFIG;

/**
 * Shared state-tracking and utility base class for the OpenGL 3.3 and OpenGL ES 3.2 backends.
 *
 * <p>Deliberately avoids importing {@code org.lwjgl.opengl.*} or {@code org.lwjgl.opengles.*}
 * so both desktop and mobile/handheld backends share identical logic without cross-API leakage.
 */
public abstract class GlCommonBase implements RenderApi {
  protected static final int MAX_TEXTURE_UNITS = 32;

  protected boolean backfaceCulling;

  @Nullable
  protected RenderBatch batch;
  protected boolean widescreen;
  protected float widthMultiplier;
  protected float heightMultiplier;
  protected int renderWidth;
  protected int renderHeight;

  protected final Rect4i tempScissorRect = new Rect4i();
  protected final Rect4i activeScissorRect = new Rect4i();

  protected boolean depthTest;
  @Nullable
  protected DepthComparator activeDepthComparator;

  @Nullable
  protected Translucency translucency;

  protected boolean debugEnabled;

  // Cached GL bindings to eliminate redundant driver calls on the hot path
  private int activeProgramId = -1;
  private int activeUniformBufferId = -1;
  protected int activeVao = -1;

  // Cached hardware capability flags
  protected boolean supportsBc1;
  protected boolean supportsBc1Srgb;
  protected boolean supportsBc3;
  protected boolean supportsBc3Srgb;
  protected boolean supportsBc7;
  protected boolean supportsBc7Srgb;
  protected boolean supportsAstcLdr;
  protected boolean supportsAnisotropy;
  protected float hardwareMaxAnisotropy = 1.0f;

  // Cached widescreen mode updated via RenderEngine / initBatch
  @Nullable
  private WidescreenMode cachedWidescreenMode;

  protected abstract void glSetCullFace(boolean enable);
  protected abstract void glSetDepthTest(boolean enable);
  protected abstract void glSetDepthFunc(DepthComparator comparator);
  protected abstract void glSetDepthMask(boolean write);
  protected abstract void glSetBlend(boolean enable);
  protected abstract void glSetBlendMode(Translucency translucency);
  protected abstract void glClearBuffers(boolean colour, boolean depth, boolean stencil);
  protected abstract void glSetLineWidth(float width);
  protected abstract void glBindVao(int vao);

  /** Called by {@link RenderEngine} whenever {@code WIDESCREEN_MODE_CONFIG} changes. */
  public void setCachedWidescreenMode(@Nullable final WidescreenMode mode) {
    this.cachedWidescreenMode = mode;
  }

  protected void resetCachedBindings() {
    this.activeProgramId = -1;
    this.activeUniformBufferId = -1;
    this.activeVao = -1;
    this.backfaceCulling = false;
    this.depthTest = false;
    this.translucency = null;
    this.activeDepthComparator = null;
    this.activeScissorRect.set(0, 0, 0, 0);
  }

  public void bindVao(final int vao) {
    if(this.activeVao != vao) {
      this.activeVao = vao;
      this.glBindVao(vao);
    }
  }

  public void onVaoDeleted(final int vao) {
    if(this.activeVao == vao) {
      this.activeVao = -1;
    }
  }

  /**
   * Records {@code programId} as active and returns {@code true} if the backend must issue
   * {@code glUseProgram(programId)}.
   */
  public boolean markProgramActive(final int programId) {
    if(this.activeProgramId == programId) {
      return false;
    }
    this.activeProgramId = programId;
    return true;
  }

  public int getActiveProgramId() {
    return this.activeProgramId;
  }

  public void setActiveProgramId(final int programId) {
    this.activeProgramId = programId;
  }

  public void invalidateProgram(final int programId) {
    if(this.activeProgramId == programId) {
      this.activeProgramId = -1;
    }
  }

  /**
   * Records {@code bufferId} as bound to {@code GL_UNIFORM_BUFFER} and returns {@code true} if
   * the backend must issue {@code glBindBuffer(GL_UNIFORM_BUFFER, bufferId)}.
   */
  public boolean markUniformBufferActive(final int bufferId) {
    if(this.activeUniformBufferId == bufferId) {
      return false;
    }
    this.activeUniformBufferId = bufferId;
    return true;
  }

  public void setActiveUniformBuffer(final int bufferId) {
    this.activeUniformBufferId = bufferId;
  }

  public void invalidateUniformBuffer(final int bufferId) {
    if(this.activeUniformBufferId == bufferId) {
      this.activeUniformBufferId = -1;
    }
  }

  public boolean getBackfaceCulling() {
    return this.backfaceCulling;
  }

  public boolean isDepthTestEnabled() {
    return this.depthTest;
  }

  @Nullable
  public DepthComparator getActiveDepthComparator() {
    return this.activeDepthComparator;
  }

  @Nullable
  public Translucency getTranslucency() {
    return this.translucency;
  }

  public boolean supportsAnisotropy() {
    return this.supportsAnisotropy;
  }

  public float getHardwareMaxAnisotropy() {
    return this.hardwareMaxAnisotropy;
  }

  @Override
  public boolean supportsCompressedFormat(final CompressedTextureLoader.CompressedFormat format) {
    if(format.isBc1()) {
      return format.srgb ? this.supportsBc1Srgb : this.supportsBc1;
    }
    if(format.isBc3()) {
      return format.srgb ? this.supportsBc3Srgb : this.supportsBc3;
    }
    if(format.isBc7()) {
      return format.srgb ? this.supportsBc7Srgb : this.supportsBc7;
    }
    if(format.isAstc()) {
      return this.supportsAstcLdr;
    }
    return false;
  }

  @Override
  public boolean supportsR16uiTexture() {
    return true;
  }

  @Override
  public void resize(final int renderWidth, final int renderHeight) {
    this.renderWidth = renderWidth;
    this.renderHeight = renderHeight;
    this.glSetLineWidth(Math.max(1.0f, renderHeight / 480.0f));
  }

  @Override
  public void clear(final boolean colour, final boolean depth, final boolean stencil) {
    this.glClearBuffers(colour, depth, stencil);
  }

  @Override
  public void initBatch(final RenderBatch batch) {
    this.batch = batch;
    if(this.cachedWidescreenMode != null) {
      this.widescreen = this.cachedWidescreenMode == WidescreenMode.WIDESCREEN;
    } else {
      this.widescreen = WIDESCREEN_MODE_CONFIG.isValid() && CONFIG.getConfig(WIDESCREEN_MODE_CONFIG.get()) == WidescreenMode.WIDESCREEN;
    }
    this.widthMultiplier = (float)this.renderWidth / batch.nativeWidth;
    this.heightMultiplier = (float)this.renderHeight / batch.nativeHeight;

    this.backfaceCulling(false);
  }

  @Override
  public void backfaceCulling(final boolean enable) {
    if(this.backfaceCulling != enable) {
      this.backfaceCulling = enable;
      this.glSetCullFace(enable);
    }
  }

  @Override
  public void enableDepthTest(final DepthComparator comparator) {
    if(!this.depthTest) {
      this.glSetDepthTest(true);
      this.depthTest = true;
    }

    if(this.activeDepthComparator != comparator) {
      this.glSetDepthFunc(comparator);
      this.activeDepthComparator = comparator;
    }
  }

  @Override
  public void disableDepthTest() {
    if(this.depthTest) {
      this.glSetDepthTest(false);
      this.depthTest = false;
    }
  }

  @Override
  public void scissor(final QueuedModel<?, ?> model, final FloatBuffer scissorBuffer, final ShaderUniformBuffer scissorUniform) {
    if(this.batch == null) {
      return;
    }

    computeScissorRect(
      model,
      this.batch.widescreenOrthoOffsetX,
      this.renderHeight,
      this.widescreen,
      this.widthMultiplier,
      this.heightMultiplier,
      this.tempScissorRect
    );

    if(!this.activeScissorRect.equals(this.tempScissorRect)) {
      scissorBuffer.put(0, this.tempScissorRect.x);
      scissorBuffer.put(1, this.tempScissorRect.y);
      scissorBuffer.put(2, this.tempScissorRect.w);
      scissorBuffer.put(3, this.tempScissorRect.h);
      scissorUniform.set(scissorBuffer);
      this.activeScissorRect.set(this.tempScissorRect);
    }
  }

  @Override
  public void translucency(@Nullable final Translucency translucency) {
    if(this.translucency != translucency) {
      if(this.translucency == null) {
        // Do not update the depth mask so that we don't prevent things further away than this from rendering
        this.glSetDepthMask(false);
        this.glSetBlend(true);
      } else if(translucency == null) {
        // Update the depth mask so nothing further away than this will render
        this.glSetDepthMask(true);
        this.glSetBlend(false);
      }

      if(translucency != null) {
        this.glSetBlendMode(translucency);
      }

      this.translucency = translucency;
    }
  }

  @Override
  public boolean debugEnabled() {
    return this.debugEnabled;
  }

  protected static void logDebugMessage(
    final Logger logger,
    final Level logLevel,
    final int id,
    final String msgText,
    final String shaderName,
    final String textureName,
    final String framebufferName,
    final String vertexArrayName,
    final String arrayBufferName,
    final String elementArrayBufferName,
    final boolean notifyOverlay
  ) {
    logger.log(logLevel, "GL %s %d: %s", logLevel, id, msgText);
    logger.log(logLevel, "Active shader: %s", shaderName);
    logger.log(logLevel, "Active texture: %s", textureName);
    logger.log(logLevel, "Active framebuffer: %s", framebufferName);
    logger.log(logLevel, "Active VAO: %s", vertexArrayName);
    logger.log(logLevel, "Active VBO: %s", arrayBufferName);
    logger.log(logLevel, "Active EBO: %s", elementArrayBufferName);
    logger.log(logLevel, "", new Throwable());

    if(notifyOverlay) {
      GameOverlay.addNotification(5, new RawText("GL %s %d: %s".formatted(logLevel, id, msgText)));
    }
  }

  protected static String resolveDebugObjectName(final int id, final String label) {
    if(id == 0) {
      return "NONE";
    }
    return label.isEmpty() ? "UNKNOWN" : label;
  }

  public static void computeScissorRect(
    final QueuedModel<?, ?> model,
    final float widescreenOrthoOffsetX,
    final int renderHeight,
    final boolean widescreen,
    final float widthMultiplier,
    final float heightMultiplier,
    final Rect4i out
  ) {
    final Rect4i worldScissor = model.worldScissor();
    final Rect4i modelScissor = model.modelScissor();

    out.set(worldScissor.x, renderHeight - (worldScissor.y + worldScissor.h), worldScissor.w, worldScissor.h);

    if(modelScissor.w != 0 || modelScissor.h != 0) {
      final float xScale = widescreen ? heightMultiplier : widthMultiplier;
      out.subregion(
        Math.round((modelScissor.x + widescreenOrthoOffsetX) * xScale),
        renderHeight - Math.round((modelScissor.y + modelScissor.h) * heightMultiplier),
        Math.round(modelScissor.w * xScale),
        Math.round(modelScissor.h * heightMultiplier)
      );
    }
  }

  public static void computeViewportRect(final int windowWidth, final int windowHeight, final WidescreenMode mode, final int[] out) {
    int offsetX = 0;
    int offsetY = 0;
    int viewportWidth = windowWidth;
    int viewportHeight = windowHeight;

    if(mode == WidescreenMode.ORIGINAL) {
      final float targetWidth = windowHeight * 4.0f / 3.0f;
      if(targetWidth <= windowWidth) {
        viewportWidth = Math.round(targetWidth);
        offsetX = (windowWidth - viewportWidth) / 2;
      } else {
        final float targetHeight = windowWidth * 3.0f / 4.0f;
        viewportHeight = Math.round(targetHeight);
        offsetY = (windowHeight - viewportHeight) / 2;
      }
    }

    out[0] = offsetX;
    out[1] = offsetY;
    out[2] = viewportWidth;
    out[3] = viewportHeight;
  }

  public static int computeUnpackAlignment(final int width, final TextureDataFormat format, final TextureDataType type) {
    return computeUnpackAlignment(rowBytes(width, format, type));
  }

  private static long rowBytes(final int width, final TextureDataFormat format, final TextureDataType type) {
    final int components = switch(format) {
      case RGB -> 3;
      case RGBA -> 4;
      case RED_INT, DEPTH_COMPONENT -> 1;
    };
    final int bytesPerComponent = switch(type) {
      case UBYTE -> 1;
      case UINT, FLOAT -> 4;
    };
    return (long)width * components * bytesPerComponent;
  }

  /** Our native upload paths receive a pointer and cannot check the source buffer's limit. */
  public static int validateUpload(final int width, final int height, final TextureDataFormat format, final TextureDataType type, final boolean r16ui, final long availableBytes) {
    final long stride = r16ui ? (long)width * Short.BYTES : rowBytes(width, format, type);
    if(width < 0 || height < 0 || height > 0 && stride > availableBytes / height) {
      throw new IllegalArgumentException("Invalid texture upload " + width + "x" + height + " with " + availableBytes + " bytes");
    }
    return computeUnpackAlignment(stride);
  }

  public static int computeUnpackAlignment(final long rowBytes) {
    if((rowBytes & 3L) == 0L) {
      return 4;
    }
    if((rowBytes & 1L) == 0L) {
      return 2;
    }
    return 1;
  }

  public static int computeMipLevelCount(final int width, final int height) {
    final int maxDim = Math.max(1, Math.max(width, height));
    return 32 - Integer.numberOfLeadingZeros(maxDim);
  }

  public static float clampAnisotropy(final float requested, final float hardwareMax) {
    if(!Float.isFinite(requested) || requested <= 1.0f || !Float.isFinite(hardwareMax) || hardwareMax <= 1.0f) {
      return 1.0f;
    }
    return Math.min(requested, hardwareMax);
  }

  public static int[] buildDrawBuffers(final int colourAttachmentCount, final int colorAttachment0) {
    final int[] drawBuffers = new int[colourAttachmentCount];
    for(int i = 0; i < colourAttachmentCount; i++) {
      drawBuffers[i] = colorAttachment0 + i;
    }
    return drawBuffers;
  }

  public static void validateTextureUnit(final int activeTexture) {
    if(activeTexture < 0 || activeTexture >= MAX_TEXTURE_UNITS) {
      throw new IllegalArgumentException("Texture unit out of bounds: " + activeTexture + " (valid: 0.." + (MAX_TEXTURE_UNITS - 1) + ")");
    }
  }
}
