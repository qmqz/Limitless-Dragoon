import legend.core.renderer.ShaderManager;
import legend.core.renderer.ShaderStage;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.sdl.SDLInit;
import org.lwjgl.sdl.SDLVideo;

import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Links every engine shader and the shader each bundled mod builds at runtime in a forward compatible
 * OpenGL 4.1 core context, the version macOS offers. Sampler clashes are checked the way macOS does at draw time.
 * This runs on the driver of the PC it is started on, so it does not replace a test on a Mac.
 * Run from the source folder with the game, its libraries and the six mods on the class path.
 */
public final class ShaderCheck {
  private static int failures;

  static void main() throws Exception {
    if(!SDLInit.SDL_Init(SDLInit.SDL_INIT_VIDEO)) throw new IllegalStateException("SDL failed");
    SDLVideo.SDL_GL_SetAttribute(SDLVideo.SDL_GL_CONTEXT_MAJOR_VERSION, 4);
    SDLVideo.SDL_GL_SetAttribute(SDLVideo.SDL_GL_CONTEXT_MINOR_VERSION, 1);
    SDLVideo.SDL_GL_SetAttribute(SDLVideo.SDL_GL_CONTEXT_PROFILE_MASK, SDLVideo.SDL_GL_CONTEXT_PROFILE_CORE);
    SDLVideo.SDL_GL_SetAttribute(SDLVideo.SDL_GL_CONTEXT_FLAGS, SDLVideo.SDL_GL_CONTEXT_FORWARD_COMPATIBLE_FLAG);
    final long window = SDLVideo.SDL_CreateWindow("check", 64, 64, SDLVideo.SDL_WINDOW_OPENGL | SDLVideo.SDL_WINDOW_HIDDEN);
    final long context = SDLVideo.SDL_GL_CreateContext(window);
    SDLVideo.SDL_GL_MakeCurrent(window, context);
    final GLCapabilities caps = GL.createCapabilities(true);
    System.out.println(glGetString(GL_VERSION) + " | " + glGetString(GL_RENDERER) + " | OpenGL42 " + caps.OpenGL42);
    glBindVertexArray(glGenVertexArrays());

    final Map<String, String[]> engine = new java.util.LinkedHashMap<>();
    engine.put("tmd", new String[] {"tmd.vsh", "tmd.gsh", "tmd.fsh"});
    engine.put("battle_tmd", new String[] {"battle_tmd.vsh", "tmd.gsh", "battle_tmd.fsh"});
    engine.put("standard", new String[] {"standard.vsh", "standard.fsh"});
    engine.put("simple", new String[] {"simple.vsh", "simple.fsh"});
    engine.put("screen", new String[] {"post.vsh", "screen.fsh"});
    engine.put("copy", new String[] {"copy.vsh", "copy.fsh"});
    for(final String name : new String[] {"copy", "look", "ps1", "sharpen", "smooth"}) {
      engine.put("world_" + name, new String[] {"post.vsh", "world_" + name + ".fsh"});
    }

    final Map<String, Integer> programs = new java.util.HashMap<>();
    for(final var entry : engine.entrySet()) {
      final int program = glCreateProgram();
      for(final String file : entry.getValue()) {
        final String source = Files.readString(Path.of("gfx/shaders", file));
        final int type = file.endsWith("vsh") ? GL_VERTEX_SHADER : file.endsWith("gsh") ? GL_GEOMETRY_SHADER : GL_FRAGMENT_SHADER;
        strict(file, source, type);
        final int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);
        glAttachShader(program, shader);
        glDeleteShader(shader);
      }
      glLinkProgram(program);
      glUseProgram(program);
      final int tex15 = glGetUniformLocation(program, "tex15");
      if(tex15 >= 0) glUniform1i(tex15, 1);
      report("engine " + entry.getKey(), program);
      programs.put(entry.getKey(), program);
    }

