package legend.game.combat.effects;

import legend.core.MathHelper;
import legend.core.gte.MV;
import legend.core.memory.Method;
import legend.core.renderer.BufferUsage;
import legend.core.renderer.MeshObj;
import legend.core.renderer.PolyBuilder;
import legend.core.renderer.QueuedModelStandard;
import legend.core.renderer.Translucency;
import legend.core.renderer.VertexOrder;
import legend.game.scripting.ScriptState;
import org.joml.Math;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector3i;

import java.util.function.Consumer;

import static legend.core.GameEngine.CONFIG;
import static legend.core.GameEngine.RENDERER;
import static legend.game.Graphics.centreScreenX_1f8003dc;
import static legend.game.Graphics.centreScreenY_1f8003de;
import static legend.game.combat.Battle.seed_800fa754;
import static legend.game.combat.SEffe.scriptGetScriptedObjectPos;
import static legend.game.combat.SEffe.transformWorldspaceToScreenspace;
import static legend.game.modding.coremod.CoreMod.REDUCE_MOTION_FLASHING_CONFIG;

public class AdditionStarburstEffect10 implements Effect<EffectManagerParams.VoidType> {
  private static final Vector3i[] completedAdditionStarburstTranslationMagnitudes_800c6d94 = {
    new Vector3i(360, 210, 210),
    new Vector3i(210,  60, 210),
    new Vector3i(360, 210, 210),
    new Vector3i( 60, 210, 210),
  };
  private static final Vector3f[] completedAdditionStarburstAngleModifiers_800c6dac = {
    new Vector3f(0, MathHelper.psxDegToRad(-16), 0),
    new Vector3f(MathHelper.psxDegToRad(-16), 0, 0),
    new Vector3f(0, MathHelper.psxDegToRad(16), 0),
    new Vector3f(0, MathHelper.psxDegToRad(16), 0),
  };

  private static final int HIT_RAY_WIDTH_STEPS = 6;
  private static final int HIT_RAY_LENGTH_STEPS = 12;
  /** Fraction of the retail length where the far end of a hit ray starts fading, and where it's completely gone */
  private static final float HIT_RAY_FADE_START = 0.85f;
  private static final float HIT_RAY_FADE_END = 1.15f;
  private static final int COMPLETED_RAY_STEPS = 6;

  private final int type;
  private final int parentIndex_00;
  /** ushort */
  private final int rayCount_04;

  private final AdditionStarburstEffectRay10[] rayArray_0c;

  /**
   * <ol start="0">
   *   <li>{@link #renderAdditionHitStarburst}</li>
   *   <li>{@link #renderAdditionCompletedStarburst}</li>
   *   <li>{@link #renderAdditionCompletedStarburst}</li>
   * </ol>
   */
  public final Consumer<ScriptState<EffectManagerData6c<EffectManagerParams.VoidType>>>[] additionStarburstRenderers_800c6dc4 = new Consumer[3];
  {
    this.additionStarburstRenderers_800c6dc4[0] = this::renderAdditionHitStarburst;
    this.additionStarburstRenderers_800c6dc4[1] = this::renderAdditionCompletedStarburst;
    this.additionStarburstRenderers_800c6dc4[2] = this::renderAdditionCompletedStarburst;
  }

  private final MV transforms = new MV();
  private MeshObj cachedObj;

  public AdditionStarburstEffect10(final int type, final int parentIndex, final int rayCount) {
    this.type = type;
    this.parentIndex_00 = parentIndex;
    this.rayCount_04 = rayCount;
    this.rayArray_0c = new AdditionStarburstEffectRay10[rayCount];

    //LAB_800d1ac4
    for(int rayNum = 0; rayNum < rayCount; rayNum++) {
      this.rayArray_0c[rayNum] = new AdditionStarburstEffectRay10(seed_800fa754.nextFloat(MathHelper.TWO_PI), (short)(seed_800fa754.nextInt(31)), (short)(seed_800fa754.nextInt(21) + 10), MathHelper.psxDegToRad(seed_800fa754.nextInt(11) - 5));
    }
  }

  @Override
  public void tick(final ScriptState<EffectManagerData6c<EffectManagerParams.VoidType>> state) {

  }

  @Override
  public void render(final ScriptState<EffectManagerData6c<EffectManagerParams.VoidType>> state) {
    if(!CONFIG.getConfig(REDUCE_MOTION_FLASHING_CONFIG.get())) {
      this.additionStarburstRenderers_800c6dc4[this.type].accept(state);
    }
  }

  @Override
  public void destroy(final ScriptState<EffectManagerData6c<EffectManagerParams.VoidType>> state) {
    if(this.cachedObj != null) {
      this.cachedObj.delete();
      this.cachedObj = null;
    }
  }

