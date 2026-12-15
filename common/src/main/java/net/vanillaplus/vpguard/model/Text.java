package net.vanillaplus.vpguard.model;

/** Helpers for sanitising untrusted strings (mod metadata, server messages). */
public final class Text {
    public static final int MAX_ID = 128;
    public static final int MAX_NAME = 128;
    public static final int MAX_VERSION = 64;

    private Text() { }

    /** Removes control characters and clips to {@code max} characters. */
    public static String clip(String s, int max) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(Math.min(s.length(), max));
        for (int i = 0; i < s.length() && sb.length() < max; i++) {
            char c = s.charAt(i);
            if (c >= 0x20 && c != 0x7f && !(c >= 0x80 && c <= 0x9f)) {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
