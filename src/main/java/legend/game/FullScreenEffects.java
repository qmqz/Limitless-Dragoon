package legend.game;

import legend.core.memory.Method;
import legend.core.renderer.BufferUsage;
import legend.core.renderer.Mesh;
import legend.core.renderer.MeshObj;
import legend.core.renderer.QueuedModelStandard;
import legend.core.renderer.Translucency;
import legend.core.renderer.VertexOrder;
import legend.game.scripting.FlowControl;
import legend.game.scripting.RunningScript;
import legend.game.scripting.ScriptDescription;
import legend.game.scripting.ScriptParam;
import legend.game.tmd.TmdObjLoader;
import legend.game.types.FullScreenEffect;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import static legend.core.GameEngine.RENDERER;
import static legend.game.Graphics.displayHeight_1f8003e4;
import static legend.game.Scus94491BpeSegment.rcos;
import static legend.game.Scus94491BpeSegment.rsin;

public final class FullScreenEffects {
  private FullScreenEffects() { }

  private static final Logger LOGGER = LogManager.getFormatterLogger(FullScreenEffects.class);

  private static final int[] _8004dd48 = {0, 1, 2, 1, 2, 1, 2};
  private static final int BOXAGON_ROWS = 6;
  private static final int BOXAGON_TILE_SIZE = 40;
  private static final int BOXAGON_VERTICES_PER_TILE = 6;
  private static final int BOXAGON_MAX_PHASE = 12 * 11;

  public static final FullScreenEffect fullScreenEffect_800bb140 = new FullScreenEffect();

  private static MeshObj boxagonBatchObj;
  private static int boxagonBatchCapacityTiles;
  private static int boxagonBatchVertexCount;

  /// @param effectType - 1: fade out (black)
  ///                   - 2: fade in (black)
  ///                   - 3: fade out (white)
  ///                   - 4: fade int (white)
  ///                   - 5: boxagon out
  ///                   - 6: boxagon in
  @Method(0x800136dcL)
  public static void startFadeEffect(final int effectType, final int frames) {
    if(effectType < 0 || effectType >= _8004dd48.length) {
      LOGGER.warn("Invalid fade effect type %d", effectType);
      return;
    }

    //LAB_800136f4
    fullScreenEffect_800bb140.type_00 = effectType;
    fullScreenEffect_800bb140.totalFrames_08 = frames > 0 ? frames : 15;
    fullScreenEffect_800bb140.startTime_04 = RENDERER.getVsyncCount();

    if(_8004dd48[effectType] == 2) {
      fullScreenEffect_800bb140.blue1_0c = 0;
      fullScreenEffect_800bb140.green1_10 = 0;
      fullScreenEffect_800bb140.blue0_14 = 0;
      fullScreenEffect_800bb140.red1_18 = 0;
      fullScreenEffect_800bb140.green0_1c = 0;
      fullScreenEffect_800bb140.red0_20 = 0;
    }

    fullScreenEffect_800bb140._24 = _8004dd48[effectType];
    fullScreenEffect_800bb140.currentColour_28 = 1;

    //LAB_80013768
  }

