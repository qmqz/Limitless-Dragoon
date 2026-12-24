import legend.game.android.ModGl;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Runs the shader setup of the bundled mods against a recording ModGl. Uses the
 * mods' own code, so the converted shaders always match what the app asks for.
 * The working directory has to contain gfx/shaders.
 *
 * usage: CaptureShaders [output directory]
 */
public final class CaptureShaders {
  private CaptureShaders() { }

  public static void main(final String[] args) throws Exception {
    ModGl.out = Path.of(args[0]);
    Files.createDirectories(ModGl.out);

    setGeometryMode(true);
    capture("seraphim.world.OceanShader", "prepare", "tmd", "tmd", 3);
    capture("seraphim.world.OceanReflection", "prepare", "tmd", "tmd", 3);
    capture("seraphim.water.ReflectionPass", "prepare", "tmd", "tmd", 1);
    capture("seraphim.water.TownWater", "prepare", "standard", "standard", 2);
    capture("seraphim.arena.ArenaShader", "link", "battle_tmd", "battle_tmd", 3);
    capture("seraphim.menudetails.FireShader", "link", "tmd", "tmd", 1);
    captureFurnace();
    captureFieldFlow(false);
    captureFieldFlow(true);
    captureBitmapFx();
    captureCinema("restore.glsl");
    captureCinema("reconstruct.glsl");

    // 2-stage GS-less variants whose desktop GLSL differs from the 3-stage path
    setGeometryMode(false);
    capture("seraphim.world.OceanShader", "prepare", "tmd", "tmd", 2);
    capture("seraphim.world.OceanReflection", "prepare", "tmd", "tmd", 2);
    capture("seraphim.arena.ArenaShader", "link", "battle_tmd", "battle_tmd", 2);
    System.out.println("Captured " + ModGl.captured + " mod shaders");
    System.exit(0);
  }

  private static void setGeometryMode(final boolean enabled) throws Exception {
    ModGl.geometry = enabled;
    Class.forName("legend.game.android.GlesCompat").getField("geometryShaders").setBoolean(null, enabled);
  }

  private static void captureFurnace() throws Exception {
    ModGl.vertex = "tmd";
    ModGl.fragment = "tmd";
    final int before = ModGl.captured;
    final Constructor<?> ctor = Class.forName("seraphim.lava.LavaFX$Furnace").getDeclaredConstructor();
    ctor.setAccessible(true);
    ctor.newInstance();
    if(ModGl.captured - before != 3) {
      throw new IllegalStateException("LavaFX$Furnace compiled " + (ModGl.captured - before) + " shaders, expected 3");
    }
  }

  private static void captureFieldFlow(final boolean smoke) throws Exception {
    ModGl.vertex = "tmd";
    ModGl.fragment = "tmd";
    final Method build = Class.forName("seraphim.fieldflow.FieldFlow$Flow").getDeclaredMethod("buildSources", boolean.class);
    build.setAccessible(true);
    final String[] sources = (String[])build.invoke(null, smoke);
    final int[] types = {ModGl.GL_VERTEX_SHADER, ModGl.GL_GEOMETRY_SHADER, ModGl.GL_FRAGMENT_SHADER};
    for(int i = 0; i < 3; i++) {
      final int s = ModGl.glCreateShader(types[i]);
      ModGl.glShaderSource(s, sources[i]);
    }
  }

  private static void captureBitmapFx() throws Exception {
    ModGl.vertex = "standard";
    ModGl.fragment = "standard";
    final Method src = Class.forName("seraphim.bitmaps.BitmapFX").getDeclaredMethod("fragmentSource");
    src.setAccessible(true);
    final int s = ModGl.glCreateShader(ModGl.GL_FRAGMENT_SHADER);
    ModGl.glShaderSource(s, (String)src.invoke(null));
  }

  private static void captureCinema(final String file) throws Exception {
    ModGl.vertex = "simple";
    ModGl.fragment = "simple";
    final int before = ModGl.captured;
    final Method compile = Class.forName("seraphim.cinema.Cinema").getDeclaredMethod("compile", String.class);
    compile.setAccessible(true);
    compile.invoke(null, file);
    if(ModGl.captured - before != 2) {
      throw new IllegalStateException("Cinema(" + file + ") compiled " + (ModGl.captured - before) + " shaders, expected 2");
    }
  }

  private static void capture(final String name, final String method, final String vertex, final String fragment, final int expected) throws Exception {
    ModGl.vertex = vertex;
    ModGl.fragment = fragment;
    final int before = ModGl.captured;
    final Class<?> type = Class.forName(name);
    final Constructor<?> constructor = type.getDeclaredConstructor();
    constructor.setAccessible(true);
    final Object mod = constructor.newInstance();

    if(name.endsWith("TownWater")) { // Any scene will do, the shader is the same
      final var areas = type.getDeclaredField("areas");
      final var area = type.getDeclaredField("area");
      areas.setAccessible(true);
      area.setAccessible(true);
      area.set(mod, ((java.util.Map<?, ?>)areas.get(mod)).values().iterator().next());
    }

    final Method run = java.util.Arrays.stream(type.getDeclaredMethods()).filter(m -> m.getName().equals(method)).findFirst().orElseThrow();
    final Object[] arguments = new Object[run.getParameterCount()]; // The program, and for the arenas a surface that only matters on the phone
    arguments[0] = 1;
    run.setAccessible(true);
    run.invoke(mod, arguments);
    if(ModGl.captured - before != expected) {
      throw new IllegalStateException(name + " compiled " + (ModGl.captured - before) + " shaders, expected " + expected);
    }
  }
}
