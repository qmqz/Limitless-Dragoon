package legend.game.inventory.screens.controls;

import legend.core.gte.MV;
import legend.core.renderer.DepthComparator;
import legend.core.renderer.MeshObj;
import legend.core.renderer.PolyBuilder;
import legend.core.renderer.QueuedModelStandard;
import legend.game.inventory.screens.Control;

import java.util.EnumMap;
import java.util.Map;

import static legend.core.GameEngine.CONFIG;
import static legend.core.GameEngine.RENDERER;
import static legend.game.modding.coremod.CoreMod.REDUCE_MOTION_FLASHING_CONFIG;

/** Light brown arrow with a dark outline, so that it's visible on both the light menu background and the darker controls. Glows gently and bobs a little in the direction it points. */
public class Arrow extends Control {
  /** Length of one glow and bob */
  private static final long PERIOD_NANOS = 1_800_000_000L;
  /** How far arrows move each way */
  private static final float BOB = 0.5f;
  /** The row marker stands on its own, so it can move a little more */
  private static final float BOB_LEFT = 0.8f;
  /** How much darker or brighter the arrow gets */
  private static final float GLOW = 0.1f;

  private static final Map<Direction, MeshObj> MESHES = new EnumMap<>(Direction.class);

  private final Direction direction;
  private final MV transforms = new MV();

  public Arrow(final Direction direction) {
    this.direction = direction;
    this.ignoreInput();

    if(direction == Direction.LEFT) {
      this.setSize(6, 8);
    } else {
      this.setSize(7, 6);
    }
  }

  /** Positions the arrow by its centre */
  public void setCentre(final int x, final int y) {
    this.setPos(x - this.getWidth() / 2, y - this.getHeight() / 2);
  }

  @Override
  protected void render(final int x, final int y) {
    // Runs off the clock, so it's equally smooth at any frame rate and all arrows move together
    final float wave = CONFIG.getConfig(REDUCE_MOTION_FLASHING_CONFIG.get()) ? 0.0f : (float)Math.sin(System.nanoTime() % PERIOD_NANOS * (Math.PI * 2.0) / PERIOD_NANOS);
    // Up/down arrows never move sideways, that looks like twitching
    final float bobX = this.direction == Direction.LEFT ? wave * BOB_LEFT : 0.0f;
    final float bobY = this.direction == Direction.LEFT ? 0.0f : wave * BOB;

    this.transforms.scaling(this.getWidth(), this.getHeight(), 1.0f);
    this.transforms.transfer.set(x + bobX, y + bobY, this.getZ() * 4.0f);

    RENDERER.queueOrthoModel(MESHES.computeIfAbsent(this.direction, Arrow::build), this.transforms, QueuedModelStandard.class)
      .opaqueDepthComparator(DepthComparator.LESS_THAN_OR_EQUAL)
      .monochrome(1.0f + wave * GLOW)
    ;
  }

  private static MeshObj build(final Direction direction) {
    final PolyBuilder builder = new PolyBuilder("Menu arrow " + direction)
      .disableBackfaceCulling();

    addTriangle(builder, direction, 0.0f, 0.0f, 1.0f, 0x48, 0x2c, 0x18);
    addTriangle(builder, direction, 0.24f, 0.13f, 0.75f, 0xe0, 0xb4, 0x74);

    final MeshObj obj = builder.build();
    obj.persistent = true;
    return obj;
  }

  /**
   * @param side Distance from the sides to the wide end
   * @param base Distance from the wide edge
   * @param tip Position of the point, measured from the wide edge
   */
  private static void addTriangle(final PolyBuilder builder, final Direction direction, final float side, final float base, final float tip, final int r, final int g, final int b) {
    addVertex(builder, direction, side, base, r, g, b);
    addVertex(builder, direction, 1.0f - side, base, r, g, b);
    addVertex(builder, direction, 0.5f, tip, r, g, b);
  }

  /** Coordinates are for an arrow pointing down */
  private static void addVertex(final PolyBuilder builder, final Direction direction, final float x, final float y, final int r, final int g, final int b) {
    switch(direction) {
      case UP -> builder.addVertex(x, 1.0f - y, 0.0f);
      case DOWN -> builder.addVertex(x, y, 0.0f);
      case LEFT -> builder.addVertex(1.0f - y, x, 0.0f);
    }

    builder.rgb(r / 255.0f, g / 255.0f, b / 255.0f);
  }

  public enum Direction {
    UP,
    DOWN,
    LEFT,
  }
}