  /**
   * This handles the lightning flashes/darkening, the scene fade-in, etc.
   */
  @Method(0x80013778L)
  public static void handleFullScreenEffects() {
    //LAB_80013994
    // This causes the bright flash of light from the lightning, etc.
    if(fullScreenEffect_800bb140.red0_20 != 0 || fullScreenEffect_800bb140.green0_1c != 0 || fullScreenEffect_800bb140.blue0_14 != 0) {
      // Make sure effect fills the whole screen
      final float fullWidth = Math.max(RENDERER.getNativeWidth(), (float)RENDERER.getRenderWidth() / RENDERER.getRenderHeight() * displayHeight_1f8003e4 * 1.1f);
      fullScreenEffect_800bb140.transforms
        .scaling(fullWidth, displayHeight_1f8003e4, 1.0f)
        .translate(0.0f, 0.0f, 156.0f)
      ;

      //LAB_800139c4
      RENDERER.queueOrthoModel(RENDERER.plainQuads.get(Translucency.B_PLUS_F), fullScreenEffect_800bb140.transforms, QueuedModelStandard.class)
        .colour(fullScreenEffect_800bb140.red0_20 / 255.0f, fullScreenEffect_800bb140.green0_1c / 255.0f, fullScreenEffect_800bb140.blue0_14 / 255.0f);
    }

    //LAB_80013adc

    // This causes the screen darkening from the lightning, etc.
    if(fullScreenEffect_800bb140.red1_18 != 0 || fullScreenEffect_800bb140.green1_10 != 0 || fullScreenEffect_800bb140.blue1_0c != 0) {
      // Make sure effect fills the whole screen
      final float fullWidth = Math.max(RENDERER.getNativeWidth(), (float)RENDERER.getRenderWidth() / RENDERER.getRenderHeight() * displayHeight_1f8003e4 * 1.1f);
      fullScreenEffect_800bb140.transforms
        .scaling(fullWidth, displayHeight_1f8003e4, 1.0f)
        .translate(0.0f, 0.0f, 156.0f)
      ;

      //LAB_80013b10
      RENDERER.queueOrthoModel(RENDERER.plainQuads.get(Translucency.B_MINUS_F), fullScreenEffect_800bb140.transforms, QueuedModelStandard.class)
        .colour(fullScreenEffect_800bb140.red1_18 / 255.0f, fullScreenEffect_800bb140.green1_10 / 255.0f, fullScreenEffect_800bb140.blue1_0c / 255.0f);
    }

    final int elapsed = Math.max(0, RENDERER.getVsyncCount() - fullScreenEffect_800bb140.startTime_04);
    final int v1 = Math.min(fullScreenEffect_800bb140.totalFrames_08, elapsed / 2);

    //LAB_800137d0
    final int colour;
    if(fullScreenEffect_800bb140.totalFrames_08 == 0) {
      colour = 0;
    } else {
      final int a1 = fullScreenEffect_800bb140._24;
      if(a1 == 0) {
        colour = 0;
      } else if(a1 == 1) {
        //LAB_80013818
        colour = v1 * 255 / fullScreenEffect_800bb140.totalFrames_08;
        //LAB_80013808
      } else if(a1 == 2) {
        //LAB_8001383c
        colour = v1 * 255 / fullScreenEffect_800bb140.totalFrames_08 ^ 0xff;

        if(colour == 0) {
          //LAB_80013874
          fullScreenEffect_800bb140._24 = 0;
        }
      } else {
        fullScreenEffect_800bb140.type_00 = 0;
        fullScreenEffect_800bb140._24 = 0;
        colour = 0;
      }
    }

    //LAB_80013880
    //LAB_80013884
    fullScreenEffect_800bb140.currentColour_28 = colour;

    if(colour != 0) {
      //LAB_800138f0
      //LAB_80013948
      switch(fullScreenEffect_800bb140.type_00) {
        case 1, 2 -> drawFullScreenRect(colour, Translucency.B_MINUS_F);
        case 3, 4 -> drawFullScreenRect(colour, Translucency.B_PLUS_F);

        case 5, 6 -> {
          final float fullWidth = Math.max(RENDERER.getNativeWidth(), RENDERER.getRenderAspectRatio() * displayHeight_1f8003e4);
          final int maxX = Math.max(1, (int)((fullWidth + BOXAGON_TILE_SIZE - 1) / BOXAGON_TILE_SIZE));
          final int maxDiag = Math.max(1, (maxX - 1) + (BOXAGON_ROWS - 1));
          final boolean isOut = fullScreenEffect_800bb140.type_00 == 5;

          ensureBoxagonBatchCapacity(maxX * BOXAGON_ROWS);
          boxagonBatchVertexCount = 0;

          final float[] verts = boxagonBatchObj.meshes[0].vertices();
          for(int x = 0; x < maxX; x++) {
            for(int y = 0; y < BOXAGON_ROWS; y++) {
              final int phase = (x + y) * BOXAGON_MAX_PHASE / maxDiag;
              final int angle = isOut ? colour - (BOXAGON_MAX_PHASE - phase) : colour - phase;
              writeBoxagonTile(verts, angle, x, y);
            }
          }

          if(boxagonBatchVertexCount > 0) {
            boxagonBatchObj.meshes[0].update();
            fullScreenEffect_800bb140.transforms.identity().setTranslation(0.0f, 0.0f, 120.0f);
            RENDERER.queueOrthoModel(boxagonBatchObj, fullScreenEffect_800bb140.transforms, QueuedModelStandard.class)
              .vertices(0, boxagonBatchVertexCount);
          }
        }
      }
    }

    //LAB_80013c20
  }

