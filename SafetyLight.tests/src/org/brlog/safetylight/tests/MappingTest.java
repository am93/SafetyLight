package org.brlog.safetylight.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.brlog.safetylight.mapping.MappingRule;
import org.brlog.safetylight.mapping.MappingRuleSet;
import org.brlog.safetylight.mapping.RuleKind;
import org.brlog.safetylight.model.Environment;
import org.brlog.safetylight.model.ServerRef;
import org.junit.jupiter.api.Test;

class MappingTest {
    private static ServerRef ref(String host, int port) {
        return new ServerRef(host, port, "P", "a:b");
    }

    private static MappingRule r(RuleKind k, String p, Environment e) {
        return new MappingRule(k, p, e);
    }

    @Test
    void unmappedIsUnknownNeverDev() {
        assertEquals(Environment.UNKNOWN, MappingRuleSet.EMPTY.resolve(ref("dev-is.example.test", 5555)));
        MappingRuleSet s = MappingRuleSet.build(List.of(r(RuleKind.HOST, "other.example.test", Environment.DEV)));
        assertEquals(Environment.UNKNOWN, s.resolve(ref("dev-is.example.test", 5555)));
        assertEquals(Environment.UNKNOWN, s.resolve(null));
    }

    @Test
    void mostCriticalMatchingRuleWinsRegardlessOfKind() {
        MappingRuleSet s = MappingRuleSet.build(List.of(
                r(RuleKind.REGEX, ".*", Environment.TEST),
                r(RuleKind.HOST, "is.example.test", Environment.UAT),
                r(RuleKind.HOST_PORT, "is.example.test:5555", Environment.PROD)));
        assertEquals(Environment.PROD, s.resolve(ref("is.example.test", 5555)));
        assertEquals(Environment.UAT, s.resolve(ref("is.example.test", 6666)));
        assertEquals(Environment.TEST, s.resolve(ref("x.example.test", 5555)));
    }

    @Test
    void conflictsResolveToMoreCriticalIndependentOfOrder() {
        MappingRuleSet s = MappingRuleSet.build(List.of(r(RuleKind.HOST, "a.example.test", Environment.DEV),
                r(RuleKind.HOST, "a.example.test", Environment.PROD),
                r(RuleKind.REGEX, "b.*", Environment.DEV), r(RuleKind.REGEX, "b.*", Environment.UAT)));
        assertEquals(Environment.PROD, s.resolve(ref("a.example.test", 1)));
        assertEquals(Environment.UAT, s.resolve(ref("b.example.test", 1)));
        MappingRuleSet rev = MappingRuleSet.build(List.of(r(RuleKind.HOST, "a.example.test", Environment.PROD),
                r(RuleKind.HOST, "a.example.test", Environment.DEV)));
        assertEquals(Environment.PROD, rev.resolve(ref("a.example.test", 1)));
        assertEquals(1, s.warnings().stream().filter(w -> w.contains("conflicts")).count());
    }

    @Test
    void broadHostRuleCannotMaskSpecificRegexProd() {
        MappingRuleSet s = MappingRuleSet.build(List.of(r(RuleKind.HOST, "host.example.test", Environment.DEV),
                r(RuleKind.REGEX, "host\\.example\\.test:6666", Environment.PROD)));
        assertEquals(Environment.PROD, s.resolve(ref("host.example.test", 6666)));
        assertEquals(Environment.DEV, s.resolve(ref("host.example.test", 5555)));
        MappingRuleSet s2 = MappingRuleSet.build(List.of(r(RuleKind.HOST, "host.example.test", Environment.PROD),
                r(RuleKind.HOST_PORT, "host.example.test:5555", Environment.DEV)));
        assertEquals(Environment.PROD, s2.resolve(ref("host.example.test", 5555)));
    }

    @Test
    void duplicateAndConflictWarnings() {
        MappingRuleSet s = MappingRuleSet.build(List.of(r(RuleKind.HOST, "a.example.test", Environment.DEV),
                r(RuleKind.HOST, "A.example.test", Environment.DEV),
                r(RuleKind.HOST_PORT, "a.example.test:1", Environment.TEST),
                r(RuleKind.HOST_PORT, "a.example.test:1", Environment.PROD)));
        assertEquals(2, s.warnings().size(), s.warnings().toString());
        assertTrue(s.warnings().get(0).contains("duplicates rule 1"));
        assertTrue(s.warnings().get(1).contains("conflicts with rule 3"));
        assertEquals(4, s.size());
        assertTrue(MappingRuleSet.EMPTY.warnings().isEmpty());
    }

