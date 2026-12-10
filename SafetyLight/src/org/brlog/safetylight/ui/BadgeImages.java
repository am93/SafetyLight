package org.brlog.safetylight.ui;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.brlog.safetylight.Activator;
import org.brlog.safetylight.metrics.Metrics;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageLoader;
import org.eclipse.swt.graphics.PaletteData;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.graphics.Resource;
import org.eclipse.swt.widgets.Display;

/**
 * Pure-SWT renderer of the toolbar badge, deliberately plain: an OPAQUE solid rectangle in the environment colour with a
 * 1 px darker border and the short text of {@link BadgeText} in the contrast-safe foreground colour. No alpha channel,
 * no transparent pixel, no anti-aliased mask: the result cannot become transparent. It is drawn with an SWT {@link GC}
 * at 100 % and 200 %, read back with {@link Image#getImageData()}, saved as PNG files ({@link BadgeFiles}) and handed out
 * as a URL-backed {@link ImageDescriptor} (the 4.25 toolbar bridge ignores in-memory descriptors). All images, fonts, colours and GCs are disposed before returning; only {@link ImageData} leaves
 * this class. UNVERIFIED in Designer.
 */
final class BadgeImages {
    private static final int MAX_CACHED = 32;
    private static final int MAX_POINTS = 9;
    private static final int MIN_POINTS = 4;

    /** A cached badge: the descriptor handed out and the PNG file behind it (null for the in-memory fallback). */
    private record Badge(ImageDescriptor descriptor, Path file) {
    }

    private static final Map<String, Badge> CACHE = new LinkedHashMap<>(16, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Badge> eldest) {
            return size() > MAX_CACHED;
        }
    };

    private BadgeImages() {
    }

    /**
     * Descriptor for the badge; the same instance is returned for the same (label, colours) while it stays cached and
     * its file exists. Preferred form: {@code ImageDescriptor.createFromURL(file URL)} of a PNG in the plug-in state
     * location, because Eclipse 4.25 maps only URL-backed descriptors to the {@code iconURI} of the tool item (see
     * {@link BadgeFiles}). If the file cannot be written the in-memory {@code ImageData} descriptor is returned (which
     * the 4.25 bridge ignores, but nothing else is available) and the reason is recorded in the metrics.
     */
    static synchronized ImageDescriptor descriptor(String label, int background, int foreground) {
        String key = BadgeText.key(label, background, foreground);
        Badge b = CACHE.get(key);
        if (b != null && (b.file() == null || Files.isRegularFile(b.file()))) {
            Activator.metrics().iconPath(b.file() == null ? "image-data fallback (cached)" : "file URL (cached)", //$NON-NLS-1$ //$NON-NLS-2$
                    b.descriptor().getClass().getName(), BadgeFiles.describeUrl(b.file() == null ? null : b.file().toUri().toString()));
            return b.descriptor();
        }
        ImageData data = render(label, background, foreground, 100);
        Activator.metrics().imageInfo(describe(data, background));
        b = viaFile(key, label, background, foreground, data);
        CACHE.put(key, b);
        return b.descriptor();
    }

    private static Badge viaFile(String key, String label, int background, int foreground, ImageData data) {
        Metrics m = Activator.metrics();
        try {
            Path dir = Activator.stateDirectory();
            if (dir == null) {
                throw new IOException("no state location"); //$NON-NLS-1$
            }
            dir = dir.resolve("badges"); //$NON-NLS-1$
            String base = BadgeFiles.baseName(key);
            Path png = BadgeFiles.ensure(dir, base + BadgeFiles.SUFFIX, t -> save(data, t));
            // high-DPI variant, picked by SWT (URLImageDescriptor looks for "<name>@2x.png" next to the file)
            Path png2x = BadgeFiles.ensure(dir, base + BadgeFiles.SUFFIX_2X,
                    t -> save(render(label, background, foreground, 200), t));
            BadgeFiles.prune(dir, BadgeFiles.MAX_FILES,
                    Set.of(png.getFileName().toString(), png2x.getFileName().toString()));
            URL url = png.toUri().toURL();
            ImageDescriptor d = ImageDescriptor.createFromURL(url);
            m.iconPath("file URL", d.getClass().getName(), BadgeFiles.describeUrl(url.toString())); //$NON-NLS-1$
            return new Badge(d, png);
        } catch (IOException | RuntimeException | LinkageError e) {
            m.error("badge file: " + e.getClass().getSimpleName()); //$NON-NLS-1$
            ImageDescriptor d = ImageDescriptor.createFromImageData(data);
            m.iconPath("image-data fallback (" + e.getClass().getSimpleName() + ')', d.getClass().getName(), BadgeFiles.describeUrl(null)); //$NON-NLS-1$
            return new Badge(d, null);
        }
    }

    private static void save(ImageData data, Path target) throws IOException {
        ImageLoader loader = new ImageLoader();
        loader.data = new ImageData[] { data };
        try (OutputStream out = Files.newOutputStream(target)) {
            loader.save(out, SWT.IMAGE_PNG);
        } catch (SWTException e) {
            throw new IOException(e);
        }
    }

    static synchronized int cachedCount() {
        return CACHE.size();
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
