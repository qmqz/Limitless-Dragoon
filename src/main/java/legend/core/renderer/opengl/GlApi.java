package legend.core.renderer.opengl;

import legend.core.Version;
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
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.GLDebugMessageCallback;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.Buffer;
import java.nio.file.Path;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.lwjgl.opengl.ARBTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY;
import static org.lwjgl.opengl.EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT;
import static org.lwjgl.opengl.GL11C.GL_ALWAYS;
import static org.lwjgl.opengl.GL11C.GL_BLEND;
import static org.lwjgl.opengl.GL11C.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL11C.GL_CULL_FACE;
import static org.lwjgl.opengl.GL11C.GL_DEPTH_BUFFER_BIT;
import static org.lwjgl.opengl.GL11C.GL_DEPTH_TEST;
import static org.lwjgl.opengl.GL11C.GL_DONT_CARE;
import static org.lwjgl.opengl.GL11C.GL_EQUAL;
import static org.lwjgl.opengl.GL11C.GL_FILL;
import static org.lwjgl.opengl.GL11C.GL_FRONT_AND_BACK;
import static org.lwjgl.opengl.GL11C.GL_GEQUAL;
import static org.lwjgl.opengl.GL11C.GL_GREATER;
import static org.lwjgl.opengl.GL11C.GL_LEQUAL;
import static org.lwjgl.opengl.GL11C.GL_LESS;
import static org.lwjgl.opengl.GL11C.GL_LINE;
import static org.lwjgl.opengl.GL11C.GL_LINE_SMOOTH;
import static org.lwjgl.opengl.GL11C.GL_NEVER;
import static org.lwjgl.opengl.GL11C.GL_NOTEQUAL;
import static org.lwjgl.opengl.GL11C.GL_ONE;
import static org.lwjgl.opengl.GL11C.GL_ONE_MINUS_SRC_ALPHA;
import static org.lwjgl.opengl.GL11C.GL_SRC_ALPHA;
import static org.lwjgl.opengl.GL11C.GL_STENCIL_BUFFER_BIT;
import static org.lwjgl.opengl.GL11C.GL_TEXTURE;
import static org.lwjgl.opengl.GL11C.GL_TEXTURE_2D;
import static org.lwjgl.opengl.GL11C.GL_TEXTURE_BINDING_2D;
import static org.lwjgl.opengl.GL11C.GL_VENDOR;
import static org.lwjgl.opengl.GL11C.GL_VERSION;
import static org.lwjgl.opengl.GL11C.GL_VERTEX_ARRAY;
import static org.lwjgl.opengl.GL11C.GL_VIEWPORT;
import static org.lwjgl.opengl.GL11C.glBlendFunc;
import static org.lwjgl.opengl.GL11C.glClear;
import static org.lwjgl.opengl.GL11C.glClearColor;
import static org.lwjgl.opengl.GL11C.glDepthFunc;
import static org.lwjgl.opengl.GL11C.glDepthMask;
import static org.lwjgl.opengl.GL11C.glDisable;
import static org.lwjgl.opengl.GL11C.glEnable;
import static org.lwjgl.opengl.GL11C.glGetFloat;
import static org.lwjgl.opengl.GL11C.glGetInteger;
import static org.lwjgl.opengl.GL11C.glGetIntegerv;
import static org.lwjgl.opengl.GL11C.glGetString;
import static org.lwjgl.opengl.GL11C.glLineWidth;
import static org.lwjgl.opengl.GL11C.glPolygonMode;
import static org.lwjgl.opengl.GL11C.glViewport;
import static org.lwjgl.opengl.GL14C.GL_FUNC_ADD;
import static org.lwjgl.opengl.GL14C.GL_FUNC_REVERSE_SUBTRACT;
import static org.lwjgl.opengl.GL14C.glBlendEquation;
import static org.lwjgl.opengl.GL15C.GL_ARRAY_BUFFER_BINDING;
import static org.lwjgl.opengl.GL15C.GL_ELEMENT_ARRAY_BUFFER_BINDING;
import static org.lwjgl.opengl.GL20C.GL_CURRENT_PROGRAM;
import static org.lwjgl.opengl.GL20C.GL_SHADING_LANGUAGE_VERSION;
import static org.lwjgl.opengl.GL30C.GL_COLOR_ATTACHMENT0;
import static org.lwjgl.opengl.GL30C.GL_CONTEXT_FLAGS;
import static org.lwjgl.opengl.GL30C.GL_FRAMEBUFFER;
import static org.lwjgl.opengl.GL30C.GL_FRAMEBUFFER_BINDING;
import static org.lwjgl.opengl.GL30C.GL_FRAMEBUFFER_COMPLETE;
import static org.lwjgl.opengl.GL30C.GL_VERTEX_ARRAY_BINDING;
import static org.lwjgl.opengl.GL30C.glBindFramebuffer;
import static org.lwjgl.opengl.GL30C.glBindVertexArray;
import static org.lwjgl.opengl.GL30C.glCheckFramebufferStatus;
import static org.lwjgl.opengl.GL30C.glDeleteFramebuffers;
import static org.lwjgl.opengl.GL30C.glFramebufferTexture2D;
import static org.lwjgl.opengl.GL30C.glGenFramebuffers;
import static org.lwjgl.opengl.GL43C.GL_BUFFER;
import static org.lwjgl.opengl.GL43C.GL_CONTEXT_FLAG_DEBUG_BIT;
import static org.lwjgl.opengl.GL43C.GL_DEBUG_OUTPUT;
import static org.lwjgl.opengl.GL43C.GL_DEBUG_OUTPUT_SYNCHRONOUS;
import static org.lwjgl.opengl.GL43C.GL_DEBUG_SEVERITY_HIGH;
import static org.lwjgl.opengl.GL43C.GL_DEBUG_SEVERITY_LOW;
import static org.lwjgl.opengl.GL43C.GL_DEBUG_SEVERITY_MEDIUM;
import static org.lwjgl.opengl.GL43C.GL_DEBUG_SEVERITY_NOTIFICATION;
import static org.lwjgl.opengl.GL43C.GL_PROGRAM;
import static org.lwjgl.opengl.GL43C.glDebugMessageCallback;
import static org.lwjgl.opengl.GL43C.glDebugMessageControl;
import static org.lwjgl.opengl.GL43C.glGetObjectLabel;
import static org.lwjgl.opengl.GL43C.glObjectLabel;

