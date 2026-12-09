package org.brlog.safetylight.settings;

import java.util.Arrays;
import java.util.Locale;

import org.brlog.safetylight.model.Environment;

/** Immutable colours per environment: background, foreground (text) and light (circle), all 0xRRGGBB. */
public final class ColorProfile {
    /** Colours of one environment. */
    public record Colors(int background, int foreground, int light) {
        public Colors {
            background &= 0xFFFFFF;
            foreground &= 0xFFFFFF;
            light &= 0xFFFFFF;
        }

        /** Colours with a contrast-safe foreground computed from the background. */
        public static Colors of(int background, int light) {
            return new Colors(background, Contrast.foregroundFor(background), light);
        }
    }

    private final Colors[] byEnv;

    private ColorProfile(Colors[] byEnv) {
        this.byEnv = byEnv;
    }

    /** Warning style of UNKNOWN: purple with white text (distinct from every environment colour). */
    private static final int UNKNOWN_BG = 0x7B1FA2;
    private static final int UNKNOWN_LIGHT = 0xEA80FC;
    /** Former dark-grey default, silently replaced by the warning colours when found in stored settings. */
    private static final int OLD_UNKNOWN_BG = 0x616161;

    public static ColorProfile defaults() {
        Colors[] c = new Colors[Environment.values().length];
        c[Environment.DEV.ordinal()] = Colors.of(0x2E7D32, 0x69F0AE);
        c[Environment.TEST.ordinal()] = Colors.of(0xF9A825, 0xFFF176);
        c[Environment.UAT.ordinal()] = Colors.of(0xEF6C00, 0xFFB74D);
        c[Environment.PROD.ordinal()] = Colors.of(0xC62828, 0xFF5252);
        c[Environment.UNKNOWN.ordinal()] = Colors.of(UNKNOWN_BG, UNKNOWN_LIGHT);
        return new ColorProfile(c);
    }

    public Colors get(Environment e) {
        return byEnv[e.ordinal()];
    }

    public ColorProfile with(Environment e, Colors colors) {
        Colors[] c = byEnv.clone();
        c[e.ordinal()] = colors;
        return new ColorProfile(c);
    }

    /** Preference string: {@code DEV=bg,fg,light;TEST=...} with 6-digit hex values. */
    public String encode() {
        StringBuilder sb = new StringBuilder();
        for (Environment e : Environment.values()) {
            Colors c = get(e);
            if (sb.length() > 0) {
                sb.append(';');
            }
            sb.append(e.name()).append('=').append(hex(c.background())).append(',').append(hex(c.foreground()))
                    .append(',').append(hex(c.light()));
        }
        return sb.toString();
    }

    /** Tolerant decode: starts from the defaults and applies every valid entry; never throws. */
    public static ColorProfile decode(String s) {
        ColorProfile p = defaults();
        if (s == null || s.length() > 4096) {
            return p;
        }
        for (String part : s.split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            Environment e = Environment.fromName(part.substring(0, eq));
            String[] v = part.substring(eq + 1).split(",");
            if (e == null || v.length != 3) {
                continue;
            }
            try {
                int bg = parseHex(v[0]);
                int fg = parseHex(v[1]);
                int li = parseHex(v[2]);
                if (e == Environment.UNKNOWN && bg == OLD_UNKNOWN_BG) {
                    continue; // migrate the old quiet grey to the warning default
                }
                p = p.with(e, new Colors(bg, fg, li));
            } catch (NumberFormatException ex) {
                // skip invalid entry
            }
        }
        return p;
    }

    private static int parseHex(String s) {
        String t = s.trim();
        if (t.length() != 6) {
            throw new NumberFormatException(t);
        }
        return Integer.parseInt(t, 16);
    }

    private static String hex(int rgb) {
        return String.format(Locale.ROOT, "%06x", rgb & 0xFFFFFF);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ColorProfile other && Arrays.equals(byEnv, other.byEnv);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(byEnv);
    }
}
