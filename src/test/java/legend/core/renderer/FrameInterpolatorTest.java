package legend.core.renderer;

import legend.core.gte.MV;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.BufferUtils;

import java.nio.FloatBuffer;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FrameInterpolatorTest {
  private static final float EPSILON = 0.001f;

  private final FrameInterpolator interpolator = new FrameInterpolator();
  private final Camera camera = new QuaternionCamera(0.0f, 0.0f, 0.0f);
  private final Object owner = new Object();
  private final Obj obj = new TestObj("obj");
  private RenderBatch batch;

  @BeforeEach
  void setUp() {
    this.batch = new RenderBatch(new RenderEngine(), BufferUtils.createFloatBuffer(1024));
  }

  private void beginTick() {
    this.batch.reset();
    this.interpolator.request(3, 60);
  }

  private void endTick() {
    this.interpolator.capture(this.batch, List.of(), this.camera, 60);
  }

  private QueuedModel<?, ?> queue(final Obj obj, final Object owner, final InterpolationMode mode, final float x) {
    final MV mv = new MV();
    mv.transfer.set(x, 0.0f, 0.0f);
    return own(this.batch.queueModel(obj, mv, QueuedModelStandard.class), owner, mode);
  }

  private QueuedModel<?, ?> queueOrtho(final Object owner, final float x) {
    final MV mv = new MV();
    mv.transfer.set(x, 0.0f, 0.0f);
    return own(this.batch.queueOrthoModel(this.obj, mv, QueuedModelStandard.class), owner, InterpolationMode.INDIVIDUAL);
  }

  private static QueuedModel<?, ?> own(final QueuedModel<?, ?> model, final Object owner, final InterpolationMode mode) {
    model.interpolationOwner = owner;
    model.interpolationMode = mode;
    return model;
  }

  /** Returns the X coordinates of each model for each of the frames rendered for the current tick */
  private float[][] renderTick(final QueuedModel<?, ?>... models) {
    final float[][] out = new float[models.length][3];

    for(int frame = 0; frame < 3; frame++) {
      if(frame != 0) {
        assertTrue(this.interpolator.hasPendingFrame());
        this.interpolator.nextFrame();
      }

      this.interpolator.apply(this.batch, this.camera);
      for(int i = 0; i < models.length; i++) {
        out[i][frame] = models[i].transforms.m30();
      }
      this.interpolator.restoreCamera(this.batch, this.camera);
    }

    assertFalse(this.interpolator.hasPendingFrame());
    return out;
  }

  private float[] tick(final InterpolationMode mode, final float x) {
    this.beginTick();
    final QueuedModel<?, ?> model = this.queue(this.obj, this.owner, mode, x);
    this.endTick();
    return this.renderTick(model)[0];
  }

  private static void assertFrames(final float[] actual, final float a, final float b, final float c) {
    assertEquals(a, actual[0], EPSILON);
    assertEquals(b, actual[1], EPSILON);
    assertEquals(c, actual[2], EPSILON);
  }

  @Test
  void blendsTowardsTheCurrentTick() {
    assertFrames(this.tick(InterpolationMode.INDIVIDUAL, 100.0f), 100.0f, 100.0f, 100.0f);
    assertFrames(this.tick(InterpolationMode.INDIVIDUAL, 130.0f), 110.0f, 120.0f, 130.0f);
    assertFrames(this.tick(InterpolationMode.INDIVIDUAL, 100.0f), 120.0f, 110.0f, 100.0f);
  }

  @Test
  void lastFrameIsExactlyWhatTheTickQueued() {
    final Matrix4f[] expected = new Matrix4f[2];

    for(int i = 0; i < 2; i++) {
      this.beginTick();
      final MV mv = new MV();
      mv.rotationXYZ(0.3f + i * 0.2f, i * 0.7f, 1.1f).scale(1.0f, 2.0f + i, -0.5f);
      mv.transfer.set(i * 50.0f, 3.0f, 7.0f);
      final QueuedModel<?, ?> model = own(this.batch.queueModel(this.obj, mv, QueuedModelStandard.class), this.owner, InterpolationMode.INDIVIDUAL);
      expected[i] = new Matrix4f(model.transforms);
      this.endTick();
      this.renderTick(model);
      assertEquals(expected[i], model.transforms);
    }
  }

  @Test
  void rotationDoesNotSquashTheModel() {
    QueuedModel<?, ?> model = null;
    for(int i = 0; i < 2; i++) {
      this.beginTick();
      final MV mv = new MV();
      mv.rotationY(i * 2.5f);
      model = own(this.batch.queueModel(this.obj, mv, QueuedModelStandard.class), this.owner, InterpolationMode.INDIVIDUAL);
      this.endTick();
    }

    this.interpolator.apply(this.batch, this.camera);
    final Vector3f scale = model.transforms.getScale(new Vector3f());
    assertEquals(1.0f, scale.x, EPSILON);
    assertEquals(1.0f, scale.y, EPSILON);
    assertEquals(1.0f, scale.z, EPSILON);
    assertEquals(new Matrix4f().rotationY(2.5f / 3.0f).m00(), model.transforms.m00(), EPSILON);
  }

  /** Some submap cameras, e.g. the forest's, are slightly skewed. Losing that made everything 3D flicker between two places. */
  @Test
  void skewedCameraThatDoesNotMoveIsTheSameEveryFrame() {
    final Matrix4f view = new Matrix4f().translation(120.0f, -340.0f, 2600.0f).rotateX(0.6f).rotateY(0.9f);
    view.m10(view.m10() + 0.003f).m21(view.m21() - 0.004f).m02(view.m02() + 0.002f);

    for(int i = 0; i < 2; i++) {
      this.beginTick();
      this.camera.getView().set(view);
      this.endTick();
    }

    final Vector3f expected = view.transformPosition(new Vector3f(900.0f, 50.0f, -700.0f));
    for(int frame = 0; frame < 3; frame++) {
      if(frame != 0) {
        this.interpolator.nextFrame();
      }

      this.interpolator.apply(this.batch, this.camera);
      final Vector3f actual = this.camera.getView().transformPosition(new Vector3f(900.0f, 50.0f, -700.0f));
      assertEquals(0.0f, expected.distance(actual), 0.05f);
      this.interpolator.restoreCamera(this.batch, this.camera);
    }
  }

  @Test
  void teleportsSnap() {
    this.tick(InterpolationMode.RIGID, 0.0f);
    this.tick(InterpolationMode.RIGID, 10.0f);
    assertFrames(this.tick(InterpolationMode.RIGID, 2000.0f), 2000.0f, 2000.0f, 2000.0f);
    // and doesn't mess up what comes after
    assertFrames(this.tick(InterpolationMode.RIGID, 2030.0f), 2010.0f, 2020.0f, 2030.0f);
  }

  @Test
  void bodiesSnapAsAWhole() {
    final Obj arm = new TestObj("arm");
    QueuedModel<?, ?> a = null;
    QueuedModel<?, ?> b = null;

    // Arm moves fast while the body stays put: still an animation
    for(int i = 0; i < 2; i++) {
      this.beginTick();
      a = this.queue(this.obj, this.owner, InterpolationMode.RIGID, 0.0f);
      b = this.queue(arm, this.owner, InterpolationMode.RIGID, i * 600.0f);
      this.endTick();
    }

    float[][] frames = this.renderTick(a, b);
    assertFrames(frames[0], 0.0f, 0.0f, 0.0f);
    assertFrames(frames[1], 200.0f, 400.0f, 600.0f);

    // Everything moves: teleport
    this.beginTick();
    a = this.queue(this.obj, this.owner, InterpolationMode.RIGID, 1000.0f);
    b = this.queue(arm, this.owner, InterpolationMode.RIGID, 1600.0f);
    this.endTick();
    frames = this.renderTick(a, b);
    assertFrames(frames[0], 1000.0f, 1000.0f, 1000.0f);
    assertFrames(frames[1], 1600.0f, 1600.0f, 1600.0f);
  }

  @Test
  void modeNoneIsNeverBlended() {
    this.tick(InterpolationMode.NONE, 0.0f);
    assertFrames(this.tick(InterpolationMode.NONE, 30.0f), 30.0f, 30.0f, 30.0f);
  }

  @Test
  void onlyOwned2dModelsAreBlended() {
    QueuedModel<?, ?> ui = null;
    QueuedModel<?, ?> effect = null;
    for(int i = 0; i < 2; i++) {
      this.beginTick();
      ui = this.queueOrtho(null, i * 9.0f);
      effect = this.queueOrtho(this.owner, i * 9.0f);
      this.endTick();
    }

    final float uiX = ui.transforms.m30();
    final float effectX = effect.transforms.m30();
    final float[][] frames = this.renderTick(ui, effect);
    assertFrames(frames[0], uiX, uiX, uiX);
    assertFrames(frames[1], effectX - 6.0f, effectX - 3.0f, effectX);
  }

  @Test
  void identicalModelsAreMatchedByKey() {
    final Object key1 = new Object();
    final Object key2 = new Object();

    this.beginTick();
    this.queue(this.obj, this.owner, InterpolationMode.INDIVIDUAL, 0.0f).interpolationKey(key1);
    this.queue(this.obj, this.owner, InterpolationMode.INDIVIDUAL, 100.0f).interpolationKey(key2);
    this.endTick();

    // First one is gone
    this.beginTick();
    final QueuedModel<?, ?> model = this.queue(this.obj, this.owner, InterpolationMode.INDIVIDUAL, 130.0f);
    model.interpolationKey(key2);
    this.endTick();
    assertFrames(this.renderTick(model)[0], 110.0f, 120.0f, 130.0f);
  }

  @Test
  void ambiguousModelsSnap() {
    this.beginTick();
    this.queue(this.obj, this.owner, InterpolationMode.INDIVIDUAL, 0.0f);
    this.queue(this.obj, this.owner, InterpolationMode.INDIVIDUAL, 100.0f);
    this.endTick();

    assertFrames(this.tick(InterpolationMode.INDIVIDUAL, 130.0f), 130.0f, 130.0f, 130.0f);
  }

  @Test
  void cameraBlendsAndIsRestored() {
    this.camera.getView().identity();
    this.beginTick();
    this.endTick();

    final Matrix4f view = this.camera.getView().translation(-30.0f, 0.0f, 0.0f);
    final Matrix4f expected = new Matrix4f(view);
    this.beginTick();
    this.endTick();

    this.interpolator.apply(this.batch, this.camera);
    assertEquals(-10.0f, this.camera.getView().m30(), EPSILON);
    this.interpolator.restoreCamera(this.batch, this.camera);
    assertEquals(expected, this.camera.getView());
  }

  @Test
  void cameraCutsSnap() {
    this.camera.getView().identity();
    this.beginTick();
    this.endTick();

    final Matrix4f expected = new Matrix4f(this.camera.getView().rotationY(1.5f));
    this.beginTick();
    this.endTick();

    this.interpolator.apply(this.batch, this.camera);
    assertEquals(expected, this.camera.getView());
  }

  @Test
  void changedFrameRateDisablesInterpolation() {
    this.beginTick();
    this.interpolator.capture(this.batch, List.of(), this.camera, 15);
    assertFalse(this.interpolator.hasPendingFrame());
  }

  @Test
  void hasToBeRequestedEachTick() {
    this.tick(InterpolationMode.INDIVIDUAL, 0.0f);
    this.batch.reset();
    this.endTick();
    assertFalse(this.interpolator.hasPendingFrame());

    // Nothing to blend from anymore
    assertFrames(this.tick(InterpolationMode.INDIVIDUAL, 30.0f), 30.0f, 30.0f, 30.0f);
  }

  /** Queues geometry that's rebuilt each tick, made up of the X coordinate of each quad's corners */
  private float[] tickGeometry(final boolean growing, final float... quads) {
    final float[] vertices = new float[quads.length * 6 * 16];
    for(int i = 0; i < quads.length * 6; i++) {
      vertices[i * 16] = quads[i / 6] + i % 6;
      vertices[i * 16 + 9] = 5.0f;
      vertices[i * 16 + 11] = quads[i / 6] / 100.0f;
    }

    final TestMesh mesh = new TestMesh(vertices);
    final MeshObj obj = new MeshObj("geometry", new Mesh[] {mesh});
    obj.growing = growing;
    obj.delete();

    this.beginTick();
    own(this.batch.queueOrthoModel(obj, new MV(), QueuedModelStandard.class), this.owner, InterpolationMode.INDIVIDUAL);
    this.endTick();

    final float[] expected = vertices.clone();
    this.interpolator.apply(this.batch, this.camera);
    final float[] first = vertices.clone();
    this.interpolator.nextFrame();
    this.interpolator.nextFrame();
    this.interpolator.apply(this.batch, this.camera);
    assertArrayEquals(expected, vertices);
    return first;
  }

  @Test
  void geometryThatIsRebuiltEachTickBlends() {
    this.tickGeometry(false, 10.0f);
    final float[] vertices = this.tickGeometry(false, 40.0f);
    assertEquals(20.0f, vertices[0], EPSILON);
    assertEquals(0.2f, vertices[11], EPSILON);
    assertEquals(5.0f, vertices[9]);
  }

  @Test
  void primitivesThatJumpSnapOnTheirOwn() {
    this.tickGeometry(false, 10.0f, 0.0f);
    final float[] vertices = this.tickGeometry(false, 40.0f, 300.0f);
    assertEquals(20.0f, vertices[0], EPSILON);
    assertEquals(300.0f, vertices[6 * 16]);
  }

  @Test
  void geometryWithADifferentShapeSnaps() {
    this.tickGeometry(false, 10.0f);
    assertEquals(40.0f, this.tickGeometry(false, 40.0f, 50.0f)[0]);
  }

  @Test
  void growingGeometryUnfoldsFromItsEnd() {
    this.tickGeometry(true, 10.0f);
    final float[] vertices = this.tickGeometry(true, 40.0f, 41.0f);
    assertEquals(20.0f, vertices[0], EPSILON);
    // Old edge is at 11 and 15
    assertEquals(11.0f + (41.0f - 11.0f) / 3.0f, vertices[6 * 16], EPSILON);
    assertEquals(15.0f + (46.0f - 15.0f) / 3.0f, vertices[11 * 16], EPSILON);
  }

  @Test
  void coloursFade() {
    QueuedModelStandard model = null;
    for(int i = 0; i < 2; i++) {
      this.beginTick();
      model = (QueuedModelStandard)this.queue(this.obj, this.owner, InterpolationMode.INDIVIDUAL, 0.0f);
      model.monochrome(i * 0.9f);
      if(i == 1) {
        model.alpha(0.5f);
      }
      this.endTick();
    }

    this.interpolator.apply(this.batch, this.camera);
    assertEquals(0.3f, model.colour.x, EPSILON);
    final float[] values = new float[model.getValueCount()];
    model.getValues(values);
    assertEquals(0.5f, values[15]); // wasn't set before, nothing to fade from
  }

  private float[] tickTextureScroll(final int rows, final int ticks) {
    this.beginTick();
    if(rows != 0) {
      this.interpolator.scrollTexture(448, 128, 16, 64, rows, ticks);
    }
    this.endTick();

    final float[] out = new float[3];
    final FloatBuffer buffer = BufferUtils.createFloatBuffer(44);
    for(int frame = 0; frame < 3; frame++) {
      if(frame != 0) {
        this.interpolator.nextFrame();
      }

      this.interpolator.storeTextureScrolls(buffer, 0);
      if(buffer.get(0) != 0.0f) {
        assertEquals(16 * 1024 + 64, buffer.get(6));
        out[frame] = buffer.get(7);
      }
    }
    return out;
  }

  @Test
  void texturesScrollDuringTheTicksAfterTheyMoved() {
    assertFrames(this.tickTextureScroll(3, 1), 0.0f, 0.0f, 0.0f);
    assertFrames(this.tickTextureScroll(-3, 1), 2.0f, 1.0f, 0.0f);
    assertFrames(this.tickTextureScroll(0, 0), -2.0f, -1.0f, 0.0f);
    assertFrames(this.tickTextureScroll(0, 0), 0.0f, 0.0f, 0.0f);
  }

  @Test
  void slowTextureScrollingIsSpreadOverSeveralTicks() {
    this.tickTextureScroll(1, 2);
    assertFrames(this.tickTextureScroll(0, 0), 5.0f / 6.0f, 4.0f / 6.0f, 3.0f / 6.0f);
    assertFrames(this.tickTextureScroll(1, 2), 2.0f / 6.0f, 1.0f / 6.0f, 0.0f);
    assertFrames(this.tickTextureScroll(0, 0), 5.0f / 6.0f, 4.0f / 6.0f, 3.0f / 6.0f);
  }

  private record TestMesh(float[] vertices) implements Mesh {
    @Override
    public int stride() {
      return 16;
    }

    @Override
    public void update() { }

    @Override
    public void delete() { }

    @Override
    public void attribute(final int index, final long offset, final int size, final int stride) { }

    @Override
    public void draw() { }

    @Override
    public void draw(final int start, final int count) { }

    @Override
    public boolean textured() {
      return false;
    }

    @Override
    public boolean translucent() {
      return false;
    }

    @Override
    public Translucency translucencyMode() {
      return null;
    }
  }

  static class TestObj extends Obj {
    TestObj(final String name) {
      super(name);
    }

    @Override
    protected void performDelete() { }

    @Override
    public boolean hasTexture() {
      return false;
    }

    @Override
    public boolean hasTexture(final int index) {
      return false;
    }

    @Override
    public boolean hasTranslucency() {
      return false;
    }

    @Override
    public boolean hasTranslucency(final int index) {
      return false;
    }

    @Override
    public boolean shouldRender(final Translucency translucency) {
      return true;
    }

    @Override
    public boolean shouldRender(final Translucency translucency, final int layer) {
      return true;
    }

    @Override
    public int getLayers() {
      return 1;
    }

    @Override
    public void render(final int layer, final int startVertex, final int vertexCount) { }

    @Override
    public void render(final Translucency translucency, final int layer, final int startVertex, final int vertexCount) { }
  }
}
