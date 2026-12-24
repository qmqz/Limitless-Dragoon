package legend.game.android;

import android.opengl.GLES30;
import legend.core.renderer.ShaderManager;
import legend.core.renderer.ShaderStage;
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
      GLES30.glAttachShader(program, shader);
      return;
    }
    final int copy = glCreateShader(STAGE_TYPES.get(shader));
    glShaderSource(copy, glGetShaderSource(shader));
    glCompileShader(copy);
    GLES30.glAttachShader(program, copy);
    glDeleteShader(copy); // Released with the program
  }

  // ---- shaders and programs ----
  public static int glCreateShader(final int type) { return GLES30.glCreateShader(type); }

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
    GLES30.glShaderSource(shader, patch.apply(ShaderManager.transpileShader(source, stage, null)));
  }

  public static void glCompileShader(final int shader) { GLES30.glCompileShader(shader); }

  public static void glDeleteShader(final int shader) {
    SOURCES.remove(shader);
    GLES30.glDeleteShader(shader);
  }

  public static int glGetShaderi(final int shader, final int name) {
    if(shader < 0) {
      return STAGE_TYPES.get(shader);
    }
    final int[] out = INTS.get();
    GLES30.glGetShaderiv(shader, name, out, 0);
    return out[0];
  }

  public static String glGetShaderInfoLog(final int shader) { return GLES30.glGetShaderInfoLog(shader); }
  public static int glCreateProgram() { return GLES30.glCreateProgram(); }
  public static void glLinkProgram(final int program) { GLES30.glLinkProgram(program); }
  public static int glGetError() { return GLES30.glGetError(); }
  public static void glUseProgram(final int program) { GLES30.glUseProgram(program); }
  public static void glDeleteProgram(final int program) { GLES30.glDeleteProgram(program); }
  public static String glGetProgramInfoLog(final int program) { return GLES30.glGetProgramInfoLog(program); }

  public static int glGetProgrami(final int program, final int name) {
    if(name == GL_ATTACHED_SHADERS) {
      return stages(program).size();
    }
    final int[] out = INTS.get();
    GLES30.glGetProgramiv(program, name, out, 0);
    return out[0];
  }

  public static int glGetUniformLocation(final int program, final String name) { return GLES30.glGetUniformLocation(program, name); }
  public static int glGetUniformBlockIndex(final int program, final String name) { return GLES30.glGetUniformBlockIndex(program, name); }
  public static String glGetActiveUniformBlockName(final int program, final int index) { return GLES30.glGetActiveUniformBlockName(program, index); }
  public static void glUniformBlockBinding(final int program, final int index, final int binding) { GLES30.glUniformBlockBinding(program, index, binding); }

  public static int glGetActiveUniformBlocki(final int program, final int index, final int name) {
    final int[] out = INTS.get();
    GLES30.glGetActiveUniformBlockiv(program, index, name, out, 0);
    return out[0];
  }

  public static float glGetUniformf(final int program, final int location) {
    final float[] out = FLOATS.get();
    GLES30.glGetUniformfv(program, location, out, 0);
    return out[0];
  }

  public static void glGetUniformfv(final int program, final int location, final float[] out) { GLES30.glGetUniformfv(program, location, out, 0); }

  public static int glGetUniformi(final int program, final int location) {
    final int[] out = INTS.get();
    GLES30.glGetUniformiv(program, location, out, 0);
    return out[0];
  }

  public static void glUniform1f(final int location, final float a) { GLES30.glUniform1f(location, a); }
  public static void glUniform1i(final int location, final int a) { GLES30.glUniform1i(location, a); }
  public static void glUniform2i(final int location, final int a, final int b) { GLES30.glUniform2i(location, a, b); }
  public static void glUniform2f(final int location, final float a, final float b) { GLES30.glUniform2f(location, a, b); }
  public static void glUniform3f(final int location, final float a, final float b, final float c) { GLES30.glUniform3f(location, a, b, c); }
  public static void glUniform3fv(final int location, final float[] values) { GLES30.glUniform3fv(location, values.length / 3, values, 0); }
  public static void glUniform4f(final int location, final float a, final float b, final float c, final float d) { GLES30.glUniform4f(location, a, b, c, d); }
  public static void glUniform1iv(final int location, final int[] values) { GLES30.glUniform1iv(location, values.length, values, 0); }
  public static void glUniform4iv(final int location, final int[] values) { GLES30.glUniform4iv(location, values.length / 4, values, 0); }
  public static void glUniformMatrix4fv(final int location, final boolean transpose, final float[] values) { GLES30.glUniformMatrix4fv(location, values.length / 16, transpose, values, 0); }

  // ---- state ----
  public static int glGetInteger(final int name) {
    final int[] out = INTS.get();
    GLES30.glGetIntegerv(name, out, 0);
    return out[0];
  }

  public static void glGetIntegerv(final int name, final int[] out) { GLES30.glGetIntegerv(name, out, 0); }
  public static boolean glGetBoolean(final int name) { return glGetInteger(name) != 0; }

  public static float glGetFloat(final int name) {
    final float[] out = FLOATS.get();
    GLES30.glGetFloatv(name, out, 0);
    return out[0];
  }

  public static boolean glIsEnabled(final int name) { return GLES30.glIsEnabled(name); }
  public static void glEnable(final int name) { GLES30.glEnable(name); }
  public static void glDisable(final int name) { GLES30.glDisable(name); }
  public static void glDepthFunc(final int function) { GLES30.glDepthFunc(function); }
  public static void glDepthMask(final boolean write) { GLES30.glDepthMask(write); }
  public static void glFrontFace(final int mode) { GLES30.glFrontFace(mode); }
  public static void glViewport(final int x, final int y, final int w, final int h) { GLES30.glViewport(x, y, w, h); }
  public static void glClearBufferfv(final int buffer, final int index, final float[] value) { GLES30.glClearBufferfv(buffer, index, value, 0); }
  public static void glBlendEquation(final int mode) { GLES30.glBlendEquation(mode); }
  public static void glBlendEquationSeparate(final int modeRGB, final int modeAlpha) { GLES30.glBlendEquationSeparate(modeRGB, modeAlpha); }
  public static void glDrawArrays(final int mode, final int first, final int count) { GLES30.glDrawArrays(mode, first, count); }
  public static int glGenVertexArrays() {
    final int[] out = INTS.get();
    GLES30.glGenVertexArrays(1, out, 0);
    return out[0];
  }
  public static void glDeleteVertexArrays(final int array) { GLES30.glDeleteVertexArrays(1, new int[] {array}, 0); }
  public static void glBindVertexArray(final int array) { GLES30.glBindVertexArray(array); }

  // ---- textures and framebuffers ----
  public static void glActiveTexture(final int unit) { GLES30.glActiveTexture(unit); }
  public static void glBindTexture(final int target, final int texture) { GLES30.glBindTexture(target, texture); }
  public static void glTexParameteri(final int target, final int name, final int value) { GLES30.glTexParameteri(target, name, value); }
  public static void glTexParameterf(final int target, final int name, final float value) { GLES30.glTexParameterf(target, name, value); }
  /** Uploads one channel to the bound texture, which reads as grey */
  public static void glTexBrightness(final int w, final int h, final ByteBuffer pixels, final boolean repeat) {
    GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1);
    GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R8, w, h, 0, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, pixels);
    GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4);
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_SWIZZLE_G, GLES30.GL_RED);
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_SWIZZLE_B, GLES30.GL_RED);
    if(repeat) {
      GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT);
      GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT);
    }
  }

  public static void glGenerateMipmap(final int target) { GLES30.glGenerateMipmap(target); }

  public static void glTexImage2D(final int target, final int level, final int internal, final int w, final int h, final int border, final int format, final int type, final long none) {
    GLES30.glTexImage2D(target, level, internal, w, h, border, format, type, null);
  }

  public static boolean anisotropic() {
    final String extensions = GLES30.glGetString(GLES30.GL_EXTENSIONS);
    return extensions != null && extensions.contains("GL_EXT_texture_filter_anisotropic");
  }

  public static int glGenTextures() {
    final int[] out = INTS.get();
    GLES30.glGenTextures(1, out, 0);
    return out[0];
  }

  public static void glDeleteTextures(final int texture) { GLES30.glDeleteTextures(1, new int[] {texture}, 0); }

  public static int glGenRenderbuffers() {
    final int[] out = INTS.get();
    GLES30.glGenRenderbuffers(1, out, 0);
    return out[0];
  }

  public static void glDeleteRenderbuffers(final int buffer) { GLES30.glDeleteRenderbuffers(1, new int[] {buffer}, 0); }
  public static void glBindRenderbuffer(final int target, final int buffer) { GLES30.glBindRenderbuffer(target, buffer); }
  public static void glRenderbufferStorage(final int target, final int format, final int w, final int h) { GLES30.glRenderbufferStorage(target, format, w, h); }

  public static int glGenFramebuffers() {
    final int[] out = INTS.get();
    GLES30.glGenFramebuffers(1, out, 0);
    return out[0];
  }

  public static void glDeleteFramebuffers(final int buffer) { GLES30.glDeleteFramebuffers(1, new int[] {buffer}, 0); }
  public static void glBindFramebuffer(final int target, final int buffer) { GLES30.glBindFramebuffer(target, buffer); }
  public static void glFramebufferTexture2D(final int target, final int attachment, final int textureTarget, final int texture, final int level) { GLES30.glFramebufferTexture2D(target, attachment, textureTarget, texture, level); }
  public static void glFramebufferRenderbuffer(final int target, final int attachment, final int bufferTarget, final int buffer) { GLES30.glFramebufferRenderbuffer(target, attachment, bufferTarget, buffer); }
  public static int glCheckFramebufferStatus(final int target) { return GLES30.glCheckFramebufferStatus(target); }
}
