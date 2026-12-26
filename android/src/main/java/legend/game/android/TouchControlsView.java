package legend.game.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Bundle;
import android.util.SparseArray;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;
import legend.core.platform.AndroidInput;
import legend.core.platform.input.InputAxis;
import legend.core.platform.input.InputButton;
import legend.core.platform.input.TouchFaceButtonStyle;
import legend.core.platform.input.TouchMoveControl;
import legend.core.platform.input.TouchShoulderLayout;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * On-screen gamepad overlay. Draws a d-pad and/or a floating analog stick (left,
 * per the Touch Movement Control config), the face-button diamond (right) and the
 * shoulder and select/start buttons. The d-pad supports sliding and diagonals,
 * emitting DPAD_* buttons; the stick anchors under the thumb anywhere in its zone
 * and drags emit LEFT_X/LEFT_Y axis values.
 * Every group of controls can be moved and resized in the layout editor that the
 * Controls options open ({@link #startEditing}). The result is persisted via
 * AndroidInput.reportTouchLayout. Positions apply in landscape only, portrait has
 * a fixed layout.
 * Emits gamepad button/axis events (deviceId -1) into the AndroidInput queue;
 * touches that hit nothing are left for the touch-to-mouse path. Hides itself when
 * a physical gamepad reports input, reappears on the next touch.
 */
public class TouchControlsView extends View {
  /** Fraction of stick radius below which a deflection reads as centred. */
  private static final float STICK_DEADZONE = 0.06f;
  /** D-pad disc offsets/radius; diagonal fires when an axis component exceeds this fraction. */
  private static final float DPAD_OFF_DP = 46f;
  private static final float DPAD_R_DP = 24f;
  private static final float DPAD_DIAG_MIN = 0.5f;
  /** Face-button disc offsets/radius. */
  private static final float FACE_OFF_DP = 48f;
  private static final float FACE_R_DP = 26f;
  private static final float STICK_R_DP = 60f;
  private static final float SHOULDER_W_DP = 72f;
  private static final float SHOULDER_H_DP = 34f;
  private static final float MENU_W_DP = 58f;
  private static final float MENU_H_DP = 26f;

  private static final float MIN_SCALE = 0.5f;
  private static final float MAX_SCALE = 2.0f;

  /** Movable groups. The order is the order of the values in the persisted layout: x, y, scale for each group. */
  private static final int FACE = 0;
  private static final int DPAD = 1;
  private static final int STICK = 2;
  private static final int LEFT_SHOULDER = 3;
  private static final int RIGHT_SHOULDER = 4;
  private static final int MENU = 5;
  public static final int GROUP_COUNT = 6;

  private static final int GOLD = Color.rgb(212, 175, 55);
  private static final int CREAM = Color.rgb(235, 225, 200);
  private static final int DARK = Color.rgb(20, 20, 28);
  private static final int SYMBOL_TRIANGLE = Color.rgb(140, 230, 210);
  private static final int SYMBOL_CROSS = Color.rgb(150, 180, 255);
  private static final int SYMBOL_SQUARE = Color.rgb(255, 160, 200);
  private static final int SYMBOL_CIRCLE = Color.rgb(255, 140, 140);
  private static final int LETTER_RED = Color.rgb(255, 90, 80);
  private static final int LETTER_YELLOW = Color.rgb(255, 210, 60);
  private static final int LETTER_GREEN = Color.rgb(120, 220, 120);
  private static final int LETTER_BLUE = Color.rgb(110, 170, 255);

  /** A set of controls that moves and scales as one. */
  private static final class Group {
    /** Position as a fraction of the view, from config. Above 1 means the default place. */
    float xN = 2.0f;
    float yN = 2.0f;
    float scaleN = 1.0f;

    /** Current centre, scale and half size in view pixels. */
    float cx;
    float cy;
    float scale = 1.0f;
    float hw;
    float hh;

    final List<Ctrl> ctrls = new ArrayList<>();

    boolean custom() {
      return this.xN <= 1.0f && this.yN <= 1.0f;
    }
  }

  /** A round button, pill button, or trigger axis. */
  private static final class Ctrl {
    final String label;
    float x;
    float y;
    float r;
    /** Pill dimensions; when pw > 0 the control is a rounded rect, not a circle. */
    float pw;
    float ph;
    float scale = 1.0f;
    InputButton button;
    InputAxis axis;
    /** Offset from the group centre, radius and pill size, in dp before scaling. */
    float ox;
    float oy;
    float r0;
    float pw0;
    float ph0;

    Ctrl(final String label) {
      this.label = label;
    }

    static Ctrl disc(final String label, final InputButton button, final float ox, final float oy, final float r) {
      final Ctrl c = new Ctrl(label);
      c.button = button;
      c.ox = ox;
      c.oy = oy;
      c.r0 = r;
      return c;
    }

    static Ctrl pill(final String label, final InputButton button, final InputAxis axis, final float ox, final float oy, final float w, final float h) {
      final Ctrl c = new Ctrl(label);
      c.button = button;
      c.axis = axis;
      c.ox = ox;
      c.oy = oy;
      c.pw0 = w;
      c.ph0 = h;
      return c;
    }
  }

  private final Group[] groups = new Group[GROUP_COUNT];
  /** Pressable controls other than the d-pad, whose discs work as one pad. */
  private final List<Ctrl> controls = new ArrayList<>();
  private final Paint discPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint symbolPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint letterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path triPath = new Path();
  private final RectF tmpRect = new RectF();
  private final Matrix haloMatrix = new Matrix();
  private RadialGradient haloShader;
  private int haloColor;

  /** Face-button glyph style pushed from the Controls config (game thread -> UI). */
  private volatile TouchFaceButtonStyle faceButtonStyle = TouchFaceButtonStyle.PLAYSTATION;
  /** Opacity multiplier for the face buttons and d-pad, from Controls config. */
  private volatile float opacity = 1.0f;
  /** pointerId -> x,y for fingers that landed on a control or the d-pad */
  private final SparseArray<float[]> active = new SparseArray<>();
  /** Accessibility taps must never share an Android finger ID (0 and above). */
  private int nextTapId = -2;
  /** Tokens (InputButton / InputAxis) currently held by active pointers */
  private final Set<Object> heldTokens = new HashSet<>();
  private final Set<Object> tmpTokens = new HashSet<>();
  private final Set<Object> tmpReleased = new HashSet<>();
  private boolean gestureConsumed;

  private float dpadBoundR;
  /** Centre dead zone: a touch inside this radius presses no direction. */
  private float dpadDeadR;
  /** pointerIds owned by the d-pad (each contributes its own direction). */
  private final Set<Integer> dpadPointers = new HashSet<>();

  /** Floating stick: -1 when no finger owns it. */
  private int stickPointerId = -1;
  private float stickAnchorX;
  private float stickAnchorY;
  /** Knob deflection in -1..1 */
  private float stickDeflX;
  private float stickDeflY;
  private float lastStickAxisX;
  private float lastStickAxisY;

  /** Travel radius of the stick base; its rest position is the group centre. */
  private float stickR;
  /** Region in which a touchdown claims the stick. */
  private final RectF stickZone = new RectF();

  /** Which movement controls are shown, from the Controls config. */
  private TouchMoveControl moveControl = TouchMoveControl.DPAD;
  /** The config is on automatic, so {@link #moveControl} follows what the game is doing. */
  private boolean autoMoveControl;
  private TouchShoulderLayout shoulderLayout = TouchShoulderLayout.STACKED;

  private boolean editing;
  /** The current gesture started in the editor, so none of it belongs to the game. */
  private boolean editGesture;
  /** Automatic mode: the editor shows the controls for fights rather than for walking. */
  private boolean editFight;
  private int selected = FACE;
  private int dragPointerId = -1;
  private int pinchPointerId = -1;
  private float dragDX;
  private float dragDY;
  private float pinchStartDist;
  private float pinchStartScale;
  private EditorText editorText;
  private final List<Ctrl> editButtons = new ArrayList<>();
  private Ctrl editSmaller;
  private Ctrl editLarger;
  private Ctrl editSwitch;
  private Ctrl editReset;
  private Ctrl editDone;

  /** Translated text for the layout editor. */
  public record EditorText(String hint, String upright, String walking, String fight, String reset, String done) { }

  private float dp;

  public TouchControlsView(final Context context) {
    super(context);
    for(int i = 0; i < this.groups.length; i++) {
      this.groups[i] = new Group();
    }
    this.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    this.setContentDescription("Touch controls");
    this.discPaint.setStyle(Paint.Style.FILL);
    this.rimPaint.setStyle(Paint.Style.STROKE);
    this.rimPaint.setColor(GOLD);
    this.sheenPaint.setStyle(Paint.Style.STROKE);
    this.sheenPaint.setColor(Color.argb(140, 255, 240, 190));
    this.sheenPaint.setStrokeCap(Paint.Cap.ROUND);
    this.labelPaint.setColor(CREAM);
    this.labelPaint.setTextAlign(Paint.Align.CENTER);
    this.labelPaint.setFakeBoldText(true);
    this.symbolPaint.setStyle(Paint.Style.STROKE);
    this.symbolPaint.setStrokeCap(Paint.Cap.ROUND);
    this.letterPaint.setTextAlign(Paint.Align.CENTER);
    this.letterPaint.setFakeBoldText(true);
  }

  @Override
  protected void onAttachedToWindow() {
    super.onAttachedToWindow();
    AndroidInput.overlay = this;
  }

  /** Called on the UI thread by AndroidPlatformManager when the Controls config changes. */
  public void setFaceButtonStyle(final TouchFaceButtonStyle style) {
    this.faceButtonStyle = style;
    this.invalidate();
  }

  /** Called on the UI thread by AndroidPlatformManager when the Controls config changes. */
  public void setOpacity(final float opacity) {
    this.opacity = opacity;
    this.invalidate();
  }

  /** Called on the UI thread by AndroidPlatformManager when the control to show changes. Never AUTO. */
  public void setMoveControl(final TouchMoveControl mode, final boolean auto) {
    this.moveControl = mode;
    this.autoMoveControl = auto;
    this.releaseMovement();
    this.relayout();
  }

  /** Called on the UI thread by AndroidPlatformManager when the Controls config changes. */
  public void setShoulderLayout(final TouchShoulderLayout layout) {
    this.shoulderLayout = layout;
    this.relayout();
  }

  /** Called on the UI thread by AndroidPlatformManager when the persisted layout changes: x, y, scale for each group. */
  public void setTouchLayout(final float[] values) {
    if(this.editing) {
      return;
    }

    for(int i = 0; i < this.groups.length; i++) {
      this.groups[i].xN = values[i * 3];
      this.groups[i].yN = values[i * 3 + 1];
      this.groups[i].scaleN = values[i * 3 + 2];
    }

    this.relayout();
  }

  private void relayout() {
    if(this.dp != 0) {
      this.layout();
    }
    this.invalidate();
  }

  /** The movement control to show right now. */
  private TouchMoveControl moveControl() {
    if(this.editing && this.autoMoveControl) {
      return this.editFight ? TouchMoveControl.DPAD : TouchMoveControl.STICK;
    }

    return this.moveControl;
  }

  private boolean dpadShown() {
    return this.moveControl() != TouchMoveControl.STICK;
  }

  private boolean stickShown() {
    return this.moveControl() != TouchMoveControl.DPAD;
  }

  private boolean groupShown(final int index) {
    return switch(index) {
      case DPAD -> this.dpadShown();
      case STICK -> this.stickShown();
      default -> true;
    };
  }

  /** Top of the controls band: 0 in landscape; in portrait the game is a
   *  4:3 band across the top and all controls live below it. */
  private float layoutTop;
  private float layoutH;
  private boolean portrait;

  private void layout() {
    final float w = this.getWidth();
    final float h = this.getHeight();
    this.portrait = h > w;
    final boolean portrait = this.portrait;
    this.layoutTop = portrait ? w * 0.75f : 0.0f;
    this.layoutH = h - this.layoutTop;
    this.dp = this.getResources().getDisplayMetrics().density;
    this.labelPaint.setTextSize(14 * this.dp);
    this.rimPaint.setStrokeWidth(2.2f * this.dp);
    this.sheenPaint.setStrokeWidth(2.5f * this.dp);
    this.symbolPaint.setStrokeWidth(2.5f * this.dp);

    this.controls.clear();
    for(final Group group : this.groups) {
      group.ctrls.clear();
    }

    final TouchMoveControl mode = this.moveControl();
    final float top = this.layoutTop;
    final float lh = this.layoutH;

    final Group face = this.groups[FACE];
    face.ctrls.add(Ctrl.disc("\u2715", InputButton.A, 0, FACE_OFF_DP, FACE_R_DP));
    face.ctrls.add(Ctrl.disc("\u25cb", InputButton.B, FACE_OFF_DP, 0, FACE_R_DP));
    face.ctrls.add(Ctrl.disc("\u25a1", InputButton.X, -FACE_OFF_DP, 0, FACE_R_DP));
    face.ctrls.add(Ctrl.disc("\u25b3", InputButton.Y, 0, -FACE_OFF_DP, FACE_R_DP));
    this.place(face, w * (portrait ? 0.70f : 0.91f), top + lh * (portrait ? 0.43f : 0.70f), 1.3f);

    // On its own a movement control goes where the thumb rests. Together, the d-pad sits low-right of the stick.
    final Group dpad = this.groups[DPAD];
    final boolean dpadOnly = mode == TouchMoveControl.DPAD;
    dpad.ctrls.add(Ctrl.disc("", InputButton.DPAD_UP, 0, -DPAD_OFF_DP, DPAD_R_DP));
    dpad.ctrls.add(Ctrl.disc("", InputButton.DPAD_RIGHT, DPAD_OFF_DP, 0, DPAD_R_DP));
    dpad.ctrls.add(Ctrl.disc("", InputButton.DPAD_DOWN, 0, DPAD_OFF_DP, DPAD_R_DP));
    dpad.ctrls.add(Ctrl.disc("", InputButton.DPAD_LEFT, -DPAD_OFF_DP, 0, DPAD_R_DP));
    this.place(dpad, w * (dpadOnly ? (portrait ? 0.26f : 0.175f) : (portrait ? 0.32f : 0.27f)), top + lh * (dpadOnly ? (portrait ? 0.45f : 0.70f) : (portrait ? 0.70f : 0.78f)), 1.45f);
    this.dpadBoundR = ((DPAD_OFF_DP + DPAD_R_DP) * dpad.scale + 12) * this.dp;
    this.dpadDeadR = Math.max(10, (DPAD_OFF_DP - DPAD_R_DP) * dpad.scale) * this.dp;

    final Group stick = this.groups[STICK];
    final boolean stickOnly = mode == TouchMoveControl.STICK;
    this.place(stick, w * (portrait ? 0.26f : stickOnly ? 0.175f : 0.08f), top + lh * (stickOnly ? (portrait ? 0.45f : 0.70f) : (portrait ? 0.29f : 0.62f)), 1.0f);
    this.stickR = STICK_R_DP * this.dp * stick.scale;
    if(!portrait && stick.custom()) {
      final float reach = this.stickR * 1.8f;
      this.stickZone.set(stick.cx - reach, stick.cy - reach, stick.cx + reach, stick.cy + reach);
    } else {
      // The stick anchors anywhere in the left zone; controls keep priority so the zone may overlap them.
      // The portrait band is shallow, so there it gets the whole height.
      this.stickZone.set(0, top + lh * (portrait ? 0.0f : 0.25f), w * 0.30f, top + lh * (portrait ? 1.0f : 0.92f));
    }

    final boolean stacked = this.shoulderLayout == TouchShoulderLayout.STACKED;
    final float outer = stacked ? 0 : (SHOULDER_W_DP + 14) / 2;
    final float upper = stacked ? (SHOULDER_H_DP + 8) / 2 : 0;
    final Group left = this.groups[LEFT_SHOULDER];
    left.ctrls.add(Ctrl.pill("L2", null, InputAxis.LEFT_TRIGGER, -outer, -upper, SHOULDER_W_DP, SHOULDER_H_DP));
    left.ctrls.add(Ctrl.pill("L1", InputButton.LEFT_BUMPER, null, outer, upper, SHOULDER_W_DP, SHOULDER_H_DP));
    final Group right = this.groups[RIGHT_SHOULDER];
    right.ctrls.add(Ctrl.pill("R2", null, InputAxis.RIGHT_TRIGGER, outer, -upper, SHOULDER_W_DP, SHOULDER_H_DP));
    right.ctrls.add(Ctrl.pill("R1", InputButton.RIGHT_BUMPER, null, -outer, upper, SHOULDER_W_DP, SHOULDER_H_DP));
    final float shoulderX = w * 0.04f + (SHOULDER_W_DP / 2 + outer) * this.dp;
    final float shoulderY = top + lh * 0.02f + (SHOULDER_H_DP / 2 + upper) * this.dp;
    this.place(left, shoulderX, shoulderY, 1.0f);
    this.place(right, w - shoulderX, shoulderY, 1.0f);

    final Group menu = this.groups[MENU];
    menu.ctrls.add(Ctrl.pill("SEL", InputButton.SELECT, null, -MENU_W_DP / 2 - 8, 0, MENU_W_DP, MENU_H_DP));
    menu.ctrls.add(Ctrl.pill("STA", InputButton.START, null, MENU_W_DP / 2 + 8, 0, MENU_W_DP, MENU_H_DP));
    this.place(menu, w * 0.5f, top + lh * (portrait ? 0.95f : 0.94f), 1.0f);

    for(int i = 0; i < this.groups.length; i++) {
      if(i != DPAD) {
        this.controls.addAll(this.groups[i].ctrls);
      }
    }

    if(this.editing) {
      this.layoutEditor();
    }
  }

  /** Positions a group from its config, or at the given default place. Only landscape can be customised. */
  private void place(final Group group, final float defaultX, final float defaultY, final float portraitScale) {
    group.scale = this.portrait ? portraitScale : clamp(group.scaleN, MIN_SCALE, MAX_SCALE);
    final boolean custom = !this.portrait && group.custom();
    group.cx = custom ? group.xN * this.getWidth() : defaultX;
    group.cy = custom ? this.layoutTop + group.yN * this.layoutH : defaultY;
    this.arrange(group);
  }

  /** Keeps the group on the screen and moves its controls to where it is. */
  private void arrange(final Group group) {
    final float unit = this.dp * group.scale;
    group.hw = 0;
    group.hh = 0;

    if(group == this.groups[STICK]) {
      group.hw = STICK_R_DP * unit;
      group.hh = group.hw;
    }

    for(final Ctrl c : group.ctrls) {
      c.scale = group.scale;
      c.r = c.r0 * unit;
      c.pw = c.pw0 * unit;
      c.ph = c.ph0 * unit;
      group.hw = Math.max(group.hw, Math.abs(c.ox) * unit + Math.max(c.r, c.pw / 2));
      group.hh = Math.max(group.hh, Math.abs(c.oy) * unit + Math.max(c.r, c.ph / 2));
    }

    group.cx = clamp(group.cx, group.hw, this.getWidth() - group.hw);
    group.cy = clamp(group.cy, this.layoutTop + group.hh, this.layoutTop + this.layoutH - group.hh);

    for(final Ctrl c : group.ctrls) {
      c.x = group.cx + c.ox * unit;
      c.y = group.cy + c.oy * unit;
    }
  }

  private static float clamp(final float value, final float min, final float max) {
    return Math.max(min, Math.min(max, value));
  }

  private boolean inDpad(final float x, final float y) {
    final float dx = x - this.groups[DPAD].cx;
    final float dy = y - this.groups[DPAD].cy;
    return dx * dx + dy * dy <= this.dpadBoundR * this.dpadBoundR;
  }

  /** Add the direction button(s) for a d-pad pointer position. */
  private void collectDpad(final float x, final float y, final Set<Object> tokens) {
    final float dx = x - this.groups[DPAD].cx;
    final float dy = y - this.groups[DPAD].cy;
    final float len2 = dx * dx + dy * dy;
    if(len2 <= this.dpadDeadR * this.dpadDeadR) {
      return;
    }

    // Both axes past the threshold on a 45° touch yields a diagonal
    final float diag = len2 * DPAD_DIAG_MIN * DPAD_DIAG_MIN;
    if(dx * dx > diag) {
      tokens.add(dx > 0 ? InputButton.DPAD_RIGHT : InputButton.DPAD_LEFT);
    }
    if(dy * dy > diag) {
      tokens.add(dy > 0 ? InputButton.DPAD_DOWN : InputButton.DPAD_UP);
    }
  }

  @Override
  protected void onSizeChanged(final int w, final int h, final int oldw, final int oldh) {
    if(oldw > 0 && oldh > 0 && (h > w) != (oldh > oldw)) {
      // Control positions are rebuilt for the other orientation — release
      // everything so a finger held across the flip doesn't keep a stale
      // press or silently remap under the new layout
      this.releaseAllInputs();
    }
    this.layout();
  }

  /** UI thread. A focus change or detachment need not deliver ACTION_CANCEL. */
  public void releaseAllInputs() {
    for(final Object token : this.heldTokens) {
      this.emit(token, false);
    }
    this.heldTokens.clear();
    this.active.clear();
    this.dpadPointers.clear();
    this.releaseStick();
    this.dragPointerId = -1;
    this.pinchPointerId = -1;
    this.gestureConsumed = false;
  }

  /** Lets go of the stick and d-pad, keeping any other held button. */
  private void releaseMovement() {
    if(this.stickPointerId != -1) {
      this.active.remove(this.stickPointerId);
      this.releaseStick();
    }

    if(!this.dpadPointers.isEmpty()) {
      for(final int id : this.dpadPointers) {
        this.active.remove(id);
      }
      this.dpadPointers.clear();
      this.updateHeldTokens();
    }
  }

  /** Called from AndroidInput when a physical gamepad reports input. */
  public void onPhysicalGamepadInput() {
    this.post(() -> {
      if(!this.editing && this.active.size() == 0) {
        this.setVisibility(GONE);
      }
    });
  }

  /**
   * Feed a touch event through the overlay. Returns true if this gesture
   * owns a control (caller should not route it to the mouse path).
   */
  public boolean handleTouch(final MotionEvent ev) {
    if(this.getVisibility() != VISIBLE) {
      this.setVisibility(VISIBLE);
    }

    if(ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
      this.editGesture = this.editing;
    }

    if(this.editGesture) {
      if(this.editing) {
        this.handleEditTouch(ev);
      }
      return true;
    }

    switch(ev.getActionMasked()) {
      case MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
        final int idx = ev.getActionIndex();
        final int id = ev.getPointerId(idx);
        final float x = ev.getX(idx);
        final float y = ev.getY(idx);
        if(this.hit(x, y) != null) {
          this.gestureConsumed = true;
          this.active.put(id, new float[] {x, y});
        } else if(this.dpadShown() && this.inDpad(x, y)) {
          this.dpadPointers.add(id);
          this.gestureConsumed = true;
          this.active.put(id, new float[] {x, y});
          this.invalidate();
        } else if(this.stickShown() && this.stickPointerId == -1 && this.stickZone.contains(x, y)) {
          this.stickPointerId = id;
          // Keep the stick anchored at its fixed layout position instead of
          // teleporting the base ring to wherever the finger landed.
          this.stickAnchorX = this.groups[STICK].cx;
          this.stickAnchorY = this.groups[STICK].cy;
          this.gestureConsumed = true;
          this.active.put(id, new float[] {x, y});
          this.invalidate();
        }
      }

      case MotionEvent.ACTION_MOVE -> {
        for(int i = 0; i < ev.getPointerCount(); i++) {
          final int pid = ev.getPointerId(i);
          final float[] pos = this.active.get(pid);
          if(pos != null) {
            pos[0] = ev.getX(i);
            pos[1] = ev.getY(i);
          }
        }
      }

      case MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
        final int idx = ev.getActionIndex();
        final int id = ev.getPointerId(idx);
        this.active.remove(id);
        this.dpadPointers.remove(id);
        if(id == this.stickPointerId) {
          this.releaseStick();
        }
      }

      case MotionEvent.ACTION_CANCEL -> {
        this.releaseAllInputs();
        return true;
      }
    }

    if(!this.gestureConsumed) {
      return false;
    }

    this.updateHeldTokens();

    if(ev.getActionMasked() == MotionEvent.ACTION_UP) {
      this.gestureConsumed = false;
    }

    return true;
  }

  /* ---- Layout editor ---- */

  /** Opens the editor over the game. Called on the UI thread. */
  public void startEditing(final EditorText text) {
    this.releaseAllInputs();
    this.setVisibility(VISIBLE);
    this.editorText = text;
    this.editing = true;
    this.editFight = false;
    this.selected = this.stickShown() ? STICK : DPAD;
    this.relayout();
  }

  public boolean isEditing() {
    return this.editing;
  }

  /** Closes the editor and hands the layout to the game thread to save. */
  public void finishEditing() {
    this.editing = false;
    this.dragPointerId = -1;
    this.pinchPointerId = -1;

    final float[] values = new float[GROUP_COUNT * 3];
    for(int i = 0; i < GROUP_COUNT; i++) {
      values[i * 3] = this.groups[i].xN;
      values[i * 3 + 1] = this.groups[i].yN;
      values[i * 3 + 2] = this.groups[i].scaleN;
    }
    AndroidInput.reportTouchLayout(values);

    this.relayout();
  }

  private void layoutEditor() {
    this.editButtons.clear();
    this.editSmaller = null;
    this.editLarger = null;
    this.editSwitch = null;
    this.editReset = null;

    if(!this.portrait) {
      this.editSmaller = this.editButton("\u2212");
      this.editLarger = this.editButton("+");
      if(this.autoMoveControl) {
        this.editSwitch = this.editButton(this.editFight ? this.editorText.walking : this.editorText.fight);
      }
      this.editReset = this.editButton(this.editorText.reset);
    }
    this.editDone = this.editButton(this.editorText.done);

    final float gap = 10 * this.dp;
    float width = -gap;
    for(final Ctrl c : this.editButtons) {
      width += c.pw + gap;
    }

    float x = (this.getWidth() - width) / 2;
    for(final Ctrl c : this.editButtons) {
      c.x = x + c.pw / 2;
      c.y = this.layoutTop + this.layoutH * 0.42f;
      x += c.pw + gap;
    }
  }

  private Ctrl editButton(final String label) {
    this.labelPaint.setTextSize(14 * this.dp);
    final Ctrl c = new Ctrl(label);
    c.pw = Math.max(48 * this.dp, this.labelPaint.measureText(label) + 28 * this.dp);
    c.ph = 40 * this.dp;
    this.editButtons.add(c);
    return c;
  }

  private void handleEditTouch(final MotionEvent ev) {
    switch(ev.getActionMasked()) {
      case MotionEvent.ACTION_DOWN -> {
        final Ctrl button = hit(this.editButtons, ev.getX(), ev.getY());
        if(button != null) {
          this.pressEditButton(button);
          return;
        }

        final int index = this.groupAt(ev.getX(), ev.getY());
        if(index != -1) {
          this.selected = index;
          this.dragPointerId = ev.getPointerId(0);
          this.dragDX = ev.getX() - this.groups[index].cx;
          this.dragDY = ev.getY() - this.groups[index].cy;
          this.invalidate();
        }
      }

      case MotionEvent.ACTION_POINTER_DOWN -> {
        if(this.dragPointerId != -1 && this.pinchPointerId == -1) {
          this.pinchPointerId = ev.getPointerId(ev.getActionIndex());
          this.pinchStartDist = Math.max(1.0f, this.pinchDistance(ev));
          this.pinchStartScale = this.groups[this.selected].scale;
        }
      }

      case MotionEvent.ACTION_MOVE -> {
        if(this.dragPointerId == -1) {
          return;
        }

        final Group group = this.groups[this.selected];
        if(this.pinchPointerId != -1) {
          group.scaleN = clamp(this.pinchStartScale * this.pinchDistance(ev) / this.pinchStartDist, MIN_SCALE, MAX_SCALE);
          this.relayout();
          return;
        }

        final int idx = ev.findPointerIndex(this.dragPointerId);
        if(idx != -1) {
          group.cx = ev.getX(idx) - this.dragDX;
          group.cy = ev.getY(idx) - this.dragDY;
          this.arrange(group);
          group.xN = clamp(group.cx / this.getWidth(), 0.0f, 1.0f);
          group.yN = clamp((group.cy - this.layoutTop) / this.layoutH, 0.0f, 1.0f);
          this.relayout();
        }
      }

      // Lifting either finger of a pinch ends the drag, so the group doesn't jump to the other one
      case MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
        final int id = ev.getPointerId(ev.getActionIndex());
        if(id == this.dragPointerId || id == this.pinchPointerId || ev.getActionMasked() != MotionEvent.ACTION_POINTER_UP) {
          this.dragPointerId = -1;
          this.pinchPointerId = -1;
        }
      }
    }
  }

  private float pinchDistance(final MotionEvent ev) {
    final int a = ev.findPointerIndex(this.dragPointerId);
    final int b = ev.findPointerIndex(this.pinchPointerId);
    return a == -1 || b == -1 ? this.pinchStartDist : (float)Math.hypot(ev.getX(a) - ev.getX(b), ev.getY(a) - ev.getY(b));
  }

  private void pressEditButton(final Ctrl button) {
    if(button == this.editDone) {
      this.finishEditing();
    } else if(button == this.editSwitch) {
      this.editFight = !this.editFight;
      this.selected = this.editFight ? DPAD : STICK;
      this.relayout();
    } else if(button == this.editReset) {
      for(final Group group : this.groups) {
        group.xN = 2.0f;
        group.yN = 2.0f;
        group.scaleN = 1.0f;
      }
      this.relayout();
    } else {
      final Group group = this.groups[this.selected];
      group.scaleN = clamp(group.scale + (button == this.editLarger ? 0.1f : -0.1f), MIN_SCALE, MAX_SCALE);
      this.relayout();
    }
  }

  /** The group under a touch, preferring the selected one where groups overlap. */
  private int groupAt(final float x, final float y) {
    int found = -1;
    for(int i = 0; i < this.groups.length; i++) {
      final Group group = this.groups[i];
      if(this.groupShown(i) && Math.abs(x - group.cx) <= group.hw + 8 * this.dp && Math.abs(y - group.cy) <= group.hh + 8 * this.dp && (found == -1 || i == this.selected)) {
        found = i;
      }
    }
    return found;
  }

  private void drawEditor(final Canvas canvas) {
    if(!this.portrait) {
      for(int i = 0; i < this.groups.length; i++) {
        if(this.groupShown(i)) {
          final Group group = this.groups[i];
          final float pad = 8 * this.dp;
          this.tmpRect.set(group.cx - group.hw - pad, group.cy - group.hh - pad, group.cx + group.hw + pad, group.cy + group.hh + pad);
          this.rimPaint.setAlpha(i == this.selected ? 255 : 90);
          canvas.drawRoundRect(this.tmpRect, 10 * this.dp, 10 * this.dp, this.rimPaint);
        }
      }
      this.rimPaint.setAlpha(255);
    }

    for(final Ctrl c : this.editButtons) {
      this.drawPill(canvas, c, true);
    }

    this.labelPaint.setAlpha(255);
    this.labelPaint.setTextSize(15 * this.dp);
    canvas.drawText(this.portrait ? this.editorText.upright : this.editorText.hint, this.getWidth() / 2.0f, this.editDone.y - 40 * this.dp, this.labelPaint);
  }

  private void releaseStick() {
    this.stickPointerId = -1;
    this.stickDeflX = 0;
    this.stickDeflY = 0;
    if(this.lastStickAxisX != 0) {
      this.lastStickAxisX = 0;
      AndroidInput.gamepadAxis(AndroidInput.TOUCH_DEVICE_ID, InputAxis.LEFT_X, 0);
    }
    if(this.lastStickAxisY != 0) {
      this.lastStickAxisY = 0;
      AndroidInput.gamepadAxis(AndroidInput.TOUCH_DEVICE_ID, InputAxis.LEFT_Y, 0);
    }
    this.invalidate();
  }


  /** Recompute deflection for the owning finger and emit changed axes. */
  private void updateStick(final float x, final float y) {
    float dx = (x - this.stickAnchorX) / this.stickR;
    float dy = (y - this.stickAnchorY) / this.stickR;
    final float len = (float)Math.sqrt(dx * dx + dy * dy);
    if(len > 1.0f) {
      dx /= len;
      dy /= len;
    }
    if(Math.abs(dx) < STICK_DEADZONE) {
      dx = 0;
    }
    if(Math.abs(dy) < STICK_DEADZONE) {
      dy = 0;
    }

    final boolean changed = dx != this.stickDeflX || dy != this.stickDeflY;
    this.stickDeflX = dx;
    this.stickDeflY = dy;

    if(dx != this.lastStickAxisX) {
      this.lastStickAxisX = dx;
      AndroidInput.gamepadAxis(AndroidInput.TOUCH_DEVICE_ID, InputAxis.LEFT_X, dx);
    }
    if(dy != this.lastStickAxisY) {
      this.lastStickAxisY = dy;
      AndroidInput.gamepadAxis(AndroidInput.TOUCH_DEVICE_ID, InputAxis.LEFT_Y, dy);
    }

    if(changed) {
      this.invalidate();
    }
  }

  private void updateHeldTokens() {
    this.tmpTokens.clear();

    for(int i = 0; i < this.active.size(); i++) {
      if(this.active.keyAt(i) == this.stickPointerId) {
        final float[] pos = this.active.valueAt(i);
        this.updateStick(pos[0], pos[1]);
        continue;
      }

      if(this.dpadPointers.contains(this.active.keyAt(i))) {
        final float[] pos = this.active.valueAt(i);
        this.collectDpad(pos[0], pos[1], this.tmpTokens);
        continue;
      }

      final float[] pos = this.active.valueAt(i);
      final Ctrl c = this.hit(pos[0], pos[1]);
      if(c == null) {
        continue;
      }

      if(c.axis != null) {
        this.tmpTokens.add(c.axis);
      } else if(c.button != null) {
        this.tmpTokens.add(c.button);
      }
    }

    boolean changed = false;
    for(final Object token : this.tmpTokens) {
      if(this.heldTokens.add(token)) {
        this.emit(token, true);
        changed = true;
      }
    }

    this.tmpReleased.clear();
    this.tmpReleased.addAll(this.heldTokens);
    this.tmpReleased.removeAll(this.tmpTokens);
    for(final Object token : this.tmpReleased) {
      this.heldTokens.remove(token);
      this.emit(token, false);
      changed = true;
    }

    if(changed) {
      this.invalidate();
    }
  }

  private void emit(final Object token, final boolean down) {
    if(token instanceof final InputButton button) {
      AndroidInput.gamepadButton(AndroidInput.TOUCH_DEVICE_ID, button, down);
    } else if(token instanceof final InputAxis axis) {
      AndroidInput.gamepadAxis(AndroidInput.TOUCH_DEVICE_ID, axis, down ? 1.0f : 0.0f);
    }
  }

  /* ---- Accessibility --------------------------------------------------
   * The controls are drawn directly on canvas, so the system sees this as
   * one opaque view. Virtual nodes expose each control with its real bounds
   * and a name — required for TalkBack/switch access, and it makes the UI
   * introspectable for automation (uiautomator reports every control's
   * rect). Purely additive: nothing about layout or drawing changes. ---- */

  /** Node ids: pressable controls, d-pad directions if shown, then the stick zone. The editor has only its own buttons.
   *  Recomputed per query so a moved/resized control always reports its current rect. */
  private List<Ctrl> nodeCtrls() {
    if(this.editing) {
      return this.editButtons;
    }

    final List<Ctrl> nodes = new ArrayList<>(this.controls);
    if(this.dpadShown()) {
      nodes.addAll(this.groups[DPAD].ctrls);
    }
    return nodes;
  }

  private int nodeCount() {
    return this.nodeCtrls().size() + (!this.editing && this.stickShown() ? 1 : 0);
  }

  private Rect nodeBounds(final int id) {
    final List<Ctrl> nodes = this.nodeCtrls();
    if(id < 0 || id >= this.nodeCount()) {
      return null;
    }
    if(id < nodes.size()) {
      return ctrlBounds(nodes.get(id));
    }
    return new Rect((int)this.stickZone.left, (int)this.stickZone.top, (int)this.stickZone.right, (int)this.stickZone.bottom);
  }

  private String nodeLabel(final int id) {
    final List<Ctrl> nodes = this.nodeCtrls();
    if(id < 0 || id >= this.nodeCount()) {
      return null;
    }
    return id < nodes.size() ? ctrlLabel(nodes.get(id)) : "Left analog stick";
  }

  private static Rect ctrlBounds(final Ctrl c) {
    if(c.pw > 0) {
      return new Rect((int)(c.x - c.pw / 2), (int)(c.y - c.ph / 2), (int)(c.x + c.pw / 2), (int)(c.y + c.ph / 2));
    }
    return discRect(c.x, c.y, c.r);
  }

  private static Rect discRect(final float cx, final float cy, final float r) {
    return new Rect((int)(cx - r), (int)(cy - r), (int)(cx + r), (int)(cy + r));
  }

  private static String ctrlLabel(final Ctrl c) {
    if(c.button != null) {
      return switch(c.button) {
        case A -> "Cross";
        case B -> "Circle";
        case X -> "Square";
        case Y -> "Triangle";
        case DPAD_UP -> "D-pad up";
        case DPAD_DOWN -> "D-pad down";
        case DPAD_LEFT -> "D-pad left";
        case DPAD_RIGHT -> "D-pad right";
        case SELECT -> "Select";
        case START -> "Start";
        case LEFT_BUMPER -> "L1";
        case RIGHT_BUMPER -> "R1";
        default -> c.button.name();
      };
    }
    if(c.axis == InputAxis.LEFT_TRIGGER) {
      return "L2";
    }
    if(c.axis == InputAxis.RIGHT_TRIGGER) {
      return "R2";
    }
    return c.label;
  }

  /** A synthetic ACTION_UP with ID 0 would release the player's first finger. */
  private void tapAt(final float x, final float y) {
    if(this.editing) {
      final Ctrl button = hit(this.editButtons, x, y);
      if(button != null) this.pressEditButton(button);
      return;
    }
    final int id = this.nextTapId--;
    if(this.hit(x, y) == null) {
      if(!this.dpadShown() || !this.inDpad(x, y)) return;
      this.dpadPointers.add(id);
    }
    this.active.put(id, new float[] {x, y});
    this.updateHeldTokens();
    this.postDelayed(() -> {
      if(this.active.get(id) == null) return;
      this.active.remove(id);
      this.dpadPointers.remove(id);
      this.updateHeldTokens();
    }, 60);
  }

  private final AccessibilityNodeProvider nodeProvider = new AccessibilityNodeProvider() {
    @Override
    public AccessibilityNodeInfo createAccessibilityNodeInfo(final int virtualViewId) {
      if(virtualViewId == HOST_VIEW_ID) {
        final AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain();
        TouchControlsView.this.onInitializeAccessibilityNodeInfo(info);
        for(int i = 0; i < TouchControlsView.this.nodeCount(); i++) {
          info.addChild(TouchControlsView.this, i);
        }
        return info;
      }

      final Rect bounds = TouchControlsView.this.nodeBounds(virtualViewId);
      final String label = TouchControlsView.this.nodeLabel(virtualViewId);
      if(bounds == null || label == null) {
        return null;
      }

      final AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain();
      info.setSource(TouchControlsView.this, virtualViewId);
      info.setParent(TouchControlsView.this);
      info.setPackageName(TouchControlsView.this.getContext().getPackageName());
      info.setClassName("android.widget.Button");
      info.setContentDescription(label);
      info.setBoundsInParent(bounds);
      info.setVisibleToUser(true);
      info.setEnabled(true);
      info.setFocusable(true);
      info.setClickable(true);
      info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
      return info;
    }

    @Override
    public boolean performAction(final int virtualViewId, final int action, final Bundle arguments) {
      if(action == AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK.getId()) {
        final Rect bounds = TouchControlsView.this.nodeBounds(virtualViewId);
        if(bounds != null) {
          TouchControlsView.this.tapAt(bounds.centerX(), bounds.centerY());
          return true;
        }
      }
      return false;
    }
  };

  @Override
  public AccessibilityNodeProvider getAccessibilityNodeProvider() {
    return this.nodeProvider;
  }

  private Ctrl hit(final float x, final float y) {
    return hit(this.controls, x, y);
  }

  private static Ctrl hit(final List<Ctrl> controls, final float x, final float y) {
    for(final Ctrl c : controls) {
      final float dx = x - c.x;
      final float dy = y - c.y;
      if(c.pw > 0) {
        if(Math.abs(dx) <= c.pw / 2 && Math.abs(dy) <= c.ph / 2) {
          return c;
        }
      } else if(dx * dx + dy * dy <= c.r * c.r) {
        return c;
      }
    }
    return null;
  }

  @Override
  protected void onDraw(final Canvas canvas) {
    if(this.dp == 0) {
      return;
    }

    if(this.editing) {
      canvas.drawColor(Color.argb(190, 0, 0, 0));
    }

    // D-pad: bridging centre disc makes the four discs read as one pad
    if(this.dpadShown()) {
      this.halo(canvas, this.groups[DPAD].cx, this.groups[DPAD].cy, this.dpadBoundR, GOLD, this.a(24));
      final float padR = this.dpadDeadR + 4 * this.dp;
      this.discPaint.setColor(Color.argb(this.a(120), Color.red(DARK), Color.green(DARK), Color.blue(DARK)));
      canvas.drawCircle(this.groups[DPAD].cx, this.groups[DPAD].cy, padR, this.discPaint);
      this.rimPaint.setColor(Color.argb(this.a(45), 255, 255, 255));
      canvas.drawCircle(this.groups[DPAD].cx, this.groups[DPAD].cy, padR, this.rimPaint);
      this.rimPaint.setColor(GOLD);
      for(final Ctrl c : this.groups[DPAD].ctrls) {
        this.drawDiscButton(canvas, c, this.heldTokens.contains(c.button));
      }
    }

    // Analog stick: keep base fixed at its layout position so it never jumps on touch.
    if(this.stickShown()) {
      final float baseX = this.groups[STICK].cx;
      final float baseY = this.groups[STICK].cy;
      this.halo(canvas, baseX, baseY, this.stickR * 1.35f, GOLD, this.a(24));
      this.discPaint.setColor(Color.argb(this.a(120), Color.red(DARK), Color.green(DARK), Color.blue(DARK)));
      canvas.drawCircle(baseX, baseY, this.stickR, this.discPaint);
      this.rimPaint.setColor(Color.argb(this.a(45), 255, 255, 255));
      canvas.drawCircle(baseX, baseY, this.stickR, this.rimPaint);
      this.rimPaint.setColor(GOLD);

      // Thumb orb: dark disc, gold rim, top sheen
      final float nx = baseX + this.stickDeflX * this.stickR;
      final float ny = baseY + this.stickDeflY * this.stickR;
      final float nr = this.stickR * 0.45f;
      this.discPaint.setColor(Color.argb(this.a(235), Color.red(DARK), Color.green(DARK), Color.blue(DARK)));
      canvas.drawCircle(nx, ny, nr, this.discPaint);
      this.rimPaint.setAlpha(this.a(255));
      canvas.drawCircle(nx, ny, nr, this.rimPaint);
      this.rimPaint.setAlpha(255);
      this.tmpRect.set(nx - nr + 4 * this.dp, ny - nr + 4 * this.dp, nx + nr - 4 * this.dp, ny + nr - 4 * this.dp);
      this.sheenPaint.setAlpha(this.a(140));
      canvas.drawArc(this.tmpRect, 200f, 140f, false, this.sheenPaint);
      this.sheenPaint.setAlpha(140);
    }

    for(final Ctrl c : this.controls) {
      final boolean held = this.heldTokens.contains(c.button != null ? c.button : c.axis);
      if(c.pw > 0) {
        this.drawPill(canvas, c, held);
      } else {
        this.drawDiscButton(canvas, c, held);
      }
    }

    if(this.editing) {
      this.drawEditor(canvas);
    }
  }

  /** Soft radial glow behind a control. */
  private void halo(final Canvas canvas, final float x, final float y, final float r, final int color, final int alpha) {
    if(alpha <= 0 || r <= 0f) {
      return;
    }
    if(this.haloShader == null || this.haloColor != color) {
      this.haloColor = color;
      this.haloShader = new RadialGradient(0f, 0f, 1f,
        Color.argb(255, Color.red(color), Color.green(color), Color.blue(color)), Color.TRANSPARENT,
        Shader.TileMode.CLAMP);
      this.haloPaint.setShader(this.haloShader);
    }
    this.haloMatrix.setScale(r, r);
    this.haloMatrix.postTranslate(x, y);
    this.haloShader.setLocalMatrix(this.haloMatrix);
    this.haloPaint.setAlpha(alpha);
    canvas.drawCircle(x, y, r, this.haloPaint);
  }

  /** Rounded-rect control (shoulders, select/start). */
  private void drawPill(final Canvas canvas, final Ctrl c, final boolean held) {
    this.discPaint.setColor(Color.argb(this.a(held ? 235 : 190), Color.red(DARK), Color.green(DARK), Color.blue(DARK)));
    this.tmpRect.set(c.x - c.pw / 2, c.y - c.ph / 2, c.x + c.pw / 2, c.y + c.ph / 2);
    canvas.drawRoundRect(this.tmpRect, c.ph / 2, c.ph / 2, this.discPaint);
    this.rimPaint.setAlpha(this.a(held ? 255 : 180));
    canvas.drawRoundRect(this.tmpRect, c.ph / 2, c.ph / 2, this.rimPaint);
    this.rimPaint.setAlpha(255);
    this.labelPaint.setAlpha(this.a(held ? 255 : 240));
    this.labelPaint.setTextSize(14 * this.dp * c.scale);
    canvas.drawText(c.label, c.x, c.y - (this.labelPaint.descent() + this.labelPaint.ascent()) / 2, this.labelPaint);
  }

  /** Base alpha scaled by the configured touch-controls opacity. */
  private int a(final int base) {
    // Nearly invisible controls couldn't be placed
    return Math.round(base * (this.editing ? Math.max(this.opacity, 0.6f) : this.opacity));
  }

  /** Round control (face buttons): dark disc, gold rim, sheen, PS symbol. */
  private void drawDiscButton(final Canvas canvas, final Ctrl c, final boolean held) {
    this.halo(canvas, c.x, c.y, c.r * 1.6f, GOLD, this.a(26));
    this.discPaint.setColor(Color.argb(this.a(held ? 240 : 200), Color.red(DARK), Color.green(DARK), Color.blue(DARK)));
    canvas.drawCircle(c.x, c.y, c.r, this.discPaint);
    this.rimPaint.setAlpha(this.a(held ? 255 : 190));
    canvas.drawCircle(c.x, c.y, c.r, this.rimPaint);
    this.rimPaint.setAlpha(255);
    this.tmpRect.set(c.x - c.r + 3 * this.dp, c.y - c.r + 3 * this.dp, c.x + c.r - 3 * this.dp, c.y + c.r - 3 * this.dp);
    this.sheenPaint.setAlpha(this.a(140));
    canvas.drawArc(this.tmpRect, 200f, 130f, false, this.sheenPaint);
    this.sheenPaint.setAlpha(140);
    this.drawFaceSymbol(canvas, c);
  }

  /** Face-button symbol in the configured style, drawn procedurally. */
  private void drawFaceSymbol(final Canvas canvas, final Ctrl c) {
    // D-pad arrows: stroked triangle rotated to the direction
    if(c.button == InputButton.DPAD_UP || c.button == InputButton.DPAD_DOWN || c.button == InputButton.DPAD_LEFT || c.button == InputButton.DPAD_RIGHT) {
      final float s = c.r * 0.34f;
      final float rot = switch(c.button) {
        case InputButton.DPAD_RIGHT -> 90;
        case InputButton.DPAD_DOWN -> 180;
        case InputButton.DPAD_LEFT -> 270;
        default -> 0;
      };
      this.symbolPaint.setColor(CREAM);
      this.symbolPaint.setAlpha(this.a(235));
      this.triPath.reset();
      this.triPath.moveTo(c.x, c.y - s);
      this.triPath.lineTo(c.x + s * 0.9f, c.y + s * 0.7f);
      this.triPath.lineTo(c.x - s * 0.9f, c.y + s * 0.7f);
      this.triPath.close();
      canvas.save();
      canvas.rotate(rot, c.x, c.y);
      canvas.drawPath(this.triPath, this.symbolPaint);
      canvas.restore();
      return;
    }

    if(this.faceButtonStyle == TouchFaceButtonStyle.XBOX) {
      // Xbox layout: Y top, B right, A bottom, X left
      final String letter = switch(c.button) {
        case InputButton.Y -> "Y";
        case InputButton.B -> "B";
        case InputButton.A -> "A";
        default -> "X";
      };
      this.drawLetter(canvas, c, letter, switch(c.button) {
        case InputButton.Y -> LETTER_YELLOW;
        case InputButton.B -> LETTER_RED;
        case InputButton.A -> LETTER_GREEN;
        default -> LETTER_BLUE;
      });
      return;
    }

    if(this.faceButtonStyle == TouchFaceButtonStyle.SWITCH) {
      // Nintendo layout: X top, A right, B bottom, Y left
      final String letter = switch(c.button) {
        case InputButton.Y -> "X";
        case InputButton.B -> "A";
        case InputButton.A -> "B";
        default -> "Y";
      };
      this.drawLetter(canvas, c, letter, switch(c.button) {
        case InputButton.Y -> LETTER_BLUE;
        case InputButton.B -> LETTER_RED;
        case InputButton.A -> LETTER_YELLOW;
        default -> LETTER_GREEN;
      });
      return;
    }

    // PlayStation symbols
    final float s = c.r * 0.32f;
    if(c.button == InputButton.Y) {
      this.symbolPaint.setColor(SYMBOL_TRIANGLE);
      this.symbolPaint.setAlpha(this.a(255));
      this.triPath.reset();
      this.triPath.moveTo(c.x, c.y - s);
      this.triPath.lineTo(c.x + s * 0.9f, c.y + s * 0.7f);
      this.triPath.lineTo(c.x - s * 0.9f, c.y + s * 0.7f);
      this.triPath.close();
      canvas.drawPath(this.triPath, this.symbolPaint);
    } else if(c.button == InputButton.B) {
      this.symbolPaint.setColor(SYMBOL_CIRCLE);
      this.symbolPaint.setAlpha(this.a(255));
      canvas.drawCircle(c.x, c.y, s * 0.85f, this.symbolPaint);
    } else if(c.button == InputButton.A) {
      this.symbolPaint.setColor(SYMBOL_CROSS);
      this.symbolPaint.setAlpha(this.a(255));
      canvas.drawLine(c.x - s, c.y - s, c.x + s, c.y + s, this.symbolPaint);
      canvas.drawLine(c.x + s, c.y - s, c.x - s, c.y + s, this.symbolPaint);
    } else if(c.button == InputButton.X) {
      this.symbolPaint.setColor(SYMBOL_SQUARE);
      this.symbolPaint.setAlpha(this.a(255));
      this.tmpRect.set(c.x - s * 0.85f, c.y - s * 0.85f, c.x + s * 0.85f, c.y + s * 0.85f);
      canvas.drawRect(this.tmpRect, this.symbolPaint);
    }
  }

  private void drawLetter(final Canvas canvas, final Ctrl c, final String letter, final int color) {
    this.letterPaint.setColor(color);
    this.letterPaint.setAlpha(this.a(255));
    this.letterPaint.setTextSize(c.r * 0.95f);
    canvas.drawText(letter, c.x, c.y - (this.letterPaint.descent() + this.letterPaint.ascent()) / 2, this.letterPaint);
  }

  @Override
  protected void onDetachedFromWindow() {
    this.releaseAllInputs();
    super.onDetachedFromWindow();
    if(AndroidInput.overlay == this) {
      AndroidInput.overlay = null;
    }
  }
}
