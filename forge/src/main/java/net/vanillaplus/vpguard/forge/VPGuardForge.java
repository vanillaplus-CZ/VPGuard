package net.vanillaplus.vpguard.forge;

import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.EventNetworkChannel;
import net.vanillaplus.vpguard.VPGuardCore;
import net.vanillaplus.vpguard.mc.ChatNotifier;
import net.vanillaplus.vpguard.net.ProtocolConstants;

/**
 * Forge client entrypoint. Uses Forge's {@link EventNetworkChannel}, which hands over the raw payload bytes of
 * {@code vpguard:main} exactly as a Paper plugin sends them. The channel is {@code optional()} so servers
 * without Forge (and without this channel) are not affected.
 */
@Mod(VPGuardCore.MOD_ID)
public final class VPGuardForge {
    private static final Identifier CHANNEL_ID = Identifier.fromNamespaceAndPath(
            ProtocolConstants.CHANNEL_NAMESPACE, ProtocolConstants.CHANNEL_PATH);

    private static EventNetworkChannel channel;
    private final ChatNotifier chat = new ChatNotifier();
    private VPGuardCore core;

    public VPGuardForge(FMLJavaModLoadingContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return; // client-only mod: do nothing on a dedicated server
        }
        core = VPGuardCore.create(new ForgePlatform(chat));

        channel = ChannelBuilder.named(CHANNEL_ID)
                .networkProtocolVersion(1)
                .optional()
                .eventNetworkChannel();
        channel.addListener(event -> {
            FriendlyByteBuf buf = event.getPayload();
            int n = buf.readableBytes();
            if (n > ProtocolConstants.MAX_CLIENTBOUND_BYTES) {
                buf.skipBytes(n);
                return;
            }
            byte[] data = new byte[n];
            buf.readBytes(data);
            core.onServerMessage(data);
            event.getSource().setPacketHandled(true);
        });

        ClientPlayerNetworkEvent.LoggingIn.BUS.addListener(e -> {
            chat.flush();
            core.start();
        });
        ClientPlayerNetworkEvent.LoggingOut.BUS.addListener(e -> core.onDisconnect());
        core.start();
    }

    static void send(byte[] data) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (channel == null || mc.getConnection() == null) {
                return;
            }
            FriendlyByteBuf buf = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer(data.length));
            buf.writeBytes(data);
            channel.send(buf, mc.getConnection().getConnection());
        });
    }
}
