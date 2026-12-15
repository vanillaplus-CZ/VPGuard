package net.vanillaplus.vpguard.tools;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

/**
 * Release tooling (not used by the client at runtime).
 *
 * <pre>
 *   genkey &lt;private-key-out&gt; &lt;public-key-out&gt;
 *   sign   &lt;private-key&gt; &lt;payload.json&gt; &lt;manifest-out.json&gt;
 * </pre>
 * The private key file must be kept outside the repository.
 */
public final class ManifestSigner {
    private ManifestSigner() { }

    public static void main(String[] args) throws Exception {
        if (args.length == 3 && args[0].equals("genkey")) {
            genKey(Path.of(args[1]), Path.of(args[2]));
        } else if (args.length == 4 && args[0].equals("sign")) {
            sign(Path.of(args[1]), Path.of(args[2]), Path.of(args[3]));
        } else {
            System.err.println("usage: genkey <private-out> <public-out> | sign <private> <payload.json> <manifest-out.json>");
            System.exit(2);
        }
    }

    static void genKey(Path privOut, Path pubOut) throws GeneralSecurityException, IOException {
        KeyPair kp = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        Files.writeString(privOut, Base64.getEncoder().encodeToString(kp.getPrivate().getEncoded()) + "\n");
        Files.writeString(pubOut, Base64.getEncoder().encodeToString(kp.getPublic().getEncoded()) + "\n");
        System.out.println("Wrote " + privOut + " (keep secret!) and " + pubOut
                + " (copy to common/src/main/resources/vpguard-update-key.pub)");
    }

    static void sign(Path privKey, Path payloadFile, Path out) throws GeneralSecurityException, IOException {
        byte[] der = Base64.getMimeDecoder().decode(Files.readString(privKey).trim());
        PrivateKey pk = KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(der));
        byte[] payload = Files.readAllBytes(payloadFile);
        Signature s = Signature.getInstance("Ed25519");
        s.initSign(pk);
        s.update(payload);
        String json = "{\"payload\":\"" + Base64.getEncoder().encodeToString(payload)
                + "\",\"signature\":\"" + Base64.getEncoder().encodeToString(s.sign()) + "\"}";
        Files.writeString(out, json, StandardCharsets.UTF_8);
        System.out.println("Wrote " + out);
    }
}