  @Method(0x80013c3cL)
  public static void drawFullScreenRect(final int colour, final Translucency transMode) {
    // Make sure effect fills the whole screen
    final float fullWidth = Math.max(RENDERER.getNativeWidth(), RENDERER.getRenderAspectRatio() * displayHeight_1f8003e4 * 1.1f);
    fullScreenEffect_800bb140.transforms
      .scaling(fullWidth, displayHeight_1f8003e4, 1.0f)
      .translate(0.0f, 0.0f, 120.0f)
    ;

    RENDERER.queueOrthoModel(RENDERER.plainQuads.get(transMode), fullScreenEffect_800bb140.transforms, QueuedModelStandard.class)
      .monochrome(colour / 255.0f)
      .worldScissor().set(0, 0, RENDERER.getRenderWidth(), RENDERER.getRenderHeight());
  }

  private static void ensureBoxagonBatchCapacity(final int requiredTiles) {
    if(boxagonBatchObj != null && boxagonBatchCapacityTiles >= requiredTiles) {
      return;
    }

    if(boxagonBatchObj != null) {
      boxagonBatchObj.delete();
      boxagonBatchObj = null;
    }

    boxagonBatchCapacityTiles = Math.max(48, requiredTiles);
    final int vertexCapacity = boxagonBatchCapacityTiles * BOXAGON_VERTICES_PER_TILE;
    final float[] vertices = new float[vertexCapacity * TmdObjLoader.VERTEX_SIZE];
    final Mesh mesh = RENDERER.api().makeMesh("BoxagonBatch", VertexOrder.TRIANGLES, vertices, vertexCapacity, false, false, null, BufferUsage.STREAMING);

    mesh.attribute(0, 0L, TmdObjLoader.POS_SIZE, TmdObjLoader.VERTEX_SIZE);
    int attrIndex = 1;
    int attrOffset = TmdObjLoader.POS_SIZE;
    mesh.attribute(attrIndex++, attrOffset, TmdObjLoader.NORM_SIZE, TmdObjLoader.VERTEX_SIZE);
    attrOffset += TmdObjLoader.NORM_SIZE;
    mesh.attribute(attrIndex++, attrOffset, TmdObjLoader.UV_SIZE, TmdObjLoader.VERTEX_SIZE);
    attrOffset += TmdObjLoader.UV_SIZE;
    mesh.attribute(attrIndex++, attrOffset, TmdObjLoader.TPAGE_SIZE, TmdObjLoader.VERTEX_SIZE);
    attrOffset += TmdObjLoader.TPAGE_SIZE;
    mesh.attribute(attrIndex++, attrOffset, TmdObjLoader.CLUT_SIZE, TmdObjLoader.VERTEX_SIZE);
    attrOffset += TmdObjLoader.CLUT_SIZE;
    mesh.attribute(attrIndex++, attrOffset, TmdObjLoader.COLOUR_SIZE, TmdObjLoader.VERTEX_SIZE);
    attrOffset += TmdObjLoader.COLOUR_SIZE;
    mesh.attribute(attrIndex, attrOffset, TmdObjLoader.FLAGS_SIZE, TmdObjLoader.VERTEX_SIZE);

    boxagonBatchObj = new MeshObj("BoxagonBatch", new Mesh[] { mesh }, false);
    boxagonBatchObj.persistent = true;
  }

