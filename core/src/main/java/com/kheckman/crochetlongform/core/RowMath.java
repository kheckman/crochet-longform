package com.kheckman.crochetlongform.core;

import com.kheckman.crochetlongform.core.PhotoCheck.Item;
import com.kheckman.crochetlongform.core.PhotoCheck.Part;
import com.kheckman.crochetlongform.core.PhotoCheck.Row;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Checks rows by counting stitches. Each row uses up the stitches of the row before and must make the number it
 * states, so a misread number stands out, and there is often only one number that fits.
 */
final class RowMath {
    private static final int UNKNOWN = -1;
    private static final int MOST = 60;
    private static final String[] ALIKE = {"17", "14", "27", "38", "56", "58", "68", "06", "08", "49", "35", "09", "89", "16", "13"};

    /** Stitches a piece of a row uses and makes. */
    private static final class Work {
        final int uses;
        final int makes;

        Work(int uses, int makes) {
            this.uses = uses;
            this.makes = makes;
        }
    }

    /** One way to read a row, given the stitches there were before it. */
    private static final class Reading {
        Reading before;
        double cost;
        /** Stitches after this row, or UNKNOWN. */
        int makes = UNKNOWN;
        boolean usesFit;
        boolean usesWrong;
        int uses;
        /** Corrected numbers, by position in the row. */
        Map<Integer, Integer> changes = Collections.emptyMap();
        /** The row could be counted at all. */
        boolean counted;
    }

    private final Row row;
    private final int end;
    private int at;
    private int previous;
    private int stated;
    private Map<Integer, Integer> values;
    private boolean lost;

    private RowMath(Row row, int end) {
        this.row = row;
        this.end = end;
    }

    static void check(String text, List<Row> rows, List<Item> items) {
        int from = 0;
        for (int i = 1; i <= rows.size(); i++) {
            Row row = i < rows.size() ? rows.get(i) : null;
            Row last = rows.get(i - 1);
            if (row == null || row.restart || row.number > 0 && last.last > 0 && row.number != last.last + 1) {
                chain(text, rows.subList(from, i), items);
                from = i;
            }
        }
    }

    /** Finds the reading of the whole run of rows that needs the fewest corrections. */
    private static void chain(String text, List<Row> rows, List<Item> items) {
        List<Reading> open = new ArrayList<>();
        open.add(new Reading());
        for (Row row : rows) {
            Map<Integer, Reading> best = new TreeMap<>();
            for (Reading before : open) {
                for (Reading next : readings(row, before)) {
                    Reading other = best.get(next.makes);
                    if (other == null || next.cost < other.cost - 1e-9) {
                        best.put(next.makes, next);
                    }
                }
            }
            open = new ArrayList<>(best.values());
            open.sort((a, b) -> Double.compare(a.cost, b.cost));
            open = new ArrayList<>(open.subList(0, Math.min(MOST, open.size())));
        }
        List<Reading> path = new ArrayList<>();
        for (Reading r = open.get(0); r.before != null; r = r.before) {
            path.add(0, r);
        }
        int fits = 0;
        for (Reading reading : path) {
            fits += reading.usesFit ? 1 : 0;
        }
        for (int i = 0; i < path.size(); i++) {
            Reading next = i + 1 < path.size() ? path.get(i + 1) : null;
            report(text, rows.get(i), path.get(i), next != null && next.usesFit, fits * 3 > path.size() * 2 && fits >= 3, items);
        }
    }

