package org.brlog.safetylight.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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
 * Pure-SWT renderer of the toolbar badge: a rounded rectangle in the environment colour, a thin darker outline and the
 * short text of {@link BadgeText} in the contrast-safe foreground colour. Drawn at logical size (height 16, width from
 * the text) with an SWT {@link GC}, then read back for the requested zoom with {@link Image#getImageData(int)}, so the
 * pixel size is logical * zoom / 100 for every zoom (a mismatching result is scaled to exactly that size). The corners
 * are transparent through an alpha channel taken from a second, anti-aliased mask drawing. All images, fonts, colours
 * and GCs are disposed before returning; only {@link ImageData} leaves this class. UNVERIFIED in Designer.
 */
final class BadgeImages {
    private static final int MAX_CACHED = 32;
    private static final int ARC = 6;
    private static final int[] FONT_POINTS = { 7, 6, 5 };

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
            d = ImageDescriptor.createFromImageDataProvider(zoom -> render(label, background, foreground, zoom));
            CACHE.put(key, d);
        }
        return d;
    }

    static synchronized int cachedCount() {
        return CACHE.size();
    }

    /** Renders the badge for a zoom in percent; never returns null. */
    static ImageData render(String label, int background, int foreground, int zoom) {
        int lw = BadgeText.widthLogical(label.length());
        int lh = BadgeText.HEIGHT;
        int pw = BadgeText.scale(lw, zoom);
        int ph = BadgeText.scale(lh, zoom);
        try {
            Display d = Display.getDefault();
            if (d != null && !d.isDisposed()) {
                return draw(d, label, background, foreground, lw, lh, pw, ph, zoom);
            }
        } catch (RuntimeException | LinkageError e) {
            Activator.log("Cannot render badge", e); //$NON-NLS-1$
        }
        return flat(background, pw, ph);
    }

    private static ImageData draw(Display d, String label, int bg, int fg, int lw, int lh, int pw, int ph, int zoom) {
        List<Resource> res = new ArrayList<>();
        try {
            Color cBg = color(d, res, bg);
            Color cFg = color(d, res, fg);
            Color cLine = color(d, res, BadgeText.outline(bg));
            Image img = new Image(d, lw, lh);
            res.add(img);
            GC gc = new GC(img);
            res.add(gc);
            gc.setAntialias(SWT.ON);
            gc.setTextAntialias(SWT.ON);
            gc.setBackground(cBg);
            gc.fillRectangle(0, 0, lw, lh);
            gc.setForeground(cLine);
            gc.setLineWidth(1);
            gc.drawRoundRectangle(0, 0, lw - 1, lh - 1, ARC, ARC);
            drawText(d, gc, res, label, cFg, lw, lh);
            gc.dispose();

            Image maskImg = new Image(d, lw, lh);
            res.add(maskImg);
            GC mg = new GC(maskImg);
            res.add(mg);
            mg.setAntialias(SWT.ON);
            mg.setBackground(d.getSystemColor(SWT.COLOR_BLACK));
            mg.fillRectangle(0, 0, lw, lh);
            mg.setBackground(d.getSystemColor(SWT.COLOR_WHITE));
            mg.fillRoundRectangle(0, 0, lw, lh, ARC, ARC);
            mg.dispose();

            ImageData data = exact(img.getImageData(zoom), pw, ph);
            ImageData mask = exact(maskImg.getImageData(zoom), pw, ph);
            byte[] alpha = new byte[pw * ph];
            for (int y = 0; y < ph; y++) {
                for (int x = 0; x < pw; x++) {
                    alpha[y * pw + x] = (byte) mask.palette.getRGB(mask.getPixel(x, y)).red;
                }
            }
            data.alphaData = alpha;
            data.alpha = -1;
            return data;
        } finally {
            for (Resource r : res) {
                if (!r.isDisposed()) {
                    r.dispose();
                }
            }
        }
    }

    /** Draws the centred text with the largest of a few bold point sizes that fits the badge width. */
    private static void drawText(Display d, GC gc, List<Resource> res, String label, Color fg, int lw, int lh) {
        FontData[] base = d.getSystemFont().getFontData();
        String name = base.length > 0 ? base[0].getName() : "Segoe UI"; //$NON-NLS-1$
        Point ext = null;
        for (int pt : FONT_POINTS) {
            Font f = new Font(d, new FontData(name, pt, SWT.BOLD));
            res.add(f);
            gc.setFont(f);
            ext = gc.textExtent(label, SWT.DRAW_TRANSPARENT);
            if (ext.x <= lw - 6) {
                break;
            }
        }
        gc.setForeground(fg);
        gc.drawString(label, Math.max(0, (lw - ext.x) / 2), Math.max(0, (lh - ext.y) / 2), true);
    }

    private static Color color(Display d, List<Resource> res, int rgb) {
        Color c = new Color(d, new RGB((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF));
        res.add(c);
        return c;
    }

    private static ImageData exact(ImageData data, int w, int h) {
        return data.width == w && data.height == h ? data : data.scaledTo(w, h);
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
