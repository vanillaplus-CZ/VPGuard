package net.vanillaplus.vpguard.model;

/** Result of classifying one mod. Unknown mods are never blocked, only flagged for review. */
public enum Classification {
    TRUSTED, WHITELIST, UNKNOWN, SUSPICIOUS, BOT, BLACKLIST;

    /** True when a moderator should look at the mod. */
    public boolean needsReview() {
        return this == UNKNOWN || this == SUSPICIOUS || this == BOT || this == BLACKLIST;
    }

    /** True when the player should be told that a known-forbidden or automation mod is present. */
    public boolean isForbidden() {
        return this == BLACKLIST || this == BOT;
    }
}
