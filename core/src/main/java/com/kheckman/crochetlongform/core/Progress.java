package com.kheckman.crochetlongform.core;

import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Works out how far along a pattern someone is, from the rows they have ticked off. */
public final class Progress {
    private static final Pattern NUMBER = Pattern.compile("\\d{1,6}");

    public final int done;
    public final int total;
    /** Position in the list of the row to work next, or -1 when all are done. */
    public final int next;
    /** "3 of 245 rows done" */
    public final String byCount;
    /** "Row 4 of 245", with the part's name if the pattern has several. */
    public final String byRow;
    /** The same as a friendly phrase, "Head: round 12 of 34". "Finished" when all are done. */
    public final String here;

    public Progress(List<Translation.Line> lines, Set<Integer> ticked) {
        this(lines, ticked, -1);
    }

    /** {@code working} is the row the user chose to work on, or -1. */
    public Progress(List<Translation.Line> lines, Set<Integer> ticked, int working) {
        int finished = 0;
        int all = 0;
        int last = -1;
        boolean rounds = true;
        boolean parts = false;
        String firstPart = null;
        for (int i = 0; i < lines.size(); i++) {
            Translation.Line line = lines.get(i);
            if (line.rows == 0) {
                continue;
            }
            all += line.rows;
            rounds &= line.label.startsWith("Round") || line.unnumbered;
            firstPart = firstPart == null ? line.part : firstPart;
            parts |= !firstPart.equals(line.part);
            if (ticked.contains(i)) {
                finished += line.rows;
                last = i;
            }
        }
        done = finished;
        total = all;
        boolean open = working >= 0 && working < lines.size() && lines.get(working).rows > 0 && !ticked.contains(working);
        next = open ? working : next(lines, ticked, last);
        String word = rounds ? all == 1 ? "round" : "rounds" : all == 1 ? "row" : "rows";
        byCount = finished + " of " + all + " " + word + " done";
        here = next < 0 ? "Finished" : friendly(describe(lines, lines.get(next), parts));
        byRow = next < 0 ? "All " + all + " " + word + " done" : describe(lines, lines.get(next), parts);
    }

    /** The first open row after the last ticked one. If there is none, the first that was missed. */
    private static int next(List<Translation.Line> lines, Set<Integer> ticked, int last) {
        for (int pass = 0; pass < 2; pass++) {
            for (int i = pass == 0 ? last + 1 : 0; i < lines.size(); i++) {
                if (lines.get(i).rows > 0 && !ticked.contains(i)) {
                    return i;
                }
            }
        }
        return -1;
    }

    /** "Round 12 of 34 \u00B7 HEAD" as "Head: round 12 of 34". */
    private static String friendly(String row) {
        int dot = row.indexOf(" \u00B7 ");
        if (dot < 0) {
            return row;
        }
        String part = row.substring(dot + 3);
        part = part.equals(part.toUpperCase()) ? part.substring(0, 1) + part.substring(1).toLowerCase() : part;
        return part + ": " + row.substring(0, 1).toLowerCase() + row.substring(1, dot);
    }

    private static String describe(List<Translation.Line> lines, Translation.Line row, boolean parts) {
        int highest = 0;
        for (Translation.Line line : lines) {
            if (line.rows > 0 && line.part.equals(row.part)) {
                Matcher number = NUMBER.matcher(line.label);
                while (number.find()) {
                    highest = Math.max(highest, Integer.parseInt(number.group()));
                }
            }
        }
        String name = row.part.substring(row.part.indexOf('\n') + 1);
        boolean numbered = NUMBER.matcher(row.label).find();
        return row.label + (numbered ? " of " + highest : "") + (parts && !name.isEmpty() ? " \u00B7 " + name : "");
    }
}