    @Test
    void caseInsensitive() {
        MappingRuleSet s = MappingRuleSet.build(List.of(r(RuleKind.HOST_PORT, "DEV-IS.Example.Test:5555", Environment.DEV),
                r(RuleKind.HOST, "PROD.example.TEST", Environment.PROD),
                r(RuleKind.REGEX, "UAT-.*\\.EXAMPLE\\.test:\\d+", Environment.UAT)));
        assertEquals(Environment.DEV, s.resolve(ref("dev-is.example.test", 5555)));
        assertEquals(Environment.PROD, s.resolve(ref("prod.example.test", 1)));
        assertEquals(Environment.UAT, s.resolve(ref("uat-1.example.test", 7)));
    }

    @Test
    void regexUsesFullMatchSemantics() {
        MappingRuleSet s = MappingRuleSet.build(List.of(r(RuleKind.REGEX, "dev", Environment.DEV),
                r(RuleKind.REGEX, "dev-is\\.example\\.test", Environment.TEST)));
        assertEquals(Environment.UNKNOWN, s.resolve(ref("dev-is.example.test", 5555)));
        MappingRuleSet s2 = MappingRuleSet.build(List.of(r(RuleKind.REGEX, "dev-is\\.example\\.test:5555", Environment.DEV)));
        assertEquals(Environment.DEV, s2.resolve(ref("dev-is.example.test", 5555)));
        assertEquals(Environment.UNKNOWN, s2.resolve(ref("dev-is.example.test", 55555)));
    }

    @Test
    void invalidRulesRejectedWithMessage() {
        assertNotNull(MappingRule.validate(RuleKind.REGEX, "(unclosed"));
        assertTrue(MappingRule.validate(RuleKind.REGEX, "(unclosed").startsWith("Invalid regular expression"));
        assertNotNull(MappingRule.validate(RuleKind.HOST_PORT, "nohostport"));
        assertNotNull(MappingRule.validate(RuleKind.HOST, "a:5555"));
        assertTrue(MappingRule.validate(RuleKind.HOST, "a.example.test:5555").contains("port"));
        assertTrue(MappingRule.validate(RuleKind.HOST, "a.example.test:5@x").contains("port"));
        assertTrue(MappingRule.validate(RuleKind.HOST, "[::1]:5555").contains("port"));
        assertNotNull(MappingRule.validate(RuleKind.HOST_PORT, "h.example.test:5@pkg/x"));
        assertNotNull(MappingRule.validate(RuleKind.HOST_PORT, "h.example.test:5:6"));
        assertNull(MappingRule.validate(RuleKind.HOST_PORT, "[::1]:5555"));
        assertNull(MappingRule.validate(RuleKind.HOST, "a.example.test"));
        assertNotNull(MappingRule.validate(RuleKind.HOST, ""));
        assertNotNull(MappingRule.validate(RuleKind.REGEX, "x".repeat(300)));
        assertNotNull(MappingRule.validate(RuleKind.REGEX, "a\nb"));
        assertNull(MappingRule.validate(RuleKind.HOST, "[::1]"));
        MappingRuleSet s = MappingRuleSet.build(List.of(r(RuleKind.REGEX, "(unclosed", Environment.PROD),
                r(RuleKind.HOST, "ok.example.test", Environment.DEV)));
        assertEquals(1, s.size());
        assertEquals(1, s.errors().size());
        assertTrue(s.errors().get(0).startsWith("Rule 1:"));
        assertEquals(Environment.DEV, s.resolve(ref("ok.example.test", 1)));
    }

    @Test
    void redosPatternIsBoundedAndTreatedAsNoMatch() {
        MappingRuleSet s = MappingRuleSet.build(List.of(r(RuleKind.REGEX, "(a+)+b", Environment.PROD),
                r(RuleKind.REGEX, ".*", Environment.TEST)));
        long t0 = System.nanoTime();
        Environment e = s.resolve(ref("a".repeat(60) + ".example.test", 5555));
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertEquals(Environment.TEST, e, "evil rule gives up, next rule is tried");
        assertTrue(ms < 2_000, "took " + ms + " ms");
    }

    @Test
    void abortedRegexIsCountedAndNoMatch() {
        long before = MappingRuleSet.regexAborts();
        MappingRuleSet s = MappingRuleSet.build(List.of(r(RuleKind.REGEX, "(.*a){12}b", Environment.PROD)));
        assertEquals(Environment.UNKNOWN, s.resolve(ref("a".repeat(60) + ".example.test", 5555)));
        assertTrue(MappingRuleSet.regexAborts() > before, "abort is counted");
    }

    @Test
    void ipv6HostRule() {
        MappingRuleSet s = MappingRuleSet.build(List.of(r(RuleKind.HOST, "[2001:DB8::1]", Environment.UAT)));
        assertEquals(Environment.UAT, s.resolve(ref("[2001:db8::1]", 5555)));
    }

    @Test
    void nullSafety() {
        assertEquals(0, MappingRuleSet.build(null).size());
        assertEquals(0, MappingRuleSet.build(java.util.Arrays.asList((MappingRule) null)).size());
    }
}
