package uk.jack.buttonlog;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * In/out state machine (pure Java so it can be tested off-device).
 *
 *  single press  -> IN  (if already IN, start time is kept)
 *  double press  -> OUT, a break (session added to the tally of the day it started)
 *  long press    -> OUT and shift ended: the status-bar display is removed.
 *                   The next IN on the same day starts a new shift tally (overtime).
 *  midnight while IN -> auto-out at 00:00, time up to midnight added to that day,
 *     display removed. If the next state press is a double/long (before the following
 *     midnight) the auto-out is reversed and the time after midnight is added to the
 *     previous day's tally. If the next state press is a single, the auto-out stands.
 */
final class TallyCore {
    static final String IN = "in", OUT = "out";
    static final String EV_AUTO = "auto-out (midnight)";
    static final String EV_AUTO_REVERSED = "midnight (still in)";
    static final long DAY_MS = 24L * 60 * 60 * 1000;
    static final int SINGLE = 0x01, DOUBLE = 0x02, LONG = 0x04;

    /** Persisted state. */
    static final class State {
        String state = OUT;
        long inSince;
        boolean pending;        // an auto-out may be reversed
        long pendStart;         // original session start
        long pendMidnight;      // the midnight it was cut at
        String pendDay;         // tally date of that session
        String pendRowTs;       // timestamp of the auto-out row
        boolean display;        // show in/out in the status bar
        long outSince;          // when the current OUT began
        String shiftDay;        // tally date of the current shift
        int shiftNo;            // 1 = first shift of the day, 2+ = overtime
        long shiftSecs;         // completed time in for the current shift
        boolean shiftEnded;     // long press seen; next IN that day starts a new shift
    }

    interface Sink {
        String append(long wall, String event, String state, String session, String tallyDate,
                      String dayTotal, String shift, String shiftTotal, int battery);
        void revise(String rowTs, String event, String state);
        void addTotal(String date, long seconds, int sessions);
        long total(String date);
    }

    static final class Result {
        String state;
        String message;
    }

    private TallyCore() {}

    private static void ensureShift(State s, String day) {
        if (!day.equals(s.shiftDay)) {
            s.shiftDay = day;
            s.shiftNo = 1;
            s.shiftSecs = 0;
            s.shiftEnded = false;
        }
    }

    private static String shiftStr(State s) {
        return s.shiftNo > 0 ? String.valueOf(s.shiftNo) : "";
    }

    /** Applies any midnight cut-off that is due at time {@code now}. */
    static boolean rollover(State s, Sink sink, long now) {
        boolean changed = false;
        if (IN.equals(s.state)) {
            long mid = nextMidnight(s.inSince);
            if (now >= mid) {
                long secs = (mid - s.inSince) / 1000;
                String day = date(s.inSince);
                sink.addTotal(day, secs, 1);
                ensureShift(s, day);
                s.shiftSecs += secs;
                String ts = sink.append(mid - 1000, EV_AUTO, OUT, hms(secs), day, hms(sink.total(day)),
                        shiftStr(s), hms(s.shiftSecs), -1);
                s.pending = true;
                s.pendStart = s.inSince;
                s.pendMidnight = mid;
                s.pendDay = day;
                s.pendRowTs = ts;
                s.state = OUT;
                s.inSince = 0;
                s.outSince = mid;
                s.display = false;
                changed = true;
            }
        }
        if (s.pending && now >= s.pendMidnight + DAY_MS) {
            s.pending = false;   // too late to be the same night – the auto-out stands
            changed = true;
        }
        return changed;
    }

