package legend.game.inventory.screens.controls;

import legend.core.gte.MV;
import legend.core.renderer.Obj;
import legend.core.renderer.PolyBuilder;
import legend.core.renderer.QueuedModelStandard;
import legend.core.renderer.Translucency;
import legend.game.inventory.screens.Control;

import static legend.core.GameEngine.RENDERER;

/** Soft light brown bar behind whatever is currently selected */
public class SelectionBar extends Control {
  private static final float RADIUS = 3.0f;
  private static final int CORNER_SEGMENTS = 6;
  private static final float ALPHA = 0.26f;

  private final MV transforms = new MV();
  private Obj obj;

  public SelectionBar() {
    this.setSize(16, 16);
    this.ignoreInput();
  }

  @Override
  protected void onResize() {
    super.onResize();
    this.deleteObj();
  }

  @Override
  protected void delete() {
    super.delete();
    this.deleteObj();
  }

  private void deleteObj() {
    if(this.obj != null) {
      this.obj.delete();
      this.obj = null;
    }
  }

  @Override
  protected void render(final int x, final int y) {
    if(this.getWidth() <= 0 || this.getHeight() <= 0) {
      return;
    }

    if(this.obj == null) {
      this.obj = this.build();
    }

    // Half a layer back, so that it's behind the contents of controls with the same Z
    this.transforms.transfer.set(x, y, this.getZ() * 4.0f + 2.0f);

    RENDERER.queueOrthoModel(this.obj, this.transforms, QueuedModelStandard.class)
      .translucency(Translucency.HALF_B_PLUS_HALF_F)
      .alpha(ALPHA)
    ;
  }

  private Obj build() {
    final float width = this.getWidth();
    final float height = this.getHeight();
    final float radius = Math.min(RADIUS, Math.min(width, height) / 2.0f);
    final int points = 4 * (CORNER_SEGMENTS + 1);
    final float[] xs = new float[points];
    final float[] ys = new float[points];

    for(int i = 0; i < points; i++) {
      final int corner = i / (CORNER_SEGMENTS + 1);
      final double angle = (corner + (double)(i % (CORNER_SEGMENTS + 1)) / CORNER_SEGMENTS) * Math.PI / 2.0;
      final boolean left = corner == 1 || corner == 2;
      final boolean top = corner >= 2;
      xs[i] = (left ? radius : width - radius) + (float)Math.cos(angle) * radius;
      ys[i] = (top ? radius : height - radius) + (float)Math.sin(angle) * radius;
    }

    final PolyBuilder builder = new PolyBuilder("Selection bar")
      .disableBackfaceCulling();

    for(int i = 0; i < points; i++) {
      final int next = (i + 1) % points;
      builder.addVertex(width / 2.0f, height / 2.0f, 0.0f).rgb(0x90 / 255.0f, 0x58 / 255.0f, 0x20 / 255.0f);
      builder.addVertex(xs[i], ys[i], 0.0f);
      builder.addVertex(xs[next], ys[next], 0.0f);
    }

    return builder.build();
  }
}
