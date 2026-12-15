package net.vanillaplus.vpguard.net;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Client side of the challenge/response handshake.
 *
 * <ul>
 *   <li>Every challenge carries a one-time nonce; a nonce that was already seen (replay) is rejected.</li>
 *   <li>A challenge is valid for {@code ttl_ms} measured on the <em>client's monotonic clock</em> from the
 *       moment it was received; no wall-clock comparison is made, so wrong system clocks cannot break it.</li>
 *   <li>Protocol version, nonce shape and TTL bounds are validated; unsupported versions are rejected.</li>
 *   <li>Accepted challenges are rate limited to guard against floods.</li>
 * </ul>
 * The server is responsible for invalidating the nonce after the first accepted report.
 */
public final class ClientHandshake {
    public sealed interface Outcome {
        record Accepted(Challenge challenge) implements Outcome { }
        record Rejected(String reason) implements Outcome { }
    }

    private static final int SEEN_CAPACITY = 256;
    private static final long MIN_INTERVAL_NANOS = 250_000_000L;

    private final LongSupplier nanoClock;
    private final Map<String, Boolean> seenNonces = new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > SEEN_CAPACITY;
        }
    };
    private String activeNonce;
    private long activeDeadlineNanos;
    private long lastAcceptedNanos;
    private boolean anyAccepted;

    public ClientHandshake() {
        this(System::nanoTime);
    }

    public ClientHandshake(LongSupplier nanoClock) {
        this.nanoClock = nanoClock;
    }

    public synchronized Outcome acceptChallenge(JsonObject msg) {
        try {
            long version = MessageCodec.num(msg, "protocol_version");
            if (version < ProtocolConstants.MIN_SUPPORTED_PROTOCOL || version > ProtocolConstants.PROTOCOL_VERSION) {
                return new Outcome.Rejected("unsupported protocol version " + version);
            }
            String nonce = MessageCodec.str(msg, "nonce");
            validateNonce(nonce);
            long ttl = MessageCodec.num(msg, "ttl_ms");
            if (ttl < ProtocolConstants.MIN_TTL_MS || ttl > ProtocolConstants.MAX_TTL_MS) {
                return new Outcome.Rejected("ttl_ms out of range");
            }
            long issuedAt = msg.has("issued_at") ? MessageCodec.num(msg, "issued_at") : 0;
            String minClient = null;
            JsonElement mc = msg.get("min_client_version");
            if (mc != null && !mc.isJsonNull()) {
                minClient = MessageCodec.str(msg, "min_client_version");
                if (minClient.length() > 32) {
                    return new Outcome.Rejected("min_client_version too long");
                }
            }

            long now = nanoClock.getAsLong();
            if (seenNonces.containsKey(nonce)) {
                return new Outcome.Rejected("replayed nonce");
            }
            if (anyAccepted && now - lastAcceptedNanos < MIN_INTERVAL_NANOS) {
                return new Outcome.Rejected("challenges arriving too fast");
            }
            seenNonces.put(nonce, Boolean.TRUE);
            anyAccepted = true;
            lastAcceptedNanos = now;
            activeNonce = nonce;
            activeDeadlineNanos = now + ttl * 1_000_000L;
            return new Outcome.Accepted(new Challenge(nonce, issuedAt, ttl, minClient));
        } catch (ProtocolException e) {
            return new Outcome.Rejected(e.getMessage());
        }
    }

    private static void validateNonce(String nonce) throws ProtocolException {
        if (nonce.length() > 96) {
            throw new ProtocolException("nonce too long");
        }
        byte[] raw;
        try {
            raw = Base64.getUrlDecoder().decode(nonce);
        } catch (IllegalArgumentException e) {
            throw new ProtocolException("nonce is not base64url");
        }
        if (raw.length < ProtocolConstants.MIN_NONCE_BYTES || raw.length > ProtocolConstants.MAX_NONCE_BYTES) {
            throw new ProtocolException("nonce has invalid length");
        }
    }

    /** True while {@code nonce} is the latest accepted challenge and its TTL has not elapsed. */
    public synchronized boolean isActive(String nonce) {
        return nonce != null && nonce.equals(activeNonce) && nanoClock.getAsLong() < activeDeadlineNanos;
    }

    /** Forgets the active challenge (used on disconnect). Seen nonces are kept for replay protection. */
    public synchronized void reset() {
        activeNonce = null;
    }
}
