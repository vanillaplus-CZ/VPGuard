package net.vanillaplus.vpguard.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import com.google.gson.annotations.SerializedName;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Client configuration ({@code config/vpguard/config.json}). Contains no secrets. */
public final class VPGuardConfig {
    public static final int CURRENT_VERSION = 1;
    public static final int MIN_MESSAGE_BYTES = 4096;
    public static final int MAX_MESSAGE_BYTES = 30000;

    @SerializedName("config_version") public int configVersion = CURRENT_VERSION;
    /** "cs" or "en". */
    public String language = "cs";
    /** Show a chat line even when everything is clean. */
    @SerializedName("notify_on_clean") public boolean notifyOnClean = true;
    /** Maximum size of one serverbound message. Minecraft limits serverbound custom payloads to 32767 bytes. */
    @SerializedName("max_message_bytes") public int maxMessageBytes = MAX_MESSAGE_BYTES;
    @SerializedName("update_check_enabled") public boolean updateCheckEnabled = true;
    /** HTTPS URL of the signed update manifest. Empty disables update checks. */
    @SerializedName("update_manifest_url") public String updateManifestUrl = "";

    /** Problems found by the last {@link #load(Path)}; empty if the config is valid. */
    private transient List<String> problems = List.of();

    public boolean isValid() { return problems.isEmpty(); }

    public List<String> problems() { return problems; }

    /** @return problems with the current values; empty list if valid */
    public List<String> validate() {
        List<String> p = new ArrayList<>();
        if (configVersion != CURRENT_VERSION) {
            p.add("unsupported config_version " + configVersion);
        }
        if (!"cs".equals(language) && !"en".equals(language)) {
            p.add("language must be cs or en");
        }
        if (maxMessageBytes < MIN_MESSAGE_BYTES || maxMessageBytes > MAX_MESSAGE_BYTES) {
            p.add("max_message_bytes must be between " + MIN_MESSAGE_BYTES + " and " + MAX_MESSAGE_BYTES);
        }
        if (updateManifestUrl == null) {
            p.add("update_manifest_url must not be null");
        } else if (!updateManifestUrl.isEmpty()) {
            try {
                URI u = URI.create(updateManifestUrl);
                if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null) {
                    p.add("update_manifest_url must be an https URL");
                }
            } catch (IllegalArgumentException e) {
                p.add("update_manifest_url is not a valid URL");
            }
        }
        return p;
    }

    /**
     * Loads the config. A missing file is created with defaults. An unreadable or invalid file yields
     * default values with {@link #problems()} describing what was wrong (the file is not overwritten).
     */
    public static VPGuardConfig load(Path file) {
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        VPGuardConfig cfg = null;
        List<String> problems = new ArrayList<>();
        try {
            if (!Files.exists(file)) {
                VPGuardConfig defaults = new VPGuardConfig();
                Files.createDirectories(file.getParent());
                Files.writeString(file, gson.toJson(defaults), StandardCharsets.UTF_8);
                return defaults;
            }
            if (Files.size(file) > 64 * 1024) {
                problems.add("config file too large");
            } else {
                cfg = gson.fromJson(Files.readString(file, StandardCharsets.UTF_8), VPGuardConfig.class);
                if (cfg == null) {
                    problems.add("config file is empty");
                }
            }
        } catch (JsonSyntaxException e) {
            problems.add("config is not valid JSON");
        } catch (IOException | RuntimeException e) {
            problems.add("config cannot be read: " + e.getClass().getSimpleName());
        }
        if (cfg != null) {
            problems.addAll(cfg.validate());
        }
        if (!problems.isEmpty()) {
            cfg = new VPGuardConfig();
        }
        cfg.problems = List.copyOf(problems);
        return cfg;
    }
}
