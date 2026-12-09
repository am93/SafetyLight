package org.brlog.safetylight.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.brlog.safetylight.Activator;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.PaletteData;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.graphics.Resource;
import org.eclipse.swt.widgets.Display;

/**
 * Pure-SWT renderer of the toolbar badge, deliberately plain: an OPAQUE solid rectangle in the environment colour with a
 * 1 px darker border and the short text of {@link BadgeText} in the contrast-safe foreground colour. No alpha channel,
 * no transparent pixel, no anti-aliased mask: the result cannot become transparent. It is drawn with an SWT {@link GC}
 * directly at device pixel size (logical size scaled by the device zoom, derived from the display DPI with a safe 100 %
 * fallback), read back with {@link Image#getImageData()} and handed out as an {@link ImageDescriptor} created from that
 * {@link ImageData}. All images, fonts, colours and GCs are disposed before returning; only {@link ImageData} leaves
 * this class. UNVERIFIED in Designer.
 */
final class BadgeImages {
    private static final int MAX_CACHED = 32;
    private static final int MAX_POINTS = 9;
    private static final int MIN_POINTS = 4;

    private static final Map<String, ImageDescriptor> CACHE = new LinkedHashMap<>(16, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, ImageDescriptor> eldest) {
            return size() > MAX_CACHED;
        }
    };

    private BadgeImages() {
    }

    /** Descriptor for the badge; the same instance is returned for the same (label, colours) while it stays cached. */
    static synchronized ImageDescriptor descriptor(String label, int background, int foreground) {
        String key = BadgeText.key(label, background, foreground);
        ImageDescriptor d = CACHE.get(key);
        if (d == null) {
            ImageData data = render(label, background, foreground, deviceZoom());
            Activator.metrics().imageInfo(describe(data, background));
            d = ImageDescriptor.createFromImageData(data);
            CACHE.put(key, d);
        }
        return d;
    }

    static synchronized int cachedCount() {
        return CACHE.size();
    }

    /** Device zoom in percent from the display DPI; 100 when unknown. */
    static int deviceZoom() {
        try {
            Display d = Display.getDefault();
            if (d != null && !d.isDisposed()) {
                return BadgeText.zoomFromDpi(d.getDPI().x);
            }
        } catch (RuntimeException | LinkageError e) {
            // fall through to the safe default
        }
        return 100;
    }

    /** Renders the opaque badge for a zoom in percent; never returns null. */
    static ImageData render(String label, int background, int foreground, int zoom) {
        int pw = BadgeText.scale(BadgeText.widthLogical(label.length()), zoom);
        int ph = BadgeText.scale(BadgeText.HEIGHT, zoom);
        try {
            Display d = Display.getDefault();
            if (d != null && !d.isDisposed()) {
                return opaque(draw(d, label, background, foreground, pw, ph), pw, ph);
            }
        } catch (RuntimeException | LinkageError e) {
            Activator.log("Cannot render badge", e); //$NON-NLS-1$
            Activator.metrics().error("render: " + e.getClass().getSimpleName()); //$NON-NLS-1$
        }
        return flat(background, pw, ph);
    }

    private static ImageData draw(Display d, String label, int bg, int fg, int pw, int ph) {
        List<Resource> res = new ArrayList<>();
        try {
            Color cBg = color(d, res, bg);
            Color cFg = color(d, res, fg);
            Color cLine = color(d, res, BadgeText.outline(bg));
            Image img = new Image(d, pw, ph);
            res.add(img);
            GC gc = new GC(img);
            res.add(gc);
            gc.setBackground(cBg);
            gc.fillRectangle(0, 0, pw, ph);
            gc.setForeground(cLine);
            gc.setLineWidth(1);
            gc.drawRectangle(0, 0, pw - 1, ph - 1);
            drawText(d, gc, res, label, cFg, pw, ph);
            gc.dispose();
            return img.getImageData();
        } finally {
            for (Resource r : res) {
                if (!r.isDisposed()) {
                    r.dispose();
                }
            }
        }
    }

    /**
     * Draws the centred text, transparent over the already filled background, with the largest bold point size whose
     * real text extent fits inside the border (shrink loop; the smallest size is used if none fits).
     */
    private static void drawText(Display d, GC gc, List<Resource> res, String label, Color fg, int pw, int ph) {
        FontData[] base = d.getSystemFont().getFontData();
        String name = base.length > 0 ? base[0].getName() : "Segoe UI"; //$NON-NLS-1$
        Point ext = new Point(0, 0);
        for (int pt = MAX_POINTS; pt >= MIN_POINTS; pt--) {
            Font f = new Font(d, new FontData(name, pt, SWT.BOLD));
            res.add(f);
            gc.setFont(f);
            ext = gc.textExtent(label, SWT.DRAW_TRANSPARENT);
            if (ext.x <= pw - 4 && ext.y <= ph - 2) {
                break;
            }
        }
        gc.setForeground(fg);
        gc.drawString(label, Math.max(1, (pw - ext.x) / 2), Math.max(1, (ph - ext.y) / 2), true);
    }

    private static Color color(Display d, List<Resource> res, int rgb) {
        Color c = new Color(d, new RGB((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF));
        res.add(c);
        return c;
    }

    /** Exact size, never any transparency information. */
    private static ImageData opaque(ImageData data, int w, int h) {
        ImageData r = data.width == w && data.height == h ? data : data.scaledTo(w, h);
        r.alphaData = null;
        r.alpha = -1;
        r.transparentPixel = -1;
        r.maskData = null;
        return r;
    }

    /**
     * Short diagnostics line for a badge image: size, depth, transparency information, centre and corner pixel colour
     * and the number of pixels equal to the background colour. No text content.
     */
    static String describe(ImageData data, int background) {
        if (data == null) {
            return "none"; //$NON-NLS-1$
        }
        try {
            int bg = background & 0xFFFFFF;
            int same = 0;
            for (int y = 0; y < data.height; y++) {
                for (int x = 0; x < data.width; x++) {
                    if (rgb(data, x, y) == bg) {
                        same++;
                    }
                }
            }
            return String.format(Locale.ROOT,
                    "%dx%d, depth %d, alphaData=%b, alpha=%d, transparentPixel=%d, centre=%06x, corner=%06x, background-coloured pixels=%d of %d", //$NON-NLS-1$
                    data.width, data.height, data.depth, data.alphaData != null, data.alpha, data.transparentPixel,
                    rgb(data, data.width / 2, data.height / 2), rgb(data, 0, 0), same, data.width * data.height);
        } catch (RuntimeException e) {
            return "unreadable: " + e.getClass().getSimpleName(); //$NON-NLS-1$
        }
    }

    private static int rgb(ImageData data, int x, int y) {
        RGB c = data.palette.getRGB(data.getPixel(x, y));
        return (c.red << 16) | (c.green << 8) | c.blue;
    }

    /** Last-resort opaque badge without text. */
    private static ImageData flat(int bg, int w, int h) {
        ImageData data = new ImageData(w, h, 24, new PaletteData(0xFF0000, 0x00FF00, 0x0000FF));
        int pixel = bg & 0xFFFFFF;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                data.setPixel(x, y, pixel);
            }
        }
        return data;
    }
}
