package uk.jack.buttonlog;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Skinnable theme: palette, fonts and small view builders. Field names come from the original terminal skin. */
final class Ui {
    static final String PREF_SKIN = "skin";

    static Skin skin = Skin.ALL[0];
    /** VOID = background, PHOS = primary, DIM = muted, AMBER = break/out accent, RUST = warning, INK = body text. */
    static int VOID, PANEL, PANEL2, PHOS, DIM, AMBER, RUST, INK;

    static Typeface display = Typeface.MONOSPACE, mono = Typeface.MONOSPACE, monoBold = Typeface.MONOSPACE;
    static Typeface body = Typeface.DEFAULT, labelFace = Typeface.DEFAULT_BOLD;
    private static float density = 1f;

    private Ui() {}

    static void init(Context c) {
        density = c.getResources().getDisplayMetrics().density;
        apply(c, Skin.byId(ScanService.prefs(c).getString(PREF_SKIN, "pip")));
    }

    static void apply(Context c, Skin s) {
        skin = s;
        VOID = s.bg; PANEL = s.panel; PANEL2 = s.panel2; PHOS = s.primary; DIM = s.dim;
        AMBER = s.accent; RUST = s.alert; INK = s.ink;
        mono = load(c, "plex.ttf");
        monoBold = load(c, "plexb.ttf");
        display = font(c, s.displayFont);
        body = font(c, s.bodyFont);
        labelFace = font(c, s.labelFont);
    }

    static Typeface font(Context c, String spec) {
        if (spec.endsWith(".ttf")) return load(c, spec);
        return Typeface.create(spec, Typeface.NORMAL);
    }

    private static Typeface load(Context c, String name) {
        try {
            return Typeface.createFromAsset(c.getAssets(), name);
        } catch (RuntimeException e) {
            return Typeface.MONOSPACE;
        }
    }

    /** Display-font size, scaled for the current skin's font. */
    static float dsp(float sp) {
        return sp * skin.displayScale;
    }

    /** Monospaced text for aligned columns (the log). */
    static TextView monoText(Context c, float sp, int color) {
        TextView t = new TextView(c);
        t.setTypeface(mono);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        return t;
    }

    static int ruleColor() {
        return skin.rule;
    }

    static int dp(float v) {
        return Math.round(v * density);
    }

    /** Small spaced-out caption. */
    static TextView label(Context c, String text) {
        TextView t = new TextView(c);
        t.setText(skin.upperLabels ? text : sentence(text));
        t.setTypeface(skin.displayFont.equals("vt323.ttf") ? monoBold : labelFace);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        t.setTextColor(DIM);
        t.setLetterSpacing(skin.upperLabels ? 0.14f : 0.02f);
        return t;
    }

    /** "TODAY TOTAL" -> "Today total" for skins without shouty captions. */
    static String sentence(String s) {
        if (s.length() < 2) return s;
        return s.charAt(0) + s.substring(1).toLowerCase(java.util.Locale.UK);
    }

    static TextView body(Context c, float sp, int color) {
        TextView t = new TextView(c);
        t.setTypeface(skin.displayFont.equals("vt323.ttf") ? mono : body);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        return t;
    }

