package legend.game.android;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * Build-time stand-in for the app's ModGl (same calls). It draws nothing and
 * records every shader the mods compile, so ShaderTranspiler can convert them.
 */
public final class ModGl {
  private ModGl() { }

  public static Path out;
  /** Base name of the engine shader files the current program came from */
  public static String fragment, vertex;
  /** Whether the simulated engine program includes a geometry shader stage */
  public static boolean geometry = true;
  private static final String[] EXTENSIONS = {"vsh", "gsh", "fsh"};
  private static final Map<Integer, Integer> TYPES = new HashMap<>();
  private static int next = 100;
  public static int captured;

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

  private static int stage(final int type) {
    return type == GL_VERTEX_SHADER ? 0 : type == GL_GEOMETRY_SHADER ? 1 : 2;
  }

  private static String file(final int stage) {
    return (stage == 0 ? vertex : stage == 1 ? "tmd" : fragment) + '.' + EXTENSIONS[stage];
  }

  public static void glGetAttachedShaders(final int program, final int[] count, final int[] shaders) {
    final int[] ids = geometry ? new int[] {-1, -2, -3} : new int[] {-1, -3};
    for(int i = 0; i < shaders.length && i < ids.length; i++) {
      shaders[i] = ids[i];
    }
  }

  public static String glGetShaderSource(final int shader) {
    try {
      return Files.readString(Path.of("gfx/shaders", file(-1 - shader)));
    } catch(final IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  public static int glCreateShader(final int type) {
    TYPES.put(++next, type);
    return next;
  }

  public static void glShaderSource(final int shader, final String source, final UnaryOperator<String> patch) {
    glShaderSource(shader, source);
  }

  public static void glShaderSource(final int shader, final String source) {
    final int stage = stage(TYPES.get(shader));
    try {
      Files.write(out.resolve(captured++ + "@" + file(stage)), source.getBytes(StandardCharsets.UTF_8));
    } catch(final IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  public static int glGetShaderi(final int shader, final int name) {
    return name == GL_SHADER_TYPE ? new int[] {GL_VERTEX_SHADER, GL_GEOMETRY_SHADER, GL_FRAGMENT_SHADER}[-1 - shader] : 1;
  }

  public static int glGetProgrami(final int program, final int name) {
    return name == GL_ATTACHED_SHADERS ? (geometry ? 3 : 2) : name == GL_ACTIVE_UNIFORM_BLOCKS ? 0 : 1;
  }

  public static int glCreateProgram() { return ++next; }
  public static int glGetUniformBlockIndex(final int program, final String name) { return 0; }
  public static int glGetUniformLocation(final int program, final String name) { return 0; }
  public static void glAttachShader(final int program, final int shader) { }
  public static void glCompileShader(final int shader) { }
  public static void glDeleteShader(final int shader) { }
  public static String glGetShaderInfoLog(final int shader) { return ""; }
  public static void glLinkProgram(final int program) { }
  public static int glGetError() { return 0; }
  public static void glUseProgram(final int program) { }
  public static void glDeleteProgram(final int program) { }
  public static String glGetProgramInfoLog(final int program) { return ""; }
  public static String glGetActiveUniformBlockName(final int program, final int index) { return ""; }
  public static void glUniformBlockBinding(final int program, final int index, final int binding) { }
  public static int glGetActiveUniformBlocki(final int program, final int index, final int name) { return 0; }
  public static float glGetUniformf(final int program, final int location) { return 0; }
  public static void glGetUniformfv(final int program, final int location, final float[] out) { }
  public static int glGetUniformi(final int program, final int location) { return 0; }
  public static void glUniform1f(final int location, final float a) { }
  public static void glUniform1i(final int location, final int a) { }
  public static void glUniform2i(final int location, final int a, final int b) { }
  public static void glUniform2f(final int location, final float a, final float b) { }
  public static void glUniform3f(final int location, final float a, final float b, final float c) { }
  public static void glUniform3fv(final int location, final float[] values) { }
  public static void glUniform4f(final int location, final float a, final float b, final float c, final float d) { }
  public static void glBlendEquation(final int mode) { }
  public static void glBlendEquationSeparate(final int modeRGB, final int modeAlpha) { }
  public static void glDrawArrays(final int mode, final int first, final int count) { }
  public static int glGenVertexArrays() { return 0; }
  public static void glDeleteVertexArrays(final int array) { }
  public static void glUniform1iv(final int location, final int[] values) { }
  public static void glUniform4iv(final int location, final int[] values) { }
  public static void glUniformMatrix4fv(final int location, final boolean transpose, final float[] values) { }
  public static int glGetInteger(final int name) { return 0; }
  public static void glGetIntegerv(final int name, final int[] out) { }
  public static boolean glGetBoolean(final int name) { return false; }
  public static float glGetFloat(final int name) { return 0; }
  public static boolean glIsEnabled(final int name) { return false; }
  public static void glEnable(final int name) { }
  public static void glDisable(final int name) { }
  public static void glDepthFunc(final int function) { }
  public static void glDepthMask(final boolean write) { }
  public static void glFrontFace(final int mode) { }
  public static void glViewport(final int x, final int y, final int w, final int h) { }
  public static void glClearBufferfv(final int buffer, final int index, final float[] value) { }
  public static void glBindVertexArray(final int array) { }
  public static void glActiveTexture(final int unit) { }
  public static void glBindTexture(final int target, final int texture) { }
  public static void glTexParameteri(final int target, final int name, final int value) { }
  public static void glTexParameterf(final int target, final int name, final float value) { }
  public static void glGenerateMipmap(final int target) { }
  public static void glTexImage2D(final int target, final int level, final int internal, final int w, final int h, final int border, final int format, final int type, final long none) { }
  public static boolean anisotropic() { return false; }
  public static int glGenTextures() { return 0; }
  public static void glDeleteTextures(final int texture) { }
  public static int glGenRenderbuffers() { return 0; }
  public static void glDeleteRenderbuffers(final int buffer) { }
  public static void glBindRenderbuffer(final int target, final int buffer) { }
  public static void glRenderbufferStorage(final int target, final int format, final int w, final int h) { }
  public static int glGenFramebuffers() { return 0; }
  public static void glDeleteFramebuffers(final int buffer) { }
  public static void glBindFramebuffer(final int target, final int buffer) { }
  public static void glFramebufferTexture2D(final int target, final int attachment, final int textureTarget, final int texture, final int level) { }
  public static void glFramebufferRenderbuffer(final int target, final int attachment, final int bufferTarget, final int buffer) { }
  public static int glCheckFramebufferStatus(final int target) { return 0; }
}
