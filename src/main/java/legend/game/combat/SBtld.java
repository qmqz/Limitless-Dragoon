package legend.game.combat;

import legend.core.gpu.Bpp;
import legend.core.gte.MV;
import legend.core.memory.Method;
import legend.core.renderer.BufferUsage;
import legend.core.renderer.Obj;
import legend.core.renderer.QuadBuilder;
import legend.core.renderer.QueuedModelStandard;
import legend.core.renderer.Texture;
import legend.core.renderer.Translucency;
import legend.core.renderer.WidescreenMode;
import legend.game.Scus94491BpeSegment_800b;
import legend.game.characters.CharacterData2c;
import legend.game.combat.encounters.Encounter;
import legend.game.combat.types.BattleStateEf4;
import legend.game.combat.types.StageDeffThing08;
import legend.game.combat.ui.BattleDissolveDarkeningMetrics10;
import legend.game.types.BattleReportOverlay0e;
import legend.game.types.BattleReportOverlayList10;
import legend.lodmod.LodEncounters;
import legend.lodmod.LodMod;

import java.util.Iterator;

import static legend.core.GameEngine.CONFIG;
import static legend.core.GameEngine.REGISTRIES;
import static legend.core.GameEngine.RENDERER;
import static legend.game.FullScreenEffects.startFadeEffect;
import static legend.game.Graphics.clearBlue_800babc0;
import static legend.game.Graphics.clearGreen_800bb104;
import static legend.game.Graphics.clearRed_8007a3a8;
import static legend.game.Graphics.displayHeight_1f8003e4;
import static legend.game.Graphics.vsyncMode_8007a3b8;
import static legend.game.Scus94491BpeSegment.battlePreloadedEntities_1f8003f4;
import static legend.game.Scus94491BpeSegment.battleUiParts;
import static legend.game.Scus94491BpeSegment.rand;
import static legend.game.Scus94491BpeSegment.simpleRand;
import static legend.game.Scus94491BpeSegment_8004.battleReportOverlayLists_8004f658;
import static legend.game.Scus94491BpeSegment_800b.battleStage_800bb0f4;
import static legend.game.Scus94491BpeSegment_800b.encounterId_800bb0f8;
import static legend.game.Scus94491BpeSegment_800b.gameState_800babc8;
import static legend.game.modding.coremod.CoreMod.BATTLE_TRANSITION_MODE_CONFIG;
import static legend.game.modding.coremod.CoreMod.REDUCE_MOTION_FLASHING_CONFIG;
import static legend.game.modding.coremod.CoreMod.WIDESCREEN_MODE_CONFIG;
import static legend.game.sound.Audio.playMenuSound;

public final class SBtld {
  private SBtld() { }

  private static int _8004f6e4 = -1;

  private static int battleStartDelayTicks_8004f6ec;

  private static final BattleDissolveDarkeningMetrics10 dissolveDarkening_800bd700 = new BattleDissolveDarkeningMetrics10();
  private static int dissolveRowCount_800bd710;
  private static int dissolveIterationsPerformed_800bd714;
  private static int battleDissolveTicks;

  private static int _800bd740;

  public static void startLegacyEncounter(final int encounterId, final int stageId) {
    startEncounter(REGISTRIES.encounters.getEntry(LodMod.MOD_ID, LodEncounters.LEGACY[encounterId]).get(), stageId);
    encounterId_800bb0f8 = encounterId;
  }

  public static void startEncounter(final Encounter encounter, final int stageId) {
    encounterId_800bb0f8 = -1;
    battleStage_800bb0f4 = stageId;
    Scus94491BpeSegment_800b.encounter = encounter;
  }

