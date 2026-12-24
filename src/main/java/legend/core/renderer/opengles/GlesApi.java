package legend.core.renderer.opengles;

import legend.core.lang.RawText;
import legend.core.renderer.BufferUsage;
import legend.core.renderer.CompressedTextureLoader;
import legend.core.renderer.DepthComparator;
import legend.core.renderer.FrameBuffer;
import legend.core.renderer.FrameBufferAttachment;
import legend.core.renderer.GlCommonBase;
import legend.core.renderer.Mesh;
import legend.core.renderer.Shader;
import legend.core.renderer.ShaderOptions;
import legend.core.renderer.ShaderUniformBuffer;
import legend.core.renderer.Texture;
import legend.core.renderer.TextureDataFormat;
import legend.core.renderer.TextureDataType;
import legend.core.renderer.TextureInternalFormat;
import legend.core.renderer.Translucency;
import legend.core.renderer.VertexOrder;
import legend.game.ui.GameOverlay;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengles.GLES;
import org.lwjgl.opengles.GLESCapabilities;
import org.lwjgl.opengles.GLDebugMessageCallback;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.Buffer;
import java.nio.file.Path;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.lwjgl.opengles.EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT;
import static org.lwjgl.opengles.GLES20.GL_ALWAYS;
import static org.lwjgl.opengles.GLES20.GL_ARRAY_BUFFER_BINDING;
import static org.lwjgl.opengles.GLES20.GL_BLEND;
import static org.lwjgl.opengles.GLES20.GL_COLOR_ATTACHMENT0;
import static org.lwjgl.opengles.GLES20.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengles.GLES20.GL_CULL_FACE;
import static org.lwjgl.opengles.GLES20.GL_CURRENT_PROGRAM;
import static org.lwjgl.opengles.GLES20.GL_DEPTH_BUFFER_BIT;
import static org.lwjgl.opengles.GLES20.GL_DEPTH_TEST;
import static org.lwjgl.opengles.GLES20.GL_DONT_CARE;
import static org.lwjgl.opengles.GLES20.GL_ELEMENT_ARRAY_BUFFER_BINDING;
import static org.lwjgl.opengles.GLES20.GL_EQUAL;
import static org.lwjgl.opengles.GLES20.GL_FRAMEBUFFER;
import static org.lwjgl.opengles.GLES20.GL_FRAMEBUFFER_BINDING;
import static org.lwjgl.opengles.GLES20.GL_FRAMEBUFFER_COMPLETE;
import static org.lwjgl.opengles.GLES20.GL_FUNC_ADD;
import static org.lwjgl.opengles.GLES20.GL_FUNC_REVERSE_SUBTRACT;
import static org.lwjgl.opengles.GLES20.GL_GEQUAL;
import static org.lwjgl.opengles.GLES20.GL_GREATER;
import static org.lwjgl.opengles.GLES20.GL_LEQUAL;
import static org.lwjgl.opengles.GLES20.GL_LESS;
import static org.lwjgl.opengles.GLES20.GL_NEVER;
import static org.lwjgl.opengles.GLES20.GL_NOTEQUAL;
import static org.lwjgl.opengles.GLES20.GL_ONE;
import static org.lwjgl.opengles.GLES20.GL_DEPTH_ATTACHMENT;
import static org.lwjgl.opengles.GLES20.GL_ONE_MINUS_SRC_ALPHA;
import static org.lwjgl.opengles.GLES20.GL_SHADING_LANGUAGE_VERSION;
import static org.lwjgl.opengles.GLES20.GL_SRC_ALPHA;
import static org.lwjgl.opengles.GLES20.GL_STENCIL_BUFFER_BIT;
import static org.lwjgl.opengles.GLES20.GL_TEXTURE;
import static org.lwjgl.opengles.GLES20.GL_TEXTURE_2D;
import static org.lwjgl.opengles.GLES20.GL_TEXTURE_BINDING_2D;
import static org.lwjgl.opengles.GLES20.GL_VENDOR;
import static org.lwjgl.opengles.GLES20.GL_VERSION;
import static org.lwjgl.opengles.GLES20.GL_VIEWPORT;
import static org.lwjgl.opengles.GLES20.glBindFramebuffer;
import static org.lwjgl.opengles.GLES20.glBlendEquation;
import static org.lwjgl.opengles.GLES20.glBlendFunc;
import static org.lwjgl.opengles.GLES20.glCheckFramebufferStatus;
import static org.lwjgl.opengles.GLES20.glClear;
import static org.lwjgl.opengles.GLES20.glClearColor;
import static org.lwjgl.opengles.GLES20.glDeleteFramebuffers;
import static org.lwjgl.opengles.GLES20.glDepthFunc;
import static org.lwjgl.opengles.GLES20.glDepthMask;
import static org.lwjgl.opengles.GLES20.glDisable;
import static org.lwjgl.opengles.GLES20.glEnable;
import static org.lwjgl.opengles.GLES20.glFramebufferTexture2D;
import static org.lwjgl.opengles.GLES20.glGenFramebuffers;
import static org.lwjgl.opengles.GLES20.glGetFloat;
import static org.lwjgl.opengles.GLES20.glGetInteger;
import static org.lwjgl.opengles.GLES20.glGetIntegerv;
import static org.lwjgl.opengles.GLES20.glGetString;
import static org.lwjgl.opengles.GLES20.glLineWidth;
import static org.lwjgl.opengles.GLES20.glViewport;
import static org.lwjgl.opengles.GLES30.GL_VERTEX_ARRAY_BINDING;
import static org.lwjgl.opengles.GLES30.glBindVertexArray;
import static org.lwjgl.opengles.GLES30.glInvalidateFramebuffer;
import static org.lwjgl.opengles.GLES32.GL_BUFFER;
import static org.lwjgl.opengles.GLES32.GL_CONTEXT_FLAG_DEBUG_BIT;
import static org.lwjgl.opengles.GLES32.GL_DEBUG_OUTPUT;
import static org.lwjgl.opengles.GLES32.GL_DEBUG_OUTPUT_SYNCHRONOUS;
import static org.lwjgl.opengles.GLES32.GL_DEBUG_SEVERITY_HIGH;
import static org.lwjgl.opengles.GLES32.GL_DEBUG_SEVERITY_LOW;
import static org.lwjgl.opengles.GLES32.GL_DEBUG_SEVERITY_MEDIUM;
import static org.lwjgl.opengles.GLES32.GL_DEBUG_SEVERITY_NOTIFICATION;
import static org.lwjgl.opengles.GLES32.GL_PROGRAM;
import static org.lwjgl.opengles.GLES32.glDebugMessageCallback;
import static org.lwjgl.opengles.GLES32.glDebugMessageControl;
import static org.lwjgl.opengles.GLES32.glGetObjectLabel;
import static org.lwjgl.opengles.GLES32.glObjectLabel;

