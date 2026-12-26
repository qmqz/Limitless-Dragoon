package legend.game.android;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Debug;
import android.os.Process;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Private test APK only. Keep the extra records in the existing local debug log. */
public final class KonkrDiagnostics {
  static volatile boolean enabled;
  private static ActivityManager manager;
  private static long start;
  private static volatile String mesh;
  private static int draws;
  private static int invalid;

  private KonkrDiagnostics() { }

  static void start(final Context context) {
    start = SystemClock.elapsedRealtime();
    manager = (ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);
    event("KONKR private diagnostics pid=" + Process.myPid() + " 64-bit=" + Process.is64Bit()
      + " CPUs=" + Runtime.getRuntime().availableProcessors() + " maxHeapKB=" + Runtime.getRuntime().maxMemory() / 1024);
    event(org.lwjgl.openal.AL10.writeStats());
  }

  private static void snapshotLog() {
    final Thread logger = new Thread(KonkrDiagnostics::platformLog, "PlatformLog");
    logger.setDaemon(true);
    logger.start();
  }

  static void event(final String message) {
    if(enabled) {
      GameLog.writeVerbose("[Device +" + (SystemClock.elapsedRealtime() - start) + "ms "
        + Thread.currentThread().getName() + "] " + message + "\n");
    }
  }

  // Only this game's current PID and relevant platform tags. No global logcat,
  // controller contents, save contents or audio samples.
  private static void platformLog() {
    java.lang.Process child = null;
    try {
      child = new ProcessBuilder("/system/bin/logcat", "-d", "-v", "threadtime", "--pid=" + Process.myPid(),
        "SC-AL:D", "AudioTrack:I", "AudioSystem:W", "PerfLog:I", "libc:W", "art:W",
        "AndroidRuntime:W", "SC-GL:W", "SC-GLDBG:W", "libEGL:W", "Mali:W", "mali:W",
        "OpenGLRenderer:W", "BufferQueueProducer:W", "LimitlessDragoon:W", "*:S")
        .redirectErrorStream(true).start();
      try(final BufferedReader reader = new BufferedReader(new InputStreamReader(child.getInputStream(), StandardCharsets.UTF_8))) {
        event("Snapshot of app audio, driver and runtime messages");
        int count = 0;
        for(String line; (line = reader.readLine()) != null;) {
          if(++count > 200) {
            event("Platform message limit reached");
            return;
          }
          GameLog.writeVerbose("[Platform] " + line.substring(0, Math.min(768, line.length())) + "\n");
        }
        event("Platform log stream closed");
      }
    } catch(final IOException | RuntimeException e) {
      event("Platform logging unavailable: " + e.getClass().getSimpleName());
    } finally {
      if(child != null) child.destroy();
    }
  }

  static void memory(final String phase) {
    try {
      final ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
      manager.getMemoryInfo(info);
      final Runtime vm = Runtime.getRuntime();
      event(phase + " KB javaUsed=" + (vm.totalMemory() - vm.freeMemory()) / 1024
        + " javaAllocated=" + vm.totalMemory() / 1024 + " nativeUsed=" + Debug.getNativeHeapAllocatedSize() / 1024
        + " freeSystem=" + info.availMem / 1024 + " threshold=" + info.threshold / 1024 + " low=" + info.lowMemory
        + " gcCount=" + Debug.getRuntimeStat("art.gc.gc-count") + " gcTimeMs=" + Debug.getRuntimeStat("art.gc.gc-time"));
    } catch(final RuntimeException e) {
      event("Memory sample unavailable: " + e.getClass().getSimpleName());
    }
  }

  static void sample(final Thread engine, final int delay, final long age) {
    event("Frame age=" + age + "ms last mesh=" + mesh + " engine=" + engine.getState());
    event(org.lwjgl.openal.AL10.writeStats());
    memory("menu");
    if(delay > 350 && age < 100) return;
    try {
      final StringBuilder trace = new StringBuilder();
      for(final var entry : Thread.getAllStackTraces().entrySet()) {
        final Thread thread = entry.getKey();
        if(thread != engine && !NativeCrashTrace.relevant(thread.getName())) continue;
        trace.append("Java thread ").append(thread.getName()).append(' ').append(thread.getState()).append('\n');
        final StackTraceElement[] frames = entry.getValue();
        for(int i = 0; i < Math.min(frames.length, thread == engine ? 48 : 12); i++) {
          trace.append("  at ").append(frames[i]).append('\n');
        }
      }
      GameLog.writeVerbose(trace.toString());
    } catch(final RuntimeException e) {
      event("Thread snapshot unavailable: " + e.getClass().getSimpleName());
    }
  }

  static void beginMenu() {
    draws = invalid = 0;
    mesh = null;
    snapshotLog();
    event("Menu tid=" + Process.myTid() + " uptime=" + SystemClock.uptimeMillis()
      + " fpsCap=" + FrameCap.cap() + " dynamicResolution=" + DynamicResolution.mode());
  }

  public static void draw(final String name, final int first, final int count, final int capacity) {
    if(!enabled || !GameLog.tracingMenu()) return;
    mesh = name;
    draws++;
    if((first < 0 || count < 0 || first > capacity - (long)count) && ++invalid <= 5) {
      GameLog.menuStep("Invalid range " + name + " first=" + first + " count=" + count + " capacity=" + capacity);
    }
  }

  public static void beforeSwap() {
    if(!enabled || !GameLog.tracingMenu()) return;
    GameLog.menuStep("Submitted draws=" + draws + " invalid=" + invalid + " last=" + mesh);
    for(int i = 0; i < 8; i++) {
      final int error = GlNative.glGetError();
      if(error == 0) break;
      GameLog.menuStep("GL error 0x" + Integer.toHexString(error));
    }
  }

  static void endFrame() {
    draws = invalid = 0;
  }
}
