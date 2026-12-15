package net.vanillaplus.vpguard.mc;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.vanillaplus.vpguard.net.ProtocolConstants;

/**
 * Raw-bytes payload for channel {@code vpguard:main}. Paper's plugin messaging delivers and expects the
 * payload body as plain bytes (no length prefix), so the codec reads/writes exactly the remaining bytes.
 * Used by the Fabric, Quilt and NeoForge adapters (Forge uses its own channel API).
 */
public final class VPGuardPayload implements CustomPacketPayload {
    public static final Type<VPGuardPayload> TYPE = new Type<>(
            Identifier.fromNamespaceAndPath(ProtocolConstants.CHANNEL_NAMESPACE, ProtocolConstants.CHANNEL_PATH));

    public static final StreamCodec<FriendlyByteBuf, VPGuardPayload> CODEC =
            CustomPacketPayload.codec(VPGuardPayload::write, VPGuardPayload::new);

    private final byte[] data;

    public VPGuardPayload(byte[] data) {
        this.data = data;
    }

    private VPGuardPayload(FriendlyByteBuf buf) {
        int n = buf.readableBytes();
        if (n > ProtocolConstants.MAX_CLIENTBOUND_BYTES) {
            buf.skipBytes(n);                    // drop it, never allocate attacker-chosen sizes
            this.data = new byte[0];
        } else {
            this.data = new byte[n];
            buf.readBytes(this.data);
        }
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeBytes(data);
    }

    public byte[] data() {
        return data;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
