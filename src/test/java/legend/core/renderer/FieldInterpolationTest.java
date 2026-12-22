package legend.core.renderer;

import legend.core.QueuePool;
import legend.core.gte.MV;
import legend.core.renderer.FrameInterpolatorTest.TestObj;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.BufferUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Two frames per tick, i.e. 60 ticks per second at 120 FPS */
class FieldInterpolationTest {
  private static final float EPSILON = 0.001f;

  private final FrameInterpolator interpolator = new FrameInterpolator();
  private final Camera camera = new QuaternionCamera(0.0f, 0.0f, 0.0f);
  private final Object submap = new Object();
  private final Object sobj = new Object();
  private final Obj background = new TestObj("background");
  private final Obj cutout = new TestObj("cutout");
  private final Obj body = new TestObj("body");
  private RenderBatch batch;

  @BeforeEach
  void setUp() {
    this.batch = new RenderBatch(new RenderEngine(), BufferUtils.createFloatBuffer(1024));
    this.interpolator.setScene("field");
  }

  private void beginTick() {
    this.batch.reset();
    this.interpolator.requestField(2, 120);
  }

  private void beginTick(final Object background, final float scroll) {
    this.beginTick();
    this.interpolator.scroll(background, scroll, 0.0f);
  }

  private void endTick() {
    this.interpolator.capture(this.batch, List.of(), this.camera, 120);
  }

  private QueuedModel<?, ?> queue2d(final Obj obj, final Object owner, final InterpolationMode mode, final float x, final float z) {
    final MV mv = new MV();
    mv.transfer.set(x, 0.0f, z);
    final QueuedModel<?, ?> model = this.batch.queueOrthoModel(obj, mv, QueuedModelStandard.class);
    model.interpolationOwner = owner;
    model.interpolationMode = mode;
    return model;
  }

  private QueuedModel<?, ?> queueBackground(final Obj obj, final float x, final float z) {
    return this.queue2d(obj, this.submap, InterpolationMode.SCROLLING, x, z);
  }

  private QueuedModel<?, ?> queueSobj(final float x, final float scroll) {
    final MV mv = new MV();
    mv.transfer.set(x, 0.0f, 0.0f);
    final QueuedModel<?, ?> model = this.batch.queueModel(this.body, mv, QueuedModelStandard.class).screenspaceOffset(scroll, 0.0f);
    model.interpolationOwner = this.sobj;
    model.interpolationMode = InterpolationMode.RIGID;
    return model;
  }

  private float screenX(final QueuedModel<?, ?> model) {
    return model.transforms.m30() + model.screenspaceOffset.x - (this.isOrtho(model) ? this.batch.widescreenOrthoOffsetX : 0.0f);
  }

  private boolean isOrtho(final QueuedModel<?, ?> model) {
    final QueuePool<QueuedModel<?, ?>> pool = this.batch.orthoPool;
    for(int i = 0; i < pool.size(); i++) {
      if(pool.get(i) == model) {
        return true;
      }
    }

    return false;
  }

  private void nextFrame() {
    assertTrue(this.interpolator.hasPendingFrame());
    this.interpolator.nextFrame();
    this.interpolator.apply(this.batch, this.camera);
  }

  /** Draws the frame in between two ticks */
  private void inBetween() {
    this.interpolator.apply(this.batch, this.camera);
  }

  private void assertX(final float expected, final QueuedModel<?, ?> model) {
    assertEquals(expected, this.screenX(model), EPSILON);
  }

  @Test
  void backgroundAndCharactersScrollTogether() {
    QueuedModel<?, ?> back = null;
    QueuedModel<?, ?> npc = null;
    for(int i = 0; i < 3; i++) {
      this.beginTick(this.submap, i * 6.0f);
      back = this.queueBackground(this.background, i * 6.0f, 1000.0f);
      npc = this.queueSobj(50.0f, i * 6.0f);
      this.endTick();
    }

    this.inBetween();
    this.assertX(9.0f, back);
    this.assertX(59.0f, npc);
    this.nextFrame();
    this.assertX(12.0f, back);
    this.assertX(62.0f, npc);
  }

