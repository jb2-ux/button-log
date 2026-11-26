package uk.jack.buttonlog;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Selects log rows by scope and renders them in the export formats (pure Java, testable off-device). */
final class Export {
    static final int ALL = 0, CLOCKING = 1, SHIFT = 2, DAY = 3;
    static final int TEXT = 0, SIMPLE_CSV = 1, FULL_CSV = 2;

    private Export() {}

    /** Day a row is counted under (the day its session started), used for shifts and days. */
    static String tallyDay(String[] f) {
        if (f.length > LogStore.TALLY_DATE && f[LogStore.TALLY_DATE].length() > 0) return f[LogStore.TALLY_DATE];
        return f[LogStore.DATE];
    }

    static String shiftKey(String[] f) {
        String n = f.length > LogStore.SHIFT ? f[LogStore.SHIFT] : "";
        return tallyDay(f) + "#" + n;
    }

    /** Rows in the chosen scope, oldest first. {@code ref} is the row the user picked (unused for ALL/DAY). */
    static List<String[]> select(List<String[]> rows, int scope, String[] ref, String day) {
        List<String[]> out = new ArrayList<String[]>();
        for (String[] f : rows) {
            if (f.length <= LogStore.EVENT) continue;
            switch (scope) {
                case CLOCKING:
                    if (f[LogStore.TS].equals(ref[LogStore.TS]) && f[LogStore.EVENT].equals(ref[LogStore.EVENT])) out.add(f);
                    break;
                case SHIFT:
                    if (shiftKey(f).equals(shiftKey(ref))) out.add(f);
                    break;
                case DAY:
                    if (tallyDay(f).equals(day)) out.add(f);
                    break;
                default:
                    out.add(f);
            }
        }
        return out;
    }

    /** One line of the human-friendly export. */
    static final class Line {
        final String date, time, inOut;
        Line(String date, String time, String inOut) { this.date = date; this.time = time; this.inOut = inOut; }
    }

    /**
     * Only the clockings that actually changed state: In, Out, Out (shift end), and midnight auto-outs.
     * Repeats (a click while already in, etc.) and non-clocking presses are left out.
     * {@code all} is the full log, so the state before the first selected row is known.
     */
    static List<Line> simple(List<String[]> all, List<String[]> chosen, boolean singleClocking) {
        List<Line> out = new ArrayList<Line>();
        String prev = TallyCore.OUT;
        for (String[] f : all) {
            if (f.length <= LogStore.STATE) continue;
            String state = f[LogStore.STATE];
            String event = f[LogStore.EVENT];
            int code = Tally.codeFor(event);
            boolean changed = !state.equals(prev) && state.length() > 0;
            if (state.length() > 0 && !TallyCore.EV_AUTO_REVERSED.equals(event)) prev = state;
            if (!chosen.contains(f)) continue;
            String label;
            if (TallyCore.EV_AUTO.equals(event)) label = "Out (auto, midnight)";
            else if (code == 0 || code == -1) continue;
            else if (TallyCore.IN.equals(state)) label = "In";
            else if (code == TallyCore.LONG) label = "Out (shift end)";
            else label = "Out";
            if (!changed && !singleClocking) {
                // a long press while already out still marks the end of the shift
                if (code == TallyCore.LONG && TallyCore.OUT.equals(state)) label = "Shift end";
                else continue;
            }
            out.add(new Line(niceDate(f[LogStore.DATE]), f[LogStore.TIME].substring(0, 5), label));
        }
        return out;
    }

    /** Total time in for the selection, from the sessions on its OUT rows. */
    static long totalSecs(List<String[]> chosen) {
        long t = 0;
        for (String[] f : chosen) {
            if (f.length <= LogStore.SESSION || f[LogStore.SESSION].length() == 0) continue;
            String[] p = f[LogStore.SESSION].split(":");
            try {
                t += Long.parseLong(p[0]) * 3600 + Long.parseLong(p[1]) * 60 + Long.parseLong(p[2]);
            } catch (RuntimeException ignored) {}
        }
        return t;
    }

    static String title(int scope, String[] ref, String day) {
        switch (scope) {
            case CLOCKING: return "Clocking " + niceDate(ref[LogStore.DATE]) + " " + ref[LogStore.TIME].substring(0, 5);
            case SHIFT: {
                String n = ref.length > LogStore.SHIFT ? ref[LogStore.SHIFT] : "";
                return "Shift" + ("".equals(n) || "1".equals(n) ? "" : " " + n + " (overtime)") + " – " + niceDate(tallyDay(ref));
            }
            case DAY: return "Day – " + niceDate(day);
            default: return "All clockings";
        }
    }

    static String fileStem(int scope, String[] ref, String day) {
        switch (scope) {
            case CLOCKING: return "clocking_" + ref[LogStore.DATE] + "_" + ref[LogStore.TIME].replace(":", "");
            case SHIFT: {
                String n = ref.length > LogStore.SHIFT ? ref[LogStore.SHIFT] : "";
                return "shift_" + tallyDay(ref) + ("".equals(n) || "1".equals(n) ? "" : "_" + n);
            }
            case DAY: return "day_" + day;
            default: return "clockings_to_" + TallyCore.date(System.currentTimeMillis());
        }
    }

    static String text(String title, List<Line> lines, long total, boolean showTotal) {
        StringBuilder b = new StringBuilder();
        b.append(title).append('\n');
        String lastDate = null;
        for (Line l : lines) {
            if (!l.date.equals(lastDate)) {
                b.append('\n').append(l.date).append('\n');
                lastDate = l.date;
            }
            b.append("  ").append(l.time).append("  ").append(l.inOut).append('\n');
        }
        if (lines.isEmpty()) b.append("\n(no clockings)\n");
        if (showTotal) b.append("\nTotal in: ").append(hoursMins(total)).append('\n');
        return b.toString();
    }

    static String simpleCsv(List<Line> lines, long total, boolean showTotal) {
        StringBuilder b = new StringBuilder("Date,Time,In/Out\n");
        for (Line l : lines) b.append(csvDate(l.date)).append(',').append(l.time).append(',').append(l.inOut).append('\n');
        if (showTotal) b.append('\n').append("Total in,").append(TallyCore.hm(total)).append(",\n");
        return b.toString();
    }

    static String fullCsv(List<String[]> chosen) {
        StringBuilder b = new StringBuilder(LogStore.HEADER).append('\n');
        for (String[] f : chosen) b.append(LogStore.join(f)).append('\n');
        return b.toString();
    }

    static String hoursMins(long secs) {
        long h = secs / 3600, m = (secs / 60) % 60;
        return h + "h " + (m < 10 ? "0" : "") + m + "m";
    }

    /** yyyy-MM-dd -> "Mon 17 Nov 2026" */
    static String niceDate(String ymd) {
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.UK).parse(ymd);
            return new SimpleDateFormat("EEE d MMM yyyy", Locale.UK).format(d);
        } catch (Exception e) {
            return ymd;
        }
    }

    /** "Mon 17 Nov 2026" -> "17/11/2026" so spreadsheets read it as a date. */
    private static String csvDate(String nice) {
        try {
            Date d = new SimpleDateFormat("EEE d MMM yyyy", Locale.UK).parse(nice);
            return new SimpleDateFormat("dd/MM/yyyy", Locale.UK).format(d);
        } catch (Exception e) {
            return nice;
        }
    }
}
