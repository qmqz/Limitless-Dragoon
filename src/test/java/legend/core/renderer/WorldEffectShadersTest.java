package legend.core.renderer;

import legend.core.memory.types.IntRef;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The OpenGL ES backend translates shaders when the game starts, so one that can't be translated would stop the game from booting there */
class WorldEffectShadersTest {
  private static final Path SHADERS = Path.of("gfx/shaders");
  private static final Pattern UNIFORM = Pattern.compile("^uniform \\w+ (\\w+);", Pattern.MULTILINE);

  @Test
  void worldEffectShadersWorkInOpenGlEs() throws IOException {
    final List<Path> shaders = new ArrayList<>();

    try(final DirectoryStream<Path> files = Files.newDirectoryStream(SHADERS, "world_*.fsh")) {
      files.forEach(shaders::add);
    }

    assertEquals(5, shaders.size(), "Unexpected world effect shaders: " + shaders);

    for(final Path file : shaders) {
      // GlesShader shares the index between the stages of a program
      final IntRef uniformIndex = new IntRef();
      transpile(SHADERS.resolve("post.vsh"), ShaderStage.VERTEX, uniformIndex);
      transpile(file, ShaderStage.FRAGMENT, uniformIndex);
    }
  }

  private static void transpile(final Path file, final ShaderStage stage, final IntRef uniformIndex) throws IOException {
    final String source = Files.readString(file);
    final String transpiled = ShaderManager.transpileShader(source, stage, uniformIndex);
    assertTrue(transpiled.startsWith("#version 320 es"), file + ":\n" + transpiled);

    // Uniforms are looked up by name
    final Matcher uniforms = UNIFORM.matcher(source);
    while(uniforms.find()) {
      final Pattern declaration = Pattern.compile("uniform [\\w ]*\\b" + uniforms.group(1) + ';');
      assertTrue(declaration.matcher(transpiled).find(), file + " lost " + uniforms.group(1) + ":\n" + transpiled);
    }
  }
}