public class GlesApi extends GlCommonBase {
  private static final Logger LOGGER = LogManager.getFormatterLogger(GlesApi.class);

  // OpenGL ES 3.2 spec constants not exposed by LWJGL 3.4.3 org.lwjgl.opengles.*
  static final int GL_VERTEX_ARRAY = 0x8074;
  private static final int GL_CONTEXT_FLAGS = 0x821E;

  private static final int[] DEPTH_INVALIDATE_ATTACHMENTS = { GL_DEPTH_ATTACHMENT };

  private boolean wireframeWarningShown;
  private int copyFbo;
  private int activeFramebuffer;
  private boolean activeFramebufferHasDepth;
  private boolean savedCopyFramebufferHasDepth;
  private int viewportX;
  private int viewportY;
  private int viewportW;
  private int viewportH;
  private boolean viewportTracked;
  private final int[] viewportScratch = new int[4];

  @Nullable
  private GLDebugMessageCallback debugCallback;

  @Override
  public void init() {
    this.resetCachedBindings();
    LOGGER.info("OpenGLES version: %s", glGetString(GL_VERSION));
    LOGGER.info("GLSL version: %s", glGetString(GL_SHADING_LANGUAGE_VERSION));
    LOGGER.info("Device manufacturer: %s", glGetString(GL_VENDOR));

    final GLESCapabilities caps = GLES.getCapabilities();
    this.supportsBc1 = caps.GL_EXT_texture_compression_s3tc || caps.GL_EXT_texture_compression_dxt1;
    this.supportsBc1Srgb = caps.GL_EXT_texture_compression_s3tc_srgb;
    this.supportsBc3 = caps.GL_EXT_texture_compression_s3tc;
    this.supportsBc3Srgb = caps.GL_EXT_texture_compression_s3tc_srgb;
    this.supportsBc7 = caps.GL_EXT_texture_compression_bptc;
    this.supportsBc7Srgb = caps.GL_EXT_texture_compression_bptc;
    this.supportsAstcLdr = caps.GL_KHR_texture_compression_astc_ldr || caps.GL_OES_texture_compression_astc;

    if(caps.GL_EXT_texture_filter_anisotropic) {
      this.supportsAnisotropy = true;
      this.hardwareMaxAnisotropy = glGetFloat(GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT);
    } else {
      this.supportsAnisotropy = false;
      this.hardwareMaxAnisotropy = 1.0f;
    }

    final int[] flags = new int[1];
    glGetIntegerv(GL_CONTEXT_FLAGS, flags);

    if((flags[0] & GL_CONTEXT_FLAG_DEBUG_BIT) != 0) {
      this.debugEnabled = true;

      glEnable(GL_DEBUG_OUTPUT);
      glEnable(GL_DEBUG_OUTPUT_SYNCHRONOUS);

      if(!"true".equalsIgnoreCase(System.getenv("opengl_debug"))) {
        glDebugMessageControl(GL_DONT_CARE, GL_DONT_CARE, GL_DEBUG_SEVERITY_NOTIFICATION, new int[0], false);
        glDebugMessageControl(GL_DONT_CARE, GL_DONT_CARE, GL_DEBUG_SEVERITY_LOW, new int[0], false);
        glDebugMessageControl(GL_DONT_CARE, GL_DONT_CARE, GL_DEBUG_SEVERITY_MEDIUM, new int[0], false);
      }

      glDebugMessageControl(GL_DONT_CARE, GL_DONT_CARE, GL_DEBUG_SEVERITY_HIGH, new int[0], true);

      this.freeDebugCallback();
      this.debugCallback = GLDebugMessageCallback.create((source, type, id, severity, length, message, userParam) -> {
        final String shaderName = this.getObjectName(GL_CURRENT_PROGRAM, GL_PROGRAM);
        final String textureName = this.getObjectName(GL_TEXTURE_BINDING_2D, GL_TEXTURE);
        final String framebufferName = this.getObjectName(GL_FRAMEBUFFER_BINDING, GL_FRAMEBUFFER);
        final String vertexArrayName = this.getObjectName(GL_VERTEX_ARRAY_BINDING, GL_VERTEX_ARRAY);
        final String arrayBufferName = this.getObjectName(GL_ARRAY_BUFFER_BINDING, GL_BUFFER);
        final String elementArrayBufferName = this.getObjectName(GL_ELEMENT_ARRAY_BUFFER_BINDING, GL_BUFFER);

        final String msgText = GLDebugMessageCallback.getMessage(length, message);

        final Level logLevel = switch(severity) {
          case GL_DEBUG_SEVERITY_HIGH -> Level.ERROR;
          case GL_DEBUG_SEVERITY_MEDIUM -> Level.WARN;
          default -> Level.INFO;
        };

        logDebugMessage(
          LOGGER, logLevel, id, msgText, shaderName, textureName, framebufferName,
          vertexArrayName, arrayBufferName, elementArrayBufferName,
          severity == GL_DEBUG_SEVERITY_HIGH || severity == GL_DEBUG_SEVERITY_MEDIUM
        );
      });

      // Attach it to the active driver instance
      glDebugMessageCallback(this.debugCallback, 0L);
    }
  }

