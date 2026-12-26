package legend.core.renderer;

import javafx.application.Application;
import javafx.application.Platform;
import legend.core.Config;
import legend.core.LitModel;
import legend.core.MathHelper;
import legend.core.QueuePool;
import legend.core.Version;
import legend.core.gpu.Bpp;
import legend.core.gte.MV;
import legend.core.lang.RawText;
import legend.core.platform.SdlWindow;
import legend.core.platform.Window;
import legend.core.platform.WindowEvents;
import legend.core.platform.input.InputAction;
import legend.core.platform.input.InputKey;
import legend.core.platform.input.InputMod;
import legend.game.combat.Battle;
import legend.game.debugger.Debugger;
import legend.game.modding.events.config.ConfigLoadedEvent;
import legend.game.modding.events.config.ConfigUpdatedEvent;
import legend.game.scripting.FlowControl;
import legend.game.scripting.RunningScript;
import legend.game.scripting.ScriptDescription;
import legend.game.scripting.ScriptParam;
import legend.game.ui.GameOverlay;
import legend.turnorder.TurnOrderMod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.legendofdragoon.modloader.events.EventListener;
import org.lwjgl.BufferUtils;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.FloatBuffer;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import static legend.core.GameEngine.CONFIG;
import static legend.core.GameEngine.EVENTS;
import static legend.core.GameEngine.GTE;
import static legend.core.GameEngine.MODS;
import static legend.core.GameEngine.PLATFORM;
import static legend.core.GameEngine.RENDERER;
import static legend.core.MathHelper.PI;
import static legend.game.EngineStates.currentEngineState_8004dd04;
import static legend.game.Graphics.worldToScreenMatrix_800c3548;
import static legend.game.modding.coremod.CoreMod.DISABLE_MOUSE_INPUT_CONFIG;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_DEBUG_FRAME_ADVANCE;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_DEBUG_FRAME_ADVANCE_HOLD;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_DEBUG_OPEN_DEBUGGER;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_DEBUG_PAUSE;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_DEBUG_RELOAD_SHADERS;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_DEBUG_TOGGLE_WIREFRAME;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_FREECAM_BACKWARD;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_FREECAM_DOWN;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_FREECAM_FORWARD;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_FREECAM_LEFT;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_FREECAM_RIGHT;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_FREECAM_TOGGLE;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_FREECAM_UP;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_GENERAL_SLOW_DOWN;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_GENERAL_SPEED_UP;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_GENERAL_TOGGLE_FULLSCREEN;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_GENERAL_TOGGLE_SPEED;
import static legend.game.modding.coremod.CoreMod.INPUT_ACTION_GENERAL_TURBO;
import static legend.game.modding.coremod.CoreMod.RESOLUTION_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_ABERRATION_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_BLOOM_INTENSITY_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_BLOOM_RADIUS_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_BLOOM_THRESHOLD_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_BRIGHTNESS_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_DISCOLOUR_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_EDGE_WARP_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_ENABLE_CRT_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_GRILLE_OPACITY_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_NOISE_OPACITY_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_NOISE_SPEED_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_PIXELATE_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_ROLL_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_ROLL_INTENSITY_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_ROLL_SIZE_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_ROLL_SPEED_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_ROLL_VARIATION_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_SCANLINES_OPACITY_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_STATIC_INTENSITY_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_VIGNETTE_INTENSITY_CONFIG;
import static legend.game.modding.coremod.CoreMod.SHADER_VIGNETTE_OPACITY_CONFIG;
import static legend.game.modding.coremod.CoreMod.WIDESCREEN_MODE_CONFIG;

public class RenderEngine {
  private static final Logger LOGGER = LogManager.getFormatterLogger(RenderEngine.class);
  private static final int TRANSFORMS2_FLOATS_PER_MODEL = 4 * 4 + 4;
  private static final int LIGHT_FLOATS_PER_MODEL = 4 * 4 + 3 * 4 + 4;

  /** Pluggable UI/overlay pass executed on the backbuffer after CRT/post-processing. */
  @FunctionalInterface
  public interface PostProcessOverlayPass {
    void render(int viewportX, int viewportY, int viewportWidth, int viewportHeight);
  }

  /** Optional CRT pixelation exclusion rect provider returning {@code [minX, minY, maxX, maxY]} UVs. */
  @FunctionalInterface
  public interface CrtExclusionBoundsProvider {
    boolean getBounds(float[] outBounds);
  }

  public static boolean vramViewer;
  /** @deprecated Legacy compatibility field for pre-37b8d51ae mods (0 = OpenGL, 2 = VRAM viewer). */
  @Deprecated
  public static int legacyMode;

  private final List<RenderBatch> batches = new ArrayList<>();
  private final RenderBatch mainBatch;
  public final ScissorStack scissorStack;
  private RenderApi api;

  private Camera camera2d;
  private Camera camera3d;
  private Window window;
  private ShaderUniformBuffer transformsUniform;
  private ShaderUniformBuffer transforms2Uniform;
  private ShaderUniformBuffer lightUniform;
  private ShaderUniformBuffer projectionUniform;
  ShaderUniformBuffer scissorUniform;
  private ShaderUniformBuffer clutAnimationUniform;
  private final FloatBuffer transformsBuffer = BufferUtils.createFloatBuffer(4 * 4 * 2);
  private final FloatBuffer transforms2Buffer = BufferUtils.createFloatBuffer((4 * 4 + 4) * 128);
  private final FloatBuffer lightBuffer = BufferUtils.createFloatBuffer((4 * 4 + 3 * 4 + 4) * 128); // 3*4 since glsl std140 means mat3's are basically 3 vec4s
  private final FloatBuffer projectionBuffer = BufferUtils.createFloatBuffer(4);
  final FloatBuffer scissorBuffer = BufferUtils.createFloatBuffer(4);
  private final FloatBuffer clutAnimationBuffer = BufferUtils.createFloatBuffer(2 * 2 * 1024); // 2 sets of 2 vectors
  private int clutAnimationBufferIndex;
  /** The last vectors of the CLUT animations are the distances that textures have left to scroll, see battle_tmd.fsh */
  private static final int TEXTURE_SCROLL_SIZE = (1 + FrameInterpolator.MAX_TEXTURE_SCROLLS) * 4;
  private final int textureScrollOffset = this.clutAnimationBuffer.capacity() - TEXTURE_SCROLL_SIZE;
  private boolean frameSkip = true;
  private SdlWindow.VsyncMode vsyncMode = SdlWindow.VsyncMode.OFF;
  private TurnOrderMod turnOrderMod;
  private boolean turnOrderModSearched;
  private final List<PostProcessOverlayPass> postProcessOverlayPasses = new ArrayList<>();
  @Nullable
  private CrtExclusionBoundsProvider crtExclusionBoundsProvider;
  private final float[] crtExclusionBounds = new float[4];
  private final int[] viewportScratch = new int[4];
  private final int[] copySavedState = new int[5];
  @Nullable
  private Mesh copyQuad;
  @Nullable
  private Shader<CopyShaderOptions> copyShader;
  @Nullable
  private CopyShaderOptions copyShaderOptions;

  // Cached config values invalidated by ConfigUpdatedEvent / ConfigLoadedEvent
  private boolean configCacheValid;
  private WidescreenMode cachedWidescreenMode = WidescreenMode.WIDESCREEN;
  private Resolution cachedResolution = Resolution.NATIVE;
  private boolean cachedDisableMouseInput;
  private boolean cachedEnableCrt;
  private float cachedScanlinesOpacity;
  private float cachedGrilleOpacity;
  private PixelateMode cachedPixelateMode = PixelateMode.NONE;
  private boolean cachedRoll;
  private float cachedRollSpeed;
  private float cachedRollSize;
  private float cachedRollVariation;
  private float cachedRollIntensity;
  private float cachedNoiseOpacity;
  private float cachedNoiseSpeed;
  private float cachedStaticIntensity;
  private float cachedAberration;
  private float cachedBrightness = 1.1f;
  private boolean cachedDiscolour;
  private float cachedEdgeWarp;
  private float cachedVignetteIntensity;
  private float cachedVignetteOpacity;
  private float cachedBloomIntensity;
  private float cachedBloomThreshold;
  private float cachedBloomRadius = 4.0f;
  private boolean cachedShowTurnOrder;
  private boolean snapOrthoToPixels;
  private boolean crtConfigUniformsDirty = true;
  private int lastCrtWindowWidth = -1;
  private int lastCrtWindowHeight = -1;

  private final WorldEffects worldEffects = new WorldEffects();
  /** 2D models at least this far away are part of the world, or negative if there's no world to apply effects to */
  private float worldDepth = -1.0f;

  public static final ShaderType<SimpleShaderOptions> SIMPLE_SHADER = new ShaderType<>(
    options -> loadShader("Simple", "simple", "simple", options),
    shader -> {
      shader.bindUniformBlock("transforms", ShaderUniformBuffer.TRANSFORM);
      shader.bindUniformBlock("transforms2", ShaderUniformBuffer.TRANSFORM2);
      final ShaderUniformVec2 shiftUv = shader.uniformVec2("shiftUv");
      final ShaderUniformVec4 recolour = shader.uniformVec4("recolour");
      return () -> new SimpleShaderOptions(shiftUv, recolour);
    }
  );

  public static final ShaderType<CopyShaderOptions> COPY_SHADER = new ShaderType<>(
    options -> loadShader("Copy", "copy", "copy", options),
    shader -> {
      final ShaderUniformMat4 projection = shader.uniformMat4("projection");
      return () -> new CopyShaderOptions(projection);
    }
  );

  public static final ShaderType<ShaderOptionsStandard> STANDARD_SHADER = new ShaderType<>(
    options -> loadShader("Standard", "standard", "standard", options),
    shader -> {
      shader.use();
      shader.uniformInt("tex24").set(0);
      shader.uniformInt("tex15").set(1);
      shader.bindUniformBlock("transforms", ShaderUniformBuffer.TRANSFORM);
      shader.bindUniformBlock("transforms2", ShaderUniformBuffer.TRANSFORM2);
      shader.bindUniformBlock("lighting", ShaderUniformBuffer.LIGHTING);
      shader.bindUniformBlock("projectionInfo", ShaderUniformBuffer.PROJECTION_INFO);
      shader.bindUniformBlock("scissor", ShaderUniformBuffer.SCISSOR);
      shader.bindUniformBlock("clutAnimation", ShaderUniformBuffer.CLUT_ANIMATION);
      final ShaderUniformFloat modelIndex = shader.uniformFloat("modelIndex");
      final ShaderUniformVec3 recolour = shader.uniformVec3("recolour");
      final ShaderUniformVec2 uvOffset = shader.uniformVec2("uvOffset");
      final ShaderUniformVec2 clutOverride = shader.uniformVec2("clutOverride");
      final ShaderUniformVec2 tpageOverride = shader.uniformVec2("tpageOverride");
      final ShaderUniformFloat discardTranslucency = shader.uniformFloat("discardTranslucency");
      final ShaderUniformFloat translucency = shader.uniformFloat("translucency");
      final ShaderUniformFloat alpha = shader.uniformFloat("alpha");
      final ShaderUniformFloat useTextureAlpha = shader.uniformFloat("useTextureAlpha");
      return () -> new ShaderOptionsStandard(modelIndex, recolour, uvOffset, clutOverride, tpageOverride, discardTranslucency, translucency, alpha, useTextureAlpha);
    }
  );

