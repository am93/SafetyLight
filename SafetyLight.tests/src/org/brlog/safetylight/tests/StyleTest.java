package org.brlog.safetylight.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.brlog.safetylight.mapping.MappingRule;
import org.brlog.safetylight.mapping.RuleKind;
import org.brlog.safetylight.metrics.Metrics;
import org.brlog.safetylight.model.Environment;
import org.brlog.safetylight.parse.TooltipCache;
import org.brlog.safetylight.settings.ColorProfile;
import org.brlog.safetylight.settings.Contrast;
import org.brlog.safetylight.settings.Settings;
import org.brlog.safetylight.settings.SettingsCodec;
import org.junit.jupiter.api.Test;

class StyleTest {
    @Test
    void contrastFunctions() {
        assertEquals(21.0, Contrast.ratio(0x000000, 0xFFFFFF), 0.01);
        assertEquals(1.0, Contrast.ratio(0x123456, 0x123456), 0.0001);
        assertEquals(Contrast.WHITE, Contrast.foregroundFor(0x000000));
        assertEquals(Contrast.BLACK, Contrast.foregroundFor(0xFFFFFF));
        assertEquals(Contrast.BLACK, Contrast.foregroundFor(0xFFFF00));
        assertEquals(Contrast.WHITE, Contrast.foregroundFor(0x0000FF));
        for (int c = 0; c <= 0xFFFFFF; c += 0x010305) {
            int fg = Contrast.foregroundFor(c);
            assertTrue(Contrast.ratio(c, fg) >= 4.5 || (c > 0x555555 && c < 0xAAAAAA && Contrast.ratio(c, fg) >= 4.0),
                    Integer.toHexString(c));
        }
    }

    @Test
    void defaultsAreReadable() {
        ColorProfile p = ColorProfile.defaults();
        for (Environment e : Environment.values()) {
            ColorProfile.Colors c = p.get(e);
            assertTrue(Contrast.ratio(c.background(), c.foreground()) >= 4.5, e + " text contrast");
        }
        ColorProfile.Colors u = p.get(Environment.UNKNOWN);
        assertTrue(Contrast.ratio(u.background(), 0xFFFFFF) >= 4.5, "UNKNOWN is white text on a vivid warning colour");
        assertEquals(Contrast.WHITE, u.foreground());
        assertTrue(u.background() != 0x616161, "no quiet grey");
        assertEquals(0xC62828, p.get(Environment.PROD).background());
        assertEquals(0x2E7D32, p.get(Environment.DEV).background());
    }

    @Test
    void colorRoundTripAndTolerance() {
        ColorProfile p = ColorProfile.defaults().with(Environment.DEV, new ColorProfile.Colors(0x010203, 0x040506, 0x070809));
        assertEquals(p, ColorProfile.decode(p.encode()));
        assertEquals(ColorProfile.defaults(), ColorProfile.decode(null));
        assertEquals(ColorProfile.defaults(), ColorProfile.decode("garbage;;=;DEV=zz,1,2;PROD=1,2;FOO=000000,000000,000000"));
        ColorProfile q = ColorProfile.decode("garbage;DEV=000001,000002,000003;PROD=bad");
        assertEquals(new ColorProfile.Colors(1, 2, 3), q.get(Environment.DEV));
        assertEquals(ColorProfile.defaults().get(Environment.PROD), q.get(Environment.PROD));
        assertEquals(ColorProfile.defaults(), ColorProfile.decode("x".repeat(100_000)));
    }

    @Test
    void rulesRoundTripPreservesOrderAndPipes() {
        List<MappingRule> rules = List.of(new MappingRule(RuleKind.REGEX, "a|b\\.example\\.test:\\d+", Environment.UAT),
                new MappingRule(RuleKind.HOST, "dev-is.example.test", Environment.DEV),
                new MappingRule(RuleKind.HOST_PORT, "dev-is.example.test:5555", Environment.PROD));
        assertEquals(rules, SettingsCodec.decodeRules(SettingsCodec.encodeRules(rules)));
    }

    @Test
    void oldGreyUnknownIsMigratedToWarningColour() {
        ColorProfile q = ColorProfile.decode("UNKNOWN=616161,ffffff,e040fb;DEV=000001,000002,000003");
        assertEquals(ColorProfile.defaults().get(Environment.UNKNOWN), q.get(Environment.UNKNOWN));
        assertEquals(new ColorProfile.Colors(1, 2, 3), q.get(Environment.DEV));
    }

