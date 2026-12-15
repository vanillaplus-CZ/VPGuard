package net.vanillaplus.vpguard.integrity;

import net.vanillaplus.vpguard.config.VPGuardConfig;
import net.vanillaplus.vpguard.model.Loader;
import net.vanillaplus.vpguard.model.SemVer;
import net.vanillaplus.vpguard.scan.HashScanner;
import net.vanillaplus.vpguard.update.UpdateManager;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Self check of the VPGuard client.
 *
 * <p><b>Limits:</b> this runs inside the client, so a determined user can modify or bypass it. Its value is
 * (a) detecting accidental corruption and naive modification, and (b) giving the server one more signal to
 * weigh. The hash of the jar is compared against a <em>signed</em> release manifest when one is cached;
 * the server must independently validate the reported hash.</p>
 */
public final class IntegrityChecker {
    private final HashScanner hashes;
    private final UpdateManager updates;
    private final String clientVersion;
    private final Loader loader;
    private final String minecraftVersion;

    public IntegrityChecker(HashScanner hashes, UpdateManager updates, String clientVersion, Loader loader,
                            String minecraftVersion) {
        this.hashes = hashes;
        this.updates = updates;
        this.clientVersion = clientVersion;
        this.loader = loader;
        this.minecraftVersion = minecraftVersion;
    }

    /**
     * @param ownJar           path of the running VPGuard jar if known
     * @param serverMinVersion minimum client version demanded by the server, or {@code null}
     */
    public IntegrityResult check(Optional<Path> ownJar, VPGuardConfig config, boolean rulesLoaded,
                                 String serverMinVersion) {
        List<String> problems = new ArrayList<>();

        if (!config.isValid()) {
            problems.add("CONFIG_INVALID");
        }
        if (!rulesLoaded) {
            problems.add("RULES_NOT_LOADED");
        }

        boolean versionOk = true;
        if (serverMinVersion != null) {
            if (!SemVer.isValid(serverMinVersion) || !SemVer.isValid(clientVersion)) {
                problems.add("VERSION_UNPARSEABLE");
            } else if (SemVer.parse(clientVersion).compareTo(SemVer.parse(serverMinVersion)) < 0) {
                versionOk = false;
                problems.add("CLIENT_OUTDATED");
            }
        }

        String jarHash = ownJar.flatMap(hashes::sha256).orElse(null);
        Boolean match = null;
        if (jarHash != null) {
            Optional<UpdateManager.VerifiedManifest> cached = updates.cachedManifest();
            if (cached.isPresent()) {
                for (UpdateManager.Release r : cached.get().releases()) {
                    if (r.loader() == loader && r.minecraftVersion().equals(minecraftVersion)
                            && r.version().equals(clientVersion)) {
                        match = r.sha256().equals(jarHash);
                        if (!match) {
                            problems.add("JAR_HASH_MISMATCH");
                        }
                        break;
                    }
                }
            }
        }
        return new IntegrityResult(config.isValid(), rulesLoaded, versionOk, jarHash, match, List.copyOf(problems));
    }
}
