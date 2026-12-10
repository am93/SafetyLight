package org.brlog.safetylight.ui;

import org.brlog.safetylight.model.Environment;

/**
 * SWT-free software renderer of the horizontal semaphore badge: a {@code width x height} ARGB pixel array (straight,
 * non-premultiplied alpha) with {@link #LIGHTS} circles evenly spaced left to right, in the order DEV, SIT, UAT, PROD.
 * The light of the active environment is lit (its {@code centre}/{@code edge} palette colours), the others use the
 * dark grey "off" pair. Each circle has an anti-aliased edge (4x4 supersampling), a subtle radial gradient from the
 * {@code centre} colour (highlight slightly up-left) to a rim of the darker {@code edge} colour. Pixels outside the
 * circles are fully transparent (alpha 0); the colour of the anti-aliased edge pixels is the rim colour, so no halo
 * appears. Pure arithmetic: no Display, no GC, deterministic and unit-testable.
 */
final class BadgeRaster {
    /** The lights, left to right. UNKNOWN has no light: with it all four are off. */
    static final Environment[] ORDER = { Environment.DEV, Environment.SIT, Environment.UAT, Environment.PROD };
    static final int LIGHTS = ORDER.length;
    private static final int SS = 4;

    private BadgeRaster() {
    }

    /** Horizontal centre (in pixels) of light {@code index} in an image of the given width. */
    static double centreX(int index, int width) {
        return (index + 0.5) * width / LIGHTS;
    }

    /** Radius (in pixels) of a light in an image of the given size (small margin so the rim is not clipped). */
    static double radius(int width, int height) {
        double cell = Math.min(width / (double) LIGHTS, height);
        return cell / 2.0 - Math.max(0.75, cell / 12.0);
    }

    /** @return {@code width*height} ARGB values, row by row; {@code active} is the lit light (none for UNKNOWN) */
    static int[] argb(Environment active, int width, int height) {
        int w = Math.max(1, width);
        int h = Math.max(1, height);
        int[] out = new int[w * h];
        double r = radius(w, h);
        double cy = h / 2.0;
        for (int i = 0; i < LIGHTS; i++) {
            boolean lit = ORDER[i] == active;
            int centre = lit ? EnvironmentPalette.centre(active) : EnvironmentPalette.offCentre();
            int edge = lit ? EnvironmentPalette.edge(active) : EnvironmentPalette.offEdge();
            double cx = centreX(i, w);
            int x0 = Math.max(0, (int) Math.floor(cx - r) - 1);
            int x1 = Math.min(w - 1, (int) Math.ceil(cx + r) + 1);
            for (int y = 0; y < h; y++) {
                for (int x = x0; x <= x1; x++) {
                    paint(out, w, x, y, cx, cy, r, centre, edge);
                }
            }
        }
        return out;
    }

    private static void paint(int[] out, int w, int x, int y, double cx, double cy, double r, int centre, int edge) {
        int inside = 0;
        for (int sy = 0; sy < SS; sy++) {
            for (int sx = 0; sx < SS; sx++) {
                double px = x + (sx + 0.5) / SS - cx;
                double py = y + (sy + 0.5) / SS - cy;
                if (px * px + py * py <= r * r) {
                    inside++;
                }
            }
        }
        if (inside == 0) {
            return; // 0x00000000: transparent
        }
        double rim = Math.max(1.0, 2 * r / 10.0);
        double dx = x + 0.5 - cx;
        double dy = y + 0.5 - cy;
        double d = Math.min(r, Math.sqrt(dx * dx + dy * dy));
        double gx = x + 0.5 - (cx - r * 0.25);
        double gy = y + 0.5 - (cy - r * 0.25);
        double g = Math.min(1.0, Math.sqrt(gx * gx + gy * gy) / (r * 1.5));
        int body = mix(centre, edge, 0.55 * g * g);
        double rimT = clamp((d - (r - rim)) / rim);
        int rgb = mix(body, edge, rimT * rimT * (3 - 2 * rimT));
        int alpha = inside * 255 / (SS * SS);
        out[y * w + x] = (alpha << 24) | rgb;
    }

    private static double clamp(double v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    /** Linear mix of two 0xRRGGBB colours, {@code t} = 0 gives {@code a}, 1 gives {@code b}. */
    static int mix(int a, int b, double t) {
        int rgb = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            double ca = (a >> shift) & 0xFF;
            double cb = (b >> shift) & 0xFF;
            rgb |= (int) Math.round(ca + (cb - ca) * t) << shift;
        }
        return rgb;
    }
}