    static Result press(State s, Sink sink, long wall, int button, String eventName, int battery) {
        rollover(s, sink, wall);
        Result r = new Result();
        if (button == SINGLE) {
            s.pending = false;
            if (OUT.equals(s.state)) {
                String day = date(wall);
                if (!day.equals(s.shiftDay)) {
                    s.shiftDay = day;
                    s.shiftNo = 1;
                    s.shiftSecs = 0;
                } else if (s.shiftEnded) {
                    s.shiftNo++;
                    s.shiftSecs = 0;
                }
                s.shiftEnded = false;
                s.state = IN;
                s.inSince = wall;
                r.message = "IN at " + clock(wall) + (s.shiftNo > 1 ? " – shift " + s.shiftNo + " (overtime)" : "");
            } else {
                r.message = "Already IN since " + clock(s.inSince);
            }
            s.display = true;
            sink.append(wall, eventName, IN, "", "", "", shiftStr(s), "", battery);
        } else if (button == DOUBLE || button == LONG) {
            boolean end = button == LONG;
            boolean realOut = false;
            if (IN.equals(s.state)) {
                long secs = (wall - s.inSince) / 1000;
                String day = date(s.inSince);
                sink.addTotal(day, secs, 1);
                ensureShift(s, day);
                s.shiftSecs += secs;
                String total = hms(sink.total(day));
                sink.append(wall, eventName, OUT, hms(secs), day, total, shiftStr(s), hms(s.shiftSecs), battery);
                r.message = "OUT – session " + hm(secs) + ", shift " + hm(s.shiftSecs) + ", day " + hm(sink.total(day));
                realOut = true;
            } else if (s.pending) {
                long extra = (wall - s.pendMidnight) / 1000;
                sink.addTotal(s.pendDay, extra, 0);
                sink.revise(s.pendRowTs, EV_AUTO_REVERSED, IN);
                if (s.pendDay.equals(s.shiftDay)) s.shiftSecs += extra;
                long session = (wall - s.pendStart) / 1000;
                String total = hms(sink.total(s.pendDay));
                sink.append(wall, eventName, OUT, hms(session), s.pendDay, total, shiftStr(s), hms(s.shiftSecs), battery);
                r.message = "OUT – session " + hm(session) + " added to " + s.pendDay + " (day " + hm(sink.total(s.pendDay)) + ")";
                s.pending = false;
                realOut = true;
            } else {
                sink.append(wall, eventName, OUT, "", "", "", shiftStr(s), "", battery);
                r.message = end ? "Shift ended" : "Already OUT (no change)";
            }
            s.state = OUT;
            s.inSince = 0;
            if (realOut || s.outSince == 0) s.outSince = wall;
            if (end) {
                s.display = false;
                s.shiftEnded = true;
                if (realOut) r.message += " – shift ended";
            } else if (realOut) {
                s.display = true;
            }
        } else {                                    // other presses don't change state
            sink.append(wall, eventName, s.state, "", "", "", shiftStr(s), "", battery);
            r.message = eventName + " press logged (state unchanged)";
        }
        r.state = s.state;
        return r;
    }

    /** Short text for the status bar, or null when nothing should be shown. */
    static String barText(State s, long now) {
        if (!s.display) return null;
        if (IN.equals(s.state)) return hm(shiftSoFar(s, now));
        return hm((now - s.outSince) / 1000);
    }

    /** Time in for the current shift, including a session in progress. */
    static long shiftSoFar(State s, long now) {
        long t = s.shiftSecs;
        if (IN.equals(s.state)) {
            if (s.shiftDay == null || !s.shiftDay.equals(date(s.inSince))) t = 0;
            t += (now - s.inSince) / 1000;
        }
        return t;
    }

    static long nextMidnight(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.DAY_OF_MONTH, 1);
        return c.getTimeInMillis();
    }

    static String date(long t) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.UK).format(new Date(t));
    }

    static String clock(long t) {
        return new SimpleDateFormat("HH:mm:ss", Locale.UK).format(new Date(t));
    }

    static String clockHm(long t) {
        return new SimpleDateFormat("HH:mm", Locale.UK).format(new Date(t));
    }

    static String hms(long secs) {
        if (secs < 0) secs = 0;
        return String.format(Locale.UK, "%d:%02d:%02d", secs / 3600, (secs / 60) % 60, secs % 60);
    }

    static String hm(long secs) {
        if (secs < 0) secs = 0;
        return String.format(Locale.UK, "%d:%02d", secs / 3600, (secs / 60) % 60);
    }
}