  @Method(0x80018e84L)
  public static void drawBattleReportOverlays() {
    final int[] cluts = {0x42, 0x43};

    final Iterator<BattleReportOverlayList10> it = battleReportOverlayLists_8004f658.iterator();

    //LAB_80018f04
    while(it.hasNext()) {
      final BattleReportOverlayList10 current = it.next();
      current.ticksRemaining_03--;

      if(current.ticksRemaining_03 <= 0) {
        it.remove();
        continue;
      }

      //LAB_80018fd0
      //LAB_80018fd4
      for(int overlayIndex = 0; overlayIndex < current.overlays_04.length; overlayIndex++) {
        final BattleReportOverlay0e overlay = current.overlays_04[overlayIndex];

        overlay.negaticks_08++;

        if(overlay.negaticks_08 >= 0) {
          final boolean reduceMotion = CONFIG.getConfig(REDUCE_MOTION_FLASHING_CONFIG.get());
          if(overlay.state_0d == 0) {
            //LAB_80019040
            if(overlay._09 > 0) {
              overlay._09--;
            }

            if(overlay.widthScale_04 != 0) {
              overlay.widthScale_04 -= 0x492;
              overlay.heightScale_06 -= 0x492;
            }

            //LAB_80019094
            if(overlay._09 <= 0) {
              overlay.negaticks_08 = 0;

              if(!reduceMotion) {
                overlay.state_0d++;
              } else {
                // Skip flashing state 1 without leaving state 0 stuck decrementing _09 negative
                overlay._09 = (byte)(simpleRand() % 10 + 2);
                overlay.state_0d = 2;
              }
            }
          } else if(overlay.state_0d == 1) {
            if(reduceMotion) {
              overlay._09 = (byte)(simpleRand() % 10 + 2);
              overlay.state_0d = 2;
            } else {
              //LAB_800190d4
              overlay.clut_0c = cluts[overlay.flash_0d];
              overlay.flash_0d ^= 0x1;

              if(overlay.negaticks_08 >= 10) {
                overlay._09 = (byte)(simpleRand() % 10 + 2);
                overlay.state_0d++;
              }
            }
            //LAB_80019028
          } else if(overlay.state_0d == 2) {
            //LAB_80019164
            if(overlay._09 > 0) {
              overlay._09--;
            }

            if(overlay._09 <= 0) {
              //LAB_80019180
              overlay._09 = 8;
              overlay.state_0d++;
            }
          } else if(overlay.state_0d == 3) {
            //LAB_800191b8
            if(overlay._09 > 0) {
              overlay._09--;
            }

            if((overlay._09 & 0x1) != 0) {
              overlay.y_02++;
            }

            //LAB_800191e4
            overlay.heightScale_06 -= 0x200;

            if(overlay._09 <= 0) {
              overlay.negaticks_08 = -100;
            }
          }

          battleUiParts.queueLevelUp(overlay);
        }
      }
    }

    //LAB_800192b4
  }

  @Method(0x800192d8L)
  public static void addLevelUpOverlay(int x, final int y) {
    final BattleReportOverlayList10 s0 = new BattleReportOverlayList10();
    s0.ticksRemaining_03 = 52;

    battleReportOverlayLists_8004f658.add(s0);

    //LAB_800193dc
    for(int i = 0; i < 8; i++) {
      final BattleReportOverlay0e overlay = s0.overlays_04[i];
      overlay.x_00 = x - 6;
      overlay.y_02 = y - 16;
      overlay.widthScale_04 = 0x1ffe;
      overlay.heightScale_06 = 0x1ffe;
      overlay.negaticks_08 = (byte)~i;
      overlay._09 = (byte)(20 - i);
      overlay.letterIndex = i;
      overlay.clut_0c = 0x4a;
      overlay.translucency_0d = Translucency.B_PLUS_F;
      x += levelUpOffsets_80010334[i];
    }
  }

  @Method(0x80019470L)
  public static void clearBattleReportOverlays() {
    battleReportOverlayLists_8004f658.clear();
  }

  @Method(0x8001b410L)
  public static void tickAndRenderTransitionIntoBattle() {
    if(_8004f6e4 == -1) {
      return;
    }

    renderCombatDissolveEffect();

    if(_800bd740 >= 0) {
      _800bd740--;
      return;
    }

    //LAB_8001b460
    if(dissolveDarkening_800bd700.active_00) {
      tickBattleDissolveDarkening();
    }

    final BattleTransitionMode mode = CONFIG.getConfig(BATTLE_TRANSITION_MODE_CONFIG.get());
    final int speedDivisor = mode == BattleTransitionMode.NORMAL ? 1 : 2;
    final int safeVsync = Math.max(1, vsyncMode_8007a3b8);

    //LAB_8001b480
    if((BattleStateEf4.getBattleFlags() & 0x2) != 0) { // Combat controller script is loaded
      if(battleStartDelayTicks_8004f6ec == 0) {
        battleStartDelayTicks_8004f6ec = 1;
        setBattleDissolveDarkeningMetrics(true, Math.max(1, 300 / safeVsync / speedDivisor));
        startFadeEffect(1, 1);
      }
    }

    //LAB_8001b4c0
    if(battleStartDelayTicks_8004f6ec != 0) {
      //LAB_8001b4d4
      if(battleStartDelayTicks_8004f6ec >= 150 / safeVsync / speedDivisor || mode == BattleTransitionMode.INSTANT) {
        _8004f6e4 = -1;
        deleteDissolveSquare();
        BattleStateEf4.orBattleFlags(0x1);
      }

      //LAB_8001b518
      battleStartDelayTicks_8004f6ec++;
    }

    //LAB_8001b528
    //LAB_8001b53c
  }

