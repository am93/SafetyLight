package org.brlog.safetylight.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.brlog.safetylight.model.Environment;
import org.brlog.safetylight.model.SafetyState;
import org.brlog.safetylight.model.Source;
import org.brlog.safetylight.settings.ColorProfile;
import org.junit.jupiter.api.Test;

class IndicatorTextTest {
    private static SafetyState st(Environment e, boolean stale, boolean manual, String label) {
        return new SafetyState(e, null, stale, manual, label, Source.EDITOR);
    }

    @Test
    void plainStateIsLightAndLabel() {
        assertEquals("● DEV", IndicatorText.build(st(Environment.DEV, false, false, "DEV"), true, false));
        assertEquals("● PROD", IndicatorText.build(st(Environment.PROD, false, false, "PROD"), true, false));
    }

    @Test
    void lightOnlyWhenTextOffButNeverForStaleOrManual() {
        assertEquals("●", IndicatorText.build(st(Environment.DEV, false, false, "DEV"), false, false));
        assertEquals("● ⚠ PROD (last)",
                IndicatorText.build(st(Environment.PROD, true, false, "PROD (last)"), false, false));
        assertEquals("● DEV (manual)",
                IndicatorText.build(st(Environment.DEV, false, true, "DEV (manual)"), false, false));
    }

    @Test
    void staleAndUnknownGetWarningSign() {
        assertEquals("● ⚠ UAT (last)", IndicatorText.build(st(Environment.UAT, true, false, "UAT (last)"), true, false));
        assertEquals("● ⚠ last: DEV",
                IndicatorText.build(st(Environment.UNKNOWN, true, false, "last: DEV"), true, false));
        assertEquals("● ⚠ no server", IndicatorText.build(SafetyState.NO_SERVER, true, false));
    }

    @Test
    void manualKeepsWordsAndNoWarningWhenKnown() {
        assertEquals("● DEV (manual) - active server is PROD", IndicatorText.build(
                st(Environment.PROD, false, true, "DEV (manual) - active server is PROD"), true, false));
    }

    @Test
    void asciiFallbackHasNoNonAsciiCharacters() {
        String[] out = {
                IndicatorText.build(st(Environment.PROD, true, false, "PROD (last)"), true, true),
                IndicatorText.build(st(Environment.DEV, false, false, "DEV"), true, true),
                IndicatorText.build(st(Environment.DEV, false, false, "DEV"), false, true),
                IndicatorText.build(SafetyState.NO_SERVER, true, true) };
        assertEquals("* ! PROD (last)", out[0]);
        assertEquals("* DEV", out[1]);
        assertEquals("*", out[2]);
        assertEquals("* ! no server", out[3]);
        for (String s : out) {
            assertTrue(s.chars().allMatch(c -> c < 128), s);
        }
    }

    @Test
    void longLabelIsEllipsizedWithinCap() {
        String lbl = "DEV (manual) - active server is PROD and a lot more words that go on and on";
        String t = IndicatorText.build(st(Environment.PROD, false, true, lbl), true, false);
        assertTrue(t.endsWith("..."), t);
        assertTrue(t.length() <= "● ".length() + IndicatorText.MAX_LABEL_CHARS, t);
        assertEquals("abc", IndicatorText.ellipsize("abc", 3));
        assertEquals("ab...", IndicatorText.ellipsize("abcdefgh", 5));
        assertEquals("...", IndicatorText.ellipsize("abcdefgh", 2));
        assertEquals("", IndicatorText.ellipsize(null, 5));
    }

    @Test
    void ellipsisStripsTrailingBlankBeforeDots() {
        assertEquals("ab...", IndicatorText.ellipsize("ab cdefgh", 6));
    }

    @Test
    void textColourIsContrastSafe() {
        // stored low-contrast foreground (yellow on yellow) is replaced; a good one is kept
        assertEquals(0x000000, IndicatorText.textColor(new ColorProfile.Colors(0xF9A825, 0xFFF176, 0)));
        assertEquals(0xFFFFFF, IndicatorText.textColor(new ColorProfile.Colors(0x2E7D32, 0xFFFFFF, 0)));
        for (Environment e : Environment.values()) {
            ColorProfile.Colors c = ColorProfile.defaults().get(e);
            assertEquals(c.foreground(), IndicatorText.textColor(c));
        }
    }
}