    mod("WorldFX ocean", "seraphim.world.OceanShader", "prepare", programs.get("tmd"));
    mod("WorldFX reflection", "seraphim.world.OceanReflection", "prepare", programs.get("tmd"));
    mod("WaterFX currents", "seraphim.water.ReflectionPass", "prepare", programs.get("tmd"));
    mod("WaterFX town", "seraphim.water.TownWater", "prepare", programs.get("standard"));
    mod("ArenaHD", "seraphim.arena.ArenaShader", "link", programs.get("battle_tmd"));

    System.out.println(failures == 0 ? "ALL PASSED" : failures + " FAILED");
    System.exit(failures == 0 ? 0 : 1);
  }

  private static void mod(final String label, final String className, final String method, final int engineProgram) {
    try {
      final Class<?> type = Class.forName(className);
      final Constructor<?> constructor = type.getDeclaredConstructors()[0];
      constructor.setAccessible(true);
      final Object object = constructor.newInstance(new Object[constructor.getParameterCount()]);
      if(className.endsWith("TownWater")) {
        final var areas = type.getDeclaredField("areas");
        final var area = type.getDeclaredField("area");
        areas.setAccessible(true);
        area.setAccessible(true);
        area.set(object, ((Map<?, ?>)areas.get(object)).values().iterator().next());
      }
      glUseProgram(engineProgram);
      final var prepare = type.getDeclaredMethod(method, int.class);
      prepare.setAccessible(true);
      prepare.invoke(object, engineProgram);
      final var program = type.getDeclaredField("program");
      program.setAccessible(true);
      final int id = program.getInt(object);

      final int[] shaders = new int[glGetProgrami(id, GL_ATTACHED_SHADERS)];
      glGetAttachedShaders(id, (int[])null, shaders);
      for(final int shader : shaders) {
        strict(label, glGetShaderSource(shader), glGetShaderi(shader, GL_SHADER_TYPE));
      }
      report(label, id);
    } catch(final Throwable t) {
      failures++;
      System.out.println("FAIL " + label);
      t.printStackTrace(System.out);
    }
  }

  /** The reference compiler, which rejects things a PC driver lets through. */
  private static void strict(final String label, final String source, final int type) {
    try {
      final ShaderStage stage = type == GL_VERTEX_SHADER ? ShaderStage.VERTEX : type == GL_GEOMETRY_SHADER ? ShaderStage.GEOMETRY : ShaderStage.FRAGMENT;
      ShaderManager.transpileShader(source, stage, new legend.core.memory.types.IntRef());
    } catch(final Throwable t) {
      failures++;
      System.out.println("FAIL reference compiler, " + label + " (" + Integer.toHexString(type) + "): " + t.getMessage());
    }
  }

  private static void report(final String label, final int program) {
    final boolean linked = glGetProgrami(program, GL_LINK_STATUS) != 0;
    glValidateProgram(program);
    final boolean valid = linked && glGetProgrami(program, GL_VALIDATE_STATUS) != 0;
    final java.util.Map<Integer, Integer> units = new java.util.TreeMap<>();
    boolean clash = false;
    if(linked) {
      for(int i = 0; i < glGetProgrami(program, GL_ACTIVE_UNIFORMS); i++) {
        final var size = org.lwjgl.BufferUtils.createIntBuffer(1);
        final var type = org.lwjgl.BufferUtils.createIntBuffer(1);
        final String name = glGetActiveUniform(program, i, size, type);
        if(type.get(0) != GL_SAMPLER_2D && type.get(0) != GL_UNSIGNED_INT_SAMPLER_2D) continue;
        final Integer other = units.put(glGetUniformi(program, glGetUniformLocation(program, name)), type.get(0));
        clash |= other != null && other != type.get(0);
      }
    }
    final int error = glGetError();
    final boolean ok = valid && !clash && error == 0 && units.keySet().stream().allMatch(u -> u < 16);
    if(!ok) failures++;
    System.out.println((ok ? "ok   " : "FAIL ") + label + ": linked " + linked + ", valid " + valid + ", sampler units " + units.keySet() + (clash ? " CLASH" : "")
      + ", varyings/blocks " + glGetProgrami(program, GL_ACTIVE_UNIFORM_BLOCKS) + ", error " + error + ' ' + glGetProgramInfoLog(program).trim());
  }
}
