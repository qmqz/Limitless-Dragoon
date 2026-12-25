package legend.core.renderer;

import org.joml.Matrix4f;
import org.joml.Vector3f;

public class SkyboxShaderOptions implements ShaderOptions {
  private final ShaderUniformMat4 invViewProjUniform;
  private final ShaderUniformVec3 skyZenithUniform;
  private final ShaderUniformVec3 skyHorizonUniform;
  private final ShaderUniformVec3 skyNadirUniform;
  private final ShaderUniformVec3 sunColourUniform;
  private final ShaderUniformVec3 sunDirUniform;
  private final ShaderUniformVec3 cloudColourUniform;
  private final ShaderUniformFloat timeUniform;
  private final ShaderUniformFloat cloudCoverageUniform;
  private final ShaderUniformFloat starIntensityUniform;
  private final ShaderUniformFloat brightnessUniform;

  public final Matrix4f invViewProj = new Matrix4f();
  public final Vector3f skyZenith = new Vector3f();
  public final Vector3f skyHorizon = new Vector3f();
  public final Vector3f skyNadir = new Vector3f();
  public final Vector3f sunColour = new Vector3f();
  public final Vector3f sunDir = new Vector3f();
  public final Vector3f cloudColour = new Vector3f();
  public float time;
  public float cloudCoverage;
  public float starIntensity;
  public float brightness = 1.0f;

  public SkyboxShaderOptions(
    final ShaderUniformMat4 invViewProjUniform,
    final ShaderUniformVec3 skyZenithUniform,
    final ShaderUniformVec3 skyHorizonUniform,
    final ShaderUniformVec3 skyNadirUniform,
    final ShaderUniformVec3 sunColourUniform,
    final ShaderUniformVec3 sunDirUniform,
    final ShaderUniformVec3 cloudColourUniform,
    final ShaderUniformFloat timeUniform,
    final ShaderUniformFloat cloudCoverageUniform,
    final ShaderUniformFloat starIntensityUniform,
    final ShaderUniformFloat brightnessUniform
  ) {
    this.invViewProjUniform = invViewProjUniform;
    this.skyZenithUniform = skyZenithUniform;
    this.skyHorizonUniform = skyHorizonUniform;
    this.skyNadirUniform = skyNadirUniform;
    this.sunColourUniform = sunColourUniform;
    this.sunDirUniform = sunDirUniform;
    this.cloudColourUniform = cloudColourUniform;
    this.timeUniform = timeUniform;
    this.cloudCoverageUniform = cloudCoverageUniform;
    this.starIntensityUniform = starIntensityUniform;
    this.brightnessUniform = brightnessUniform;
  }

  @Override
  public void apply() {
    this.invViewProjUniform.set(this.invViewProj);
    this.skyZenithUniform.set(this.skyZenith);
    this.skyHorizonUniform.set(this.skyHorizon);
    this.skyNadirUniform.set(this.skyNadir);
    this.sunColourUniform.set(this.sunColour);
    this.sunDirUniform.set(this.sunDir);
    this.cloudColourUniform.set(this.cloudColour);
    this.timeUniform.set(this.time);
    this.cloudCoverageUniform.set(this.cloudCoverage);
    this.starIntensityUniform.set(this.starIntensity);
    this.brightnessUniform.set(this.brightness);
  }
}
