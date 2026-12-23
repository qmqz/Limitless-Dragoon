package legend.game.android;

/** Stand-in for {@code Future.State}, which Android only has from API 36. */
public enum FutureState {
  RUNNING,
  SUCCESS,
  FAILED,
  CANCELLED,
}