    private static void report(String text, Row row, Reading reading, boolean nextFits, boolean steady, List<Item> items) {
        int count = count(row);
        int stated = count < 0 ? UNKNOWN : row.parts.get(count).number;
        boolean countFits = stated >= 0 && stated == reading.makes;
        boolean sure = !reading.usesWrong && (reading.usesFit || countFits || nextFits);
        for (int i = 0; i < row.parts.size(); i++) {
            Part part = row.parts.get(i);
            Integer value = reading.changes.get(i);
            boolean unreadable = part.number == PhotoCheck.UNREADABLE;
            if (i == count && reading.counted && reading.makes >= 0 && !countFits) {
                boolean alike = unreadable || alike(stated, reading.makes);
                boolean trusted = reading.usesFit || nextFits;
                items.add(item(text, part, alike && trusted ? reading.makes : UNKNOWN, unreadable
                        ? "A number that could not be read. The steps make " + reading.makes + " stitches."
                        : "The steps in this row make " + reading.makes + " stitches, but this says " + stated + "."));
            } else if (value != null) {
                items.add(item(text, part, sure ? value : UNKNOWN, sure ? "With " + value + ", the stitches in this row add up."
                        : "A number that could not be read."));
            } else if (unreadable) {
                items.add(item(text, part, UNKNOWN, "A number that could not be read."));
            }
        }
        if (reading.usesWrong && steady) {
            Part first = row.parts.get(0);
            Part last = row.parts.get(row.parts.size() - 1);
            items.add(new Item(first.start, last.end, text.substring(first.start, last.end), "",
                    "This row uses " + reading.uses + " stitches, but the row before has " + reading.before.makes + "."));
        }
    }

    private static Item item(String text, Part part, int value, String reason) {
        String read = text.substring(part.start, part.end);
        // "REPS" becomes "REP 6".
        boolean glued = part.start > 0 && Character.isLetter(text.charAt(part.start - 1));
        return new Item(part.start, part.end, read, value < 0 ? "" : (glued ? " " : "") + value, reason);
    }

    // ---- Ways to read a row --------------------------------------------------------

    /** The position of the stitch count in brackets at the end, or -1. */
    private static int count(Row row) {
        int last = row.parts.size() - 1;
        while (last > 0 && row.parts.get(last).is(".", ",")) {
            last--;
        }
        boolean closed = last >= 0 && row.parts.get(last).is(")", "]");
        int open = -1;
        for (int i = closed ? last - 1 : last; i > 0 && i > last - 5; i--) {
            if (row.parts.get(i).is("(", "[")) {
                open = i;
                break;
            }
        }
        if (open < 0 || open + 1 > last || row.parts.get(open + 1).number == UNKNOWN) {
            return -1;
        }
        for (int i = open + 2; i < (closed ? last : last + 1); i++) {
            if (!row.parts.get(i).is("st", "sts", "stitches", "sc", "total")) {
                return -1;
            }
        }
        return open + 1;
    }

    private static List<Reading> readings(Row row, Reading before) {
        int count = count(row);
        int stated = count < 0 ? UNKNOWN : row.parts.get(count).number;
        int end = count < 0 ? row.parts.size() : count - 1;
        List<Integer> unread = new ArrayList<>();
        List<Integer> read = new ArrayList<>();
        for (int i = 0; i < end; i++) {
            int number = row.parts.get(i).number;
            if (number == PhotoCheck.UNREADABLE) {
                unread.add(i);
            } else if (number >= 0) {
                read.add(i);
            }
        }
        List<Reading> out = new ArrayList<>();
        if (unread.size() <= 2) {
            fill(row, end, before, stated, unread, 0, new TreeMap<>(), 0, out);
            if (unread.size() < 2) {
                for (int i : read) {
                    int number = row.parts.get(i).number;
                    for (int other = 1; other <= MOST; other++) {
                        // An unlikely misreading is only considered if it makes everything fit.
                        boolean alike = alike(number, other);
                        if (other != number && (alike || other < 10 && number < 10)) {
                            Map<Integer, Integer> values = new TreeMap<>();
                            values.put(i, other);
                            int size = out.size();
                            fill(row, end, before, stated, unread, 0, values, alike ? 1.2 : 1.8, out);
                            if (!alike) {
                                out.subList(size, out.size()).removeIf(r -> !r.usesFit || r.makes != stated);
                            }
                        }
                    }
                }
            }
        }
        if (out.isEmpty()) {
            Reading blank = new Reading();
            blank.before = before;
            blank.cost = before.cost + unread.size() * 0.5;
            blank.makes = stated >= 0 ? stated : UNKNOWN;
            out.add(blank);
        }
        return out;
    }

