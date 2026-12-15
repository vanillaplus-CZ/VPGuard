package net.vanillaplus.vpguard.neoforge;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.DirectionalPayloadHandler;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.vanillaplus.vpguard.VPGuardCore;
import net.vanillaplus.vpguard.mc.ChatNotifier;
import net.vanillaplus.vpguard.mc.VPGuardPayload;

/** NeoForge client entrypoint (the mod is never loaded on a dedicated server). */
@Mod(value = VPGuardCore.MOD_ID, dist = Dist.CLIENT)
public final class VPGuardNeoForge {
    private final ChatNotifier chat = new ChatNotifier();
    private final VPGuardCore core;

    public VPGuardNeoForge(IEventBus modBus) {
        this.core = VPGuardCore.create(new NeoForgePlatform(chat));

        modBus.addListener(RegisterPayloadHandlersEvent.class, this::registerPayloads);
        modBus.addListener(FMLClientSetupEvent.class, e -> core.start());

        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingIn.class, e -> {
            chat.flush();
            core.start();
        });
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> core.onDisconnect());
    }

    private void registerPayloads(RegisterPayloadHandlersEvent event) {
        // optional(): the server (Paper) does not have to know this channel for the client to connect.
        PayloadRegistrar registrar = event.registrar("1").optional();
        registrar.playBidirectional(VPGuardPayload.TYPE, VPGuardPayload.CODEC,
                new DirectionalPayloadHandler<>(
                        (payload, context) -> core.onServerMessage(payload.data()),
                        (payload, context) -> { /* serverbound handling does not exist on a client-only mod */ }));
    }

    static void send(byte[] data) {
        net.minecraft.client.Minecraft.getInstance().execute(
                () -> ClientPacketDistributor.sendToServer(new VPGuardPayload(data)));
    }
}
