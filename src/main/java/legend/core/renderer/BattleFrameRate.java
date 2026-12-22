package legend.core.renderer;

/** Frame rates that battles can be rendered at, battle logic always runs at 20 FPS */
public enum BattleFrameRate {
  FPS_20(20),
  FPS_60(60),
  FPS_120(120),
  FPS_240(240),
  ;

  public final int fps;

  BattleFrameRate(final int fps) {
    this.fps = fps;
  }
}
