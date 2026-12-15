package net.vanillaplus.vpguard.scan;

import net.vanillaplus.vpguard.model.ModInfo;

import java.util.List;

/** Collects the mods loaded by the current loader. One implementation exists per loader. */
public interface ModScanner {
    List<ModInfo> scan();
}
