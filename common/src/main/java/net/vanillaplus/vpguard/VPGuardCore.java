package net.vanillaplus.vpguard;

import com.google.gson.JsonObject;
import net.vanillaplus.vpguard.classify.ModClassifier;
import net.vanillaplus.vpguard.classify.RuleSet;
import net.vanillaplus.vpguard.config.VPGuardConfig;
import net.vanillaplus.vpguard.integrity.IntegrityChecker;
import net.vanillaplus.vpguard.integrity.IntegrityResult;
import net.vanillaplus.vpguard.model.ClassifiedMod;
import net.vanillaplus.vpguard.model.ModInfo;
import net.vanillaplus.vpguard.net.Challenge;
import net.vanillaplus.vpguard.net.ClientHandshake;
import net.vanillaplus.vpguard.net.MessageCodec;
import net.vanillaplus.vpguard.net.ProtocolConstants;
import net.vanillaplus.vpguard.net.ProtocolException;
import net.vanillaplus.vpguard.net.ReportManager;
import net.vanillaplus.vpguard.scan.HashScanner;
import net.vanillaplus.vpguard.ui.NotificationManager;
import net.vanillaplus.vpguard.update.HttpFetcher;
import net.vanillaplus.vpguard.update.JdkHttpFetcher;
import net.vanillaplus.vpguard.update.SignatureVerifier;
import net.vanillaplus.vpguard.update.UpdateManager;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Wires all modules together. Loader adapters create one instance, call {@link #start()} once the game is up,
 * forward every {@code vpguard:main} payload to {@link #onServerMessage(byte[])} and call
 * {@link #onDisconnect()} when the connection ends.
 */
public final class VPGuardCore {
    public static final String MOD_ID = "vpguard_client";

    private final PlatformBridge platform;
    private final VPGuardConfig config;
    private final RuleSet rules;
    private final boolean rulesLoaded;
    private final ModClassifier classifier;
    private final HashScanner hashScanner;
    private final UpdateManager updates;
    private final IntegrityChecker integrity;
    private final ClientHandshake handshake;
    private final ReportManager reports;
    private final NotificationManager notifications;
    private final ExecutorService executor;

    private volatile CompletableFuture<ScanSnapshot> snapshot;
    private volatile boolean errorShownThisConnection;
    private volatile String lastAnsweredNonce;

    public static VPGuardCore create(PlatformBridge platform) {
        return new VPGuardCore(platform, new JdkHttpFetcher(), SignatureVerifier.loadBundled().orElse(null));
    }

    /** Test seam: inject the HTTP layer and signing key. */
    public VPGuardCore(PlatformBridge platform, HttpFetcher http, SignatureVerifier verifier) {
        this.platform = platform;
        Path dir = platform.configDir().resolve("vpguard");
        this.config = VPGuardConfig.load(dir.resolve("config.json"));
        for (String p : config.problems()) {
            platform.logWarn("Invalid VPGuard config, using defaults: " + p, null);
        }
        RuleSet loaded;
        boolean ok;
        try {
            loaded = RuleSet.loadBundled();
            ok = true;
        } catch (RuleSet.InvalidRulesException e) {
            platform.logWarn("Cannot load bundled rules; all mods will be reported as UNKNOWN", e);
            loaded = RuleSet.empty();
            ok = false;
        }
        this.rules = loaded;
        this.rulesLoaded = ok;
        this.classifier = new ModClassifier(rules);
        this.hashScanner = new HashScanner(dir.resolve("hash-cache.json"));
        this.updates = new UpdateManager(dir, verifier, http, config.updateManifestUrl, platform.clientVersion(),
                platform.loader(), platform.minecraftVersion());
        this.integrity = new IntegrityChecker(hashScanner, updates, platform.clientVersion(), platform.loader(),
                platform.minecraftVersion());
        this.handshake = new ClientHandshake();
        this.reports = new ReportManager(platform.clientVersion(), platform.loader(), platform.minecraftVersion(),
                config.maxMessageBytes);
        this.notifications = new NotificationManager(platform.notifier(), config.language, config.notifyOnClean);
        this.executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "VPGuard-worker");
            t.setDaemon(true);
            return t;
        });
    }

    public VPGuardConfig config() { return config; }

    /** Starts the background scan (and the optional update check). Safe to call once. */
    public synchronized void start() {
        if (snapshot != null) {
            return;
        }
        snapshot = CompletableFuture.supplyAsync(this::scan, executor);
        if (config.updateCheckEnabled) {
            executor.execute(this::checkForUpdate);
        }
    }

    private ScanSnapshot scan() {
        List<ClassifiedMod> out = new ArrayList<>();
        for (ModInfo m : platform.modScanner().scan()) {
            String sha = hashScanner.sha256(m.file()).orElse(null);
            out.add(classifier.classify(m, sha));
        }
        hashScanner.persist();
        platform.logInfo("VPGuard scanned " + out.size() + " mods (rules " + rules.rulesVersion() + ")");
        return new ScanSnapshot(List.copyOf(out), rules.rulesVersion());
    }

    private void checkForUpdate() {
        try {
            UpdateManager.CheckResult r = updates.check();
            if (r instanceof UpdateManager.CheckResult.Available a) {
                notifications.updateAvailable(a.release().version());
                Path file = updates.download(a.release());
                notifications.updateDownloaded(a.release().version(), file.getFileName().toString());
            } else if (r instanceof UpdateManager.CheckResult.Failed f) {
                platform.logWarn("Update check failed: " + f.message(), null);
            }
        } catch (UpdateManager.UpdateException e) {
            notifications.updateFailed(e.getMessage());
        } catch (RuntimeException e) {
            platform.logWarn("Unexpected update error", e);
        }
    }

    /** Handles one payload received on {@code vpguard:main}. Never throws. */
    public void onServerMessage(byte[] data) {
        try {
            JsonObject msg = MessageCodec.parse(data, ProtocolConstants.MAX_CLIENTBOUND_BYTES);
            switch (MessageCodec.str(msg, "type")) {
                case "challenge" -> onChallenge(msg);
                case "verdict" -> onVerdict(msg);
                default -> { /* ignore unknown message types for forward compatibility */ }
            }
        } catch (ProtocolException e) {
            platform.logWarn("Ignoring invalid server message: " + e.getMessage(), null);
            commError("invalid server message");
        } catch (RuntimeException e) {
            platform.logWarn("Unexpected error handling server message", e);
        }
    }

    private void onChallenge(JsonObject msg) {
        ClientHandshake.Outcome o = handshake.acceptChallenge(msg);
        if (o instanceof ClientHandshake.Outcome.Rejected r) {
            platform.logWarn("Challenge rejected: " + r.reason(), null);
            commError("challenge rejected (" + r.reason() + ")");
            return;
        }
        Challenge c = ((ClientHandshake.Outcome.Accepted) o).challenge();
        start(); // no-op if already running
        snapshot.whenCompleteAsync((snap, err) -> {
            if (err != null) {
                platform.logWarn("Scan failed", err);
                commError("scan failed");
                return;
            }
            respond(c, snap);
        }, executor);
    }

    private void respond(Challenge c, ScanSnapshot snap) {
        try {
            IntegrityResult ir = integrity.check(platform.ownJar(), config, rulesLoaded, c.minClientVersion());
            List<byte[]> chunks = reports.build(c.nonce(), snap.mods(), snap.rulesVersion(), ir);
            for (byte[] chunk : chunks) {
                if (!handshake.isActive(c.nonce())) {
                    commError("challenge expired before the report could be sent");
                    return;
                }
                platform.sendToServer(chunk);
            }
            lastAnsweredNonce = c.nonce();
            notifications.reportSent(snap, ir, chunks.size());
        } catch (ProtocolException e) {
            platform.logWarn("Cannot build report: " + e.getMessage(), null);
            commError("cannot build report");
        } catch (RuntimeException e) {
            platform.logWarn("Unexpected error while reporting", e);
            commError("internal error");
        }
    }

    private void onVerdict(JsonObject msg) throws ProtocolException {
        String status = MessageCodec.str(msg, "status");
        String text = msg.has("message") ? MessageCodec.str(msg, "message") : "";
        notifications.serverVerdict(status, text);
    }

    private void commError(String detail) {
        if (!errorShownThisConnection) {   // do not let a hostile server spam the chat
            errorShownThisConnection = true;
            notifications.communicationError(detail);
        }
    }

    /** Resets per-connection state. */
    public void onDisconnect() {
        handshake.reset();
        errorShownThisConnection = false;
    }

    /** Nonce of the last challenge that was answered completely, or {@code null}. */
    public String lastAnsweredNonce() { return lastAnsweredNonce; }

    public void shutdown() {
        executor.shutdown();
    }
}