  private static void writeBoxagonVertex(final float[] verts, final float px, final float py, final float shade) {
    int i = boxagonBatchVertexCount * TmdObjLoader.VERTEX_SIZE;
    verts[i++] = px;
    verts[i++] = py;
    verts[i++] = 0.0f;
    verts[i++] = 0.0f;
    verts[i++] = 0.0f;
    verts[i++] = 0.0f;
    verts[i++] = 0.0f;
    verts[i++] = 0.0f;
    verts[i++] = 0.0f;
    verts[i++] = 0.0f;
    verts[i++] = 0.0f;
    verts[i++] = shade;
    verts[i++] = shade;
    verts[i++] = shade;
    verts[i++] = 0.0f;
    verts[i  ] = TmdObjLoader.COLOURED_FLAG;
    boxagonBatchVertexCount++;
  }

  private static void writeBoxagonTile(final float[] verts, final int angle, final int x, final int y) {
    if(angle <= 0) {
      return;
    }

    final int sin;
    final int cos;
    if(angle > 123) {
      sin = 20;
      cos = 0;
    } else {
      final int theta = angle * 0x400 / 123;
      sin = rsin(theta) * 20 / 0x1000;
      cos = rcos(theta) / 17;
    }

    final float x0 = x * BOXAGON_TILE_SIZE;
    final float y0 = y * BOXAGON_TILE_SIZE;
    final float shade = cos / 255.0f;
    final float v0x = x0 - sin + 20.0f;
    final float v0y = y0 - sin + 20.0f;
    final float v1x = x0 + 40.0f;
    final float v1y = y0;
    final float v2x = x0;
    final float v2y = y0 + 40.0f;
    final float v3x = x0 + sin + 20.0f;
    final float v3y = y0 + sin + 20.0f;

    writeBoxagonVertex(verts, v0x, v0y, shade);
    writeBoxagonVertex(verts, v1x, v1y, shade);
    writeBoxagonVertex(verts, v2x, v2y, shade);
    writeBoxagonVertex(verts, v1x, v1y, shade);
    writeBoxagonVertex(verts, v2x, v2y, shade);
    writeBoxagonVertex(verts, v3x, v3y, shade);
  }

  @Method(0x80013d78L)
  public static void drawBoxagonEffect(final int angle, final int x, final int y) {
    if(angle <= 0) {
      return;
    }

    ensureBoxagonBatchCapacity(1);
    boxagonBatchVertexCount = 0;
    writeBoxagonTile(boxagonBatchObj.meshes[0].vertices(), angle, x, y);
    boxagonBatchObj.meshes[0].update();

    fullScreenEffect_800bb140.transforms.identity().setTranslation(0.0f, 0.0f, 120.0f);
    RENDERER.queueOrthoModel(boxagonBatchObj, fullScreenEffect_800bb140.transforms, QueuedModelStandard.class)
      .vertices(0, boxagonBatchVertexCount);
  }

  @ScriptDescription("Starts a full-screen fade effect")
  @ScriptParam(direction = ScriptParam.Direction.IN, type = ScriptParam.Type.INT, name = "type", description = "The type of effect to start")
  @ScriptParam(direction = ScriptParam.Direction.IN, type = ScriptParam.Type.INT, name = "frames", description = "The number of frames until the effect finishes")
  @Method(0x8001751cL)
  public static FlowControl scriptStartFadeEffect(final RunningScript<?> script) {
    startFadeEffect(script.params_20[0].get(), Math.max(1, script.params_20[1].get()));
    return FlowControl.CONTINUE;
  }
}
