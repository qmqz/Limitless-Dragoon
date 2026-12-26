package legend.game.combat.effects;

import legend.core.renderer.QueuedModelStandard;
import legend.core.memory.Method;
import legend.game.scripting.ScriptState;
import legend.core.renderer.Translucency;

import static legend.core.GameEngine.RENDERER;
import static legend.game.FullScreenEffects.fullScreenEffect_800bb140;
import static legend.game.Graphics.displayHeight_1f8003e4;

public class FullScreenOverlayEffect0e implements Effect<EffectManagerParams.VoidType> {
  private int r_00;
  private int g_02;
  private int b_04;
  private final int targetR;
  private final int targetG;
  private final int targetB;
  private int ticksRemaining_0c;

  public FullScreenOverlayEffect0e(final int r, final int g, final int b, final int fullR, final int fullG, final int fullB, final int ticks) {
    this.targetR = fullR;
    this.targetG = fullG;
    this.targetB = fullB;
    this.r_00 = ticks > 0 ? r : fullR;
    this.g_02 = ticks > 0 ? g : fullG;
    this.b_04 = ticks > 0 ? b : fullB;
    this.ticksRemaining_0c = Math.max(0, ticks);
  }

  @Override
  @Method(0x800cea9cL)
  public void tick(final ScriptState<EffectManagerData6c<EffectManagerParams.VoidType>> state) {
    // An 8.8 colour delta can exceed a signed short. Carry the remainder
    // forward so the last tick always reaches the requested colour.
    if(this.ticksRemaining_0c > 0) {
      this.r_00 += (this.targetR - this.r_00) / this.ticksRemaining_0c;
      this.g_02 += (this.targetG - this.g_02) / this.ticksRemaining_0c;
      this.b_04 += (this.targetB - this.b_04) / this.ticksRemaining_0c;
      this.ticksRemaining_0c--;
    }

    //LAB_800ceb20
  }

  @Override
  @Method(0x800ceb28L)
  public void render(final ScriptState<EffectManagerData6c<EffectManagerParams.VoidType>> state) {
    final EffectManagerData6c<EffectManagerParams.VoidType> manager = state.innerStruct_00;

    // Make sure effect fills the whole screen
    final float fullWidth = Math.max(RENDERER.getNativeWidth(), (float)RENDERER.getRenderWidth() / RENDERER.getRenderHeight() * displayHeight_1f8003e4 * 1.1f);
    fullScreenEffect_800bb140.transforms
      .scaling(fullWidth, displayHeight_1f8003e4, 1.0f)
      .translate(0.0f, 0.0f, 120.0f)
    ;

    //LAB_800139c4
    RENDERER.queueOrthoModel(RENDERER.opaqueQuad, fullScreenEffect_800bb140.transforms, QueuedModelStandard.class)
      .translucency(Translucency.of(manager.params_10.flags_00 >>> 28 & 0b11))
      .colour((this.r_00 >> 8) / 255.0f, (this.g_02 >> 8) / 255.0f, (this.b_04 >> 8) / 255.0f);
  }

  @Override
  public void destroy(final ScriptState<EffectManagerData6c<EffectManagerParams.VoidType>> state) {

  }
}