  @Test
  void newAndTeleportingThingsStillScroll() {
    final Obj trail = new TestObj("trail");
    this.beginTick(this.submap, 0.0f);
    this.queueBackground(this.background, 0.0f, 1000.0f);
    this.queueSobj(0.0f, 0.0f);
    final QueuedModel<?, ?> dust = this.queueBackground(this.cutout, 0.0f, 10.0f);
    dust.interpolationKey(this.sobj);
    this.endTick();

    this.beginTick(this.submap, 8.0f);
    final QueuedModel<?, ?> back = this.queueBackground(this.background, 8.0f, 1000.0f);
    final QueuedModel<?, ?> teleported = this.queueSobj(500.0f, 8.0f);
    final QueuedModel<?, ?> appeared = this.queueBackground(this.background, 38.0f, 500.0f);
    appeared.interpolationKey(this.background);
    final QueuedModel<?, ?> jumped = this.queueBackground(this.cutout, 208.0f, 10.0f);
    jumped.interpolationKey(this.sobj);
    trail.deleted = true;
    final QueuedModel<?, ?> oneShot = this.queueBackground(trail, 108.0f, 500.0f);
    this.endTick();

    this.inBetween();
    this.assertX(4.0f, back);
    this.assertX(504.0f, teleported);
    this.assertX(34.0f, appeared);
    this.assertX(204.0f, jumped);
    this.assertX(104.0f, oneShot);
    this.nextFrame();
    this.assertX(8.0f, back);
    this.assertX(508.0f, teleported);
    this.assertX(38.0f, appeared);
    this.assertX(208.0f, jumped);
    this.assertX(108.0f, oneShot);
  }

  @Test
  void scrollCutsSnapEverything() {
    QueuedModel<?, ?> back = null;
    QueuedModel<?, ?> npc = null;
    for(int i = 0; i < 2; i++) {
      this.beginTick(this.submap, i * 100.0f);
      back = this.queueBackground(this.background, i * 100.0f, 1000.0f);
      npc = this.queueSobj(i * 5.0f, i * 100.0f);
      this.endTick();
    }

    this.inBetween();
    this.assertX(100.0f, back);
    this.assertX(105.0f, npc);
  }

  @Test
  void roomChangesSnapEverything() {
    this.beginTick(this.submap, 0.0f);
    this.queueSobj(0.0f, 0.0f);
    this.endTick();

    this.beginTick(new Object(), 2.0f);
    final QueuedModel<?, ?> npc = this.queueSobj(5.0f, 2.0f);
    this.endTick();
    this.inBetween();
    this.assertX(7.0f, npc);
  }

  @Test
  void nothingBlendsAcrossEngineStates() {
    this.beginTick();
    this.queueSobj(0.0f, 0.0f);
    this.endTick();

    this.interpolator.setScene("world map");
    this.beginTick();
    final QueuedModel<?, ?> npc = this.queueSobj(5.0f, 0.0f);
    this.endTick();
    this.inBetween();
    this.assertX(5.0f, npc);

    this.beginTick();
    final QueuedModel<?, ?> next = this.queueSobj(9.0f, 0.0f);
    this.endTick();
    this.inBetween();
    this.assertX(7.0f, next);
  }

  /** Cutouts move in front of or behind characters from one tick to the next */
  @Test
  void depthOf2dLayersIsNeverBlended() {
    QueuedModel<?, ?> layer = null;
    for(int i = 0; i < 2; i++) {
      this.beginTick(this.submap, i * 4.0f);
      layer = this.queueBackground(this.cutout, i * 4.0f, i * 3000.0f + 160.0f);
      this.endTick();
    }

    this.inBetween();
    this.assertX(2.0f, layer);
    assertEquals(3160.0f, layer.transforms.m32(), EPSILON);
  }

  @Test
  void uiDoesNotScroll() {
    QueuedModel<?, ?> text = null;
    for(int i = 0; i < 2; i++) {
      this.beginTick(this.submap, i * 4.0f);
      text = this.queue2d(this.cutout, null, InterpolationMode.INDIVIDUAL, 30.0f + i, 1.0f);
      this.endTick();
    }

    this.inBetween();
    this.assertX(31.0f, text);
  }

  @Test
  void backgroundEdgesScroll() {
    QueuedModel<?, ?> back = null;
    for(int i = 0; i < 2; i++) {
      this.beginTick(this.submap, i * 4.0f);
      back = this.queueBackground(this.background, i * 4.0f, 1000.0f);
      back.worldScissor.set(100 + i * 20, 0, 800, 720);
      this.endTick();
    }

    this.inBetween();
    assertEquals(110, back.worldScissor.x);
    assertEquals(800, back.worldScissor.w);
    this.nextFrame();
    assertEquals(120, back.worldScissor.x);
    assertEquals(800, back.worldScissor.w);
  }
}
