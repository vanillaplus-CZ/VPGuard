package net.vanillaplus.vpguard;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.vanillaplus.vpguard.model.Loader;
import net.vanillaplus.vpguard.scan.HashScanner;
import net.vanillaplus.vpguard.update.*;
import net.vanillaplus.vpguard.update.UpdateManager.CheckResult;
import net.vanillaplus.vpguard.update.UpdateManager.Release;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UpdateManagerTest {
    static final String MANIFEST_URL = "https://updates.example.test/manifest.json";
    static final String JAR_URL = "https://updates.example.test/vpguard-1.1.0.jar";

    @TempDir Path tmp;
    KeyPair keys;
    final Map<String, byte[]> server = new HashMap<>();
    final HttpFetcher http = (uri, max, sink) -> {
        byte[] b = server.get(uri.toString());
        if (b == null) throw new IOException("HTTP 404");
        if (b.length > max) throw new IOException("too large");
        sink.write(b);
    };
    byte[] jar = "pretend this is a jar".getBytes(StandardCharsets.UTF_8);

    @BeforeEach void setUp() throws Exception {
        keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    }

    String payload(long sequence, String version, String sha, long size, String url) {
        JsonObject r = new JsonObject();
        r.addProperty("version", version);
        r.addProperty("loader", "fabric");
        r.addProperty("minecraft_version", "26.3");
        r.addProperty("url", url);
        r.addProperty("sha256", sha);
        r.addProperty("size", size);
        JsonArray arr = new JsonArray();
        arr.add(r);
        JsonObject p = new JsonObject();
        p.addProperty("sequence", sequence);
        p.addProperty("issued_at", 1L);
        p.add("releases", arr);
        return p.toString();
    }

    byte[] envelope(String payload, java.security.PrivateKey key) throws Exception {
        Signature s = Signature.getInstance("Ed25519");
        s.initSign(key);
        byte[] pb = payload.getBytes(StandardCharsets.UTF_8);
        s.update(pb);
        JsonObject o = new JsonObject();
        o.addProperty("payload", Base64.getEncoder().encodeToString(pb));
        o.addProperty("signature", Base64.getEncoder().encodeToString(s.sign()));
        return o.toString().getBytes(StandardCharsets.UTF_8);
    }

    UpdateManager manager(String current) {
        return new UpdateManager(tmp, new SignatureVerifier(keys.getPublic()), http, MANIFEST_URL, current, Loader.FABRIC, "26.3");
    }

    void publish(long seq, String version) throws Exception {
        server.put(MANIFEST_URL, envelope(payload(seq, version, HashScanner.sha256(jar), jar.length, JAR_URL), keys.getPrivate()));
        server.put(JAR_URL, jar);
    }

    @Test void offersNewerVersion() throws Exception {
        publish(1, "1.1.0");
        CheckResult r = manager("1.0.0").check();
        assertInstanceOf(CheckResult.Available.class, r);
        assertEquals("1.1.0", ((CheckResult.Available) r).release().version());
    }

    @Test void sameOrOlderVersionIsUpToDate() throws Exception {
        publish(1, "1.1.0");
        assertInstanceOf(CheckResult.UpToDate.class, manager("1.1.0").check());
        assertInstanceOf(CheckResult.UpToDate.class, manager("2.0.0").check());
    }

    @Test void rejectsTamperedPayload() throws Exception {
        byte[] env = envelope(payload(1, "1.1.0", HashScanner.sha256(jar), jar.length, JAR_URL), keys.getPrivate());
        String tampered = new String(env, StandardCharsets.UTF_8);
        JsonObject o = com.google.gson.JsonParser.parseString(tampered).getAsJsonObject();
        o.addProperty("payload", Base64.getEncoder().encodeToString(
                payload(1, "9.9.9", HashScanner.sha256(jar), jar.length, JAR_URL).getBytes(StandardCharsets.UTF_8)));
        server.put(MANIFEST_URL, o.toString().getBytes(StandardCharsets.UTF_8));
        CheckResult r = manager("1.0.0").check();
        assertInstanceOf(CheckResult.Failed.class, r);
        assertTrue(((CheckResult.Failed) r).message().contains("signature"));
    }

    @Test void rejectsManifestSignedByOtherKey() throws Exception {
        KeyPair other = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        server.put(MANIFEST_URL, envelope(payload(1, "1.1.0", HashScanner.sha256(jar), jar.length, JAR_URL), other.getPrivate()));
        assertInstanceOf(CheckResult.Failed.class, manager("1.0.0").check());
    }

    @Test void rollbackOfManifestSequenceIsRejected() throws Exception {
        publish(5, "1.1.0");
        assertInstanceOf(CheckResult.Available.class, manager("1.0.0").check());
        publish(4, "1.1.0");   // older signed manifest replayed by an attacker
        CheckResult r = manager("1.0.0").check();
        assertInstanceOf(CheckResult.Failed.class, r);
        assertTrue(((CheckResult.Failed) r).message().contains("rollback"));
        publish(6, "1.1.0");
        assertInstanceOf(CheckResult.Available.class, manager("1.0.0").check());
    }

    @Test void downloadVerifiesAndQuarantines() throws Exception {
        publish(1, "1.1.0");
        UpdateManager m = manager("1.0.0");
        Release rel = ((CheckResult.Available) m.check()).release();
        Path file = m.download(rel);
        assertArrayEquals(jar, Files.readAllBytes(file));
        assertEquals(m.quarantineDir(), file.getParent());
        assertEquals("vpguard-client-1.1.0-fabric-26.3.jar", file.getFileName().toString());
        try (var s = Files.list(m.quarantineDir())) {
            assertEquals(1, s.count());   // no leftover .part files
        }
    }

    @Test void downloadWithWrongHashIsRejectedAndCleanedUp() throws Exception {
        server.put(MANIFEST_URL, envelope(payload(1, "1.1.0", "0".repeat(64), jar.length, JAR_URL), keys.getPrivate()));
        server.put(JAR_URL, jar);
        UpdateManager m = manager("1.0.0");
        Release rel = ((CheckResult.Available) m.check()).release();
        assertThrows(UpdateManager.UpdateException.class, () -> m.download(rel));
        try (var s = Files.list(m.quarantineDir())) {
            assertEquals(0, s.count());
        }
    }

    @Test void downloadWithWrongSizeIsRejected() throws Exception {
        server.put(MANIFEST_URL, envelope(payload(1, "1.1.0", HashScanner.sha256(jar), jar.length + 5, JAR_URL), keys.getPrivate()));
        server.put(JAR_URL, jar);
        UpdateManager m = manager("1.0.0");
        Release rel = ((CheckResult.Available) m.check()).release();
        assertThrows(UpdateManager.UpdateException.class, () -> m.download(rel));
    }

    @Test void downgradeDownloadIsRefused() {
        Release old = new Release("0.9.0", Loader.FABRIC, "26.3", URI.create(JAR_URL), "a".repeat(64), 10);
        assertThrows(UpdateManager.UpdateException.class, () -> manager("1.0.0").download(old));
    }

    @Test void wrongLoaderIsNotOffered() throws Exception {
        UpdateManager neo = new UpdateManager(tmp, new SignatureVerifier(keys.getPublic()), http, MANIFEST_URL, "1.0.0", Loader.NEOFORGE, "26.3");
        publish(1, "1.1.0");  // fabric release only
        assertInstanceOf(CheckResult.UpToDate.class, neo.check());
    }

    @Test void nonHttpsUrlsAreRejected() throws Exception {
        server.put(MANIFEST_URL, envelope(payload(1, "1.1.0", HashScanner.sha256(jar), jar.length, "http://evil.test/a.jar"), keys.getPrivate()));
        assertInstanceOf(CheckResult.Failed.class, manager("1.0.0").check());
        UpdateManager httpManifest = new UpdateManager(tmp, new SignatureVerifier(keys.getPublic()), http, "http://x.test/m.json", "1.0.0", Loader.FABRIC, "26.3");
        assertInstanceOf(CheckResult.Failed.class, httpManifest.check());
    }

    @Test void disabledWithoutKeyOrUrl() {
        assertInstanceOf(CheckResult.Disabled.class,
                new UpdateManager(tmp, null, http, MANIFEST_URL, "1.0.0", Loader.FABRIC, "26.3").check());
        assertInstanceOf(CheckResult.Disabled.class,
                new UpdateManager(tmp, new SignatureVerifier(keys.getPublic()), http, "", "1.0.0", Loader.FABRIC, "26.3").check());
    }

    @Test void cachedManifestIsReverifiedOnLoad() throws Exception {
        publish(1, "1.1.0");
        UpdateManager m = manager("1.0.0");
        m.check();
        assertTrue(m.cachedManifest().isPresent());
        KeyPair other = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        UpdateManager wrongKey = new UpdateManager(tmp, new SignatureVerifier(other.getPublic()), http, MANIFEST_URL, "1.0.0", Loader.FABRIC, "26.3");
        assertTrue(wrongKey.cachedManifest().isEmpty());
    }

    @Test void oversizedManifestFailsSafely() {
        server.put(MANIFEST_URL, new byte[300 * 1024]);
        assertInstanceOf(CheckResult.Failed.class, manager("1.0.0").check());
    }
}
