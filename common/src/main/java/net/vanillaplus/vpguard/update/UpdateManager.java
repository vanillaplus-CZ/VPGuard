package net.vanillaplus.vpguard.update;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import com.google.gson.annotations.SerializedName;
import net.vanillaplus.vpguard.model.Loader;
import net.vanillaplus.vpguard.model.SemVer;
import net.vanillaplus.vpguard.scan.HashScanner;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Checks for and downloads updates.
 *
 * <ul>
 *   <li>The manifest is an envelope {@code {"payload": base64, "signature": base64}}; the Ed25519
 *       signature covers the exact payload bytes, so no canonicalisation is needed.</li>
 *   <li>Downgrade protection: the payload carries a monotonically increasing {@code sequence}; a manifest
 *       with a lower sequence than the highest ever accepted is rejected, and only releases with a higher
 *       version than the running client are offered.</li>
 *   <li>Downloads go to a quarantine folder, are size-limited and SHA-256 verified against the signed
 *       manifest, and are <b>never</b> loaded or executed by VPGuard.</li>
 * </ul>
 */
public final class UpdateManager {
    public static final long MAX_MANIFEST_BYTES = 256 * 1024;
    public static final long MAX_UPDATE_BYTES = 64L * 1024 * 1024;

    /** Update related failure; the message is safe to show to the player. */
    public static final class UpdateException extends Exception {
        public UpdateException(String message) { super(message); }
        public UpdateException(String message, Throwable cause) { super(message, cause); }
    }

    public record Release(String version, Loader loader, String minecraftVersion, URI url, String sha256, long size) { }

    public record VerifiedManifest(long sequence, List<Release> releases) { }

    public sealed interface CheckResult {
        record Disabled(String reason) implements CheckResult { }
        record UpToDate() implements CheckResult { }
        record Available(Release release) implements CheckResult { }
        record Failed(String message) implements CheckResult { }
    }

    // JSON ----------------------------------------------------------------------------------
    static final class Envelope { String payload; String signature; }
    static final class Payload {
        long sequence;
        @SerializedName("issued_at") long issuedAt;
        List<ReleaseJson> releases;
    }
    static final class ReleaseJson {
        String version, loader, url, sha256;
        @SerializedName("minecraft_version") String minecraftVersion;
        long size;
    }
    static final class State { @SerializedName("max_sequence") long maxSequence; }

    private static final Gson GSON = new Gson();

    private final Path dir;
    private final SignatureVerifier verifier;
    private final HttpFetcher http;
    private final String manifestUrl;
    private final String currentVersion;
    private final Loader loader;
    private final String minecraftVersion;

    /**
     * @param dir      working directory, e.g. {@code config/vpguard}
     * @param verifier may be {@code null} when no signing key is bundled (everything is then disabled)
     */
    public UpdateManager(Path dir, SignatureVerifier verifier, HttpFetcher http, String manifestUrl,
                         String currentVersion, Loader loader, String minecraftVersion) {
        this.dir = dir;
        this.verifier = verifier;
        this.http = http;
        this.manifestUrl = manifestUrl == null ? "" : manifestUrl;
        this.currentVersion = currentVersion;
        this.loader = loader;
        this.minecraftVersion = minecraftVersion;
    }

    public Path quarantineDir() { return dir.resolve("updates"); }

    private Path statePath() { return dir.resolve("update-state.json"); }

    private Path cachePath() { return dir.resolve("manifest.cache.json"); }

    // ---- verification -------------------------------------------------------------------------

    /** Verifies signature and structure of a manifest envelope. Does not touch any state. */
    public VerifiedManifest verifyEnvelope(byte[] envelopeBytes) throws UpdateException {
        if (verifier == null) {
            throw new UpdateException("No update signing key is bundled in this build");
        }
        Envelope env;
        byte[] payloadBytes;
        byte[] sig;
        try {
            env = GSON.fromJson(new String(envelopeBytes, StandardCharsets.UTF_8), Envelope.class);
            if (env == null || env.payload == null || env.signature == null) {
                throw new UpdateException("Manifest envelope is incomplete");
            }
            payloadBytes = Base64.getDecoder().decode(env.payload);
            sig = Base64.getDecoder().decode(env.signature);
        } catch (JsonSyntaxException | IllegalArgumentException e) {
            throw new UpdateException("Manifest envelope is malformed", e);
        }
        if (!verifier.verify(payloadBytes, sig)) {
            throw new UpdateException("Manifest signature is invalid");
        }
        Payload p;
        try {
            p = GSON.fromJson(new String(payloadBytes, StandardCharsets.UTF_8), Payload.class);
        } catch (JsonSyntaxException e) {
            throw new UpdateException("Manifest payload is malformed", e);
        }
        if (p == null || p.releases == null || p.sequence < 0) {
            throw new UpdateException("Manifest payload is incomplete");
        }
        List<Release> releases = new ArrayList<>();
        for (ReleaseJson r : p.releases) {
            releases.add(validate(r));
        }
        return new VerifiedManifest(p.sequence, List.copyOf(releases));
    }

    private static Release validate(ReleaseJson r) throws UpdateException {
        if (r == null || r.version == null || !SemVer.isValid(r.version) || r.version.length() > 32
                || !r.version.matches("[0-9A-Za-z.+-]+")) {
            throw new UpdateException("Manifest contains an invalid version");
        }
        Loader l = null;
        for (Loader x : Loader.values()) {
            if (x.id().equals(r.loader)) {
                l = x;
            }
        }
        if (l == null) {
            throw new UpdateException("Manifest contains an unknown loader");
        }
        if (r.minecraftVersion == null || !r.minecraftVersion.matches("[0-9A-Za-z._-]{1,32}")) {
            throw new UpdateException("Manifest contains an invalid Minecraft version");
        }
        if (!HashScanner.isSha256Hex(r.sha256)) {
            throw new UpdateException("Manifest contains an invalid hash");
        }
        if (r.size <= 0 || r.size > MAX_UPDATE_BYTES) {
            throw new UpdateException("Manifest contains an invalid size");
        }
        URI uri;
        try {
            uri = URI.create(r.url);
        } catch (RuntimeException e) {
            throw new UpdateException("Manifest contains an invalid URL");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
            throw new UpdateException("Manifest download URL must be https");
        }
        return new Release(r.version, l, r.minecraftVersion, uri, r.sha256.toLowerCase(Locale.ROOT), r.size);
    }

