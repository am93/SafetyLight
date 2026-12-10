package org.brlog.safetylight.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.HashSet;
import java.util.Set;

import org.brlog.safetylight.model.Environment;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageLoader;
import org.junit.jupiter.api.Test;

class EnvironmentPaletteTest {
    @Test
    void edgeIsDarkerThanCentreForEveryEnvironment() {
        for (Environment e : Environment.values()) {
            assertTrue(EnvironmentPalette.brightness(EnvironmentPalette.edge(e)) < EnvironmentPalette.brightness(
                    EnvironmentPalette.centre(e)) - 30, e.name());
        }
    }

    @Test
    void allFiveColoursAreDistinct() {
        Set<Integer> centres = new HashSet<>();
        Set<Integer> edges = new HashSet<>();
        for (Environment e : Environment.values()) {
            centres.add(EnvironmentPalette.centre(e));
            edges.add(EnvironmentPalette.edge(e));
        }
        assertEquals(5, centres.size());
        assertEquals(5, edges.size());
    }

    @Test
    void huesMatchTheEnvironments() {
        assertTrue(g(Environment.DEV) > r(Environment.DEV) && g(Environment.DEV) > b(Environment.DEV), "DEV green");
        assertTrue(r(Environment.SIT) > g(Environment.SIT) && g(Environment.SIT) > b(Environment.SIT), "SIT orange");
        assertTrue(b(Environment.UAT) > g(Environment.UAT) && r(Environment.UAT) > g(Environment.UAT), "UAT violet");
        assertTrue(r(Environment.PROD) > 200 && g(Environment.PROD) < 80 && b(Environment.PROD) < 80, "PROD red");
        assertTrue(Math.abs(r(Environment.UNKNOWN) - g(Environment.UNKNOWN)) < 8
                && Math.abs(g(Environment.UNKNOWN) - b(Environment.UNKNOWN)) < 8, "UNKNOWN grey");
    }

    private static int r(Environment e) {
        return (EnvironmentPalette.centre(e) >> 16) & 0xFF;
    }

    private static int g(Environment e) {
        return (EnvironmentPalette.centre(e) >> 8) & 0xFF;
    }

    private static int b(Environment e) {
        return EnvironmentPalette.centre(e) & 0xFF;
    }

    private static final int[] HEIGHTS = { 16, 24, 32 };

    /** Pixel at the centre of light {@code i} in a 4h x h image. */
    private static int lightCentre(int[] px, int i, int w, int h) {
        return px[(h / 2) * w + (int) BadgeRaster.centreX(i, w)];
    }

    private static int rgb(int argb) {
        return argb & 0xFFFFFF;
    }

