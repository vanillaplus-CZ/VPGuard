package net.vanillaplus.vpguard;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.vanillaplus.vpguard.integrity.IntegrityResult;
import net.vanillaplus.vpguard.model.ClassifiedMod;
import net.vanillaplus.vpguard.model.Classification;
import net.vanillaplus.vpguard.model.Loader;
import net.vanillaplus.vpguard.net.MessageCodec;
import net.vanillaplus.vpguard.net.ProtocolException;
import net.vanillaplus.vpguard.net.ReportManager;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReportManagerTest {
    private static final IntegrityResult OK = new IntegrityResult(true, true, true, "c".repeat(64), null, List.of());

    private static ClassifiedMod mod(int i) {
        return new ClassifiedMod("mod" + i, "Mod " + i, "1." + i, Classification.UNKNOWN,
                i % 2 == 0 ? "d".repeat(64) : null, "NOT_LISTED", i % 3 == 0 ? "parent" : null, false);
    }

    @Test void singleChunkHasExpectedShape() throws Exception {
        ReportManager rm = new ReportManager("1.0.0", Loader.FABRIC, "26.3", 30_000);
        List<byte[]> out = rm.build(TestSupport.nonce(), List.of(mod(0), mod(1)), "r1", OK);
        assertEquals(1, out.size());
        JsonObject o = MessageCodec.parse(out.get(0), 30_000);
        assertEquals("report", o.get("type").getAsString());
        assertEquals(1, o.get("protocol_version").getAsInt());
        assertEquals("fabric", o.get("loader").getAsString());
        assertEquals("26.3", o.get("minecraft_version").getAsString());
        assertEquals(0, o.get("chunk").getAsInt());
        assertEquals(1, o.get("chunk_count").getAsInt());
        JsonArray mods = o.getAsJsonArray("mods");
        assertEquals(2, mods.size());
        JsonObject first = mods.get(0).getAsJsonObject();
        assertEquals("mod0", first.get("mod_id").getAsString());
        assertEquals("UNKNOWN", first.get("classification").getAsString());
        assertEquals("d".repeat(64), first.get("sha256").getAsString());
        assertTrue(mods.get(1).getAsJsonObject().get("sha256").isJsonNull());
        assertEquals("OK", o.getAsJsonObject("integrity").get("status").getAsString());
    }

    @Test void splitsLargeListsAndEveryChunkRespectsLimit() throws Exception {
        List<ClassifiedMod> mods = new ArrayList<>();
        for (int i = 0; i < 600; i++) mods.add(mod(i));
        ReportManager rm = new ReportManager("1.0.0", Loader.NEOFORGE, "26.3", 8_000);
        String nonce = TestSupport.nonce();
        List<byte[]> out = rm.build(nonce, mods, "r1", OK);
        assertTrue(out.size() > 1);
        int total = 0;
        for (int i = 0; i < out.size(); i++) {
            assertTrue(out.get(i).length <= 8_000, "chunk " + i + " is " + out.get(i).length);
            JsonObject o = MessageCodec.parse(out.get(i), 8_000);
            assertEquals(i, o.get("chunk").getAsInt());
            assertEquals(out.size(), o.get("chunk_count").getAsInt());
            assertEquals(nonce, o.get("nonce").getAsString());
            assertEquals(i == 0, o.has("integrity"));
            total += o.getAsJsonArray("mods").size();
        }
        assertEquals(600, total);
    }

    @Test void neverSendsPathsOrDisplayNames() throws Exception {
        ReportManager rm = new ReportManager("1.0.0", Loader.FABRIC, "26.3", 30_000);
        String json = new String(rm.build(TestSupport.nonce(), List.of(mod(1)), "r1", OK).get(0));
        assertFalse(json.contains("Mod 1"));       // display name
        assertFalse(json.contains("/home"));
        assertFalse(json.contains("\"file\""));
    }

    @Test void builtinModsAreOmitted() throws Exception {
        ClassifiedMod mc = new ClassifiedMod("minecraft", "Minecraft", "26.3", Classification.TRUSTED, null, "BUILTIN", null, true);
        ReportManager rm = new ReportManager("1.0.0", Loader.FABRIC, "26.3", 30_000);
        JsonObject o = MessageCodec.parse(rm.build(TestSupport.nonce(), List.of(mc, mod(1)), "r1", OK).get(0), 30_000);
        assertEquals(1, o.getAsJsonArray("mods").size());
    }

    @Test void refusesLimitAboveMinecraftHardLimitAndTooManyMods() {
        assertThrows(IllegalArgumentException.class, () -> new ReportManager("1", Loader.FABRIC, "26.3", 40_000));
        List<ClassifiedMod> mods = new ArrayList<>();
        for (int i = 0; i < 20_000; i++) mods.add(mod(i));
        ReportManager rm = new ReportManager("1.0.0", Loader.FABRIC, "26.3", 4_096);
        assertThrows(ProtocolException.class, () -> rm.build("n", mods, "r", OK));
    }
}
