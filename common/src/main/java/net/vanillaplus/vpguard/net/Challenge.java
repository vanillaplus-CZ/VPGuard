package net.vanillaplus.vpguard.net;

/**
 * A validated challenge from the server.
 *
 * @param nonce            the nonce exactly as received (base64url, no padding)
 * @param issuedAtMillis   server clock; informational only, the client does not trust or compare clocks
 * @param ttlMillis        validity measured from the moment the client received the challenge
 * @param minClientVersion minimum client version required by the server, or {@code null}
 */
public record Challenge(String nonce, long issuedAtMillis, long ttlMillis, String minClientVersion) { }
