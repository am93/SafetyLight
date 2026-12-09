package org.brlog.safetylight.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.brlog.safetylight.mapping.MappingRuleSet;
import org.brlog.safetylight.model.Environment;
import org.brlog.safetylight.model.ManualOverride;
import org.brlog.safetylight.model.SafetyState;
import org.brlog.safetylight.model.ServerRef;
import org.brlog.safetylight.model.Source;
import org.brlog.safetylight.state.StateResolver;
import org.junit.jupiter.api.Test;

class BadgeTextTest {
    private static SafetyState st(Environment e, boolean stale, boolean manual, String label) {
        return new SafetyState(e, null, stale, manual, label, Source.EDITOR);
    }

    @Test
    void plainStates() {
        assertEquals("DEV", BadgeText.label(st(Environment.DEV, false, false, "DEV")));
        assertEquals("SIT", BadgeText.label(st(Environment.SIT, false, false, "SIT")));
        assertEquals("UAT", BadgeText.label(st(Environment.UAT, false, false, "UAT")));
        assertEquals("PROD", BadgeText.label(st(Environment.PROD, false, false, "PROD")));
        assertEquals("UNKNOWN", BadgeText.label(st(Environment.UNKNOWN, false, false, "UNKNOWN (unreadable)")));
        assertEquals("UNKNOWN", BadgeText.label(SafetyState.NO_SERVER));
    }

    @Test
    void staleStatesCarryQuestionMark() {
        assertEquals("PROD?", BadgeText.label(st(Environment.PROD, true, false, "PROD (last)")));
        assertEquals("UAT?", BadgeText.label(st(Environment.UAT, true, false, "UAT (last)")));
        assertEquals("DEV?", BadgeText.label(st(Environment.UNKNOWN, true, false, "last: DEV")));
        assertEquals("SIT?", BadgeText.label(st(Environment.UNKNOWN, true, false, "last: SIT")));
        assertEquals("UNK?", BadgeText.label(st(Environment.UNKNOWN, true, false, "last: UNKNOWN")));
        assertEquals("UNK?", BadgeText.label(st(Environment.UNKNOWN, true, false, "garbage")));
    }

    @Test
    void manualStates() {
        assertEquals("M:DEV", BadgeText.label(st(Environment.DEV, false, true, "DEV (manual)")));
        assertEquals("M:PROD", BadgeText.label(st(Environment.PROD, false, true, "PROD (manual)")));
        assertEquals("PROD!",
                BadgeText.label(st(Environment.PROD, false, true, "DEV (manual) - active server is PROD")));
        assertEquals("UNK!",
                BadgeText.label(st(Environment.UNKNOWN, false, true, "DEV (manual) - active server is UNKNOWN")));
    }

    @Test
    void resolverStatesFitAndMatchRules() {
        MappingRuleSet rules = MappingRuleSet.EMPTY;
        for (ManualOverride o : ManualOverride.values()) {
            SafetyState s = StateResolver.resolve(null, null, o, rules);
            assertTrue(BadgeText.label(s).length() <= BadgeText.MAX_CHARS, s.label());
        }
        ServerRef ref = new ServerRef("h", 5555, "Pkg", "ns:svc");
        SafetyState last = new SafetyState(Environment.PROD, ref, false, false, "PROD", Source.EDITOR);
        SafetyState stale = StateResolver.resolve(null, last, ManualOverride.AUTO, rules);
        assertTrue(BadgeText.label(stale).endsWith("?") || stale.environment() == Environment.UNKNOWN);
        assertTrue(BadgeText.label(stale).length() <= BadgeText.MAX_CHARS);
    }

    @Test
    void labelNeverBlankForAnyEnvironmentAndState() {
        String[] labels = { "", " ", "x", "last: DEV", "DEV (manual) - active server is PROD", "garbage" };
        for (Environment e : Environment.values()) {
            for (boolean stale : new boolean[] { false, true }) {
                for (boolean manual : new boolean[] { false, true }) {
                    for (String l : labels) {
                        String t = BadgeText.label(st(e, stale, manual, l));
                        assertTrue(!t.isBlank() && t.length() <= BadgeText.MAX_CHARS, e + "/" + stale + "/" + manual + "/" + l);
                    }
                }
            }
        }
        assertTrue(!BadgeText.label(SafetyState.NO_SERVER).isBlank());
    }

    @Test
    void widthFromCharCount() {
        assertEquals(36, BadgeText.widthLogical(0));
        assertEquals(36, BadgeText.widthLogical(3));
        assertEquals(36, BadgeText.widthLogical(4));
        assertEquals(42, BadgeText.widthLogical(5));
        assertEquals(54, BadgeText.widthLogical(7));
        assertEquals(54, BadgeText.widthLogical(50)); // capped
        assertEquals(16, BadgeText.HEIGHT);
    }

    @Test
    void scaleToZoom() {
        assertEquals(16, BadgeText.scale(16, 100));
        assertEquals(20, BadgeText.scale(16, 125));
        assertEquals(24, BadgeText.scale(16, 150));
        assertEquals(32, BadgeText.scale(16, 200));
        assertEquals(68, BadgeText.scale(54, 125));
        assertEquals(16, BadgeText.scale(16, 0));
        assertEquals(1, BadgeText.scale(1, 10));
    }

    @Test
    void outlineIsDarkerAndKeyDiffers() {
        assertEquals(0x000000, BadgeText.outline(0x000000));
        assertEquals(0x6C0000, BadgeText.outline(0xB40000 + 0x0000));
        assertTrue(BadgeText.outline(0xC62828) < 0xC62828);
        assertNotEquals(BadgeText.key("DEV", 0x2E7D32, 0xFFFFFF), BadgeText.key("DEV", 0x2E7D32, 0x000000));
        assertNotEquals(BadgeText.key("DEV", 1, 2), BadgeText.key("SIT", 1, 2));
        assertEquals(BadgeText.key("DEV", 1, 2), BadgeText.key("DEV", 1, 2));
    }

    @Test
    void zoomFromDpi() {
        assertEquals(100, BadgeText.zoomFromDpi(96));
        assertEquals(125, BadgeText.zoomFromDpi(120));
        assertEquals(150, BadgeText.zoomFromDpi(144));
        assertEquals(200, BadgeText.zoomFromDpi(192));
        assertEquals(100, BadgeText.zoomFromDpi(0));
        assertEquals(100, BadgeText.zoomFromDpi(72));
        assertEquals(400, BadgeText.zoomFromDpi(5000));
    }

    @Test
    void describeOpaqueImage() {
        org.eclipse.swt.graphics.ImageData d = new org.eclipse.swt.graphics.ImageData(10, 6, 24,
                new org.eclipse.swt.graphics.PaletteData(0xFF0000, 0x00FF00, 0x0000FF));
        for (int y = 0; y < 6; y++) {
            for (int x = 0; x < 10; x++) {
                d.setPixel(x, y, 0x2E7D32);
            }
        }
        d.setPixel(5, 3, 0xFFFFFF);
        String s = BadgeImages.describe(d, 0x2E7D32);
        assertTrue(s.startsWith("10x6, depth 24, alphaData=false, alpha=-1, transparentPixel=-1, centre=ffffff, corner=2e7d32"), s);
        assertTrue(s.endsWith("background-coloured pixels=59 of 60"), s);
        assertEquals("none", BadgeImages.describe(null, 0));
    }
}