  @Override
  public void shutdown() {
    if(this.copyFbo != 0) {
      try {
        glDeleteFramebuffers(this.copyFbo);
      } catch(final IllegalStateException e) {
        LOGGER.debug("Skipping copy FBO deletion: no active OpenGLES context", e);
      }
      this.copyFbo = 0;
    }
    this.freeDebugCallback();
    this.debugEnabled = false;
    GlesMesh.clearTrackedResources();
    GlesTexture.resetCachedBindings();
    this.resetCachedBindings();
  }

  private void freeDebugCallback() {
    if(this.debugCallback != null) {
      if(this.debugEnabled) {
        try {
          glDebugMessageCallback(null, 0L);
        } catch(final IllegalStateException e) {
          LOGGER.debug("Skipping glDebugMessageCallback clear: no active OpenGLES context", e);
        }
      }

      this.debugCallback.free();
      this.debugCallback = null;
    }
  }

  private String getObjectName(final int bindingType, final int objectType) {
    final int id = glGetInteger(bindingType);
    return resolveDebugObjectName(id, id == 0 ? "" : glGetObjectLabel(objectType, id));
  }

  @Override
  protected void resetCachedBindings() {
    super.resetCachedBindings();
    this.activeFramebuffer = 0;
    this.viewportTracked = false;
  }