    private static int dist(int a, int b) {
        int d = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            d += Math.abs(((a >> shift) & 0xFF) - ((b >> shift) & 0xFF));
        }
        return d;
    }

    @Test
    void offGreyIsDarkAndDistinctFromUnknownAndLitColours() {
        int off = EnvironmentPalette.offCentre();
        assertTrue(Math.abs(((off >> 16) & 0xFF) - (off & 0xFF)) < 4, "grey");
        assertTrue(EnvironmentPalette.brightness(EnvironmentPalette.offEdge()) < EnvironmentPalette.brightness(off) - 30);
        assertTrue(EnvironmentPalette.brightness(EnvironmentPalette.centre(Environment.UNKNOWN))
                - EnvironmentPalette.brightness(off) > 50, "visibly darker than UNKNOWN");
        for (Environment e : Environment.values()) {
            assertNotEquals(off, EnvironmentPalette.centre(e));
            assertNotEquals(EnvironmentPalette.offEdge(), EnvironmentPalette.edge(e));
            assertTrue(dist(off, EnvironmentPalette.centre(e)) > 60, "off differs from lit " + e);
        }
    }

    @Test
    void semaphoreHasFourLightsInOrderAndOnlyTheActiveOneIsLit() {
        Environment[] order = { Environment.DEV, Environment.SIT, Environment.UAT, Environment.PROD };
        assertEquals(java.util.List.of(order), java.util.List.of(BadgeRaster.ORDER));
        for (int h : HEIGHTS) {
            int w = 4 * h;
            for (Environment active : Environment.values()) {
                int[] px = BadgeRaster.argb(active, w, h);
                assertEquals(w * h, px.length);
                for (int i = 0; i < 4; i++) {
                    int c = lightCentre(px, i, w, h);
                    assertEquals(255, c >>> 24, "light opaque");
                    int expected = order[i] == active ? EnvironmentPalette.centre(active) : EnvironmentPalette.offCentre();
                    int other = order[i] == active ? EnvironmentPalette.offCentre() : EnvironmentPalette.centre(order[i]);
                    // centre pixel is the body colour plus a little shading towards the rim colour
                    assertTrue(dist(rgb(c), expected) < dist(rgb(c), other), "light " + order[i] + " for active " + active
                            + " at " + h);
                    assertTrue(dist(rgb(c), expected) < 60, "close to the expected colour");
                }
            }
        }
    }

    @Test
    void unknownLeavesAllFourLightsOffAndLitOnesAreNotGrey() {
        int h = 32;
        int w = 128;
        int[] px = BadgeRaster.argb(Environment.UNKNOWN, w, h);
        for (int i = 0; i < 4; i++) {
            assertTrue(dist(rgb(lightCentre(px, i, w, h)), EnvironmentPalette.offCentre()) < 40, "off " + i);
        }
        for (Environment e : BadgeRaster.ORDER) {
            int[] lit = BadgeRaster.argb(e, w, h);
            int litCount = 0;
            for (int i = 0; i < 4; i++) {
                if (dist(rgb(lightCentre(lit, i, w, h)), EnvironmentPalette.offCentre()) > 60) {
                    litCount++;
                    assertEquals(e, BadgeRaster.ORDER[i]);
                }
            }
            assertEquals(1, litCount, "exactly one lit light for " + e);
        }
    }

    @Test
    void rasterIsTransparentBetweenLightsWithAntiAliasedDarkerRim() {
        for (int h : HEIGHTS) {
            int w = 4 * h;
            for (Environment e : Environment.values()) {
                int[] px = BadgeRaster.argb(e, w, h);
                assertEquals(0, px[0] >>> 24, "corner transparent " + e);
                assertEquals(0, px[w * h - 1] >>> 24, "corner transparent " + e);
                assertEquals(0, px[w - 1] >>> 24, "corner transparent " + e);
                // the boundary between two cells, on the middle row, is a gap
                for (int i = 1; i < 4; i++) {
                    assertEquals(0, px[(h / 2) * w + i * h] >>> 24, "gap before light " + i + " (" + e + ", h=" + h + ")");
                }
                int mid = h / 2;
                int opaque = 0;
                int partial = 0;
                for (int p : px) {
                    int a = p >>> 24;
                    if (a == 255) {
                        opaque++;
                    } else if (a > 0) {
                        partial++;
                    }
                }
                double r = BadgeRaster.radius(w, h);
                assertTrue(opaque > 0.6 * 4 * Math.PI * r * r, "lights are filled");
                assertTrue(partial > 0, "anti-aliased edge");
                for (int i = 0; i < 4; i++) {
                    int c = lightCentre(px, i, w, h);
                    int rim = 0;
                    int from = (int) (BadgeRaster.centreX(i, w) - h / 2.0);
                    for (int x = from; x < from + h; x++) {
                        if ((px[mid * w + x] >>> 24) == 255) {
                            rim = px[mid * w + x];
                            break;
                        }
                    }
                    assertTrue(EnvironmentPalette.brightness(rgb(rim)) < EnvironmentPalette.brightness(rgb(c)),
                            "rim darker than centre, light " + i + " " + e);
                }
            }
        }
    }

    @Test
    void lightsAreEvenlySpaced() {
        for (int h : HEIGHTS) {
            int w = 4 * h;
            for (int i = 0; i < 4; i++) {
                assertEquals(h * (i + 0.5), BadgeRaster.centreX(i, w), 1e-9);
            }
            assertTrue(2 * BadgeRaster.radius(w, h) < h, "gap between neighbours");
        }
    }

    @Test
    void imageDataHasSemaphoreSizeAndKeepsAlphaThroughPngRoundTrip() throws Exception {
        int[][] sizes = { { 100, 64, 16 }, { 150, 96, 24 }, { 200, 128, 32 } };
        for (int[] s : sizes) {
            for (Environment e : Environment.values()) {
                ImageData d = BadgeImages.render(e, s[0]);
                assertEquals(s[1], d.width);
                assertEquals(s[2], d.height);
                assertTrue(d.alphaData != null);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                ImageLoader l = new ImageLoader();
                l.data = new ImageData[] { d };
                l.save(out, SWT.IMAGE_PNG);
                ImageData back = new ImageLoader().load(new ByteArrayInputStream(out.toByteArray()))[0];
                assertEquals(s[1], back.width);
                assertEquals(s[2], back.height);
                assertEquals(SWT.TRANSPARENCY_ALPHA, back.getTransparencyType(), e.name());
                assertEquals(0, back.getAlpha(0, 0), "corner stays transparent " + e);
                for (int i = 0; i < 4; i++) {
                    int cx = (int) BadgeRaster.centreX(i, s[1]);
                    assertEquals(255, back.getAlpha(cx, s[2] / 2), "light opaque " + e);
                }
                int partial = 0;
                for (int y = 0; y < back.height; y++) {
                    for (int x = 0; x < back.width; x++) {
                        int a = back.getAlpha(x, y);
                        if (a > 0 && a < 255) {
                            partial++;
                        }
                    }
                }
                assertTrue(partial > 0, "anti-aliased alpha survives PNG");
                // lit light differs from the first off light after the round trip
                int litIndex = java.util.List.of(BadgeRaster.ORDER).indexOf(e);
                if (litIndex >= 0) {
                    int other = litIndex == 0 ? 1 : 0;
                    assertNotEquals(back.getPixel((int) BadgeRaster.centreX(litIndex, s[1]), s[2] / 2),
                            back.getPixel((int) BadgeRaster.centreX(other, s[1]), s[2] / 2));
                }
            }
        }
    }
}
