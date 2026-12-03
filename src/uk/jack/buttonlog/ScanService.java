package uk.jack.buttonlog;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelUuid;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.VibratorManager;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Foreground service: listens for BTHome adverts from the paired button and logs presses. */
public class ScanService extends Service {
    static final String ACTION_UPDATED = "uk.jack.buttonlog.UPDATED";
    static final String EXTRA_LEARN = "learn";
    static final String PREF_ENABLED = "enabled";
    static final String PREF_MAC = "mac";
    static final String PREF_BATTERY = "battery";
    static final String PREF_VIBRATE = "vibrate";
    static final String PREF_LAST_PID = "last_pid";
    static final String PREF_LAST_WALL = "last_wall";

    static final ParcelUuid BTHOME = ParcelUuid.fromString("0000fcd2-0000-1000-8000-00805f9b34fb");
    private static final String CHANNEL = "listening";
    private static final int NOTIF_ID = 1;
    private static final long RESTART_MS = 20 * 60 * 1000L;   // refresh scan before Android's 30 min downgrade
    private static final long DEDUPE_MS = 20 * 1000L;

    static volatile boolean running;
    static volatile boolean learning;
    static volatile String status = "Stopped";

    private Handler handler;
    private BluetoothLeScanner scanner;
    private boolean scanning;
    private long scanStartedMs;
    private String mac;
    private int lastPid = -1;
    private long lastLogElapsed;
    private boolean receiverRegistered;
    private static ScanService instance;
    private String lastBarKey = "";
    private Bitmap iconIn, iconOut;

