package legend.core.renderer.opengles;

import legend.core.memory.types.IntRef;
import legend.core.renderer.GlCommonBase;
import legend.core.renderer.Shader;
import legend.core.renderer.ShaderManager;
import legend.core.renderer.ShaderOptions;
import legend.core.renderer.ShaderStage;
import legend.core.renderer.ShaderUniformFloat;
import legend.core.renderer.ShaderUniformInt;
import legend.core.renderer.ShaderUniformMat4;
import legend.core.renderer.ShaderUniformVec2;
import legend.core.renderer.ShaderUniformVec3;
import legend.core.renderer.ShaderUniformVec4;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Matrix4fc;
import org.joml.Vector2fc;
import org.joml.Vector3fc;
import org.joml.Vector4fc;
import org.lwjgl.BufferUtils;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

import static legend.core.GameEngine.RENDERER;
import static org.lwjgl.opengles.GLES20.GL_COMPILE_STATUS;
import static org.lwjgl.opengles.GLES20.GL_FRAGMENT_SHADER;
import static org.lwjgl.opengles.GLES20.GL_LINK_STATUS;
import static org.lwjgl.opengles.GLES20.GL_NO_ERROR;
import static org.lwjgl.opengles.GLES20.GL_VERTEX_SHADER;
import static org.lwjgl.opengles.GLES20.glAttachShader;
import static org.lwjgl.opengles.GLES20.glCompileShader;
import static org.lwjgl.opengles.GLES20.glCreateProgram;
import static org.lwjgl.opengles.GLES20.glCreateShader;
import static org.lwjgl.opengles.GLES20.glDeleteProgram;
import static org.lwjgl.opengles.GLES20.glDeleteShader;
import static org.lwjgl.opengles.GLES20.glGetError;
import static org.lwjgl.opengles.GLES20.glGetProgramInfoLog;
import static org.lwjgl.opengles.GLES20.glGetProgrami;
import static org.lwjgl.opengles.GLES20.glGetShaderInfoLog;
import static org.lwjgl.opengles.GLES20.glGetShaderi;
import static org.lwjgl.opengles.GLES20.glGetUniformLocation;
import static org.lwjgl.opengles.GLES20.glLinkProgram;
import static org.lwjgl.opengles.GLES20.glShaderSource;
import static org.lwjgl.opengles.GLES20.glUniform1f;
import static org.lwjgl.opengles.GLES20.glUniform1i;
import static org.lwjgl.opengles.GLES20.glUniform2f;
import static org.lwjgl.opengles.GLES20.glUniform2fv;
import static org.lwjgl.opengles.GLES20.glUniform3f;
import static org.lwjgl.opengles.GLES20.glUniform3fv;
import static org.lwjgl.opengles.GLES20.glUniform4f;
import static org.lwjgl.opengles.GLES20.glUniform4fv;
import static org.lwjgl.opengles.GLES20.glUniformMatrix4fv;
import static org.lwjgl.opengles.GLES20.glUseProgram;
import static org.lwjgl.opengles.GLES30.GL_INVALID_INDEX;
import static org.lwjgl.opengles.GLES30.glGetUniformBlockIndex;
import static org.lwjgl.opengles.GLES30.glUniformBlockBinding;
import static org.lwjgl.opengles.GLES32.GL_GEOMETRY_SHADER;
import static org.lwjgl.opengles.GLES32.GL_PROGRAM;
import static org.lwjgl.opengles.GLES32.glObjectLabel;

public class GlesShader<Options extends ShaderOptions> implements Shader<Options> {
  private static final Logger LOGGER = LogManager.getFormatterLogger(GlesShader.class);

  public final String name;

  private final Map<Path, ShaderStage> stages = new HashMap<>();
  private final Function<Shader<Options>, Supplier<Options>> optionsSupplier;
  private final List<WeakReference<Uniform>> uniforms = new ArrayList<>();
  private Object[] uniformsByLoc = new Object[32];
  private Supplier<Options> options;
  private int shader = -1;

  public int programId() {
    return this.shader;
  }

  private void registerUniformLocation(final Uniform uniform) {
    final int loc = uniform.loc;
    if(loc < 0) {
      return;
    }
    if(loc >= this.uniformsByLoc.length) {
      final int newLen = Math.max(loc + 1, this.uniformsByLoc.length * 2);
      final Object[] grown = new Object[newLen];
      System.arraycopy(this.uniformsByLoc, 0, grown, 0, this.uniformsByLoc.length);
      this.uniformsByLoc = grown;
    }
    this.uniformsByLoc[loc] = uniform;
  }

