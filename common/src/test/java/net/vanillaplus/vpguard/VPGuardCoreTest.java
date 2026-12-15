package net.vanillaplus.vpguard;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.vanillaplus.vpguard.model.ModInfo;
import net.vanillaplus.vpguard.TestSupport.FakePlatform;
import net.vanillaplus.vpguard.ui.PlayerNotifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static net.vanillaplus.vpguard.TestSupport.challenge;
import static net.vanillaplus.vpguard.TestSupport.nonce;
import static org.junit.jupiter.api.Assertions.*;

/** End-to-end test of the common core against a fake loader. */
class VPGuardCoreTest {
    @TempDir Path tmp;

    private FakePlatform platform() throws Exception {
        Path jar = tmp.resolve("mods/evil.jar");
        Files.createDirectories(jar.getParent());
        Files.writeString(jar, "evil-bytes");
        return new FakePlatform(tmp.resolve("config"), List.of(
                new ModInfo("minecraft", "Minecraft", "26.3", null, null, true),
                new ModInfo("vpguard_client", "VPGuard", "1.0.0", null, null, false),
                new ModInfo("meteor-client", "Meteor", "1.0", jar, null, false),
                new ModInfo("somemod", "Some", "2.0", null, null, false)));
    }

    private static byte[] bytes(JsonObject o) { return o.toString().getBytes(StandardCharsets.UTF_8); }

    private static void await(java.util.function.BooleanSupplier c) throws InterruptedException {
        for (int i = 0; i < 200 && !c.getAsBoolean(); i++) Thread.sleep(25);
        assertTrue(c.getAsBoolean(), "timed out");
    }

    @Test void challengeProducesReportAndNotifications() throws Exception {
        FakePlatform p = platform();
        VPGuardCore core = new VPGuardCore(p, (u, m, s) -> { }, null);
        String n = nonce();
        core.onServerMessage(bytes(challenge(n, 30_000)));
        await(() -> core.lastAnsweredNonce() != null);

        assertEquals(1, p.sent.size());
        JsonObject report = JsonParser.parseString(new String(p.sent.get(0), StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals(n, report.get("nonce").getAsString());
        assertEquals(3, report.getAsJsonArray("mods").size());   // builtin "minecraft" omitted
        String json = report.toString();
        assertTrue(json.contains("BLACKLIST"));
        assertTrue(json.contains("UNKNOWN"));
        assertFalse(json.contains(tmp.toString()), "no local paths may leak");
        // the file-backed mod carries a hash, the others do not
        assertTrue(report.getAsJsonArray("mods").toString().contains("\"sha256\":\""));
        String shown = String.join("\n", p.messages);
        assertTrue(shown.contains("meteor-client"));
        assertTrue(shown.contains("somemod"));
        core.shutdown();
    }

    @Test void replayedChallengeIsNotAnsweredTwice() throws Exception {
        FakePlatform p = platform();
        VPGuardCore core = new VPGuardCore(p, (u, m, s) -> { }, null);
        byte[] ch = bytes(challenge(nonce(), 30_000));
        core.onServerMessage(ch);
        await(() -> core.lastAnsweredNonce() != null);
        Thread.sleep(300);
        core.onServerMessage(ch);
        Thread.sleep(300);
        assertEquals(1, p.sent.size());
        core.shutdown();
    }

    @Test void garbageAndOversizedMessagesNeverThrowAndShowOneError() throws Exception {
        FakePlatform p = platform();
        VPGuardCore core = new VPGuardCore(p, (u, m, s) -> { }, null);
        core.onServerMessage("{{{{".getBytes(StandardCharsets.UTF_8));
        core.onServerMessage(new byte[100_000]);
        core.onServerMessage(new byte[0]);
        core.onServerMessage("{\"type\":\"unknown\"}".getBytes(StandardCharsets.UTF_8));
        assertEquals(1, p.levels.stream().filter(l -> l == PlayerNotifier.Level.ERROR).count());
        assertTrue(p.sent.isEmpty());
        core.onDisconnect();
        core.onServerMessage("{{{{".getBytes(StandardCharsets.UTF_8));
        assertEquals(2, p.levels.stream().filter(l -> l == PlayerNotifier.Level.ERROR).count());
    }

    @Test void verdictIsShownToPlayer() throws Exception {
        FakePlatform p = platform();
        VPGuardCore core = new VPGuardCore(p, (u, m, s) -> { }, null);
        JsonObject v = new JsonObject();
        v.addProperty("type", "verdict");
        v.addProperty("status", "REVIEW");
        v.addProperty("message", "please wait for a moderator");
        core.onServerMessage(bytes(v));
        assertTrue(p.messages.get(0).contains("please wait"));
    }

    @Test void unsupportedProtocolVersionGetsNoReport() throws Exception {
        FakePlatform p = platform();
        VPGuardCore core = new VPGuardCore(p, (u, m, s) -> { }, null);
        JsonObject c = challenge(nonce(), 30_000);
        c.addProperty("protocol_version", 7);
        core.onServerMessage(bytes(c));
        Thread.sleep(200);
        assertTrue(p.sent.isEmpty());
        assertFalse(p.messages.isEmpty());
    }
}