  /** If a secondary script is specified, modifies the translations of the starburst rays by the secondary script's translation. */
  @Method(0x800d1194L)
  private void modifyAdditionStarburstTranslation(final EffectManagerData6c<EffectManagerParams.VoidType> manager, final AdditionStarburstEffect10 starburstEffect, final Vector2f outTranslation) {
    if(starburstEffect.parentIndex_00 == -1) {
      outTranslation.zero();
    } else {
      //LAB_800d11c4
      final Vector3f scriptTranslation = new Vector3f();
      scriptGetScriptedObjectPos(starburstEffect.parentIndex_00, scriptTranslation);
      scriptTranslation.add(manager.params_10.trans_04);
      transformWorldspaceToScreenspace(scriptTranslation, outTranslation);
    }

    //LAB_800d120c
  }

  private static float smooth(final float value) {
    return value * value * (3.0f - 2.0f * value);
  }

  private final float[] hitSin = new float[HIT_RAY_WIDTH_STEPS + 1];
  private final float[] hitCos = new float[HIT_RAY_WIDTH_STEPS + 1];
  private static final float[][] HIT_BRIGHTNESS = new float[HIT_RAY_WIDTH_STEPS + 1][HIT_RAY_LENGTH_STEPS + 1];
  static {
    for(int x = 0; x <= HIT_RAY_WIDTH_STEPS; x++) {
      final float across = (float)x / HIT_RAY_WIDTH_STEPS;
      for(int y = 0; y <= HIT_RAY_LENGTH_STEPS; y++) {
        final float along = (float)y / HIT_RAY_LENGTH_STEPS * HIT_RAY_FADE_END;
        float brightness = smooth(1.0f - across) * MathHelper.sin(Math.min(1.0f, along) * MathHelper.PI / 2.0f);
        if(along > HIT_RAY_FADE_START) {
          brightness *= smooth(Math.max(0.0f, (HIT_RAY_FADE_END - along) / (HIT_RAY_FADE_END - HIT_RAY_FADE_START)));
        }
        HIT_BRIGHTNESS[x][y] = brightness;
      }
    }
  }

  private void addHitRayVertex(final PolyBuilder builder, final AdditionStarburstEffectRay10 ray, final Vector2f translation, final Vector3i colour, final int acrossStep, final int alongStep) {
    final float along = (float)alongStep / HIT_RAY_LENGTH_STEPS * HIT_RAY_FADE_END;
    final float distance = 30 + 180 * along + ray.endpointTranslationMagnitude_06;
    final float follow = Math.max(0.0f, 1.0f - along);
    this.addRayVertex(builder, this.hitCos[acrossStep] * distance + translation.x * follow, this.hitSin[acrossStep] * distance + translation.y * follow, colour, HIT_BRIGHTNESS[acrossStep][alongStep]);
  }

  /** Row 0 is the bright corner, the last row is the dark side opposite to it */
  private void addCompletedRayVertex(final PolyBuilder builder, final float[] x, final float[] y, final Vector3i colour, final int row, final int column) {
    final float dark = (float)row / COMPLETED_RAY_STEPS;
    final float dark1 = (float)column / COMPLETED_RAY_STEPS;
    final float dark0 = dark - dark1;
    final float bright = 1.0f - dark;

    this.addRayVertex(builder, x[0] * dark0 + x[1] * dark1 + x[2] * bright, y[0] * dark0 + y[1] * dark1 + y[2] * bright, colour, smooth(bright));
  }

  private void addRayVertex(final PolyBuilder builder, final float x, final float y, final Vector3i colour, final float brightness) {
    builder
      .addVertex(x, y, 0.0f)
      .rgb(colour.x / 255.0f * brightness, colour.y / 255.0f * brightness, colour.z / 255.0f * brightness);
  }