public class GlApi extends GlCommonBase {
  private static final Logger LOGGER = LogManager.getFormatterLogger(GlApi.class);

  private boolean wireframeEnabled;
  private int copyFbo;
  private final int[] viewportScratch = new int[4];
  boolean useArbAnisotropy;

  @Nullable
  private GLDebugMessageCallback debugCallback;

  @Override
  public void init() {
    this.resetCachedBindings();
    LOGGER.info("OpenGL version: %s", glGetString(GL_VERSION));
    LOGGER.info("GLSL version: %s", glGetString(GL_SHADING_LANGUAGE_VERSION));
    LOGGER.info("Device manufacturer: %s", glGetString(GL_VENDOR));

    final GLCapabilities caps = GL.getCapabilities();
    this.supportsBc1 = caps.GL_EXT_texture_compression_s3tc;
    this.supportsBc1Srgb = caps.GL_EXT_texture_compression_s3tc && caps.GL_EXT_texture_sRGB;
    this.supportsBc3 = caps.GL_EXT_texture_compression_s3tc;
    this.supportsBc3Srgb = caps.GL_EXT_texture_compression_s3tc && caps.GL_EXT_texture_sRGB;
    this.supportsBc7 = caps.GL_ARB_texture_compression_bptc;
    this.supportsBc7Srgb = caps.GL_ARB_texture_compression_bptc;
    this.supportsAstcLdr = caps.GL_KHR_texture_compression_astc_ldr;

    if(caps.GL_ARB_texture_filter_anisotropic) {
      this.supportsAnisotropy = true;
      this.useArbAnisotropy = true;
      this.hardwareMaxAnisotropy = glGetFloat(GL_MAX_TEXTURE_MAX_ANISOTROPY);
    } else if(caps.GL_EXT_texture_filter_anisotropic) {
      this.supportsAnisotropy = true;
      this.useArbAnisotropy = false;
      this.hardwareMaxAnisotropy = glGetFloat(GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT);
    } else {
      this.supportsAnisotropy = false;
      this.hardwareMaxAnisotropy = 1.0f;
    }

    if((caps.OpenGL43 || caps.GL_KHR_debug) && (glGetInteger(GL_CONTEXT_FLAGS) & GL_CONTEXT_FLAG_DEBUG_BIT) != 0) {
      this.debugEnabled = true;

      glEnable(GL_DEBUG_OUTPUT);
      glEnable(GL_DEBUG_OUTPUT_SYNCHRONOUS);

      if(!"true".equalsIgnoreCase(System.getenv("opengl_debug"))) {
        glDebugMessageControl(GL_DONT_CARE, GL_DONT_CARE, GL_DEBUG_SEVERITY_NOTIFICATION, (int[])null, false);
        glDebugMessageControl(GL_DONT_CARE, GL_DONT_CARE, GL_DEBUG_SEVERITY_LOW, (int[])null, false);
        glDebugMessageControl(GL_DONT_CARE, GL_DONT_CARE, GL_DEBUG_SEVERITY_MEDIUM, (int[])null, false);
      }

      glDebugMessageControl(GL_DONT_CARE, GL_DONT_CARE, GL_DEBUG_SEVERITY_HIGH, (int[])null, true);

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

    glEnable(GL_LINE_SMOOTH);
  }

  @Override
  protected void resetCachedBindings() {
    super.resetCachedBindings();
    this.wireframeEnabled = false;
  }

  @Override
  public void shutdown() {
    if(this.copyFbo != 0) {
      try {
        glDeleteFramebuffers(this.copyFbo);
      } catch(final IllegalStateException e) {
        LOGGER.debug("Skipping copy FBO deletion: no active OpenGL context", e);
      }
      this.copyFbo = 0;
    }
    this.freeDebugCallback();
    this.debugEnabled = false;
    GlMesh.clearTrackedResources();
    GlTexture.resetCachedBindings();
    this.resetCachedBindings();
  }

  private void freeDebugCallback() {
    if(this.debugCallback != null) {
      if(this.debugEnabled) {
        try {
          glDebugMessageCallback(null, 0L);
        } catch(final IllegalStateException e) {
          LOGGER.debug("Skipping glDebugMessageCallback clear: no active OpenGL context", e);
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
  protected void glSetLineWidth(final float width) {
    // glLineWidth has been removed on M3 macs
    if(!Version.isMac()) {
      glLineWidth(width);
    }
  }

  @Override
  protected void glBindVao(final int vao) {
    glBindVertexArray(vao);
  }

  @Override
  public Mesh makeMesh(final String name, final VertexOrder vertexOrder, final float[] vertexData, final int[] indices) {
    return new GlMesh(name, vertexOrder, vertexData, indices, false, false, null, BufferUsage.STATIC);
  }

  @Override
  public Mesh makeMesh(final String name, final VertexOrder vertexOrder, final float[] vertexData, final int[] indices, final boolean textured, final boolean translucent, @Nullable final Translucency translucencyMode, final BufferUsage bufferUsage) {
    return new GlMesh(name, vertexOrder, vertexData, indices, textured, translucent, translucencyMode, bufferUsage);
  }

  @Override
  public Mesh makeMesh(final String name, final VertexOrder vertexOrder, final float[] vertexData, final int vertexCount) {
    return new GlMesh(name, vertexOrder, vertexData, vertexCount, false, false, null, BufferUsage.STATIC);
  }

  @Override
  public Mesh makeMesh(final String name, final VertexOrder vertexOrder, final float[] vertexData, final int vertexCount, final boolean textured, final boolean translucent, @Nullable final Translucency translucencyMode, final BufferUsage bufferUsage) {
    return new GlMesh(name, vertexOrder, vertexData, vertexCount, textured, translucent, translucencyMode, bufferUsage);
  }

  @Override
  public Texture makeTexture(@Nullable final Buffer buffer, final String name, final int w, final int h, final TextureInternalFormat internalFormat, final TextureDataFormat dataFormat, final TextureDataType dataType, final boolean minFilter, final boolean magFilter, final boolean wrapS, final boolean wrapT) {
    return new GlTexture(buffer, name, w, h, internalFormat, dataFormat, dataType, minFilter, magFilter, wrapS, wrapT, false, 1.0f);
  }

  @Override
  public Texture makeTexture(@Nullable final Buffer buffer, final String name, final int w, final int h, final TextureInternalFormat internalFormat, final TextureDataFormat dataFormat, final TextureDataType dataType, final boolean minFilter, final boolean magFilter, final boolean wrapS, final boolean wrapT, final boolean generateMipmaps, final float maxAnisotropy) {
    return new GlTexture(buffer, name, w, h, internalFormat, dataFormat, dataType, minFilter, magFilter, wrapS, wrapT, generateMipmaps, maxAnisotropy);
  }

  @Override
  public Texture makeCompressedTexture(final CompressedTextureLoader.CompressedTexture compressed, final String name, final boolean minFilter, final boolean magFilter, final boolean wrapS, final boolean wrapT, final float maxAnisotropy) {
    return new GlTexture(compressed, name, minFilter, magFilter, wrapS, wrapT, maxAnisotropy, this);
  }

  @Override
  public Texture makeR16uiTexture(final String name, final int w, final int h) {
    return new GlTexture(name, w, h);
  }

  @Override
  public boolean beginCopyToTexture(final Texture target, final int[] savedState) {
    if(!(target instanceof final GlTexture glTarget) || glTarget.isCompressed()) {
      return false;
    }

    savedState[0] = glGetInteger(GL_FRAMEBUFFER_BINDING);
    glGetIntegerv(GL_VIEWPORT, this.viewportScratch);
    savedState[1] = this.viewportScratch[0];
    savedState[2] = this.viewportScratch[1];
    savedState[3] = this.viewportScratch[2];
    savedState[4] = this.viewportScratch[3];

    if(this.copyFbo == 0) {
      this.copyFbo = glGenFramebuffers();
      glBindFramebuffer(GL_FRAMEBUFFER, this.copyFbo);
      if(this.debugEnabled) {
        glObjectLabel(GL_FRAMEBUFFER, this.copyFbo, "Persistent texture copy FBO");
      }
    } else {
      glBindFramebuffer(GL_FRAMEBUFFER, this.copyFbo);
    }

    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, glTarget.id, 0);
    if(this.debugEnabled) {
      final int status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
      if(status != GL_FRAMEBUFFER_COMPLETE) {
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, 0, 0);
        glBindFramebuffer(GL_FRAMEBUFFER, savedState[0]);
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
    glBindFramebuffer(GL_FRAMEBUFFER, savedState[0]);
    glViewport(savedState[1], savedState[2], savedState[3], savedState[4]);
  }

  @Override
  public FrameBuffer makeFrameBuffer(final String name, final FrameBufferAttachment[] attachments) {
    return new GlFrameBuffer(name, attachments);
  }

  @Override
  public <Options extends ShaderOptions> Shader<Options> makeShader(final String name, final Path vert, final Path frag, final Function<Shader<Options>, Supplier<Options>> options) throws IOException {
    return new GlShader<>(name, vert, frag, options);
  }

  @Override
  public <Options extends ShaderOptions> Shader<Options> makeShader(final String name, final Path vert, final Path geom, final Path frag, final Function<Shader<Options>, Supplier<Options>> options) throws IOException {
    return new GlShader<>(name, vert, geom, frag, options);
  }

  @Override
  public ShaderUniformBuffer makeUniformBuffer(final long size, final int binding) {
    return new GlShaderUniformBuffer(size, binding);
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
    glViewport(x, y, w, h);
  }

  @Override
  public void unbindFramebuffer() {
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
  }

  @Override
  public void unbindTexture() {
    GlTexture.unbind();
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
    if(this.wireframeEnabled != enable) {
      glPolygonMode(GL_FRONT_AND_BACK, enable ? GL_LINE : GL_FILL);
      this.wireframeEnabled = enable;
    }
  }
}
