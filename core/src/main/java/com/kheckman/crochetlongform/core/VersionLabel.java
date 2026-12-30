package com.kheckman.crochetlongform.core;

/** Formats the version line shown in the app. */
public final class VersionLabel {
    private VersionLabel() {
    }

    public static String format(String versionName, long versionCode) {
        String name = versionName == null || versionName.isEmpty() ? "unknown" : versionName;
        return "Version " + name + " (build " + versionCode + ")";
    }
}
