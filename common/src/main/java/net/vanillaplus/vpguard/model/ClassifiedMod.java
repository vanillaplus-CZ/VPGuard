package net.vanillaplus.vpguard.model;

/**
 * A mod together with its classification.
 *
 * @param sha256 lowercase hex SHA-256 of the mod file, or {@code null} when no file is available
 * @param reason short machine readable reason code, e.g. {@code ID_BLACKLIST}
 */
public record ClassifiedMod(String modId, String name, String version, Classification classification,
                            String sha256, String reason, String parentId, boolean builtin) {
}
