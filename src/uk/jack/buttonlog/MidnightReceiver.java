package uk.jack.buttonlog;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Fires just after midnight while IN, to apply the automatic cut-off. */
public class MidnightReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        if (Tally.rollover(c)) {
            ScanService.status = "Auto-out at midnight – double-click to undo if you're still in";
            ScanService.poke();
            c.sendBroadcast(new Intent(ScanService.ACTION_UPDATED).setPackage(c.getPackageName()));
        }
    }
}
