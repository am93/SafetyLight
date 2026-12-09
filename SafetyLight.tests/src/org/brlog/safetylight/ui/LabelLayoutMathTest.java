package org.brlog.safetylight.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.ToIntFunction;

import org.junit.jupiter.api.Test;

class LabelLayoutMathTest {
    private static final ToIntFunction<String> SEVEN_PER_CHAR = t -> t.length() * 7;

    @Test
    void scaleFollowsFontHeightAndIsClamped() {
        assertEquals(1.0, LabelLayoutMath.scaleFor(8), 1e-9);
        assertEquals(1.0, LabelLayoutMath.scaleFor(16), 1e-9);
        assertEquals(2.0, LabelLayoutMath.scaleFor(32), 1e-9);
        assertEquals(4.0, LabelLayoutMath.scaleFor(500), 1e-9);
        assertEquals(1.0, LabelLayoutMath.scaleFor(0), 1e-9);
    }

    @Test
    void scaleRoundsAndNeverShrinks() {
        assertEquals(22, LabelLayoutMath.scale(22, 1.0));
        assertEquals(33, LabelLayoutMath.scale(22, 1.5));
        assertEquals(44, LabelLayoutMath.scale(22, 2.0));
        assertEquals(22, LabelLayoutMath.scale(22, 0.1));
    }

    @Test
    void heightIsNeverTinyAndScalesWithDpi() {
        assertTrue(LabelLayoutMath.preferredHeight(0, 1.0) >= 22);
        assertEquals(22, LabelLayoutMath.preferredHeight(12, 1.0));
        assertEquals(24, LabelLayoutMath.preferredHeight(16, 1.0)); // font + 2*4 padding wins over the 22 floor
        assertEquals(44, LabelLayoutMath.preferredHeight(24, 2.0));
        assertEquals(48, LabelLayoutMath.preferredHeight(32, 2.0));
        assertTrue(LabelLayoutMath.preferredHeight(32, 2.0) > LabelLayoutMath.preferredHeight(16, 1.0));
    }

    @Test
    void lightIsVisibleAndFitsTheClientHeight() {
        int d = LabelLayoutMath.lightDiameter(16, 24, 1.0);
        assertTrue(d >= 10 && d <= 24, "d=" + d);
        assertTrue(LabelLayoutMath.lightDiameter(32, 48, 2.0) > d);
        assertTrue(LabelLayoutMath.lightDiameter(16, 12, 1.0) <= 12);
        assertTrue(LabelLayoutMath.lightDiameter(16, 0, 1.0) >= 4);
    }

    @Test
    void widthGrowsWithTextAndIsSmallWithout() {
        int d = 11;
        int none = LabelLayoutMath.preferredWidth(false, 999, d, 1.0);
        assertEquals(6 + d + 6, none);
        int dev = LabelLayoutMath.preferredWidth(true, 30, d, 1.0);
        int prod = LabelLayoutMath.preferredWidth(true, 80, d, 1.0);
        assertEquals(6 + d + 6 + 6 + 30, dev);
        assertTrue(prod > dev);
        assertTrue(LabelLayoutMath.preferredWidth(true, 30, 22, 2.0) > dev);
    }

    @Test
    void ellipsizeKeepsShortTextAndCapsLongText() {
        assertEquals("PROD (last)", LabelLayoutMath.ellipsize("PROD (last)", 1000, SEVEN_PER_CHAR));
        assertEquals("", LabelLayoutMath.ellipsize(null, 10, SEVEN_PER_CHAR));
        assertEquals("", LabelLayoutMath.ellipsize("", 10, SEVEN_PER_CHAR));
        String longLabel = "DEV (manual) - active server is PROD";
        int max = 14 * 7;
        String r = LabelLayoutMath.ellipsize(longLabel, max, SEVEN_PER_CHAR);
        assertTrue(r.endsWith("..."), r);
        assertTrue(SEVEN_PER_CHAR.applyAsInt(r) <= max, r);
        assertTrue(longLabel.startsWith(r.substring(0, r.length() - 3)), r);
        // the longest prefix that fits is kept
        assertEquals("DEV (manual)...", LabelLayoutMath.ellipsize(longLabel, 15 * 7, SEVEN_PER_CHAR));
    }

    @Test
    void ellipsizeDegradesToEllipsisWhenNothingFits() {
        assertEquals("...", LabelLayoutMath.ellipsize("PROD", 1, SEVEN_PER_CHAR));
    }

    @Test
    void maxTextWidthUsesAverageCharWidth() {
        assertEquals(30 * 7, LabelLayoutMath.maxTextWidth(7));
        assertTrue(LabelLayoutMath.maxTextWidth(0) > 0);
    }
}
