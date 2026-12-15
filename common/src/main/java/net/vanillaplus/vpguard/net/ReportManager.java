package net.vanillaplus.vpguard.net;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.vanillaplus.vpguard.integrity.IntegrityResult;
import net.vanillaplus.vpguard.model.ClassifiedMod;
import net.vanillaplus.vpguard.model.Loader;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds versioned {@code report} messages. Only mod id, version, classification, SHA-256, a reason code and
 * the id of a containing mod are sent: no file paths, user names, display names or file contents.
 * Large mod lists are split into chunks so that every message stays below the size limit.
 */
public final class ReportManager {
    private final String clientVersion;
    private final Loader loader;
    private final String minecraftVersion;
    private final int maxBytes;

    public ReportManager(String clientVersion, Loader loader, String minecraftVersion, int maxBytes) {
        if (maxBytes > ProtocolConstants.HARD_SERVERBOUND_LIMIT) {
            throw new IllegalArgumentException("maxBytes exceeds the Minecraft serverbound payload limit");
        }
        this.clientVersion = clientVersion;
        this.loader = loader;
        this.minecraftVersion = minecraftVersion;
        this.maxBytes = maxBytes;
    }

    public List<byte[]> build(String nonce, List<ClassifiedMod> mods, String rulesVersion, IntegrityResult integrity)
            throws ProtocolException {
        List<JsonObject> entries = new ArrayList<>();
        for (ClassifiedMod m : mods) {
            if (m.builtin()) {
                continue; // minecraft / java: already covered by the header
            }
            JsonObject o = new JsonObject();
            o.addProperty("mod_id", m.modId());
            o.addProperty("version", m.version());
            o.addProperty("classification", m.classification().name());
            o.addProperty("sha256", m.sha256());   // null serialises as JSON null via addProperty(String, String)
            o.addProperty("reason", m.reason());
            if (m.parentId() != null) {
                o.addProperty("nested_in", m.parentId());
            }
            entries.add(o);
        }

        JsonObject probe = header(nonce, rulesVersion, 99, 99);
        probe.add("integrity", integrityJson(integrity));
        probe.add("mods", new JsonArray());
        int budget = MessageCodec.encode(probe).length + 16;  // slack for chunk digits
        int available = maxBytes - budget;
        if (available < 256) {
            throw new ProtocolException("message size limit too small");
        }

        List<List<JsonObject>> chunks = new ArrayList<>();
        List<JsonObject> current = new ArrayList<>();
        int used = 0;
        for (JsonObject e : entries) {
            int size = e.toString().getBytes(StandardCharsets.UTF_8).length + 1;
            if (size > available) {
                throw new ProtocolException("single mod entry exceeds message limit");
            }
            if (used + size > available) {
                chunks.add(current);
                current = new ArrayList<>();
                used = 0;
            }
            current.add(e);
            used += size;
        }
        chunks.add(current);
        if (chunks.size() > ProtocolConstants.MAX_REPORT_CHUNKS) {
            throw new ProtocolException("too many mods to report");
        }

        List<byte[]> out = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            JsonObject msg = header(nonce, rulesVersion, i, chunks.size());
            if (i == 0) {
                msg.add("integrity", integrityJson(integrity));
            }
            JsonArray arr = new JsonArray();
            chunks.get(i).forEach(arr::add);
            msg.add("mods", arr);
            byte[] bytes = MessageCodec.encode(msg);
            if (bytes.length > maxBytes) {
                throw new ProtocolException("internal error: chunk exceeds size limit");
            }
            out.add(bytes);
        }
        return out;
    }

    private JsonObject header(String nonce, String rulesVersion, int chunk, int count) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "report");
        o.addProperty("protocol_version", ProtocolConstants.PROTOCOL_VERSION);
        o.addProperty("nonce", nonce);
        o.addProperty("client_version", clientVersion);
        o.addProperty("loader", loader.id());
        o.addProperty("minecraft_version", minecraftVersion);
        o.addProperty("rules_version", rulesVersion);
        o.addProperty("chunk", chunk);
        o.addProperty("chunk_count", count);
        return o;
    }

    private static JsonObject integrityJson(IntegrityResult r) {
        JsonObject o = new JsonObject();
        o.addProperty("status", r.status().name());
        o.addProperty("jar_sha256", r.jarSha256());
        if (r.officialMatch() == null) {
            o.add("official_match", com.google.gson.JsonNull.INSTANCE);
        } else {
            o.addProperty("official_match", r.officialMatch());
        }
        o.addProperty("config_valid", r.configValid());
        o.addProperty("rules_loaded", r.rulesLoaded());
        o.addProperty("client_version_supported", r.clientVersionSupported());
        JsonArray p = new JsonArray();
        r.problems().forEach(p::add);
        o.add("problems", p);
        return o;
    }
}
