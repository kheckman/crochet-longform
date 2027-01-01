package com.kheckman.crochetlongform.core;

import java.util.ArrayList;
import java.util.List;

/** What to say when the user gets to a step, for working without looking at the screen. */
public final class Speech {
    /** Longer introductions above a row are left for the eyes. */
    private static final int MOST_ABOVE = 300;

    private Speech() {
    }

    /**
     * @param finished the row that was just finished, or -1
     * @param row      the row being worked, or -1 if all are done
     * @param fresh    true if the user has just come to this row
     * @param written  true if the screen shows the designer's shorthand, which is then said in plain words
     * @param note     the user's own note on the row, or empty
     */
    public static String arrive(List<Translation.Line> lines, int finished, int row, Place place, boolean fresh,
                                boolean written, String note) {
        StringBuilder out = new StringBuilder();
        if (finished >= 0) {
            Translation.Line done = lines.get(finished);
            add(out, done.label + " done" + (done.count.isEmpty() ? "" : ", " + done.count));
        }
        if (row < 0) {
            add(out, above(lines, lines.size()));
            add(out, "All done");
            return out.toString();
        }
        Translation.Line line = lines.get(row);
        if (fresh) {
            add(out, above(lines, row));
            add(out, line.label);
        }
        if (!written) {
            for (int i = 0; fresh && !line.behind.isEmpty() && i < line.steps.size() && line.steps.get(i).remark; i++) {
                add(out, line.steps.get(i).text);
            }
            step(out, line, place);
        } else if (!fresh) {
            counted(out, line, place);
        } else if (!line.unclear.isEmpty()) {
            add(out, "Part of this row is unclear. Use Explain to answer its questions");
        } else {
            for (Translation.Step step : line.steps) {
                add(out, step.text);
            }
            add(out, line.count);
        }
        if (fresh && !note.isEmpty()) {
            add(out, "Your note: " + note);
        }
        return out.toString();
    }

    /** Headings and notes between the last row and this one, such as "Stuff the ball". */
    private static String above(List<Translation.Line> lines, int row) {
        StringBuilder out = new StringBuilder();
        int first = row;
        while (first > 0 && lines.get(first - 1).rows == 0) {
            first--;
        }
        for (Translation.Line line : lines.subList(first, row)) {
            if (line.type == Translation.LineType.HEADING || line.type == Translation.LineType.TEXT) {
                for (Translation.Step step : line.steps) {
                    add(out, step.text);
                }
            }
        }
        return out.length() > MOST_ABOVE ? "" : out.toString();
    }

    private static void step(StringBuilder out, Translation.Line line, Place place) {
        if (place.isFinished() || place.step >= line.steps.size()) {
            return;
        }
        List<Repeat> repeats = Repeat.in(line);
        int[] counts = Repeat.counts(repeats, place.counts);
        List<Integer> starting = new ArrayList<>();
        for (int i = 0; i < counts.length; i++) {
            if (isFirst(line, repeats.get(i), place.step)) {
                starting.add(i);
            }
        }
        starting.sort((a, b) -> Integer.compare(repeats.get(a).step, repeats.get(b).step));
        for (int i : starting) {
            Repeat repeat = repeats.get(i);
            if (counts[i] > 0) {
                add(out, repeat.turn(counts[i] + 1));
            } else if (repeat.step >= 0) {
                add(out, line.steps.get(repeat.step).text);
            }
        }
        add(out, line.steps.get(place.step).text);
    }

    /** True if a step is the first thing to do in a repeat. */
    private static boolean isFirst(Translation.Line line, Repeat repeat, int step) {
        if (step <= repeat.step || step > repeat.last) {
            return false;
        }
        for (int i = repeat.step + 1; i < step; i++) {
            if (!line.steps.get(i).header && !line.steps.get(i).remark) {
                return false;
            }
        }
        return true;
    }

    private static void counted(StringBuilder out, Translation.Line line, Place place) {
        List<Repeat> repeats = Repeat.in(line);
        int[] counts = Repeat.counts(repeats, place.counts);
        for (int i = 0; i < counts.length; i++) {
            if (!repeats.get(i).isFull(counts[i])) {
                add(out, repeats.get(i).status(counts[i]));
                return;
            }
        }
        add(out, "All repeats done. Now finish the row");
    }

    private static void add(StringBuilder out, String text) {
        String plain = text.replace('\u00A0', ' ').trim();
        if (plain.isEmpty()) {
            return;
        }
        out.append(out.length() == 0 ? "" : " ").append(plain);
        // A full stop makes the voice pause.
        if (".!?:".indexOf(plain.charAt(plain.length() - 1)) < 0) {
            out.append('.');
        }
    }
}
