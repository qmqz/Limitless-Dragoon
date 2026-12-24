package legend.core.renderer;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static legend.core.GameEngine.CONFIG;
import static legend.game.modding.coremod.CoreMod.COLOURS_CONFIG;
import static legend.game.modding.coremod.CoreMod.COLOURS_STRENGTH_CONFIG;
import static legend.game.modding.coremod.CoreMod.FILM_LOOK_CONFIG;
import static legend.game.modding.coremod.CoreMod.FILM_LOOK_CORNERS_CONFIG;
import static legend.game.modding.coremod.CoreMod.FILM_LOOK_GRAIN_CONFIG;
import static legend.game.modding.coremod.CoreMod.GLOW_CONFIG;
import static legend.game.modding.coremod.CoreMod.GLOW_STRENGTH_CONFIG;
import static legend.game.modding.coremod.CoreMod.PLAYSTATION_LOOK_CONFIG;
import static legend.game.modding.coremod.CoreMod.PLAYSTATION_LOOK_LINES_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHARPEN_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHARPEN_STRENGTH_CONFIG;
import static legend.game.modding.coremod.CoreMod.SMOOTH_EDGES_CONFIG;

/**
 * Optional effects that are applied to the game world, but not to menus, text or the HUD. The world is drawn into {@link #begin a separate buffer},
 * {@link #finish} runs the effects and puts the result in the real one, and everything else is then drawn on top of that.
 */
class WorldEffects {
  static final ShaderType<ShaderOptionsWorldEffects> COPY_SHADER = shader("copy");
  static final ShaderType<ShaderOptionsWorldEffects> SMOOTH_SHADER = shader("smooth", "pixel");
  static final ShaderType<ShaderOptionsWorldEffects> SHARPEN_SHADER = shader("sharpen", "pixel", "strength");
  static final ShaderType<ShaderOptionsWorldEffects> LOOK_SHADER = shader("look", "pixel", "blurScale", "glow", "colours", "grain", "corners", "grainSize", "seed");
  static final ShaderType<ShaderOptionsWorldEffects> PLAYSTATION_SHADER = shader("ps1", "resolution");

  private static ShaderType<ShaderOptionsWorldEffects> shader(final String name, final String... uniforms) {
    return new ShaderType<>(
      options -> RenderEngine.loadShader("World " + name, "post", "world_" + name, options),
      shader -> {
        shader.use();
        shader.uniformInt("screen").set(0);

        if("look".equals(name)) {
          for(int i = 0; i < 4; i++) {
            shader.uniformInt("blur" + i).set(i + 1);
          }
        }

        return () -> new ShaderOptionsWorldEffects(shader, Set.of(uniforms));
      }
    );
  }

  private record Pass(Shader<ShaderOptionsWorldEffects> shader, ShaderOptionsWorldEffects options) {
    private static Pass of(final ShaderType<ShaderOptionsWorldEffects> type) {
      final Shader<ShaderOptionsWorldEffects> shader = ShaderManager.addShader(type);
      return new Pass(shader, shader.makeOptions());
    }
  }

  private Pass copy;
  private Pass smooth;
  private Pass sharpen;
  private Pass look;
  private Pass playstation;

  private boolean smoothEnabled;
  private float sharpenStrength;
  private float glowStrength;
  private float coloursStrength;
  private float grainStrength;
  private float cornersStrength;
  /** 0 if disabled */
  private int playstationLines;

  /** The first one is what the world is drawn into */
  private final Texture[] textures = new Texture[2];
  private final FrameBuffer[] buffers = new FrameBuffer[2];
  /** Each one is half the size of the previous, starting from half the size of the screen */
  private final List<Texture> smallTextures = new ArrayList<>();
  private final List<FrameBuffer> smallBuffers = new ArrayList<>();
  private Texture depthTexture;

  void init() {
    this.copy = Pass.of(COPY_SHADER);
    this.smooth = Pass.of(SMOOTH_SHADER);
    this.sharpen = Pass.of(SHARPEN_SHADER);
    this.look = Pass.of(LOOK_SHADER);
    this.playstation = Pass.of(PLAYSTATION_SHADER);
  }

