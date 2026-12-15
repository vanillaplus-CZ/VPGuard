package net.vanillaplus.vpguard.model;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Minimal semantic-version comparison: MAJOR.MINOR.PATCH with optional -prerelease suffix. */
public final class SemVer implements Comparable<SemVer> {
    private static final Pattern P = Pattern.compile("^(\\d{1,9})(?:\\.(\\d{1,9}))?(?:\\.(\\d{1,9}))?(?:-([0-9A-Za-z.-]{1,32}))?(?:\\+.*)?$");

    private final int major, minor, patch;
    private final String pre;

    private SemVer(int major, int minor, int patch, String pre) {
        this.major = major;
        this.minor = minor;
        this.patch = patch;
        this.pre = pre;
    }

    /** @throws IllegalArgumentException if {@code s} is not a valid version */
    public static SemVer parse(String s) {
        Matcher m = s == null ? null : P.matcher(s.trim());
        if (m == null || !m.matches()) {
            throw new IllegalArgumentException("Invalid version: " + s);
        }
        return new SemVer(Integer.parseInt(m.group(1)),
                m.group(2) == null ? 0 : Integer.parseInt(m.group(2)),
                m.group(3) == null ? 0 : Integer.parseInt(m.group(3)),
                m.group(4));
    }

    public static boolean isValid(String s) {
        try {
            parse(s);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    @Override
    public int compareTo(SemVer o) {
        int c = Integer.compare(major, o.major);
        if (c != 0) return c;
        c = Integer.compare(minor, o.minor);
        if (c != 0) return c;
        c = Integer.compare(patch, o.patch);
        if (c != 0) return c;
        if (pre == null && o.pre == null) return 0;
        if (pre == null) return 1;      // release > prerelease
        if (o.pre == null) return -1;
        return pre.compareTo(o.pre);
    }

    @Override
    public String toString() {
        return major + "." + minor + "." + patch + (pre == null ? "" : "-" + pre);
    }
}
