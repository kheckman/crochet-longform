package com.kheckman.crochetlongform.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The result of one pass over a pattern. Complete only when {@link #issues} is empty. */
public final class Translation {
    /** Starts the key of a decision about what counts as a row. The line's own text follows. */
    public static final String ROW_CHOICE = "row:";
    public static final String IS_ROW = "row";
    public static final String NOT_A_ROW = "text";
    /** Part of the line above it. */
    public static final String JOINED = "join";

    public enum LineType {
        HEADING,
        /** A row, round or stitch description: a label, steps and perhaps a stitch count. */
        ROW,
        /** An entry in a list, such as a material. */
        ITEM,
        TEXT
    }

    /** One thing to do. */
    public static final class Step {
        /** 0, or more inside repeats. */
        public final int depth;
        /** True for "Do this 3 times:", which introduces the deeper steps after it. */
        public final boolean header;
        public final String text;
        /** Start and end positions of words kept as written. */
        public final List<int[]> marks;
        /** Position in a long row, from 1. 0 where steps are not numbered. */
        public int number;
        /** Stitches worked in the row by the end of this step. 0 if not known. */
        public int soFar;
        /** True for a remark, not a step: "Reading from far left on graph" or "13 so far, after all 3 times". */
        public boolean remark;

        Step(int depth, boolean header, String text, List<int[]> marks) {
            this.depth = depth;
            this.header = header;
            this.text = text;
            this.marks = marks;
        }
    }

    public static final class Line {
        public LineType type;
        /** "Row 3", or empty. */
        public final String label;
        public final List<Step> steps;
        /** "24 stitches", or empty. */
        public final String count;
        /** How many rows this covers: 1 for "Row 3", 4 for "Rows 5 to 8", 0 for anything that is not a row. */
        public int rows;
        /** The part of the pattern a row belongs to, such as "HEAD". Rows with the same number can appear in several. */
        public String part = "";
        /** The row's name as the designer wrote it, such as "Rnd 3". Empty for anything that is not a row. */
        public String mark = "";
        /** The rest of the line as the designer wrote it. */
        public String written = "";
        /** Names this line in {@link Options#decisions}, see {@link #ROW_CHOICE}. Empty if it can't be changed. */
        public String key = "";
        /** What has to be answered before this line can be written out. Only filled in for rows. */
        public final List<Issue> unclear = new ArrayList<>();
        /** The rows this one points back to, as the designer wrote them. Empty if it stands on its own. */
        public String behind = "";
        /** For the designer's line above rows that were written out one by one: how many there are. Otherwise 0. */
        public int covers;
        /** For a row that was written out: the row its steps come from. */
        Line from;
        /** How many steps at the start only say where the row comes from. */
        int lead;
        /** True for steps that the designer gave no row number, such as "TOP: sc across the top". */
        boolean unnumbered;
        /** True for a row that is only for sizes the user is not making. It is shown, but not counted or worked. */
        public boolean otherSize;
        /** True if the user said what this line is. */
        boolean chosen;

        Line(LineType type, String label, List<Step> steps, String count) {
            this.type = type;
            this.label = label;
            this.steps = Collections.unmodifiableList(steps);
            this.count = count;
        }

        /** The same line with other contents. */
        Line with(String label, List<Step> steps, String count) {
            Line line = new Line(type, label, steps, count);
            line.rows = rows;
            line.part = part;
            line.mark = mark;
            line.written = written;
            line.key = key;
            line.otherSize = otherSize;
            line.unclear.addAll(unclear);
            return line;
        }

        /** True for every row, also those for other sizes. */
        boolean isRow() {
            return rows > 0 || otherSize && covers == 0;
        }

        void type(LineType type) {
            this.type = type;
        }

        public boolean hasMarks() {
            for (Step step : steps) {
                if (!step.marks.isEmpty()) {
                    return true;
                }
            }
            return false;
        }

        /** The line as plain text, for copying and sharing. */
        public String plainText() {
            if (type != LineType.ROW) {
                return (type == LineType.ITEM ? "- " : "") + steps.get(0).text;
            }
            StringBuilder out = new StringBuilder(label).append(':');
            for (Step step : steps) {
                out.append('\n');
                for (int i = 0; i < step.depth; i++) {
                    out.append("    ");
                }
                out.append(step.remark ? "" : step.number > 0 ? step.number + ". " : "- ").append(step.text)
                        .append(step.soFar > 0 ? " [" + step.soFar + " so far]" : "");
            }
            String text = count.isEmpty() ? out.toString() : out.append("\n(").append(count).append(')').toString();
            // Numbers are tied to their stitch on screen. Copied text uses ordinary spaces.
            return text.replace('\u00A0', ' ');
        }
    }

    public final List<Line> lines = new ArrayList<>();
    public final List<Issue> issues = new ArrayList<>();
    /** Every abbreviation found, by how it is written in the pattern. */
    public final Map<String, Entry> glossary = new LinkedHashMap<>();
    public final List<String> notices = new ArrayList<>();
    /** Names of the sizes in a multi-size pattern. Empty for one size. */
    public final List<String> sizes = new ArrayList<>();
    /** The outline before rows that point back to others were written out. See Carry. */
    public String listed = "";
    /** For each line before that: where it is now, and how many rows it became. */
    final List<int[]> moves = new ArrayList<>();

    /**
     * The rows in order. While this stays the same, ticked rows still fit, even if their wording changes.
     * "Row" and "Round" are left out, because an answer about "R" can turn one into the other.
     */
    public String outline() {
        return outline(true);
    }

    /** {@code unnumbered} is false for the outline of versions that did not count steps without a row number. */
    String outline(boolean unnumbered) {
        StringBuilder out = new StringBuilder();
        for (Line line : lines) {
            out.append(line.isRow() && (unnumbered || !line.unnumbered) ? line.label.replaceAll("^(Rows?|Rounds?|R) (?=\\d)", "") + "." : "").append('\n');
        }
        return out.toString();
    }

    public String plainText() {
        StringBuilder out = new StringBuilder();
        Line before = null;
        for (Line line : lines) {
            if (before != null) {
                boolean list = line.type == LineType.ITEM && before.type == LineType.ITEM;
                out.append(list ? "\n" : "\n\n");
            }
            out.append(line.plainText());
            before = line;
        }
        return out.toString();
    }
}
