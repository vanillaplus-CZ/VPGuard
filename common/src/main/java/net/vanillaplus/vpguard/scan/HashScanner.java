package net.vanillaplus.vpguard.scan;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Computes SHA-256 hashes of mod files. Files are streamed and results are cached by
 * (path, size, last-modified) so unchanged files are never hashed twice, not even across restarts
 * when a cache file is configured.
 */
public final class HashScanner {
    /** Files larger than this are not hashed. */
    public static final long MAX_FILE_BYTES = 512L * 1024 * 1024;

    private record Entry(long size, long mtime, String sha256) { }

    private static final Gson GSON = new Gson();

    private final Map<String, Entry> cache = new ConcurrentHashMap<>();
    private final Path cacheFile;
    private volatile boolean dirty;
    private volatile int computed;

    /** @param cacheFile optional persistent cache location, may be {@code null} */
    public HashScanner(Path cacheFile) {
        this.cacheFile = cacheFile;
        load();
    }

    /** Number of files actually hashed (cache misses) so far; useful for tests and diagnostics. */
    public int computedCount() { return computed; }

    public Optional<String> sha256(Path file) {
        if (file == null) {
            return Optional.empty();
        }
        try {
            if (!Files.isRegularFile(file)) {
                return Optional.empty();
            }
            long size = Files.size(file);
            if (size > MAX_FILE_BYTES) {
                return Optional.empty();
            }
            long mtime = Files.getLastModifiedTime(file).toMillis();
            String key = file.toAbsolutePath().normalize().toString();
            Entry e = cache.get(key);
            if (e != null && e.size == size && e.mtime == mtime) {
                return Optional.of(e.sha256);
            }
            String hash;
            try (InputStream in = Files.newInputStream(file)) {
                hash = sha256(in);
            }
            computed++;
            cache.put(key, new Entry(size, mtime, hash));
            dirty = true;
            return Optional.of(hash);
        } catch (IOException | RuntimeException ex) {
            return Optional.empty();
        }
    }

    public static String sha256(InputStream in) throws IOException {
        MessageDigest md = digest();
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) {
            md.update(buf, 0, n);
        }
        return HexFormat.of().formatHex(md.digest());
    }

    public static String sha256(byte[] data) {
        return HexFormat.of().formatHex(digest().digest(data));
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by the Java platform", e);
        }
    }

    /** True if {@code s} is a 64 character lowercase or uppercase hex string. */
    public static boolean isSha256Hex(String s) {
        if (s == null || s.length() != 64) {
            return false;
        }
        for (int i = 0; i < 64; i++) {
            if (Character.digit(s.charAt(i), 16) < 0) {
                return false;
            }
        }
        return true;
    }

    /** Writes the cache to disk if it changed. Failures are ignored; the cache is only an optimisation. */
    public void persist() {
        if (cacheFile == null || !dirty) {
            return;
        }
        try {
            Map<String, Object[]> out = new HashMap<>();
            for (Map.Entry<String, Entry> e : cache.entrySet()) {
                out.put(e.getKey(), new Object[]{e.getValue().size, e.getValue().mtime, e.getValue().sha256});
            }
            Files.createDirectories(cacheFile.getParent());
            Files.writeString(cacheFile, GSON.toJson(out), StandardCharsets.UTF_8);
            dirty = false;
        } catch (IOException ignored) {
            // cache is optional
        }
    }

    @SuppressWarnings("unchecked")
    private void load() {
        if (cacheFile == null || !Files.isRegularFile(cacheFile)) {
            return;
        }
        try {
            if (Files.size(cacheFile) > 4 * 1024 * 1024) {
                return;
            }
            Map<String, java.util.List<Object>> raw = GSON.fromJson(
                    Files.readString(cacheFile, StandardCharsets.UTF_8),
                    new TypeToken<Map<String, java.util.List<Object>>>() { }.getType());
            if (raw == null) {
                return;
            }
            for (Map.Entry<String, java.util.List<Object>> e : raw.entrySet()) {
                java.util.List<Object> v = e.getValue();
                if (v != null && v.size() == 3 && v.get(0) instanceof Number s && v.get(1) instanceof Number m
                        && v.get(2) instanceof String h && isSha256Hex(h)) {
                    cache.put(e.getKey(), new Entry(s.longValue(), m.longValue(), h.toLowerCase()));
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // corrupt cache: start empty
        }
    }
}