  public static final ShaderType<ShaderOptionsTmd> TMD_SHADER = new ShaderType<>(
    options -> loadShader("TMD", "tmd", "tmd", "tmd", options),
    shader -> {
      shader.use();
      shader.uniformInt("tex24").set(0);
      shader.uniformInt("tex15").set(1);
      shader.bindUniformBlock("transforms", ShaderUniformBuffer.TRANSFORM);
      shader.bindUniformBlock("transforms2", ShaderUniformBuffer.TRANSFORM2);
      shader.bindUniformBlock("lighting", ShaderUniformBuffer.LIGHTING);
      shader.bindUniformBlock("projectionInfo", ShaderUniformBuffer.PROJECTION_INFO);
      shader.bindUniformBlock("scissor", ShaderUniformBuffer.SCISSOR);
      shader.bindUniformBlock("clutAnimation", ShaderUniformBuffer.CLUT_ANIMATION);
      final ShaderUniformFloat modelIndex = shader.uniformFloat("modelIndex");
      final ShaderUniformVec3 recolour = shader.uniformVec3("recolour");
      final ShaderUniformVec2 uvOffset = shader.uniformVec2("uvOffset");
      final ShaderUniformVec2 clutOverride = shader.uniformVec2("clutOverride");
      final ShaderUniformVec2 tpageOverride = shader.uniformVec2("tpageOverride");
      final ShaderUniformFloat discardTranslucency = shader.uniformFloat("discardTranslucency");
      final ShaderUniformInt tmdTranslucency = shader.uniformInt("tmdTranslucency");
      final ShaderUniformInt usePs1Depth = shader.uniformInt("usePs1Depth");
      return () -> new ShaderOptionsTmd(modelIndex, recolour, uvOffset, clutOverride, tpageOverride, discardTranslucency, tmdTranslucency, usePs1Depth);
    }
  );

  public static final ShaderType<ShaderOptionsBattleTmd> BATTLE_TMD_SHADER = new ShaderType<>(
    options -> loadShader("Battle TMD", "battle_tmd", "tmd", "battle_tmd", options),
    shader -> {
      shader.use();
      shader.uniformInt("tex24").set(0);
      shader.uniformInt("tex15").set(1);
      shader.bindUniformBlock("transforms", ShaderUniformBuffer.TRANSFORM);
      shader.bindUniformBlock("transforms2", ShaderUniformBuffer.TRANSFORM2);
      shader.bindUniformBlock("lighting", ShaderUniformBuffer.LIGHTING);
      shader.bindUniformBlock("projectionInfo", ShaderUniformBuffer.PROJECTION_INFO);
      shader.bindUniformBlock("scissor", ShaderUniformBuffer.SCISSOR);
      shader.bindUniformBlock("clutAnimation", ShaderUniformBuffer.CLUT_ANIMATION);
      final ShaderUniformFloat modelIndex = shader.uniformFloat("modelIndex");
      final ShaderUniformVec3 recolour = shader.uniformVec3("recolour");
      final ShaderUniformVec2 uvOffset = shader.uniformVec2("uvOffset");
      final ShaderUniformVec2 clutOverride = shader.uniformVec2("clutOverride");
      final ShaderUniformVec2 tpageOverride = shader.uniformVec2("tpageOverride");
      final ShaderUniformFloat discardTranslucency = shader.uniformFloat("discardTranslucency");
      final ShaderUniformInt tmdTranslucency = shader.uniformInt("tmdTranslucency");
      final ShaderUniformInt usePs1Depth = shader.uniformInt("usePs1Depth");
      final ShaderUniformInt ctmdFlags = shader.uniformInt("ctmdFlags");
      final ShaderUniformVec3 battleColour = shader.uniformVec3("battleColour");
      return () -> new ShaderOptionsBattleTmd(modelIndex, recolour, uvOffset, clutOverride, tpageOverride, discardTranslucency, tmdTranslucency, usePs1Depth, ctmdFlags, battleColour);
    }
  );

  public static final ShaderType<ShaderOptionsScreen> SCREEN_SHADER = new ShaderType<>(
    options -> loadShader("Post", "post", "screen", options),
    shader -> {
      final ShaderUniformInt enableCrt = shader.uniformInt("enableCrt");
      final ShaderUniformFloat time = shader.uniformFloat("time");
      final ShaderUniformFloat scanlinesOpacity = shader.uniformFloat("scanlines_opacity");
      final ShaderUniformFloat scanlinesWidth = shader.uniformFloat("scanlines_width");
      final ShaderUniformFloat grilleOpacity = shader.uniformFloat("grille_opacity");
      final ShaderUniformVec2 resolution = shader.uniformVec2("resolution");
      final ShaderUniformInt pixelate = shader.uniformInt("pixelate");
      final ShaderUniformInt roll = shader.uniformInt("roll");
      final ShaderUniformFloat rollSpeed = shader.uniformFloat("roll_speed");
      final ShaderUniformFloat rollSize = shader.uniformFloat("roll_size");
      final ShaderUniformFloat rollVariation = shader.uniformFloat("roll_variation");
      final ShaderUniformFloat distortIntensity = shader.uniformFloat("distort_intensity");
      final ShaderUniformFloat noiseOpacity = shader.uniformFloat("noise_opacity");
      final ShaderUniformFloat noiseSpeed = shader.uniformFloat("noise_speed");
      final ShaderUniformFloat staticNoiseIntensity = shader.uniformFloat("static_noise_intensity");
      final ShaderUniformFloat aberration = shader.uniformFloat("aberration");
      final ShaderUniformFloat brightness = shader.uniformFloat("brightness");
      final ShaderUniformInt discolour = shader.uniformInt("discolor");
      final ShaderUniformFloat warpAmount = shader.uniformFloat("warp_amount");
      final ShaderUniformFloat vignetteIntensity = shader.uniformFloat("vignette_intensity");
      final ShaderUniformFloat vignetteOpacity = shader.uniformFloat("vignette_opacity");
      final ShaderUniformFloat bloomIntensity = shader.uniformFloat("bloom_intensity");
      final ShaderUniformFloat bloomThreshold = shader.uniformFloat("bloom_threshold");
      final ShaderUniformFloat bloomRadius = shader.uniformFloat("bloom_radius");
      final ShaderUniformVec4 turnOrderBounds = shader.uniformVec4("turn_order_bounds");
      return () -> new ShaderOptionsScreen(enableCrt, time, scanlinesOpacity, scanlinesWidth, grilleOpacity, resolution, pixelate, roll, rollSpeed, rollSize, rollVariation, distortIntensity, noiseOpacity, noiseSpeed, staticNoiseIntensity, aberration, brightness, discolour, warpAmount, vignetteIntensity, vignetteOpacity, bloomIntensity, bloomThreshold, bloomRadius, turnOrderBounds);
    }
  );

  private final OverworldSkybox overworldSkybox = new OverworldSkybox();
  private final long skyboxStartNanos = System.nanoTime();
  private int overworldSkyboxContinent;
  private float overworldSkyboxBrightness;
  private boolean disablePs1NearCull;

  private static final int RENDER_BUFFER_COUNT = 2;
  Shader<ShaderOptionsStandard> standardShader;
  ShaderOptionsStandard standardShaderOptions;
  Shader<ShaderOptionsTmd> tmdShader;
  ShaderOptionsTmd tmdShaderOptions;
  Shader<ShaderOptionsBattleTmd> battleTmdShader;
  ShaderOptionsBattleTmd battleTmdShaderOptions;
  private final FrameBuffer[] renderBuffers = new FrameBuffer[RENDER_BUFFER_COUNT];
  private final Texture[] renderTextures = new Texture[RENDER_BUFFER_COUNT];
  private Texture depthTexture;
  private Mesh postQuad;
  private int renderBufferIndex;
  /** Set when resizing the window so that the render buffers will be resized on the next frame */
  private boolean resizeRenderBuffers;

  // Plain quads
  public final Map<Translucency, Obj> plainQuads = new EnumMap<>(Translucency.class);
  public Obj opaqueQuad;
  // Simple quads
  public Obj centredQuadOpaque;
  public Obj centredQuadBPlusF;
  public Obj centredQuadBMinusF;
  // Line box (reticles)
  public Obj lineBox;
  public Obj lineBoxBPlusF;
  // Render buffer
  public Obj renderBufferQuad;

  /** The actual width for rendering (taking into account resolution config) */
  private int renderWidth;
  /** The actual height for rendering (taking into account resolution config) */
  private int renderHeight;
  private float renderAspectRatio;

  private long lastFrame;
  private double vsyncCount;
  private final long[] frameTimes = new long[60];
  /** Recent frame times in nanoseconds, for the Android performance overlay */
  private final long[] frameTimeHistory = new long[120];
  private int frameTimeHistoryIndex;
  private int frameTimeHistoryCount;
  private int fpsIndex;
  private float currentFps;

  private Runnable renderCallback = () -> { };

  private static final float MOVE_SPEED = 0.96f;
  private static final float MOUSE_SPEED = 0.00175f;

  private float yaw;
  private float pitch;

  private boolean allowMovement;

  private boolean movingLeft;
  private boolean movingRight;
  private boolean movingForward;
  private boolean movingBackward;
  private boolean movingUp;
  private boolean movingDown;

  private boolean wireframeMode;

  private boolean togglePause;
  private boolean paused;
  private boolean frameAdvanceSingle;
  private boolean frameAdvance;
  private boolean reloadShaders;
  private boolean turboActive;

  private int frameSkipIndex;

  private final FrameInterpolator interpolator = new FrameInterpolator();
  /** True if the frame being rendered (or the last one that was) only repeats the last tick, i.e. the game didn't run */
  private boolean interpolatedFrame;

  private final Deque<Runnable> tasks = new LinkedList<>();

  public RenderEngine() {
    this.mainBatch = new RenderBatch(this, this.lightBuffer);
    this.scissorStack = new ScissorStack(this, this.mainBatch);
  }

  public RenderApi api() {
    return this.api;
  }

  /**
   * Adds a new render batch. Batches will be rendered in the order that they are
   * added. Depth buffer is cleared between batches, so each batch will be rendered
   * on top of the previous one. Use the returned {@link RenderBatch} to queue
   * models into this batch. Render batches have their own projections, widescreen
   * config, etc. and will need to be configured separately if desired. They start
   * out with a copy of the main render batch's config when they are created.
   */
  public RenderBatch addBatch() {
    final RenderBatch batch = new RenderBatch(this, this.mainBatch, this.lightBuffer);
    this.batches.add(batch);
    return batch;
  }

  private void resetBatches() {
    this.mainBatch.reset();

    for(int i = 0; i < this.batches.size(); i++) {
      this.batches.get(i).reset();
    }
  }

  public float getNativeAspectRatio() {
    return this.mainBatch.nativeAspect;
  }

  /** @deprecated Legacy compatibility method for pre-#2938 mods (such as ScreenFX and Transitions). */
  @Deprecated
  public legend.game.EngineState.RenderMode getRenderMode() {
    if(currentEngineState_8004dd04 instanceof legend.game.submap.SMap
      || currentEngineState_8004dd04 instanceof legend.game.title.Ttle) {
      return legend.game.EngineState.RenderMode.LEGACY;
    }
    return legend.game.EngineState.RenderMode.PERSPECTIVE;
  }

