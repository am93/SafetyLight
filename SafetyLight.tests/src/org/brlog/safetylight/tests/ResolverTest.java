package org.brlog.safetylight.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.brlog.safetylight.mapping.MappingRule;
import org.brlog.safetylight.mapping.MappingRuleSet;
import org.brlog.safetylight.mapping.RuleKind;
import org.brlog.safetylight.metrics.Metrics;
import org.brlog.safetylight.model.Environment;
import org.brlog.safetylight.model.ManualOverride;
import org.brlog.safetylight.model.SafetyState;
import org.brlog.safetylight.model.ServerRef;
import org.brlog.safetylight.model.Source;
import org.brlog.safetylight.state.Detection;
import org.brlog.safetylight.state.SafetyService;
import org.brlog.safetylight.state.StateResolver;
import org.junit.jupiter.api.Test;

class ResolverTest {
    private static final ServerRef PROD = new ServerRef("prod-is.example.test", 5555, "Pkg", "a:b");
    private static final ServerRef DEVS = new ServerRef("dev-is.example.test", 5555, "Pkg", "a:b");
    private static final MappingRuleSet RULES = MappingRuleSet.build(
            List.of(new MappingRule(RuleKind.HOST, "prod-is.example.test", Environment.PROD),
                    new MappingRule(RuleKind.HOST, "dev-is.example.test", Environment.DEV)));

    @Test
    void severityOrder() {
        assertTrue(Environment.PROD.isMoreCriticalThan(Environment.UAT));
        assertTrue(Environment.UAT.isMoreCriticalThan(Environment.UNKNOWN));
        assertTrue(Environment.UNKNOWN.isMoreCriticalThan(Environment.TEST));
        assertTrue(Environment.TEST.isMoreCriticalThan(Environment.DEV));
        assertFalse(Environment.DEV.isMoreCriticalThan(Environment.DEV));
        assertEquals(Environment.UAT, Environment.fromName(" uat "));
        assertNull(Environment.fromName("nope"));
        assertNull(Environment.fromName(null));
    }

    @Test
    void neverSeenServerIsUnknownNoServer() {
        SafetyState s = StateResolver.resolve(Detection.NONE, null, ManualOverride.AUTO, RULES);
        assertEquals(Environment.UNKNOWN, s.environment());
        assertEquals("no server", s.label());
        assertSame(SafetyState.NO_SERVER, StateResolver.resolve(null, null, null, null));
    }

    @Test
    void activeEditorWithServer() {
        SafetyState s = StateResolver.resolve(Detection.of(PROD, Source.EDITOR), null, ManualOverride.AUTO, RULES);
        assertEquals(Environment.PROD, s.environment());
        assertEquals("PROD", s.label());
        assertFalse(s.stale());
        assertEquals(Source.EDITOR, s.source());
    }

    @Test
    void unmappedServerIsUnknownNotDev() {
        SafetyState s = StateResolver.resolve(Detection.of(PROD, Source.EDITOR), null, ManualOverride.AUTO,
                MappingRuleSet.EMPTY);
        assertEquals(Environment.UNKNOWN, s.environment());
        assertEquals("UNKNOWN", s.label());
    }

    @Test
    void editorWithoutServerKeepsLastProdMarkedStale() {
        SafetyState last = StateResolver.resolve(Detection.of(PROD, Source.EDITOR), null, null, RULES);
        SafetyState s = StateResolver.resolve(Detection.NONE, last, ManualOverride.AUTO, RULES);
        assertEquals(Environment.PROD, s.environment());
        assertTrue(s.stale());
        assertEquals("PROD (last)", s.label());
        assertEquals(PROD, s.server());
        // stays stale and equal on repeated detections
        assertEquals(s, StateResolver.resolve(Detection.NONE, s, ManualOverride.AUTO, RULES));
    }

    @Test
    void staleStateFollowsRuleChanges() {
        SafetyState last = StateResolver.resolve(Detection.of(PROD, Source.EDITOR), null, null, RULES);
        SafetyState s = StateResolver.resolve(Detection.NONE, last, ManualOverride.AUTO, MappingRuleSet.EMPTY);
        assertEquals(Environment.UNKNOWN, s.environment());
        assertEquals("last: UNKNOWN", s.label());
        assertTrue(s.stale());
    }

    @Test
    void staleDevNeverShowsDevColour() {
        SafetyState last = StateResolver.resolve(Detection.of(DEVS, Source.EDITOR), null, null, RULES);
        SafetyState s = StateResolver.resolve(Detection.NONE, last, ManualOverride.AUTO, RULES);
        assertEquals(Environment.UNKNOWN, s.environment());
        assertEquals("last: DEV", s.label());
        assertTrue(s.stale());
        assertEquals(DEVS, s.server());
    }

    @Test
    void staleTestUatProd() {
        ServerRef t = new ServerRef("t.example.test", 1, "P", "");
        ServerRef u = new ServerRef("u.example.test", 1, "P", "");
        MappingRuleSet rs = MappingRuleSet.build(List.of(new MappingRule(RuleKind.HOST, "t.example.test", Environment.TEST),
                new MappingRule(RuleKind.HOST, "u.example.test", Environment.UAT)));
        SafetyState st = StateResolver.resolve(Detection.NONE,
                StateResolver.resolve(Detection.of(t, Source.EDITOR), null, null, rs), null, rs);
        assertEquals(Environment.UNKNOWN, st.environment());
        assertEquals("last: TEST", st.label());
        SafetyState su = StateResolver.resolve(Detection.NONE,
                StateResolver.resolve(Detection.of(u, Source.EDITOR), null, null, rs), null, rs);
        assertEquals(Environment.UAT, su.environment());
        assertEquals("UAT (last)", su.label());
    }

