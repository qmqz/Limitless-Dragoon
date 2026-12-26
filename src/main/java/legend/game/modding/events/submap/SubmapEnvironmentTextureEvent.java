package legend.game.modding.events.submap;

import legend.core.renderer.Texture;
import legend.game.modding.events.engine.InGameEvent;
import legend.game.submap.SMap;
import legend.game.submap.Submap;
import legend.game.types.GameState52c;

public class SubmapEnvironmentTextureEvent extends InGameEvent<SMap> implements LoadedSubmapEvent {
  private final Submap submap;
  public final int disk;
  public final int submapCut;
  public Texture background;
  public final Texture[] foregrounds;
  /** Optional native-pixel placement for cutouts supplied without the empty canvas margins. */
  public record ForegroundRegion(Texture texture, int x, int y, int canvasWidth, int canvasHeight) {}
  public final ForegroundRegion[] foregroundRegions;

  public SubmapEnvironmentTextureEvent(final SMap engineState, final GameState52c gameState, final Submap submap, final int disk, final int submapCut, final int foregroundCount) {
    super(engineState, gameState);
    this.submap = submap;
    this.disk = disk;
    this.submapCut = submapCut;
    this.foregrounds = new Texture[foregroundCount];
    this.foregroundRegions = new ForegroundRegion[foregroundCount];
  }

  @Override
  public Submap getSubmap() {
    return this.submap;
  }
}