  public float getWidescreenOrthoOffsetX() {
    return this.mainBatch.widescreenOrthoOffsetX;
  }

  public void setProjectionSize(final int width, final int height) {
    this.mainBatch.setProjectionSize(width, height);
    this.updateResolution();
  }

  public int getNativeWidth() {
    return this.mainBatch.getNativeWidth();
  }

  public int getNativeHeight() {
    return this.mainBatch.getNativeHeight();
  }

  public int getRenderWidth() {
    return this.renderWidth;
  }

  public int getRenderHeight() {
    return this.renderHeight;
  }

  public float getRenderAspectRatio() {
    return this.renderAspectRatio;
  }

  public void setProjectionDepth(final float depth) {
    this.mainBatch.setProjectionDepth(depth);
  }

  public void updateProjections() {
    this.ensureConfigCache();
    final int windowWidth = this.window.getWidth();
    final int windowHeight = Math.max(1, this.window.getHeight());
    if(this.cachedWidescreenMode == WidescreenMode.WIDESCREEN) {
      // window aspect ratio multiplied by retail width stretch amount
      this.renderAspectRatio = (windowWidth * this.mainBatch.nativeWidth) / (windowHeight * 320.0f);
    } else {
      this.renderAspectRatio = this.getNativeAspectRatio();
    }

    // Force the internal resolution to an even multiple of 240 to fix lines in the UI
    this.renderHeight = MathHelper.nextMultiple(this.renderHeight, 240);
    this.renderWidth = Math.max(1, (int)(this.renderHeight * this.renderAspectRatio));

    this.api.resize(this.renderWidth, this.renderHeight);

    this.mainBatch.updateProjections();
  }

  public Matrix4f getPerspectiveProjection() {
    return this.mainBatch.perspectiveProjection;
  }

  public WindowEvents events() {
    return this.window.events();
  }

  public Window window() {
    return this.window;
  }

  public Camera camera() {
    return this.camera3d;
  }

  public int getVsyncCount() {
    return (int)this.vsyncCount;
  }

  public float getCurrentFps() {
    return this.currentFps;
  }

  /** Copies the most recent frame times (nanoseconds) into dst, oldest first, and returns how many were written */
  public int copyFrameTimes(final long[] dst) {
    final int count = Math.min(dst.length, this.frameTimeHistoryCount);
    int src = Math.floorMod(this.frameTimeHistoryIndex - count, this.frameTimeHistory.length);
    for(int i = 0; i < count; i++) {
      dst[i] = this.frameTimeHistory[src];
      src = (src + 1) % this.frameTimeHistory.length;
    }
    return count;
  }

  public Runnable setRenderCallback(final Runnable renderCallback) {
    final Runnable oldCallback = this.renderCallback;
    this.renderCallback = renderCallback;
    return oldCallback;
  }

  /** False if something needs each frame to be exactly what the game drew */
  public boolean canInterpolate() {
    return !this.paused && !this.togglePause && !this.allowMovement && !vramViewer;
  }

  /** Pixelation snaps 2D to whole pixels while the game queues it, in between positions would undo that */
  public boolean canInterpolateField() {
    return this.canInterpolate() && !RenderBatch.shouldSnap();
  }

  /**
   * Render this tick as several frames, blending from what was drawn last tick. Has to be called every tick, before anything is queued.
   *
   * @param fps the frame rate that the window has been set to in order to fit this many frames into a tick
   */
  public void interpolateTick(final int frames, final int fps) {
    this.interpolator.request(frames, fps);
  }

  /** Same as {@link #interpolateTick}, but for anything that isn't a battle */
  public void interpolateFieldTick(final int frames, final int fps) {
    this.interpolator.requestField(frames, fps);
  }

  /**
   * Tells interpolation where a scrolling 2D background is this tick, so that everything on top of it stays lined up. If it's a different
   * background than last tick, or if it jumped, nothing is blended.
   */
  public void interpolateScroll(final Object background, final float x, final float y) {
    this.interpolator.scroll(background, x, y);
  }

  /** Smooths out part of a texture being scrolled vertically in VRAM, see {@link FrameInterpolator#scrollTexture} */
  public void interpolateTextureScroll(final int x, final int y, final int w, final int h, final int rows, final int ticks) {
    this.interpolator.scrollTexture(x, y, w, h, rows, ticks);
  }

  /** True if the last frame didn't tick the game, meaning that input hasn't been seen by it yet */
  public boolean isInterpolatedFrame() {
    return this.interpolatedFrame;
  }

  /** Marks everything queued by {@code render} as belonging to {@code owner} so that its motion can be smoothed */
  public void renderInterpolated(final Object owner, final InterpolationMode mode, final Runnable render) {
    if(!this.interpolator.isRequested()) {
      render.run();
      return;
    }

    final int firstModel = this.mainBatch.modelPool.size();
    final int firstOrtho = this.mainBatch.orthoPool.size();

    render.run();

    setInterpolationOwner(this.mainBatch.modelPool, firstModel, owner, mode);
    setInterpolationOwner(this.mainBatch.orthoPool, firstOrtho, owner, mode);
  }

  private static void setInterpolationOwner(final QueuePool<QueuedModel<?, ?>> pool, final int first, final Object owner, final InterpolationMode mode) {
    for(int i = first; i < pool.size(); i++) {
      final QueuedModel<?, ?> model = pool.get(i);
      model.interpolationOwner = owner;
      model.interpolationMode = mode;
    }
  }

  public void setVsyncMode(final SdlWindow.VsyncMode mode) {
    this.vsyncMode = mode;
    if(this.window instanceof final SdlWindow sdlWindow) {
      sdlWindow.setVsyncMode(mode);
      this.vsyncMode = sdlWindow.getVsyncMode();
    }
  }

  public SdlWindow.VsyncMode getVsyncMode() {
    if(this.window instanceof final SdlWindow sdlWindow) {
      return sdlWindow.getVsyncMode();
    }
    return this.vsyncMode;
  }

  public void addPostProcessOverlayPass(final PostProcessOverlayPass pass) {
    if(pass != null && !this.postProcessOverlayPasses.contains(pass)) {
      this.postProcessOverlayPasses.add(pass);
    }
  }

  public void removePostProcessOverlayPass(final PostProcessOverlayPass pass) {
    this.postProcessOverlayPasses.remove(pass);
  }

  public void clearPostProcessOverlayPasses() {
    this.postProcessOverlayPasses.clear();
  }

  public void setCrtExclusionBoundsProvider(@Nullable final CrtExclusionBoundsProvider provider) {
    this.crtExclusionBoundsProvider = provider;
  }

  /** Booting mods clears the event bus. Without this, changed settings (CRT, widescreen, resolution, ...) are ignored from then on. */
  public void onModsBooted() {
    // The first boot happens before init, which does the initial registration
    if(this.api != null) {
      EVENTS.register(this);
      this.configCacheValid = false;
    }
  }

  @EventListener
  public void onConfigUpdated(final ConfigUpdatedEvent event) {
    this.configCacheValid = false;
  }

  @EventListener
  public void onConfigLoaded(final ConfigLoadedEvent event) {
    this.configCacheValid = false;
  }

  private void ensureConfigCache() {
    if(this.configCacheValid) {
      return;
    }

    boolean allReady = true;
    if(WIDESCREEN_MODE_CONFIG.isValid()) {
      this.cachedWidescreenMode = CONFIG.getConfig(WIDESCREEN_MODE_CONFIG.get());
    } else {
      allReady = false;
    }
    if(this.api instanceof final GlCommonBase base) {
      base.setCachedWidescreenMode(this.cachedWidescreenMode);
    }

    if(RESOLUTION_CONFIG.isValid()) {
      this.cachedResolution = CONFIG.getConfig(RESOLUTION_CONFIG.get());
    } else {
      allReady = false;
    }
    if(DISABLE_MOUSE_INPUT_CONFIG.isValid()) {
      this.cachedDisableMouseInput = CONFIG.getConfig(DISABLE_MOUSE_INPUT_CONFIG.get());
    } else {
      allReady = false;
    }

    if(SHADER_ENABLE_CRT_CONFIG.isValid()) {
      this.cachedEnableCrt = CONFIG.getConfig(SHADER_ENABLE_CRT_CONFIG.get());
      this.cachedScanlinesOpacity = CONFIG.getConfig(SHADER_SCANLINES_OPACITY_CONFIG.get());
      this.cachedGrilleOpacity = CONFIG.getConfig(SHADER_GRILLE_OPACITY_CONFIG.get());
      this.cachedPixelateMode = CONFIG.getConfig(SHADER_PIXELATE_CONFIG.get());
      this.cachedRoll = CONFIG.getConfig(SHADER_ROLL_CONFIG.get());
      this.cachedRollSpeed = CONFIG.getConfig(SHADER_ROLL_SPEED_CONFIG.get());
      this.cachedRollSize = CONFIG.getConfig(SHADER_ROLL_SIZE_CONFIG.get());
      this.cachedRollVariation = CONFIG.getConfig(SHADER_ROLL_VARIATION_CONFIG.get());
      this.cachedRollIntensity = CONFIG.getConfig(SHADER_ROLL_INTENSITY_CONFIG.get());
      this.cachedNoiseOpacity = CONFIG.getConfig(SHADER_NOISE_OPACITY_CONFIG.get());
      this.cachedNoiseSpeed = CONFIG.getConfig(SHADER_NOISE_SPEED_CONFIG.get());
      this.cachedStaticIntensity = CONFIG.getConfig(SHADER_STATIC_INTENSITY_CONFIG.get());
      this.cachedAberration = CONFIG.getConfig(SHADER_ABERRATION_CONFIG.get());
      this.cachedBrightness = CONFIG.getConfig(SHADER_BRIGHTNESS_CONFIG.get());
      this.cachedDiscolour = CONFIG.getConfig(SHADER_DISCOLOUR_CONFIG.get());
      this.cachedEdgeWarp = CONFIG.getConfig(SHADER_EDGE_WARP_CONFIG.get());
      this.cachedVignetteIntensity = CONFIG.getConfig(SHADER_VIGNETTE_INTENSITY_CONFIG.get());
      this.cachedVignetteOpacity = CONFIG.getConfig(SHADER_VIGNETTE_OPACITY_CONFIG.get());
      this.cachedBloomIntensity = CONFIG.getConfig(SHADER_BLOOM_INTENSITY_CONFIG.get());
      this.cachedBloomThreshold = CONFIG.getConfig(SHADER_BLOOM_THRESHOLD_CONFIG.get());
      this.cachedBloomRadius = CONFIG.getConfig(SHADER_BLOOM_RADIUS_CONFIG.get());
    } else {
      allReady = false;
    }

    if(!this.worldEffects.loadConfig()) {
      allReady = false;
    }

    if(legend.turnorder.TurnOrderConfigs.SHOW_TURN_ORDER.isValid()) {
      this.cachedShowTurnOrder = CONFIG.getConfig(legend.turnorder.TurnOrderConfigs.SHOW_TURN_ORDER.get());
    } else {
      allReady = false;
    }

    this.snapOrthoToPixels = this.cachedEnableCrt && this.cachedPixelateMode != null && this.cachedPixelateMode != PixelateMode.NONE;
    this.crtConfigUniformsDirty = true;
    this.configCacheValid = allReady;
  }

  public boolean isSnapOrthoToPixels() {
    return this.snapOrthoToPixels;
  }

