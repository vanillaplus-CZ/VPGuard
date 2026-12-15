package net.vanillaplus.vpguard.fabric;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.Minecraft;
import net.vanillaplus.vpguard.VPGuardCore;
import net.vanillaplus.vpguard.mc.ChatNotifier;
import net.vanillaplus.vpguard.mc.VPGuardPayload;

import java.util.function.Supplier;

/** Fabric API networking glue, shared by the Fabric and Quilt builds (Quilt runs Fabric API mods). */
public final class FabricNetworking {
    private FabricNetworking() { }

    public static void init(Supplier<VPGuardCore> core, ChatNotifier chat) {
        PayloadTypeRegistry.clientboundPlay().register(VPGuardPayload.TYPE, VPGuardPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(VPGuardPayload.TYPE, VPGuardPayload.CODEC);

        ClientPlayNetworking.registerGlobalReceiver(VPGuardPayload.TYPE,
                (payload, context) -> core.get().onServerMessage(payload.data()));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            chat.flush();
            core.get().start();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> core.get().onDisconnect());
    }

    /** Sends raw bytes to the server; the server must have registered {@code vpguard:main}. */
    public static void send(byte[] data, java.util.function.Consumer<String> warn) {
        Minecraft.getInstance().execute(() -> {
            if (ClientPlayNetworking.canSend(VPGuardPayload.TYPE)) {
                ClientPlayNetworking.send(new VPGuardPayload(data));
            } else {
                warn.accept("Server did not announce channel vpguard:main; report not sent");
            }
        });
    }
}
