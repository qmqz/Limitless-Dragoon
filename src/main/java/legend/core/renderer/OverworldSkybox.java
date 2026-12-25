package legend.core.renderer;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Procedural 3D overworld skybox rendered at the far plane ({@code z = 1.0}) after opaque geometry,
 * so hardware Early-Z rejects all terrain/ocean pixels and only open sky pixels are shaded.
 */
final class OverworldSkybox {
  static final ShaderType<SkyboxShaderOptions> SKYBOX_SHADER = new ShaderType<>(
    options -> RenderEngine.loadShader("Skybox", "skybox", "skybox", options),
    shader -> {
      final ShaderUniformMat4 invViewProj = shader.uniformMat4("invViewProj");
      final ShaderUniformVec3 skyZenith = shader.uniformVec3("skyZenith");
      final ShaderUniformVec3 skyHorizon = shader.uniformVec3("skyHorizon");
      final ShaderUniformVec3 skyNadir = shader.uniformVec3("skyNadir");
      final ShaderUniformVec3 sunColour = shader.uniformVec3("sunColour");
      final ShaderUniformVec3 sunDir = shader.uniformVec3("sunDir");
      final ShaderUniformVec3 cloudColour = shader.uniformVec3("cloudColour");
      final ShaderUniformFloat time = shader.uniformFloat("time");
      final ShaderUniformFloat cloudCoverage = shader.uniformFloat("cloudCoverage");
      final ShaderUniformFloat starIntensity = shader.uniformFloat("starIntensity");
      final ShaderUniformFloat brightness = shader.uniformFloat("brightness");
      return () -> new SkyboxShaderOptions(
        invViewProj,
        skyZenith,
        skyHorizon,
        skyNadir,
        sunColour,
        sunDir,
        cloudColour,
        time,
        cloudCoverage,
        starIntensity,
        brightness
      );
    }
  );

  private record Atmosphere(
    float zenithR, float zenithG, float zenithB,
    float horizonR, float horizonG, float horizonB,
    float nadirR, float nadirG, float nadirB,
    float sunR, float sunG, float sunB,
    float cloudR, float cloudG, float cloudB,
    float sunX, float sunY, float sunZ,
    float cloudCoverage,
    float starIntensity
  ) {}

  // Indexed by Continent.continentNum (0..7); default sun matches WorldFX oceanSun (-0.44, 0.74, -0.51)
  private static final Atmosphere[] CONTINENT_ATMOSPHERES = {
    // 0: South Serdio — classic sunlit azure sky & soft cumulus clouds
    new Atmosphere(
      0.13f, 0.36f, 0.74f,
      0.66f, 0.80f, 0.93f,
      0.16f, 0.32f, 0.48f,
      1.00f, 0.93f, 0.78f,
      0.95f, 0.96f, 0.99f,
      -0.44f, 0.38f, -0.51f,
      0.56f, 0.0f
    ),
    // 1: North Serdio — warmer golden-haze afternoon sky
    new Atmosphere(
      0.15f, 0.34f, 0.68f,
      0.74f, 0.78f, 0.86f,
      0.20f, 0.30f, 0.42f,
      1.00f, 0.88f, 0.70f,
      0.96f, 0.93f, 0.90f,
      -0.44f, 0.34f, -0.51f,
      0.58f, 0.0f
    ),
    // 2: Tiberoa — crisp Mediterranean coastal cerulean
    new Atmosphere(
      0.10f, 0.38f, 0.78f,
      0.64f, 0.83f, 0.94f,
      0.12f, 0.34f, 0.50f,
      1.00f, 0.95f, 0.82f,
      0.97f, 0.98f, 1.00f,
      -0.44f, 0.38f, -0.51f,
      0.48f, 0.0f
    ),
    // 3: Illisa Bay — expansive open-ocean maritime sky
    new Atmosphere(
      0.11f, 0.33f, 0.68f,
      0.62f, 0.78f, 0.91f,
      0.08f, 0.28f, 0.42f,
      1.00f, 0.92f, 0.76f,
      0.93f, 0.95f, 0.98f,
      -0.44f, 0.36f, -0.51f,
      0.60f, 0.0f
    ),
    // 4: Mille Seseau — cool alpine winter sky
    new Atmosphere(
      0.16f, 0.34f, 0.66f,
      0.72f, 0.82f, 0.93f,
      0.26f, 0.38f, 0.52f,
      0.98f, 0.94f, 0.88f,
      0.94f, 0.96f, 1.00f,
      -0.44f, 0.34f, -0.51f,
      0.64f, 0.0f
    ),
    // 5: Gloriano — ethereal Wingly twilight-indigo with dusk glow
    new Atmosphere(
      0.10f, 0.14f, 0.38f,
      0.56f, 0.46f, 0.64f,
      0.14f, 0.14f, 0.26f,
      1.00f, 0.76f, 0.58f,
      0.82f, 0.74f, 0.84f,
      -0.55f, 0.24f, -0.55f,
      0.46f, 0.55f
    ),
    // 6: Death Frontier — sun-bleached desert horizon & dry deep zenith
    new Atmosphere(
      0.18f, 0.38f, 0.68f,
      0.88f, 0.80f, 0.66f,
      0.44f, 0.36f, 0.26f,
      1.00f, 0.92f, 0.72f,
      0.96f, 0.91f, 0.83f,
      -0.40f, 0.40f, -0.48f,
      0.26f, 0.0f
    ),
    // 7: Endiness — mystical starlit cosmic sky
    new Atmosphere(
      0.04f, 0.06f, 0.18f,
      0.22f, 0.16f, 0.36f,
      0.05f, 0.05f, 0.12f,
      0.90f, 0.74f, 0.95f,
      0.48f, 0.40f, 0.62f,
      -0.44f, 0.32f, -0.51f,
      0.32f, 1.0f
    ),
  };

