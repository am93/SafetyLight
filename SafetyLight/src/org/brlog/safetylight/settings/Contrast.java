package org.brlog.safetylight.settings;

/** WCAG relative luminance / contrast ratio helpers on 0xRRGGBB values. */
public final class Contrast {
    public static final int WHITE = 0xFFFFFF;
    public static final int BLACK = 0x000000;

    private Contrast() {
    }

    public static double luminance(int rgb) {
        return 0.2126 * channel((rgb >> 16) & 0xFF) + 0.7152 * channel((rgb >> 8) & 0xFF)
                + 0.0722 * channel(rgb & 0xFF);
    }

    private static double channel(int v) {
        double c = v / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /** @return contrast ratio 1..21 */
    public static double ratio(int rgb1, int rgb2) {
        double l1 = luminance(rgb1);
        double l2 = luminance(rgb2);
        double hi = Math.max(l1, l2);
        double lo = Math.min(l1, l2);
        return (hi + 0.05) / (lo + 0.05);
    }

    /** @return black or white, whichever has the higher contrast against {@code background} */
    public static int foregroundFor(int background) {
        return ratio(background, WHITE) >= ratio(background, BLACK) ? WHITE : BLACK;
    }
}
