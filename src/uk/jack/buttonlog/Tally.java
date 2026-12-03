package uk.jack.buttonlog;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Android glue for TallyCore: prefs-backed state, CSV log, daily totals file, midnight alarm. */
final class Tally {
    static final String TOTALS_FILE = "daily_totals.csv";
    static final String TOTALS_HEADER = "date,total_in,total_minutes,sessions";

    private Tally() {}

    static File totalsFile(Context c) {
        return new File(c.getFilesDir(), TOTALS_FILE);
    }

    static synchronized TallyCore.Result press(Context c, long wall, int button, String eventName, int battery) {
        TallyCore.State s = load(c);
        TallyCore.Result r = TallyCore.press(s, new AndroidSink(c), wall, button, eventName, battery);
        save(c, s);
        scheduleMidnight(c, s);
        return r;
    }

    /** Applies a midnight cut-off if one is due. Returns true if anything changed. */
    static synchronized boolean rollover(Context c) {
        TallyCore.State s = load(c);
        boolean changed = TallyCore.rollover(s, new AndroidSink(c), System.currentTimeMillis());
        if (changed) save(c, s);
        scheduleMidnight(c, s);
        return changed;
    }

    static synchronized TallyCore.State state(Context c) {
        return load(c);
    }

    /** date -> {seconds, sessions}, sorted by date. */
    static synchronized TreeMap<String, long[]> totals(Context c) {
        TreeMap<String, long[]> m = new TreeMap<String, long[]>();
        List<String> lines = LogStore.readLines(totalsFile(c));
        for (int i = 1; i < lines.size(); i++) {
            String[] f = lines.get(i).split(",", -1);
            if (f.length < 4) continue;
            try {
                m.put(f[0], new long[] { parseHms(f[1]), Long.parseLong(f[3]) });
            } catch (RuntimeException ignored) {}
        }
        return m;
    }

    static synchronized void clear(Context c) {
        File f = totalsFile(c);
        if (f.exists()) f.delete();
        save(c, new TallyCore.State());
    }

    private static void writeTotals(Context c, TreeMap<String, long[]> m) {
        List<String> lines = new ArrayList<String>();
        lines.add(TOTALS_HEADER);
        for (Map.Entry<String, long[]> e : m.entrySet()) {
            long secs = e.getValue()[0];
            lines.add(e.getKey() + "," + TallyCore.hms(secs) + "," + String.format(java.util.Locale.UK, "%.1f", secs / 60.0)
                    + "," + e.getValue()[1]);
        }
        LogStore.writeLines(totalsFile(c), lines);
    }

    private static long parseHms(String s) {
        String[] p = s.split(":");
        return Long.parseLong(p[0]) * 3600 + Long.parseLong(p[1]) * 60 + Long.parseLong(p[2]);
    }

    private static final class AndroidSink implements TallyCore.Sink {
        private final Context c;
        AndroidSink(Context c) { this.c = c; }

        @Override public String append(long wall, String event, String state, String session, String tallyDate,
                                       String dayTotal, String shift, String shiftTotal, int battery) {
            return LogStore.append(c, wall, event, state, session, tallyDate, dayTotal, shift, shiftTotal, battery);
        }

        @Override public void revise(String rowTs, String event, String state) {
            if (rowTs != null) LogStore.reviseRow(c, rowTs, event, state);
        }

        @Override public void addTotal(String date, long seconds, int sessions) {
            TreeMap<String, long[]> m = totals(c);
            long[] v = m.get(date);
            if (v == null) { v = new long[2]; m.put(date, v); }
            v[0] += seconds;
            v[1] += sessions;
            writeTotals(c, m);
        }

        @Override public long total(String date) {
            long[] v = totals(c).get(date);
            return v == null ? 0 : v[0];
        }
    }

