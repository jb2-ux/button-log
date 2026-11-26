package uk.jack.buttonlog;

/** The selectable skins. Fonts are either a bundled asset ("x.ttf") or a system family ("sans-serif-light"). */
final class Skin {
    final String id, name, blurb, header;
    final boolean light;
    final int bg, panel, panel2, primary, dim, accent, alert, ink, border, rule;
    final String displayFont, bodyFont, labelFont;
    final float displayScale;     // display fonts differ a lot in width; sizes are tuned for VT323 = 1.0
    final boolean scanlines, vignette, glow, upperLabels;
    final int radiusDp, strokeDp;

    private Skin(String id, String name, String blurb, String header, boolean light,
                 int bg, int panel, int panel2, int primary, int dim, int accent, int alert, int ink, int border, int rule,
                 String displayFont, String bodyFont, String labelFont, float displayScale,
                 boolean scanlines, boolean vignette, boolean glow, boolean upperLabels, int radiusDp, int strokeDp) {
        this.id = id; this.name = name; this.blurb = blurb; this.header = header; this.light = light;
        this.bg = bg; this.panel = panel; this.panel2 = panel2; this.primary = primary; this.dim = dim;
        this.accent = accent; this.alert = alert; this.ink = ink; this.border = border; this.rule = rule;
        this.displayFont = displayFont; this.bodyFont = bodyFont; this.labelFont = labelFont;
        this.displayScale = displayScale; this.scanlines = scanlines; this.vignette = vignette; this.glow = glow;
        this.upperLabels = upperLabels; this.radiusDp = radiusDp; this.strokeDp = strokeDp;
    }

    static final String TERM = "BUTTON LOG TERMINAL";
    static final String PLAIN = "SHIFT LOG";

    static final Skin[] ALL = {
        new Skin("pip", "Pip Terminal", "Green phosphor CRT. The original.", TERM, false,
                0xFF060D09, 0xFF0B1710, 0xFF0F2016, 0xFF3BE07A, 0xFF1F7A43, 0xFFFFB13B, 0xFFFF5A47, 0xFF3BE07A,
                0xFF1F7A43, 0x551F7A43,
                "vt323.ttf", "plex.ttf", "plexb.ttf", 1.0f, true, true, true, true, 0, 1),
        new Skin("amber", "Amber Terminal", "Monochrome amber monitor, 1983 vintage.", TERM, false,
                0xFF0D0904, 0xFF170F07, 0xFF22160A, 0xFFFFB000, 0xFF8A5E12, 0xFFFFE6A8, 0xFFFF5A3C, 0xFFFFB000,
                0xFF8A5E12, 0x558A5E12,
                "vt323.ttf", "plex.ttf", "plexb.ttf", 1.0f, true, true, true, true, 0, 1),
        new Skin("day", "Daylight", "Clean and bright. Easy to read outdoors.", PLAIN, true,
                0xFFF5F7FA, 0xFFFFFFFF, 0xFFE9EEF5, 0xFF1F6FEB, 0xFF6B7685, 0xFFE8590C, 0xFFD93025, 0xFF1B2430,
                0xFFDCE2EA, 0xFFE3E8EF,
                "sans-serif-light", "sans-serif", "sans-serif-medium", 0.66f, false, false, false, true, 14, 1),
        new Skin("midnight", "Midnight", "Modern dark mode in deep navy.", PLAIN, false,
                0xFF0B1220, 0xFF121B2E, 0xFF1A2540, 0xFF6EA8FE, 0xFF6B7A99, 0xFFFFB547, 0xFFFF6B6B, 0xFFE3E9F5,
                0xFF223050, 0xFF223050,
                "sans-serif-light", "sans-serif", "sans-serif-medium", 0.66f, false, false, false, true, 14, 1),
        new Skin("amoled", "AMOLED Black", "True black. Kind to OLED screens and batteries.", PLAIN, false,
                0xFF000000, 0xFF0A0A0A, 0xFF161616, 0xFFFFFFFF, 0xFF7A7A7A, 0xFFFF9F0A, 0xFFFF453A, 0xFFEDEDED,
                0xFF222222, 0xFF1C1C1C,
                "sans-serif-light", "sans-serif", "sans-serif-medium", 0.66f, false, false, false, true, 10, 1),
        new Skin("nordic", "Nordic", "Cool frosted blues and greys.", PLAIN, false,
                0xFF2E3440, 0xFF3B4252, 0xFF434C5E, 0xFF88C0D0, 0xFF8A96AD, 0xFFEBCB8B, 0xFFBF616A, 0xFFECEFF4,
                0xFF4C566A, 0xFF4C566A,
                "sans-serif-light", "sans-serif", "sans-serif-medium", 0.66f, false, false, false, true, 8, 1),
        new Skin("forest", "Forest", "Dark moss and warm lantern light.", PLAIN, false,
                0xFF131913, 0xFF1B231B, 0xFF243024, 0xFFA3C977, 0xFF71876A, 0xFFE0A458, 0xFFD9644A, 0xFFE6EAD8,
                0xFF2E3B2E, 0xFF2E3B2E,
                "sans-serif-condensed-light", "sans-serif", "sans-serif-condensed", 0.74f, false, true, false, true, 6, 1),
        new Skin("paper", "Paper", "Ink on cream, like a proper timesheet.", PLAIN, true,
                0xFFF3EDE1, 0xFFFBF8F1, 0xFFEAE2D2, 0xFF2F2A24, 0xFF8C7E6A, 0xFFB5472B, 0xFFB5472B, 0xFF2B241E,
                0xFFD8CDB8, 0xFFD8CDB8,
                "serif", "serif", "serif", 0.66f, false, false, false, true, 2, 1),
        new Skin("synth", "Synthwave", "Neon pink and cyan on a purple night.", PLAIN, false,
                0xFF130A22, 0xFF1C1031, 0xFF281646, 0xFFFF4FD8, 0xFF8466B3, 0xFF3EE6FF, 0xFFFF5E5E, 0xFFF2E9FF,
                0xFF5B3A8C, 0x445B3A8C,
                "orbitron.ttf", "sans-serif", "sans-serif-medium", 0.52f, true, true, true, true, 4, 1),
        new Skin("contrast", "High Contrast", "Maximum legibility. Yellow on black, thick borders.", PLAIN, false,
                0xFF000000, 0xFF000000, 0xFF1A1A1A, 0xFFFFE600, 0xFFD0D0D0, 0xFF00E5FF, 0xFFFF4040, 0xFFFFFFFF,
                0xFFFFFFFF, 0xFF808080,
                "sans-serif-black", "sans-serif-medium", "sans-serif-black", 0.62f, false, false, false, true, 0, 2),
    };

    static Skin byId(String id) {
        for (Skin s : ALL) if (s.id.equals(id)) return s;
        return ALL[0];
    }
}
