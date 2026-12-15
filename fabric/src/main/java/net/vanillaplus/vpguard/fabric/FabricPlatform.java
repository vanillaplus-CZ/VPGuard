package net.vanillaplus.vpguard.fabric;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModOrigin;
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

/** Loader adapter for Fabric Loader and (through its compatibility layer) Quilt Loader. */
final class FabricPlatform implements PlatformBridge {
    private static final Logger LOG = LoggerFactory.getLogger("VPGuard");

    private final FabricLoader loader = FabricLoader.getInstance();
    private final PlayerNotifier notifier;

    FabricPlatform(PlayerNotifier notifier) {
        this.notifier = notifier;
    }

    @Override
    public Loader loader() {
        // Quilt Loader provides the Fabric Loader API and registers itself as the "quilt_loader" mod.
        return loader.isModLoaded("quilt_loader") ? Loader.QUILT : Loader.FABRIC;
    }

    @Override
    public String minecraftVersion() {
        return loader.getModContainer("minecraft")
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("unknown");
    }

    @Override
    public String clientVersion() {
        return loader.getModContainer(VPGuardCore.MOD_ID)
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("0.0.0");
    }

    @Override
    public Path configDir() {
        return loader.getConfigDir();
    }

    @Override
    public ModScanner modScanner() {
        return () -> {
            List<ModInfo> out = new ArrayList<>();
            for (ModContainer c : loader.getAllMods()) {
                var meta = c.getMetadata();
                boolean builtin = "builtin".equals(meta.getType());
                String parent = c.getContainingMod().map(p -> p.getMetadata().getId()).orElse(null);
                out.add(new ModInfo(meta.getId(), meta.getName(), meta.getVersion().getFriendlyString(),
                        regularFileOf(c), parent, builtin));
            }
            return out;
        };
    }

    /** The mod's jar, if it is a single regular file on disk; nested jars and dev directories give null. */
    private static Path regularFileOf(ModContainer c) {
        ModOrigin origin = c.getOrigin();
        if (origin.getKind() == ModOrigin.Kind.PATH) {
            List<Path> paths = origin.getPaths();
            if (paths.size() == 1 && Files.isRegularFile(paths.get(0))) {
                return paths.get(0);
            }
        }
        return null;
    }

    @Override
    public Optional<Path> ownJar() {
        return loader.getModContainer(VPGuardCore.MOD_ID).map(FabricPlatform::regularFileOf);
    }

    @Override
    public PlayerNotifier notifier() {
        return notifier;
    }

    @Override
    public void sendToServer(byte[] data) {
        FabricNetworking.send(data, w -> LOG.warn(w));
    }

    @Override
    public void logInfo(String message) {
        LOG.info(message);
    }

    @Override
    public void logWarn(String message, Throwable error) {
        if (error == null) {
            LOG.warn(message);
        } else {
            LOG.warn(message, error);
        }
    }
}
