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
}
