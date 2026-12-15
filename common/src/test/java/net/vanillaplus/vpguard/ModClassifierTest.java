package net.vanillaplus.vpguard;

import net.vanillaplus.vpguard.classify.ModClassifier;
import net.vanillaplus.vpguard.classify.RuleSet;
import net.vanillaplus.vpguard.model.ClassifiedMod;
import net.vanillaplus.vpguard.model.Classification;
import net.vanillaplus.vpguard.model.ModInfo;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ModClassifierTest {
    private static final String BAD_HASH = "a".repeat(64);

    private static ModClassifier classifier() throws Exception {
        return new ModClassifier(RuleSet.parse("""
            {"rules_version":"t1","trusted_ids":["vpguard_client"],"trusted_id_prefixes":["fabric-"],
             "whitelist_ids":["sodium"],
             "blacklist":[{"mod_id":"evilclient","label":"Evil"}],
             "bot":[{"mod_id":"botmod"}],
             "suspicious_patterns":["killaura","x-?ray"],
             "known_hashes":[{"sha256":"%s","label":"renamed-evil","classification":"BLACKLIST"}]}
            """.formatted(BAD_HASH)));
    }

    private static ModInfo mod(String id) { return new ModInfo(id, id, "1.0", null, null, false); }

    @Test void allCategories() throws Exception {
        ModClassifier c = classifier();
        assertEquals(Classification.BLACKLIST, c.classify(mod("EvilClient"), null).classification());
        assertEquals(Classification.BOT, c.classify(mod("botmod"), null).classification());
        assertEquals(Classification.SUSPICIOUS, c.classify(mod("super-killaura"), null).classification());
        assertEquals(Classification.SUSPICIOUS, c.classify(mod("my-x-ray"), null).classification());
        assertEquals(Classification.TRUSTED, c.classify(mod("vpguard_client"), null).classification());
        assertEquals(Classification.TRUSTED, c.classify(mod("fabric-api-base"), null).classification());
        assertEquals(Classification.WHITELIST, c.classify(mod("sodium"), null).classification());
        assertEquals(Classification.UNKNOWN, c.classify(mod("randommod"), null).classification());
    }

    @Test void unknownIsFlaggedNotBlocked() throws Exception {
        ClassifiedMod m = classifier().classify(mod("randommod"), null);
        assertTrue(m.classification().needsReview());
        assertFalse(m.classification().isForbidden());
    }

    @Test void hashBeatsEverythingEvenForRenamedTrustedMod() throws Exception {
        ClassifiedMod m = classifier().classify(mod("sodium"), BAD_HASH);
        assertEquals(Classification.BLACKLIST, m.classification());
        assertTrue(m.reason().startsWith("HASH:"));
    }

    @Test void suspiciousNameCannotHideBehindTrustedPrefix() throws Exception {
        assertEquals(Classification.SUSPICIOUS, classifier().classify(mod("fabric-killaura"), null).classification());
    }

    @Test void builtinIsTrusted() throws Exception {
        ModInfo b = new ModInfo("minecraft", "Minecraft", "26.3", null, null, true);
        assertEquals(Classification.TRUSTED, classifier().classify(b, null).classification());
    }

    @Test void emptyRulesMakeEverythingUnknown() {
        ModClassifier c = new ModClassifier(RuleSet.empty());
        assertEquals(Classification.UNKNOWN, c.classify(mod("sodium"), null).classification());
    }

    @Test void bundledRulesLoadAndFlagKnownClients() throws Exception {
        ModClassifier c = new ModClassifier(RuleSet.loadBundled());
        assertEquals(Classification.BLACKLIST, c.classify(mod("meteor-client"), null).classification());
        assertEquals(Classification.BOT, c.classify(mod("baritone"), null).classification());
        assertEquals(Classification.TRUSTED, c.classify(mod("vpguard_client"), null).classification());
    }

    @Test void invalidRulesAreRejected() {
        assertThrows(RuleSet.InvalidRulesException.class, () -> RuleSet.parse("not json"));
        assertThrows(RuleSet.InvalidRulesException.class, () -> RuleSet.parse("{}"));
        assertThrows(RuleSet.InvalidRulesException.class, () -> RuleSet.parse(
                "{\"rules_version\":\"x\",\"known_hashes\":[{\"sha256\":\"short\"}]}"));
        assertThrows(RuleSet.InvalidRulesException.class, () -> RuleSet.parse(
                "{\"rules_version\":\"x\",\"suspicious_patterns\":[\"(\"]}"));
        assertThrows(RuleSet.InvalidRulesException.class, () -> RuleSet.parse(
                "{\"rules_version\":\"x\",\"known_hashes\":[{\"sha256\":\"" + "b".repeat(64) + "\",\"classification\":\"TRUSTED\"}]}"));
    }

    @Test void metadataIsSanitised() {
        ModInfo m = new ModInfo("id\n\u0000x", "n".repeat(500), null, null, null, false);
        assertEquals("idx", m.modId());
        assertEquals(128, m.name().length());
        assertEquals("unknown", m.version());
    }
}