  private Shader<SkyboxShaderOptions> shader;
  private SkyboxShaderOptions options;

  private final Matrix4f viewRotation = new Matrix4f();
  private final Matrix4f viewProj = new Matrix4f();
  private final Vector3f sunDirNormalized = new Vector3f();

  void init() {
    this.shader = ShaderManager.addShader(SKYBOX_SHADER);
    this.options = this.shader.makeOptions();
  }

  void render(
    final RenderApi api,
    final Mesh quad,
    final Camera camera3d,
    final Matrix4f perspectiveProjection,
    final int continentNum,
    final float brightness,
    final float timeSeconds
  ) {
    if(this.shader == null || this.options == null || quad == null || brightness <= 0.001f) {
      return;
    }

    // Keep only the 3x3 rotation of the camera view so the skybox sits at infinity
    this.viewRotation.set(camera3d.getView());
    this.viewRotation.m30(0.0f).m31(0.0f).m32(0.0f).m33(1.0f);

    perspectiveProjection.mul(this.viewRotation, this.viewProj);
    if(Math.abs(this.viewProj.determinant()) < 1e-12f) {
      return;
    }
    this.viewProj.invert(this.options.invViewProj);

    final Atmosphere preset = CONTINENT_ATMOSPHERES[continentNum >= 0 && continentNum < CONTINENT_ATMOSPHERES.length ? continentNum : 0];
    this.options.skyZenith.set(preset.zenithR, preset.zenithG, preset.zenithB);
    this.options.skyHorizon.set(preset.horizonR, preset.horizonG, preset.horizonB);
    this.options.skyNadir.set(preset.nadirR, preset.nadirG, preset.nadirB);
    this.options.sunColour.set(preset.sunR, preset.sunG, preset.sunB);
    this.sunDirNormalized.set(preset.sunX, preset.sunY, preset.sunZ).normalize();
    this.options.sunDir.set(this.sunDirNormalized);
    this.options.cloudColour.set(preset.cloudR, preset.cloudG, preset.cloudB);
    this.options.time = timeSeconds;
    this.options.cloudCoverage = preset.cloudCoverage;
    this.options.starIntensity = preset.starIntensity;
    this.options.brightness = brightness;

    api.translucency(null);
    api.backfaceCulling(false);
    api.enableDepthTest(DepthComparator.LESS_THAN_OR_EQUAL);

    this.shader.use();
    this.options.apply();
    quad.draw();
  }
}
