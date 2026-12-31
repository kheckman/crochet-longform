package com.kheckman.crochetlongform.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A repeat inside a row that can be counted while working, such as "Do this 6 times:". */
public final class Repeat {
    private static final int MOST = 999;
    private static final Pattern MORE = Pattern.compile("Do this once, then (\\d{1,3}) more times?:");
    private static final Pattern TIMES = Pattern.compile("Do this (\\d{1,3}) times?:|.*\\((\\d{1,3}) times\\)");

    /** Position of the step that says how often. */
    public final int step;
    /** Position of the last step in the repeat. The counter belongs after it. */
    public final int last;
    public final int depth;
    /** How often, or 0 if the pattern gives no number, as in "Repeat around:". */
    public final int times;

    private Repeat(int step, int last, int depth, int times) {
        this.step = step;
        this.last = last;
        this.depth = depth;
        this.times = times;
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
            out.add(new Repeat(i, last, step.depth, times));
        }
        out.sort((a, b) -> a.last != b.last ? Integer.compare(a.last, b.last) : Integer.compare(b.depth, a.depth));
        return out;
    }

    private static int times(Translation.Step step) {
        Matcher more = MORE.matcher(step.text);
        if (step.header && more.matches()) {
            return Integer.parseInt(more.group(1)) + 1;
        }
        if (step.header && step.text.startsWith("Do this twice")) {
            return 2;
        }
        if (step.header && step.text.equals("Do this once:")) {
            return 1;
        }
        Matcher times = TIMES.matcher(step.text);
        return !times.matches() ? 0 : Integer.parseInt(times.group(1) != null ? times.group(1) : times.group(2));
    }

    /** "2 of 6 done", "All 6 done", or "2 done" if the pattern gives no number. */
    public String text(int count) {
        return times == 0 ? count + " done" : isFull(count) ? "All " + times + " done" : count + " of " + times + " done";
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
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < counts.length; i++) {
            Repeat inner = repeats.get(i);
            if (by > 0 && counts[which] != before && inner.step > outer.step && inner.last <= outer.last) {
                counts[i] = outer.isFull(counts[which]) ? inner.times : 0;
            }
            out.append(i == 0 ? "" : ",").append(counts[i]);
        }
        return out.toString();
    }
}