  @Method(0x800d1220L)
  public void renderAdditionHitStarburst(final ScriptState<EffectManagerData6c<EffectManagerParams.VoidType>> state) {
    final EffectManagerData6c<EffectManagerParams.VoidType> manager = state.innerStruct_00;
    final float[] baseAngle = {MathHelper.psxDegToRad(-16), MathHelper.psxDegToRad(16)};

    final PolyBuilder builder = new PolyBuilder("Addition starburst", VertexOrder.TRIANGLES)
      .bufferUsage(BufferUsage.STREAMING)
      .translucency(Translucency.B_PLUS_F);

    builder.reserve(this.rayCount_04 * 2 * HIT_RAY_WIDTH_STEPS * HIT_RAY_LENGTH_STEPS * 6);
    final Vector2f translation = new Vector2f();
    //LAB_800d128c
    for(int rayNum = 0; rayNum < this.rayCount_04; rayNum++) {
      final AdditionStarburstEffectRay10 ray = this.rayArray_0c[rayNum];

      //LAB_800d12a4
      for(int side = 0; side < 2; side++) {
        final float width = baseAngle[side] + ray.angleModifier_0a;

        for(int x = 0; x <= HIT_RAY_WIDTH_STEPS; x++) {
          final float angle = ray.angle_02 + width * ((float)x / HIT_RAY_WIDTH_STEPS);
          this.hitSin[x] = MathHelper.sin(angle);
          this.hitCos[x] = MathHelper.cosFromSin(this.hitSin[x], angle);
        }
        this.modifyAdditionStarburstTranslation(manager, this, translation);

        // Retail draws each side of a ray as two flat triangles, which leaves hard creases and a hard edge at the end
        for(int along = 0; along < HIT_RAY_LENGTH_STEPS; along++) {
          for(int across = 0; across < HIT_RAY_WIDTH_STEPS; across++) {
            this.addHitRayVertex(builder, ray, translation, manager.params_10.colour_1c, across, along);
            this.addHitRayVertex(builder, ray, translation, manager.params_10.colour_1c, across + 1, along);
            this.addHitRayVertex(builder, ray, translation, manager.params_10.colour_1c, across, along + 1);
            this.addHitRayVertex(builder, ray, translation, manager.params_10.colour_1c, across + 1, along);
            this.addHitRayVertex(builder, ray, translation, manager.params_10.colour_1c, across, along + 1);
            this.addHitRayVertex(builder, ray, translation, manager.params_10.colour_1c, across + 1, along + 1);
          }
        }
      }
    }

    final int vertexCount = builder.count();
    if(vertexCount > 0) {
      this.cachedObj = builder.buildOrUpdate(this.cachedObj);

      this.transforms.transfer.set(centreScreenX_1f8003dc, centreScreenY_1f8003de, 120.0f);
      RENDERER.queueOrthoModel(this.cachedObj, this.transforms, QueuedModelStandard.class)
        .vertices(0, vertexCount);
    }
  }

  @Method(0x800d15d8L)
  public void renderAdditionCompletedStarburst(final ScriptState<EffectManagerData6c<EffectManagerParams.VoidType>> state) {
    final EffectManagerData6c<EffectManagerParams.VoidType> manager = state.innerStruct_00;

    final float[] xArray = new float[3];
    final float[] yArray = new float[3];

    final PolyBuilder builder = new PolyBuilder("Addition completed starburst", VertexOrder.TRIANGLES)
      .bufferUsage(BufferUsage.STREAMING)
      .translucency(Translucency.B_PLUS_F);

    //LAB_800d16fc
    for(int rayNum = 0; rayNum < this.rayCount_04; rayNum++) {
      final AdditionStarburstEffectRay10 ray = this.rayArray_0c[rayNum];

      ray.endpointTranslationMagnitude_06 += ray.endpointTranslationMagnitudeVelocity_08;

      //LAB_800d1728
      for(int i = 0; i < 4; i++) {
        final Vector2f translation = new Vector2f();
        this.modifyAdditionStarburstTranslation(manager, this, translation);

        //LAB_800d174c
        for(int j = 0; j < 3; j++) {
          final int translationScale = Math.max(0, completedAdditionStarburstTranslationMagnitudes_800c6d94[i].get(j) - ray.endpointTranslationMagnitude_06);

          //LAB_800d1784
          final float angle = ray.angle_02 + completedAdditionStarburstAngleModifiers_800c6dac[i].get(j);
          final float sin = MathHelper.sin(angle);
          final float cos = MathHelper.cosFromSin(sin, angle);
          xArray[j] = cos * translationScale + translation.x;
          yArray[j] = sin * translationScale + translation.y;
        }

        // Retail draws this as one flat triangle, which leaves hard creases
        for(int row = 0; row < COMPLETED_RAY_STEPS; row++) {
          for(int column = 0; column <= row; column++) {
            this.addCompletedRayVertex(builder, xArray, yArray, manager.params_10.colour_1c, row, column);
            this.addCompletedRayVertex(builder, xArray, yArray, manager.params_10.colour_1c, row + 1, column);
            this.addCompletedRayVertex(builder, xArray, yArray, manager.params_10.colour_1c, row + 1, column + 1);

            if(column != row) {
              this.addCompletedRayVertex(builder, xArray, yArray, manager.params_10.colour_1c, row, column);
              this.addCompletedRayVertex(builder, xArray, yArray, manager.params_10.colour_1c, row, column + 1);
              this.addCompletedRayVertex(builder, xArray, yArray, manager.params_10.colour_1c, row + 1, column + 1);
            }
          }
        }
      }
    }

    final int vertexCount = builder.count();
    if(vertexCount > 0) {
      this.cachedObj = builder.buildOrUpdate(this.cachedObj);

      this.transforms.transfer.set(centreScreenX_1f8003dc, centreScreenY_1f8003de, 120.0f);
      RENDERER.queueOrthoModel(this.cachedObj, this.transforms, QueuedModelStandard.class)
        .vertices(0, vertexCount);
    }
  }
}
