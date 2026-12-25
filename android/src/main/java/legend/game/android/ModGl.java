package legend.game.android;

import legend.core.GameEngine;
import legend.core.renderer.GlCommonBase;
import legend.core.renderer.RenderEngine;
import legend.core.renderer.ShaderManager;
import legend.core.renderer.ShaderStage;
import legend.core.renderer.ShaderType;
import legend.core.renderer.opengles.GlesShader;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * The desktop GL calls made by the bundled water and arena mods, on GLES. The
 * staged sources import this in place of LWJGL's GL classes.
 * <p>
 * Shader sources stay in the desktop dialect here. glShaderSource looks up the
 * version converted at build time (tools/capture records what the mods compile).
 */
public final class ModGl {
  private ModGl() { }

  public static final int GL_ACTIVE_TEXTURE = 0x84E0;
  public static final int GL_ACTIVE_UNIFORM_BLOCKS = 0x8A36;
  public static final int GL_ATTACHED_SHADERS = 0x8B85;
  public static final int GL_BLEND = 0x0BE2;
  public static final int GL_BLEND_EQUATION_RGB = 0x8009;
  public static final int GL_CCW = 0x0901;
  public static final int GL_CLAMP_TO_EDGE = 0x812F;
  public static final int GL_COLOR = 0x1800;
  public static final int GL_COLOR_ATTACHMENT0 = 0x8CE0;
  public static final int GL_COMPILE_STATUS = 0x8B81;
  public static final int GL_CULL_FACE = 0x0B44;
  public static final int GL_CURRENT_PROGRAM = 0x8B8D;
  public static final int GL_CW = 0x0900;
  public static final int GL_DEPTH = 0x1801;
  public static final int GL_DEPTH_ATTACHMENT = 0x8D00;
  public static final int GL_DEPTH_COMPONENT24 = 0x81A6;
  public static final int GL_DEPTH_FUNC = 0x0B74;
  public static final int GL_DEPTH_TEST = 0x0B71;
  public static final int GL_DEPTH_WRITEMASK = 0x0B72;
  public static final int GL_DRAW_FRAMEBUFFER = 0x8CA9;
  public static final int GL_DRAW_FRAMEBUFFER_BINDING = 0x8CA6;
  public static final int GL_FALSE = 0;
  public static final int GL_FRAGMENT_SHADER = 0x8B30;
  public static final int GL_FRAMEBUFFER_COMPLETE = 0x8CD5;
  public static final int GL_FRONT_FACE = 0x0B46;
  public static final int GL_FUNC_ADD = 0x8006;
  public static final int GL_FUNC_REVERSE_SUBTRACT = 0x800B;
  public static final int GL_GEOMETRY_SHADER = 0x8DD9;
  public static final int GL_INVALID_INDEX = -1;
  public static final int GL_LESS = 0x0201;
  public static final int GL_LINEAR = 0x2601;
  public static final int GL_LINK_STATUS = 0x8B82;
  public static final int GL_RENDERBUFFER = 0x8D41;
  public static final int GL_RENDERBUFFER_BINDING = 0x8CA7;
  public static final int GL_RGBA = 0x1908;
  public static final int GL_RGBA8 = 0x8058;
  public static final int GL_SCISSOR_TEST = 0x0C11;
  public static final int GL_SHADER_TYPE = 0x8B4F;
  public static final int GL_TEXTURE0 = 0x84C0;
  public static final int GL_TEXTURE_2D = 0x0DE1;
  public static final int GL_TEXTURE_BINDING_2D = 0x8069;
  public static final int GL_TEXTURE_MAG_FILTER = 0x2800;
  public static final int GL_TEXTURE_MIN_FILTER = 0x2801;
  public static final int GL_TEXTURE_WRAP_S = 0x2802;
  public static final int GL_TEXTURE_WRAP_T = 0x2803;
  public static final int GL_TRIANGLES = 0x0004;
  public static final int GL_UNIFORM_BLOCK_BINDING = 0x8A3F;
  public static final int GL_UNSIGNED_BYTE = 0x1401;
  public static final int GL_VERTEX_ARRAY_BINDING = 0x85B5;
  public static final int GL_VERTEX_SHADER = 0x8B31;
  public static final int GL_VIEWPORT = 0x0BA2;