    private static void fill(Row row, int end, Reading before, int stated, List<Integer> unread, int next,
            Map<Integer, Integer> values, double cost, List<Reading> out) {
        if (next < unread.size()) {
            int index = unread.get(next);
            for (int value = 1; value <= MOST; value++) {
                Map<Integer, Integer> more = new TreeMap<>(values);
                more.put(index, value);
                fill(row, end, before, stated, unread, next + 1, more, cost + guess(row.parts.get(index).text, value), out);
            }
            return;
        }
        RowMath math = new RowMath(row, end);
        math.previous = before.makes;
        math.stated = stated;
        math.values = values;
        Work work = math.list("");
        if (math.lost || math.at < end || work.makes <= 0) {
            return;
        }
        Reading reading = new Reading();
        reading.before = before;
        reading.changes = values;
        reading.counted = true;
        reading.makes = work.makes;
        reading.uses = work.uses;
        reading.usesFit = work.uses > 0 && work.uses == before.makes;
        reading.usesWrong = work.uses > 0 && before.makes >= 0 && !reading.usesFit;
        reading.cost = before.cost + cost + (reading.usesWrong ? 2.5 : 0)
                + (stated == work.makes ? 0 : stated == PhotoCheck.UNREADABLE ? 0.3 : stated < 0 ? 0.1 : alike(stated, work.makes) ? 1 : 2);
        out.add(reading);
    }

    /** How unlikely it is that this sign stands for the number. */
    private static double guess(String sign, int value) {
        String digits = String.valueOf(value);
        if (digits.length() != sign.length()) {
            return 0.9;
        }
        String six = "\u00A7&\u00A9\u00AEbgd";
        String[] shapes = {"oq", "il|!", "z", "", "", "s$", six, "", "b&", "g"};
        double cost = 0;
        for (int i = 0; i < digits.length(); i++) {
            char c = sign.charAt(i);
            cost += c == digits.charAt(i) ? 0 : shapes[digits.charAt(i) - '0'].indexOf(c) >= 0 ? 0.2 : 0.6;
        }
        return cost;
    }

    /** True if one number could be misread as the other. */
    private static boolean alike(int a, int b) {
        String x = String.valueOf(a);
        String y = String.valueOf(b);
        if (x.length() != y.length()) {
            String longer = x.length() > y.length() ? x : y;
            String shorter = x.length() > y.length() ? y : x;
            return longer.length() - shorter.length() == 1 && (longer.startsWith(shorter) || longer.endsWith(shorter));
        }
        int different = 0;
        for (int i = 0; i < x.length(); i++) {
            if (x.charAt(i) == y.charAt(i)) {
                continue;
            }
            different++;
            boolean pair = false;
            for (String p : ALIKE) {
                pair |= p.indexOf(x.charAt(i)) >= 0 && p.indexOf(y.charAt(i)) >= 0;
            }
            if (!pair) {
                return false;
            }
        }
        return different > 0;
    }

    // ---- Counting --------------------------------------------------------------------

    private Part part(int index) {
        return index < end ? row.parts.get(index) : null;
    }

    private boolean is(int index, String... words) {
        Part part = part(index);
        return part != null && part.is(words);
    }

    private int number(int index) {
        Part part = part(index);
        if (part == null) {
            return UNKNOWN;
        }
        Integer value = values.get(index);
        return value != null ? value : part.number;
    }

    private Work list(String close) {
        int uses = 0;
        int makes = 0;
        while (at < end && !lost) {
            if (!close.isEmpty() && is(at, close)) {
                break;
            }
            if (is(at, ",", ";", ":", ".", "and", "then")) {
                at++;
                continue;
            }
            Work work = piece();
            uses += work.uses;
            makes += work.makes;
        }
        return new Work(uses, makes);
    }