    @Test
    void crlfAndCapAreHandled() {
        List<MappingRule> r = SettingsCodec.decodeRules("HOST|PROD|a.example.test\r\nHOST|DEV|b.example.test\r\n");
        assertEquals(2, r.size());
        assertEquals("a.example.test", r.get(0).pattern());
        assertEquals(2, SettingsCodec.decodeRules("HOST|PROD|a.example.test\rHOST|DEV|b.example.test").size());
        List<MappingRule> many = new java.util.ArrayList<>();
        for (int i = 0; i < SettingsCodec.MAX_RULES + 20; i++) {
            many.add(new MappingRule(RuleKind.HOST, "h" + i + ".example.test", Environment.DEV));
        }
        String enc = SettingsCodec.encodeRules(many);
        assertEquals(SettingsCodec.MAX_RULES, enc.split("\n").length, "encode cap = decode cap");
        assertEquals(SettingsCodec.MAX_RULES, SettingsCodec.decodeRules(enc).size());
    }

    @Test
    void legacyTestTokenMapsToSit() {
        assertEquals(Environment.SIT, Environment.fromName("TEST"));
        assertEquals(Environment.SIT, Environment.fromName(" test "));
        assertEquals(Environment.SIT, Environment.fromName("SIT"));
        List<MappingRule> r = SettingsCodec.decodeRules("HOST|TEST|a.example.test");
        assertEquals(1, r.size());
        assertEquals(Environment.SIT, r.get(0).environment());
        assertEquals("HOST|SIT|a.example.test", SettingsCodec.encodeRules(r));
        ColorProfile q = ColorProfile.decode("TEST=000001,000002,000003");
        assertEquals(new ColorProfile.Colors(1, 2, 3), q.get(Environment.SIT));
        assertTrue(ColorProfile.defaults().encode().contains("SIT="));
        assertFalse(ColorProfile.defaults().encode().contains("TEST="));
    }

    @Test
    void decodeNeverThrowsAndSkipsInvalid() {
        assertTrue(SettingsCodec.decodeRules(null).isEmpty());
        assertTrue(SettingsCodec.decodeRules("").isEmpty());
        assertTrue(SettingsCodec.decodeRules("junk\n||\nHOST|NOPE|a.example.test\nBAD|DEV|x\nREGEX|DEV|(\nHOST|DEV|").isEmpty());
        List<MappingRule> r = SettingsCodec.decodeRules("junk\nHOST|prod|a.example.test\n\nHOST|DEV|bad host\nHOST_PORT|TEST|b.example.test:80");
        assertEquals(2, r.size());
        assertEquals(Environment.PROD, r.get(0).environment());
        assertEquals("b.example.test:80", r.get(1).pattern());
        assertTrue(SettingsCodec.decodeRules("x".repeat(1_000_000)).isEmpty());
    }

    @Test
    void booleansAndDefaults() {
        assertTrue(SettingsCodec.decodeBoolean(null, true));
        assertTrue(SettingsCodec.decodeBoolean("garbage", true));
        assertEquals(false, SettingsCodec.decodeBoolean(" FALSE ", true));
        Settings d = Settings.defaults();
        assertTrue(d.rules().isEmpty(), "default rules are empty: everything UNKNOWN");
        assertFalse(d.titlePrefix(), "title prefix is off by default (unverified)");
        assertTrue(d.showText());
    }

    @Test
    void cacheHitsAndBoundedLru() {
        Metrics m = new Metrics();
        TooltipCache c = new TooltipCache(3, m);
        String a = "a.example.test:1@P/x:y";
        assertTrue(c.parse(a).isPresent());
        assertTrue(c.parse(a).isPresent());
        assertEquals(1, m.parses());
        assertEquals(1, m.cacheHits());
        assertTrue(c.parse("/Project/file.txt").isEmpty());
        assertTrue(c.parse("/Project/file.txt").isEmpty());
        assertEquals(2, m.parses());
        assertEquals(2, m.cacheHits());
        c.parse("b.example.test:1@P");
        c.parse("c.example.test:1@P");
        assertEquals(3, c.size());
        c.parse(a); // touch a: now most recent
        c.parse("d.example.test:1@P"); // evicts the least recently used
        assertEquals(3, c.size());
        long before = m.parses();
        c.parse(a);
        assertEquals(before, m.parses(), "a survived eviction");
        c.parse("/Project/file.txt");
        assertEquals(before + 1, m.parses(), "evicted entry is parsed again");
        assertTrue(c.parse(null).isEmpty());
        c.clear();
        assertEquals(0, c.size());
    }
}
