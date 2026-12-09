package org.brlog.safetylight.ui;

import java.util.function.ToIntFunction;

/**
 * SWT-free sizing arithmetic for the indicator. All results are in the widget's own coordinate unit. Base values are
 * given for 100% zoom (96 DPI) and multiplied by a scale factor; the factor is derived from the real font height (see
 * {@link #scaleFor(int)}), so it is right whether SWT hands out points (autoscale) or raw pixels, and never below 1.
 */
final class LabelLayoutMath {
    /** Font height (in the widget's unit) that corresponds to 100% zoom for the usual 9 pt UI font. */
    static final int REFERENCE_FONT_HEIGHT = 16;
    static final int MIN_HEIGHT_100 = 22;
    static final int PADDING_100 = 6;
    static final int VERTICAL_PADDING_100 = 4;
    static final int GAP_100 = 6;
    static final int MIN_LIGHT_100 = 10;
    /** Maximum label width in average characters. */
    static final int MAX_TEXT_CHARS = 30;
    static final String ELLIPSIS = "..."; //$NON-NLS-1$

    private LabelLayoutMath() {
    }

    /** Scale factor (1.0 .. 4.0) from the measured font height. */
    static double scaleFor(int fontHeight) {
        double f = fontHeight / (double) REFERENCE_FONT_HEIGHT;
        return Math.max(1.0, Math.min(4.0, f));
    }

    /** @return {@code base} scaled by {@code scale}, rounded, at least 1 for positive input */
    static int scale(int base, double scale) {
        return base <= 0 ? base : Math.max(1, (int) Math.round(base * Math.max(1.0, scale)));
    }

    /** Preferred height: font height plus vertical padding, but never below the 100%-zoom minimum scaled. */
    static int preferredHeight(int fontHeight, double scale) {
        return Math.max(fontHeight + 2 * scale(VERTICAL_PADDING_100, scale), scale(MIN_HEIGHT_100, scale));
    }

    /** Light diameter for a client height: about 70% of the font height, bounded by the available height. */
    static int lightDiameter(int fontHeight, int clientHeight, double scale) {
        int d = Math.max(scale(MIN_LIGHT_100, scale), fontHeight * 7 / 10);
        int avail = clientHeight - 2 * scale(2, scale);
        return Math.max(4, Math.min(d, avail));
    }

    /** Maximum label width in pixels from the average character width. */
    static int maxTextWidth(int avgCharWidth) {
        return Math.max(1, avgCharWidth) * MAX_TEXT_CHARS;
    }

    /** Preferred width: padding, light, then (when text is shown) gap and text, then padding. */
    static int preferredWidth(boolean showText, int textWidth, int lightDiameter, double scale) {
        int pad = scale(PADDING_100, scale);
        int w = pad + lightDiameter + pad;
        if (showText) {
            w += scale(GAP_100, scale) + Math.max(0, textWidth);
        }
        return w;
    }

    /**
     * Shortens {@code text} with a trailing {@code ...} so that {@code measure} of the result is at most
     * {@code maxWidth}. Returns the text unchanged when it fits; never returns null; the ellipsis alone when even
     * one character does not fit.
     */
    static String ellipsize(String text, int maxWidth, ToIntFunction<String> measure) {
        if (text == null || text.isEmpty() || measure.applyAsInt(text) <= maxWidth) {
            return text == null ? "" : text; //$NON-NLS-1$
        }
        int lo = 0;
        int hi = text.length() - 1; // longest prefix length that may fit (strictly shorter than the text)
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (measure.applyAsInt(text.substring(0, mid).stripTrailing() + ELLIPSIS) <= maxWidth) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return text.substring(0, lo).stripTrailing() + ELLIPSIS;
    }
}
