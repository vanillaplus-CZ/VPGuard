package net.vanillaplus.vpguard;

import net.vanillaplus.vpguard.config.VPGuardConfig;
import net.vanillaplus.vpguard.integrity.IntegrityChecker;
import net.vanillaplus.vpguard.integrity.IntegrityResult;
import net.vanillaplus.vpguard.model.*;
import net.vanillaplus.vpguard.scan.HashScanner;
import net.vanillaplus.vpguard.ui.NotificationManager;
import net.vanillaplus.vpguard.ui.PlayerNotifier;
import net.vanillaplus.vpguard.update.SignatureVerifier;
import net.vanillaplus.vpguard.update.UpdateManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class MiscTest {
    @TempDir Path tmp;

    // ---- SemVer --------------------------------------------------------------------------
    @Test void semverOrdering() {
        assertTrue(SemVer.parse("1.0.1").compareTo(SemVer.parse("1.0.0")) > 0);
        assertTrue(SemVer.parse("1.10.0").compareTo(SemVer.parse("1.9.0")) > 0);
        assertTrue(SemVer.parse("1.0.0").compareTo(SemVer.parse("1.0.0-beta")) > 0);
        assertEquals(0, SemVer.parse("1.0").compareTo(SemVer.parse("1.0.0")));
        assertFalse(SemVer.isValid("abc"));
        assertFalse(SemVer.isValid(null));
    }

    // ---- Config --------------------------------------------------------------------------
    @Test void configCreatedWithDefaultsAndValid() {
        VPGuardConfig c = VPGuardConfig.load(tmp.resolve("cfg/config.json"));
        assertTrue(c.isValid());
        assertTrue(Files.exists(tmp.resolve("cfg/config.json")));
        assertEquals("cs", c.language);
        assertTrue(VPGuardConfig.load(tmp.resolve("cfg/config.json")).isValid());
    }

    @Test void invalidConfigFallsBackToDefaultsAndIsFlagged() throws IOException {
        Path f = tmp.resolve("config.json");
        Files.writeString(f, "{\"config_version\":1,\"language\":\"de\",\"max_message_bytes\":999999,\"update_manifest_url\":\"http://x\"}");
        VPGuardConfig c = VPGuardConfig.load(f);
        assertFalse(c.isValid());
        assertTrue(c.problems().size() >= 3);
        assertEquals("cs", c.language);
        assertEquals(VPGuardConfig.MAX_MESSAGE_BYTES, c.maxMessageBytes);
        Files.writeString(f, "garbage");
        assertFalse(VPGuardConfig.load(f).isValid());
        assertEquals("garbage", Files.readString(f)); // user file is not overwritten
    }

    // ---- Integrity -----------------------------------------------------------------------
    private IntegrityChecker checker(String version) {
        UpdateManager um = new UpdateManager(tmp, null, (u, m, s) -> { }, "", version, Loader.FABRIC, "26.3");
        return new IntegrityChecker(new HashScanner(null), um, version, Loader.FABRIC, "26.3");
    }

    @Test void integrityOkWithoutReference() throws IOException {
        Path jar = tmp.resolve("vpguard.jar");
        Files.writeString(jar, "jar");
        IntegrityResult r = checker("1.0.0").check(Optional.of(jar), new VPGuardConfig(), true, null);
        assertEquals(IntegrityResult.Status.OK, r.status());
        assertNull(r.officialMatch());
        assertNotNull(r.jarSha256());
    }

    @Test void integrityDetectsOutdatedClientAndBadConfigAndMissingRules() {
        IntegrityResult r = checker("1.0.0").check(Optional.empty(), new VPGuardConfig(), true, "1.2.0");
        assertFalse(r.clientVersionSupported());
        assertEquals(IntegrityResult.Status.WARN, r.status());
        assertTrue(r.problems().contains("CLIENT_OUTDATED"));
        assertEquals(IntegrityResult.Status.FAIL, checker("1.0.0").check(Optional.empty(), new VPGuardConfig(), false, null).status());
        assertTrue(checker("1.0.0").check(Optional.empty(), new VPGuardConfig(), true, "garbage").problems().contains("VERSION_UNPARSEABLE"));
    }

    // ---- Notifications ---------------------------------------------------------------------
    @Test void notificationsListForbiddenAndUnknownAndSanitiseServerText() {
        List<String> msgs = new ArrayList<>();
        NotificationManager nm = new NotificationManager((l, m) -> msgs.add(l + ":" + m), "en", true);
        List<ClassifiedMod> mods = List.of(
                new ClassifiedMod("evil", "evil", "1", Classification.BLACKLIST, null, "ID_BLACKLIST", null, false),
                new ClassifiedMod("who", "who", "1", Classification.UNKNOWN, null, "NOT_LISTED", null, false));
        IntegrityResult ok = new IntegrityResult(true, true, true, null, null, List.of());
        nm.reportSent(new ScanSnapshot(mods, "r"), ok, 1);
        String all = String.join("\n", msgs);
        assertTrue(all.contains("Forbidden") && all.contains("evil"));
        assertTrue(all.contains("moderator review") && all.contains("who"));
        msgs.clear();
        nm.serverVerdict("REVIEW", "line1\nline2\u0007" + "x".repeat(500));
        assertEquals(1, msgs.size());
        assertFalse(msgs.get(0).contains("\n"));
        assertTrue(msgs.get(0).length() < 300);
        msgs.clear();
        nm.serverVerdict("SOMETHING_ELSE", "x");
        assertTrue(msgs.isEmpty());
    }

    @Test void cleanScanShowsOkOnlyIfEnabled() {
        List<String> msgs = new ArrayList<>();
        IntegrityResult ok = new IntegrityResult(true, true, true, null, null, List.of());
        new NotificationManager((l, m) -> msgs.add(m), "cs", false).reportSent(new ScanSnapshot(List.of(), "r"), ok, 1);
        assertEquals(1, msgs.size()); // only "sent" line
        msgs.clear();
        new NotificationManager((l, m) -> msgs.add(m), "cs", true).reportSent(new ScanSnapshot(List.of(), "r"), ok, 1);
        assertEquals(2, msgs.size());
    }

    // ---- Signature verifier ----------------------------------------------------------------
    @Test void bundledKeyIsAbsentUntilConfigured() {
        // the repository intentionally ships no signing key; updates stay disabled until one is added
        assertTrue(SignatureVerifier.loadBundled().isEmpty());
    }
}