  public void delete() {
    if(this.postQuad != null) {
      this.postQuad.delete();
      this.postQuad = null;
    }

    if(this.copyQuad != null) {
      this.copyQuad.delete();
      this.copyQuad = null;
    }
    this.copyShader = null;
    this.copyShaderOptions = null;
    this.postProcessOverlayPasses.clear();
    this.crtExclusionBoundsProvider = null;

    if(this.transformsUniform != null) {
      this.transformsUniform.delete();
      this.transformsUniform = null;
    }

    for(int i = 0; i < this.renderBuffers.length; i++) {
      if(this.renderBuffers[i] != null) {
        this.renderBuffers[i].delete();
        this.renderBuffers[i] = null;
      }
    }

    for(int i = 0; i < this.renderTextures.length; i++) {
      if(this.renderTextures[i] != null) {
        this.renderTextures[i].delete();
        this.renderTextures[i] = null;
      }
    }

    if(this.depthTexture != null) {
      this.depthTexture.delete();
      this.depthTexture = null;
    }

    this.worldEffects.delete();

    ShaderManager.delete();
    Obj.deleteObjects();
    Obj.setShouldLog(false);
    Obj.clearObjList(true);
    Obj.setShouldLog(true);
    Texture.deleteTextures();
    Texture.setShouldLog(false);
    Texture.clearTextureList(true);
    Texture.setShouldLog(true);

    if(this.api != null) {
      this.api.shutdown();
    }
  }

  public static <Options extends ShaderOptions> Shader<Options> loadShader(final String name, final String vsh, final String fsh, final Function<Shader<Options>, Supplier<Options>> options) {
    try {
      return RENDERER.api.makeShader(name, Paths.get("gfx/shaders/" + vsh + ".vsh"), Paths.get("gfx/shaders/" + fsh + ".fsh"), options);
    } catch(final IOException e) {
      throw new RuntimeException(e);
    }
  }

  public static <Options extends ShaderOptions> Shader<Options> loadShader(final String name, final String vsh, final String gsh, final String fsh, final Function<Shader<Options>, Supplier<Options>> options) {
    try {
      return RENDERER.api.makeShader(name, Paths.get("gfx/shaders/" + vsh + ".vsh"), Paths.get("gfx/shaders/" + gsh + ".gsh"), Paths.get("gfx/shaders/" + fsh + ".fsh"), options);
    } catch(final IOException e) {
      throw new RuntimeException(e);
    }
  }

  public Texture getLastFrame() {
    return this.renderTextures[Math.floorMod(this.renderBufferIndex - 1, RENDER_BUFFER_COUNT)];
  }

  /** Submit a task to be run at the start of the next frame */
  public void addTask(final Runnable task) {
    synchronized(this.tasks) {
      this.tasks.addLast(task);
    }
  }

  public void init() {
    this.camera2d = new BasicCamera(0.0f, 0.0f);
    this.camera3d = new QuaternionCamera(0.0f, 0.0f, 0.0f);
    this.window = PLATFORM.addWindow(Version.GAME_NAME + ' ' + Version.GAME_VERSION, Config.windowWidth(), Config.windowHeight());
    this.window.events().onClose(PLATFORM::stop);
    this.window.setFpsLimit(60);
    PLATFORM.setInputTickRate(60);

    this.api = this.window.getRenderApi();
    this.api.init();
    EVENTS.register(this);

    final String vsyncProp = System.getProperty("sc.vsync");
    if(vsyncProp != null) {
      switch(vsyncProp.trim().toLowerCase(Locale.ROOT)) {
        case "on", "1", "true" -> this.vsyncMode = SdlWindow.VsyncMode.ON;
        case "adaptive", "-1" -> this.vsyncMode = SdlWindow.VsyncMode.ADAPTIVE;
        case "off", "0", "false" -> this.vsyncMode = SdlWindow.VsyncMode.OFF;
        default -> LOGGER.warn("Unknown sc.vsync mode '%s'; keeping %s", vsyncProp, this.vsyncMode);
      }
    }
    this.setVsyncMode(this.vsyncMode);

    this.window.events().onResize(this::onResize);

    this.window.events().onMouseMove(this::onMouseMove);
    this.window.events().onKeyPress(this::onKeyPress);
    this.window.events().onInputActionPressed(this::onInputActionPressed);
    this.window.events().onInputActionReleased(this::onInputActionReleased);

    ShaderManager.addShader(SIMPLE_SHADER);
    this.copyShader = ShaderManager.addShader(COPY_SHADER);
    final Shader<ShaderOptionsScreen> screenShader = ShaderManager.addShader(SCREEN_SHADER);
    final ShaderOptionsScreen screenShaderOptions = screenShader.makeOptions();
    this.worldEffects.init();
    this.overworldSkybox.init();
    this.standardShader = ShaderManager.addShader(STANDARD_SHADER);
    this.standardShaderOptions = this.standardShader.makeOptions();
    this.tmdShader = ShaderManager.addShader(TMD_SHADER);
    this.tmdShaderOptions = this.tmdShader.makeOptions();
    this.battleTmdShader = ShaderManager.addShader(BATTLE_TMD_SHADER);
    this.battleTmdShaderOptions = this.battleTmdShader.makeOptions();

    this.transformsUniform = this.api.makeUniformBuffer((long)this.transformsBuffer.capacity() * Float.BYTES, ShaderUniformBuffer.TRANSFORM);
    this.transforms2Uniform = ShaderManager.addUniformBuffer("transforms2", this.api.makeUniformBuffer((long)this.transforms2Buffer.capacity() * Float.BYTES, ShaderUniformBuffer.TRANSFORM2));
    this.lightUniform = ShaderManager.addUniformBuffer("lighting", this.api.makeUniformBuffer((long)this.lightBuffer.capacity() * Float.BYTES, ShaderUniformBuffer.LIGHTING));
    this.projectionUniform = ShaderManager.addUniformBuffer("projectionInfo", this.api.makeUniformBuffer((long)this.projectionBuffer.capacity() * Float.BYTES, ShaderUniformBuffer.PROJECTION_INFO));
    this.scissorUniform = ShaderManager.addUniformBuffer("scissor", this.api.makeUniformBuffer((long)this.scissorBuffer.capacity() * Float.BYTES, ShaderUniformBuffer.SCISSOR));
    this.clutAnimationUniform = ShaderManager.addUniformBuffer("clutAnimation", this.api.makeUniformBuffer((long)this.clutAnimationBuffer.capacity() * Float.BYTES, ShaderUniformBuffer.CLUT_ANIMATION));

    this.postQuad = this.api.makeMesh("Screen quad", VertexOrder.TRIANGLES, new float[] {
      -1.0f, -1.0f,  0.0f, 0.0f,
       1.0f, -1.0f,  1.0f, 0.0f,
      -1.0f,  1.0f,  0.0f, 1.0f,
       1.0f,  1.0f,  1.0f, 1.0f,
    }, new int[] {
      0, 3, 2,
      0, 1, 3,
    });

    this.postQuad.attribute(0, 0L, 2, 4);
    this.postQuad.attribute(1, 2L, 2, 4);

    // Build fullscreen fade quads
    for(final Translucency translucency : Translucency.FOR_RENDERING) {
      final Obj obj = new QuadBuilder("Plain Quad " + translucency)
        .translucency(translucency)
        .size(1.0f, 1.0f)
        .build();
      obj.persistent = true;

      this.plainQuads.put(translucency, obj);
    }

    this.opaqueQuad = new QuadBuilder("Plain Quad Opaque")
      .monochrome(1.0f)
      .size(1.0f, 1.0f)
      .build();
    this.opaqueQuad.persistent = true;

    this.centredQuadOpaque = new QuadBuilder("Centred Quad Opaque")
      .monochrome(1.0f)
      .pos(-0.5f, -0.5f, 0.0f)
      .size(1.0f, 1.0f)
      .build();
    this.centredQuadOpaque.persistent = true;

    this.centredQuadBPlusF = new QuadBuilder("Centred Quad B+F")
      .translucency(Translucency.B_PLUS_F)
      .monochrome(1.0f)
      .pos(-0.5f, -0.5f, 0.0f)
      .size(1.0f, 1.0f)
      .build();
    this.centredQuadBPlusF.persistent = true;

    this.centredQuadBMinusF = new QuadBuilder("Centred Quad B-F")
      .translucency(Translucency.B_MINUS_F)
      .monochrome(1.0f)
      .pos(-0.5f, -0.5f, 0.0f)
      .size(1.0f, 1.0f)
      .build();
    this.centredQuadBMinusF.persistent = true;

    this.lineBox = new LineBuilder("Line Box")
      .pos(-0.5f, -0.5f, 0.0f)
      .pos( 0.5f, -0.5f, 0.0f)
      .pos( 0.5f,  0.5f, 0.0f)
      .pos(-0.5f,  0.5f, 0.0f)
      .closed()
      .build();
    this.lineBox.persistent = true;

    this.lineBoxBPlusF = new LineBuilder("Line Box (B+F)")
      .translucency(Translucency.B_PLUS_F)
      .pos(-0.5f, -0.5f, 0.0f)
      .pos( 0.5f, -0.5f, 0.0f)
      .pos( 0.5f,  0.5f, 0.0f)
      .pos(-0.5f,  0.5f, 0.0f)
      .closed()
      .build();
    this.lineBoxBPlusF.persistent = true;

    this.renderBufferQuad = new QuadBuilder("Render buffer")
      .bpp(Bpp.BITS_24)
      .size(1.0f, 1.0f)
      .uv(0.0f, 1.0f)
      .uvSize(1.0f, -1.0f)
      .build();
    this.renderBufferQuad.persistent = true;

    this.window.events().onDraw(() -> {
      this.dropLateFrames();
      this.interpolatedFrame = !this.paused && this.interpolator.hasPendingFrame();

      // Tasks may change things that are still queued for rendering
      if(!this.interpolatedFrame) {
        synchronized(this.tasks) {
          Runnable task;
          while((task = this.tasks.poll()) != null) {
            task.run();
          }
        }
      }

      this.ensureConfigCache();

      // Skipped ticks present the previous texture again. Keep it until we can draw its replacement.
      if(this.resizeRenderBuffers && (this.frameSkipIndex == 0 || this.depthTexture == null)) {
        this.resizeRenderBuffers = false;
        this.resizeRenderBuffers();
      }

      if(this.frameSkipIndex == 0) {
        this.pre();
      }

      if(this.interpolatedFrame) {
        this.interpolator.nextFrame();
      } else {
        this.tickFrame();
      }

      if(!vramViewer) {
        // Gross hack bro
        if(currentEngineState_8004dd04 instanceof final Battle battle && battle._800c6930 != null) {
          this.battleTmdShader.use();
          this.battleTmdShaderOptions.battleColour(battle._800c6930.colour_00);
        }

        final boolean applyEffects = this.worldDepth >= 0.0f && this.worldEffects.isEnabled();

        if(!this.worldEffects.isEnabled()) {
          this.worldEffects.delete();
        }

        if(this.frameSkipIndex == 0) {
          if(applyEffects) {
            this.worldEffects.begin(this.renderTextures[this.renderBufferIndex], this.depthTexture);
          } else {
            this.renderBuffers[this.renderBufferIndex].bind();
          }
          this.api.clear(true, false, false);

          this.interpolator.apply(this.mainBatch, this.camera3d);
          this.uploadTextureScrolls();

          // Render batches
          for(int i = 0; i < this.batches.size(); i++) {
            final RenderBatch batch = this.batches.get(i);
            this.renderBatch(batch, false);
          }

          this.renderBatch(this.mainBatch, applyEffects);

          this.interpolator.restoreCamera(this.mainBatch, this.camera3d);
        }

        this.api.wireframe(false);

        // set render states
        this.api.disableDepthTest();
        this.api.translucency(null);

        // bind backbuffer (discard offscreen depth tile on mobile GPUs first)
        if(this.frameSkipIndex == 0) {
          this.api.invalidateDepth();
        }
        this.api.unbindFramebuffer();
        this.api.clear(false, true, false);

        // use screen shader
        screenShader.use();

        final int windowWidth = this.window.getWidth();
        final int windowHeight = this.window.getHeight();
        final int safeWindowHeight = Math.max(1, windowHeight);

        final boolean enableCrt = this.cachedEnableCrt;
        screenShaderOptions.enableCrt(enableCrt);

        if(enableCrt) {
          screenShaderOptions.time((float)this.vsyncCount / 1000.0f);
          if(this.crtConfigUniformsDirty || windowWidth != this.lastCrtWindowWidth || windowHeight != this.lastCrtWindowHeight) {
            screenShaderOptions.scanlinesOpacity(this.cachedScanlinesOpacity);
            screenShaderOptions.grilleOpacity(this.cachedGrilleOpacity);
            final PixelateMode pixelateMode = this.cachedPixelateMode;
            screenShaderOptions.pixelate(pixelateMode != PixelateMode.NONE);

            final float resWidth;
            final float resHeight;
            switch(pixelateMode) {
              case P240 -> {
                resHeight = 240.0f;
                resWidth = resHeight * ((float)windowWidth / safeWindowHeight);
              }
              case P480 -> {
                resHeight = 480.0f;
                resWidth = resHeight * ((float)windowWidth / safeWindowHeight);
              }
              case P720 -> {
                resHeight = 720.0f;
                resWidth = resHeight * ((float)windowWidth / safeWindowHeight);
              }
              case NATIVE_1_4 -> {
                resWidth = windowWidth / 4.0f;
                resHeight = windowHeight / 4.0f;
              }
              case NATIVE_1_3 -> {
                resWidth = windowWidth / 3.0f;
                resHeight = windowHeight / 3.0f;
              }
              case NATIVE_1_2 -> {
                resWidth = windowWidth / 2.0f;
                resHeight = windowHeight / 2.0f;
              }
              default -> {
                resWidth = windowWidth / 2.0f;
                resHeight = windowHeight / 1.5f;
              }
            }
            screenShaderOptions.resolution(resWidth, resHeight);
            screenShaderOptions.roll(this.cachedRoll);
            screenShaderOptions.rollSpeed(this.cachedRollSpeed);
            screenShaderOptions.rollSize(this.cachedRollSize);
            screenShaderOptions.rollVariation(this.cachedRollVariation);
            screenShaderOptions.distortionIntensity(this.cachedRollIntensity / 10.0f);
            screenShaderOptions.noiseOpacity(this.cachedNoiseOpacity);
            screenShaderOptions.noiseSpeed(this.cachedNoiseSpeed);
            screenShaderOptions.staticIntensity(this.cachedStaticIntensity / 10.0f);
            screenShaderOptions.aberration(this.cachedAberration / 10.0f);
            screenShaderOptions.brightness(this.cachedBrightness);
            screenShaderOptions.discolour(this.cachedDiscolour);
            screenShaderOptions.warpAmount(this.cachedEdgeWarp);
            screenShaderOptions.vignetteIntensity(this.cachedVignetteIntensity);
            screenShaderOptions.vignetteOpacity(this.cachedVignetteOpacity);
            screenShaderOptions.bloomIntensity(this.cachedBloomIntensity);
            screenShaderOptions.bloomThreshold(this.cachedBloomThreshold);
            screenShaderOptions.bloomRadius(this.cachedBloomRadius);
            this.crtConfigUniformsDirty = false;
            this.lastCrtWindowWidth = windowWidth;
            this.lastCrtWindowHeight = windowHeight;
          }
          this.applyCrtExclusionBounds(screenShaderOptions);
        }

        // draw final screen quad using HiDPI pixel dimensions
        GlCommonBase.computeViewportRect(windowWidth, windowHeight, this.cachedWidescreenMode, this.viewportScratch);
        final int offsetX = this.viewportScratch[0];
        final int offsetY = this.viewportScratch[1];
        final int viewportWidth = this.viewportScratch[2];
        final int viewportHeight = this.viewportScratch[3];

        this.api.viewport(offsetX, offsetY, viewportWidth, viewportHeight);

        this.renderTextures[this.renderBufferIndex].use();
        this.postQuad.draw();

        // If we don't unbind the framebuffer textures, window resizing will crash since it has to resize the framebuffer
        this.api.unbindTexture();

        this.runPostProcessOverlayPasses(offsetX, offsetY, viewportWidth, viewportHeight);
      }

      // If we're paused, don't reset the pool so that we keep rendering the same scene over and over again
      if(!this.paused) {
        // If there are more frames to render for this tick, everything that was queued has to stay around. The render buffer doesn't change
        // either, both because what's queued may be using the other one as a texture and so that getLastFrame always returns a finished tick.
        if(!this.interpolator.hasPendingFrame()) {
          this.endTick();
        }

        final long frameTime = System.nanoTime() - this.lastFrame;
        this.lastFrame = System.nanoTime();
        this.vsyncCount += 60.0d * Config.getGameSpeedMultiplier() / Math.max(1, this.window.getFpsLimit());

        final int fpsLimit = Math.max(1, RENDERER.window().getFpsLimit() / Config.getGameSpeedMultiplier());
        this.frameTimeHistory[this.frameTimeHistoryIndex] = frameTime;
        this.frameTimeHistoryIndex = (this.frameTimeHistoryIndex + 1) % this.frameTimeHistory.length;
        this.frameTimeHistoryCount = Math.min(this.frameTimeHistoryCount + 1, this.frameTimeHistory.length);

        final int sampleCount = Math.min(fpsLimit, this.frameTimes.length);
        this.frameTimes[this.fpsIndex % this.frameTimes.length] = frameTime;
        this.fpsIndex = (this.fpsIndex + 1) % sampleCount;

        if(this.fpsIndex == 0) {
          long avg = 0L;
          for(int i = 0; i < sampleCount; i++) {
            avg += this.frameTimes[i];
          }

          if(avg > 0L) {
            this.currentFps = 1_000_000_000.0f * sampleCount / avg;
          }

          if(!Version.isRelease()) {
            RENDERER.window().setTitle("%s %s - FPS: %.2f/%d scale: %.2f res: %dx%d".formatted(Version.GAME_NAME, Version.GAME_VERSION, this.currentFps, fpsLimit, RENDERER.getRenderHeight() / 240.0f, this.getNativeWidth(), this.getNativeHeight()));
          }
        }
      }

      if(this.reloadShaders) {
        this.reloadShaders = false;
        LOGGER.info("Reloading shaders");

        try {
          ShaderManager.reload();
          this.copyShaderOptions = null;
          this.crtConfigUniformsDirty = true;
        } catch(final IOException e) {
          LOGGER.error("Failed to reload shaders", e);
        }
      }

      this.handleMovement();
    });
  }