  /** To determine if we need to rebuild the quad because the UVs changed */
  private static float dissolveDisplayWidth;
  private static Obj dissolveSquare;
  private static final MV dissolveTransforms = new MV();

  @Method(0x8001b54cL)
  public static void renderCombatDissolveEffect() {
    if(dissolveDisplayWidth <= 0.0f) {
      dissolveDisplayWidth = Math.max(1.0f, RENDERER.getNativeWidth());
    }

    final Texture lastFrame = RENDERER.getLastFrame();
    if(lastFrame == null) {
      return;
    }

    final int safeDisplayHeight = Math.max(1, displayHeight_1f8003e4);
    battleDissolveTicks += Math.max(1, vsyncMode_8007a3b8);

    if(!CONFIG.getConfig(REDUCE_MOTION_FLASHING_CONFIG.get()) && ((battleDissolveTicks & 0x1) == 0 || CONFIG.getConfig(BATTLE_TRANSITION_MODE_CONFIG.get()) == BattleTransitionMode.FAST)) {
      final float width;
      final float offset;
      final boolean isWidescreen = CONFIG.getConfig(WIDESCREEN_MODE_CONFIG.get()) == WidescreenMode.WIDESCREEN && lastFrame.height > 0 && RENDERER.getNativeHeight() > 0;

      // Make sure effect fills the whole screen
      if(isWidescreen) {
        width = Math.round(lastFrame.width / ((float)lastFrame.height / RENDERER.getNativeHeight())) + 1 & ~1;
        offset = width - RENDERER.getNativeWidth();
      } else {
        width = dissolveDisplayWidth;
        offset = 0.0f;
      }

      final int numberOfBlocksY = Math.max(1, safeDisplayHeight / 8);
      final int blockHeight = Math.max(1, 100 / numberOfBlocksY);

      if(dissolveIterationsPerformed_800bd714 >= blockHeight) {
        dissolveIterationsPerformed_800bd714 = 0;
        dissolveRowCount_800bd710++;

        if(dissolveRowCount_800bd710 > numberOfBlocksY) {
          dissolveRowCount_800bd710 = numberOfBlocksY;
        }
      }

      // Batch all dissolve tiles into a single streaming mesh draw call instead of ~1,600 separate draws/frame
      final int cols = (int)Math.ceil(width / 32.0f * 4.0f);
      if(dissolveRowCount_800bd710 > 0 && cols > 0) {
        final float uvSpan = Math.max(8.0f, isWidescreen ? width : dissolveDisplayWidth);
        final float halfOffset = offset * 0.5f;
        final float uvW = 7.0f / uvSpan;
        final float uvH = -8.0f / 240.0f;
        final float uvVBaseOffset = 8.0f / 240.0f;
        final float invDisplayH = 1.0f / (float)safeDisplayHeight;

        final QuadBuilder dissolveBatch = new QuadBuilder("Battle Dissolve Batch")
          .bufferUsage(BufferUsage.STREAMING)
          .translucency(Translucency.HALF_B_PLUS_HALF_F);

        //LAB_8001b608
        int offsetY = 2;

        //LAB_8001b620
        for(int row = 0; row < dissolveRowCount_800bd710; row++) {
          int offsetX = 0;
          final int v = safeDisplayHeight - dissolveRowCount_800bd710 * 8 + row * 8;
          final float v0 = (safeDisplayHeight - v) * invDisplayH + uvVBaseOffset;

          //LAB_8001b664
          for(int col = 0; col < cols; col++) {
            final int u = col * 8;

            //LAB_8001b6a4
            int jitterX = rand() % 4;
            if((rand() & 1) != 0) {
              jitterX = -jitterX;
            }

            //LAB_8001b6dc
            final int jitterY = rand() % 6;
            final float left = offsetX + jitterX - halfOffset;
            final float top = v + offsetY + jitterY;
            final float u0 = Math.min(u, uvSpan - 7.0f) / uvSpan;

            dissolveBatch.add()
              .bpp(Bpp.BITS_24)
              .pos(left, top, 24.0f)
              .posSize(8.0f, 8.0f)
              .uv(u0, v0)
              .uvSize(uvW, uvH);

            offsetX += 8;
          }

          //LAB_8001b8b8
          offsetY += 2;
        }

        final Obj batchObj = dissolveBatch.build();
        batchObj.delete(); // Deferred until next frame's Obj.deleteObjects()
        dissolveTransforms.transfer.set(0.0f, 0.0f, 0.0f);
        RENDERER.queueOrthoModel(batchObj, dissolveTransforms, QueuedModelStandard.class)
          .texture(lastFrame)
          .monochrome(dissolveDarkening_800bd700.brightnessAccumulator_08);
      }

      dissolveIterationsPerformed_800bd714++;
    }

    renderBattleStartingScreenDarkening();
  }

