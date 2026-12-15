package net.vanillaplus.vpguard;

import com.google.gson.JsonObject;
import net.vanillaplus.vpguard.net.*;
import net.vanillaplus.vpguard.net.ClientHandshake.Outcome;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicLong;

import static net.vanillaplus.vpguard.TestSupport.challenge;
import static net.vanillaplus.vpguard.TestSupport.nonce;
import static org.junit.jupiter.api.Assertions.*;

class ClientHandshakeTest {
    private final AtomicLong clock = new AtomicLong(1_000_000_000L);
    private final ClientHandshake hs = new ClientHandshake(clock::get);

    private void advanceMs(long ms) { clock.addAndGet(ms * 1_000_000L); }

    @Test void acceptsValidChallenge() {
        String n = nonce();
        Outcome o = hs.acceptChallenge(challenge(n, 30_000));
        assertInstanceOf(Outcome.Accepted.class, o);
        assertTrue(hs.isActive(n));
    }

    @Test void expiresAfterTtl() {
        String n = nonce();
        hs.acceptChallenge(challenge(n, 5_000));
        advanceMs(4_999);
        assertTrue(hs.isActive(n));
        advanceMs(2);
        assertFalse(hs.isActive(n));
    }

    @Test void replayedNonceRejected() {
        String n = nonce();
        assertInstanceOf(Outcome.Accepted.class, hs.acceptChallenge(challenge(n, 30_000)));
        advanceMs(1_000);
        Outcome again = hs.acceptChallenge(challenge(n, 30_000));
        assertInstanceOf(Outcome.Rejected.class, again);
        assertTrue(((Outcome.Rejected) again).reason().contains("replay"));
    }

    @Test void newChallengeSupersedesOldNonce() {
        String a = nonce(), b = nonce();
        hs.acceptChallenge(challenge(a, 30_000));
        advanceMs(1_000);
        hs.acceptChallenge(challenge(b, 30_000));
        assertFalse(hs.isActive(a));
        assertTrue(hs.isActive(b));
    }

    @Test void rejectsUnsupportedProtocolVersion() {
        JsonObject c = challenge(nonce(), 30_000);
        c.addProperty("protocol_version", 2);
        assertInstanceOf(Outcome.Rejected.class, hs.acceptChallenge(c));
        c.addProperty("protocol_version", 0);
        assertInstanceOf(Outcome.Rejected.class, hs.acceptChallenge(c));
    }

    @Test void rejectsBadNonceAndTtl() {
        assertInstanceOf(Outcome.Rejected.class, hs.acceptChallenge(challenge("short", 30_000)));
        assertInstanceOf(Outcome.Rejected.class, hs.acceptChallenge(challenge("!!!notbase64!!!notbase64!!!", 30_000)));
        assertInstanceOf(Outcome.Rejected.class, hs.acceptChallenge(challenge(nonce(), 10)));
        assertInstanceOf(Outcome.Rejected.class, hs.acceptChallenge(challenge(nonce(), 10_000_000)));
    }

    @Test void rejectsMissingOrWrongTypedFields() {
        JsonObject c = challenge(nonce(), 30_000);
        c.remove("nonce");
        assertInstanceOf(Outcome.Rejected.class, hs.acceptChallenge(c));
        JsonObject d = challenge(nonce(), 30_000);
        d.addProperty("ttl_ms", "30000");
        assertInstanceOf(Outcome.Rejected.class, hs.acceptChallenge(d));
        JsonObject e = challenge(nonce(), 30_000);
        e.addProperty("ttl_ms", 30000.5);
        assertInstanceOf(Outcome.Rejected.class, hs.acceptChallenge(e));
    }

    @Test void rateLimitsFlood() {
        hs.acceptChallenge(challenge(nonce(), 30_000));
        assertInstanceOf(Outcome.Rejected.class, hs.acceptChallenge(challenge(nonce(), 30_000)));
        advanceMs(300);
        assertInstanceOf(Outcome.Accepted.class, hs.acceptChallenge(challenge(nonce(), 30_000)));
    }

    @Test void resetDeactivatesButKeepsReplayMemory() {
        String n = nonce();
        hs.acceptChallenge(challenge(n, 30_000));
        hs.reset();
        assertFalse(hs.isActive(n));
        advanceMs(1_000);
        assertInstanceOf(Outcome.Rejected.class, hs.acceptChallenge(challenge(n, 30_000)));
    }

    @Test void codecRejectsOversizedMalformedAndNonObjects() {
        assertThrows(ProtocolException.class, () -> MessageCodec.parse(new byte[20_000], 16_384));
        assertThrows(ProtocolException.class, () -> MessageCodec.parse("{bad".getBytes(StandardCharsets.UTF_8), 1000));
        assertThrows(ProtocolException.class, () -> MessageCodec.parse("[1,2]".getBytes(StandardCharsets.UTF_8), 1000));
        assertThrows(ProtocolException.class, () -> MessageCodec.parse(new byte[0], 1000));
        assertThrows(ProtocolException.class, () -> MessageCodec.parse(null, 1000));
    }
}
