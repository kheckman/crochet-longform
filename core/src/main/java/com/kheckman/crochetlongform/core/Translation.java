package com.kheckman.crochetlongform.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The result of one pass over a pattern. Complete only when {@link #issues} is empty. */
public final class Translation {
    public enum LineType { HEADING, ROW, TEXT }

    public static final class Line {
        public final LineType type;
        public final String text;
        /** Start and end positions of words kept as written. */
        public final List<int[]> marks;

        Line(LineType type, String text, List<int[]> marks) {
            this.type = type;
            this.text = text;
            this.marks = marks;
        }
    }

    public final List<Line> lines = new ArrayList<>();
    public final List<Issue> issues = new ArrayList<>();
    /** Every abbreviation found, by how it is written in the pattern. */
    public final Map<String, Entry> glossary = new LinkedHashMap<>();
    public final List<String> notices = new ArrayList<>();
    /** Names of the sizes in a multi-size pattern. Empty for one size. */
    public final List<String> sizes = new ArrayList<>();

    public String plainText() {
        StringBuilder out = new StringBuilder();
        for (Line line : lines) {
            if (out.length() > 0) {
                out.append("\n\n");
            }
            out.append(line.text);
        }
        return out.toString();
    }
}
