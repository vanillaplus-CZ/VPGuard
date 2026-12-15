package net.vanillaplus.vpguard;

import net.vanillaplus.vpguard.model.Loader;
import net.vanillaplus.vpguard.scan.ModScanner;
import net.vanillaplus.vpguard.ui.PlayerNotifier;

import java.nio.file.Path;
import java.util.Optional;

/** Everything the common core needs from a loader adapter. */
public interface PlatformBridge {
    Loader loader();

    String minecraftVersion();

    /** Version of this VPGuard client build. */
    String clientVersion();

    /** The loader's config directory; VPGuard uses {@code <configDir>/vpguard}. */
    Path configDir();

    ModScanner modScanner();

    /** Path of the running VPGuard jar if it is a regular file (empty in development environments). */
    Optional<Path> ownJar();

    PlayerNotifier notifier();

    /** Sends raw bytes on channel {@code vpguard:main} to the server. May be called from any thread. */
    void sendToServer(byte[] data);

    void logInfo(String message);

    void logWarn(String message, Throwable error);
}
