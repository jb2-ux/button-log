package uk.jack.buttonlog;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Serves the CSV files read-only so they can be shared as attachments. */
public class LogProvider extends ContentProvider {
    static final String AUTHORITY = "uk.jack.buttonlog.files";

    static Uri logUri() {
        return Uri.parse("content://" + AUTHORITY + "/" + LogStore.FILE);
    }

    static Uri totalsUri() {
        return Uri.parse("content://" + AUTHORITY + "/" + Tally.TOTALS_FILE);
    }

    /** Folder for one-off export files. */
    static File exportDir(Context c) {
        File d = new File(c.getCacheDir(), "exports");
        d.mkdirs();
        return d;
    }

    static Uri exportUri(String name) {
        return Uri.parse("content://" + AUTHORITY + "/exports/" + Uri.encode(name));
    }

    private static boolean isExport(Uri uri) {
        java.util.List<String> seg = uri.getPathSegments();
        return seg.size() == 2 && "exports".equals(seg.get(0));
    }

    static String displayName(Uri uri) {
        if (isExport(uri)) return uri.getLastPathSegment();
        String stem = isTotals(uri) ? "daily_totals_" : "button_log_";
        return stem + new SimpleDateFormat("yyyy-MM-dd", Locale.UK).format(new Date()) + ".csv";
    }

    private static boolean isTotals(Uri uri) {
        return Tally.TOTALS_FILE.equals(uri.getLastPathSegment());
    }

    private static File fileFor(Context c, Uri uri) {
        if (isExport(uri)) {
            String name = uri.getLastPathSegment();
            if (name == null || name.contains("/") || name.startsWith(".")) return new File(exportDir(c), "_invalid");
            return new File(exportDir(c), name);
        }
        return isTotals(uri) ? Tally.totalsFile(c) : LogStore.file(c);
    }

    @Override public boolean onCreate() { return true; }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        File f = fileFor(getContext(), uri);
        String[] cols = projection != null ? projection
                : new String[] { OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE };
        List<String> keep = new ArrayList<String>();
        List<Object> vals = new ArrayList<Object>();
        for (String col : cols) {
            if (OpenableColumns.DISPLAY_NAME.equals(col)) { keep.add(col); vals.add(displayName(uri)); }
            else if (OpenableColumns.SIZE.equals(col)) { keep.add(col); vals.add(f.length()); }
        }
        MatrixCursor c = new MatrixCursor(keep.toArray(new String[0]), 1);
        c.addRow(vals.toArray());
        return c;
    }

    @Override public String getType(Uri uri) { return "text/csv"; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode != null && !mode.equals("r")) throw new FileNotFoundException("read-only");
        File f = fileFor(getContext(), uri);
        if (!f.exists()) throw new FileNotFoundException("not created yet");
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Uri insert(Uri uri, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