    @Test
    void unparseableServerEditorIsUnknownNotStale() {
        SafetyState last = StateResolver.resolve(Detection.of(DEVS, Source.EDITOR), null, null, RULES);
        SafetyState s = StateResolver.resolve(Detection.UNPARSEABLE, last, ManualOverride.AUTO, RULES);
        assertEquals(Environment.UNKNOWN, s.environment());
        assertFalse(s.stale());
        assertNull(s.server());
        assertEquals("UNKNOWN (unreadable)", s.label());
    }

    @Test
    void manualDevDoesNotHideProd() {
        SafetyState s = StateResolver.resolve(Detection.of(PROD, Source.EDITOR), null, ManualOverride.DEV, RULES);
        assertEquals(Environment.PROD, s.environment());
        assertTrue(s.manual());
        assertEquals("DEV (manual) - active server is PROD", s.label());
        assertEquals(PROD, s.server());
    }

    @Test
    void manualProdOnDevStaysProd() {
        SafetyState s = StateResolver.resolve(Detection.of(DEVS, Source.EDITOR), null, ManualOverride.PROD, RULES);
        assertEquals(Environment.PROD, s.environment());
        assertEquals("PROD (manual)", s.label());
        SafetyState same = StateResolver.resolve(Detection.of(PROD, Source.EDITOR), null, ManualOverride.PROD, RULES);
        assertEquals("PROD (manual)", same.label());
    }

    @Test
    void manualDevOnUnparseableOrUnmappedShowsUnknown() {
        SafetyState u = StateResolver.resolve(Detection.UNPARSEABLE, null, ManualOverride.DEV, RULES);
        assertEquals(Environment.UNKNOWN, u.environment());
        assertEquals("DEV (manual) - active server is UNKNOWN", u.label());
        SafetyState unmapped = StateResolver.resolve(Detection.of(PROD, Source.EDITOR), null, ManualOverride.TEST,
                MappingRuleSet.EMPTY);
        assertEquals(Environment.UNKNOWN, unmapped.environment());
        // no server in the active editor: the manual choice is shown as is
        assertEquals(Environment.DEV,
                StateResolver.resolve(Detection.NONE, null, ManualOverride.DEV, RULES).environment());
    }

    @Test
    void manualOverrideWinsAndIsLabelled() {
        SafetyState s = StateResolver.resolve(Detection.of(DEVS, Source.EDITOR), null, ManualOverride.PROD, RULES);
        assertEquals(Environment.PROD, s.environment());
        assertTrue(s.manual());
        assertEquals("PROD (manual)", s.label());
        assertEquals(Source.MANUAL, s.source());
        assertEquals(DEVS, s.server());
        SafetyState noServer = StateResolver.resolve(Detection.NONE, null, ManualOverride.TEST, RULES);
        assertEquals("TEST (manual)", noServer.label());
        assertNull(noServer.server());
    }

    @Test
    void serviceNotifiesOnlyOnChange() {
        SafetyService svc = new SafetyService(new Metrics());
        svc.setRules(RULES);
        List<SafetyState> seen = new ArrayList<>();
        svc.addListener(seen::add);
        svc.onDetection(Detection.of(PROD, Source.EDITOR));
        svc.onDetection(Detection.of(PROD, Source.EDITOR));
        assertEquals(1, seen.size());
        svc.onDetection(Detection.NONE);
        assertEquals(2, seen.size());
        assertTrue(seen.get(1).stale());
        svc.onDetection(Detection.NONE);
        assertEquals(2, seen.size());
        svc.setOverride(ManualOverride.DEV);
        assertEquals("DEV (manual)", svc.current().label());
        svc.setOverride(ManualOverride.AUTO);
        assertEquals("PROD (last)", svc.current().label(), "back to auto restores last known server");
        svc.onDetection(Detection.of(DEVS, Source.EDITOR));
        assertEquals(Environment.DEV, svc.current().environment());
        svc.setRules(MappingRuleSet.EMPTY);
        assertEquals(Environment.UNKNOWN, svc.current().environment());
        assertEquals(6, seen.size());
    }

    @Test
    void faultyListenerDoesNotBreakOthers() {
        SafetyService svc = new SafetyService(new Metrics());
        List<SafetyState> seen = new ArrayList<>();
        svc.addListener(s -> {
            throw new IllegalStateException("boom");
        });
        svc.addListener(seen::add);
        svc.onDetection(Detection.of(PROD, Source.EDITOR));
        assertEquals(1, seen.size());
        assertEquals(2, svc.listenerCount());
    }

    @Test
    void diagnosticsContainNoSecrets() {
        Metrics m = new Metrics();
        SafetyService svc = new SafetyService(m);
        svc.setRules(RULES);
        m.event();
        m.parsed();
        m.cacheHit();
        m.repaint();
        m.addNanos(5000);
        svc.onDetection(Detection.of(PROD, Source.EDITOR));
        String d = svc.diagnostics();
        assertTrue(d.contains("events seen: 1"));
        assertTrue(d.contains("tooltip parses: 1"));
        assertTrue(d.contains("cache hits: 1"));
        assertTrue(d.contains("repaints: 1"));
        assertTrue(d.contains("mapping rules: 2"));
        assertTrue(d.contains("PROD"));
        assertFalse(d.contains("example.test"), d);
        assertFalse(d.contains("5555"), d);
        assertFalse(d.contains("Pkg"), d);
        assertFalse(d.contains("a:b"), d);
    }
}
