package net.vanillaplus.vpguard;

import net.vanillaplus.vpguard.scan.HashScanner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class HashScannerTest {
    @TempDir Path tmp;

    @Test void knownVector() throws IOException {
        Path f = tmp.resolve("a.jar");
        Files.writeString(f, "abc", StandardCharsets.UTF_8);
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                new HashScanner(null).sha256(f).orElseThrow());
    }

    @Test void cachesUnchangedFiles() throws IOException {
        Path f = tmp.resolve("a.jar");
        Files.writeString(f, "hello");
        HashScanner h = new HashScanner(null);
        h.sha256(f);
        h.sha256(f);
        h.sha256(f);
        assertEquals(1, h.computedCount());
    }

    @Test void rehashesAfterChange() throws IOException {
        Path f = tmp.resolve("a.jar");
        Files.writeString(f, "hello");
        HashScanner h = new HashScanner(null);
        String first = h.sha256(f).orElseThrow();
        Files.writeString(f, "hello world");
        assertNotEquals(first, h.sha256(f).orElseThrow());
        assertEquals(2, h.computedCount());
    }

    @Test void persistentCacheSurvivesRestart() throws IOException {
        Path f = tmp.resolve("a.jar");
        Files.writeString(f, "hello");
        Path cache = tmp.resolve("cache.json");
        HashScanner a = new HashScanner(cache);
        String hash = a.sha256(f).orElseThrow();
        a.persist();
        HashScanner b = new HashScanner(cache);
        assertEquals(hash, b.sha256(f).orElseThrow());
        assertEquals(0, b.computedCount());
    }

    @Test void corruptCacheIsIgnored() throws IOException {
        Path cache = tmp.resolve("cache.json");
        Files.writeString(cache, "{not json");
        Path f = tmp.resolve("a.jar");
        Files.writeString(f, "x");
        assertTrue(new HashScanner(cache).sha256(f).isPresent());
    }

    @Test void missingOrNullFileGivesEmpty() {
        HashScanner h = new HashScanner(null);
        assertTrue(h.sha256((Path) null).isEmpty());
        assertTrue(h.sha256(tmp.resolve("nope.jar")).isEmpty());
        assertTrue(h.sha256(tmp).isEmpty()); // directory
    }

    @Test void hexValidation() {
        assertTrue(HashScanner.isSha256Hex("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"));
        assertFalse(HashScanner.isSha256Hex("xyz"));
        assertFalse(HashScanner.isSha256Hex(null));
    }
}