  private void runPostProcessOverlayPasses(final int viewportX, final int viewportY, final int viewportWidth, final int viewportHeight) {
    for(int i = 0; i < this.postProcessOverlayPasses.size(); i++) {
      this.postProcessOverlayPasses.get(i).render(viewportX, viewportY, viewportWidth, viewportHeight);
    }
  }

  private void applyCrtExclusionBounds(final ShaderOptionsScreen screenShaderOptions) {
    if(this.crtExclusionBoundsProvider == null) {
      this.resolveDefaultCrtExclusionProvider();
    }

    if(this.crtExclusionBoundsProvider != null && this.crtExclusionBoundsProvider.getBounds(this.crtExclusionBounds)) {
      screenShaderOptions.turnOrderBounds(
        this.crtExclusionBounds[0],
        this.crtExclusionBounds[1],
        this.crtExclusionBounds[2],
        this.crtExclusionBounds[3]
      );
    } else {
      screenShaderOptions.turnOrderBounds(0.0f, 0.0f, 0.0f, 0.0f);
    }
  }

  // Legacy fallback adapter preserving TurnOrderMod CRT exclusion until TurnOrderMod registers its own provider
  private void resolveDefaultCrtExclusionProvider() {
    if(this.turnOrderMod == null && !this.turnOrderModSearched && currentEngineState_8004dd04 instanceof Battle) {
      this.turnOrderModSearched = true;
      for(final var container : MODS.getLoadedMods()) {
        if(container.mod instanceof final TurnOrderMod found) {
          this.turnOrderMod = found;
          this.crtExclusionBoundsProvider = outBounds -> {
            if(this.turnOrderMod.isVisible() && currentEngineState_8004dd04 instanceof final Battle battle && !battle.isBattleDisabled() && this.cachedShowTurnOrder) {
              final float xOffset = this.getWidescreenOrthoOffsetX();
              outBounds[0] = 3.5f / (320.0f + xOffset);
              outBounds[1] = (240.0f - 4.0f - this.turnOrderMod.getCurrentHeight()) / 240.0f;
              outBounds[2] = (3.5f + this.turnOrderMod.getCurrentWidth()) / (320.0f + xOffset);
              outBounds[3] = (240.0f - 4.0f) / 240.0f;
              return true;
            }
            return false;
          };
          break;
        }
      }
    }
  }

  private static void uploadUniformRange(final ShaderUniformBuffer uniform, final FloatBuffer buffer, final int floatCount) {
    final int clamped = Math.min(floatCount, buffer.capacity());
    if(clamped <= 0) {
      return;
    }
    try {
      buffer.position(0).limit(clamped);
      uniform.set(0L, buffer);
    } finally {
      buffer.clear();
    }
  }

  private void uploadTextureScrolls() {
    this.interpolator.storeTextureScrolls(this.clutAnimationBuffer, this.textureScrollOffset);

    try {
      this.clutAnimationBuffer.position(this.textureScrollOffset);
      this.clutAnimationUniform.set((long)this.textureScrollOffset * Float.BYTES, this.clutAnimationBuffer);
    } finally {
      this.clutAnimationBuffer.clear();
    }
  }

  /** If we can't render fast enough, drop in-between frames instead of slowing down the game */
  private void dropLateFrames() {
    while(!this.paused && this.interpolator.hasPendingFrame() && this.window.skipLateFrame()) {
      this.interpolator.nextFrame();

      if(!this.interpolator.hasPendingFrame()) {
        this.endTick();
      }
    }
  }

  /** Throws away everything that was queued by the last tick once it's been rendered */
  private void endTick() {
    if(this.frameSkipIndex == 0) {
      // Delete stuff marked for deletion
      Obj.deleteObjects();
      Texture.deleteTextures();
    }

    // Always reset queued pools and scissor stack — including skipped frames — to stop QueuePool growth during frame-skip
    this.resetBatches();
    this.scissorStack.reset();

    if(this.frameSkip) {
      if(this.frameSkipIndex == Config.getGameSpeedMultiplier() - 1) {
        this.renderBufferIndex = (this.renderBufferIndex + 1) % RENDER_BUFFER_COUNT;
      }

      this.frameSkipIndex = (this.frameSkipIndex + 1) % Config.getGameSpeedMultiplier();
    } else {
      this.renderBufferIndex = (this.renderBufferIndex + 1) % RENDER_BUFFER_COUNT;
      this.frameSkipIndex = 0;
    }
  }

