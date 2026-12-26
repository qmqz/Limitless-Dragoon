package legend.game.android;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Build;
import android.view.DisplayCutout;
import android.view.View;
import android.view.WindowInsets;

import java.util.Locale;

import legend.game.modding.coremod.config.PerfOverlayMode;

import static legend.core.GameEngine.CONFIG;
import static legend.core.GameEngine.RENDERER;
import static legend.game.modding.coremod.CoreMod.PERF_OVERLAY_CONFIG;

/**
 * MangoHud-style performance HUD drawn on the UI layer at native screen
 * resolution, independent of the game's render resolution. Polls the
 * {@code perf_overlay} config and renderer frame stats on a slow ticker.
 */
public class PerfOverlayView extends View {
  private static final int GOLD = Color.rgb(212, 175, 55);
  private static final int CREAM = Color.rgb(235, 225, 200);
  private static final int GOOD = Color.rgb(120, 220, 120);
  private static final int WARN = Color.rgb(255, 210, 60);
  private static final int BAD = Color.rgb(255, 90, 80);

  private static final long TICK_MS = 250;
  private static final long BATTERY_REFRESH_MS = 3000;
  private static final IntentFilter BATTERY_FILTER = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);

  private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint fpsPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint statPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint graphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path goodPath = new Path();
  private final Path warnPath = new Path();
  private final Path badPath = new Path();
  private final RectF panel = new RectF();

  private final long[] frameTimes = new long[120];
  private PerfOverlayMode mode = PerfOverlayMode.OFF;
  private float cachedBatteryTempC = Float.NaN;
  private long lastBatteryReadMs = -BATTERY_REFRESH_MS;

  private final Runnable ticker = new Runnable() {
    @Override
    public void run() {
      PerfOverlayView.this.tick();
      PerfOverlayView.this.postDelayed(this, TICK_MS);
    }
  };

  public PerfOverlayView(final Context context) {
    super(context);
    this.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

    this.bgPaint.setStyle(Paint.Style.FILL);
    this.bgPaint.setColor(Color.argb(155, 14, 14, 22));

    this.rimPaint.setStyle(Paint.Style.STROKE);
    this.rimPaint.setColor(GOLD);
    this.rimPaint.setAlpha(110);
    this.rimPaint.setStrokeWidth(1.0f);

    this.fpsPaint.setColor(GOLD);
    this.fpsPaint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
    this.fpsPaint.setTextAlign(Paint.Align.LEFT);

    this.labelPaint.setColor(CREAM);
    this.labelPaint.setAlpha(185);
    this.labelPaint.setTypeface(Typeface.MONOSPACE);

    this.statPaint.setColor(CREAM);
    this.statPaint.setAlpha(205);
    this.statPaint.setTypeface(Typeface.MONOSPACE);

    this.graphPaint.setStyle(Paint.Style.STROKE);
    this.graphPaint.setStrokeWidth(1.5f);
    this.graphPaint.setStrokeCap(Paint.Cap.ROUND);

    this.gridPaint.setStyle(Paint.Style.STROKE);
    this.gridPaint.setColor(CREAM);
    this.gridPaint.setAlpha(45);
    this.gridPaint.setStrokeWidth(1f);

    this.setVisibility(GONE);
  }

  @Override
  protected void onAttachedToWindow() {
    super.onAttachedToWindow();
    this.post(this.ticker);
  }

  @Override
  protected void onDetachedFromWindow() {
    super.onDetachedFromWindow();
    this.removeCallbacks(this.ticker);
  }

  private void tick() {
    PerfOverlayMode mode = PerfOverlayMode.OFF;
    try {
      if(PERF_OVERLAY_CONFIG.isValid()) {
        mode = CONFIG.getConfig(PERF_OVERLAY_CONFIG.get());
      }
    } catch(final RuntimeException ignored) {
      // Engine not up yet
    }

    if(mode == null) {
      mode = PerfOverlayMode.OFF;
    }

    if(mode != this.mode) {
      this.mode = mode;
      this.setVisibility(mode == PerfOverlayMode.OFF ? GONE : VISIBLE);
    }

    if(mode != PerfOverlayMode.OFF) {
      if(mode == PerfOverlayMode.FULL) {
        final long now = android.os.SystemClock.uptimeMillis();
        if(now - this.lastBatteryReadMs >= BATTERY_REFRESH_MS) {
          this.lastBatteryReadMs = now;
          this.cachedBatteryTempC = this.batteryTempC();
        }
      }
      this.invalidate();
    }
  }

  private float batteryTempC() {
    final Intent battery = this.getContext().registerReceiver(null, BATTERY_FILTER);
    if(battery == null) {
      return Float.NaN;
    }
    final int temperature = battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
    return temperature == Integer.MIN_VALUE ? Float.NaN : temperature / 10.0f;
  }

  private int safeTopInsetPx() {
    if(Build.VERSION.SDK_INT >= 28) {
      final WindowInsets insets = this.getRootWindowInsets();
      if(insets != null) {
        final DisplayCutout cutout = insets.getDisplayCutout();
        if(cutout != null && cutout.getSafeInsetTop() > 0) {
          return cutout.getSafeInsetTop();
        }
      }
    }
    return 0;
  }

  @Override
  protected void onDraw(final Canvas canvas) {
    super.onDraw(canvas);
    if(this.mode == PerfOverlayMode.OFF || RENDERER == null) {
      return;
    }

    final float density = this.getResources().getDisplayMetrics().density;
    final boolean engineUp = RENDERER != null && RENDERER.window() != null;
    final boolean full = this.mode == PerfOverlayMode.FULL;

    final float padX = 8 * density;
    final float padY = 5 * density;
    this.fpsPaint.setTextSize(13 * density);
    this.labelPaint.setTextSize(8.5f * density);
    this.statPaint.setTextSize(9 * density);

    final String fpsStr = engineUp ? String.format(Locale.US, "%.1f", RENDERER.getCurrentFps()) : "--";
    final float fpsTextW = this.fpsPaint.measureText("120.0");
    final float labelW = this.labelPaint.measureText("FPS");
    final float fpsBlockW = fpsTextW + 3 * density + labelW;

    String statLine = null;
    float statLineW = 0f;
    if(full) {
      if(engineUp) {
        final int limit = RENDERER.window().getFpsLimit();
        final String limitStr = limit > 0 ? String.valueOf(limit) : "∞";
        final float tempC = this.cachedBatteryTempC;
        statLine = Float.isNaN(tempC)
          ? String.format(Locale.US, "%dx%d→%dx%d • %s",
              RENDERER.getRenderWidth(), RENDERER.getRenderHeight(),
              RENDERER.window().getWidth(), RENDERER.window().getHeight(), limitStr)
          : String.format(Locale.US, "%dx%d→%dx%d • %s • %.0f°C",
              RENDERER.getRenderWidth(), RENDERER.getRenderHeight(),
              RENDERER.window().getWidth(), RENDERER.window().getHeight(), limitStr, tempC);
      } else {
        statLine = "--";
      }
      statLineW = this.statPaint.measureText(statLine);
    }

    final float minGraphW = (full ? 84 : 52) * density;
    final float row1W = fpsBlockW + 8 * density + minGraphW;
    final float contentW = full ? Math.max(row1W, statLineW) : row1W;
    final float pillW = contentW + padX * 2;
    final float pillH = (full ? 42 : 25) * density;
    final float left = (this.getWidth() - pillW) / 2.0f;
    final float top = this.safeTopInsetPx() + 4 * density;
    this.panel.set(left, top, left + pillW, top + pillH);

    final float radius = 8 * density;
    canvas.drawRoundRect(this.panel, radius, radius, this.bgPaint);
    canvas.drawRoundRect(this.panel, radius, radius, this.rimPaint);

    // Row 1: FPS number + label + inline sparkline
    final float textX = this.panel.left + padX;
    final float fpsBaseline = this.panel.top + padY + 12.5f * density;
    canvas.drawText(fpsStr, textX, fpsBaseline, this.fpsPaint);
    canvas.drawText("FPS", textX + fpsTextW + 3 * density, fpsBaseline, this.labelPaint);

    final float graphLeft = textX + fpsBlockW + 8 * density;
    final float graphW = (this.panel.right - padX) - graphLeft;
    final float graphTop = this.panel.top + padY + 1.5f * density;
    final float graphH = 13 * density;
    final float graphBottom = graphTop + graphH;

    // 16.7ms (60fps) guide line
    final float targetY = graphBottom - Math.min(16.7f / 50.0f, 1.0f) * graphH;
    canvas.drawLine(graphLeft, targetY, graphLeft + graphW, targetY, this.gridPaint);

    final int count = engineUp ? RENDERER.copyFrameTimes(this.frameTimes) : 0;
    if(count > 1) {
      final float stepX = graphW / (this.frameTimes.length - 1);
      final float startX = graphLeft + graphW - count * stepX;

      this.goodPath.rewind();
      this.warnPath.rewind();
      this.badPath.rewind();

      for(int i = 0; i < count - 1; i++) {
        final float ms0 = this.frameTimes[i] / 1_000_000.0f;
        final float ms1 = this.frameTimes[i + 1] / 1_000_000.0f;
        final float x0 = startX + i * stepX;
        final float x1 = startX + (i + 1) * stepX;
        final float y0 = graphBottom - Math.min(ms0 / 50.0f, 1.0f) * graphH;
        final float y1 = graphBottom - Math.min(ms1 / 50.0f, 1.0f) * graphH;
        final float worst = Math.max(ms0, ms1);
        final Path target = worst <= 20.0f ? this.goodPath : worst <= 33.4f ? this.warnPath : this.badPath;
        target.moveTo(x0, y0);
        target.lineTo(x1, y1);
      }

      if(!this.goodPath.isEmpty()) {
        this.graphPaint.setColor(GOOD);
        canvas.drawPath(this.goodPath, this.graphPaint);
      }
      if(!this.warnPath.isEmpty()) {
        this.graphPaint.setColor(WARN);
        canvas.drawPath(this.warnPath, this.graphPaint);
      }
      if(!this.badPath.isEmpty()) {
        this.graphPaint.setColor(BAD);
        canvas.drawPath(this.badPath, this.graphPaint);
      }
    }

    // Row 2 (FULL mode): compact resolution + limit + battery temp
    if(full && statLine != null) {
      final float statY = this.panel.bottom - padY - 1.5f * density;
      canvas.drawText(statLine, textX, statY, this.statPaint);
    }
  }
}
