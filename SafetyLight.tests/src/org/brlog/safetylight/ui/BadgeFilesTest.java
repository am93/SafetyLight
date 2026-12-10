package org.brlog.safetylight.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BadgeFilesTest {
    @TempDir
    Path tmp;

    @Test
    void baseNameIsStableHashedAndDistinct() {
        String a = BadgeFiles.baseName("DEV|00ff00|000000");
        assertEquals(a, BadgeFiles.baseName("DEV|00ff00|000000"));
        assertNotEquals(a, BadgeFiles.baseName("DEV|00ff01|000000"));
        assertTrue(a.startsWith("badge-"));
        assertFalse(a.contains("DEV"));
        assertTrue(a.matches("badge-[0-9a-f]{24}"));
    }

    @Test
    void ensureWritesOnceAndReuses() throws IOException {
        Path dir = tmp.resolve("badges");
        AtomicInteger writes = new AtomicInteger();
        BadgeFiles.PngWriter w = t -> {
            writes.incrementAndGet();
            Files.write(t, new byte[] { 1, 2, 3 });
        };
        Path p = BadgeFiles.ensure(dir, "badge-x.png", w);
        assertEquals("badge-x.png", p.getFileName().toString());
        assertEquals(3, Files.size(p));
        assertEquals(p, BadgeFiles.ensure(dir, "badge-x.png", w));
        assertEquals(1, writes.get());
        try (Stream<Path> s = Files.list(dir)) {
            assertEquals(1, s.count(), "no temporary file is left behind");
        }
    }

    @Test
    void ensureRewritesEmptyFileAndRejectsEmptyOutput() throws IOException {
        Path dir = tmp.resolve("d");
        Files.createDirectories(dir);
        Files.write(dir.resolve("badge-e.png"), new byte[0]);
        Path p = BadgeFiles.ensure(dir, "badge-e.png", t -> Files.write(t, new byte[] { 9 }));
        assertEquals(1, Files.size(p));
        assertThrows(IOException.class, () -> BadgeFiles.ensure(dir, "badge-f.png", t -> {
        }));
        assertFalse(Files.exists(dir.resolve("badge-f.png")));
        try (Stream<Path> s = Files.list(dir)) {
            assertEquals(1, s.count());
        }
    }

    @Test
    void filesAreOwnerOnlyWhereSupported() throws IOException {
        Path p = BadgeFiles.ensure(tmp.resolve("o"), "badge-o.png", t -> Files.write(t, new byte[] { 1 }));
        if (Files.getFileStore(p).supportsFileAttributeView("posix")) {
            assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                    Files.getPosixFilePermissions(p));
        }
    }

    @Test
    void pruneRemovesLeastRecentlyUsedButKeepsProtected() throws IOException {
        Path dir = tmp.resolve("p");
        for (int i = 0; i < 6; i++) {
            Path f = BadgeFiles.ensure(dir, "badge-" + i + ".png", t -> Files.write(t, new byte[] { 1 }));
            Files.setLastModifiedTime(f, FileTime.fromMillis(1_000_000L + i * 1000L));
        }
        Files.write(dir.resolve("other.txt"), new byte[] { 1 });
        int removed = BadgeFiles.prune(dir, 3, Set.of("badge-0.png"));
        assertEquals(3, removed);
        assertTrue(Files.exists(dir.resolve("badge-0.png")), "protected file survives although oldest");
        assertFalse(Files.exists(dir.resolve("badge-1.png")));
        assertFalse(Files.exists(dir.resolve("badge-2.png")));
        assertFalse(Files.exists(dir.resolve("badge-3.png")));
        assertTrue(Files.exists(dir.resolve("badge-5.png")));
        assertTrue(Files.exists(dir.resolve("other.txt")), "only badge files are managed");
        assertEquals(0, BadgeFiles.prune(dir, 3, Set.of()));
        assertEquals(0, BadgeFiles.prune(tmp.resolve("missing"), 3, Set.of()));
    }

    @Test
    void describeUrlHidesThePath() {
        assertEquals("file:.../badge-ab.png", BadgeFiles.describeUrl("file:/Users/someone/ws/.metadata/badge-ab.png"));
        assertEquals("none", BadgeFiles.describeUrl(null));
        assertEquals("platform:.../light.png", BadgeFiles.describeUrl("platform:/plugin/org.brlog.safetylight/icons/light.png"));
    }
}