  @Override
  protected void glSetLineWidth(final float width) {
    glLineWidth(width);
  }

  @Override
  protected void glBindVao(final int vao) {
    glBindVertexArray(vao);
  }

  int getActiveFramebuffer() {
    return this.activeFramebuffer;
  }

  boolean isActiveFramebufferHasDepth() {
    return this.activeFramebufferHasDepth;
  }

  void bindFramebuffer(final int fbo) {
    this.bindFramebuffer(fbo, false);
  }

  void bindFramebuffer(final int fbo, final boolean hasDepth) {
    this.activeFramebufferHasDepth = hasDepth;
    if(this.activeFramebuffer != fbo) {
      this.activeFramebuffer = fbo;
      glBindFramebuffer(GL_FRAMEBUFFER, fbo);
    }
  }

  void onFramebufferDeleted(final int fbo) {
    if(this.activeFramebuffer == fbo) {
      this.activeFramebuffer = 0;
      this.activeFramebufferHasDepth = false;
    }
  }

  @Override
  public Mesh makeMesh(final String name, final VertexOrder vertexOrder, final float[] vertexData, final int[] indices) {
    return new GlesMesh(name, vertexOrder, vertexData, indices, false, false, null, BufferUsage.STATIC);
  }

  @Override
  public Mesh makeMesh(final String name, final VertexOrder vertexOrder, final float[] vertexData, final int[] indices, final boolean textured, final boolean translucent, @Nullable final Translucency translucencyMode, final BufferUsage bufferUsage) {
    return new GlesMesh(name, vertexOrder, vertexData, indices, textured, translucent, translucencyMode, bufferUsage);
  }

  @Override
  public Mesh makeMesh(final String name, final VertexOrder vertexOrder, final float[] vertexData, final int vertexCount) {
    return new GlesMesh(name, vertexOrder, vertexData, vertexCount, false, false, null, BufferUsage.STATIC);
  }

  @Override
  public Mesh makeMesh(final String name, final VertexOrder vertexOrder, final float[] vertexData, final int vertexCount, final boolean textured, final boolean translucent, @Nullable final Translucency translucencyMode, final BufferUsage bufferUsage) {
    return new GlesMesh(name, vertexOrder, vertexData, vertexCount, textured, translucent, translucencyMode, bufferUsage);
  }