    /** Big glowing readout in the display face. */
    static TextView readout(Context c, float sp) {
        TextView t = new TextView(c);
        t.setTypeface(display);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, dsp(sp));
        t.setTextColor(PHOS);
        t.setIncludeFontPadding(false);
        glow(t, PHOS);
        return t;
    }

    static void glow(TextView t, int color) {
        t.setTextColor(color);
        if (skin.glow) t.setShadowLayer(dp(7), 0, 0, (color & 0x00FFFFFF) | 0x88000000);
        else t.setShadowLayer(0, 0, 0, 0);
    }

    static GradientDrawable box(int fill, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setStroke(dp(skin.strokeDp), stroke == DIM ? skin.border : stroke);
        g.setCornerRadius(dp(skin.radiusDp));
        return g;
    }

    static LinearLayout panel(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(box(PANEL, DIM));
        l.setPadding(dp(14), dp(12), dp(14), dp(12));
        return l;
    }

    static LinearLayout.LayoutParams block(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        return lp;
    }

    static TextView button(Context c, String text, View.OnClickListener l) {
        TextView b = new TextView(c);
        b.setText(text);
        b.setTypeface(display);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, dsp(22) * (skin.displayScale < 1f ? 1.15f : 1f));
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(10), dp(11), dp(10), dp(11));
        StateListDrawable bg = new StateListDrawable();
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(PHOS);
        pressed.setCornerRadius(dp(skin.radiusDp));
        bg.addState(new int[] { android.R.attr.state_pressed }, pressed);
        bg.addState(new int[] { android.R.attr.state_selected }, pressed);
        bg.addState(new int[] {}, box(PANEL2, PHOS));
        b.setBackground(bg);
        b.setTextColor(new ColorStateList(
                new int[][] { { android.R.attr.state_pressed }, { android.R.attr.state_selected }, {} },
                new int[] { VOID, VOID, PHOS }));
        b.setClickable(true);
        b.setOnClickListener(l);
        return b;
    }

    /** "LABEL ........ value" row; returns the value view. */
    static TextView statRow(LinearLayout parent, String name) {
        Context c = parent.getContext();
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView l = label(c, name);
        l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        row.addView(l, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView v = new TextView(c);
        v.setTypeface(display);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, dsp(26));
        v.setTextColor(PHOS);
        v.setIncludeFontPadding(false);
        row.addView(v);
        row.setPadding(0, dp(5), 0, dp(5));
        parent.addView(row);
        View rule = new View(c);
        rule.setBackgroundColor(skin.rule);
        parent.addView(rule, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
        return v;
    }

    /** Root container that draws CRT scanlines and a vignette over its children. */
    static final class Crt extends FrameLayout {
        private final Paint line = new Paint();
        private final Paint vignette = new Paint();

        Crt(Context c) {
            super(c);
            setBackgroundColor(VOID);
            line.setColor(0x38000000);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            if (w > 0 && h > 0) {
                vignette.setShader(new RadialGradient(w / 2f, h * 0.45f, Math.max(w, h) * 0.75f,
                        new int[] { 0x00000000, 0x00000000, 0x99000000 }, new float[] { 0f, 0.55f, 1f },
                        Shader.TileMode.CLAMP));
            }
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            int step = Math.max(3, dp(3)), th = Math.max(1, dp(1));
            int w = getWidth(), h = getHeight();
            if (skin.scanlines) for (int y = 0; y < h; y += step) canvas.drawRect(0, y, w, y + th, line);
            if (skin.vignette) canvas.drawRect(0, 0, w, h, vignette);
        }
    }

    /** 24-hour strip showing when today's sessions were. */
    static final class Timeline extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private List<float[]> segs = new ArrayList<float[]>();
        private float now = -1;
        private boolean live;

        Timeline(Context c) { super(c); }

        /** Segments as fractions of the day; {@code live} marks the last one as still running. */
        void set(List<float[]> segments, float nowFrac, boolean liveLast) {
            segs = segments;
            now = nowFrac;
            live = liveLast;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            p.setStyle(Paint.Style.FILL);
            p.setColor(PANEL2);
            c.drawRect(0, 0, w, h, p);
            for (int i = 0; i < segs.size(); i++) {
                float[] s = segs.get(i);
                p.setColor(PHOS);
                p.setAlpha(live && i == segs.size() - 1 ? 255 : 170);
                c.drawRect(s[0] * w, dp(3), Math.max(s[1] * w, s[0] * w + dp(1)), h - dp(3), p);
            }
            p.setAlpha(255);
            p.setColor(DIM);
            for (int i = 1; i < 24; i++) {
                float x = w * i / 24f;
                int len = i % 6 == 0 ? h : dp(4);
                c.drawRect(x, h - len, x + 1, h, p);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1));
            c.drawRect(0.5f, 0.5f, w - 0.5f, h - 0.5f, p);
            if (now >= 0) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(AMBER);
                c.drawRect(now * w - dp(1), 0, now * w + dp(1), h, p);
            }
        }
    }
}
