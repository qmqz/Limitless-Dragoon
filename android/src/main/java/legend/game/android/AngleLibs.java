package legend.game.android;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Extracts the bundled ANGLE libraries (GLES-over-Vulkan) from
 * assets/angle/&lt;abi&gt;/ into the app-private files dir so they can be
 * dlopen'd by absolute path. Assets are used rather than jniLibs so the
 * libEGL_angle.so/libGLESv2_angle.so names can't shadow the system libraries
 * during soname resolution.
 */
public final class AngleLibs {
  private static final String TAG = "AngleLibs";
  private static final String[] LIBS = {"libEGL_angle.so", "libGLESv2_angle.so"};

  private AngleLibs() { }

  /**
   * Extracted ANGLE dir, or null when the APK was built without ANGLE
   * (e.g. a build machine with no angleLibsDir). Re-extracts whenever the
   * app version changes or a lib goes missing.
   */
  public static synchronized File dir() {
    final Context context = AndroidEnv.context();
    final String abi = abi();
    if(abi == null) {
      return null;
    }

    final File dir = new File(context.getFilesDir(), "angle/" + abi);
    final File stamp = new File(dir, ".version");
    final String version = versionStamp(context);
    if(stamp.isFile() && version.equals(readStamp(stamp)) && allLibsPresent(dir)) {
      return dir;
    }

    // A repair can start with a current stamp and one missing library.
    // Leave the cache invalid until both replacements are complete.
    if(stamp.exists() && !stamp.delete()) {
      return null;
    }
    for(final String lib : LIBS) {
      final File out = new File(dir, lib);
      final File pending = new File(dir, lib + ".tmp");
      try(final InputStream in = context.getAssets().open("angle/" + abi + "/" + lib)) {
        if(!dir.isDirectory() && !dir.mkdirs()) {
          return null;
        }
        if(pending.exists() && !pending.delete()) {
          return null;
        }
        // Never truncate a library that may still be mapped by the renderer.
        try(final FileOutputStream fos = new FileOutputStream(pending)) {
          if(in.transferTo(fos) == 0) {
            throw new IOException("Empty ANGLE library " + lib);
          }
        }
        if(!pending.setExecutable(true, true) || !pending.setReadOnly() || !pending.renameTo(out)) {
          throw new IOException("Cannot install " + lib);
        }
      } catch(final IOException e) {
        if(pending.exists()) {
          //noinspection ResultOfMethodCallIgnored
          pending.delete();
        }
        Log.i(TAG, "ANGLE unavailable for " + abi + ": " + e.getMessage());
        return null;
      }
    }

    try(final FileOutputStream fos = new FileOutputStream(stamp)) {
      fos.write(version.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    } catch(final IOException e) {
      return null;
    }
    Log.i(TAG, "ANGLE libs ready in " + dir);
    return dir;
  }

  private static boolean allLibsPresent(final File dir) {
    for(final String lib : LIBS) {
      final File file = new File(dir, lib);
      if(!file.isFile() || file.length() == 0) {
        return false;
      }
    }
    return true;
  }

  private static String abi() {
    for(final String abi : Build.SUPPORTED_ABIS) {
      if("arm64-v8a".equals(abi) || "x86_64".equals(abi)) {
        return abi;
      }
    }
    return null;
  }

  private static String versionStamp(final Context context) {
    try {
      final android.content.pm.PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
      final long code = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
      return code + "-" + info.lastUpdateTime;
    } catch(final PackageManager.NameNotFoundException e) {
      return "0-0";
    }
  }

  private static String readStamp(final File stamp) {
    try {
      return new String(java.nio.file.Files.readAllBytes(stamp.toPath()), java.nio.charset.StandardCharsets.UTF_8).trim();
    } catch(final IOException e) {
      return "";
    }
  }
}
