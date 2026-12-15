package net.vanillaplus.vpguard.update;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Optional;

/** Ed25519 signature verification with a public key that ships inside the client. */
public final class SignatureVerifier {
    public static final String KEY_RESOURCE = "/vpguard-update-key.pub";

    private final PublicKey key;

    public SignatureVerifier(PublicKey key) {
        this.key = key;
    }

    /** Parses a base64 X.509 SubjectPublicKeyInfo Ed25519 key. */
    public static SignatureVerifier fromBase64(String b64) throws GeneralSecurityException {
        byte[] der = Base64.getMimeDecoder().decode(b64.trim());
        return new SignatureVerifier(KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(der)));
    }

    /** Loads the bundled key; empty when no key is bundled (updates are then disabled). */
    public static Optional<SignatureVerifier> loadBundled() {
        try (InputStream in = SignatureVerifier.class.getResourceAsStream(KEY_RESOURCE)) {
            if (in == null) {
                return Optional.empty();
            }
            return Optional.of(fromBase64(new String(in.readNBytes(4096), StandardCharsets.UTF_8)));
        } catch (IOException | GeneralSecurityException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public boolean verify(byte[] message, byte[] signature) {
        try {
            Signature s = Signature.getInstance("Ed25519");
            s.initVerify(key);
            s.update(message);
            return s.verify(signature);
        } catch (GeneralSecurityException | RuntimeException e) {
            return false;
        }
    }
}
