package net.vanillaplus.vpguard.classify;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import com.google.gson.annotations.SerializedName;
import net.vanillaplus.vpguard.model.Classification;
import net.vanillaplus.vpguard.scan.HashScanner;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Immutable, validated classification rules (bundled as {@code vpguard-rules.json}). */
public final class RuleSet {
    public static final String RESOURCE = "/vpguard-rules.json";
    private static final long MAX_BYTES = 2L * 1024 * 1024;

    /** Thrown when a rules document is malformed. */
    public static final class InvalidRulesException extends Exception {
        public InvalidRulesException(String message, Throwable cause) { super(message, cause); }
        public InvalidRulesException(String message) { super(message); }
    }

    /** A known file hash with its label and class. */
    public record HashRule(String label, Classification classification) { }

    // ---- JSON model -------------------------------------------------------------------------
    static final class Json {
        @SerializedName("rules_version") String rulesVersion;
        @SerializedName("trusted_ids") List<String> trustedIds;
        @SerializedName("trusted_id_prefixes") List<String> trustedIdPrefixes;
        @SerializedName("whitelist_ids") List<String> whitelistIds;
        List<Entry> blacklist;
        List<Entry> bot;
        @SerializedName("suspicious_patterns") List<String> suspiciousPatterns;
        @SerializedName("known_hashes") List<HashEntry> knownHashes;
    }

    static final class Entry {
        @SerializedName("mod_id") String modId;
        String label;
    }

    static final class HashEntry {
        String sha256;
        String label;
        String classification;
    }

    // ---- state ------------------------------------------------------------------------------
    private final String rulesVersion;
    private final Set<String> trustedIds;
    private final List<String> trustedPrefixes;
    private final Set<String> whitelistIds;
    private final Map<String, String> blacklist;
    private final Map<String, String> bot;
    private final List<Pattern> suspicious;
    private final Map<String, HashRule> hashes;

    private RuleSet(String rulesVersion, Set<String> trustedIds, List<String> trustedPrefixes,
                    Set<String> whitelistIds, Map<String, String> blacklist, Map<String, String> bot,
                    List<Pattern> suspicious, Map<String, HashRule> hashes) {
        this.rulesVersion = rulesVersion;
        this.trustedIds = trustedIds;
        this.trustedPrefixes = trustedPrefixes;
        this.whitelistIds = whitelistIds;
        this.blacklist = blacklist;
        this.bot = bot;
        this.suspicious = suspicious;
        this.hashes = hashes;
    }

    /** Rules that classify nothing; every non-builtin mod ends up UNKNOWN. Used if loading fails. */
    public static RuleSet empty() {
        return new RuleSet("none", Set.of(), List.of(), Set.of(), Map.of(), Map.of(), List.of(), Map.of());
    }

    public static RuleSet loadBundled() throws InvalidRulesException {
        try (InputStream in = RuleSet.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new InvalidRulesException("Bundled rules resource is missing");
            }
            return parse(in);
        } catch (IOException e) {
            throw new InvalidRulesException("Cannot read bundled rules", e);
        }
    }

    public static RuleSet parse(InputStream in) throws InvalidRulesException {
        try {
            byte[] data = in.readNBytes((int) MAX_BYTES + 1);
            if (data.length > MAX_BYTES) {
                throw new InvalidRulesException("Rules document too large");
            }
            return parse(new String(data, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new InvalidRulesException("Cannot read rules", e);
        }
    }

    public static RuleSet parse(String jsonText) throws InvalidRulesException {
        Json j;
        try {
            j = new Gson().fromJson(jsonText, Json.class);
        } catch (JsonSyntaxException e) {
            throw new InvalidRulesException("Rules are not valid JSON", e);
        }
        if (j == null || j.rulesVersion == null || j.rulesVersion.isBlank()) {
            throw new InvalidRulesException("rules_version is required");
        }
        Map<String, String> black = idMap(j.blacklist, "blacklist");
        Map<String, String> botMap = idMap(j.bot, "bot");
        List<Pattern> patterns = new ArrayList<>();
        if (j.suspiciousPatterns != null) {
            for (String p : j.suspiciousPatterns) {
                try {
                    patterns.add(Pattern.compile(p, Pattern.CASE_INSENSITIVE));
                } catch (PatternSyntaxException | NullPointerException e) {
                    throw new InvalidRulesException("Bad suspicious pattern: " + p, e);
                }
            }
        }
        Map<String, HashRule> hashMap = new HashMap<>();
        if (j.knownHashes != null) {
            for (HashEntry h : j.knownHashes) {
                if (h == null || !HashScanner.isSha256Hex(h.sha256)) {
                    throw new InvalidRulesException("Invalid sha256 in known_hashes");
                }
                Classification c;
                try {
                    c = Classification.valueOf(h.classification == null ? "BLACKLIST" : h.classification);
                } catch (IllegalArgumentException e) {
                    throw new InvalidRulesException("Invalid classification in known_hashes: " + h.classification, e);
                }
                if (c == Classification.TRUSTED || c == Classification.UNKNOWN) {
                    throw new InvalidRulesException("known_hashes may not use " + c);
                }
                hashMap.put(h.sha256.toLowerCase(Locale.ROOT),
                        new HashRule(h.label == null ? "known-hash" : h.label, c));
            }
        }
        return new RuleSet(j.rulesVersion.trim(), lower(j.trustedIds), lowerList(j.trustedIdPrefixes),
                lower(j.whitelistIds), black, botMap, List.copyOf(patterns), Map.copyOf(hashMap));
    }

    private static Map<String, String> idMap(List<Entry> entries, String what) throws InvalidRulesException {
        Map<String, String> m = new HashMap<>();
        if (entries != null) {
            for (Entry e : entries) {
                if (e == null || e.modId == null || e.modId.isBlank()) {
                    throw new InvalidRulesException("Entry in " + what + " has no mod_id");
                }
                m.put(e.modId.toLowerCase(Locale.ROOT), e.label == null ? e.modId : e.label);
            }
        }
        return Map.copyOf(m);
    }

    private static Set<String> lower(List<String> in) {
        Set<String> s = new HashSet<>();
        if (in != null) {
            for (String v : in) {
                if (v != null && !v.isBlank()) {
                    s.add(v.toLowerCase(Locale.ROOT));
                }
            }
        }
        return Set.copyOf(s);
    }

    private static List<String> lowerList(List<String> in) {
        return List.copyOf(lower(in));
    }

    // ---- accessors --------------------------------------------------------------------------
    public String rulesVersion() { return rulesVersion; }

    public HashRule hashRule(String sha256) {
        return sha256 == null ? null : hashes.get(sha256.toLowerCase(Locale.ROOT));
    }

    public String blacklistLabel(String idLower) { return blacklist.get(idLower); }

    public String botLabel(String idLower) { return bot.get(idLower); }

    public boolean isTrustedId(String idLower) { return trustedIds.contains(idLower); }

    public boolean matchesTrustedPrefix(String idLower) {
        for (String p : trustedPrefixes) {
            if (idLower.startsWith(p)) {
                return true;
            }
        }
        return false;
    }

    public boolean isWhitelisted(String idLower) { return whitelistIds.contains(idLower); }

    /** @return the first matching suspicious pattern, or {@code null} */
    public String suspiciousMatch(String text) {
        if (text == null) {
            return null;
        }
        for (Pattern p : suspicious) {
            if (p.matcher(text).find()) {
                return p.pattern();
            }
        }
        return null;
    }

    public int knownHashCount() { return hashes.size(); }
}
