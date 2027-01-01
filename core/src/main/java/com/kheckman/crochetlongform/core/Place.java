package com.kheckman.crochetlongform.core;

import java.util.List;

/** Where someone is inside a row: the step being worked, and how often each repeat has been done. */
public final class Place {
    private final Translation.Line line;
    private final List<Repeat> repeats;
    /** Position of the step being worked, or -1 once the row is finished. */
    public final int step;
    /** Repeat counts for saving, see {@link Repeat#counts}. */
    public final String counts;

    private Place(Translation.Line line, List<Repeat> repeats, int step, String counts) {
        this.line = line;
        this.repeats = repeats;
        this.step = step;
        this.counts = counts;
    }

    /** A saved place. Anything that does not fit the row starts it from the beginning. */
    public static Place of(Translation.Line line, String step, String counts) {
        int at = step != null && step.matches("\\d{1,4}") ? Integer.parseInt(step) : 0;
        Place place = new Place(line, Repeat.in(line), 0, counts == null ? "" : counts);
        int stop = place.stop(at < line.steps.size() ? at : 0, line.steps.size());
        return place.at(stop, place.counts);
    }

    public boolean isFinished() {
        return step < 0;
    }

    /** True if this step is behind, so it can be dimmed. The heading of a repeat stays until the repeat is done. */
    public boolean isPassed(int other) {
        if (step < 0 || other >= step) {
            return step < 0;
        }
        for (Repeat repeat : repeats) {
            if (repeat.step == other && repeat.last >= step) {
                return false;
            }
        }
        return true;
    }

    /** After finishing the current step. At the end of a repeat this counts it, and goes back until all are done. */
    public Place next() {
        return step < 0 ? this : after(step, 0);
    }

    /** What one tap does for a row shown as written: counts its next repeat, then finishes the row. */
    public Place nextAsWritten() {
        int[] numbers = Repeat.counts(repeats, counts);
        for (int i = 0; i < numbers.length; i++) {
            if (repeats.get(i).times > 0 && !repeats.get(i).isFull(numbers[i])) {
                return count(i, 1);
            }
        }
        return at(-1, counts);
    }

    /** "round 4", or "this row" if it has no number. */
    public String rowName() {
        String name = line.label.replaceAll("\\s*\\(.*", "");
        return name.matches("(Rows?|Rounds?) .*") ? name.substring(0, 1).toLowerCase() + name.substring(1) : "this row";
    }

    /** Says what moving on to {@code after} will do: "Next step", "Count repeat 5 of 6" or "Finish round 4". */
    public String action(Place after) {
        if (after.isFinished()) {
            return "Finish " + rowName();
        }
        int[] before = Repeat.counts(repeats, counts);
        int[] now = Repeat.counts(repeats, after.counts);
        // Finishing an outer repeat also starts its inner ones again, so the outermost change is what counts.
        for (int i = now.length - 1; i >= 0; i--) {
            if (now[i] > before[i]) {
                return repeats.get(i).countLabel(now[i]);
            }
        }
        return "Next step";
    }

    /** Moves straight to a step. Repeats before it count as done, and those after it start again. */
    public Place to(int target) {
        int stop = stop(target, line.steps.size());
        if (stop < 0) {
            return this;
        }
        int[] numbers = Repeat.counts(repeats, counts);
        for (int i = 0; i < numbers.length; i++) {
            Repeat repeat = repeats.get(i);
            if (repeat.last < stop) {
                numbers[i] = Math.max(numbers[i], repeat.times);
            } else if (repeat.step > stop) {
                numbers[i] = 0;
            } else if (repeat.isFull(numbers[i])) {
                numbers[i]--;
            }
        }
        return at(stop, Repeat.join(numbers));
    }

    /** Counts one more or one fewer of a repeat, and moves to where that leaves off. */
    public Place count(int which, int by) {
        Repeat repeat = repeats.get(which);
        if (by > 0) {
            return after(repeat.last, which);
        }
        return at(stop(Math.max(0, repeat.step), line.steps.size()), Repeat.change(repeats, counts, which, by));
    }

    private Place after(int last, int from) {
        String saved = counts;
        for (int i = from; i < repeats.size(); i++) {
            Repeat repeat = repeats.get(i);
            if (repeat.last != last) {
                continue;
            }
            saved = Repeat.change(repeats, saved, i, 1);
            if (!repeat.isFull(Repeat.counts(repeats, saved)[i])) {
                return at(stop(Math.max(0, repeat.step), line.steps.size()), saved);
            }
        }
        return at(stop(last + 1, line.steps.size()), saved);
    }

    private Place at(int stop, String saved) {
        return new Place(line, repeats, stop, saved);
    }

    /** The first step from here on that is something to do, not a heading or a remark. */
    private int stop(int from, int end) {
        for (int i = from; i < end; i++) {
            Translation.Step candidate = line.steps.get(i);
            if (!candidate.header && !candidate.remark) {
                return i;
            }
        }
        return -1;
    }
}
