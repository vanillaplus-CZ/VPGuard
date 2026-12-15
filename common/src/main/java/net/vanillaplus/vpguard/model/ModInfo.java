package net.vanillaplus.vpguard.model;

import java.nio.file.Path;

/**
 * Loader-independent description of one loaded mod.
 *
 * @param modId    mod identifier
 * @param name     display name (may equal modId)
 * @param version  version string
 * @param file     path of the mod jar if known and a regular file, otherwise {@code null}
 *                 (nested jars, dev environments, built-in mods)
 * @param parentId id of the mod this one is nested in, or {@code null}
 * @param builtin  true for loader/game pseudo mods such as "minecraft" and "java"
 */
public record ModInfo(String modId, String name, String version, Path file, String parentId, boolean builtin) {

    public ModInfo {
        modId = Text.clip(modId, Text.MAX_ID);
        name = Text.clip(name == null ? modId : name, Text.MAX_NAME);
        version = Text.clip(version == null ? "unknown" : version, Text.MAX_VERSION);
        parentId = parentId == null ? null : Text.clip(parentId, Text.MAX_ID);
    }
}
