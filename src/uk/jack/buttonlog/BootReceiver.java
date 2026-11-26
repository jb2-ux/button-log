package uk.jack.buttonlog;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Restarts logging after a reboot or app update, if it was switched on. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(a) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) return;
        if (!ScanService.prefs(c).getBoolean(ScanService.PREF_ENABLED, false)) return;
        try {
            c.startForegroundService(new Intent(c, ScanService.class));
        } catch (RuntimeException ignored) {
            // e.g. permission revoked; user can restart from the app
        }
    }
}
