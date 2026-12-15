package net.vanillaplus.vpguard;

import net.vanillaplus.vpguard.model.ClassifiedMod;

import java.util.List;

/** Result of one scan of the loaded mods. */
public record ScanSnapshot(List<ClassifiedMod> mods, String rulesVersion) { }
