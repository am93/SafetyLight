package org.brlog.safetylight.ui;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.brlog.safetylight.Activator;
import org.brlog.safetylight.metrics.Metrics;
import org.brlog.safetylight.model.Environment;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageLoader;
import org.eclipse.swt.graphics.PaletteData;

/**
 * Toolbar badge: a 64x16 logical horizontal semaphore of four lights (DEV, SIT, UAT, PROD; the active environment is lit
 * in its fixed colour, see {@link EnvironmentPalette}, the others are dark grey) with a subtle radial gradient and a
 * darker rim, anti-aliased, transparent outside the circles. It is rasterised in software
 * ({@link BadgeRaster}, no Display/GC needed), converted to {@link ImageData} with a real per-pixel alpha channel,
 * saved as PNG files at 100 %, 150 % and 200 % ({@link BadgeFiles}) and handed out as a URL-backed {@link ImageDescriptor}
 * (the 4.25 toolbar bridge ignores in-memory descriptors; that, not alpha, was the reason an earlier alpha badge
 * failed). The text is not part of the image: it is the text of the tool item.
 */
final class BadgeImages {
    private static final int MAX_CACHED = 32;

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
     * Descriptor for the badge of an environment; the same instance is returned while it stays cached and its file
     * exists. Preferred form: {@code ImageDescriptor.createFromURL(file URL)} of a PNG in the plug-in state location,
     * because Eclipse 4.25 maps only URL-backed descriptors to the {@code iconURI} of the tool item (see
     * {@link BadgeFiles}). If the file cannot be written the in-memory {@code ImageData} descriptor is returned (which
     * the 4.25 bridge ignores, but nothing else is available) and the reason is recorded in the metrics.
     */
    static synchronized ImageDescriptor descriptor(Environment env) {
        String key = BadgeText.key(env);
        Badge b = CACHE.get(key);
        if (b != null && (b.file() == null || Files.isRegularFile(b.file()))) {
            Activator.metrics().iconPath(b.file() == null ? "image-data fallback (cached)" : "file URL (cached)", //$NON-NLS-1$ //$NON-NLS-2$
                    b.descriptor().getClass().getName(), BadgeFiles.describeUrl(b.file() == null ? null : b.file().toUri().toString()));
            return b.descriptor();
        }
        ImageData data = render(env, 100);
        Activator.metrics().imageInfo(describe(data));
        b = viaFile(key, env, data);
        CACHE.put(key, b);
        return b.descriptor();
    }

    private static Badge viaFile(String key, Environment env, ImageData data) {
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
                    t -> save(render(env, 200), t));
            // 150 % variant ("<name>@1.5x.png"), only used when swt.autoScale makes SWT run at exactly 150 %
            Path png15x = BadgeFiles.ensure(dir, base + BadgeFiles.SUFFIX_15X,
                    t -> save(render(env, 150), t));
            BadgeFiles.prune(dir, BadgeFiles.MAX_FILES, Set.of(png.getFileName().toString(),
                    png2x.getFileName().toString(), png15x.getFileName().toString()));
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

    /**
     * Renders the semaphore badge for a zoom in percent (64x16 px at 100 %); never returns null, never touches SWT
     * widgets.
     */
    static ImageData render(Environment env, int zoom) {
        int width = BadgeText.scale(BadgeText.WIDTH, zoom);
        int height = BadgeText.scale(BadgeText.SIZE, zoom);
        return toImageData(BadgeRaster.argb(env, width, height), width, height);
    }

    /** 24-bit direct-colour image plus a per-pixel alpha channel (saved as an RGBA PNG). */
    static ImageData toImageData(int[] argb, int width, int height) {
        ImageData data = new ImageData(width, height, 24, new PaletteData(0xFF0000, 0x00FF00, 0x0000FF));
        byte[] alpha = new byte[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int p = argb[y * width + x];
                data.setPixel(x, y, p & 0xFFFFFF);
                alpha[y * width + x] = (byte) (p >>> 24);
            }
        }
        data.alphaData = alpha;
        return data;
    }

    /**
     * Short diagnostics line for a badge image: size, depth, transparency information, centre and corner pixel colour
     * and alpha, and the number of fully transparent pixels. No text content.
     */
    static String describe(ImageData data) {
        if (data == null) {
            return "none"; //$NON-NLS-1$
        }
        try {
            int transparent = 0;
            for (int y = 0; y < data.height; y++) {
                for (int x = 0; x < data.width; x++) {
                    if (data.getAlpha(x, y) == 0) {
                        transparent++;
                    }
                }
            }
            return String.format(Locale.ROOT,
                    "%dx%d, depth %d, alphaData=%b, alpha=%d, transparentPixel=%d, centre=%06x/a%d, corner=%06x/a%d, transparent pixels=%d of %d", //$NON-NLS-1$
                    data.width, data.height, data.depth, data.alphaData != null, data.alpha, data.transparentPixel,
                    rgb(data, data.width / 2, data.height / 2), data.getAlpha(data.width / 2, data.height / 2),
                    rgb(data, 0, 0), data.getAlpha(0, 0), transparent, data.width * data.height);
        } catch (RuntimeException e) {
            return "unreadable: " + e.getClass().getSimpleName(); //$NON-NLS-1$
        }
    }

    private static int rgb(ImageData data, int x, int y) {
        return data.getPixel(x, y) & 0xFFFFFF;
    }
}