  /** Runs the game and queues up everything that it draws */
  private void tickFrame() {
    EVENTS.clearStaleRefs();

    if(this.togglePause) {
      this.togglePause = false;
      this.paused = !this.paused;

      if(!this.paused) {
        this.frameAdvanceSingle = false;
        this.frameAdvance = false;
        this.resetBatches();

        // Delete stuff marked for deletion
        Obj.deleteObjects();
        Texture.deleteTextures();

        this.scissorStack.reset();
      } else {
        this.renderFrame();
      }
    }

    if(this.frameAdvanceSingle || this.frameAdvance) {
      // Delete stuff marked for deletion
      Obj.deleteObjects();
      Texture.deleteTextures();

      this.scissorStack.reset();

      this.renderBufferIndex = (this.renderBufferIndex + 1) % RENDER_BUFFER_COUNT;
      this.resetBatches();
      this.renderFrame();

      if(this.frameAdvanceSingle) {
        this.frameAdvanceSingle = false;
      }
    }

    if(!this.paused) {
      if(this.frameSkipIndex == 0) {
        for(int i = 0; i < this.batches.size(); i++) {
          this.batches.get(i).modelPool.ignoreQueues = false;
          this.batches.get(i).orthoPool.ignoreQueues = false;
        }

        this.mainBatch.modelPool.ignoreQueues = false;
        this.mainBatch.orthoPool.ignoreQueues = false;
      } else {
        for(int i = 0; i < this.batches.size(); i++) {
          this.batches.get(i).modelPool.ignoreQueues = true;
          this.batches.get(i).orthoPool.ignoreQueues = true;
        }

        this.mainBatch.modelPool.ignoreQueues = true;
        this.mainBatch.orthoPool.ignoreQueues = true;
      }

      this.renderFrame();
      GameOverlay.drawNotifications();
      GameOverlay.drawFps();
    }

    if(this.paused) {
      this.interpolator.reset();
    } else {
      this.interpolator.setScene(currentEngineState_8004dd04);
      this.interpolator.capture(this.mainBatch, this.batches, this.camera3d, this.window.getFpsLimit());
    }
  }

  private void renderFrame() {
    // Reset CLUT animations
    this.clutAnimationBufferIndex = 0;

    // Anything that takes over the callback, like movies, doesn't have a world
    this.worldDepth = -1.0f;
    this.overworldSkyboxBrightness = 0.0f;
    this.disablePs1NearCull = false;

    // Run game callback
    this.renderCallback.run();

    // Upload only the active CLUT animation entries plus the -1 sentinel vec4
    if(this.clutAnimationBufferIndex < this.textureScrollOffset) {
      this.clutAnimationBuffer.put(this.clutAnimationBufferIndex, -1);
    }
    uploadUniformRange(this.clutAnimationUniform, this.clutAnimationBuffer, this.clutAnimationBufferIndex + 4);
  }

  /**
   * Effects are only applied to things that are part of the world, menus and text stay sharp. This has to be set every tick, it's reset before the game runs.
   *
   * @param depth 2D models at least this far away are part of the world (see also {@link QueuedModel#world}), or negative if there's no world
   */
  public void setWorldDepth(final float depth) {
    this.worldDepth = depth;
  }

  /**
   * Enables the 3D procedural overworld skybox for the current tick. Reset to inactive before each game tick.
   *
   * @param continentNum continent index (0..7) selecting the sky atmosphere palette
   * @param brightness   overall skybox brightness in [0, 1]
   */
  public void setOverworldSkybox(final int continentNum, final float brightness) {
    this.overworldSkyboxContinent = continentNum;
    this.overworldSkyboxBrightness = Math.max(0.0f, Math.min(1.0f, brightness));
  }

  /**
   * Disables PS1's whole-triangle {@code zfar >= viewspaceZ * 2} near-cull for the current tick so
   * close-up cameras (Horizon / First-Person world map) use smooth hardware near-plane clipping.
   */
  public void setDisablePs1NearCull(final boolean disable) {
    this.disablePs1NearCull = disable;
  }

  private void renderBatch(final RenderBatch batch, final boolean applyEffects) {
    if(batch.needsSorting) {
      this.sortPerspectivePool(batch.modelPool);
      this.sortOrthoPool(batch.orthoPool);
      batch.needsSorting = false;
    }

    this.api.initBatch(batch);
    this.api.clear(false, true, false);

    this.api.wireframe(this.wireframeMode);
    this.setProjectionMode(batch, ProjectionMode._3D);
    this.renderPool(batch.modelPool, true, Layer.ALL);

    this.api.wireframe(false);
    this.setProjectionMode(batch, ProjectionMode._2D);
    this.renderPool(batch.orthoPool, false, applyEffects ? Layer.WORLD : Layer.ALL);

    if(batch == this.mainBatch && this.overworldSkyboxBrightness > 0.001f) {
      final float timeSeconds = (float)((System.nanoTime() - this.skyboxStartNanos) * 1.0e-9);
      this.overworldSkybox.render(
        this.api,
        this.postQuad,
        this.camera3d,
        batch.perspectiveProjection,
        this.overworldSkyboxContinent,
        this.overworldSkyboxBrightness,
        timeSeconds
      );
    }

    this.api.wireframe(this.wireframeMode);
    this.setProjectionMode(batch, ProjectionMode._3D);
    this.renderPoolTranslucent(batch.modelPool, Layer.ALL);

    this.api.wireframe(false);
    this.setProjectionMode(batch, ProjectionMode._2D);
    this.renderPoolTranslucent(batch.orthoPool, applyEffects ? Layer.WORLD : Layer.ALL);

    if(applyEffects) {
      this.worldEffects.finish(this.api, this.postQuad, this.renderBuffers[this.renderBufferIndex]);

      this.api.initBatch(batch);
      this.setProjectionMode(batch, ProjectionMode._2D);
      this.renderPool(batch.orthoPool, false, Layer.INTERFACE);
      this.renderPoolTranslucent(batch.orthoPool, Layer.INTERFACE);
    }
  }

  private enum Layer {
    ALL, WORLD, INTERFACE
  }

  private boolean isInLayer(final QueuedModel<?, ?> model, final Layer layer) {
    if(layer == Layer.ALL) {
      return true;
    }

    final boolean world = model.world || model.transforms.m32() + model.screenspaceOffset.z >= this.worldDepth;
    return world == (layer == Layer.WORLD);
  }

  private void renderPool(final QueuePool<QueuedModel<?, ?>> pool, final boolean backFaceCulling, final Layer queueLayer) {
    if(pool.isEmpty()) {
      return;
    }

    this.api.translucency(null);
    this.api.backfaceCulling(backFaceCulling);

    for(int i = 0; i < pool.size(); i++) {
      final int modelIndex = i & 0x7f;

      // Load the next 128 model transforms into the buffers
      if(modelIndex == 0) {
        final int chunkCount = Math.min(128, pool.size() - i);
        int maxUsedSlot = -1;
        int maxLitSlot = -1;
        for(int storeIndex = 0; storeIndex < chunkCount; storeIndex++) {
          final QueuedModel<?, ?> candidate = pool.get(i + storeIndex);
          if(!candidate.skipped && !candidate.skipsOpaquePass() && this.isInLayer(candidate, queueLayer)) {
            candidate.storeTransforms(storeIndex, this.transforms2Buffer);
            maxUsedSlot = storeIndex;
            if(candidate.getLightDirection() != null) {
              maxLitSlot = storeIndex;
            }
          }
        }

        if(maxUsedSlot < 0) {
          i += chunkCount - 1;
          continue;
        }

        uploadUniformRange(this.transforms2Uniform, this.transforms2Buffer, (maxUsedSlot + 1) * TRANSFORMS2_FLOATS_PER_MODEL);
        if(maxLitSlot >= 0) {
          uploadUniformRange(this.lightUniform, this.lightBuffer, (maxLitSlot + 1) * LIGHT_FLOATS_PER_MODEL);
        }
      }

      final QueuedModel<?, ?> entry = pool.get(i);

      if(entry.skipped || entry.skipsOpaquePass() || !this.isInLayer(entry, queueLayer)) {
        continue;
      }

      entry.useShader(modelIndex, 1);
      this.api.enableDepthTest(entry.opaqueDepthComparator);

      this.api.scissor(entry, this.scissorBuffer, this.scissorUniform);

      for(int layer = 0; layer < entry.getLayers(); layer++) {
        if(entry.shouldRender(null, layer)) {
          if(backFaceCulling) {
            this.api.backfaceCulling(entry.obj.useBackfaceCulling());
          }

          entry.useTexture();
          entry.render(null, layer);
        }

        // First pass of translucency rendering - renders opaque pixels with translucency bit not set for translucent primitives (note: does not apply to 24bpp textures)
        if(entry.hasTranslucency(layer)) {
          for(int translucencyIndex = 0; translucencyIndex < Translucency.FOR_RENDERING.length; translucencyIndex++) {
            final Translucency translucency = Translucency.FOR_RENDERING[translucencyIndex];

            if(entry.shouldRender(translucency, layer)) {
              this.api.backfaceCulling(false);
              entry.useTexture();
              entry.render(translucency, layer);
            }
          }
        }
      }
    }
  }

  private void renderPoolTranslucent(final QueuePool<QueuedModel<?, ?>> pool, final Layer queueLayer) {
    if(pool.isEmpty()) {
      return;
    }

    this.api.backfaceCulling(false);

    for(int i = 0; i < pool.size(); i++) {
      final int modelIndex = i & 0x7f;

      // Load the next 128 model transforms into the buffers (only uploading used translucent slots)
      if(modelIndex == 0) {
        final int chunkCount = Math.min(128, pool.size() - i);
        int maxUsedSlot = -1;
        int maxLitSlot = -1;
        for(int storeIndex = 0; storeIndex < chunkCount; storeIndex++) {
          final QueuedModel<?, ?> candidate = pool.get(i + storeIndex);
          if(!candidate.skipped && candidate.hasTranslucency() && this.isInLayer(candidate, queueLayer)) {
            candidate.storeTransforms(storeIndex, this.transforms2Buffer);
            maxUsedSlot = storeIndex;
            if(candidate.getLightDirection() != null) {
              maxLitSlot = storeIndex;
            }
          }
        }

        if(maxUsedSlot < 0) {
          i += chunkCount - 1;
          continue;
        }

        uploadUniformRange(this.transforms2Uniform, this.transforms2Buffer, (maxUsedSlot + 1) * TRANSFORMS2_FLOATS_PER_MODEL);
        if(maxLitSlot >= 0) {
          uploadUniformRange(this.lightUniform, this.lightBuffer, (maxLitSlot + 1) * LIGHT_FLOATS_PER_MODEL);
        }
      }

      final QueuedModel<?, ?> entry = pool.get(i);

      if(!entry.skipped && entry.hasTranslucency() && this.isInLayer(entry, queueLayer)) {
        entry.useShader(modelIndex, 2);
        this.api.enableDepthTest(entry.translucentDepthComparator);
        this.api.scissor(entry, this.scissorBuffer, this.scissorUniform);
        entry.useTexture();

        for(int layer = 0; layer < entry.getLayers(); layer++) {
          if(entry.shouldRender(Translucency.HALF_B_PLUS_HALF_F, layer)) {
            this.api.translucency(Translucency.HALF_B_PLUS_HALF_F);
            entry.render(Translucency.HALF_B_PLUS_HALF_F, layer);
          }

          if(entry.shouldRender(Translucency.B_PLUS_F, layer)) {
            this.api.translucency(Translucency.B_PLUS_F);
            entry.render(Translucency.B_PLUS_F, layer);
          }

          if(entry.shouldRender(Translucency.B_MINUS_F, layer)) {
            this.api.translucency(Translucency.B_MINUS_F);
            entry.render(Translucency.B_MINUS_F, layer);
          }

          if(entry.shouldRender(Translucency.B_PLUS_QUARTER_F, layer)) {
            this.api.translucency(Translucency.B_PLUS_F);
            entry.render(Translucency.B_PLUS_QUARTER_F, layer);
          }
        }
      }
    }
  }