  /** @return False if the settings aren't available yet */
  boolean loadConfig() {
    if(!GLOW_CONFIG.isValid()) {
      return false;
    }

    this.smoothEnabled = CONFIG.getConfig(SMOOTH_EDGES_CONFIG.get());
    this.sharpenStrength = CONFIG.getConfig(SHARPEN_CONFIG.get()) ? CONFIG.getConfig(SHARPEN_STRENGTH_CONFIG.get()) : 0.0f;
    this.glowStrength = CONFIG.getConfig(GLOW_CONFIG.get()) ? CONFIG.getConfig(GLOW_STRENGTH_CONFIG.get()) : 0.0f;
    this.coloursStrength = CONFIG.getConfig(COLOURS_CONFIG.get()) ? CONFIG.getConfig(COLOURS_STRENGTH_CONFIG.get()) : 0.0f;
    this.grainStrength = CONFIG.getConfig(FILM_LOOK_CONFIG.get()) ? CONFIG.getConfig(FILM_LOOK_GRAIN_CONFIG.get()) : 0.0f;
    this.cornersStrength = CONFIG.getConfig(FILM_LOOK_CONFIG.get()) ? CONFIG.getConfig(FILM_LOOK_CORNERS_CONFIG.get()) : 0.0f;
    this.playstationLines = CONFIG.getConfig(PLAYSTATION_LOOK_CONFIG.get()) ? Math.round(CONFIG.getConfig(PLAYSTATION_LOOK_LINES_CONFIG.get())) : 0;
    return true;
  }

  private boolean hasLook() {
    return this.glowStrength > 0.0f || this.coloursStrength > 0.0f || this.grainStrength > 0.0f || this.cornersStrength > 0.0f;
  }

  private int passCount() {
    return (this.smoothEnabled ? 1 : 0) + (this.sharpenStrength > 0.0f ? 1 : 0) + (this.hasLook() ? 1 : 0) + (this.playstationLines > 0 ? 1 : 0);
  }

  boolean isEnabled() {
    return this.passCount() != 0;
  }

  /** Binds the buffer that the world has to be drawn into */
  void begin(final Texture target, final Texture depthTexture) {
    if(this.textures[0] == null || this.textures[0].width != target.width || this.textures[0].height != target.height || this.depthTexture != depthTexture) {
      this.delete();
      this.depthTexture = depthTexture;
      this.textures[0] = makeTexture("World effects 0", target.width, target.height);
      this.buffers[0] = FrameBuffer.create("World effects 0", builder -> {
        builder.attachment(FrameBufferAttachmentType.COLOUR, this.textures[0]);
        builder.attachment(FrameBufferAttachmentType.DEPTH, depthTexture);
      });
    }

    this.buffers[0].bind();
  }

  /** Runs the effects on what has been drawn since {@link #begin}. The target buffer is left bound so that drawing can carry on. */
  void finish(final RenderApi api, final Mesh quad, final FrameBuffer target) {
    api.invalidateDepth();
    final int width = this.textures[0].width;
    final int height = this.textures[0].height;

    api.wireframe(false);
    api.disableDepthTest();
    api.translucency(null);
    api.backfaceCulling(false);

    int remaining = this.passCount();
    int source = 0;

    if(this.smoothEnabled) {
      this.smooth.shader.use();
      this.smooth.options.pixel.set(1.0f / width, 1.0f / height);
      source = this.draw(api, quad, target, source, --remaining);
    }

    if(this.sharpenStrength > 0.0f) {
      this.sharpen.shader.use();
      this.sharpen.options.pixel.set(1.0f / width, 1.0f / height);
      this.sharpen.options.strength.set(this.sharpenStrength);
      source = this.draw(api, quad, target, source, --remaining);
    }

    if(this.hasLook()) {
      // The glow should be equally wide at every resolution
      final int firstBlur = Math.max(1, halvings(height, 270));

      if(this.glowStrength > 0.0f) {
        this.shrink(api, quad, source, firstBlur + 3);
      }

      this.look.shader.use();
      this.look.options.pixel.set(1.0f / width, 1.0f / height);
      this.look.options.blurScale.set(1 << firstBlur);
      this.look.options.glow.set(this.glowStrength);
      this.look.options.colours.set(this.coloursStrength);
      this.look.options.grain.set(this.grainStrength);
      this.look.options.corners.set(this.cornersStrength);
      this.look.options.grainSize.set(Math.max(1.0f, height / 1080.0f));
      this.look.options.seed.set((int)(System.nanoTime() / 41_666_667L % 512L));

      if(this.glowStrength > 0.0f) {
        for(int i = 0; i < 4; i++) {
          this.smallTextures.get(firstBlur - 1 + i).use(i + 1);
        }
      }

      source = this.draw(api, quad, target, source, --remaining);
    }

    if(this.playstationLines > 0) {
      final int lines = Math.min(this.playstationLines, height);
      // Average out the detail that's too small to see first or it'd shimmer
      final int halvings = halvings(height, lines) - 1;

      if(halvings > 0) {
        this.shrink(api, quad, source, halvings);
      }

      this.playstation.shader.use();
      this.playstation.options.resolution.set(Math.round((float)lines * width / height), lines);
      target.bind();
      api.viewport(0, 0, width, height);
      (halvings > 0 ? this.smallTextures.get(halvings - 1) : this.textures[source]).use();
      quad.draw();
    }

    // These are about to be drawn into again
    api.unbindTexture();
  }

