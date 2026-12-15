package net.vanillaplus.vpguard.net;

/** A message violated the protocol (malformed, oversized, replayed, expired, unsupported version). */
public final class ProtocolException extends Exception {
    public ProtocolException(String message) { super(message); }

    public ProtocolException(String message, Throwable cause) { super(message, cause); }
}
