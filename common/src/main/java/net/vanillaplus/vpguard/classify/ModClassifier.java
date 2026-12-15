package net.vanillaplus.vpguard.classify;

import net.vanillaplus.vpguard.model.ClassifiedMod;
import net.vanillaplus.vpguard.model.Classification;
import net.vanillaplus.vpguard.model.ModInfo;

import java.util.Locale;

/**
 * Applies a {@link RuleSet} to mods. Precedence (first match wins):
 * known hash, id blacklist, bot list, suspicious pattern, builtin, trusted, whitelist, unknown.
 * Unknown mods are only flagged for moderator review; the client never blocks anything.
 */
public final class ModClassifier {
    private final RuleSet rules;

    public ModClassifier(RuleSet rules) {
        this.rules = rules;
    }

    public RuleSet rules() { return rules; }

    public ClassifiedMod classify(ModInfo mod, String sha256) {
        String id = mod.modId().toLowerCase(Locale.ROOT);
        Classification c;
        String reason;

        RuleSet.HashRule hr = rules.hashRule(sha256);
        String suspicious;
        if (hr != null) {
            c = hr.classification();
            reason = "HASH:" + hr.label();
        } else if (rules.blacklistLabel(id) != null) {
            c = Classification.BLACKLIST;
            reason = "ID_BLACKLIST";
        } else if (rules.botLabel(id) != null) {
            c = Classification.BOT;
            reason = "ID_BOT";
        } else if ((suspicious = firstNonNull(rules.suspiciousMatch(id), rules.suspiciousMatch(mod.name()))) != null) {
            c = Classification.SUSPICIOUS;
            reason = "PATTERN:" + suspicious;
        } else if (mod.builtin()) {
            c = Classification.TRUSTED;
            reason = "BUILTIN";
        } else if (rules.isTrustedId(id) || rules.matchesTrustedPrefix(id)) {
            c = Classification.TRUSTED;
            reason = "TRUSTED_ID";
        } else if (rules.isWhitelisted(id)) {
            c = Classification.WHITELIST;
            reason = "ID_WHITELIST";
        } else {
            c = Classification.UNKNOWN;
            reason = "NOT_LISTED";
        }
        return new ClassifiedMod(mod.modId(), mod.name(), mod.version(), c, sha256, reason,
                mod.parentId(), mod.builtin());
    }

    private static String firstNonNull(String a, String b) {
        return a != null ? a : b;
    }
}
