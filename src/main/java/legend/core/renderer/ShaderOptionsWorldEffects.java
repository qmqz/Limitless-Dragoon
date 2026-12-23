package legend.core.renderer;

import java.util.Set;

/** Shared by all the world effect shaders, uniforms that a shader doesn't have are null */
public class ShaderOptionsWorldEffects implements ShaderOptions {
  final ShaderUniformVec2 pixel;
  final ShaderUniformVec2 resolution;
  final ShaderUniformFloat strength;
  final ShaderUniformFloat blurScale;
  final ShaderUniformFloat glow;
  final ShaderUniformFloat colours;
  final ShaderUniformFloat grain;
  final ShaderUniformFloat corners;
  final ShaderUniformFloat grainSize;
  final ShaderUniformFloat seed;

  public ShaderOptionsWorldEffects(final Shader<ShaderOptionsWorldEffects> shader, final Set<String> uniforms) {
    this.pixel = uniforms.contains("pixel") ? shader.uniformVec2("pixel") : null;
    this.resolution = uniforms.contains("resolution") ? shader.uniformVec2("resolution") : null;
    this.strength = uniforms.contains("strength") ? shader.uniformFloat("strength") : null;
    this.blurScale = uniforms.contains("blurScale") ? shader.uniformFloat("blurScale") : null;
    this.glow = uniforms.contains("glow") ? shader.uniformFloat("glow") : null;
    this.colours = uniforms.contains("colours") ? shader.uniformFloat("colours") : null;
    this.grain = uniforms.contains("grain") ? shader.uniformFloat("grain") : null;
    this.corners = uniforms.contains("corners") ? shader.uniformFloat("corners") : null;
    this.grainSize = uniforms.contains("grainSize") ? shader.uniformFloat("grainSize") : null;
    this.seed = uniforms.contains("seed") ? shader.uniformFloat("seed") : null;
  }

  @Override
  public void apply() { }
}