  @Override
  public Texture makeTexture(@Nullable final Buffer buffer, final String name, final int w, final int h, final TextureInternalFormat internalFormat, final TextureDataFormat dataFormat, final TextureDataType dataType, final boolean minFilter, final boolean magFilter, final boolean wrapS, final boolean wrapT) {
    return new GlesTexture(buffer, name, w, h, internalFormat, dataFormat, dataType, minFilter, magFilter, wrapS, wrapT, false, 1.0f);
  }

  @Override
  public Texture makeTexture(@Nullable final Buffer buffer, final String name, final int w, final int h, final TextureInternalFormat internalFormat, final TextureDataFormat dataFormat, final TextureDataType dataType, final boolean minFilter, final boolean magFilter, final boolean wrapS, final boolean wrapT, final boolean generateMipmaps, final float maxAnisotropy) {
    return new GlesTexture(buffer, name, w, h, internalFormat, dataFormat, dataType, minFilter, magFilter, wrapS, wrapT, generateMipmaps, maxAnisotropy);
  }

  @Override
  public Texture makeCompressedTexture(final CompressedTextureLoader.CompressedTexture compressed, final String name, final boolean minFilter, final boolean magFilter, final boolean wrapS, final boolean wrapT, final float maxAnisotropy) {
    return new GlesTexture(compressed, name, minFilter, magFilter, wrapS, wrapT, maxAnisotropy, this);
  }

  @Override
  public Texture makeR16uiTexture(final String name, final int w, final int h) {
    return new GlesTexture(name, w, h);
  }

