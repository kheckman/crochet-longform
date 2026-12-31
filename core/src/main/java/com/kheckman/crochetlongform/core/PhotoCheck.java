package com.kheckman.crochetlongform.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds likely misreadings in text that came from a photo. It never changes the text: every suggestion waits
 * for the user. Rows are also checked by their stitch counts, see {@link RowMath}.
 */
public final class PhotoCheck {
    /** One place to compare with the photo. */
    public static final class Item {
        public final int start;
        public final int end;
        public final String read;
        /** What it probably says, or empty if that is not clear. */
        public final String suggestion;
        public final String reason;

        Item(int start, int end, String read, String suggestion, String reason) {
            this.start = start;
            this.end = end;
            this.read = read;
            this.suggestion = suggestion;
            this.reason = reason;
        }
    }

    /** A line of the pattern that has stitches in it. */
    static final class Row {
        /** From the row's number, or -1 if it could not be read. */
        int number = -1;
        int last = -1;
        /** Set when the row's own label could not be read. */
        boolean guessed;
        int start;
        int labelEnd;
        final List<Part> parts = new ArrayList<>();
        /** True if something other than a heading comes between this and the row before. */
        boolean restart;
    }

    /** A word, number or sign in a row. */
    static final class Part {
        int start;
        int end;
        /** Lower case, after any suggested correction. */
        String text;
        /** The number read, -1 for something else, or UNREADABLE where a number belongs. */
        int number = -1;

        boolean is(String... words) {
            return Arrays.asList(words).contains(text);
        }
    }

    static final int UNREADABLE = -2;
    static final Set<String> STITCHES = words("sc hdc dc tr htr dtr sl ss");
    private static final Set<String> WORDS = words("sc hdc dc tr htr dtr inc dec st sts ch sl ss rep repeat times time rnd rnds "
            + "row rows round rounds magic ring loop loops each around across in into next the to of from and turn join with "
            + "work make stitch stitches chain slip skip mr blo flo last first same bobble puff cluster picot space");
    private static final Set<String> FILLER = words("the to of from and join with into last same space make");
    private static final Pattern PART = Pattern.compile(
            "[5S$][cC]\\b|S0\\b|[A-Za-z]{2,}|\\d+[%\u00A7&\u00A9\u00AEhlIOobB](?![A-Za-z])|[%\u00A7&\u00A9\u00AElIOobB]\\d+|\\d+|[A-Za-z]|\\S");
    private static final Pattern GLUED = Pattern.compile("(?i)(sc|hdc|dc|inc|dec|rep)([s5b&\u00A7])");
    private static final Pattern BAD_LABEL = Pattern.compile("[^\\s,]{1,2}[^\\s,]?\\s?[.:]\\s*(?=\\S)|[\\[({8f][^\\s,]?\\.?\\s+(?=[*\u201C\"])");
    private static final Pattern MEANING = Pattern.compile("^\\W{0,3}([A-Za-z0-9]{1,8})\\s*(=|:|-|\u2013)\\s+[A-Za-z].*");
    /** Letters and digits that look alike in print. */
    private static final String[] ALIKE = {"ti", "tl", "tj", "il", "i1", "l1", "t1", "it", "nh", "nm", "na", "hm", "mw", "nw", "ha",
            "cg", "co", "ce", "cl", "cu", "c0", "s5", "s8", "s$", "sf", "br", "b8", "b6", "ef", "er", "eg", "pf", "do", "d0", "uv",
            "vy", "kx", "o0", "z2", "g6", "rk", "5$"};
    private static final double LOOKS_ALIKE = 0.4;

    private PhotoCheck() {
    }

    private static Set<String> words(String list) {
        return new HashSet<>(Arrays.asList(list.split(" ")));
    }

    static boolean isWord(String lower) {
        return WORDS.contains(lower) || lower.length() > 1 && lower.length() < 5 && BuiltIn.isEnglish(lower)
                || lower.length() > 5 && BuiltIn.isEnglish(lower);
    }

