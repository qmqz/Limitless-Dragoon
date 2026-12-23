package legend.game.scripting;

import legend.core.platform.SdlPlatformManager;
import legend.core.platform.TransitionDebug;
import legend.game.Scus94491BpeSegment;
import legend.game.types.Flags;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Wave5ScriptAndInputTest {
  private static final class TestParam extends Param {
    private int intValue;
    private float floatValue;
    private boolean floatMode;

    static TestParam ofInt(final int value) {
      final TestParam param = new TestParam();
      param.set(value);
      return param;
    }

    static TestParam ofFloat(final float value) {
      final TestParam param = new TestParam();
      param.set(value);
      return param;
    }

    @Override
    public int get() {
      return this.intValue;
    }

    @Override
    public Param set(final int val) {
      this.intValue = val;
      this.floatValue = val;
      this.floatMode = false;
      return this;
    }

    @Override
    public float getFloat() {
      return this.floatValue;
    }

    @Override
    public Param set(final float val) {
      this.intValue = Math.round(val);
      this.floatValue = val;
      this.floatMode = true;
      return this;
    }

    @Override
    public boolean isFloat() {
      return this.floatMode;
    }

    @Override
    public Param array(final int index) {
      throw new UnsupportedOperationException();
    }
  }

  @Test
  void opTypeLookupTableMatchesEveryEnumOpcodeAndRejectsInvalidSafely() {
    for(final OpType op : OpType.values()) {
      assertSame(op, OpType.byOpcode(op.opcode));
    }

    final int[] invalidOpcodes = {-1, Integer.MIN_VALUE, 23, 31, 37, 100, 104, 255, Integer.MAX_VALUE};
    for(final int opcode : invalidOpcodes) {
      assertThrows(IllegalArgumentException.class, () -> OpType.byOpcode(opcode), "Expected IllegalArgumentException for opcode " + opcode);
    }
  }

  @Test
  void paramModGuardsZeroDivisorForIntFloatAndParam() {
    final TestParam intVal = TestParam.ofInt(10);
    intVal.mod(0);
    assertEquals(0, intVal.get());
    assertFalse(intVal.isFloat());

    intVal.set(10).mod(3);
    assertEquals(1, intVal.get());

    final TestParam floatVal = TestParam.ofFloat(10.5f);
    floatVal.mod(0);
    assertEquals(0.0f, floatVal.getFloat());
    assertTrue(floatVal.isFloat());

    floatVal.set(10.5f).mod(0.0f);
    assertEquals(0.0f, floatVal.getFloat());
    assertFalse(Float.isNaN(floatVal.getFloat()));

    floatVal.set(10.5f).mod(-0.0f);
    assertEquals(0.0f, floatVal.getFloat());
    assertFalse(Float.isNaN(floatVal.getFloat()));

    floatVal.set(5.5f).mod(2.0f);
    assertEquals(1.5f, floatVal.getFloat());

    // Param overloads
    final TestParam targetInt = TestParam.ofInt(17);
    targetInt.mod(TestParam.ofInt(0));
    assertEquals(0, targetInt.get());

    targetInt.set(17).mod(TestParam.ofInt(5));
    assertEquals(2, targetInt.get());

    final TestParam targetFloat = TestParam.ofFloat(7.5f);
    targetFloat.mod(TestParam.ofFloat(0.0f));
    assertEquals(0.0f, targetFloat.getFloat());
    assertFalse(Float.isNaN(targetFloat.getFloat()));

    final TestParam intModFloatZero = TestParam.ofInt(9);
    intModFloatZero.mod(TestParam.ofFloat(0.0f));
    assertEquals(0, intModFloatZero.get());
  }

  @Test
  void shouldIgnoreSteamInputDeviceFiltersVirtualKeyboardsAndKeepsControllers() {
    // Virtual/synthetic keyboards should be ignored in VIRTUAL_KEYBOARD_ID mode
    assertTrue(SdlPlatformManager.shouldIgnoreSteamInputDevice(0, 0, 0, null, true));
    assertTrue(SdlPlatformManager.shouldIgnoreSteamInputDevice(3, 0x28DE, 0x1142, "Valve Device", true));
    assertTrue(SdlPlatformManager.shouldIgnoreSteamInputDevice(4, 0, 0, "Steam Virtual Keyboard", true));
    assertTrue(SdlPlatformManager.shouldIgnoreSteamInputDevice(5, 0, 0, "Steam Input Virtual Keyboard", true));
    assertTrue(SdlPlatformManager.shouldIgnoreSteamInputDevice(6, 0, 0, "XTEST keyboard", true));
    assertTrue(SdlPlatformManager.shouldIgnoreSteamInputDevice(7, 0, 0, "Valve Software Steam Deck Controller", true));

    // Real physical keyboards must remain enabled
    assertFalse(SdlPlatformManager.shouldIgnoreSteamInputDevice(1, 0x046D, 0xC31C, "Logitech USB Keyboard", true));
    assertFalse(SdlPlatformManager.shouldIgnoreSteamInputDevice(2, 0x0001, 0x0001, "AT Translated Set 2 keyboard", true));

    // Real controllers (including Steam Deck and Valve Steam Virtual Gamepad) must remain enabled
    assertFalse(SdlPlatformManager.shouldIgnoreSteamInputDevice(10, 0x045E, 0x0B13, "Xbox Wireless Controller", false));
    assertFalse(SdlPlatformManager.shouldIgnoreSteamInputDevice(11, 0x054C, 0x0CE6, "DualSense Wireless Controller", false));
    assertFalse(SdlPlatformManager.shouldIgnoreSteamInputDevice(12, 0x057E, 0x2009, "Nintendo Switch Pro Controller", false));
    assertFalse(SdlPlatformManager.shouldIgnoreSteamInputDevice(13, 0x28DE, 0x1205, "Steam Deck", false));
    assertFalse(SdlPlatformManager.shouldIgnoreSteamInputDevice(14, 0x28DE, 0x11FF, "Steam Virtual Gamepad", false));
  }

  @Test
  void readGlobalFlag1ValueRoutesScriptWmapAndOutOfBounds() {
    final Flags scriptFlags1 = new Flags(8);
    final Flags wmapFlags = new Flags(8);

    scriptFlags1.set(0, 0, true);
    scriptFlags1.set(7, 31, true);
    wmapFlags.set(0, 0, true);
    wmapFlags.set(7, 31, true);
    wmapFlags.set(2, 5, true);

    assertTrue(Scus94491BpeSegment.readGlobalFlag1Value(scriptFlags1, wmapFlags, 0));
    assertFalse(Scus94491BpeSegment.readGlobalFlag1Value(scriptFlags1, wmapFlags, 1));
    assertTrue(Scus94491BpeSegment.readGlobalFlag1Value(scriptFlags1, wmapFlags, 255));

    // Indices 8..15 route to wmapFlags (word index - 8)
    assertTrue(Scus94491BpeSegment.readGlobalFlag1Value(scriptFlags1, wmapFlags, 256));
    assertFalse(Scus94491BpeSegment.readGlobalFlag1Value(scriptFlags1, wmapFlags, 257));
    assertTrue(Scus94491BpeSegment.readGlobalFlag1Value(scriptFlags1, wmapFlags, (10 << 5) | 5));
    assertFalse(Scus94491BpeSegment.readGlobalFlag1Value(scriptFlags1, wmapFlags, (2 << 5) | 5));
    assertTrue(Scus94491BpeSegment.readGlobalFlag1Value(scriptFlags1, wmapFlags, 511));

    // Sentinel and out-of-bounds values return false safely
    assertFalse(Scus94491BpeSegment.readGlobalFlag1Value(scriptFlags1, wmapFlags, -1));
    assertFalse(Scus94491BpeSegment.readGlobalFlag1Value(scriptFlags1, wmapFlags, -2));
    assertFalse(Scus94491BpeSegment.readGlobalFlag1Value(scriptFlags1, wmapFlags, 512));
    assertFalse(Scus94491BpeSegment.readGlobalFlag1Value(scriptFlags1, wmapFlags, Integer.MAX_VALUE));

    // Smaller backing arrays are bounds-checked
    final Flags tiny = new Flags(1);
    assertFalse(Scus94491BpeSegment.readGlobalFlag1Value(tiny, tiny, 32));
    assertFalse(Scus94491BpeSegment.readGlobalFlag1Value(tiny, tiny, 288));
  }

  @Test
  void scriptManagerDefaultsFramesPerTickAndBoundsChecksAccessors() {
    final ScriptManager manager = new ScriptManager(List.of(), Path.of("."));

    // Must not divide by zero before setFramesPerTick is called
    assertTrue(manager.tick());
    assertTrue(manager.tick());

    manager.setFramesPerTick(0);
    assertTrue(manager.tick());

    manager.setFramesPerTick(-5);
    assertTrue(manager.tick());

    manager.setFramesPerTick(2);
    assertTrue(manager.tick());
    assertFalse(manager.tick());
    assertTrue(manager.tick());

    assertNull(manager.getState(-1));
    assertNull(manager.getState(-42));
    assertNull(manager.getState(manager.count()));
    assertNull(manager.getState(999));

    assertNull(manager.getState(-1, ScriptedObject.class));
    assertNull(manager.getState(manager.count(), ScriptedObject.class));

    assertNull(manager.getObject(-1, Object.class));
    assertNull(manager.getObject(manager.count(), Object.class));
  }

  /** Records which parts are deallocated. Creating or deallocating a real state needs the whole engine for its events. */
  private static final class RecordingState extends ScriptState<ScriptedObject> {
    private List<String> deallocated;

    private RecordingState() {
      super(null, null, 0, "", null);
    }

    static RecordingState create() throws ReflectiveOperationException {
      // Skips the constructor, which would start the engine
      final RecordingState state = (RecordingState)sun.reflect.ReflectionFactory.getReflectionFactory()
        .newConstructorForSerialization(RecordingState.class, Object.class.getDeclaredConstructor())
        .newInstance();
      state.deallocated = new ArrayList<>();

      final Field context = ScriptState.class.getDeclaredField("context");
      context.setAccessible(true);
      context.set(state, new RunningScript<>(state));
      return state;
    }

    @Override
    public void deallocateChildren() {
      this.deallocated.add("children");
    }

    @Override
    public void deallocate() {
      this.deallocated.add("self");
    }
  }

  @Test
  void bothDeallocateOpsEndTheScriptAndItsChildren() throws ReflectiveOperationException {
    final Method runOp = ScriptState.class.getDeclaredMethod("runOp", OpType.class, RunningScript.class);
    runOp.setAccessible(true);

    for(final OpType op : List.of(OpType.DEALLOCATE, OpType.DEALLOCATE82)) {
      final RecordingState state = RecordingState.create();
      assertSame(FlowControl.PAUSE_AND_REWIND, runOp.invoke(state, op, new RunningScript<>(state)));
      assertEquals(List.of("children", "self"), state.deallocated, op.name());
    }
  }

  @Test
  void transitionDebugRespectsOptInProperty() {
    final String key = "limitlessdragoon.transitionDebug";
    final String previous = System.getProperty(key);
    try {
      System.clearProperty(key);
      if(!"true".equalsIgnoreCase(System.getenv("transition_debug"))) {
        assertFalse(TransitionDebug.isEnabled());
      }

      System.setProperty(key, "true");
      assertTrue(TransitionDebug.isEnabled());
    } finally {
      if(previous == null) {
        System.clearProperty(key);
      } else {
        System.setProperty(key, previous);
      }
    }
  }
}