  @Override
  public boolean beginCopyToTexture(final Texture target, final int[] savedState) {
    if(!(target instanceof final GlesTexture glesTarget) || glesTarget.isCompressed()) {
      return false;
    }

    savedState[0] = this.activeFramebuffer;
    this.savedCopyFramebufferHasDepth = this.activeFramebufferHasDepth;
    if(this.viewportTracked) {
      savedState[1] = this.viewportX;
      savedState[2] = this.viewportY;
      savedState[3] = this.viewportW;
      savedState[4] = this.viewportH;
    } else {
      glGetIntegerv(GL_VIEWPORT, this.viewportScratch);
      savedState[1] = this.viewportScratch[0];
      savedState[2] = this.viewportScratch[1];
      savedState[3] = this.viewportScratch[2];
      savedState[4] = this.viewportScratch[3];
    }

    if(this.copyFbo == 0) {
      this.copyFbo = glGenFramebuffers();
      this.bindFramebuffer(this.copyFbo);
      if(this.debugEnabled) {
        glObjectLabel(GL_FRAMEBUFFER, this.copyFbo, "Persistent texture copy FBO");
      }
    } else {
      this.bindFramebuffer(this.copyFbo);
    }

    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, glesTarget.id, 0);
    if(this.debugEnabled) {
      final int status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
      if(status != GL_FRAMEBUFFER_COMPLETE) {
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, 0, 0);
        this.bindFramebuffer(savedState[0], this.savedCopyFramebufferHasDepth);
        throw new RuntimeException("Persistent copy FBO incomplete for " + target.name + ": 0x" + Integer.toHexString(status));
      }
    }
    return true;
  }

  @Override
  public void endCopyToTexture(final int[] savedState) {
    if(this.copyFbo != 0) {
      glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, 0, 0);
    }
    this.bindFramebuffer(savedState[0], this.savedCopyFramebufferHasDepth);
    this.viewport(savedState[1], savedState[2], savedState[3], savedState[4]);
  }

  @Override
  public FrameBuffer makeFrameBuffer(final String name, final FrameBufferAttachment[] attachments) {
    return new GlesFrameBuffer(name, attachments);
  }

  @Override
  public <Options extends ShaderOptions> Shader<Options> makeShader(final String name, final Path vert, final Path frag, final Function<Shader<Options>, Supplier<Options>> options) throws IOException {
    return new GlesShader<>(name, vert, frag, options);
  }

  @Override
  public <Options extends ShaderOptions> Shader<Options> makeShader(final String name, final Path vert, final Path geom, final Path frag, final Function<Shader<Options>, Supplier<Options>> options) throws IOException {
    return new GlesShader<>(name, vert, geom, frag, options);
  }

  @Override
  public ShaderUniformBuffer makeUniformBuffer(final long size, final int binding) {
    return new GlesShaderUniformBuffer(size, binding);
  }

  @Override
  protected void glClearBuffers(final boolean colour, final boolean depth, final boolean stencil) {
    int mask = 0;

    if(colour) {
      mask |= GL_COLOR_BUFFER_BIT;
    }

    if(depth) {
      mask |= GL_DEPTH_BUFFER_BIT;
    }

    if(stencil) {
      mask |= GL_STENCIL_BUFFER_BIT;
    }

    glClear(mask);
  }

  @Override
  public void clearColour(final float r, final float g, final float b) {
    glClearColor(r, g, b, 1.0f);
  }

  @Override
  public void viewport(final int x, final int y, final int w, final int h) {
    if(!this.viewportTracked || this.viewportX != x || this.viewportY != y || this.viewportW != w || this.viewportH != h) {
      this.viewportX = x;
      this.viewportY = y;
      this.viewportW = w;
      this.viewportH = h;
      this.viewportTracked = true;
      glViewport(x, y, w, h);
    }
  }

  @Override
  public void invalidateDepth() {
    if(this.activeFramebuffer != 0 && this.activeFramebufferHasDepth) {
      glInvalidateFramebuffer(GL_FRAMEBUFFER, DEPTH_INVALIDATE_ATTACHMENTS);
    }
  }

  @Override
  public void unbindFramebuffer() {
    this.bindFramebuffer(0, false);
  }

  @Override
  public void unbindTexture() {
    GlesTexture.unbind();
  }

  @Override
  protected void glSetCullFace(final boolean enable) {
    if(enable) {
      glEnable(GL_CULL_FACE);
    } else {
      glDisable(GL_CULL_FACE);
    }
  }

  @Override
  protected void glSetDepthTest(final boolean enable) {
    if(enable) {
      glEnable(GL_DEPTH_TEST);
    } else {
      glDisable(GL_DEPTH_TEST);
    }
  }

  @Override
  protected void glSetDepthFunc(final DepthComparator comparator) {
    final int value = switch(comparator) {
      case NEVER -> GL_NEVER;
      case LESS -> GL_LESS;
      case EQUAL -> GL_EQUAL;
      case LESS_THAN_OR_EQUAL -> GL_LEQUAL;
      case GREATER -> GL_GREATER;
      case NOT_EQUAL -> GL_NOTEQUAL;
      case GREATER_OR_EQUAL -> GL_GEQUAL;
      case ALWAYS -> GL_ALWAYS;
    };
    glDepthFunc(value);
  }

  @Override
  protected void glSetDepthMask(final boolean write) {
    glDepthMask(write);
  }

  @Override
  protected void glSetBlend(final boolean enable) {
    if(enable) {
      glEnable(GL_BLEND);
    } else {
      glDisable(GL_BLEND);
    }
  }

  @Override
  protected void glSetBlendMode(final Translucency translucency) {
    switch(translucency) {
      case HALF_B_PLUS_HALF_F -> {
        glBlendEquation(GL_FUNC_ADD);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
      }

      case B_PLUS_F -> {
        glBlendEquation(GL_FUNC_ADD);
        glBlendFunc(GL_ONE, GL_ONE);
      }

      case B_MINUS_F -> {
        glBlendEquation(GL_FUNC_REVERSE_SUBTRACT);
        glBlendFunc(GL_ONE, GL_ONE);
      }

      default -> throw new RuntimeException(translucency + " not yet supported");
    }
  }

  @Override
  public void wireframe(final boolean enable) {
    if(enable && !this.wireframeWarningShown) {
      this.wireframeWarningShown = true;
      LOGGER.warn("Wireframe not supported in OpenGLES");
      GameOverlay.addNotification(3, new RawText("Wireframe not supported in OpenGLES"));
    }
  }
}