    public static List<Item> check(String text) {
        List<Item> items = new ArrayList<>();
        Set<String> own = new HashSet<>();
        for (String line : text.split("\n")) {
            Matcher meaning = MEANING.matcher(line);
            if (meaning.matches() && !PhotoText.LABEL.matcher(line).lookingAt()) {
                own.add(meaning.group(1).toLowerCase(Locale.ROOT));
            }
        }
        List<Row> rows = new ArrayList<>();
        int start = 0;
        boolean restart = false;
        for (String line : text.split("\n", -1)) {
            Row row = row(line, start);
            if (row == null) {
                if (line.matches("[\u00AB\u00BB\u00B0\u00A4][A-Za-z].*")) {
                    items.add(new Item(start, start + 1, line.substring(0, 1), "*", "It looks like a * that starts a note."));
                }
                // A short line without a full stop is a heading, which starts a new piece.
                restart |= !line.trim().isEmpty() && line.length() < 40 && !line.matches(".*[.,)]\\s*");
            } else {
                row.restart = restart;
                restart = false;
                rows.add(row);
            }
            start += line.length() + 1;
        }
        labels(text, rows, items);
        for (Row row : rows) {
            parts(text, row, own, items);
        }
        RowMath.check(text, rows, items);
        items.sort((a, b) -> a.start != b.start ? Integer.compare(a.start, b.start) : Integer.compare(a.end, b.end));
        return items;
    }

    /** The text with every suggestion applied. */
    public static String apply(String text, List<Item> items) {
        StringBuilder out = new StringBuilder(text);
        for (int i = items.size() - 1; i >= 0; i--) {
            Item item = items.get(i);
            if (!item.suggestion.isEmpty()) {
                out.replace(item.start, item.end, item.suggestion);
            }
        }
        return out.toString();
    }

    // ---- Row labels --------------------------------------------------------------

    private static Row row(String line, int start) {
        Row row = new Row();
        Matcher label = PhotoText.LABEL.matcher(line);
        row.start = start;
        if (label.lookingAt()) {
            row.number = Integer.parseInt(label.group(2));
            row.last = label.group(3) == null ? row.number : Integer.parseInt(label.group(3).replaceAll("\\D", ""));
            row.labelEnd = start + label.end();
            return row;
        }
        Matcher bad = BAD_LABEL.matcher(line);
        if (!bad.lookingAt() || !looksLikeStitches(line.substring(bad.end()))) {
            return null;
        }
        row.guessed = true;
        row.labelEnd = start + line.substring(0, bad.end()).trim().length();
        return row;
    }

    /** A row, even if its number was misread. */
    static boolean isRow(String line) {
        return row(line, 0) != null;
    }

    private static boolean looksLikeStitches(String text) {
        int found = 0;
        Matcher word = Pattern.compile("[A-Za-z]{2,}").matcher(text);
        while (word.find()) {
            String lower = word.group().toLowerCase(Locale.ROOT);
            found += nearest(lower) != null || WORDS.contains(lower) ? 1 : 0;
        }
        return found >= 2;
    }

