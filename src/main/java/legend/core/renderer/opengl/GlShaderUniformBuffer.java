package legend.core.renderer.opengl;

import legend.core.renderer.GlCommonBase;
import legend.core.renderer.ShaderUniformBuffer;

import java.nio.FloatBuffer;

import static legend.core.GameEngine.RENDERER;
import static org.lwjgl.opengl.GL15C.GL_DYNAMIC_DRAW;
import static org.lwjgl.opengl.GL15C.glBindBuffer;
import static org.lwjgl.opengl.GL15C.glBufferData;
import static org.lwjgl.opengl.GL15C.glBufferSubData;
import static org.lwjgl.opengl.GL15C.glDeleteBuffers;
import static org.lwjgl.opengl.GL15C.glGenBuffers;
import static org.lwjgl.opengl.GL30C.glBindBufferBase;
import static org.lwjgl.opengl.GL31C.GL_UNIFORM_BUFFER;

public class GlShaderUniformBuffer implements ShaderUniformBuffer {
  private final int id;

  GlShaderUniformBuffer(final long size, final int binding) {
    this.id = glGenBuffers();

    glBindBuffer(GL_UNIFORM_BUFFER, this.id);
    glBufferData(GL_UNIFORM_BUFFER, size, GL_DYNAMIC_DRAW);
    glBindBufferBase(GL_UNIFORM_BUFFER, binding, this.id);
    if(RENDERER.api() instanceof final GlCommonBase base) {
      base.setActiveUniformBuffer(this.id);
    }
  }

  @Override
  public void delete() {
    if(RENDERER.api() instanceof final GlCommonBase base) {
      base.invalidateUniformBuffer(this.id);
    }
    glDeleteBuffers(this.id);
  }

  @Override
  public void set(final FloatBuffer buffer) {
    this.set(0L, buffer);
  }

  @Override
  public void set(final long offset, final FloatBuffer buffer) {
    if(!(RENDERER.api() instanceof final GlCommonBase base) || base.markUniformBufferActive(this.id)) {
      glBindBuffer(GL_UNIFORM_BUFFER, this.id);
    }
    glBufferSubData(GL_UNIFORM_BUFFER, offset, buffer);
  }
}
