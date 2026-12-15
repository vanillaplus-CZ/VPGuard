package net.vanillaplus.vpguard.model;

/** Supported mod loaders. The {@link #id()} is the value sent in reports. */
public enum Loader {
    FABRIC("fabric"), QUILT("quilt"), FORGE("forge"), NEOFORGE("neoforge");

    private final String id;

    Loader(String id) { this.id = id; }

    public String id() { return id; }
}
