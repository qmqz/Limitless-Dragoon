package legend.game.android;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;
import legend.core.SelfUpdater;

/**
 * Receives status broadcasts from Android's {@link PackageInstaller} when
 * {@link SelfUpdater} commits an APK update session.
 */
public final class ApkInstallReceiver extends BroadcastReceiver {
  public static final String ACTION_INSTALL_RESULT = "legend.game.android.APK_INSTALL_RESULT";

  @Override
  public void onReceive(final Context context, final Intent intent) {
    if(intent == null || !ACTION_INSTALL_RESULT.equals(intent.getAction())) {
      return;
    }

    final int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
    final String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
    final Intent confirmIntent = readConfirmIntent(intent);
    SelfUpdater.onInstallResult(status, message, confirmIntent);
  }

  @SuppressWarnings("deprecation")
  private static Intent readConfirmIntent(final Intent intent) {
    if(Build.VERSION.SDK_INT >= 33) {
      return intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
    }
    return intent.getParcelableExtra(Intent.EXTRA_INTENT);
  }
}