  /** @return The index of the texture that was drawn into */
  private int draw(final RenderApi api, final Mesh quad, final FrameBuffer target, final int source, final int remaining) {
    final int destination = 1 - source;

    if(remaining == 0) {
      target.bind();
    } else {
      if(this.buffers[destination] == null) {
        this.textures[destination] = makeTexture("World effects " + destination, this.textures[0].width, this.textures[0].height);
        this.buffers[destination] = FrameBuffer.create("World effects " + destination, builder -> builder.attachment(FrameBufferAttachmentType.COLOUR, this.textures[destination]));
      }

      this.buffers[destination].bind();
    }

    api.viewport(0, 0, this.textures[0].width, this.textures[0].height);
    this.textures[source].use();
    quad.draw();
    return destination;
  }

  private void shrink(final RenderApi api, final Mesh quad, final int source, final int count) {
    this.copy.shader.use();
    Texture previous = this.textures[source];

    for(int i = 0; i < count; i++) {
      if(this.smallTextures.size() <= i) {
        final Texture texture = makeTexture("World effects small " + i, Math.max(1, previous.width / 2), Math.max(1, previous.height / 2));
        this.smallTextures.add(texture);
        this.smallBuffers.add(FrameBuffer.create(texture.name, builder -> builder.attachment(FrameBufferAttachmentType.COLOUR, texture)));
      }

      final Texture texture = this.smallTextures.get(i);
      this.smallBuffers.get(i).bind();
      api.viewport(0, 0, texture.width, texture.height);
      previous.use();
      quad.draw();
      previous = texture;
    }
  }

  /** How many times the size has to be halved to get close to the target */
  static int halvings(final int size, final int target) {
    return Math.max(0, (int)Math.round(Math.log((double)size / target) / Math.log(2.0)));
  }

  private static Texture makeTexture(final String name, final int width, final int height) {
    final Texture texture = Texture.create(name, builder -> {
      builder.size(width, height);
      builder.internalFormat(TextureInternalFormat.RGBA_8);
      builder.dataFormat(TextureDataFormat.RGBA);
      builder.dataType(TextureDataType.UBYTE);
      builder.minFilter(true);
      builder.magFilter(true);
      builder.wrapS(false);
      builder.wrapT(false);
    });
    texture.persistent = true;
    return texture;
  }

  /** Can be used again afterwards */
  void delete() {
    for(int i = 0; i < this.buffers.length; i++) {
      if(this.buffers[i] != null) {
        this.buffers[i].delete();
        this.textures[i].delete();
        this.buffers[i] = null;
        this.textures[i] = null;
      }
    }

    this.smallBuffers.forEach(FrameBuffer::delete);
    this.smallBuffers.clear();
    this.smallTextures.forEach(Texture::delete);
    this.smallTextures.clear();
    this.depthTexture = null;
  }
}
