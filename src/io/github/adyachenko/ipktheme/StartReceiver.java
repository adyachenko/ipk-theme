package io.github.adyachenko.ipktheme;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Head unit start and the midnight alarm: writes the saved choice again. The head unit reboots on every
 * ignition, and the cluster need not keep what it was told last time.
 */
public final class StartReceiver extends BroadcastReceiver {
    private static final String TAG = "IpkTheme";
    /** After boot the car service and the MCU link come up a little later than BOOT_COMPLETED. */
    private static final long BOOT_DELAY_MS = 15_000;

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        final boolean boot = Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction());
        if (boot && !Prefs.restore(app) && !Prefs.auto(app)) {
            return;
        }
        if (!boot && !Applier.ACTION_DAILY.equals(intent.getAction())) {
            return;
        }
        final PendingResult result = goAsync();
        new Thread(() -> {
            try {
                if (boot) {
                    Thread.sleep(BOOT_DELAY_MS);
                }
                String err = Applier.apply(app);
                Log.i(TAG, (boot ? "boot" : "daily") + ": "
                        + Cluster.wallpaperName(Prefs.shown(app)) + (err == null ? "" : ", error: " + err));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                result.finish();
            }
        }, "ipk-theme-start").start();
    }
}