  private static final int GL_EXTENSIONS = 0x1F03;
  private static final int GL_R8 = 0x8229;
  private static final int GL_RED = 0x1903;
  private static final int GL_REPEAT = 0x2901;
  private static final int GL_TEXTURE_SWIZZLE_G = 0x8E43;
  private static final int GL_TEXTURE_SWIZZLE_B = 0x8E44;
  private static final int GL_UNPACK_ALIGNMENT = 0x0CF5;

  private static final ThreadLocal<int[]> INTS = ThreadLocal.withInitial(() -> new int[1]);
  private static final ThreadLocal<float[]> FLOATS = ThreadLocal.withInitial(() -> new float[16]);

  // ---- the engine's own stages ----
  // Programs come from ShaderBinaryCache without attached shaders, so the
  // engine's stages are identified by file. They get negative names.
  private static final Map<Integer, Path> STAGES = new HashMap<>();
  private static final Map<Integer, Integer> STAGE_TYPES = new HashMap<>();
  private static final Map<Integer, String> SOURCES = new HashMap<>();
  private static Field programField;
  private static Field stagesField;

  @SuppressWarnings("unchecked")
  private static Map<Path, ShaderStage> stages(final int program) {
    try {
      if(programField == null) {
        programField = GlesShader.class.getDeclaredField("shader");
        programField.setAccessible(true);
        stagesField = GlesShader.class.getDeclaredField("stages");
        stagesField.setAccessible(true);
      }
      for(final var type : new legend.core.renderer.ShaderType<?>[] {legend.core.renderer.RenderEngine.TMD_SHADER, legend.core.renderer.RenderEngine.BATTLE_TMD_SHADER, legend.core.renderer.RenderEngine.STANDARD_SHADER}) {
        final Object shader = ShaderManager.getShader(type);
        if(shader instanceof GlesShader<?> && programField.getInt(shader) == program) {
          return (Map<Path, ShaderStage>)stagesField.get(shader);
        }
      }
    } catch(final ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
    return Map.of();
  }

  public static void glGetAttachedShaders(final int program, final int[] count, final int[] shaders) {
    int i = 0;
    for(final var stage : stages(program).entrySet()) {
      final int type = switch(stage.getValue()) {
        case VERTEX -> GL_VERTEX_SHADER;
        case GEOMETRY -> GL_GEOMETRY_SHADER;
        case FRAGMENT -> GL_FRAGMENT_SHADER;
      };
      int name = -1 - STAGES.size();
      for(final var known : STAGES.entrySet()) {
        if(known.getValue().equals(stage.getKey()) && STAGE_TYPES.get(known.getKey()) == type) {
          name = known.getKey();
        }
      }
      STAGES.put(name, stage.getKey());
      STAGE_TYPES.put(name, type);
      if(i < shaders.length) {
        shaders[i++] = name;
      }
    }
    if(count != null && count.length > 0) {
      count[0] = i;
    }
  }

  public static String glGetShaderSource(final int shader) {
    if(shader < 0) {
      try {
        return Files.readString(STAGES.get(shader));
      } catch(final IOException e) {
        throw new UncheckedIOException(e);
      }
    }
    return SOURCES.getOrDefault(shader, "");
  }

  public static void glAttachShader(final int program, final int shader) {
    if(shader >= 0) {
      GlNative.glAttachShader(program, shader);
      return;
    }
    final int copy = glCreateShader(STAGE_TYPES.get(shader));
    glShaderSource(copy, glGetShaderSource(shader));
    glCompileShader(copy);
    GlNative.glAttachShader(program, copy);
    glDeleteShader(copy); // Released with the program
  }

  // ---- shaders and programs ----
  public static int glCreateShader(final int type) { return GlNative.glCreateShader(type); }

  public static void glShaderSource(final int shader, final String source) {
    glShaderSource(shader, source, code -> code);
  }

  /** @param patch changes the converted source, for values that are only known on the phone */
  public static void glShaderSource(final int shader, final String source, final UnaryOperator<String> patch) {
    final ShaderStage stage = switch(glGetShaderi(shader, GL_SHADER_TYPE)) {
      case GL_VERTEX_SHADER -> ShaderStage.VERTEX;
      case GL_GEOMETRY_SHADER -> ShaderStage.GEOMETRY;
      default -> ShaderStage.FRAGMENT;
    };
    SOURCES.put(shader, source);
    GlNative.glShaderSource(shader, patch.apply(ShaderManager.transpileShader(source, stage, null)));
  }

  public static void glCompileShader(final int shader) { GlNative.glCompileShader(shader); }

  public static void glDeleteShader(final int shader) {
    SOURCES.remove(shader);
    GlNative.glDeleteShader(shader);
  }

  public static int glGetShaderi(final int shader, final int name) {
    if(shader < 0) {
      return STAGE_TYPES.get(shader);
    }
    final int[] out = INTS.get();
    GlNative.glGetShaderivA(shader, name, out, 0);
    return out[0];
  }

  public static String glGetShaderInfoLog(final int shader) { return GlNative.glGetShaderInfoLog(shader); }
  public static int glCreateProgram() { return GlNative.glCreateProgram(); }
  public static void glLinkProgram(final int program) { GlNative.glLinkProgram(program); }
  public static int glGetError() { return GlNative.glGetError(); }
  private static final ShaderType<?>[] CORE_SHADERS = {
    RenderEngine.TMD_SHADER,
    RenderEngine.BATTLE_TMD_SHADER,
    RenderEngine.STANDARD_SHADER,
  };
  private static int lastQueriedProgram = -1;
  private static GlesShader<?> lastQueriedShader;

  private static GlesShader<?> findCoreShader(final int program) {
    if(program <= 0) {
      return null;
    }
    if(program == lastQueriedProgram && lastQueriedShader != null && lastQueriedShader.programId() == program) {
      return lastQueriedShader;
    }
    for(final ShaderType<?> type : CORE_SHADERS) {
      final Object shader = ShaderManager.getShader(type);
      if(shader instanceof final GlesShader<?> gles && gles.programId() == program) {
        lastQueriedProgram = program;
        lastQueriedShader = gles;
        return gles;
      }
    }
    return null;
  }

  public static void glUseProgram(final int program) {
    if(GameEngine.RENDERER != null && GameEngine.RENDERER.api() instanceof final GlCommonBase base) {
      base.setActiveProgramId(program);
    }
    GlNative.glUseProgram(program);
  }
  public static void glDeleteProgram(final int program) {
    if(GameEngine.RENDERER != null && GameEngine.RENDERER.api() instanceof final GlCommonBase base) {
      base.invalidateProgram(program);
    }
    GlNative.glDeleteProgram(program);
  }
  public static String glGetProgramInfoLog(final int program) { return GlNative.glGetProgramInfoLog(program); }

  public static int glGetProgrami(final int program, final int name) {
    if(name == GL_ATTACHED_SHADERS) {
      return stages(program).size();
    }
    final int[] out = INTS.get();
    GlNative.glGetProgramivA(program, name, out, 0);
    return out[0];
  }

  public static int glGetUniformLocation(final int program, final String name) { return GlNative.glGetUniformLocation(program, name); }
  public static int glGetUniformBlockIndex(final int program, final String name) { return GlNative.glGetUniformBlockIndex(program, name); }
  public static String glGetActiveUniformBlockName(final int program, final int index) { return GlNative.glGetActiveUniformBlockName(program, index); }
  public static void glUniformBlockBinding(final int program, final int index, final int binding) { GlNative.glUniformBlockBinding(program, index, binding); }

  public static int glGetActiveUniformBlocki(final int program, final int index, final int name) {
    final int[] out = INTS.get();
    GlNative.glGetActiveUniformBlockivA(program, index, name, out, 0);
    return out[0];
  }

  public static float glGetUniformf(final int program, final int location) {
    final float[] out = FLOATS.get();
    final GlesShader<?> gles = findCoreShader(program);
    if(gles != null && gles.getCachedUniformFloat(location, out)) {
      return out[0];
    }
    GlNative.glGetUniformfvA(program, location, out, 0);
    return out[0];
  }

  public static void glGetUniformfv(final int program, final int location, final float[] out) {
    final GlesShader<?> gles = findCoreShader(program);
    if(gles != null && gles.getCachedUniformVec(location, out)) {
      return;
    }
    GlNative.glGetUniformfvA(program, location, out, 0);
  }

  public static int glGetUniformi(final int program, final int location) {
    final int[] out = INTS.get();
    final GlesShader<?> gles = findCoreShader(program);
    if(gles != null && gles.getCachedUniformInt(location, out)) {
      return out[0];
    }
    GlNative.glGetUniformivA(program, location, out, 0);
    return out[0];
  }

  public static void glUniform1f(final int location, final float a) { GlNative.glUniform1f(location, a); }
  public static void glUniform1i(final int location, final int a) { GlNative.glUniform1i(location, a); }
  public static void glUniform2i(final int location, final int a, final int b) { GlNative.glUniform2i(location, a, b); }
  public static void glUniform2f(final int location, final float a, final float b) { GlNative.glUniform2f(location, a, b); }
  public static void glUniform3f(final int location, final float a, final float b, final float c) { GlNative.glUniform3f(location, a, b, c); }
  public static void glUniform3fv(final int location, final float[] values) { GlNative.glUniform3fvA(location, values.length / 3, values, 0); }
  public static void glUniform4f(final int location, final float a, final float b, final float c, final float d) { GlNative.glUniform4f(location, a, b, c, d); }
  public static void glUniform1iv(final int location, final int[] values) { GlNative.glUniform1ivA(location, values.length, values, 0); }
  public static void glUniform4iv(final int location, final int[] values) { GlNative.glUniform4ivA(location, values.length / 4, values, 0); }
  public static void glUniformMatrix4fv(final int location, final boolean transpose, final float[] values) { GlNative.glUniformMatrix4fvA(location, values.length / 16, transpose, values, 0); }

  // ---- state ----
  public static int glGetInteger(final int name) {
    if(name == GL_CURRENT_PROGRAM && GameEngine.RENDERER != null && GameEngine.RENDERER.api() instanceof final GlCommonBase base) {
      final int cached = base.getActiveProgramId();
      if(cached > 0) {
        return cached;
      }
    }
    final int[] out = INTS.get();
    GlNative.glGetIntegervA(name, out, 0);
    return out[0];
  }

  public static void glGetIntegerv(final int name, final int[] out) { GlNative.glGetIntegervA(name, out, 0); }
  public static boolean glGetBoolean(final int name) { return glGetInteger(name) != 0; }

  public static float glGetFloat(final int name) {
    final float[] out = FLOATS.get();
    GlNative.glGetFloatvA(name, out, 0);
    return out[0];
  }

  public static boolean glIsEnabled(final int name) { return GlNative.glIsEnabled(name) != 0; }
  public static void glEnable(final int name) { GlNative.glEnable(name); }
  public static void glDisable(final int name) { GlNative.glDisable(name); }
  public static void glDepthFunc(final int function) { GlNative.glDepthFunc(function); }
  public static void glDepthMask(final boolean write) { GlNative.glDepthMask(write); }
  public static void glFrontFace(final int mode) { GlNative.glFrontFace(mode); }
  public static void glViewport(final int x, final int y, final int w, final int h) { GlNative.glViewport(x, y, w, h); }
  public static void glClearBufferfv(final int buffer, final int index, final float[] value) { GlNative.glClearBufferfvA(buffer, index, value, 0); }
  public static void glBlendEquation(final int mode) { GlNative.glBlendEquation(mode); }
  public static void glBlendEquationSeparate(final int modeRGB, final int modeAlpha) { GlNative.glBlendEquationSeparate(modeRGB, modeAlpha); }
  public static void glDrawArrays(final int mode, final int first, final int count) { GlNative.glDrawArrays(mode, first, count); }
  public static int glGenVertexArrays() {
    final int[] out = INTS.get();
    GlNative.glGenVertexArraysA(1, out, 0);
    return out[0];
  }
  public static void glDeleteVertexArrays(final int array) { GlNative.glDeleteVertexArraysA(1, new int[] {array}, 0); }
  public static void glBindVertexArray(final int array) { GlNative.glBindVertexArray(array); }

  // ---- textures and framebuffers ----
  public static void glActiveTexture(final int unit) { GlNative.glActiveTexture(unit); }
  public static void glBindTexture(final int target, final int texture) { GlNative.glBindTexture(target, texture); }
  public static void glTexParameteri(final int target, final int name, final int value) { GlNative.glTexParameteri(target, name, value); }
  public static void glTexParameterf(final int target, final int name, final float value) { GlNative.glTexParameterf(target, name, value); }
  /** Uploads one channel to the bound texture, which reads as grey */
  public static void glTexBrightness(final int w, final int h, final ByteBuffer pixels, final boolean repeat) {
    GlNative.glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
    GlNative.glTexImage2D(GL_TEXTURE_2D, 0, GL_R8, w, h, 0, GL_RED, GL_UNSIGNED_BYTE, pixels, pixels != null ? pixels.position() : 0);
    GlNative.glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
    GlNative.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_SWIZZLE_G, GL_RED);
    GlNative.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_SWIZZLE_B, GL_RED);
    if(repeat) {
      GlNative.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT);
      GlNative.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_REPEAT);
    }
  }

  public static void glGenerateMipmap(final int target) { GlNative.glGenerateMipmap(target); }

  public static void glTexImage2D(final int target, final int level, final int internal, final int w, final int h, final int border, final int format, final int type, final long none) {
    GlNative.glTexImage2D(target, level, internal, w, h, border, format, type, null, 0);
  }

  public static boolean anisotropic() {
    final String extensions = GlNative.glGetString(GL_EXTENSIONS);
    return extensions != null && extensions.contains("GL_EXT_texture_filter_anisotropic");
  }

  public static int glGenTextures() {
    final int[] out = INTS.get();
    GlNative.glGenTexturesA(1, out, 0);
    return out[0];
  }

  public static void glDeleteTextures(final int texture) { GlNative.glDeleteTexturesA(1, new int[] {texture}, 0); }

  public static int glGenRenderbuffers() {
    final int[] out = INTS.get();
    GlNative.glGenRenderbuffersA(1, out, 0);
    return out[0];
  }

  public static void glDeleteRenderbuffers(final int buffer) { GlNative.glDeleteRenderbuffersA(1, new int[] {buffer}, 0); }
  public static void glBindRenderbuffer(final int target, final int buffer) { GlNative.glBindRenderbuffer(target, buffer); }
  public static void glRenderbufferStorage(final int target, final int format, final int w, final int h) { GlNative.glRenderbufferStorage(target, format, w, h); }

  public static int glGenFramebuffers() {
    final int[] out = INTS.get();
    GlNative.glGenFramebuffersA(1, out, 0);
    return out[0];
  }

  public static void glDeleteFramebuffers(final int buffer) { GlNative.glDeleteFramebuffersA(1, new int[] {buffer}, 0); }
  public static void glBindFramebuffer(final int target, final int buffer) { GlNative.glBindFramebuffer(target, buffer); }
  public static void glFramebufferTexture2D(final int target, final int attachment, final int textureTarget, final int texture, final int level) { GlNative.glFramebufferTexture2D(target, attachment, textureTarget, texture, level); }
  public static void glFramebufferRenderbuffer(final int target, final int attachment, final int bufferTarget, final int buffer) { GlNative.glFramebufferRenderbuffer(target, attachment, bufferTarget, buffer); }
  public static int glCheckFramebufferStatus(final int target) { return GlNative.glCheckFramebufferStatus(target); }
}