    private static TallyCore.State load(Context c) {
        SharedPreferences p = ScanService.prefs(c);
        TallyCore.State s = new TallyCore.State();
        s.state = p.getString("t_state", TallyCore.OUT);
        s.inSince = p.getLong("t_in_since", 0);
        s.pending = p.getBoolean("t_pend", false);
        s.pendStart = p.getLong("t_pend_start", 0);
        s.pendMidnight = p.getLong("t_pend_mid", 0);
        s.pendDay = p.getString("t_pend_day", null);
        s.pendRowTs = p.getString("t_pend_row", null);
        s.display = p.getBoolean("t_display", false);
        s.outSince = p.getLong("t_out_since", 0);
        s.shiftDay = p.getString("t_shift_day", null);
        s.shiftNo = p.getInt("t_shift_no", 0);
        s.shiftSecs = p.getLong("t_shift_secs", 0);
        s.shiftEnded = p.getBoolean("t_shift_ended", false);
        if (s.shiftDay == null && TallyCore.IN.equals(s.state)) {
            // upgraded from 1.1 while clocked in: carry today's total into the first shift
            s.shiftDay = TallyCore.date(s.inSince);
            s.shiftNo = 1;
            long[] v = totals(c).get(s.shiftDay);
            s.shiftSecs = v == null ? 0 : v[0];
            s.display = true;
        }
        return s;
    }

    private static void save(Context c, TallyCore.State s) {
        ScanService.prefs(c).edit()
                .putString("t_state", s.state)
                .putLong("t_in_since", s.inSince)
                .putBoolean("t_pend", s.pending)
                .putLong("t_pend_start", s.pendStart)
                .putLong("t_pend_mid", s.pendMidnight)
                .putString("t_pend_day", s.pendDay)
                .putString("t_pend_row", s.pendRowTs)
                .putBoolean("t_display", s.display)
                .putLong("t_out_since", s.outSince)
                .putString("t_shift_day", s.shiftDay)
                .putInt("t_shift_no", s.shiftNo)
                .putLong("t_shift_secs", s.shiftSecs)
                .putBoolean("t_shift_ended", s.shiftEnded)
                .commit();
    }

