package org.brlog.safetylight.ui;

import org.brlog.safetylight.model.Environment;
import org.brlog.safetylight.model.SafetyState;
import org.brlog.safetylight.settings.ColorProfile;
import org.brlog.safetylight.settings.Contrast;

/**
 * SWT-free text and colour rules of the native-label indicator (toolbar and view). No sizes are computed here: the label
 * is a plain native SWT label and SWT/the OS measure it with the real font and DPI.
 */
final class IndicatorText {
    /** Unicode light and warning sign; the ASCII fallbacks are used when {@code ascii} is requested. */
    static final String LIGHT = "●"; //$NON-NLS-1$
    static final String WARN = "⚠"; //$NON-NLS-1$
    static final String LIGHT_ASCII = "*"; //$NON-NLS-1$
    static final String WARN_ASCII = "!"; //$NON-NLS-1$
    static final String ELLIPSIS = "..."; //$NON-NLS-1$
    /** Maximum length of the state label part (without light and warning sign); longer labels are ellipsized. */
    static final int MAX_LABEL_CHARS = 40;
    /** Minimum contrast of the text against the background (WCAG AA for normal text). */
    static final double MIN_CONTRAST = 4.5;

    private IndicatorText() {
    }

    /** Stale and manual states always show their text: they must never be unmarked, whatever "show text" says. The toolbar item is not affected by it at all (see {@link BadgeText}). */
    static boolean mustShowText(SafetyState s) {
        return s.stale() || s.manual();
    }

    /**
     * Text of the indicator: the light, then (unless text is off) a warning sign for stale or UNKNOWN states, then the
     * possibly ellipsized state label, e.g. {@code ● DEV}, {@code ● ⚠ PROD (last)}. The words "(last)" / "(manual)" / "UNKNOWN"
     * come from the state label itself, so the state stays unmistakable even where the symbols do not render.
     */
    static String build(SafetyState s, boolean showText, boolean ascii) {
        String light = ascii ? LIGHT_ASCII : LIGHT;
        if (!showText && !mustShowText(s)) {
            return light;
        }
        StringBuilder sb = new StringBuilder(light).append(' ');
        if (s.stale() || s.environment() == Environment.UNKNOWN) {
            sb.append(ascii ? WARN_ASCII : WARN).append(' ');
        }
        return sb.append(ellipsize(s.label(), MAX_LABEL_CHARS)).toString();
    }

    /** Shortens {@code text} to at most {@code max} characters, ending in {@code ...}; null becomes empty. */
    static String ellipsize(String text, int max) {
        if (text == null) {
            return ""; //$NON-NLS-1$
        }
        if (text.length() <= max) {
            return text;
        }
        int keep = Math.max(0, max - ELLIPSIS.length());
        return text.substring(0, keep).stripTrailing() + ELLIPSIS;
    }

    /** Text colour: the stored foreground when it has at least 4.5:1 contrast, else black or white. */
    static int textColor(ColorProfile.Colors c) {
        return Contrast.ratio(c.background(), c.foreground()) >= MIN_CONTRAST ? c.foreground()
                : Contrast.foregroundFor(c.background());
    }
}
