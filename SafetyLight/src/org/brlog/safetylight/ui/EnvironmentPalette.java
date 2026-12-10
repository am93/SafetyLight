package org.brlog.safetylight.ui;

import org.brlog.safetylight.model.Environment;
import org.brlog.safetylight.settings.Contrast;

/**
 * The fixed, SWT-free colour palette of the indicator (0xRRGGBB). Colours are not configurable. Each environment has a
 * {@code centre} (the lighter body of the circle) and a darker shade of the same hue for the {@code edge} (rim).
 *
 * <ul>
 * <li>DEV green, SIT pastel orange, UAT violet, PROD bright red;</li>
 * <li>UNKNOWN neutral grey (violet is taken by UAT). Stale and manual states use the colour of their environment.</li>
 * <li>the lights that are off in the semaphore badge use a dark grey pair ({@link #offCentre}, {@link #offEdge}),
 * clearly darker than the UNKNOWN grey and different from every lit colour.</li>
 * </ul>
 */
final class EnvironmentPalette {
    /** Bump when the look of the badge changes: it is part of the badge file name hash. */
    static final String VERSION = "semaphore-v1"; //$NON-NLS-1$

    private EnvironmentPalette() {
    }

    /** Body colour of the circle. */
    static int centre(Environment e) {
        return switch (e) {
        case DEV -> 0x43A047;
        case SIT -> 0xFFB866;
        case UAT -> 0x9575CD;
        case PROD -> 0xF4210F;
        case UNKNOWN -> 0xB0B0B0;
        };
    }

    /** Darker shade of the same hue, used for the rim. */
    static int edge(Environment e) {
        return switch (e) {
        case DEV -> 0x1B5E20;
        case SIT -> 0xD07A1F;
        case UAT -> 0x512DA8;
        case PROD -> 0x9E0A00;
        case UNKNOWN -> 0x6B6B6B;
        };
    }

    /** Body colour of a light that is off (dark grey). */
    static int offCentre() {
        return 0x5C5C5C;
    }

    /** Rim colour of a light that is off. */
    static int offEdge() {
        return 0x303030;
    }

    /** Background for text based fallbacks (view label, panel): the body colour. */
    static int background(Environment e) {
        return centre(e);
    }

    /** Readable (black or white) text colour on {@link #background}. */
    static int text(Environment e) {
        return Contrast.foregroundFor(background(e));
    }

    /** Perceived brightness 0..255 of a 0xRRGGBB colour (Rec. 601 weights). */
    static double brightness(int rgb) {
        return 0.299 * ((rgb >> 16) & 0xFF) + 0.587 * ((rgb >> 8) & 0xFF) + 0.114 * (rgb & 0xFF);
    }
}
