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
    void scaleToZoom() {
        assertEquals(16, BadgeText.scale(16, 100));
        assertEquals(20, BadgeText.scale(16, 125));
        assertEquals(24, BadgeText.scale(16, 150));
        assertEquals(32, BadgeText.scale(16, 200));
        assertEquals(16, BadgeText.scale(16, 0));
        assertEquals(1, BadgeText.scale(1, 10));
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
    void keyDependsOnEnvironmentAndRendererVersionOnly() {
        java.util.Set<String> keys = new java.util.HashSet<>();
        java.util.Set<String> names = new java.util.HashSet<>();
        for (Environment e : Environment.values()) {
            assertTrue(BadgeText.key(e).contains(EnvironmentPalette.VERSION));
            assertEquals(BadgeText.key(e), BadgeText.key(e));
            keys.add(BadgeText.key(e));
            names.add(BadgeFiles.baseName(BadgeText.key(e)));
        }
        assertEquals(5, keys.size());
        assertEquals(5, names.size());
        // a 0.1.5 style key (label|bg|fg) never hashes to a current file name
        assertTrue(!names.contains(BadgeFiles.baseName("DEV|2e7d32|ffffff")));
        assertEquals(16, BadgeText.SIZE);
        assertEquals(64, BadgeText.WIDTH);
        assertEquals("semaphore-v1", EnvironmentPalette.VERSION);
        // at most 5 images x 3 DPI variants must stay well below the file bound
        assertTrue(Environment.values().length * 3 < BadgeFiles.MAX_FILES);
    }
}