    private Work piece() {
        if (is(at, "(", "[", "{", "*", "\"", "\u201C", "\u201D", "'")) {
            String open = part(at).text;
            String close = open.equals("(") ? ")" : open.equals("[") ? "]" : open.equals("{") ? "}" : "*";
            at++;
            Work body = list(close);
            if (!is(at, close)) {
                return lose();
            }
            at++;
            return times(body);
        }
        if (is(at, "magic", "mr")) {
            at += is(at, "magic") && is(at + 1, "ring", "loop", "circle") ? 2 : 1;
            return number(at) > 0 ? new Work(0, number(at++)) : lose();
        }
        int many = number(at) > 0 ? number(at++) : UNKNOWN;
        Part stitch = part(at);
        if (stitch == null) {
            return lose();
        }
        if (stitch.is("ch", "chain", "turn", "join")) {
            at++;
            if (number(at) > 0) {
                at++;
            }
            return new Work(0, 0);
        }
        int uses = 1;
        int makes = 1;
        if (stitch.is("inc")) {
            makes = 2;
        } else if (stitch.is("dec")) {
            uses = 2;
        } else if (!PhotoCheck.STITCHES.contains(stitch.text) || stitch.is("sl", "ss")) {
            return lose();
        }
        at++;
        if (many < 0 && number(at) > 0) {
            many = number(at++);
        }
        if (is(at, "in", "into")) {
            return place(many, uses, makes);
        }
        if (is(at, "around", "across")) {
            at++;
            return all(uses, makes);
        }
        if (is(at, "x", "*") && number(at + 1) > 0 && many < 0) {
            many = number(at + 1);
            at += 2;
        }
        int times = Math.max(1, many);
        return new Work(uses * times, makes * times);
    }

    private Work place(int many, int uses, int makes) {
        at++;
        while (is(at, "the", "a", "an")) {
            at++;
        }
        if (is(at, "magic", "ring", "loop", "mr")) {
            while (is(at, "magic", "ring", "loop", "mr", "circle")) {
                at++;
            }
            return many > 0 ? new Work(0, many * makes) : lose();
        }
        boolean each = is(at, "each");
        at += each ? 1 : 0;
        while (is(at, "of", "the")) {
            at++;
        }
        if (is(at, "next")) {
            at++;
            int stitches = number(at) > 0 ? number(at++) : 1;
            if (is(at, "st", "sts", "stitch", "stitches", "sc")) {
                at++;
            }
            if (many > 1 && stitches > 1) {
                // One in each, or all in each. It is not clear which.
                return lose();
            }
            return many > 1 ? new Work(1, many) : new Work(uses * stitches, makes * stitches);
        }
        if (each) {
            while (is(at, "st", "stitch", "sc", "sts")) {
                at++;
            }
            if (is(at, "around", "across")) {
                at++;
            }
            return at >= end || is(at, ",", ".", ";") ? all(uses, makes * Math.max(1, many)) : lose();
        }
        return lose();
    }

    /** Worked into every stitch of the row before. */
    private Work all(int uses, int makes) {
        int times = previous > 0 && previous % uses == 0 ? previous / uses : stated > 0 && stated % makes == 0 ? stated / makes : 0;
        return times == 0 ? lose() : new Work(uses * times, makes * times);
    }

    private Work times(Work body) {
        int back = at;
        while (is(at, ",")) {
            at++;
        }
        if (is(at, "rep", "repeat")) {
            at++;
        }
        int times = UNKNOWN;
        if (is(at, "x", "*") && number(at + 1) > 0) {
            times = number(at + 1);
            at += 2;
        } else if (number(at) > 0 && (at + 1 >= end || is(at + 1, "times", "time", "x"))) {
            times = number(at);
            at += at + 1 >= end ? 1 : 2;
        } else if (is(at, "around", "across")) {
            at++;
            return body.uses == 0 ? lose() : previous > 0 && previous % body.uses == 0
                    ? new Work(previous, body.makes * (previous / body.uses)) : lose();
        }
        if (times < 0) {
            at = back;
            return lose();
        }
        return new Work(body.uses * times, body.makes * times);
    }

    private Work lose() {
        lost = true;
        return new Work(0, 0);
    }
}
