package net.vanillaplus.vpguard.neoforge;

import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.language.IModInfo;
import net.vanillaplus.vpguard.PlatformBridge;
import net.vanillaplus.vpguard.VPGuardCore;
import net.vanillaplus.vpguard.model.Loader;
import net.vanillaplus.vpguard.model.ModInfo;
import net.vanillaplus.vpguard.scan.ModScanner;
import net.vanillaplus.vpguard.ui.PlayerNotifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Loader adapter for NeoForge. */
final class NeoForgePlatform implements PlatformBridge {
    private static final Logger LOG = LoggerFactory.getLogger("VPGuard");

    private final PlayerNotifier notifier;

    NeoForgePlatform(PlayerNotifier notifier) {
        this.notifier = notifier;
    }

    @Override public Loader loader() { return Loader.NEOFORGE; }

    @Override
    public String minecraftVersion() {
        return ModList.get().getModContainerById("minecraft")
                .map(c -> c.getModInfo().getVersion().toString()).orElse("unknown");
    }

    @Override
    public String clientVersion() {
        return ModList.get().getModContainerById(VPGuardCore.MOD_ID)
                .map(c -> c.getModInfo().getVersion().toString()).orElse("0.0.0");
    }

    @Override
    public Path configDir() { return FMLPaths.CONFIGDIR.get(); }

    @Override
    public ModScanner modScanner() {
        return () -> {
            List<ModInfo> out = new ArrayList<>();
            for (IModInfo info : ModList.get().getMods()) {
                boolean builtin = info.getModId().equals("minecraft");
                out.add(new ModInfo(info.getModId(), info.getDisplayName(), info.getVersion().toString(),
                        jarOf(info), null, builtin));
            }
            return out;
        };
    }

    private static Path jarOf(IModInfo info) {
        try {
            Path p = info.getOwningFile().getFile().getFilePath();
            return p != null && Files.isRegularFile(p) ? p : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Override
    public Optional<Path> ownJar() {
        return ModList.get().getMods().stream()
                .filter(i -> i.getModId().equals(VPGuardCore.MOD_ID)).findFirst().map(NeoForgePlatform::jarOf);
    }

    @Override public PlayerNotifier notifier() { return notifier; }

    @Override public void sendToServer(byte[] data) { VPGuardNeoForge.send(data); }

    @Override public void logInfo(String message) { LOG.info(message); }

    @Override
    public void logWarn(String message, Throwable error) {
        if (error == null) LOG.warn(message); else LOG.warn(message, error);
    }
}