    /** Wakes the app just after midnight while IN, so the cut-off is written even with no presses. */
    private static void scheduleMidnight(Context c, TallyCore.State s) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am == null) return;
        PendingIntent pi = PendingIntent.getBroadcast(c, 0, new Intent(c, MidnightReceiver.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        if (TallyCore.IN.equals(s.state)) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, TallyCore.nextMidnight(s.inSince) + 5000, pi);
        } else {
            am.cancel(pi);
        }
    }

    // ------------------------------------------------------------ manual edits

    static final String EV_MANUAL_IN = "manual in";
    static final String EV_MANUAL_OUT = "manual out";
    static final String EV_MANUAL_END = "manual end shift";
    static final String EV_APP_IN = "app in";
    static final String EV_APP_OUT = "app out";
    static final String EV_APP_END = "app end shift";

    /** Button code a logged event replays as; 0 for rows the app generated itself (midnight cut-offs). */
    static int codeFor(String event) {
        if (event == null) return 0;
        if (event.equals(TallyCore.EV_AUTO) || event.equals(TallyCore.EV_AUTO_REVERSED)) return 0;
        if (event.equals(EV_MANUAL_IN) || event.equals(EV_APP_IN) || event.equals("single")) return TallyCore.SINGLE;
        if (event.equals(EV_MANUAL_OUT) || event.equals(EV_APP_OUT) || event.equals("double")) return TallyCore.DOUBLE;
        if (event.equals(EV_MANUAL_END) || event.equals(EV_APP_END) || event.equals("long")) return TallyCore.LONG;
        if (event.equals("triple")) return 0x03;
        if (event.equals("long double")) return 0x05;
        if (event.equals("long triple")) return 0x06;
        if (event.equals("hold")) return 0x80;
        return -1;      // unknown: kept as-is, doesn't change state
    }

    /** One raw clocking to replay. */
    static final class Press {
        final long wall; final String event; final int code; final int battery;
        Press(long wall, String event, int code, int battery) {
            this.wall = wall; this.event = event; this.code = code; this.battery = battery;
        }
    }

    /** Adds a manual clocking and recalculates everything. */
    static synchronized void addManual(Context c, long wall, String event) {
        List<Press> raw = rawPresses(c);
        raw.add(new Press(wall, event, codeFor(event), -1));
        rebuild(c, raw);
    }

    /** Deletes the clocking whose log row has this timestamp and event, then recalculates. */
    static synchronized boolean delete(Context c, String ts, String event) {
        List<Press> raw = rawPresses(c);
        String iso = null;
        for (int i = 0; i < raw.size(); i++) {
            Press p = raw.get(i);
            if (LogStore.iso(p.wall).equals(ts) && p.event.equals(event)) {
                raw.remove(i);
                rebuild(c, raw);
                return true;
            }
        }
        return false;
    }

    /** Moves a clocking to a new time (keeping its type), then recalculates. */
    static synchronized boolean move(Context c, String ts, String event, long newWall) {
        List<Press> raw = rawPresses(c);
        for (int i = 0; i < raw.size(); i++) {
            Press p = raw.get(i);
            if (LogStore.iso(p.wall).equals(ts) && p.event.equals(event)) {
                raw.set(i, new Press(newWall, p.event, p.code, p.battery));
                rebuild(c, raw);
                return true;
            }
        }
        return false;
    }

    private static List<Press> rawPresses(Context c) {
        List<Press> out = new ArrayList<Press>();
        java.text.SimpleDateFormat iso = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.UK);
        for (String[] f : LogStore.readAll(c)) {
            if (f.length <= LogStore.EVENT) continue;
            int code = codeFor(f[LogStore.EVENT]);
            if (code == 0) continue;
            try {
                long wall = iso.parse(f[LogStore.TS]).getTime();
                int batt = -1;
                if (f.length > LogStore.BATT && f[LogStore.BATT].length() > 0) batt = Integer.parseInt(f[LogStore.BATT]);
                out.add(new Press(wall, f[LogStore.EVENT], code, batt));
            } catch (Exception ignored) {}
        }
        return out;
    }

    /** Replays every clocking from scratch and rewrites the log, totals and current state. */
    private static void rebuild(Context c, List<Press> raw) {
        java.util.Collections.sort(raw, new java.util.Comparator<Press>() {
            @Override public int compare(Press a, Press b) { return a.wall < b.wall ? -1 : a.wall > b.wall ? 1 : 0; }
        });
        MemorySink sink = new MemorySink();
        TallyCore.State s = new TallyCore.State();
        for (Press p : raw) TallyCore.press(s, sink, p.wall, p.code, p.event, p.battery);
        TallyCore.rollover(s, sink, System.currentTimeMillis());

        List<String> lines = new ArrayList<String>();
        lines.add(LogStore.HEADER);
        for (String[] r : sink.rows) lines.add(LogStore.join(r));
        LogStore.replaceAll(c, lines);
        File tf = totalsFile(c);
        if (sink.totals.isEmpty()) { if (tf.exists()) tf.delete(); }
        else writeTotals(c, sink.totals);
        save(c, s);
        scheduleMidnight(c, s);
    }

    /** Builds the log and totals in memory during a rebuild. */
    static final class MemorySink implements TallyCore.Sink {
        final List<String[]> rows = new ArrayList<String[]>();
        final TreeMap<String, long[]> totals = new TreeMap<String, long[]>();

        @Override public String append(long wall, String event, String state, String session, String tallyDate,
                                       String dayTotal, String shift, String shiftTotal, int battery) {
            java.util.Date d = new java.util.Date(wall);
            String ts = LogStore.iso(wall);
            rows.add(new String[] {
                    ts,
                    new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.UK).format(d),
                    new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.UK).format(d),
                    event, state, session, tallyDate, dayTotal, shift, shiftTotal,
                    battery >= 0 ? String.valueOf(battery) : "" });
            return ts;
        }

        @Override public void revise(String rowTs, String event, String state) {
            for (int i = rows.size() - 1; i >= 0; i--) {
                String[] f = rows.get(i);
                if (f[LogStore.TS].equals(rowTs)) {
                    f[LogStore.EVENT] = event; f[LogStore.STATE] = state;
                    f[LogStore.SESSION] = ""; f[LogStore.TALLY_DATE] = ""; f[LogStore.DAY_TOTAL] = "";
                    f[LogStore.SHIFT_TOTAL] = "";
                    return;
                }
            }
        }

        @Override public void addTotal(String date, long seconds, int sessions) {
            long[] v = totals.get(date);
            if (v == null) { v = new long[2]; totals.put(date, v); }
            v[0] += seconds; v[1] += sessions;
        }

        @Override public long total(String date) {
            long[] v = totals.get(date);
            return v == null ? 0 : v[0];
        }
    }
}