    private static void labels(String text, List<Row> rows, List<Item> items) {
        String style = null;
        for (Row row : rows) {
            if (!row.guessed) {
                String label = text.substring(row.start, row.labelEnd);
                style = label.replaceFirst("\\d+.*?(?=\\s*[.:)]?$)", "#");
                break;
            }
        }
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            int before = i > 0 && !row.restart ? rows.get(i - 1).last : -1;
            int after = i + 1 < rows.size() && !rows.get(i + 1).restart ? rows.get(i + 1).number : -1;
            boolean first = i == 0 || row.restart;
            if (row.guessed) {
                int number = first ? 1 : before > 0 ? before + 1 : after > 1 ? after - 1 : -1;
                if (first && after > 1) {
                    number = after - 1;
                }
                row.number = number;
                row.last = number;
                items.add(new Item(row.start, row.labelEnd, text.substring(row.start, row.labelEnd),
                        number < 0 ? "" : (style == null ? "R#." : style).replace("#", String.valueOf(number)),
                        "This looks like a row number that was misread."));
            } else if (before > 0 && row.number != before + 1 && row.number == row.last && after == before + 2) {
                Matcher digits = Pattern.compile("\\d+").matcher(text).region(row.start, row.labelEnd);
                digits.find();
                items.add(new Item(digits.start(), digits.end(), digits.group(), String.valueOf(before + 1),
                        "The rows around it are " + before + " and " + after + "."));
                row.number = before + 1;
                row.last = row.number;
            }
        }
    }

    // ---- Words -------------------------------------------------------------------

    private static void parts(String text, Row row, Set<String> own, List<Item> items) {
        int end = text.indexOf('\n', row.start);
        Matcher found = PART.matcher(text).region(row.labelEnd, end < 0 ? text.length() : end);
        while (found.find()) {
            String read = found.group();
            Part part = new Part();
            part.start = found.start();
            part.end = found.end();
            part.text = read.toLowerCase(Locale.ROOT);
            row.parts.add(part);
            if (read.matches("\\d{1,6}")) {
                part.number = Integer.parseInt(read);
                continue;
            }
            Matcher glued = GLUED.matcher(read);
            if (glued.matches() && !own.contains(part.text) && !part.text.equals("incs") && !part.text.equals("decs")) {
                // "REPS TIMES" is "REP 5 TIMES", and "SCS," is "SC 5,".
                part.text = glued.group(1).toLowerCase(Locale.ROOT);
                part.end = part.start + glued.start(2);
                Part number = new Part();
                number.start = part.end;
                number.end = found.end();
                number.text = glued.group(2);
                number.number = UNREADABLE;
                row.parts.add(number);
                continue;
            }
            if (!read.matches("[A-Za-z0-9$]{2,}") || read.matches("\\d+[A-Za-z]|[A-Za-z]\\d+") && !read.matches("(?i)5c|s0")
                    || own.contains(part.text) || WORDS.contains(part.text) && !loneSlip(text, found)) {
                continue;
            }
            int before = row.parts.size() - 3;
            if (before >= 0 && row.parts.get(before).is("rep", "repeat") && distance(part.text, "times") < 1.3) {
                items.add(new Item(part.start, part.end, read, read.equals(read.toUpperCase(Locale.ROOT)) ? "TIMES" : "times",
                        "It looks like \u201Ctimes\u201D, misread."));
                part.text = "times";
                continue;
            }
            boolean known = BuiltIn.get(Terms.US, part.text) != null || BuiltIn.get(Terms.UK, part.text) != null
                    || part.text.length() < 5 && BuiltIn.isEnglish(part.text);
            String near = known && !loneSlip(text, found) ? null : loneSlip(text, found) ? "sc" : nearest(part.text);
            if (near != null) {
                boolean upper = read.equals(read.toUpperCase(Locale.ROOT)) && !read.equals("5c");
                items.add(new Item(part.start, part.end, read, upper ? near.toUpperCase(Locale.ROOT) : near,
                        "It looks like \u201C" + near + "\u201D, misread."));
                part.text = near;
            }
        }
        List<Part> parts = row.parts;
        stars(text, row, items);
        for (int i = 0; i < parts.size(); i++) {
            Part part = parts.get(i);
            boolean odd = part.number == -1 && (part.text.length() == 1 && part.text.matches("[^x*(),.;:\\[\\]{}\\-\"\u201C\u201D'a]")
                    || part.text.matches(".*\\d.*"));
            Part before = i > 0 ? parts.get(i - 1) : null;
            Part after = i + 1 < parts.size() ? parts.get(i + 1) : null;
            if (odd && before != null && (before.is("rep", "repeat", "ring", "(", "x") || STITCHES.contains(before.text) || before.is("inc", "dec")
                    || after != null && after.is("times", "time"))) {
                part.number = UNREADABLE;
            }
        }
    }

    /** A * is small enough to be lost or to come back as a quote mark, which hides where a repeat starts or ends. */
    private static void stars(String text, Row row, List<Item> items) {
        List<Part> parts = row.parts;
        int rep = -1;
        for (int i = 0; i < parts.size() && rep < 0; i++) {
            rep = parts.get(i).is("rep", "repeat") ? i : -1;
        }
        for (int i = 1; i + 1 < parts.size(); i++) {
            if (parts.get(i).is(".") && STITCHES.contains(parts.get(i - 1).text) && parts.get(i + 1).number > 0) {
                Part dot = parts.remove(i);
                items.add(new Item(dot.start, dot.end, ".", " ", "This dot looks like a speck."));
                rep -= rep > i ? 1 : 0;
            }
        }
        if (rep < 2) {
            return;
        }
        Part first = parts.get(0);
        if (first.text.matches("[\"\u201C\u201D\u2018\u2019'+#\u00A5]")) {
            items.add(new Item(first.start, first.end, text.substring(first.start, first.end), "*", "It looks like a * that starts a repeat."));
            first.text = "*";
        }
        Part last = parts.get(rep - 1);
        if (last.text.matches("\\d+%")) {
            items.add(new Item(last.end - 1, last.end, "%", "*", "It looks like the * that ends the repeat."));
            last.text = last.text.substring(0, last.text.length() - 1);
            last.end--;
            last.number = Integer.parseInt(last.text);
            parts.add(rep++, star(last.end));
        }
        if (last.text.matches("[\u2122\"\u201C\u201D\u2019'\u00B0^\u00AE]")) {
            items.add(new Item(last.start, last.end, text.substring(last.start, last.end), "*", "It looks like the * that ends the repeat."));
            last.text = "*";
        }
        int stars = 0;
        for (int i = 0; i < rep; i++) {
            if (parts.get(i).is("(", "[", ")", "]")) {
                return;
            }
            stars += parts.get(i).is("*") ? 1 : 0;
        }
        if (stars != 1) {
            return;
        }
        if (parts.get(0).is("*")) {
            int at = parts.get(rep - 1).end;
            items.add(new Item(at, at, "", "*", "The * that ends the repeat seems to be missing."));
            parts.add(rep, star(at));
        } else if (parts.get(rep - 1).is("*")) {
            int at = parts.get(0).start;
            items.add(new Item(at, at, "", "*", "The * that starts the repeat seems to be missing."));
            parts.add(0, star(at));
        }
    }

    private static Part star(int at) {
        Part part = new Part();
        part.start = at;
        part.end = at;
        part.text = "*";
        return part;
    }

    /** "SL" that is not followed by "st" is more likely "SC". */
    private static boolean loneSlip(String text, Matcher word) {
        return word.group().equals("SL") && !text.substring(word.end()).matches("(?is)\\s*-?st.*");
    }

    /** The pattern word that looks most like this one, or null if none or several do. */
    static String nearest(String word) {
        double limit = word.length() < 4 ? 0.85 : 1.25;
        String best = null;
        double least = limit + 0.01;
        boolean tie = false;
        for (String candidate : WORDS) {
            if (Math.abs(candidate.length() - word.length()) > 1 || candidate.length() < 2) {
                continue;
            }
            // Stitches turn up in rows far more often than "the" or "to".
            double distance = distance(word, candidate) + (FILLER.contains(candidate) ? 0.45 : 0);
            if (Math.abs(distance - least) < 0.05) {
                tie = true;
            } else if (distance < least) {
                least = distance;
                best = candidate;
                tie = false;
            }
        }
        return tie ? null : best;
    }

    private static double distance(String a, String b) {
        double[] row = new double[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            row[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            double corner = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                double swap = corner + cost(a.charAt(i - 1), b.charAt(j - 1));
                corner = row[j];
                row[j] = Math.min(swap, Math.min(row[j], row[j - 1]) + 1);
            }
        }
        return row[b.length()];
    }

    private static double cost(char a, char b) {
        if (a == b) {
            return 0;
        }
        for (String pair : ALIKE) {
            if (pair.indexOf(a) >= 0 && pair.indexOf(b) >= 0) {
                return LOOKS_ALIKE;
            }
        }
        return 1;
    }
}
