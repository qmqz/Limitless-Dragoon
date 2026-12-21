package legend.game.submap;

import legend.core.gte.GsCOORDINATE2;
import legend.game.Graphics;
import legend.game.tmd.TmdObjTable1c;
import legend.game.unpacker.FileData;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CollisionGeometryTest {
  private static SMap allocateSmapStub() throws Exception {
    final Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
    unsafeField.setAccessible(true);
    final Unsafe unsafe = (Unsafe)unsafeField.get(null);
    final SMap smap = (SMap)unsafe.allocateInstance(SMap.class);
    smap.smapLoadingStage_800cb430 = SubmapState.RENDER_SUBMAP_12;
    return smap;
  }

  private static CollisionPrimitiveInfo0c makePrimitiveInfo(
    final int vertexCount,
    final boolean flatEnoughToWalkOn,
    final int vertexInfoOffset,
    final int primitiveOffset,
    final int planeD
  ) {
    final ByteBuffer buf = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN);
    buf.put(0, (byte)vertexCount);
    buf.put(1, (byte)(flatEnoughToWalkOn ? 1 : 0));
    buf.putShort(2, (short)vertexInfoOffset);
    buf.putInt(4, primitiveOffset);
    buf.putInt(8, planeD);
    return new CollisionPrimitiveInfo0c(new FileData(buf.array()));
  }

  private static CollisionVertexInfo0c makeVertexInfo(final short x, final short z, final int d, final boolean boundary) {
    final ByteBuffer buf = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN);
    buf.putShort(0, x);
    buf.putShort(2, z);
    buf.putInt(4, d);
    buf.putInt(8, boundary ? 1 : 0);
    return new CollisionVertexInfo0c(new FileData(buf.array()));
  }

  private static void markLoaded(final CollisionGeometry geometry) throws Exception {
    final Field loadedField = CollisionGeometry.class.getDeclaredField("collisionLoaded_800f7f14");
    loadedField.setAccessible(true);
    loadedField.setBoolean(geometry, true);
  }

  private static TmdObjTable1c.Primitive makeTriPrimitive(final int v0, final int v1, final int v2) {
    final ByteBuffer packet = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
    packet.putShort(0, (short)0);
    packet.putShort(2, (short)v0);
    packet.putShort(4, (short)v1);
    packet.putShort(6, (short)v2);
    return new TmdObjTable1c.Primitive(0, 4, 0, new byte[][] { packet.array() });
  }

  @Test
  void verticalNormalProducesNoNaNOrInfinity() throws Exception {
    final CollisionGeometry geometry = new CollisionGeometry(allocateSmapStub());
    geometry.verts_04 = new Vector3f[] {
      new Vector3f(0.0f, 10.0f, 0.0f),
      new Vector3f(10.0f, 20.0f, 0.0f),
      new Vector3f(0.0f, 30.0f, 10.0f)
    };
    geometry.normals_08 = new Vector3f[] { new Vector3f(4096.0f, 0.0f, 0.0f) };
    geometry.primitiveCount_0c = 1;
    geometry.primitives_10 = new TmdObjTable1c.Primitive[] { makeTriPrimitive(0, 1, 2) };
    geometry.primitiveInfo_14 = new CollisionPrimitiveInfo0c[] { makePrimitiveInfo(3, true, 0, 0, 0) };
    geometry.vertexInfo_18 = new CollisionVertexInfo0c[] {
      makeVertexInfo((short)0, (short)0, 100_000, false),
      makeVertexInfo((short)0, (short)0, 100_000, false),
      makeVertexInfo((short)0, (short)0, 100_000, false)
    };
    markLoaded(geometry);

    assertEquals(0, geometry.getCollisionPrimitiveAtPoint(5.0f, 20.0f, 5.0f, true, true));

    // Inside vertical primitive -> destinationPrimitiveIndex branch with nearBoundary == -1
    final GsCOORDINATE2 coords = new GsCOORDINATE2();
    coords.coord.transfer.set(5.0f, 20.0f, 5.0f);
    final Vector3f movement = new Vector3f(2.0f, 0.0f, 0.0f);
    final int hitInside = geometry.checkCollision(true, coords, movement, false);
    assertEquals(0, hitInside);
    assertTrue(Float.isFinite(movement.x) && Float.isFinite(movement.y) && Float.isFinite(movement.z));
    assertEquals(20.0f, movement.y);

    // Inside vertical primitive with boundary edge very close -> final destination fallback (nearBoundary != -1, onBoundary == -1)
    geometry.vertexInfo_18[0] = makeVertexInfo((short)0, (short)0, 2048, true);
    movement.set(2.0f, 0.0f, 0.0f);
    final int hitNearBoundary = geometry.checkCollision(true, coords, movement, false);
    assertEquals(0, hitNearBoundary);
    assertTrue(Float.isFinite(movement.x) && Float.isFinite(movement.y) && Float.isFinite(movement.z));
    assertEquals(20.0f, movement.y);

    // Boundary sliding onto a second vertical primitive -> slidingPrimitiveIndex branch with normal.y == 0.0f
    geometry.normals_08 = new Vector3f[] {
      new Vector3f(4096.0f, 0.0f, 0.0f),
      new Vector3f(4096.0f, 0.0f, 0.0f)
    };
    geometry.primitiveCount_0c = 2;
    geometry.primitives_10 = new TmdObjTable1c.Primitive[] { makeTriPrimitive(0, 1, 2), makeTriPrimitive(0, 1, 2) };
    geometry.primitiveInfo_14 = new CollisionPrimitiveInfo0c[] {
      makePrimitiveInfo(2, true, 0, 0, 0),
      makePrimitiveInfo(1, true, 2, 0, 0)
    };
    geometry.vertexInfo_18 = new CollisionVertexInfo0c[] {
      makeVertexInfo((short)-1000, (short)0, 6500, true),
      makeVertexInfo((short)0, (short)-1000, 8000, false),
      makeVertexInfo((short)0, (short)1000, -8500, false)
    };
    movement.set(2.0f, 0.0f, 1.0f);
    final int hitSliding = geometry.checkCollision(true, coords, movement, false);
    assertEquals(1, hitSliding);
    assertTrue(Float.isFinite(movement.x) && Float.isFinite(movement.y) && Float.isFinite(movement.z));
    assertEquals(20.0f, movement.y);

    // Outside all primitives -> closestPrimitiveIndex fallback with normal.y == 0.0f
    geometry.vertexInfo_18[0] = makeVertexInfo((short)0, (short)0, -1, false);
    geometry.vertexInfo_18[2] = makeVertexInfo((short)0, (short)0, -1, false);
    movement.set(2.0f, 0.0f, 0.0f);
    final int hitClosest = geometry.checkCollision(true, coords, movement, false);
    assertEquals(0, hitClosest);
    assertTrue(Float.isFinite(movement.x) && Float.isFinite(movement.y) && Float.isFinite(movement.z));
    assertEquals(15.0f, movement.y);
  }

  @Test
  void moreThanEightCollisionCandidatesDoNotOverflow() {
    final CollisionGeometry geometry = new CollisionGeometry(null);
    final int count = 12;
    geometry.normals_08 = new Vector3f[count];
    geometry.primitiveCount_0c = count;
    geometry.primitiveInfo_14 = new CollisionPrimitiveInfo0c[count];
    geometry.vertexInfo_18 = new CollisionVertexInfo0c[count];

    for(int i = 0; i < count; i++) {
      // Horizontal plane: -(0*x + 0*z + planeD) / 1 = y_plane
      // Place candidate planes from y = 100 down to y = 89; primitive 10 sits closest above (y - 20) = 80
      // Use y = 100..111 for candidates within |primitiveY - 100| < 50
      final int planeY = 100 + (i == 10 ? 1 : 10 + i);
      geometry.normals_08[i] = new Vector3f(0.0f, 1.0f, 0.0f);
      geometry.primitiveInfo_14[i] = makePrimitiveInfo(1, true, i, 0, -planeY);
      geometry.vertexInfo_18[i] = makeVertexInfo((short)0, (short)0, 100, false);
    }

    final int selected = geometry.getCollisionPrimitiveAtPoint(0.0f, 100.0f, 0.0f, true, true);
    assertEquals(10, selected);
  }

  @Test
  void vsyncScalingHelpersClampSafely() {
    final int previous = Graphics.vsyncMode_8007a3b8;
    try {
      for(final int mode : new int[] { 0, 1, 2, 3, 4, -1 }) {
        Graphics.vsyncMode_8007a3b8 = mode;
        assertTrue(Graphics.vsyncFrameScale() >= 1);
        assertTrue(Graphics.vsyncTickScale() >= 1);
        assertTrue(Graphics.vsyncAnimScale() >= 1);
        assertTrue(Graphics.vsyncStepScale() > 0.0f && Float.isFinite(Graphics.vsyncStepScale()));
      }

      Graphics.vsyncMode_8007a3b8 = 1;
      assertEquals(2, Graphics.vsyncFrameScale());
      assertEquals(2, Graphics.vsyncTickScale());
      assertEquals(4, Graphics.vsyncAnimScale());
      assertEquals(2.0f, Graphics.vsyncStepScale());

      Graphics.vsyncMode_8007a3b8 = 2;
      assertEquals(1, Graphics.vsyncFrameScale());
      assertEquals(1, Graphics.vsyncTickScale());
      assertEquals(2, Graphics.vsyncAnimScale());
      assertEquals(1.0f, Graphics.vsyncStepScale());
    } finally {
      Graphics.vsyncMode_8007a3b8 = previous;
    }
  }
}