  public void addClutAnimation(final int originalX, final int originalY, final int replacementX, final int replacementY) {
    // Reserve one 4-float slot for the -1 sentinel read by the shader
    if(this.clutAnimationBufferIndex + 4 >= this.textureScrollOffset) {
      LOGGER.warn("CLUT animation buffer full (%d entries); dropping animation (%d, %d) -> (%d, %d)",
        this.textureScrollOffset / 4 - 1, originalX, originalY, replacementX, replacementY);
      return;
    }

    this.clutAnimationBuffer.put(this.clutAnimationBufferIndex++, originalX);
    this.clutAnimationBuffer.put(this.clutAnimationBufferIndex++, originalY);
    this.clutAnimationBuffer.put(this.clutAnimationBufferIndex++, replacementX);
    this.clutAnimationBuffer.put(this.clutAnimationBufferIndex++, replacementY);
  }

  private Mesh ensureCopyQuad() {
    if(this.copyQuad == null) {
      this.copyQuad = this.api.makeMesh("Persistent texture copy quad", VertexOrder.TRIANGLE_STRIP, new float[] {
        0.0f, 0.0f, 0.0f, 0.0f,
        0.0f, 1.0f, 0.0f, 1.0f,
        1.0f, 0.0f, 1.0f, 0.0f,
        1.0f, 1.0f, 1.0f, 1.0f,
      }, 4);
      this.copyQuad.attribute(0, 0L, 2, 4);
      this.copyQuad.attribute(1, 2L, 2, 4);
    }
    return this.copyQuad;
  }

  /** Duplicates the passed in texture into a new texture. New texture must be deleted by the caller. Can only be called on the render thread. */
  public Texture copyTexture(final String copyName, final Texture texture) {
    final Texture copy = Texture.copyAttributesFrom(copyName, texture);
    final Shader<CopyShaderOptions> shader = this.copyShader != null ? this.copyShader : (this.copyShader = ShaderManager.getShader(COPY_SHADER));
    if(this.copyShaderOptions == null) {
      this.copyShaderOptions = shader.makeOptions();
    }

    final Mesh quad = this.ensureCopyQuad();
    final int w = texture.width;
    final int h = texture.height;

    final GlCommonBase glBase = this.api instanceof final GlCommonBase base ? base : null;
    final boolean prevCulling = glBase != null && glBase.getBackfaceCulling();
    final boolean prevDepthTest = glBase != null && glBase.isDepthTestEnabled();
    final DepthComparator prevDepthComparator = glBase != null ? glBase.getActiveDepthComparator() : null;
    final Translucency prevTranslucency = glBase != null ? glBase.getTranslucency() : null;

    final boolean usingPersistentFbo = this.api.beginCopyToTexture(copy, this.copySavedState);
    FrameBuffer fallbackBuffer = null;

    try {
      if(!usingPersistentFbo) {
        final String name = "Texture copier " + texture.name + " -> " + copyName;
        fallbackBuffer = FrameBuffer.create(name, builder -> builder.attachment(FrameBufferAttachmentType.COLOUR, copy));
        fallbackBuffer.bind();
      }

      this.api.translucency(null);
      this.api.backfaceCulling(false);
      this.api.disableDepthTest();

      texture.use();
      this.api.viewport(0, 0, w, h);
      this.copyShaderOptions.projection.ortho2DLH(0.0f, 1.0f, 0.0f, 1.0f);
      shader.use();
      this.copyShaderOptions.apply();
      quad.draw();
    } finally {
      this.api.unbindTexture();
      if(usingPersistentFbo) {
        this.api.endCopyToTexture(this.copySavedState);
      } else if(fallbackBuffer != null) {
        fallbackBuffer.delete();
        this.api.unbindFramebuffer();
      }

      if(glBase != null) {
        this.api.backfaceCulling(prevCulling);
        if(prevDepthTest) {
          this.api.enableDepthTest(prevDepthComparator != null ? prevDepthComparator : DepthComparator.LESS);
        } else {
          this.api.disableDepthTest();
        }
        this.api.translucency(prevTranslucency);
      }
    }

    return copy;
  }

  private void handleMovement() {
    if(this.movingLeft) {
      this.camera3d.strafe(-MOVE_SPEED * 200);
      this.camera3d.getView().get3x3(worldToScreenMatrix_800c3548);
      this.camera3d.getView().getTranslation(worldToScreenMatrix_800c3548.transfer);
    }

    if(this.movingRight) {
      this.camera3d.strafe(MOVE_SPEED * 200);
      this.camera3d.getView().get3x3(worldToScreenMatrix_800c3548);
      this.camera3d.getView().getTranslation(worldToScreenMatrix_800c3548.transfer);
    }

    if(this.movingForward) {
      this.camera3d.move(-MOVE_SPEED * 200);
      this.camera3d.getView().get3x3(worldToScreenMatrix_800c3548);
      this.camera3d.getView().getTranslation(worldToScreenMatrix_800c3548.transfer);
    }

    if(this.movingBackward) {
      this.camera3d.move(MOVE_SPEED * 200);
      this.camera3d.getView().get3x3(worldToScreenMatrix_800c3548);
      this.camera3d.getView().getTranslation(worldToScreenMatrix_800c3548.transfer);
    }

    if(this.movingUp) {
      this.camera3d.jump(-MOVE_SPEED * 200);
      this.camera3d.getView().get3x3(worldToScreenMatrix_800c3548);
      this.camera3d.getView().getTranslation(worldToScreenMatrix_800c3548.transfer);
    }

    if(this.movingDown) {
      this.camera3d.jump(MOVE_SPEED * 200);
      this.camera3d.getView().get3x3(worldToScreenMatrix_800c3548);
      this.camera3d.getView().getTranslation(worldToScreenMatrix_800c3548.transfer);
    }
  }

  /**
   * @param transforms Matrix used for transforms, contents will be overwritten
   */
  public QueuedModelStandard queueLine(final Matrix4f transforms, final float z, final Vector2f p0, final Vector2f p1) {
    return this.queueLine(this.opaqueQuad, transforms, z, p0, p1);
  }

  /**
   * @param transforms Matrix used for transforms, contents will be overwritten
   */
  public QueuedModelStandard queueLine(final Obj obj, final Matrix4f transforms, final float z, final Vector2f p0, final Vector2f p1) {
    final float dx = p0.x - p1.x;
    final float dy = p0.y - p1.y;
    final float angle = MathHelper.HALF_PI + MathHelper.atan2(dy, dx);
    final float length = (float)Math.sqrt(dx * dx + dy * dy);

    transforms.translation(p0.x + this.mainBatch.widescreenOrthoOffsetX, p0.y, z);
    transforms.rotateZ(angle);
    transforms.scale(1.0f, length, 1.0f);
    return this.queueOrthoModel(obj, transforms, QueuedModelStandard.class);
  }

  public void setProjectionMode(final ProjectionMode projectionMode) {
    this.setProjectionMode(this.mainBatch, projectionMode);
  }

  public void setProjectionMode(final RenderBatch batch, final ProjectionMode projectionMode) {
    // znear
    this.projectionBuffer.put(0, 0.0f);

    // zfar (negated when PS1 whole-face near-cull is disabled for close-up world map cameras)
    final float h = GTE.getProjectionPlaneDistance();
    this.projectionBuffer.put(1, this.disablePs1NearCull ? -h : h);

    // zdiff
    this.projectionBuffer.put(2, 1.0f / 1000000.0f);

    switch(projectionMode) {
      case _2D -> {
        this.api.backfaceCulling(false);
        this.setTransforms(this.camera2d, batch.orthographicProjection);
        this.projectionBuffer.put(3, 0.0f); // Projection mode: ortho
      }

      case _3D -> {
        this.api.backfaceCulling(true);
        this.setTransforms(this.camera3d, batch.perspectiveProjection);
        this.projectionBuffer.put(3, 2.0f); // projection mode: high quality perspective
      }
    }

    this.projectionUniform.set(this.projectionBuffer);
  }

  private void setTransforms(final Camera camera, final Matrix4f projection) {
    camera.get(this.transformsBuffer);
    projection.get(16, this.transformsBuffer);
    this.transformsUniform.set(this.transformsBuffer);
  }

  private final Comparator<QueuedModel<?, ?>> perspectiveTranslucencySorter = (a, b) -> {
    final float depthA = a.modelView.m32() + a.screenspaceOffset.z;
    final float depthB = b.modelView.m32() + b.screenspaceOffset.z;

    final int depthComparison = Float.compare(depthB, depthA);
    return depthComparison != 0 ? depthComparison : Integer.compare(a.sequence, b.sequence);
  };

  private final Comparator<QueuedModel<?, ?>> orthoTranslucencySorter = (a, b) -> {
    final float depthA = a.transforms.m32() + a.screenspaceOffset.z;
    final float depthB = b.transforms.m32() + b.screenspaceOffset.z;

    final int depthComparison = Float.compare(depthB, depthA);

    if(depthComparison == 0) {
      return Integer.compare(b.sequence, a.sequence);
    }

    return depthComparison;
  };

  private void sortPerspectivePool(final QueuePool<QueuedModel<?, ?>> pool) {
    // Cache modelview for sorting
    for(int i = 0; i < pool.size(); i++) {
      final QueuedModel<?, ?> model = pool.get(i);
      this.camera3d.getView().mul(model.transforms, model.modelView);
    }

    pool.sort(this.perspectiveTranslucencySorter);
  }

  private void sortOrthoPool(final QueuePool<QueuedModel<?, ?>> pool) {
    pool.sort(this.orthoTranslucencySorter);
  }

  public <T extends QueuedModel<?, ?>> T queueModel(final Obj obj, final Class<T> type) {
    return this.mainBatch.queueModel(obj, type);
  }

  public <T extends QueuedModel<?, ?>> T queueModel(final Obj obj, final MV mv, final Class<T> type) {
    return this.mainBatch.queueModel(obj, mv, type);
  }

  public <T extends QueuedModel<?, ?> & LitModel> T queueModel(final Obj obj, final MV mv, final MV lightMv, final Class<T> type) {
    return this.mainBatch.queueModel(obj, mv, lightMv, type);
  }

  public <T extends QueuedModel<?, ?>> T queueModel(final Obj obj, final Matrix4f mv, final Class<T> type) {
    return this.mainBatch.queueModel(obj, mv, type);
  }

