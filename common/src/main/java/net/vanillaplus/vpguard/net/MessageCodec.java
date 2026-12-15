package net.vanillaplus.vpguard.net;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;

/** JSON encoding of protocol messages. Payloads are raw UTF-8 JSON, without a length prefix. */
public final class MessageCodec {
    private MessageCodec() { }

    public static byte[] encode(JsonObject o) {
        return o.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Parses a message after checking its size; never throws anything but {@link ProtocolException}. */
    public static JsonObject parse(byte[] data, int maxBytes) throws ProtocolException {
        if (data == null || data.length == 0) {
            throw new ProtocolException("empty message");
        }
        if (data.length > maxBytes) {
            throw new ProtocolException("message too large: " + data.length);
        }
        try {
            JsonElement e = JsonParser.parseString(new String(data, StandardCharsets.UTF_8));
            if (!e.isJsonObject()) {
                throw new ProtocolException("message is not a JSON object");
            }
            return e.getAsJsonObject();
        } catch (JsonParseException | IllegalStateException e) {
            throw new ProtocolException("malformed JSON", e);
        }
    }

    /** Reads a string field; throws if absent or not a string. */
    public static String str(JsonObject o, String key) throws ProtocolException {
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) {
            throw new ProtocolException("field '" + key + "' missing or not a string");
        }
        return e.getAsString();
    }

    /** Reads an integral number field; throws if absent, not a number, or not an integer. */
    public static long num(JsonObject o, String key) throws ProtocolException {
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) {
            throw new ProtocolException("field '" + key + "' missing or not a number");
        }
        java.math.BigDecimal d = e.getAsBigDecimal();
        try {
            return d.longValueExact();
        } catch (ArithmeticException ex) {
            throw new ProtocolException("field '" + key + "' is not an integer");
        }
    }
}
