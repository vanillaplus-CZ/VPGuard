package net.vanillaplus.vpguard.net;

/** Wire protocol constants. See PROTOCOL.md. */
public final class ProtocolConstants {
    private ProtocolConstants() { }

    /** Plugin messaging channel (namespace:path). */
    public static final String CHANNEL = "vpguard:main";
    public static final String CHANNEL_NAMESPACE = "vpguard";
    public static final String CHANNEL_PATH = "main";

    /** Protocol version spoken by this client. */
    public static final int PROTOCOL_VERSION = 1;
    public static final int MIN_SUPPORTED_PROTOCOL = 1;

    /** Minecraft limits serverbound custom payloads to 32767 bytes. */
    public static final int HARD_SERVERBOUND_LIMIT = 32767;
    /** Largest clientbound message the client is willing to parse. */
    public static final int MAX_CLIENTBOUND_BYTES = 16 * 1024;

    public static final int MIN_NONCE_BYTES = 16;
    public static final int MAX_NONCE_BYTES = 64;
    public static final long MIN_TTL_MS = 1_000;
    public static final long MAX_TTL_MS = 120_000;
    public static final int MAX_REPORT_CHUNKS = 16;
    public static final int MAX_VERDICT_MESSAGE = 200;
}