  public boolean getCachedUniformInt(final int loc, final int[] out) {
    if(loc < 0 || loc >= this.uniformsByLoc.length) {
      return false;
    }
    final Object u = this.uniformsByLoc[loc];
    if(u instanceof final GlesShader<?>.UniformInt ui && ui.initialized) {
      out[0] = ui.lastVal;
      return true;
    }
    return false;
  }

  public boolean getCachedUniformFloat(final int loc, final float[] out) {
    if(loc < 0 || loc >= this.uniformsByLoc.length) {
      return false;
    }
    final Object u = this.uniformsByLoc[loc];
    if(u instanceof final GlesShader<?>.UniformFloat uf && uf.initialized) {
      out[0] = uf.lastVal;
      return true;
    }
    return false;
  }

  public boolean getCachedUniformVec(final int loc, final float[] out) {
    if(loc < 0 || loc >= this.uniformsByLoc.length) {
      return false;
    }
    final Object u = this.uniformsByLoc[loc];
    if(!(u instanceof final GlesShader<?>.Uniform uniform) || !uniform.initialized) {
      return false;
    }
    if(u instanceof final GlesShader<?>.UniformVec2 v2) {
      out[0] = v2.lastX;
      out[1] = v2.lastY;
      return true;
    }
    if(u instanceof final GlesShader<?>.UniformVec3 v3) {
      out[0] = v3.lastX;
      out[1] = v3.lastY;
      out[2] = v3.lastZ;
      return true;
    }
    if(u instanceof final GlesShader<?>.UniformVec4 v4) {
      out[0] = v4.lastX;
      out[1] = v4.lastY;
      out[2] = v4.lastZ;
      out[3] = v4.lastW;
      return true;
    }
    if(u instanceof final GlesShader<?>.UniformFloat uf) {
      out[0] = uf.lastVal;
      return true;
    }
    return false;
  }

  GlesShader(final String name, final Path vert, final Path frag, final Function<Shader<Options>, Supplier<Options>> options) throws IOException {
    LOGGER.info("Compiling shader %s vs[%s] fs[%s]", name, vert, frag);

    this.name = name;
    this.stages.put(vert, ShaderStage.VERTEX);
    this.stages.put(frag, ShaderStage.FRAGMENT);
    this.optionsSupplier = options;
    this.reload();
  }

  GlesShader(final String name, final Path vert, final Path geom, final Path frag, final Function<Shader<Options>, Supplier<Options>> options) throws IOException {
    LOGGER.info("Compiling shader %s vs[%s] gs[%s] fs[%s]", name, vert, geom, frag);

    this.name = name;
    this.stages.put(vert, ShaderStage.VERTEX);
    this.stages.put(geom, ShaderStage.GEOMETRY);
    this.stages.put(frag, ShaderStage.FRAGMENT);
    this.optionsSupplier = options;
    this.reload();
  }

  @Override
  public void reload() throws IOException {
    LOGGER.info("Recompiling shader %s", this.name);

    final int[] stages = new int[this.stages.size()];
    boolean success = false;
    int i = 0;
    final IntRef uniformIndex = new IntRef();

    try {
      for(final var entry : this.stages.entrySet()) {
        stages[i] = this.compileShader(entry.getKey(), entry.getValue(), uniformIndex);

        if(stages[i] == 0) {
          if(this.shader == -1) {
            throw new IOException("Failed to compile shader " + this.name + " stage " + entry.getKey());
          }
          return;
        }

        i++;
      }

      // Clear out errors
      while(glGetError() != GL_NO_ERROR) {
        // do nothing
      }

      final int newProgram = this.linkProgram(stages);
      if(newProgram == 0) {
        if(this.shader == -1) {
          throw new IOException("Failed to link shader " + this.name);
        }
        return;
      }

      // Delete the old shader after linking the new one so
      // that we can keep using the old one if the new one fails to load
      if(this.shader != -1) {
        this.delete();
      }

      this.shader = newProgram;
      this.refreshUniforms();
      this.options = this.optionsSupplier.apply(this);
      success = true;
    } finally {
      this.deleteShaders(stages);
      if(!success) {
        while(glGetError() != GL_NO_ERROR) {
          // do nothing
        }
      }
    }
  }

  private void deleteShaders(final int[] shaders) {
    for(int i = 0; i < shaders.length; i++) {
      if(shaders[i] != 0) {
        glDeleteShader(shaders[i]);
      }
    }
  }