  private static final MV darkeningTransforms = new MV();

  /** The game doesn't continue rendering when battles are loading, this basically continues rendering the last frame that was rendered, but slightly darker each time */
  @Method(0x8001bbccL)
  public static void renderBattleStartingScreenDarkening() {
    final Texture lastFrame = RENDERER.getLastFrame();
    if(lastFrame == null) {
      return;
    }

    final float width;
    final float offset;

    // Make sure effect fills the whole screen
    if(CONFIG.getConfig(WIDESCREEN_MODE_CONFIG.get()) == WidescreenMode.WIDESCREEN && lastFrame.height > 0 && RENDERER.getNativeHeight() > 0) {
      width = Math.round(lastFrame.width / ((float)lastFrame.height / RENDERER.getNativeHeight())) + 1 & ~1;
      offset = width - RENDERER.getNativeWidth();
    } else {
      width = dissolveDisplayWidth;
      offset = 0.0f;
    }

    darkeningTransforms.transfer.set(-offset / 2.0f, 0.0f, 25.0f);
    darkeningTransforms.scaling(width, displayHeight_1f8003e4, 1.0f);
    RENDERER.queueOrthoModel(RENDERER.renderBufferQuad, darkeningTransforms, QueuedModelStandard.class)
      .texture(lastFrame)
      .monochrome(dissolveDarkening_800bd700.brightnessAccumulator_08);
  }

  public static void deleteDissolveSquare() {
    if(dissolveSquare != null) {
      dissolveSquare.delete();
      dissolveSquare = null;
    }
  }

  @Method(0x8001c4ecL)
  public static void clearCombatVars() {
    battleStartDelayTicks_8004f6ec = 0;
    playMenuSound(16); // play battle transition sound
    vsyncMode_8007a3b8 = 1;
    _800bd740 = 2;
    dissolveDarkening_800bd700.active_00 = false;
    dissolveDarkening_800bd700.framesRemaining_04 = 0;
    dissolveDarkening_800bd700.brightnessAccumulator_08 = 1.0f;
    dissolveIterationsPerformed_800bd714 = 0;
    dissolveRowCount_800bd710 = 0;
    battleDissolveTicks = 0;
    clearRed_8007a3a8 = 0;
    clearGreen_800bb104 = 0;
    clearBlue_800babc0 = 0;
    _8004f6e4 = 1;
    dissolveDisplayWidth = Math.max(1.0f, RENDERER.getNativeWidth());

    deleteDissolveSquare();
  }

  @Method(0x8001c594L)
  public static void setBattleDissolveDarkeningMetrics(final boolean active, final int frames) {
    final int safeFrames = Math.max(1, frames);
    dissolveDarkening_800bd700.active_00 = active;
    dissolveDarkening_800bd700.framesRemaining_04 = safeFrames;
    dissolveDarkening_800bd700.brightnessAccumulator_08 = 1.0f;
    dissolveDarkening_800bd700.brightnessStep_0c = 0.1f / safeFrames;
  }

  @Method(0x8001c5bcL)
  public static void tickBattleDissolveDarkening() {
    if(dissolveDarkening_800bd700.active_00) {
      dissolveDarkening_800bd700.framesRemaining_04--;
      dissolveDarkening_800bd700.brightnessAccumulator_08 -= dissolveDarkening_800bd700.brightnessStep_0c;

      if(dissolveDarkening_800bd700.framesRemaining_04 <= 0) {
        dissolveDarkening_800bd700.active_00 = false;
      }
    }
  }

  @Method(0x80109250L)
  public static void loadAdditions() {
    battlePreloadedEntities_1f8003f4.dragoonAdditionHits_38.clear();

    for(int charSlot = 0; charSlot < gameState_800babc8.charIds_88.size(); charSlot++) {
      final CharacterData2c character = gameState_800babc8.getCharacterBySlot(charSlot);
      battlePreloadedEntities_1f8003f4.dragoonAdditionHits_38.add(character.getDragoonAddition());
    }
  }

  public static final int[] levelUpOffsets_80010334 = {8, 8, 8, 8, 15, 8, 8, 0};

  public static final StageDeffThing08[] _8011517c = {
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 2, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(2, 4, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 1, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(4, 2, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(2, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(1, 1, 1),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(4, 0, 0),
    new StageDeffThing08(0, 32768, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(1, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 32768, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 4, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
    new StageDeffThing08(0, 0, 0),
  };
}