    /** Minute tick / screen on: keep the status-bar time current and apply midnight cut-offs. */
    private final BroadcastReceiver ticker = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            boolean rolled = Tally.rollover(ScanService.this);
            if (rolled) status = "Auto-out at midnight – double-click to undo if you're still in";
            String key = barKey();
            if (rolled || !key.equals(lastBarKey)) {
                postNotification();
                if (rolled) broadcast();
            } else {
                scheduleBarTick();      // re-align after sleep or a clock change
            }
        }
    };

    /**
     * An in/out press made from the app's own buttons. Goes through exactly the same rules as a
     * Bluetooth press: same state change, buzz, status message and status-bar update.
     */
    static TallyCore.Result appPress(Context c, int code) {
        String event = code == TallyCore.SINGLE ? Tally.EV_APP_IN
                : code == TallyCore.DOUBLE ? Tally.EV_APP_OUT : Tally.EV_APP_END;
        long wall = System.currentTimeMillis();
        TallyCore.Result res = Tally.press(c, wall, code, event, -1);
        if (code == TallyCore.DOUBLE) buzz(c, new long[] { 0, 60, 90, 60 });
        else if (code == TallyCore.LONG) buzz(c, new long[] { 0, 350 });
        else buzz(c, new long[] { 0, 70 });
        String t = new SimpleDateFormat("EEE d MMM HH:mm", Locale.UK).format(new Date(wall));
        status = res.message + "  (" + t + ", app)";
        poke();
        c.sendBroadcast(new Intent(ACTION_UPDATED).setPackage(c.getPackageName()));
        return res;
    }

    private static void buzz(Context c, long[] pattern) {
        if (!prefs(c).getBoolean(PREF_VIBRATE, true)) return;
        try {
            VibratorManager vm = c.getSystemService(VibratorManager.class);
            if (vm != null) vm.getDefaultVibrator().vibrate(VibrationEffect.createWaveform(pattern, -1));
        } catch (RuntimeException ignored) {}
    }

    /** Refreshes the notification from outside the service (e.g. the midnight alarm). */
    static void poke() {
        ScanService s = instance;
        if (s != null && running) s.postNotification();
    }

    private String barKey() {
        TallyCore.State ts = Tally.state(this);
        return ts.state + "|" + TallyCore.barText(ts, System.currentTimeMillis()) + "|" + learning;
    }

    private void postNotification() {
        if (!running) return;
        try {
            getSystemService(NotificationManager.class).notify(NOTIF_ID, buildNotification());
        } catch (RuntimeException ignored) {}
        scheduleBarTick();
    }

    /** Fires exactly when the displayed minute count changes, rather than on the wall-clock minute. */
    private final Runnable barTick = new Runnable() {
        @Override public void run() {
            Tally.rollover(ScanService.this);
            postNotification();
        }
    };

    private void scheduleBarTick() {
        handler.removeCallbacks(barTick);
        if (!running) return;
        TallyCore.State ts = Tally.state(this);
        if (!ts.display) return;
        long now = System.currentTimeMillis();
        boolean in = TallyCore.IN.equals(ts.state);
        long sinceMs = now - (in ? ts.inSince : ts.outSince);
        if (sinceMs < 0) sinceMs = 0;
        long shownSecs = in ? TallyCore.shiftSoFar(ts, now) : sinceMs / 1000;
        long delay = (60 - shownSecs % 60) * 1000 - sinceMs % 1000 + 40;
        handler.postDelayed(barTick, Math.max(delay, 250));
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("prefs", MODE_PRIVATE);
    }

    private final Runnable periodicRestart = new Runnable() {
        @Override public void run() {
            restartScan();
            handler.postDelayed(this, RESTART_MS);
        }
    };

    private final Runnable retry = new Runnable() {
        @Override public void run() { startScan(); }
    };

    private final BroadcastReceiver btState = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            int s = i.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1);
            if (s == BluetoothAdapter.STATE_ON) {
                startScan();
            } else if (s == BluetoothAdapter.STATE_OFF || s == BluetoothAdapter.STATE_TURNING_OFF) {
                scanning = false;
                scanner = null;
                setStatus("Bluetooth is off – waiting for it to come back on");
            }
        }
    };

    private final ScanCallback callback = new ScanCallback() {
        @Override public void onScanResult(int type, ScanResult r) { handle(r); }

        @Override public void onBatchScanResults(List<ScanResult> rs) {
            for (ScanResult r : rs) handle(r);
        }

        @Override public void onScanFailed(int code) {
            scanning = false;
            setStatus("Scan failed (code " + code + "), retrying…");
            handler.removeCallbacks(retry);
            handler.postDelayed(retry, 10000);
        }
    };

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Listening for button", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
        registerReceiver(btState, new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), Context.RECEIVER_NOT_EXPORTED);
        IntentFilter tf = new IntentFilter(Intent.ACTION_TIME_TICK);
        tf.addAction(Intent.ACTION_SCREEN_ON);
        tf.addAction(Intent.ACTION_TIME_CHANGED);
        tf.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(ticker, tf, Context.RECEIVER_NOT_EXPORTED);
        receiverRegistered = true;
        instance = this;
        SharedPreferences p = prefs(this);
        lastPid = p.getInt(PREF_LAST_PID, -1);
        // Only trust the persisted packet id if it's recent
        if (System.currentTimeMillis() - p.getLong(PREF_LAST_WALL, 0) < DEDUPE_MS) {
            lastLogElapsed = SystemClock.elapsedRealtime();
        } else {
            lastPid = -1;
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            startForeground(NOTIF_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        } catch (RuntimeException e) {
            status = "Couldn't start: " + e.getClass().getSimpleName() + " – check Nearby devices permission";
            broadcast();
            stopSelf();
            return START_NOT_STICKY;
        }
        mac = prefs(this).getString(PREF_MAC, null);
        boolean learnRequested = intent != null && intent.getBooleanExtra(EXTRA_LEARN, false);
        learning = learnRequested || mac == null;
        running = true;
        Tally.rollover(this);
        stopScan();
        startScan();
        handler.removeCallbacks(periodicRestart);
        handler.postDelayed(periodicRestart, RESTART_MS);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        learning = false;
        handler.removeCallbacksAndMessages(null);
        stopScan();
        if (receiverRegistered) {
            try { unregisterReceiver(btState); } catch (RuntimeException ignored) {}
            try { unregisterReceiver(ticker); } catch (RuntimeException ignored) {}
        }
        status = "Stopped";
        if (instance == this) instance = null;
        broadcast();
        super.onDestroy();
    }

    private void startScan() {
        if (scanning) return;
        BluetoothManager bm = getSystemService(BluetoothManager.class);
        BluetoothAdapter a = bm == null ? null : bm.getAdapter();
        if (a == null || !a.isEnabled()) {
            setStatus("Bluetooth is off – waiting for it to come back on");
            return;
        }
        scanner = a.getBluetoothLeScanner();
        if (scanner == null) {
            setStatus("Bluetooth not ready, retrying…");
            handler.removeCallbacks(retry);
            handler.postDelayed(retry, 5000);
            return;
        }
        // Filter on BTHome v2 service data (version bits 0b010 in the first byte).
        // Matching the button's MAC is done in software so random-static addresses work.
        List<ScanFilter> filters = new ArrayList<ScanFilter>();
        filters.add(new ScanFilter.Builder()
                .setServiceData(BTHOME, new byte[] { 0x40 }, new byte[] { (byte) 0xE0 })
                .build());
        ScanSettings settings = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
                .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
                .setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
                .setReportDelay(0)
                .build();
        try {
            scanner.startScan(filters, settings, callback);
            scanning = true;
            scanStartedMs = SystemClock.elapsedRealtime();
            if (learning) setStatus("Pairing – press your button now");
            else setStatus(listeningText());
        } catch (SecurityException e) {
            setStatus("Nearby devices permission is missing – open the app");
        } catch (RuntimeException e) {
            setStatus("Couldn't start scan, retrying…");
            handler.removeCallbacks(retry);
            handler.postDelayed(retry, 10000);
        }
    }

    private void stopScan() {
        if (scanner != null && scanning) {
            try { scanner.stopScan(callback); } catch (RuntimeException ignored) {}
        }
        scanning = false;
    }

    private void restartScan() {
        stopScan();
        startScan();
    }

    private void handle(ScanResult r) {
        if (scanning && SystemClock.elapsedRealtime() - scanStartedMs > RESTART_MS + 60000) {
            // Handler may have been delayed by doze; refresh the scan on the next tick.
            handler.post(new Runnable() { @Override public void run() { restartScan(); } });
        }
        ScanRecord rec = r.getScanRecord();
        if (rec == null) return;
        BtHome.Packet p = BtHome.parse(rec.getServiceData(BTHOME));
        if (p == null) return;
        String addr = r.getDevice().getAddress();

        if (learning) {
            if (p.encrypted) {
                setStatus("Found a button with encryption on. Turn encryption off in its settings, then pair again.");
                return;
            }
            if (p.button > 0) {
                mac = addr;
                learning = false;
                lastPid = p.packetId;
                lastLogElapsed = SystemClock.elapsedRealtime();
                SharedPreferences.Editor e = prefs(this).edit().putString(PREF_MAC, mac);
                if (p.battery >= 0) e.putInt(PREF_BATTERY, p.battery);
                e.apply();
                vibrate(new long[] { 0, 60, 80, 60 });
                setStatus("Paired with " + mac + ". " + listeningText());
            }
            return;
        }

        if (mac == null || !addr.equalsIgnoreCase(mac)) return;
        if (p.encrypted) {
            setStatus("Button is sending encrypted data – turn encryption off in its settings");
            return;
        }
        if (p.battery >= 0 && prefs(this).getInt(PREF_BATTERY, -1) != p.battery) {
            prefs(this).edit().putInt(PREF_BATTERY, p.battery).apply();
        }
        if (p.button <= 0) return;

        long now = SystemClock.elapsedRealtime();
        if (p.packetId >= 0) {
            if (p.packetId == lastPid && now - lastLogElapsed < DEDUPE_MS) return;
        } else if (now - lastLogElapsed < 1500) {
            return;
        }
        lastPid = p.packetId;
        lastLogElapsed = now;
        long wall = System.currentTimeMillis();
        prefs(this).edit().putInt(PREF_LAST_PID, lastPid).putLong(PREF_LAST_WALL, wall).apply();

        String event = BtHome.eventName(p.button);
        TallyCore.Result res = Tally.press(this, wall, p.button, event, p.battery);
        if (p.button == TallyCore.DOUBLE) vibrate(new long[] { 0, 60, 90, 60 });   // out: double buzz
        else if (p.button == TallyCore.LONG) vibrate(new long[] { 0, 350 });       // shift ended: long buzz
        else vibrate(new long[] { 0, 70 });                                        // in / other: single buzz
        String t = new SimpleDateFormat("EEE d MMM HH:mm", Locale.UK).format(new Date(wall));
        setStatus(res.message + "  (" + t + ")");
    }

    private String listeningText() {
        return "Listening for button presses";
    }

    private void vibrate(long[] pattern) {
        if (!prefs(this).getBoolean(PREF_VIBRATE, true)) return;
        try {
            VibratorManager vm = getSystemService(VibratorManager.class);
            if (vm != null) vm.getDefaultVibrator().vibrate(VibrationEffect.createWaveform(pattern, -1));
        } catch (RuntimeException ignored) {}
    }

    private void setStatus(String s) {
        status = s;
        postNotification();
        broadcast();
    }

    private void broadcast() {
        sendBroadcast(new Intent(ACTION_UPDATED).setPackage(getPackageName()));
    }

    private Notification buildNotification() {
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        long now = System.currentTimeMillis();
        TallyCore.State ts = Tally.state(this);
        String bar = learning ? null : TallyCore.barText(ts, now);
        lastBarKey = ts.state + "|" + bar + "|" + learning;

        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);

        if (bar == null) {
            b.setSmallIcon(R.drawable.ic_notify)
                    .setContentTitle(learning ? "Pairing button" : "Button Log")
                    .setContentText(status)
                    .setStyle(new Notification.BigTextStyle().bigText(status));
            return b.build();
        }

        boolean in = TallyCore.IN.equals(ts.state);
        String title, text;
        if (in) {
            long[] day = Tally.totals(this).get(TallyCore.date(ts.inSince));
            long dayTotal = (day == null ? 0 : day[0]) + (now - ts.inSince) / 1000;
            title = "IN  " + bar + (ts.shiftNo > 1 ? "  (shift " + ts.shiftNo + ", overtime)" : "");
            text = "In since " + TallyCore.clockHm(ts.inSince) + " · day total " + TallyCore.hm(dayTotal);
        } else {
            title = "OUT for " + bar;
            text = "Out since " + TallyCore.clockHm(ts.outSince) + " · shift so far " + TallyCore.hm(ts.shiftSecs)
                    + " · hold button to end shift";
        }
        b.setSmallIcon(Icon.createWithBitmap(textIcon(in)))
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text + "\n" + status));
        if (Build.VERSION.SDK_INT >= 36) {
            // Android 16 Live Update: shows the time as a chip in the status bar
            b.setShortCriticalText(bar);
            Bundle extras = new Bundle();
            extras.putBoolean("android.requestPromotedOngoing", true);
            b.addExtras(extras);
        }
        return b.build();
    }

    /** Status-bar icon spelling IN or OUT. */
    private Bitmap textIcon(boolean in) {
        Bitmap cached = in ? iconIn : iconOut;
        if (cached != null) return cached;
        int size = 96;
        Bitmap bm = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bm);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        p.setTextAlign(Paint.Align.CENTER);
        String t = in ? "IN" : "OUT";
        p.setTextSize(64);
        float w = p.measureText(t);
        if (w > size - 4) p.setTextSize(64 * (size - 4) / w);
        Paint.FontMetrics fm = p.getFontMetrics();
        cv.drawText(t, size / 2f, size / 2f - (fm.ascent + fm.descent) / 2f, p);
        if (in) iconIn = bm; else iconOut = bm;
        return bm;
    }
}