  private int compileShader(final Path file, final ShaderStage stage, final IntRef uniformIndex) throws IOException {
    final String transpiled = ShaderManager.transpileShader(Files.readString(file), stage, uniformIndex);

    final int type = switch(stage) {
      case VERTEX -> GL_VERTEX_SHADER;
      case GEOMETRY -> GL_GEOMETRY_SHADER;
      case FRAGMENT -> GL_FRAGMENT_SHADER;
    };

    final int shader = glCreateShader(type);
    if(shader == 0) {
      LOGGER.error("Failed to create shader for %s", file);
      return 0;
    }

    glShaderSource(shader, transpiled);
    glCompileShader(shader);

    if(glGetShaderi(shader, GL_COMPILE_STATUS) == 0) {
      LOGGER.error("Shader compile error %s: %s", file, glGetShaderInfoLog(shader));
      glDeleteShader(shader);
      return 0;
    }

    return shader;
  }

  private int linkProgram(final int[] stages) {
    final int shader = glCreateProgram();
    if(shader == 0) {
      LOGGER.error("Failed to create program for shader %s", this.name);
      return 0;
    }

    for(int i = 0; i < stages.length; i++) {
      glAttachShader(shader, stages[i]);
    }

    glLinkProgram(shader);

    if(glGetProgrami(shader, GL_LINK_STATUS) == 0) {
      LOGGER.error("Program link error: %s", glGetProgramInfoLog(shader));
      glDeleteProgram(shader);
      return 0;
    }

    if(RENDERER.api().debugEnabled()) {
      glObjectLabel(GL_PROGRAM, shader, this.name);
    }

    return shader;
  }

  @Override
  public Options makeOptions() {
    return this.options.get();
  }

  @Override
  public void bindUniformBlock(final CharSequence name, final int binding) {
    final int index = glGetUniformBlockIndex(this.shader, name);

    if(index == GL_INVALID_INDEX) {
      LOGGER.error("Uniform block %s not found in shader %d", name, this.shader);
    } else {
      glUniformBlockBinding(this.shader, index, binding);
    }
  }

  @Override
  public void use() {
    if(RENDERER.api() instanceof final GlCommonBase base && !base.markProgramActive(this.shader)) {
      return;
    }
    glUseProgram(this.shader);
  }

  @Override
  public void delete() {
    if(this.shader != -1) {
      if(RENDERER.api() instanceof final GlCommonBase base) {
        base.invalidateProgram(this.shader);
      }
      glDeleteProgram(this.shader);
      this.shader = -1;
    }
  }

  @Override
  public ShaderUniformVec2 uniformVec2(final String name) {
    return new UniformVec2(name);
  }

  @Override
  public ShaderUniformVec3 uniformVec3(final String name) {
    return new UniformVec3(name);
  }

  @Override
  public ShaderUniformVec4 uniformVec4(final String name) {
    return new UniformVec4(name);
  }

  @Override
  public ShaderUniformMat4 uniformMat4(final String name) {
    return new UniformMat4(name);
  }

  @Override
  public ShaderUniformInt uniformInt(final String name) {
    return new UniformInt(name);
  }

  @Override
  public ShaderUniformFloat uniformFloat(final String name) {
    return new UniformFloat(name);
  }

  private void refreshUniforms() {
    java.util.Arrays.fill(this.uniformsByLoc, null);
    final Iterator<WeakReference<Uniform>> it = this.uniforms.iterator();
    while(it.hasNext()) {
      final Uniform uniform = it.next().get();
      if(uniform == null) {
        it.remove();
      } else {
        uniform.refresh();
      }
    }
  }

  private class Uniform {
    private final String name;
    int loc;
    boolean initialized;

    private Uniform(final String name) {
      this.name = name;
      this.refresh();
      GlesShader.this.uniforms.add(new WeakReference<>(this));
    }

    private void refresh() {
      this.loc = glGetUniformLocation(GlesShader.this.shader, this.name);
      this.initialized = false;

      if(this.loc == GL_INVALID_INDEX) {
        LOGGER.error("Uniform %s not found in shader %d", this.name, GlesShader.this.shader);
      } else {
        GlesShader.this.registerUniformLocation(this);
      }
    }
  }

  public class UniformVec2 extends Uniform implements ShaderUniformVec2 {
    private float lastX;
    private float lastY;

    private UniformVec2(final String name) {
      super(name);
    }

    @Override
    public void set(final FloatBuffer buffer) {
      if(buffer.remaining() == 2) {
        final int pos = buffer.position();
        this.set(buffer.get(pos), buffer.get(pos + 1));
        return;
      }
      this.initialized = false;
      glUniform2fv(this.loc, buffer);
    }

    @Override
    public void set(final Vector2fc vec) {
      this.set(vec.x(), vec.y());
    }

