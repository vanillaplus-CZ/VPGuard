package net.vanillaplus.vpguard.fabric;

import net.fabricmc.api.ClientModInitializer;
import net.vanillaplus.vpguard.VPGuardCore;
import net.vanillaplus.vpguard.mc.ChatNotifier;

/** Fabric (and Quilt, via its Fabric compatibility layer) client entrypoint. */
public final class VPGuardFabricClient implements ClientModInitializer {
    private static volatile VPGuardCore core;

    @Override
    public void onInitializeClient() {
        ChatNotifier chat = new ChatNotifier();
        core = VPGuardCore.create(new FabricPlatform(chat));
        FabricNetworking.init(() -> core, chat);
        core.start();
    }
}
