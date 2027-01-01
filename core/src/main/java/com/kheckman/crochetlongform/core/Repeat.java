package com.kheckman.crochetlongform.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A repeat inside a row that can be counted while working, such as "Do this 6 times:". */
public final class Repeat {
    private static final int MOST = 999;
    private static final Pattern MORE = Pattern.compile("Do this once, then (\\d{1,3}) more times?:");
    /** "Repeat Rows 2-5 twelve times (13 stripes):" */
    private static final Pattern ROWS = Pattern.compile("(?i)(?:continue to )?repeat (?:rows?|rounds?) [\\d ,&-]+(?:and \\d+ )?(?:(?:for )?(\\w+) (?:more )?times|twice)\\b.*");
    private static final Pattern TIMES = Pattern.compile("Do this (\\d{1,3}) times?:|.*\\((\\d{1,3}) times\\)");

    /** Position of the step that says how often, or -1 for a line that covers several rows. */
    public final int step;
    /** Position of the last step in the repeat. The counter belongs after it. */
    public final int last;
    public final int depth;
    /** How often, or 0 if the pattern gives no number, as in "Repeat around:". */
    public final int times;
    /** "rounds " for a line that covers several, such as "Rounds 7 to 8", otherwise empty. */
    private final String what;

    private Repeat(int step, int last, int depth, int times, String what) {
        this.step = step;
        this.last = last;
        this.depth = depth;
        this.times = times;
        this.what = what;
    }

    /** The repeats of a row in the order their counters appear, with inner repeats first. */
    public static List<Repeat> in(Translation.Line line) {
        List<Repeat> out = new ArrayList<>();
        if (line.rows == 0) {
            return out;
        }
        for (int i = 0; i < line.steps.size(); i++) {
            Translation.Step step = line.steps.get(i);
            int times = times(step);
            if (times == 1 || times == 0 && !step.header) {
                continue;
            }
            int last = i;
            for (int j = i + 1; step.header && j < line.steps.size() && line.steps.get(j).depth > step.depth; j++) {
                last = line.steps.get(j).remark ? last : j;
            }
            out.add(new Repeat(i, last, step.depth, times, ""));
        }
        if (line.rows > 1) {
            int last = line.steps.size() - 1;
            while (last > 0 && line.steps.get(last).remark) {
                last--;
            }
            out.add(new Repeat(-1, last, -1, line.rows, line.label.startsWith("Round") ? "rounds " : "rows "));
        }
        out.sort((a, b) -> a.last != b.last ? Integer.compare(a.last, b.last) : Integer.compare(b.depth, a.depth));
        return out;
    }

    private static int times(Translation.Step step) {
        Matcher rows = ROWS.matcher(step.text);
        if (step.header && rows.matches()) {
            return rows.group(1) == null ? 2 : Token.numberOf(rows.group(1));
        }
        Matcher more = MORE.matcher(step.text);
        if (step.header && more.matches()) {
            return Integer.parseInt(more.group(1)) + 1;
        }
        if (step.header && (step.text.equals("Do this twice:") || step.text.equals("Do this once, then once more:"))) {
            return 2;
        }
        if (step.header && step.text.equals("Do this once, then twice more:")) {
            return 3;
        }
        if (step.header && step.text.equals("Do this once:")) {
            return 1;
        }
        Matcher times = TIMES.matcher(step.text);
        return !times.matches() ? 0 : Integer.parseInt(times.group(1) != null ? times.group(1) : times.group(2));
    }

    /** "2 of 6 done", "All 6 done", or "2 done" if the pattern gives no number. */
    public String text(int count) {
        return times == 0 ? count + " done" : isFull(count) ? "All " + times + " " + what + "done" : count + " of " + times + " " + what + "done";
    }

    /** Tells several repeats of one row apart where its steps are not shown, in the order they are written. Empty if there is only one. */
    public String caption(List<Repeat> all) {
        if (all.size() < 2) {
            return "";
        }
        if (step < 0) {
            return what.startsWith("round") ? "Rounds" : "Rows";
        }
        Repeat around = null;
        for (Repeat other : all) {
            if (other.step >= 0 && other.step < step && other.last >= last && (around == null || other.step > around.step)) {
                around = other;
            }
        }
        return ordinal(all) + " repeat" + (around == null ? "" : ", inside the " + around.ordinal(all));
    }

    private String ordinal(List<Repeat> all) {
        int place = 1;
        for (Repeat other : all) {
            place += other.step >= 0 && other.step < step ? 1 : 0;
        }
        return place + (place % 100 / 10 == 1 ? "th" : place % 10 == 1 ? "st" : place % 10 == 2 ? "nd" : place % 10 == 3 ? "rd" : "th");
    }

    /** "Repeat 5 of 6", said on starting it. */
    String turn(int number) {
        String label = countLabel(number).substring("Count ".length());
        return label.substring(0, 1).toUpperCase() + label.substring(1);
    }

    String countLabel(int count) {
        String unit = what.isEmpty() ? "repeat" : what.trim().replaceAll("s$", "");
        return "Count " + unit + " " + count + (times > 0 ? " of " + times : "");
    }

    /** "4 of 6 repeats done", "All 6 repeats done", or "2 repeats done" if the pattern gives no number. */
    public String status(int count) {
        String unit = (what.isEmpty() ? "repeats" : what.trim()) + " done";
        return times == 0 ? count + " " + unit : isFull(count) ? "All " + times + " " + unit : count + " of " + times + " " + unit;
    }

    public boolean isFull(int count) {
        return times > 0 && count >= times;
    }

    /** Reads saved counts, "2,0". Anything missing or unusable is 0. */
    public static int[] counts(List<Repeat> repeats, String saved) {
        int[] counts = new int[repeats.size()];
        String[] parts = saved == null ? new String[0] : saved.split(",");
        for (int i = 0; i < counts.length && i < parts.length; i++) {
            counts[i] = parts[i].matches("\\d{1,3}") ? Integer.parseInt(parts[i]) : 0;
        }
        return counts;
    }

    /** Adds to one count and returns them all for saving. A new round of an outer repeat starts its inner ones again. */
    public static String change(List<Repeat> repeats, String saved, int which, int by) {
        int[] counts = counts(repeats, saved);
        Repeat outer = repeats.get(which);
        int before = counts[which];
        counts[which] = Math.max(0, Math.min(outer.times == 0 ? MOST : outer.times, before + by));
        for (int i = 0; i < counts.length; i++) {
            Repeat inner = repeats.get(i);
            if (by > 0 && counts[which] != before && inner.step > outer.step && inner.last <= outer.last) {
                counts[i] = outer.isFull(counts[which]) ? inner.times : 0;
            }
        }
        return join(counts);
    }

    static String join(int[] counts) {
        StringBuilder out = new StringBuilder();
        for (int count : counts) {
            out.append(out.length() == 0 ? "" : ",").append(count);
        }
        return out.toString();
    }
}