    // ---- state ----------------------------------------------------------------------------------

    private long storedMaxSequence() {
        try {
            if (Files.isRegularFile(statePath()) && Files.size(statePath()) < 4096) {
                State s = GSON.fromJson(Files.readString(statePath(), StandardCharsets.UTF_8), State.class);
                return s == null ? 0 : Math.max(0, s.maxSequence);
            }
        } catch (IOException | RuntimeException ignored) {
            // treat as no state
        }
        return 0;
    }

    private void storeMaxSequence(long seq) throws UpdateException {
        try {
            Files.createDirectories(dir);
            State s = new State();
            s.maxSequence = seq;
            Files.writeString(statePath(), GSON.toJson(s), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UpdateException("Cannot store update state", e);
        }
    }

    /** The last verified manifest, re-verified on load; empty if none or if verification now fails. */
    public Optional<VerifiedManifest> cachedManifest() {
        try {
            if (verifier != null && Files.isRegularFile(cachePath()) && Files.size(cachePath()) <= MAX_MANIFEST_BYTES) {
                return Optional.of(verifyEnvelope(Files.readAllBytes(cachePath())));
            }
        } catch (IOException | UpdateException ignored) {
            // fall through
        }
        return Optional.empty();
    }

    // ---- check ----------------------------------------------------------------------------------

    public CheckResult check() {
        if (verifier == null) {
            return new CheckResult.Disabled("no signing key bundled");
        }
        if (manifestUrl.isEmpty()) {
            return new CheckResult.Disabled("no manifest URL configured");
        }
        try {
            URI uri = URI.create(manifestUrl);
            if (!"https".equalsIgnoreCase(uri.getScheme())) {
                return new CheckResult.Failed("manifest URL must be https");
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            http.fetch(uri, MAX_MANIFEST_BYTES, bos);
            byte[] raw = bos.toByteArray();
            VerifiedManifest m = verifyEnvelope(raw);

            long stored = storedMaxSequence();
            if (m.sequence() < stored) {
                return new CheckResult.Failed("manifest rollback detected (sequence " + m.sequence() + " < " + stored + ")");
            }
            if (m.sequence() > stored) {
                storeMaxSequence(m.sequence());
            }
            Files.createDirectories(dir);
            Files.write(cachePath(), raw);

            SemVer current = SemVer.parse(currentVersion);
            Release best = null;
            for (Release r : m.releases()) {
                if (r.loader() == loader && r.minecraftVersion().equals(minecraftVersion)
                        && SemVer.parse(r.version()).compareTo(current) > 0
                        && (best == null || SemVer.parse(r.version()).compareTo(SemVer.parse(best.version())) > 0)) {
                    best = r;
                }
            }
            return best == null ? new CheckResult.UpToDate() : new CheckResult.Available(best);
        } catch (UpdateException e) {
            return new CheckResult.Failed(e.getMessage());
        } catch (IOException | RuntimeException e) {
            return new CheckResult.Failed("update check failed: " + e.getClass().getSimpleName());
        }
    }

    // ---- download -------------------------------------------------------------------------------

    /**
     * Downloads a release into the quarantine folder after verifying size and SHA-256.
     * The file is never installed or executed by VPGuard; the player has to move it manually.
     */
    public Path download(Release r) throws UpdateException {
        if (SemVer.parse(r.version()).compareTo(SemVer.parse(currentVersion)) <= 0) {
            throw new UpdateException("Refusing to download a release that is not newer");
        }
        if (r.loader() != loader || !r.minecraftVersion().equals(minecraftVersion)) {
            throw new UpdateException("Release does not match this loader / Minecraft version");
        }
        Path outDir = quarantineDir();
        String fileName = "vpguard-client-" + r.version() + "-" + r.loader().id() + "-" + r.minecraftVersion() + ".jar";
        Path tmp = null;
        try {
            Files.createDirectories(outDir);
            tmp = Files.createTempFile(outDir, "download-", ".part");
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            long written;
            try (OutputStream raw = Files.newOutputStream(tmp);
                 CountingStream counting = new CountingStream(new DigestOutputStream(raw, md))) {
                http.fetch(r.url(), Math.min(r.size(), MAX_UPDATE_BYTES), counting);
                written = counting.count;
            }
            if (written != r.size()) {
                throw new UpdateException("Downloaded size does not match the signed manifest");
            }
            if (!HexFormat.of().formatHex(md.digest()).equals(r.sha256())) {
                throw new UpdateException("Downloaded file hash does not match the signed manifest");
            }
            Path dest = outDir.resolve(fileName);
            Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            tmp = null;
            return dest;
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new UpdateException("Download failed: " + e.getMessage(), e);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // best effort
                }
            }
        }
    }

    private static final class CountingStream extends OutputStream {
        private final OutputStream out;
        long count;

        CountingStream(OutputStream out) { this.out = out; }

        @Override public void write(int b) throws IOException { out.write(b); count++; }

        @Override public void write(byte[] b, int off, int len) throws IOException { out.write(b, off, len); count += len; }

        @Override public void close() throws IOException { out.close(); }
    }
}
