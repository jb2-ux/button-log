package uk.jack.buttonlog;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/** Derives per-day shift summaries (first in, last out, sessions) from the log rows. */
final class History {
    static final class Day {
        long firstIn = Long.MAX_VALUE;
        long lastOut;
        int sessions;
    }

    final TreeMap<String, Day> days = new TreeMap<String, Day>();
    /** Every completed session as {startMs, endMs}. */
    final List<long[]> sessions = new ArrayList<long[]>();

    static History build(List<String[]> rows) {
        History h = new History();
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.UK);
        for (String[] f : rows) {
            if (f.length <= LogStore.TALLY_DATE) continue;
            if (!TallyCore.OUT.equals(f[LogStore.STATE])) continue;
            String session = f[LogStore.SESSION], day = f[LogStore.TALLY_DATE];
            if (session.length() == 0 || day.length() == 0) continue;
            try {
                long end = iso.parse(f[LogStore.TS]).getTime();
                String[] p = session.split(":");
                long secs = Long.parseLong(p[0]) * 3600 + Long.parseLong(p[1]) * 60 + Long.parseLong(p[2]);
                long start = end - secs * 1000;
                Day d = h.days.get(day);
                if (d == null) { d = new Day(); h.days.put(day, d); }
                if (start < d.firstIn) d.firstIn = start;
                if (end > d.lastOut) d.lastOut = end;
                d.sessions++;
                h.sessions.add(new long[] { start, end });
            } catch (Exception ignored) {
            }
        }
        return h;
    }
}
