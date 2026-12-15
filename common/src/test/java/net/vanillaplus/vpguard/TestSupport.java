package net.vanillaplus.vpguard;

import com.google.gson.JsonObject;
import net.vanillaplus.vpguard.model.Loader;
import net.vanillaplus.vpguard.model.ModInfo;
import net.vanillaplus.vpguard.scan.ModScanner;
import net.vanillaplus.vpguard.ui.PlayerNotifier;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

final class TestSupport {
    private TestSupport() { }

    static String nonce() {
        byte[] b = new byte[24];
        new SecureRandom().nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    static JsonObject challenge(String nonce, long ttl) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "challenge");
        o.addProperty("protocol_version", 1);
        o.addProperty("nonce", nonce);
        o.addProperty("issued_at", 1_700_000_000_000L);
        o.addProperty("ttl_ms", ttl);
        return o;
    }

    static final class FakePlatform implements PlatformBridge {
        final Path dir;
        final List<ModInfo> mods;
        final List<byte[]> sent = new ArrayList<>();
        final List<String> messages = new ArrayList<>();
        final List<PlayerNotifier.Level> levels = new ArrayList<>();

        FakePlatform(Path dir, List<ModInfo> mods) { this.dir = dir; this.mods = mods; }

        public Loader loader() { return Loader.FABRIC; }
        public String minecraftVersion() { return "26.3"; }
        public String clientVersion() { return "1.0.0"; }
        public Path configDir() { return dir; }
        public ModScanner modScanner() { return () -> mods; }
        public Optional<Path> ownJar() { return Optional.empty(); }
        public PlayerNotifier notifier() { return (l, m) -> { levels.add(l); messages.add(m); }; }
        public synchronized void sendToServer(byte[] data) { sent.add(data); }
        public void logInfo(String m) { }
        public void logWarn(String m, Throwable t) { }
    }
}
