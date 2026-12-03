package uk.jack.buttonlog;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.graphics.drawable.StateListDrawable;
import android.widget.DatePicker;
import android.widget.TimePicker;
import android.app.NotificationManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

public class MainActivity extends Activity {
    private static final int REQ_START = 1;
    private static final int REQ_PAIR = 2;
    private static final int SHOW_MAX = 300;
    private static final String[] TAB_NAMES = { "STAT", "LOG", "DATA", "SYS" };

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable second = new Runnable() {
        @Override public void run() {
            tick();
            handler.postDelayed(this, 1000);
        }
    };
    private boolean receiverOn;

    private TreeMap<String, long[]> totals = new TreeMap<String, long[]>();
    private History hist = new History();

    private final TextView[] tabs = new TextView[TAB_NAMES.length];
    private final View[] pages = new View[TAB_NAMES.length];

    private TextView inBtn, outBtn, endBtn;
    private TextView stateView, sinceView, timerView, timerLabel, noticeView;
    private TextView vShift, vShiftLabel, vToday, vFirst, vLast, vSessions;
    private Ui.Timeline timeline;
    private TextView logCount;
    private LinearLayout logList;
    private LinearLayout dataList;
    private TextView weekView;
    private TextView sysStatus, toggleBtn, pairBtn, batteryBtn, liveBtn, vibBtn;
    private TextView fBtn, fScan, fState;

