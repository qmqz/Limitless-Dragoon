package legend.core.renderer;

/** Frame rates that everything other than battles can be rendered at. Game logic isn't affected by this. */
public enum FieldFrameRate {
  /** As many frames as there are ticks */
  ORIGINAL(0),
  FPS_120(120),
  FPS_240(240),
  ;

  public final int fps;

  FieldFrameRate(final int fps) {
    this.fps = fps;
  }
}