  public <T extends QueuedModel<?, ?> & LitModel> T queueModel(final Obj obj, final Matrix4f mv, final MV lightMv, final Class<T> type) {
    return this.mainBatch.queueModel(obj, mv, lightMv, type);
  }

  public <T extends QueuedModel<?, ?>> T queueOrthoModel(final Obj obj, final Class<T> type) {
    return this.mainBatch.queueOrthoModel(obj, type);
  }

  public <T extends QueuedModel<?, ?>> T queueOrthoModel(final Obj obj, final MV mv, final Class<T> type) {
    return this.mainBatch.queueOrthoModel(obj, mv, type);
  }

  /** NOTE: you have to add widescreenOrthoOffsetX yourself */
  public <T extends QueuedModel<?, ?>> T queueOrthoModel(final Obj obj, final Matrix4f transforms, final Class<T> type) {
    return this.mainBatch.queueOrthoModel(obj, transforms, type);
  }

  private void pre() {
    this.api.viewport(0, 0, this.renderWidth, this.renderHeight);

    // Update global transforms (default to 3D)
    this.setProjectionMode(ProjectionMode._3D);

    // Render scene
    this.api.clear(true, true, false);
  }

  public void run() {
    this.window.show();

    this.lastFrame = System.nanoTime();

    try {
      PLATFORM.run();
    } catch(final Throwable t) {
      this.window.close();
      throw t;
    } finally {
      LOGGER.info("Shutting down...");

      try {
        Config.save();
      } catch(final IOException e) {
        System.err.println("Failed to save config");
      }
    }
  }

  public void updateResolution() {
    // This is called before ConfigUpdatedEvent is posted
    this.configCacheValid = false;
    this.onResize(this.window, this.window.getWidth(), this.window.getHeight());
  }

  private void onResize(final Window window, final int width, final int height) {
    if(width == 0 || height == 0) {
      return;
    }

    LOGGER.info("Resizing window to %dx%d", width, height);

    this.ensureConfigCache();
    final Resolution res = this.cachedResolution;
    if(res == Resolution.NATIVE) {
      this.renderHeight = height;
    } else {
      this.renderHeight = res.verticalResolution;
    }

    // Projections
    this.updateProjections();

    this.resizeRenderBuffers = true;
  }

  private void resizeRenderBuffers() {
    for(int i = 0; i < this.batches.size(); i++) {
      this.batches.get(i).updateProjections();
    }

    // A projection or window change need not change the internal target size.
    if(this.depthTexture != null && this.depthTexture.width == this.renderWidth && this.depthTexture.height == this.renderHeight) {
      return;
    }

    // Its framebuffer also retains the old depth attachment, even in menus with no world pass.
    this.worldEffects.delete();

    // Textures
    for(int i = 0; i < this.renderTextures.length; i++) {
      if(this.renderTextures[i] != null) {
        this.renderTextures[i].delete();
      }

      this.renderTextures[i] = Texture.create("Render buffer " + i, builder -> {
        builder.size(this.renderWidth, this.renderHeight);
        builder.internalFormat(TextureInternalFormat.RGBA_8);
        builder.dataFormat(TextureDataFormat.RGBA);
        builder.dataType(TextureDataType.UBYTE);
        builder.minFilter(true);
      });
      this.renderTextures[i].persistent = true;
    }

    if(this.depthTexture != null) {
      this.depthTexture.delete();
    }

    this.depthTexture = Texture.create("Depth buffer", builder -> {
      builder.size(this.renderWidth, this.renderHeight);
      builder.internalFormat(TextureInternalFormat.DEPTH_COMPONENT);
      builder.dataFormat(TextureDataFormat.DEPTH_COMPONENT);
      builder.dataType(TextureDataType.FLOAT);
    });
    this.depthTexture.persistent = true;

    // Render buffers
    for(int i = 0; i < this.renderBuffers.length; i++) {
      if(this.renderBuffers[i] != null) {
        this.renderBuffers[i].delete();
      }

      final int finalI = i;
      this.renderBuffers[i] = FrameBuffer.create("Render buffer " + i, builder -> {
        builder.attachment(FrameBufferAttachmentType.COLOUR, this.renderTextures[finalI]);
        builder.attachment(FrameBufferAttachmentType.DEPTH, this.depthTexture);
      });
    }
  }

  private void onMouseMove(final Window window, final double x, final double y) {
    if(this.allowMovement) {
      this.yaw += x * MOUSE_SPEED;
      this.pitch -= y * MOUSE_SPEED;

      this.pitch = Math.clamp(this.pitch, -PI / 2, PI / 2);

      this.camera3d.look(-this.yaw, -this.pitch);
      this.camera3d.getView().get3x3(worldToScreenMatrix_800c3548);
      this.camera3d.getView().getTranslation(worldToScreenMatrix_800c3548.transfer);
    }
  }

  private void onKeyPress(final Window window, final InputKey key, final InputKey scancode, final Set<InputMod> mods, final boolean repeat) {
    if(!Version.isRelease() && !this.allowMovement) {
      if(key == InputKey.TAB) {
        vramViewer = !vramViewer;

        this.updateProjections();

        if(vramViewer) {
          GameOverlay.addNotification(3, new RawText("Switched to VRAM rendering"));
        } else {
          GameOverlay.addNotification(3, new RawText("Switched to OpenGL rendering"));
        }
      } else if(key == InputKey.F4 && mods.contains(InputMod.CTRL) && mods.contains(InputMod.SHIFT)) {
        throw new RuntimeException("Can't say I didn't warn you");
      }
    }
  }

  private void onInputActionPressed(final Window window, final InputAction action, final boolean repeat) {
    if(repeat) {
      return;
    }

    if(action == INPUT_ACTION_FREECAM_TOGGLE.get()) {
      this.allowMovement = !this.allowMovement;
      LOGGER.info("Allow movement: %b", this.allowMovement);

      if(this.allowMovement) {
        this.frameAdvance = false;
        this.frameAdvanceSingle = false;
        if(this.turboActive) {
          this.turboActive = false;
          Config.setGameSpeedMultiplier(1);
        }
        this.window.disableCursor();
      } else {
        this.movingForward = false;
        this.movingBackward = false;
        this.movingLeft = false;
        this.movingRight = false;
        this.movingUp = false;
        this.movingDown = false;

        this.ensureConfigCache();
        if(this.cachedDisableMouseInput && PLATFORM.hasGamepad()) {
          this.window.hideCursor();
        } else {
          this.window.showCursor();
        }
      }

      return;
    }

    if(this.allowMovement) {
      if(action == INPUT_ACTION_FREECAM_FORWARD.get()) {
        this.movingForward = true;
      } else if(action == INPUT_ACTION_FREECAM_BACKWARD.get()) {
        this.movingBackward = true;
      } else if(action == INPUT_ACTION_FREECAM_LEFT.get()) {
        this.movingLeft = true;
      } else if(action == INPUT_ACTION_FREECAM_RIGHT.get()) {
        this.movingRight = true;
      } else if(action == INPUT_ACTION_FREECAM_UP.get()) {
        this.movingUp = true;
      } else if(action == INPUT_ACTION_FREECAM_DOWN.get()) {
        this.movingDown = true;
      }

      return;
    }

    if(action == INPUT_ACTION_DEBUG_OPEN_DEBUGGER.get()) {
      if(!Debugger.isRunning()) {
        try {
          Platform.setImplicitExit(false);
          new Thread(() -> Application.launch(Debugger.class)).start();
        } catch(final Exception e) {
          LOGGER.info("Failed to start debugger", e);
        }
      } else {
        Platform.runLater(Debugger::show);
      }
    } else if(action == INPUT_ACTION_GENERAL_TOGGLE_FULLSCREEN.get()) {
      Config.switchFullScreen();
    } else if(action == INPUT_ACTION_GENERAL_SPEED_UP.get()) {
      this.turboActive = false;
      Config.setGameSpeedMultiplier(Math.min(Config.getGameSpeedMultiplier() + 1, 16));
      Config.setLoadedGameSpeedMultiplier(Config.getGameSpeedMultiplier());
    } else if(action == INPUT_ACTION_GENERAL_SLOW_DOWN.get()) {
      this.turboActive = false;
      Config.setGameSpeedMultiplier(Math.max(Config.getGameSpeedMultiplier() - 1, 1));
      Config.setLoadedGameSpeedMultiplier(Config.getGameSpeedMultiplier());
    } else if(action == INPUT_ACTION_GENERAL_TOGGLE_SPEED.get()) {
      this.turboActive = false;
      if(Config.getGameSpeedMultiplier() == 1) {
        Config.setGameSpeedMultiplier(Config.getLoadedGameSpeedMultiplier());
      } else {
        Config.setGameSpeedMultiplier(1);
      }
    } else if(action == INPUT_ACTION_GENERAL_TURBO.get()) {
      this.turboActive = true;
      Config.setGameSpeedMultiplier(3);
    } else if(action == INPUT_ACTION_DEBUG_PAUSE.get()) {
      this.togglePause = !this.togglePause;
    } else if(action == INPUT_ACTION_DEBUG_FRAME_ADVANCE.get()) {
      if(this.paused) {
        this.frameAdvanceSingle = true;
      }
    } else if(action == INPUT_ACTION_DEBUG_FRAME_ADVANCE_HOLD.get()) {
      if(this.paused) {
        this.frameAdvance = true;
      }
    } else if(action == INPUT_ACTION_DEBUG_TOGGLE_WIREFRAME.get()) {
      this.wireframeMode = !this.wireframeMode;
    } else if(action == INPUT_ACTION_DEBUG_RELOAD_SHADERS.get()) {
      this.reloadShaders = true;
    }
  }

  private void onInputActionReleased(final Window window, final InputAction action) {
    if(action == INPUT_ACTION_FREECAM_FORWARD.get()) {
      this.movingForward = false;
    } else if(action == INPUT_ACTION_FREECAM_BACKWARD.get()) {
      this.movingBackward = false;
    } else if(action == INPUT_ACTION_FREECAM_LEFT.get()) {
      this.movingLeft = false;
    } else if(action == INPUT_ACTION_FREECAM_RIGHT.get()) {
      this.movingRight = false;
    } else if(action == INPUT_ACTION_FREECAM_UP.get()) {
      this.movingUp = false;
    } else if(action == INPUT_ACTION_FREECAM_DOWN.get()) {
      this.movingDown = false;
    }

    if(action == INPUT_ACTION_DEBUG_FRAME_ADVANCE_HOLD.get()) {
      this.frameAdvance = false;
    }

    if(action == INPUT_ACTION_GENERAL_TURBO.get() && this.turboActive) {
      this.turboActive = false;
      Config.setGameSpeedMultiplier(1);
    }
  }

  @ScriptDescription("Returns a .12 aspect ratio multiplier for adjusting widths for widescreen")
  @ScriptParam(direction = ScriptParam.Direction.OUT, type = ScriptParam.Type.INT, name = "multiplier", description = "The width multiplier (.12)")
  public static FlowControl scriptGetRenderAspectMultiplier(final RunningScript<?> script) {
    script.params_20[0].set((int)(RENDERER.getRenderAspectRatio() / RENDERER.getNativeAspectRatio() * 0x1000));
    return FlowControl.CONTINUE;
  }

  public void setFrameSkipOption(final boolean frameSkip) {
    this.frameSkip = frameSkip;
  }
}
