package org.brlog.safetylight.ui;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * SWT-free file handling of the badge PNG cache. Eclipse 4.25 turns the descriptor given to
 * {@code UIElement.setIcon} into an {@code iconURI} only for URL-backed descriptors
 * ({@code MenuHelper.getIconURI}); a descriptor made from {@code ImageData} yields {@code null} and clears the icon.
 * The badge is therefore written once as a real PNG file (plus {@code @2x} and {@code @1.5x} variants that SWT picks on
 * high-DPI displays) and handed out by file URL. Files live in one directory (the plug-in state location), are named from a hash
 * of the badge key, are created owner-only where the file system supports it, are written atomically, and the number
 * of files is bounded: the least recently used ones are removed.
 */
final class BadgeFiles {
    static final String PREFIX = "badge-"; //$NON-NLS-1$
    static final String SUFFIX = ".png"; //$NON-NLS-1$
    static final String SUFFIX_2X = "@2x.png"; //$NON-NLS-1$
    static final String SUFFIX_15X = "@1.5x.png"; //$NON-NLS-1$
    /** Upper bound of cached PNG files (both variants counted). */
    static final int MAX_FILES = 40;

    /** Produces the PNG content into the given (not yet existing) file. */
    @FunctionalInterface
    interface PngWriter {
        void write(Path target) throws IOException;
    }

    private BadgeFiles() {
    }

    /** Base file name (without any suffix) for a badge key: a hash, never the key itself. */
    static String baseName(String key) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)); //$NON-NLS-1$
            StringBuilder sb = new StringBuilder(PREFIX);
            for (int i = 0; i < 12; i++) {
                sb.append(Character.forDigit((d[i] >> 4) & 0xF, 16)).append(Character.forDigit(d[i] & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return PREFIX + Integer.toHexString(key.hashCode());
        }
    }

    /**
     * Makes sure {@code dir/name} exists and is not empty, writing it with {@code writer} when needed (temporary file,
     * then atomic move). An existing file is only touched (LRU). Returns the file.
     */
    static Path ensure(Path dir, String name, PngWriter writer) throws IOException {
        createDir(dir);
        Path target = dir.resolve(name);
        if (Files.isRegularFile(target) && Files.size(target) > 0) {
            try {
                Files.setLastModifiedTime(target, FileTime.fromMillis(System.currentTimeMillis()));
            } catch (IOException e) {
                // only the LRU order is affected
            }
            return target;
        }
        Path tmp = Files.createTempFile(dir, PREFIX, ".tmp"); //$NON-NLS-1$
        try {
            writer.write(tmp);
            if (Files.size(tmp) == 0) {
                throw new IOException("empty PNG"); //$NON-NLS-1$
            }
            restrict(tmp);
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
        return target;
    }

    /** Deletes the least recently used badge files beyond {@code max}; names in {@code keep} are never deleted. */
    static int prune(Path dir, int max, Set<String> keep) {
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, PREFIX + '*')) {
            for (Path p : ds) {
                files.add(p);
            }
        } catch (IOException | RuntimeException e) {
            return 0;
        }
        if (files.size() <= max) {
            return 0;
        }
        files.sort(Comparator.comparingLong(BadgeFiles::modified)); // oldest first
        int removed = 0;
        for (Path p : files) {
            if (files.size() - removed <= max) {
                break;
            }
            if (keep.contains(p.getFileName().toString())) {
                continue;
            }
            try {
                Files.deleteIfExists(p);
                removed++;
            } catch (IOException | RuntimeException e) {
                // leave it; the next prune retries
            }
        }
        return removed;
    }

    private static long modified(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (IOException e) {
            return 0L;
        }
    }

    private static void createDir(Path dir) throws IOException {
        if (Files.isDirectory(dir)) {
            return;
        }
        try {
            Files.createDirectories(dir, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))); //$NON-NLS-1$
        } catch (UnsupportedOperationException e) {
            Files.createDirectories(dir);
        }
    }

    private static void restrict(Path file) {
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------")); //$NON-NLS-1$
        } catch (UnsupportedOperationException | IOException e) {
            // non-POSIX file system: the state location is per-user anyway
        }
    }

    /**
     * Short, path-free description of a URL for diagnostics: scheme plus file name (the full path contains the user
     * name).
     */
    static String describeUrl(String url) {
        if (url == null) {
            return "none"; //$NON-NLS-1$
        }
        int colon = url.indexOf(':');
        String scheme = colon > 0 ? url.substring(0, colon) : "?"; //$NON-NLS-1$
        int slash = url.lastIndexOf('/');
        String file = slash >= 0 ? url.substring(slash + 1) : url;
        return scheme + ":.../" + (file.length() > 60 ? file.substring(0, 60) : file); //$NON-NLS-1$
    }
}
