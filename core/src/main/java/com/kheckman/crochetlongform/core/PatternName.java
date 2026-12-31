package com.kheckman.crochetlongform.core;

import java.util.regex.Pattern;

/** Suggests a name for a saved pattern. */
public final class PatternName {
    private static final int LINES = 15;
    private static final Pattern UNLIKELY = Pattern.compile(
            "(?i).*(https?:|www\\.|@|\u00A9|copyright|all rights|page \\d|=|:|\\.$|,$).*|by .*|(left|right) side|(free )?(crochet )?pattern|instructions");

    private PatternName() {
    }

    /** The first line that looks like a title, then the file's name, or an empty string if neither helps. */
    public static String suggest(String text, String file) {
        int seen = 0;
        for (String raw : text.split("\n")) {
            String line = Token.normalize(raw).replaceAll("^[#*_\\s\\[]+|[#*_\\s\\]]+$", "");
            if (line.isEmpty()) {
                continue;
            }
            if (++seen > LINES || PatternText.isRow(line)) {
                break;
            }
            if (line.length() >= 3 && line.length() <= 60 && line.matches(".*[A-Za-z]{3}.*") && !UNLIKELY.matcher(line).matches()
                    && PatternText.sectionOf(line) == null) {
                return line;
            }
        }
        String name = file.replaceFirst("\\.[A-Za-z0-9]{1,5}$", "").replaceAll("[_\\-+]+|%20", " ")
                .replaceAll("(?<=[a-z])(?=[A-Z])", " ").replaceAll("\\s+", " ").trim();
        return name.matches(".*[A-Za-z]{3}.*") ? name.substring(0, Math.min(60, name.length())) : "";
    }
}
