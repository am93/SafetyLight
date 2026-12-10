package org.brlog.safetylight.ui;

import org.brlog.safetylight.model.Environment;
import org.brlog.safetylight.model.SafetyState;

/**
 * SWT-free rules of the toolbar badge: the item text and the logical size of the semaphore image. Keeping them here
 * makes them unit-testable; the rendering itself is {@link BadgeImages}.
 *
 * <p>Text rules (at most {@link #MAX_CHARS} characters, upper case):
 * <ul>
 * <li>plain state: the environment name, {@code DEV}, {@code SIT}, {@code UAT}, {@code PROD}, {@code UNKNOWN};</li>
 * <li>stale state (last known server, the active editor shows none): the last environment plus {@code ?}, e.g.
 * {@code PROD?}, {@code DEV?} (the colour is the one of the environment), unreadable fallback {@code UNK?};</li>
 * <li>manual override: {@code M:} plus the environment, e.g. {@code M:DEV}; when the active server is more critical than
 * the override the environment plus {@code !}, e.g. {@code PROD!}.</li>
 * </ul>
 */
final class BadgeText {
    /** Logical (100 %) height of the badge: the same as standard toolbar icons. */
    static final int SIZE = 16;
    /** Logical (100 %) width of the badge: four lights of {@link #SIZE} each (DEV, SIT, UAT, PROD). */
    static final int WIDTH = 4 * SIZE;
    static final int MAX_CHARS = 7;
    private static final String LAST_PREFIX = "last: "; //$NON-NLS-1$
    private static final String OVERRIDDEN = " - active server is "; //$NON-NLS-1$

    private BadgeText() {
    }

    /**
     * Text of the badge and of the toolbar item for a state: never null, never blank, never longer than
     * {@link #MAX_CHARS}. It does not depend on the "show text" setting (that one only affects the SafetyView label).
     */
    static String label(SafetyState s) {
        String text;
        if (s.manual()) {
            text = s.label().contains(OVERRIDDEN) ? shortName(s.environment()) + '!'
                    : "M:" + shortName(s.environment()); //$NON-NLS-1$
        } else if (s.stale()) {
            text = staleName(s) + '?';
        } else if (s.environment() == Environment.UNKNOWN) {
            text = "UNKNOWN"; //$NON-NLS-1$
        } else {
            text = s.environment().name();
        }
        if (text.isBlank()) {
            text = "UNKNOWN"; //$NON-NLS-1$
        }
        return text.length() > MAX_CHARS ? text.substring(0, MAX_CHARS) : text;
    }

    /** Environment name, with UNKNOWN shortened so that marker forms fit. */
    private static String shortName(Environment e) {
        return e == Environment.UNKNOWN ? "UNK" : e.name(); //$NON-NLS-1$
    }

    /** UAT/PROD keep their own name when stale; DEV/SIT/UNKNOWN states carry the last environment in the label. */
    private static String staleName(SafetyState s) {
        if (s.environment() != Environment.UNKNOWN) {
            return s.environment().name();
        }
        String l = s.label();
        if (l.regionMatches(true, 0, LAST_PREFIX, 0, LAST_PREFIX.length())) {
            Environment e = Environment.fromName(l.substring(LAST_PREFIX.length()));
            if (e != null) {
                return shortName(e);
            }
        }
        return "UNK"; //$NON-NLS-1$
    }

    /** Pixels for a logical size at a zoom in percent (100, 125, 150, 200, ...), rounded, at least 1. */
    static int scale(int logical, int zoom) {
        int z = zoom <= 0 ? 100 : zoom;
        return Math.max(1, Math.round(logical * z / 100f));
    }

    /** Device zoom in percent from a horizontal DPI (96 = 100 %), rounded to 5 %, clamped to 100..400, 100 if unknown. */
    static int zoomFromDpi(int dpi) {
        if (dpi <= 0) {
            return 100;
        }
        int z = Math.round(dpi * 100f / 96f / 5f) * 5;
        return Math.max(100, Math.min(400, z));
    }

    /** Cache key (and input of the badge file name hash): renderer version plus environment, nothing else. */
    static String key(Environment env) {
        return EnvironmentPalette.VERSION + '|' + env.name();
    }
}
