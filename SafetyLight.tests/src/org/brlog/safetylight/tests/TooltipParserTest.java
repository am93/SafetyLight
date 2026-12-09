package org.brlog.safetylight.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;

import org.brlog.safetylight.model.ServerRef;
import org.brlog.safetylight.parse.TooltipParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TooltipParserTest {
    @Test
    void verifiedSampleFormat() {
        ServerRef r = TooltipParser.parse("dev-is.example.test:6555@MyPackage/my.ns.pub:getThing").orElseThrow();
        assertEquals("dev-is.example.test", r.host());
        assertEquals(6555, r.port());
        assertEquals("MyPackage", r.packageName());
        assertEquals("my.ns.pub:getThing", r.assetPath());
        assertEquals("dev-is.example.test:6555", r.hostPort());
    }

    @Test
    void hostIsLowercased() {
        assertEquals("dev-is.example.test", TooltipParser.parse("DEV-IS.Example.TEST:5555@P/a:b").orElseThrow().host());
    }

    @Test
    void ipv4AndIpv6() {
        assertEquals("10.1.2.3", TooltipParser.parse("10.1.2.3:5555@P/a:b").orElseThrow().host());
        ServerRef v6 = TooltipParser.parse("[2001:DB8::1]:5555@P/a:b").orElseThrow();
        assertEquals("[2001:db8::1]", v6.host());
        assertEquals("[2001:db8::1]:5555", v6.hostPort());
        assertTrue(TooltipParser.parse("[::1]:80@P").isPresent());
    }

    @Test
    void packageWithoutAsset() {
        ServerRef r = TooltipParser.parse("h.example.test:1@Pkg").orElseThrow();
        assertEquals("Pkg", r.packageName());
        assertEquals("", r.assetPath());
    }

    @ParameterizedTest
    @ValueSource(strings = { "h.example.test:0@P/a", "h.example.test:65536@P/a", "h.example.test:123456@P/a",
            "h.example.test:-1@P/a", "h.example.test:@P/a", "h.example.test:80x@P/a", "h.example.test:99999999999@P" })
    void badPorts(String s) {
        assertTrue(TooltipParser.parse(s).isEmpty(), s);
    }

    @Test
    void portBounds() {
        assertTrue(TooltipParser.parse("h.example.test:1@P").isPresent());
        assertTrue(TooltipParser.parse("h.example.test:65535@P").isPresent());
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "   ", "no-at-sign:5555", "host@P", "@P", ":5555@P", "host:5555", "host:5555@",
            "ho st:5555@P", "-bad.example.test:5555@P", "bad-.example.test:5555@P", "a..b:5555@P", ".a:5555@P",
            "a.:5555@P", "[::1:5555@P", "[]:5555@P", "[zz::1]:5555@P", "[::1]5555@P", "[:::1]:5555@P", "[1]:5555@P",
            "user@host:5555@P", "http://host:5555@P", "C:\\temp\\file.txt", "/Project/file.txt", "host:5555 @P" })
    void garbageAndOtherEditors(String s) {
        assertTrue(TooltipParser.parse(s).isEmpty(), s);
    }

    @Test
    void nullGivesEmpty() {
        assertEquals(Optional.empty(), TooltipParser.parse(null));
    }

    @Test
    void controlCharactersRejected() {
        assertTrue(TooltipParser.parse("h.example.test:5555@P/a\t:b").isEmpty());
        assertTrue(TooltipParser.parse("h.example.test:5555@P/a\u0000").isEmpty());
        assertTrue(TooltipParser.parse("h.example.test:5555@P/a\u007f").isEmpty());
        assertTrue(TooltipParser.parse("h.example.test:5555@P/\u0085").isEmpty());
        assertTrue(TooltipParser.parse("h.example.test\t:5555@P").isEmpty());
    }

    @Test
    void onlyFirstLineIsParsed() {
        assertEquals("h.example.test:5555",
                TooltipParser.parse("h.example.test:5555@P/a:b\nsecond line\u0000 junk").orElseThrow().hostPort());
        assertEquals("h.example.test:5555", TooltipParser.parse("h.example.test:5555@P/a\r\nmore").orElseThrow().hostPort());
        assertEquals("a:b", TooltipParser.parse("h.example.test:5555@P/a:b\n").orElseThrow().assetPath());
        assertTrue(TooltipParser.parse("title\nh.example.test:5555@P/a:b").isEmpty());
        assertTrue(TooltipParser.parse("\nh.example.test:5555@P").isEmpty());
        // length cap applies to the first line
        assertTrue(TooltipParser.parse("h.example.test:5555@P/" + "a".repeat(2000) + "\nx").isEmpty());
        assertTrue(TooltipParser.parse("h.example.test:5555@P/a\n" + "x".repeat(5000)).isPresent());
    }

    @Test
    void serverAssetDetection() {
        assertTrue(TooltipParser.looksLikeServerAsset("h:5555@P/a"));
        assertTrue(TooltipParser.looksLikeServerAsset("bad host:5555@P/a\nx"));
        assertTrue(TooltipParser.looksLikeServerAsset("h\u00e4.example.test:5555@P"));
        assertFalse(TooltipParser.looksLikeServerAsset("/Project/file.txt"));
        assertFalse(TooltipParser.looksLikeServerAsset("first line\nh:5555@P"));
        assertFalse(TooltipParser.looksLikeServerAsset(null));
        assertFalse(TooltipParser.looksLikeServerAsset(""));
        assertFalse(TooltipParser.looksLikeServerAsset("a".repeat(2000) + "@"));
    }

    @Test
    void hugeInputRejectedQuickly() {
        String huge = "h.example.test:5555@P/" + "a".repeat(2000);
        assertTrue(TooltipParser.parse(huge).isEmpty());
        String atLimit = "h.example.test:5555@P/" + "a".repeat(TooltipParser.MAX_LENGTH - 22);
        assertEquals(TooltipParser.MAX_LENGTH, atLimit.length());
        assertTrue(TooltipParser.parse(atLimit).isPresent());
        assertTrue(TooltipParser.parse("a".repeat(1_000_000)).isEmpty());
    }

    @Test
    void longLabelsAndHostsRejected() {
        assertTrue(TooltipParser.parse("a".repeat(64) + ".example.test:5555@P").isEmpty());
        assertTrue(TooltipParser.parse("a".repeat(63) + ".example.test:5555@P").isPresent());
        String tooLong = ("a".repeat(60) + ".").repeat(5) + "x";
        assertTrue(TooltipParser.parse(tooLong + ":5555@P").isEmpty());
    }

    @Test
    void windowTitleFallback() {
        assertEquals("dev-is.example.test:6555", TooltipParser
                .parseFromTitle("Workspace - dev-is.example.test:6555@MyPackage/my.ns.pub:getThing - Designer")
                .orElseThrow().hostPort());
        assertTrue(TooltipParser.parseFromTitle("[PROD] Workspace - Designer").isEmpty());
        assertTrue(TooltipParser.parseFromTitle(null).isEmpty());
        assertTrue(TooltipParser.parseFromTitle("x@y a@b:1@z").isEmpty());
        assertTrue(TooltipParser.parseFromTitle("a ".repeat(5000)).isEmpty());
    }

    @Test
    void normalizers() {
        assertEquals("a.example.test:5555", TooltipParser.normalizeHostPort("  A.Example.Test:5555 "));
        assertEquals(null, TooltipParser.normalizeHostPort("a.example.test"));
        assertEquals("a.example.test", TooltipParser.normalizeHost("A.Example.test"));
        assertEquals(null, TooltipParser.normalizeHost("a.example.test:5555"));
        assertEquals(null, TooltipParser.normalizeHost("a.example.test:5@x"));
        assertEquals(null, TooltipParser.normalizeHostPort("a.example.test:5@x"));
        assertEquals(null, TooltipParser.normalizeHostPort("a.example.test:0"));
        assertEquals(null, TooltipParser.normalizeHostPort("a.example.test:65536"));
        assertEquals("a.example.test:80", TooltipParser.normalizeHostPort("a.example.test:0080"));
        assertEquals("[::1]:80", TooltipParser.normalizeHostPort("[::1]:80"));
        assertEquals("[2001:db8::1]", TooltipParser.normalizeHost("[2001:DB8::1]"));
        assertEquals(null, TooltipParser.normalizeHost("[::1]x"));
        assertEquals(null, TooltipParser.normalizeHost(null));
        assertEquals(null, TooltipParser.normalizeHost("a b"));
        assertFalse(TooltipParser.parse("a.example.test:5555@P").isEmpty());
    }

    /** Sanity check (NOT a benchmark): 100k parses must finish far below a generous bound. */
    @Test
    void sanityHundredThousandParsesAreFast() {
        String[] inputs = { "dev-is.example.test:6555@MyPackage/my.ns.pub:getThing", "/Project/src/Foo.java",
                "[2001:db8::1]:5555@P/a:b", "welcome" };
        long t0 = System.nanoTime();
        int found = 0;
        for (int i = 0; i < 100_000; i++) {
            if (TooltipParser.parse(inputs[i & 3]).isPresent()) {
                found++;
            }
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertEquals(50_000, found);
        assertTrue(ms < 5_000, "100k parses took " + ms + " ms");
    }
}