    private final BroadcastReceiver updates = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { refresh(); }
    };

    // ---------------------------------------------------------------- layout

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        installCrashLogger();
        SharedPreferences gp = ScanService.prefs(this);
        if (gp.getBoolean("ui_starting", false)) {
            // the screen failed to open last time: fall back to the default skin
            gp.edit().putString(Ui.PREF_SKIN, "pip").commit();
            safeMode = true;
        }
        gp.edit().putBoolean("ui_starting", true).commit();
        Ui.init(this);
        getWindow().setStatusBarColor(Ui.VOID);
        getWindow().setNavigationBarColor(Ui.VOID);

        Ui.Crt root = new Ui.Crt(this);
        root.setFitsSystemWindows(true);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), Ui.dp(10));
        root.addView(col, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        col.addView(Ui.label(this, Ui.skin.header + " // V" + BuildInfo.version(this)));

        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < TAB_NAMES.length; i++) {
            final int idx = i;
            TextView t = new TextView(this);
            t.setText(TAB_NAMES[i]);
            t.setTypeface(Ui.display);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, Ui.dsp(26));
            t.setGravity(Gravity.CENTER);
            t.setIncludeFontPadding(false);
            t.setPadding(0, Ui.dp(6), 0, Ui.dp(6));
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { selectTab(idx); }
            });
            tabs[i] = t;
            tabRow.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        col.addView(tabRow, Ui.block(6));
        View rule = new View(this);
        rule.setBackgroundColor(Ui.PHOS);
        col.addView(rule, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(2)));

        FrameLayout content = new FrameLayout(this);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        clp.topMargin = Ui.dp(10);
        col.addView(content, clp);

        pages[0] = buildStat();
        pages[1] = buildLog();
        pages[2] = buildData();
        pages[3] = buildSys();
        for (View p : pages) content.addView(p, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // footer
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        fBtn = footerCell(footer, false);
        fScan = footerCell(footer, true);
        fState = footerCell(footer, true);
        col.addView(footer, Ui.block(10));

        setContentView(root);
        // Must come after setContentView: before the window's decor exists this throws on Android 16.
        try {
            int lightBars = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            android.view.WindowInsetsController wic = getWindow().getDecorView().getWindowInsetsController();
            if (wic != null) wic.setSystemBarsAppearance(Ui.skin.light ? lightBars : 0, lightBars);
        } catch (RuntimeException ignored) {
        }
        selectTab(b != null ? b.getInt("tab", 0) : 0);
    }

    private TextView footerCell(LinearLayout row, boolean gap) {
        TextView t = new TextView(this);
        t.setTypeface(Ui.display);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, Ui.dsp(20));
        t.setTextColor(Ui.PHOS);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        t.setBackgroundColor(Ui.PANEL2);
        t.setPadding(Ui.dp(4), Ui.dp(7), Ui.dp(4), Ui.dp(7));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        if (gap) lp.leftMargin = Ui.dp(4);
        row.addView(t, lp);
        return t;
    }

    private ScrollView page(LinearLayout inner) {
        inner.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(inner);
        return sv;
    }

    private View buildStat() {
        LinearLayout p = new LinearLayout(this);

        LinearLayout hero = Ui.panel(this);
        hero.addView(Ui.label(this, "STATUS"));
        stateView = Ui.readout(this, 104);
        hero.addView(stateView);
        sinceView = Ui.body(this, 13, Ui.INK);
        hero.addView(sinceView);
        timerView = Ui.readout(this, 64);
        hero.addView(timerView, Ui.block(10));
        timerLabel = Ui.label(this, "");
        hero.addView(timerLabel);
        // hero panel on the left, IN / OUT / END SHIFT buttons on the right
        LinearLayout heroRow = new LinearLayout(this);
        heroRow.setOrientation(LinearLayout.HORIZONTAL);
        heroRow.addView(hero, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        LinearLayout pad = new LinearLayout(this);
        pad.setOrientation(LinearLayout.VERTICAL);
        inBtn = pressButton("IN", TallyCore.SINGLE);
        outBtn = pressButton("OUT", TallyCore.DOUBLE);
        endBtn = pressButton("END\nSHIFT", TallyCore.LONG);
        pad.addView(inBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout.LayoutParams mid = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        mid.topMargin = Ui.dp(8);
        mid.bottomMargin = Ui.dp(8);
        pad.addView(outBtn, mid);
        pad.addView(endBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout.LayoutParams padLp = new LinearLayout.LayoutParams(Ui.dp(108), LinearLayout.LayoutParams.MATCH_PARENT);
        padLp.leftMargin = Ui.dp(10);
        heroRow.addView(pad, padLp);
        p.addView(heroRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout day = Ui.panel(this);
        day.addView(Ui.label(this, "TODAY 00:00 - 24:00"));
        timeline = new Ui.Timeline(this);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(30));
        tlp.topMargin = Ui.dp(8);
        day.addView(timeline, tlp);
        LinearLayout axis = new LinearLayout(this);
        String[] marks = { "00", "06", "12", "18", "24" };
        for (int i = 0; i < marks.length; i++) {
            TextView m = Ui.label(this, marks[i]);
            m.setLetterSpacing(0f);
            m.setGravity(i == 0 ? Gravity.LEFT : i == marks.length - 1 ? Gravity.RIGHT : Gravity.CENTER);
            axis.addView(m, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT,
                    i == 0 || i == marks.length - 1 ? 0.5f : 1f));
        }
        day.addView(axis, Ui.block(3));
        p.addView(day, Ui.block(10));

        LinearLayout stats = Ui.panel(this);
        vShift = Ui.statRow(stats, "SHIFT TOTAL");
        vShiftLabel = (TextView) ((LinearLayout) vShift.getParent()).getChildAt(0);
        vToday = Ui.statRow(stats, "TODAY TOTAL");
        vFirst = Ui.statRow(stats, "FIRST IN");
        vLast = Ui.statRow(stats, "LAST OUT");
        vSessions = Ui.statRow(stats, "SESSIONS");
        p.addView(stats, Ui.block(10));

        noticeView = Ui.body(this, 13, Ui.AMBER);
        noticeView.setBackground(Ui.box(Ui.PANEL, Ui.AMBER));
        noticeView.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
        p.addView(noticeView, Ui.block(10));

        TextView key = Ui.label(this, "BUTTON: 1x = IN    2x = OUT    HOLD = END SHIFT");
        key.setLetterSpacing(0.04f);
        key.setGravity(Gravity.CENTER);
        p.addView(key, Ui.block(12));
        return page(p);
    }

    private View buildLog() {
        LinearLayout p = new LinearLayout(this);
        p.addView(Ui.button(this, "+ ADD CLOCKING", new View.OnClickListener() {
            @Override public void onClick(View v) { addClocking(); }
        }));
        logCount = Ui.label(this, "");
        p.addView(logCount, Ui.block(12));
        logList = new LinearLayout(this);
        logList.setOrientation(LinearLayout.VERTICAL);
        p.addView(logList, Ui.block(4));
        return page(p);
    }

    private View buildData() {
        LinearLayout p = new LinearLayout(this);
        LinearLayout wk = Ui.panel(this);
        wk.addView(Ui.label(this, "THIS WEEK (MON - SUN)"));
        weekView = Ui.readout(this, 52);
        wk.addView(weekView);
        p.addView(wk);
        p.addView(Ui.label(this, "DAILY RECORD"), Ui.block(14));
        dataList = new LinearLayout(this);
        dataList.setOrientation(LinearLayout.VERTICAL);
        p.addView(dataList, Ui.block(2));
        p.addView(Ui.button(this, "EXPORT ALL", new View.OnClickListener() {
            @Override public void onClick(View v) { share(); }
        }), Ui.block(14));
        return page(p);
    }

    private View buildSys() {
        LinearLayout p = new LinearLayout(this);
        LinearLayout st = Ui.panel(this);
        st.addView(Ui.label(this, "RECEIVER"));
        sysStatus = Ui.monoText(this, 13, Ui.INK);
        sysStatus.setLineSpacing(Ui.dp(2), 1f);
        st.addView(sysStatus, Ui.block(4));
        p.addView(st);

        toggleBtn = Ui.button(this, "START", new View.OnClickListener() {
            @Override public void onClick(View v) { onToggle(); }
        });
        p.addView(toggleBtn, Ui.block(10));
        pairBtn = Ui.button(this, "PAIR BUTTON", new View.OnClickListener() {
            @Override public void onClick(View v) { withPermissions(REQ_PAIR); }
        });
        p.addView(pairBtn, Ui.block(8));
        liveBtn = Ui.button(this, "ALLOW TOP-BAR DISPLAY (LIVE UPDATES)", new View.OnClickListener() {
            @Override public void onClick(View v) { openLiveSettings(); }
        });
        p.addView(liveBtn, Ui.block(8));
        batteryBtn = Ui.button(this, "ALLOW RUNNING IN BACKGROUND", new View.OnClickListener() {
            @Override public void onClick(View v) { askBatteryExemption(); }
        });
        p.addView(batteryBtn, Ui.block(8));
        p.addView(Ui.button(this, "SKIN: " + Ui.skin.name.toUpperCase(Locale.UK), new View.OnClickListener() {
            @Override public void onClick(View v) { pickSkin(); }
        }), Ui.block(8));
        vibBtn = Ui.button(this, "", new View.OnClickListener() {
            @Override public void onClick(View v) {
                SharedPreferences pr = ScanService.prefs(MainActivity.this);
                pr.edit().putBoolean(ScanService.PREF_VIBRATE, !pr.getBoolean(ScanService.PREF_VIBRATE, true)).apply();
                refresh();
            }
        });
        p.addView(vibBtn, Ui.block(8));
        p.addView(Ui.button(this, "EXPORT ALL", new View.OnClickListener() {
            @Override public void onClick(View v) { share(); }
        }), Ui.block(8));
        if (crashFile(this).exists()) {
            p.addView(Ui.button(this, "SEND CRASH REPORT", new View.OnClickListener() {
                @Override public void onClick(View v) { shareCrash(); }
            }), Ui.block(8));
        }
        p.addView(Ui.button(this, "CLEAR LOG", new View.OnClickListener() {
            @Override public void onClick(View v) { confirmClear(); }
        }), Ui.block(8));
        return page(p);
    }

    private int currentTab;
    private boolean safeMode;

    static java.io.File crashFile(Context c) {
        return new java.io.File(c.getFilesDir(), "last_crash.txt");
    }

    /** Writes any crash's stack trace to a file so it can be shared from SYS. */
    private void installCrashLogger() {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        if (prev instanceof CrashLogger) return;
        Thread.setDefaultUncaughtExceptionHandler(new CrashLogger(getApplicationContext(), prev));
    }

    static final class CrashLogger implements Thread.UncaughtExceptionHandler {
        private final Context app;
        private final Thread.UncaughtExceptionHandler prev;
        CrashLogger(Context app, Thread.UncaughtExceptionHandler prev) { this.app = app; this.prev = prev; }

        @Override public void uncaughtException(Thread t, Throwable e) {
            try {
                java.io.StringWriter sw = new java.io.StringWriter();
                java.io.PrintWriter pw = new java.io.PrintWriter(sw);
                pw.println("Button Log " + BuildInfo.version(app) + " – " + new java.util.Date());
                pw.println("Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + "), " + Build.MODEL);
                pw.println();
                e.printStackTrace(pw);
                pw.flush();
                java.io.FileWriter w = new java.io.FileWriter(crashFile(app), false);
                w.write(sw.toString());
                w.close();
            } catch (Throwable ignored) {
            }
            if (prev != null) prev.uncaughtException(t, e);
        }
    }

    private void shareCrash() {
        java.util.List<String> lines = LogStore.readLines(crashFile(this));
        StringBuilder b = new StringBuilder();
        for (String l : lines) b.append(l).append('\n');
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "Button Log crash report");
        send.putExtra(Intent.EXTRA_TEXT, b.toString());
        startActivity(Intent.createChooser(send, "Send crash report"));
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", currentTab);
    }

    /** On-screen equivalent of a button press: single = IN, double = OUT, long = END SHIFT. */
    private TextView pressButton(String label, final int code) {
        TextView b = Ui.button(this, label, new View.OnClickListener() {
            @Override public void onClick(View v) {
                ScanService.appPress(MainActivity.this, code);
                refresh();
            }
        });
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, Ui.dsp(30) * (Ui.skin.displayScale < 1f ? 1.1f : 1f));
        b.setLineSpacing(0, 0.85f);
        b.setPadding(Ui.dp(4), Ui.dp(6), Ui.dp(4), Ui.dp(6));
        return b;
    }

    private void selectTab(int idx) {
        currentTab = idx;
        for (int i = 0; i < tabs.length; i++) {
            boolean on = i == idx;
            tabs[i].setBackgroundColor(on ? Ui.PHOS : 0x00000000);
            tabs[i].setTextColor(on ? Ui.VOID : Ui.PHOS);
            pages[i].setVisibility(on ? View.VISIBLE : View.GONE);
        }
    }

    // ---------------------------------------------------------------- lifecycle

    @Override
    protected void onResume() {
        super.onResume();
        registerReceiver(updates, new IntentFilter(ScanService.ACTION_UPDATED), Context.RECEIVER_NOT_EXPORTED);
        receiverOn = true;
        if (Tally.rollover(this)) ScanService.poke();
        refresh();
        handler.removeCallbacks(second);
        handler.postDelayed(second, 1000);
        ScanService.prefs(this).edit().putBoolean("ui_starting", false).apply();
        if (safeMode) {
            safeMode = false;
            dialog().setTitle("Button Log recovered")
                    .setMessage("The app failed to open last time, so it has switched back to the default skin. "
                            + "Your log is untouched. You can send the crash details from the SYS tab.")
                    .setPositiveButton("OK", null)
                    .show();
        }
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(second);
        if (receiverOn) { unregisterReceiver(updates); receiverOn = false; }
        super.onPause();
    }

    // ---------------------------------------------------------------- data -> views

    /** Full refresh: re-reads the files. Called on open and whenever the service reports a change. */
    private void refresh() {
        List<String[]> rows = LogStore.readAll(this);
        totals = Tally.totals(this);
        hist = History.build(rows);
        SharedPreferences p = ScanService.prefs(this);
        String mac = p.getString(ScanService.PREF_MAC, null);
        int batt = p.getInt(ScanService.PREF_BATTERY, -1);

        // LOG
        logCount.setText(rows.size() + (rows.size() == 1 ? " ENTRY" : " ENTRIES")
                + " // NEWEST FIRST // TAP TO EDIT OR EXPORT");
        logList.removeAllViews();
        String lastDate = null;
        int shown = 0;
        for (int i = rows.size() - 1; i >= 0 && shown < SHOW_MAX; i--, shown++) {
            final String[] f = rows.get(i);
            if (f.length <= LogStore.EVENT) continue;
            if (!f[LogStore.DATE].equals(lastDate)) {
                lastDate = f[LogStore.DATE];
                TextView h = Ui.label(this, "-- " + pretty(lastDate) + " --   [EXPORT DAY]");
                h.setPadding(0, Ui.dp(10), 0, Ui.dp(2));
                final String hd = lastDate;
                h.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { exportScope(Export.DAY, null, hd); }
                });
                logList.addView(h);
            }
            logList.addView(logRow(f));
        }
        if (rows.size() > SHOW_MAX) {
            TextView more = Ui.body(this, 13, Ui.DIM);
            more.setText("... OLDER ENTRIES ARE IN THE CSV");
            logList.addView(more);
        }
        if (rows.isEmpty()) {
            TextView none = Ui.body(this, 13, Ui.INK);
            none.setText(mac == null
                    ? "NO BUTTON PAIRED.\nOPEN THE SYS TAB AND TAP PAIR BUTTON."
                    : "NO CLOCKINGS LOGGED YET.");
            logList.addView(none);
        }

        // DATA
        dataList.removeAllViews();
        long max = 8 * 3600;
        for (long[] v : totals.values()) if (v[0] > max) max = v[0];
        int n = 0;
        for (String d : totals.descendingKeySet()) {
            if (n++ >= 60) break;
            View dr = dayRow(d, totals.get(d), hist.days.get(d), max);
            final String dd = d;
            dr.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { exportScope(Export.DAY, null, dd); }
            });
            dataList.addView(dr, Ui.block(8));
        }
        if (totals.isEmpty()) {
            TextView none = Ui.body(this, 13, Ui.DIM);
            none.setText("NO COMPLETED SESSIONS YET.");
            dataList.addView(none, Ui.block(8));
        }

        // SYS
        StringBuilder s = new StringBuilder();
        s.append("SCANNER  ").append(ScanService.running ? "RUNNING" : "STOPPED");
        s.append("\nBUTTON   ").append(mac == null ? "NOT PAIRED" : mac);
        s.append("\nBATTERY  ").append(batt >= 0 ? batt + "%" : "--");
        if (!bluetoothOn()) s.append("\nWARNING  BLUETOOTH IS OFF");
        s.append("\n\n").append(ScanService.status);
        sysStatus.setText(s.toString());
        toggleBtn.setText(ScanService.running ? "STOP SCANNER" : "START SCANNER");
        pairBtn.setText(mac == null ? "PAIR BUTTON" : "RE-PAIR BUTTON");
        vibBtn.setText((p.getBoolean(ScanService.PREF_VIBRATE, true) ? "[X]" : "[ ]") + " VIBRATE ON PRESS");
        PowerManager pm = getSystemService(PowerManager.class);
        boolean exempt = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        batteryBtn.setVisibility(exempt ? View.GONE : View.VISIBLE);
        boolean liveOff = false;
        if (Build.VERSION.SDK_INT >= 36) {
            try {
                liveOff = !getSystemService(NotificationManager.class).canPostPromotedNotifications();
            } catch (RuntimeException ignored) {}
        }
        liveBtn.setVisibility(liveOff ? View.VISIBLE : View.GONE);

        fBtn.setText(batt >= 0 ? "BTN " + batt + "%" : "BTN --");
        fScan.setText(ScanService.running ? "SCAN ON" : "SCAN OFF");
        fScan.setTextColor(ScanService.running ? Ui.PHOS : Ui.RUST);

        tick();
    }

    private View dayRow(String date, long[] total, History.Day d, long max) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        TextView name = Ui.body(this, 14, Ui.INK);
        name.setTypeface("vt323.ttf".equals(Ui.skin.displayFont) ? Ui.monoBold : Ui.labelFace);
        name.setText(pretty(date));
        left.addView(name);
        TextView times = Ui.body(this, 12, Ui.DIM);
        String span = d != null && d.sessions > 0
                ? TallyCore.clockHm(d.firstIn) + " - " + TallyCore.clockHm(d.lastOut)
                        + (TallyCore.date(d.lastOut).equals(date) ? "" : " (+1)")
                : "--";
        times.setText(span + "  /  " + total[1] + (total[1] == 1 ? " SESSION" : " SESSIONS"));
        left.addView(times);
        top.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView tot = new TextView(this);
        tot.setTypeface(Ui.display);
        tot.setTextSize(TypedValue.COMPLEX_UNIT_SP, Ui.dsp(30));
        tot.setTextColor(Ui.PHOS);
        tot.setIncludeFontPadding(false);
        tot.setText(TallyCore.hm(total[0]));
        top.addView(tot);
        box.addView(top);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        View fill = new View(this);
        fill.setBackgroundColor(Ui.PHOS);
        View rest = new View(this);
        rest.setBackgroundColor(Ui.PANEL2);
        float frac = Math.min(1f, total[0] / (float) max);
        bar.addView(fill, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, frac));
        bar.addView(rest, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f - frac));
        bar.setWeightSum(1f);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(6));
        blp.topMargin = Ui.dp(4);
        box.addView(bar, blp);
        return box;
    }

    /** Once a second: everything that depends on the clock. */
    private void tick() {
        long now = System.currentTimeMillis();
        TallyCore.State s = Tally.state(this);
        boolean in = TallyCore.IN.equals(s.state);
        String today = TallyCore.date(now);
        long cur = in ? (now - s.inSince) / 1000 : 0;

        if (in && now >= TallyCore.nextMidnight(s.inSince)) {      // midnight passed while open
            if (Tally.rollover(this)) ScanService.poke();
            refresh();
            return;
        }

        if (in) {
            stateView.setText("IN");
            Ui.glow(stateView, Ui.PHOS);
            sinceView.setText("SINCE " + TallyCore.clockHm(s.inSince)
                    + (s.shiftNo > 1 ? "  //  SHIFT " + s.shiftNo + " (OVERTIME)" : ""));
            sinceView.setTextColor(Ui.PHOS);
            timerView.setText(TallyCore.hms(cur));
            Ui.glow(timerView, Ui.PHOS);
            timerLabel.setText("THIS SESSION");
        } else if (s.display) {
            stateView.setText("OUT");
            Ui.glow(stateView, Ui.AMBER);
            sinceView.setText("ON BREAK SINCE " + TallyCore.clockHm(s.outSince));
            sinceView.setTextColor(Ui.AMBER);
            timerView.setText(TallyCore.hms((now - s.outSince) / 1000));
            Ui.glow(timerView, Ui.AMBER);
            timerLabel.setText("TIME OUT  //  HOLD BUTTON TO END SHIFT");
        } else {
            stateView.setText("OUT");
            Ui.glow(stateView, Ui.DIM);
            sinceView.setText(s.shiftEnded && s.outSince > 0
                    ? "SHIFT ENDED " + pretty(TallyCore.date(s.outSince)) + " " + TallyCore.clockHm(s.outSince)
                    : "STANDING BY");
            sinceView.setTextColor(Ui.DIM);
            timerView.setText("-:--:--");
            Ui.glow(timerView, Ui.DIM);
            timerLabel.setText("CLICK ONCE TO CLOCK IN");
        }

        // show which state you're in on the on-screen buttons
        inBtn.setSelected(in);
        outBtn.setSelected(!in && s.display);
        endBtn.setSelected(!in && !s.display && s.shiftEnded);

        boolean shiftToday = today.equals(s.shiftDay) || in;
        vShiftLabel.setText(s.shiftNo > 1 && shiftToday ? "SHIFT " + s.shiftNo + " TOTAL (OVERTIME)" : "SHIFT TOTAL");
        vShift.setText(shiftToday ? TallyCore.hm(TallyCore.shiftSoFar(s, now)) : "0:00");
        long[] t = totals.get(today);
        long todaySecs = (t == null ? 0 : t[0]) + (in && TallyCore.date(s.inSince).equals(today) ? cur : 0);
        vToday.setText(TallyCore.hm(todaySecs));
        History.Day d = hist.days.get(today);
        long first = d != null && d.sessions > 0 ? d.firstIn : Long.MAX_VALUE;
        if (in && s.inSince < first) first = s.inSince;
        vFirst.setText(first == Long.MAX_VALUE ? "--:--" : TallyCore.clockHm(first));
        vLast.setText(in ? "(IN)" : d != null && d.sessions > 0 ? TallyCore.clockHm(d.lastOut) : "--:--");
        vSessions.setText(String.valueOf((t == null ? 0 : t[1]) + (in ? 1 : 0)));

        if (s.pending && !in) {
            noticeView.setText("AUTO-OUT APPLIED AT MIDNIGHT. IF YOU ARE STILL IN, DOUBLE-CLICK OR HOLD WHEN YOU "
                    + "LEAVE AND THE EXTRA TIME GOES ON " + pretty(s.pendDay) + ".");
            noticeView.setVisibility(View.VISIBLE);
        } else {
            noticeView.setVisibility(View.GONE);
        }

        // timeline
        long dayEnd = TallyCore.nextMidnight(now), dayStart = dayEnd - TallyCore.DAY_MS;
        List<float[]> segs = new ArrayList<float[]>();
        for (long[] se : hist.sessions) addSeg(segs, se[0], se[1], dayStart, dayEnd);
        if (in) addSeg(segs, s.inSince, now, dayStart, dayEnd);
        timeline.set(segs, (now - dayStart) / (float) TallyCore.DAY_MS, in);

        String bar = TallyCore.barText(s, now);
        fState.setText((in ? "IN" : "OUT") + (bar == null ? "" : " " + bar));
        fState.setTextColor(in ? Ui.PHOS : s.display ? Ui.AMBER : Ui.DIM);

        // week total
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        int back = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7;       // days since Monday
        c.add(Calendar.DAY_OF_MONTH, -back);
        String monday = TallyCore.date(c.getTimeInMillis());
        long week = in && TallyCore.date(s.inSince).compareTo(monday) >= 0 ? cur : 0;
        for (java.util.Map.Entry<String, long[]> e : totals.tailMap(monday, true).entrySet()) week += e.getValue()[0];
        weekView.setText(TallyCore.hm(week));
    }

    private static void addSeg(List<float[]> segs, long a, long b, long dayStart, long dayEnd) {
        if (b <= dayStart || a >= dayEnd) return;
        float span = dayEnd - dayStart;
        segs.add(new float[] { (Math.max(a, dayStart) - dayStart) / span, (Math.min(b, dayEnd) - dayStart) / span });
    }

    private static String pretty(String ymd) {
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.UK).parse(ymd);
            return new SimpleDateFormat("EEE d MMM", Locale.UK).format(d).toUpperCase(Locale.UK);
        } catch (Exception e) {
            return String.valueOf(ymd);
        }
    }

    private static String pad(String s, int w) {
        StringBuilder b = new StringBuilder(s);
        while (b.length() < w) b.append(' ');
        return b.toString();
    }

    private View logRow(final String[] f) {
        String state = f.length > LogStore.STATE ? f[LogStore.STATE].toUpperCase(Locale.UK) : "";
        final String event = f[LogStore.EVENT];
        final int code = Tally.codeFor(event);
        SpannableStringBuilder l = new SpannableStringBuilder();
        l.append(f[LogStore.TIME]).append("  ");
        int a = l.length();
        l.append(pad(state, 3));
        if ("OUT".equals(state)) l.setSpan(new ForegroundColorSpan(Ui.AMBER), a, l.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        l.append("  ");
        a = l.length();
        l.append(event.toUpperCase(Locale.UK));
        if (event.startsWith("manual")) {
            l.setSpan(new ForegroundColorSpan(Ui.AMBER), a, l.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        } else if (code == 0) {
            l.setSpan(new ForegroundColorSpan(Ui.DIM), a, l.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (f.length > LogStore.SESSION && f[LogStore.SESSION].length() > 0) {
            l.append("  [").append(f[LogStore.SESSION]).append(']');
        }
        TextView t = Ui.monoText(this, 13, Ui.INK);
        t.setText(l);
        t.setPadding(Ui.dp(4), Ui.dp(7), Ui.dp(4), Ui.dp(7));
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[] { android.R.attr.state_pressed }, new android.graphics.drawable.ColorDrawable(Ui.PANEL2));
        t.setBackground(bg);
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { editClocking(f); }
        });
        return t;
    }

    private static final String[] ADD_LABELS = { "CLOCK IN", "CLOCK OUT (BREAK)", "END SHIFT" };
    private static final String[] ADD_EVENTS = { Tally.EV_MANUAL_IN, Tally.EV_MANUAL_OUT, Tally.EV_MANUAL_END };

    private static int dialogTheme() {
        return Ui.skin.light ? android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Dialog_Alert;
    }

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, dialogTheme());
    }

    private void addClocking() {
        dialog().setTitle("Add clocking")
                .setItems(ADD_LABELS, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, final int which) {
                        pickTime(System.currentTimeMillis(), new TimeCallback() {
                            @Override public void picked(long wall) {
                                Tally.addManual(MainActivity.this, wall, ADD_EVENTS[which]);
                                afterEdit("Added " + ADD_LABELS[which].toLowerCase(Locale.UK) + " at "
                                        + pretty(TallyCore.date(wall)) + " " + TallyCore.clockHm(wall));
                            }
                        });
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void editClocking(final String[] f) {
        final String event = f[LogStore.EVENT];
        final String ts = f[LogStore.TS];
        String when = pretty(f[LogStore.DATE]) + " " + f[LogStore.TIME];
        if (Tally.codeFor(event) == 0) {
            dialog().setTitle(event.toUpperCase(Locale.UK))
                    .setMessage(when + "\n\nThe app adds this line itself at midnight, so it can't be edited. "
                            + "To change it, edit or add the clockings around it and it recalculates.")
                    .setPositiveButton("OK", null)
                    .setNeutralButton("Export shift", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) { exportScope(Export.SHIFT, f, null); }
                    })
                    .show();
            return;
        }
        dialog().setTitle(event.toUpperCase(Locale.UK) + "  " + when)
                .setItems(new String[] { "Change time", "Delete", "Export this clocking", "Export this shift",
                        "Export this day" }, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == 2) { exportScope(Export.CLOCKING, f, null); return; }
                        if (which == 3) { exportScope(Export.SHIFT, f, null); return; }
                        if (which == 4) { exportScope(Export.DAY, f, Export.tallyDay(f)); return; }
                        if (which == 0) {
                            long orig;
                            try {
                                orig = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.UK).parse(ts).getTime();
                            } catch (Exception e) {
                                orig = System.currentTimeMillis();
                            }
                            pickTime(orig, new TimeCallback() {
                                @Override public void picked(long wall) {
                                    if (Tally.move(MainActivity.this, ts, event, wall)) {
                                        afterEdit("Moved to " + pretty(TallyCore.date(wall)) + " " + TallyCore.clockHm(wall));
                                    }
                                }
                            });
                        } else {
                            confirmDelete(ts, event, f[LogStore.DATE] + " " + f[LogStore.TIME]);
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDelete(final String ts, final String event, String when) {
        dialog().setTitle("Delete clocking?")
                .setMessage(event.toUpperCase(Locale.UK) + " at " + when
                        + "\n\nTotals, shifts and midnight cut-offs are recalculated afterwards.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        if (Tally.delete(MainActivity.this, ts, event)) afterEdit("Deleted");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Skin picker: each row is drawn in its own skin's colours and display font. */
    private void pickSkin() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Ui.dp(16), Ui.dp(8), Ui.dp(16), Ui.dp(8));
        ScrollView sv = new ScrollView(this);
        sv.addView(list);
        final AlertDialog dlg = dialog().setTitle("Choose a skin").setView(sv).setNegativeButton("Cancel", null).create();
        for (final Skin k : Skin.ALL) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(k.bg);
            bg.setCornerRadius(Ui.dp(Math.max(k.radiusDp, 4)));
            bg.setStroke(Ui.dp(k == Ui.skin ? 3 : 1), k == Ui.skin ? k.primary : k.border);
            row.setBackground(bg);
            row.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(12), Ui.dp(10));

            LinearLayout text = new LinearLayout(this);
            text.setOrientation(LinearLayout.VERTICAL);
            TextView name = new TextView(this);
            name.setText(k.upperLabels ? k.name.toUpperCase(Locale.UK) : k.name);
            name.setTypeface(Ui.font(this, k.displayFont));
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28 * k.displayScale);
            name.setTextColor(k.primary);
            name.setIncludeFontPadding(false);
            if (k.glow) name.setShadowLayer(Ui.dp(6), 0, 0, (k.primary & 0x00FFFFFF) | 0x88000000);
            text.addView(name);
            TextView blurb = new TextView(this);
            blurb.setText(k.blurb);
            blurb.setTypeface(Ui.font(this, k.bodyFont.endsWith(".ttf") ? "sans-serif" : k.bodyFont));
            blurb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            blurb.setTextColor(k.ink);
            text.addView(blurb);
            row.addView(text, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            for (int col : new int[] { k.primary, k.accent, k.panel2 }) {
                View sw = new View(this);
                android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
                d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                d.setColor(col);
                d.setStroke(Ui.dp(1), k.border);
                sw.setBackground(d);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(16), Ui.dp(16));
                lp.leftMargin = Ui.dp(5);
                row.addView(sw, lp);
            }
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    ScanService.prefs(MainActivity.this).edit().putString(Ui.PREF_SKIN, k.id).apply();
                    dlg.dismiss();
                    recreate();
                }
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = Ui.dp(8);
            list.addView(row, rlp);
        }
        dlg.show();
    }

    private interface TimeCallback { void picked(long wall); }

    /** Date then time picker; refuses times in the future. */
    private void pickTime(long start, final TimeCallback cb) {
        final Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(start);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        DatePickerDialog dp = new DatePickerDialog(this, dialogTheme(),
                new DatePickerDialog.OnDateSetListener() {
                    @Override public void onDateSet(DatePicker v, int y, int m, int d) {
                        cal.set(y, m, d);
                        new TimePickerDialog(MainActivity.this, dialogTheme(),
                                new TimePickerDialog.OnTimeSetListener() {
                                    @Override public void onTimeSet(TimePicker tv, int h, int min) {
                                        cal.set(Calendar.HOUR_OF_DAY, h);
                                        cal.set(Calendar.MINUTE, min);
                                        long wall = cal.getTimeInMillis();
                                        if (wall > System.currentTimeMillis()) {
                                            Toast.makeText(MainActivity.this, "Can't add a clocking in the future",
                                                    Toast.LENGTH_LONG).show();
                                            return;
                                        }
                                        cb.picked(wall);
                                    }
                                }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), true).show();
                    }
                }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH));
        dp.getDatePicker().setMaxDate(System.currentTimeMillis());
        dp.show();
    }

    private void afterEdit(String msg) {
        ScanService.poke();
        sendBroadcast(new Intent(ScanService.ACTION_UPDATED).setPackage(getPackageName()));
        refresh();
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    // ---------------------------------------------------------------- actions

    private void onToggle() {
        if (ScanService.running) {
            ScanService.prefs(this).edit().putBoolean(ScanService.PREF_ENABLED, false).apply();
            stopService(new Intent(this, ScanService.class));
            ScanService.running = false;
            refresh();
        } else {
            withPermissions(REQ_START);
        }
    }

    private void withPermissions(int req) {
        List<String> need = new ArrayList<String>();
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.BLUETOOTH_SCAN);
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        if (need.isEmpty()) proceed(req);
        else requestPermissions(need.toArray(new String[0]), req);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED) {
            proceed(req);
        } else {
            new AlertDialog.Builder(this)
                    .setMessage("Button Log needs the \"Nearby devices\" permission to hear the button. "
                            + "It doesn't use your location.")
                    .setPositiveButton("Open settings", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + getPackageName())));
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        }
    }

    private void proceed(int req) {
        if (!bluetoothOn()) Toast.makeText(this, "Turn Bluetooth on – logging starts once it's on", Toast.LENGTH_LONG).show();
        ScanService.prefs(this).edit().putBoolean(ScanService.PREF_ENABLED, true).apply();
        Intent i = new Intent(this, ScanService.class);
        if (req == REQ_PAIR) i.putExtra(ScanService.EXTRA_LEARN, true);
        startForegroundService(i);
        if (req == REQ_PAIR) Toast.makeText(this, "Press your Shelly button now", Toast.LENGTH_SHORT).show();
        handler.postDelayed(new Runnable() { @Override public void run() { refresh(); } }, 500);
    }

    private boolean bluetoothOn() {
        BluetoothManager bm = getSystemService(BluetoothManager.class);
        BluetoothAdapter a = bm == null ? null : bm.getAdapter();
        return a != null && a.isEnabled();
    }

    private void share() {
        exportScope(Export.ALL, null, null);
    }

    private static final String[] FORMATS = {
            "Text – date, time, in/out (paste into a message)",
            "Simple spreadsheet – date, time, in/out (CSV)",
            "Full detail (CSV)" };

    private void exportScope(final int scope, final String[] ref, final String day) {
        final List<String[]> all = LogStore.readAll(this);
        final List<String[]> chosen = Export.select(all, scope, ref, day);
        if (chosen.isEmpty()) {
            Toast.makeText(this, "Nothing logged yet", Toast.LENGTH_SHORT).show();
            return;
        }
        final String title = Export.title(scope, ref, day);
        dialog().setTitle("Export: " + title)
                .setItems(FORMATS, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        doExport(scope, ref, day, which, all, chosen, title);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void doExport(int scope, String[] ref, String day, int format, List<String[]> all,
                          List<String[]> chosen, String title) {
        boolean showTotal = scope == Export.SHIFT || scope == Export.DAY;
        long total;
        if (scope == Export.DAY) {
            long[] t = Tally.totals(this).get(day);
            total = t == null ? 0 : t[0];
        } else {
            total = Export.totalSecs(chosen);
        }
        String stem = Export.fileStem(scope, ref, day);

        if (format == Export.TEXT) {
            List<Export.Line> lines = Export.simple(all, chosen, scope == Export.CLOCKING);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_SUBJECT, title);
            send.putExtra(Intent.EXTRA_TEXT, Export.text(title, lines, total, showTotal));
            startActivity(Intent.createChooser(send, "Send " + title));
            return;
        }

        if (scope == Export.ALL && format == Export.FULL_CSV) {   // everything: original two files
            shareAllFull();
            return;
        }
        String body, name;
        if (format == Export.SIMPLE_CSV) {
            body = Export.simpleCsv(Export.simple(all, chosen, scope == Export.CLOCKING), total, showTotal);
            name = stem + ".csv";
        } else {
            body = Export.fullCsv(chosen);
            name = stem + "_full.csv";
        }
        java.io.File f = new java.io.File(LogProvider.exportDir(this), name);
        java.io.FileWriter w = null;
        try {
            w = new java.io.FileWriter(f, false);
            w.write(body);
        } catch (java.io.IOException e) {
            Toast.makeText(this, "Couldn't write the export", Toast.LENGTH_LONG).show();
            return;
        } finally {
            if (w != null) try { w.close(); } catch (java.io.IOException ignored) {}
        }
        Uri uri = LogProvider.exportUri(name);
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/csv");
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.putExtra(Intent.EXTRA_SUBJECT, title);
        send.setClipData(ClipData.newUri(getContentResolver(), name, uri));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(send, "Send " + title));
    }

    private void shareAllFull() {
        Uri log = LogProvider.logUri();
        Intent send;
        ClipData clip = ClipData.newUri(getContentResolver(), LogProvider.displayName(log), log);
        if (Tally.totalsFile(this).exists()) {
            Uri tot = LogProvider.totalsUri();
            ArrayList<Uri> uris = new ArrayList<Uri>();
            uris.add(log);
            uris.add(tot);
            clip.addItem(new ClipData.Item(tot));
            send = new Intent(Intent.ACTION_SEND_MULTIPLE);
            send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        } else {
            send = new Intent(Intent.ACTION_SEND);
            send.putExtra(Intent.EXTRA_STREAM, log);
        }
        send.setType("text/csv");
        send.putExtra(Intent.EXTRA_SUBJECT, "Button log " + TallyCore.date(System.currentTimeMillis()));
        send.setClipData(clip);
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(send, "Share button log"));
    }

    private void confirmClear() {
        new AlertDialog.Builder(this)
                .setTitle("Clear the log?")
                .setMessage("This deletes every logged press and all daily totals, and sets you to OUT. "
                        + "Share the CSVs first if you want a copy.")
                .setPositiveButton("Clear", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        LogStore.clear(MainActivity.this);
                        Tally.clear(MainActivity.this);
                        ScanService.poke();
                        refresh();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void askBatteryExemption() {
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (RuntimeException e) {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        }
    }

    private void openLiveSettings() {
        try {
            startActivity(new Intent("android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS")
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        } catch (RuntimeException e) {
            try {
                startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
            } catch (RuntimeException ignored) {}
        }
    }
}
