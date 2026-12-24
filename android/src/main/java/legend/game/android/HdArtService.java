package legend.game.android;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;

/** Keeps the HD art download going with the screen off or the app in the background. */
public final class HdArtService extends Service {
  private static final String TAG = "SC-HdArt";
  private static final String CHANNEL = "hd_art";
  private static final String EXTRA_METERED = "metered";
  private static final int NOTE_PROGRESS = 1;
  private static final int NOTE_RESULT = 2;

  private static HdArtDownload.Source source;
  /** UI thread only, like the message. */
  private static HdArtDownload download;
  private static String message = "";

  private final Handler handler = new Handler(Looper.getMainLooper());
  private PowerManager.WakeLock wakeLock;
  private boolean meteredAllowed;
  private String shown = "";

  private final Runnable tick = new Runnable() {
    @Override
    public void run() {
      if(!HdArtService.this.meteredAllowed && onMobileData(HdArtService.this)) {
        HdArtService.this.stop("Paused because you're on mobile data now.");
        return;
      }
      HdArtService.this.showProgress();
      HdArtService.this.handler.postDelayed(this, 2000);
    }
  };

  /** What to download. Debuggable builds can replace it with a file for testing. */
  public static synchronized HdArtDownload.Source source() {
    if(source == null) {
      final Context context = AndroidEnv.context();
      final File override = new File(context.getFilesDir(), "hd_art.txt");
      final boolean debuggable = (context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
      final int id = context.getResources().getIdentifier("hd_art", "raw", context.getPackageName());
      try(final InputStream in = debuggable && override.isFile() ? Files.newInputStream(override.toPath()) : context.getResources().openRawResource(id)) {
        source = HdArtDownload.Source.parse(new String(JdkCompat.readAllBytes(in), StandardCharsets.UTF_8));
      } catch(final IOException e) {
        throw new RuntimeException("Failed to read the HD art list", e);
      }
    }
    return source;
  }

  /** Whether the folder the game reads holds all of the HD art. */
  public static boolean installed() {
    return source().installedIn(AndroidEnv.hdPackDir().getParentFile());
  }

  /** The running download, or null. */
  public static HdArtDownload download() {
    return download;
  }

  /** Why the last download stopped, empty if there's nothing to say. */
  public static String message() {
    return message;
  }

  public static boolean onMobileData(final Context context) {
    final ConnectivityManager network = context.getSystemService(ConnectivityManager.class);
    return network.getActiveNetwork() != null && network.isActiveNetworkMetered();
  }

  public static void start(final Context context, final boolean meteredAllowed) {
    message = "";
    // If the app is closed before the download is done, it opens on the setup screen again
    AndroidEnv.setHdArtOffered(false);
    try {
      context.startForegroundService(new Intent(context, HdArtService.class).putExtra(EXTRA_METERED, meteredAllowed));
    } catch(final IllegalStateException e) {
      Log.w(TAG, "Couldn't start the download", e);
      message = "The download couldn't start. Please try again.";
    }
  }

  /** Removes the "HD art is ready" note, which would open this screen over the game. */
  static void clearResult(final Context context) {
    context.getSystemService(NotificationManager.class).cancel(NOTE_RESULT);
  }

  static String gb(final long bytes) {
    return String.format(Locale.US, "%.1f", bytes / 1_073_741_824.0);
  }

  static String progress(final long done) {
    return gb(done) + " of " + gb(source().total()) + " GB";
  }

  @Override
  public void onCreate() {
    super.onCreate();
    AndroidEnv.init(this);
    this.getSystemService(NotificationManager.class).createNotificationChannel(
      new NotificationChannel(CHANNEL, "HD art download", NotificationManager.IMPORTANCE_LOW));
  }

  @Override
  public int onStartCommand(final Intent intent, final int flags, final int startId) {
    final Notification note = this.note("Downloading HD art", "Starting...", true);
    try {
      if(Build.VERSION.SDK_INT >= 29) {
        this.startForeground(NOTE_PROGRESS, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
      } else {
        this.startForeground(NOTE_PROGRESS, note);
      }
    } catch(final IllegalStateException e) {
      // Android 15 allows only so many hours a day
      Log.w(TAG, "Not allowed to download in the background", e);
      message = "Android doesn't allow the download right now. Please try again later.";
      this.stopSelf();
      return START_NOT_STICKY;
    }

    if(download != null) {
      return START_NOT_STICKY;
    }

    this.meteredAllowed = intent != null && intent.getBooleanExtra(EXTRA_METERED, false);
    clearResult(this);
    this.wakeLock = this.getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LimitlessDragoon:hd-art");
    this.wakeLock.acquire(24 * 60 * 60 * 1000L);

    final HdArtDownload job = new HdArtDownload(source(), this.getFilesDir());
    download = job;
    new Thread(() -> {
      HdArtDownload.Result result;
      try {
        result = job.run();
      } catch(final RuntimeException e) {
        Log.e(TAG, "Download failed", e);
        result = HdArtDownload.Result.NO_CONNECTION;
      }
      Log.i(TAG, "Download ended: " + result + " at " + job.done(), job.error());
      final HdArtDownload.Result ended = result;
      this.handler.post(() -> this.finished(ended));
    }, "hd-art").start();
    this.handler.post(this.tick);
    return START_NOT_STICKY;
  }

  private void stop(final String why) {
    message = why;
    if(download != null) {
      download.pause();
    }
  }

  private void finished(final HdArtDownload.Result result) {
    message = switch(result) {
      case DONE -> "";
      case PAUSED -> message;
      case NO_CONNECTION -> "The connection was lost. Check your internet, then tap Continue.";
      case NOT_AVAILABLE -> "The HD art isn't available right now. Please try again later.";
      case DAMAGED -> "Part of the download arrived damaged. Tap Continue to try again.";
      case NO_SPACE -> "The art couldn't be saved. Free up some space, then tap Continue.";
    };
    this.end();
    if(result == HdArtDownload.Result.DONE) {
      this.showResult("HD art is ready", "Enjoy the game!");
    } else if(!message.isEmpty()) {
      this.showResult("HD art download paused", message);
    }
    this.stopSelf();
  }

  private void end() {
    download = null;
    this.handler.removeCallbacks(this.tick);
    if(this.wakeLock != null && this.wakeLock.isHeld()) {
      this.wakeLock.release();
    }
    this.stopForeground(STOP_FOREGROUND_REMOVE);
  }

  private void showProgress() {
    if(download == null) {
      return;
    }
    final String text = download.waiting() ? "Connection lost. Trying again..." : progress(download.done());
    if(!text.equals(this.shown)) {
      this.shown = text;
      this.getSystemService(NotificationManager.class).notify(NOTE_PROGRESS, this.note("Downloading HD art", text, true));
    }
  }

  private void showResult(final String title, final String text) {
    this.getSystemService(NotificationManager.class).notify(NOTE_RESULT, this.note(title, text, false));
  }

  private Notification note(final String title, final String text, final boolean running) {
    final Intent open = new Intent(MainActivity.ACTION_SETUP).setClass(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    final Notification.Builder note = new Notification.Builder(this, CHANNEL)
      .setSmallIcon(running ? android.R.drawable.stat_sys_download : android.R.drawable.stat_sys_download_done)
      .setContentTitle(title)
      .setContentText(text)
      .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
      .setOngoing(running)
      .setAutoCancel(!running);
    if(running && download != null) {
      note.setProgress(1000, (int)(download.done() * 1000 / source().total()), false);
    }
    return note.build();
  }

  /** Android 15+: the daily hours for downloads are used up. The service has seconds to stop. */
  @Override
  public void onTimeout(final int startId, final int type) {
    this.stop("Android paused the download. Tap Continue to go on.");
    this.handler.removeCallbacks(this.tick);
    if(this.wakeLock != null && this.wakeLock.isHeld()) {
      this.wakeLock.release();
    }
    this.stopForeground(STOP_FOREGROUND_REMOVE);
    this.stopSelf();
  }

  @Override
  public void onDestroy() {
    if(download != null) {
      download.pause();
    }
    this.handler.removeCallbacks(this.tick);
    if(this.wakeLock != null && this.wakeLock.isHeld()) {
      this.wakeLock.release();
    }
    super.onDestroy();
  }

  @Override
  public IBinder onBind(final Intent intent) {
    return null;
  }
}
