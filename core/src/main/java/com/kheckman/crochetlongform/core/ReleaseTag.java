package com.kheckman.crochetlongform.core;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the names and checksums published with each release. */
public final class ReleaseTag {
    private static final Pattern TAG = Pattern.compile("v(\\d+\\.\\d+\\.(\\d{1,9}))");
    private static final Pattern CHECKSUM = Pattern.compile("([0-9a-f]{64})(\\s.*)?", Pattern.DOTALL);

    private ReleaseTag() {
    }

    /** The versionCode in a tag such as "v0.3.5", or -1. Test releases such as "v0.3.5-test" are not updates. */
    public static int versionCode(String tag) {
        Matcher m = TAG.matcher(tag);
        return m.matches() ? Integer.parseInt(m.group(2)) : -1;
    }

    /** "0.3.5" from "v0.3.5". */
    public static String versionName(String tag) {
        Matcher m = TAG.matcher(tag);
        return m.matches() ? m.group(1) : tag;
    }

    /** The SHA-256 at the start of a checksum file, or null. */
    public static String checksum(String file) {
        Matcher m = CHECKSUM.matcher(file.trim());
        return m.matches() ? m.group(1) : null;
    }
}