    @Override
    public void set(final float x, final float y) {
      if(this.initialized && this.lastX == x && this.lastY == y) {
        return;
      }
      this.lastX = x;
      this.lastY = y;
      this.initialized = true;
      glUniform2f(this.loc, x, y);
    }
  }

  public class UniformVec3 extends Uniform implements ShaderUniformVec3 {
    private float lastX;
    private float lastY;
    private float lastZ;

    private UniformVec3(final String name) {
      super(name);
    }

    @Override
    public void set(final FloatBuffer buffer) {
      if(buffer.remaining() == 3) {
        final int pos = buffer.position();
        this.set(buffer.get(pos), buffer.get(pos + 1), buffer.get(pos + 2));
        return;
      }
      this.initialized = false;
      glUniform3fv(this.loc, buffer);
    }

    @Override
    public void set(final Vector3fc vec) {
      this.set(vec.x(), vec.y(), vec.z());
    }

    @Override
    public void set(final float x, final float y, final float z) {
      if(this.initialized && this.lastX == x && this.lastY == y && this.lastZ == z) {
        return;
      }
      this.lastX = x;
      this.lastY = y;
      this.lastZ = z;
      this.initialized = true;
      glUniform3f(this.loc, x, y, z);
    }
  }

  public class UniformVec4 extends Uniform implements ShaderUniformVec4 {
    private float lastX;
    private float lastY;
    private float lastZ;
    private float lastW;

    private UniformVec4(final String name) {
      super(name);
    }

    @Override
    public void set(final FloatBuffer buffer) {
      if(buffer.remaining() == 4) {
        final int pos = buffer.position();
        this.set(buffer.get(pos), buffer.get(pos + 1), buffer.get(pos + 2), buffer.get(pos + 3));
        return;
      }
      this.initialized = false;
      glUniform4fv(this.loc, buffer);
    }

    @Override
    public void set(final Vector4fc vec) {
      this.set(vec.x(), vec.y(), vec.z(), vec.w());
    }

    @Override
    public void set(final float x, final float y, final float z, final float w) {
      if(this.initialized && this.lastX == x && this.lastY == y && this.lastZ == z && this.lastW == w) {
        return;
      }
      this.lastX = x;
      this.lastY = y;
      this.lastZ = z;
      this.lastW = w;
      this.initialized = true;
      glUniform4f(this.loc, x, y, z, w);
    }
  }

  private final FloatBuffer uniformMatrixBuffer = BufferUtils.createFloatBuffer(4 * 4);

  public class UniformMat4 extends Uniform implements ShaderUniformMat4 {
    private final float[] lastMat = new float[16];
    private boolean lastTranspose;

    private UniformMat4(final String name) {
      super(name);
    }

    @Override
    public void set(final Matrix4fc mat) {
      this.set(mat, false);
    }

    @Override
    public void set(final Matrix4fc mat, final boolean transpose) {
      mat.get(GlesShader.this.uniformMatrixBuffer);
      this.set(GlesShader.this.uniformMatrixBuffer, transpose);
    }

    @Override
    public void set(final FloatBuffer mat) {
      this.set(mat, false);
    }

    @Override
    public void set(final FloatBuffer mat, final boolean transpose) {
      if(mat.remaining() == 16) {
        final int pos = mat.position();
        if(this.initialized && this.lastTranspose == transpose) {
          boolean same = true;
          for(int i = 0; i < 16; i++) {
            if(this.lastMat[i] != mat.get(pos + i)) {
              same = false;
              break;
            }
          }
          if(same) {
            return;
          }
        }
        for(int i = 0; i < 16; i++) {
          this.lastMat[i] = mat.get(pos + i);
        }
        this.lastTranspose = transpose;
        this.initialized = true;
      } else {
        this.initialized = false;
      }
      glUniformMatrix4fv(this.loc, transpose, mat);
    }
  }

  public class UniformInt extends Uniform implements ShaderUniformInt {
    private int lastVal;

    private UniformInt(final String name) {
      super(name);
    }

    @Override
    public void set(final int val) {
      if(this.initialized && this.lastVal == val) {
        return;
      }
      this.lastVal = val;
      this.initialized = true;
      glUniform1i(this.loc, val);
    }
  }

  public class UniformFloat extends Uniform implements ShaderUniformFloat {
    private float lastVal;

    private UniformFloat(final String name) {
      super(name);
    }

    @Override
    public void set(final float val) {
      if(this.initialized && this.lastVal == val) {
        return;
      }
      this.lastVal = val;
      this.initialized = true;
      glUniform1f(this.loc, val);
    }
  }
}
