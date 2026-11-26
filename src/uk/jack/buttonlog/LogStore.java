package uk.jack.buttonlog;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** CSV press log in app-private storage. */
final class LogStore {
    static final String FILE = "button_log.csv";
    static final String HEADER =
            "timestamp,date,time,event,state,session,tally_date,day_total,shift,shift_total,battery_pct";

    // column indexes
    static final int TS = 0, DATE = 1, TIME = 2, EVENT = 3, STATE = 4, SESSION = 5, TALLY_DATE = 6,
            DAY_TOTAL = 7, SHIFT = 8, SHIFT_TOTAL = 9, BATT = 10;

    private LogStore() {}

    static File file(Context c) {
        return new File(c.getFilesDir(), FILE);
    }

    static String iso(long ms) {
        return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.UK).format(new Date(ms));
    }

    /** Appends a row; returns its timestamp field (used to find it again). */
    static synchronized String append(Context c, long epochMs, String event, String state, String session,
                                      String tallyDate, String dayTotal, String shift, String shiftTotal,
                                      int battery) {
        migrate(c);
        File f = file(c);
        boolean fresh = !f.exists() || f.length() == 0;
        Date d = new Date(epochMs);
        String ts = iso(epochMs);
        String[] row = new String[] {
                ts,
                new SimpleDateFormat("yyyy-MM-dd", Locale.UK).format(d),
                new SimpleDateFormat("HH:mm:ss", Locale.UK).format(d),
                event, state, session, tallyDate, dayTotal, shift, shiftTotal,
                battery >= 0 ? String.valueOf(battery) : ""
        };
        FileWriter w = null;
        try {
            w = new FileWriter(f, true);
            if (fresh) w.write(HEADER + "\n");
            w.write(join(row) + "\n");
        } catch (IOException ignored) {
        } finally {
            if (w != null) try { w.close(); } catch (IOException ignored) {}
        }
        return ts;
    }

    /** Rewrites the event and state of the row with the given timestamp. */
    static synchronized boolean reviseRow(Context c, String ts, String event, String state) {
        migrate(c);
        List<String> lines = readLines(file(c));
        boolean changed = false;
        for (int i = lines.size() - 1; i >= 1; i--) {
            String[] f = lines.get(i).split(",", -1);
            if (f.length > STATE && f[TS].equals(ts)) {
                f[EVENT] = event;
                f[STATE] = state;
                // its partial session is superseded by the full one on the OUT row
                if (f.length > SHIFT_TOTAL) {
                    f[SESSION] = ""; f[TALLY_DATE] = ""; f[DAY_TOTAL] = ""; f[SHIFT_TOTAL] = "";
                }
                lines.set(i, join(f));
                changed = true;
                break;
            }
        }
        if (changed) writeLines(file(c), lines);
        return changed;
    }

    /** Data rows (no header), oldest first, each split into fields. */
    static synchronized List<String[]> readAll(Context c) {
        migrate(c);
        List<String[]> out = new ArrayList<String[]>();
        List<String> lines = readLines(file(c));
        for (int i = 0; i < lines.size(); i++) {
            String s = lines.get(i);
            if (i == 0 && s.startsWith("timestamp")) continue;
            if (s.length() > 0) out.add(s.split(",", -1));
        }
        return out;
    }

    /** Replaces the whole log (header included). */
    static synchronized void replaceAll(Context c, List<String> lines) {
        writeLines(file(c), lines);
    }

    static synchronized void clear(Context c) {
        File f = file(c);
        if (f.exists()) f.delete();
    }

    /** Upgrades a log written by an older version (fewer columns) in place, matching columns by name. */
    private static void migrate(Context c) {
        File f = file(c);
        if (!f.exists()) return;
        List<String> lines = readLines(f);
        if (lines.isEmpty() || lines.get(0).equals(HEADER) || !lines.get(0).startsWith("timestamp")) return;
        String[] oldCols = lines.get(0).split(",", -1);
        String[] newCols = HEADER.split(",", -1);
        int[] from = new int[newCols.length];
        for (int n = 0; n < newCols.length; n++) {
            from[n] = -1;
            for (int o = 0; o < oldCols.length; o++) if (oldCols[o].equals(newCols[n])) from[n] = o;
        }
        List<String> out = new ArrayList<String>();
        out.add(HEADER);
        for (int i = 1; i < lines.size(); i++) {
            if (lines.get(i).length() == 0) continue;
            String[] o = lines.get(i).split(",", -1);
            String[] nrow = new String[newCols.length];
            for (int n = 0; n < newCols.length; n++) {
                nrow[n] = from[n] >= 0 && from[n] < o.length ? o[from[n]] : "";
            }
            out.add(join(nrow));
        }
        writeLines(f, out);
    }

    static String join(String[] f) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < f.length; i++) {
            if (i > 0) b.append(',');
            b.append(f[i] == null ? "" : f[i]);
        }
        return b.toString();
    }

    static List<String> readLines(File f) {
        List<String> out = new ArrayList<String>();
        if (!f.exists()) return out;
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader(f));
            String s;
            while ((s = r.readLine()) != null) out.add(s);
        } catch (IOException ignored) {
        } finally {
            if (r != null) try { r.close(); } catch (IOException ignored) {}
        }
        return out;
    }

    static void writeLines(File f, List<String> lines) {
        File tmp = new File(f.getPath() + ".tmp");
        FileWriter w = null;
        try {
            w = new FileWriter(tmp, false);
            for (String s : lines) w.write(s + "\n");
            w.close();
            w = null;
            tmp.renameTo(f);
        } catch (IOException ignored) {
        } finally {
            if (w != null) try { w.close(); } catch (IOException ignored) {}
        }
    }
}
