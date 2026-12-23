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

    capture("seraphim.world.OceanShader", "prepare", "tmd", "tmd", 3);
    capture("seraphim.world.OceanReflection", "prepare", "tmd", "tmd", 3);
    capture("seraphim.water.ReflectionPass", "prepare", "tmd", "tmd", 1);
    capture("seraphim.water.TownWater", "prepare", "standard", "standard", 2);
    capture("seraphim.arena.ArenaShader", "link", "battle_tmd", "battle_tmd", 3);
    System.out.println("Captured " + ModGl.captured + " mod shaders");
    System.exit(0);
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
