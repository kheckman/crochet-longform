package com.kheckman.crochetlongform.core;

import com.kheckman.crochetlongform.core.Entry.Kind;
import com.kheckman.crochetlongform.core.Token.Type;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns the shorthand of one instruction line into sentences. */
final class RowParser {
    private final Glossary glossary;
    private final Options options;
    private final Translation result;
    private final Map<String, Issue> issues;
    private final String line;
    private final List<Token> tokens;
    private final IntUnaryOperator pick;
    /** Position of the next token to read. */
    private int at;
    /** The name of a picture that waits for the step after it, and where that step will be. */
    private String label;
    private List<Piece> labelled;
    private int labelAt;

    RowParser(String line, List<Token> tokens, Glossary glossary, Options options, Translation result,
            Map<String, Issue> issues, IntUnaryOperator pick) {
        this.pick = pick;
        this.line = line;
        this.tokens = tidy(line, tokens);
        this.glossary = glossary;
        this.options = options;
        this.result = result;
        this.issues = issues;
    }

    /** Smooths over spellings that say the same thing in another way. */
    private static List<Token> tidy(String line, List<Token> tokens) {
        boolean capitals = line.matches("[^a-z]*[A-Z]{2}[^a-z]*");
        int stars = 0;
        for (int i = 0; i < tokens.size(); i++) {
            Token t = tokens.get(i);
            Token next = i + 1 < tokens.size() ? tokens.get(i + 1) : null;
            if (capitals && t.type == Type.WORD && t.text.length() > 1) {
                tokens.set(i, new Token(t.type, t.text.toLowerCase(), t.start, t.end));
            }
            if (t.is("each") && next != null && next.isAny("around", "across")) {
                // "inc in each around"
                tokens.add(i + 1, new Token(Type.WORD, "st", t.end, t.end));
            }
            if (t.type == Type.STAR) {
                Token before = i > 0 ? tokens.get(i - 1) : null;
                Token after = i + 2 < tokens.size() ? tokens.get(i + 2) : null;
                boolean times = stars % 2 == 0 && before != null && (before.type == Type.WORD || before.type == Type.CLOSE)
                        && next != null && next.type == Type.NUMBER
                        && (after == null || after.type == Type.SEPARATOR || after.type == Type.OPEN || after.type == Type.CLOSE);
                if (times) {
                    // "[sc, inc] * 6" is "[sc, inc] x 6".
                    tokens.set(i, new Token(Type.TIMES, "x", t.start, t.end));
                } else {
                    stars++;
                }
            }
        }
        return tokens;
    }

    /** The line as one paragraph, for instructions outside the rows. */
    String sentences() {
        String count = takeCount();
        String text = Piece.sentences(sequence(tokens.size()));
        return count == null ? text : (text + " (" + count + ")").trim();
    }

    /** A row that has been read but not yet laid out. */
    static final class Draft {
        private final String label;
        private final List<Piece> pieces;
        private final String count;

        private Draft(String label, List<Piece> pieces, String count) {
            this.label = label;
            this.pieces = pieces;
            this.count = count;
        }

        /** Adds what the designer says about the stitch count. */
        void note(String text) {
            pieces.add(Piece.sentenceBreak());
            pieces.add(Piece.phrase(text));
        }

        boolean isLong() {
            return Piece.isLong(pieces);
        }

        /** Lays out the row. {@code counts} is set for every row of a pattern that has long ones, so they all match. */
        Translation.Line line(boolean counts) {
            int expected = 0;
            Matcher number = Pattern.compile("\\d{1,6}").matcher(count);
            while (number.find()) {
                expected += Integer.parseInt(number.group());
            }
            boolean sizes = count.contains("(");
            return new Translation.Line(Translation.LineType.ROW, label,
                    Piece.steps(pieces, counts, sizes || expected == 0 ? -2 : expected), tie(count));
        }
    }

    Draft row(String label) {
        String count = takeCount();
        List<Piece> pieces = sequence(tokens.size());
        return new Draft(label, pieces, count == null ? "" : Marks.strip(count));
    }

    /** Keeps each number on the same line as what it counts. */
    private static String tie(String text) {
        return text.replaceAll("(\\d) (?=[a-z])", "$1\u00A0").replaceAll("(single|double|treble|bobble|puff|popcorn|slip) (?=[a-z])", "$1\u00A0");
    }

    // ---- Stitch count at the end of a row ----------------------------------------

    /** Removes a final "(24)", "- 24 sts" or ". 24 sc" and returns "24 stitches". */
    private String takeCount() {
        int end = tokens.size();
        while (end > 0 && isSeparator(end - 1)) {
            end--;
        }
        if (end == 0) {
            return null;
        }
        int from;
        int to = end;
        if (type(end - 1) == Type.CLOSE) {
            from = matching(end - 1);
            if (from < 0) {
                return null;
            }
            from++;
            to--;
            boolean afterStar = from >= 2 && isRepeatWord(from - 2);
            if (afterStar || !isCount(from, to)) {
                return null;
            }
            String text = countText(from, to);
            cut(from - 1);
            return text;
        }
        for (from = end - 1; from > 0; from--) {
            Token before = tokens.get(from - 1);
            boolean dash = before.type == Type.SYMBOL && (before.text.equals("-") || before.text.equals("="));
            if ((dash || before.type == Type.SEPARATOR && !before.text.equals(",")) && type(from) == Type.NUMBER) {
                boolean named = dash || to - from >= 2 || tokens.get(from).sizes != null;
                if (!named || !isCount(from, to)) {
                    return null;
                }
                String text = countText(from, to);
                cut(from - 1);
                int title = tokens.size() - 1;
                while (title >= 0 && tokens.get(title).isAny("total", "stitch", "stitches", "st", "sts", "count")) {
                    title--;
                }
                if (title < tokens.size() - 1 && tokens.get(tokens.size() - 1).isAny("count", "total", "stitches", "sts")
                        && (title < 0 || type(title) == Type.SEPARATOR)) {
                    // "Total stitch count = 24"
                    tokens.subList(title + 1, tokens.size()).clear();
                }
                return text;
            }
            if (type(from) != Type.NUMBER && type(from) != Type.WORD) {
                return null;
            }
        }
        return null;
    }

    private boolean isRepeatWord(int index) {
        return tokens.get(index).isAny("rep", "repeat");
    }

    /** Only numbers and things that can be counted: "24", "24 sts", "24 sc, 2 ch-sps", "24 sts total". */
    private boolean isCount(int from, int to) {
        if (from >= to || type(from) != Type.NUMBER) {
            return false;
        }
        int numbers = 0;
        int words = 0;
        for (int i = from; i < to; i++) {
            Token t = tokens.get(i);
            if (t.type == Type.NUMBER) {
                numbers++;
            } else if (t.type == Type.WORD) {
                words++;
                Entry e = glossary.find(t.text);
                boolean thing = e != null && e.kind != Kind.SKIP && e.kind != Kind.CHAIN;
                if (!thing && !t.isAny("stitch", "stitches", "total", "made", "and", "in", "loops", "ch", "spaces", "stitches")) {
                    return false;
                }
                if (t.is("in") && !tokens.get(i + 1 < to ? i + 1 : i).is("total")) {
                    return false;
                }
            } else if (t.type != Type.SEPARATOR) {
                return false;
            }
        }
        return words > 0 || numbers == 1 || sizeList(from, to);
    }

    private String countText(int from, int to) {
        StringBuilder out = new StringBuilder();
        if (sizeList(from, to) && to - from > 1) {
            String[] sizes = new String[(to - from + 1) / 2];
            for (int i = 0; i < sizes.length; i++) {
                sizes[i] = tokens.get(from + 2 * i).text;
            }
            out.append(sized(sizes)).append(" stitches");
        } else {
            for (int i = from; i < to; i++) {
                if (type(i) == Type.SEPARATOR) {
                    continue;
                }
                // "38 MB 117 Sc" and "39, MB" both turn up in real patterns.
                out.append(out.length() == 0 ? "" : type(i) == Type.NUMBER ? ", " : " ").append(counted(i, from));
            }
            if (to - from == 1) {
                out.append(number(from).equals("1") ? " stitch" : " stitches");
            }
        }
        return out.toString();
    }

    /** "6 MB" is "6 bobble stitches". */
    private String counted(int index, int from) {
        String text = inlineText(index, index + 1);
        int before = index - 1;
        while (before > from && type(before) == Type.SEPARATOR) {
            before--;
        }
        boolean many = index > from && type(before) == Type.NUMBER && !number(before).equals("1");
        return many && text.endsWith(" stitch") && !text.equals("slip stitch") ? text + "es" : text;
    }

    private void cut(int size) {
        int end = size;
        while (end > 0 && type(end - 1) == Type.SYMBOL && tokens.get(end - 1).text.matches("[-=]")) {
            end--;
        }
        tokens.subList(end, tokens.size()).clear();
    }

    // ---- Sequences ---------------------------------------------------------------

    private List<Piece> sequence(int end) {
        List<Piece> out = new ArrayList<>();
        while (at < end) {
            int before = at;
            named(out);
            Token t = tokens.get(at);
            switch (t.type) {
                case SEPARATOR:
                    at++;
                    if (!t.text.equals(",") && !t.text.equals(":")) {
                        out.add(Piece.sentenceBreak());
                    }
                    break;
                case STAR:
                    star(out, end);
                    break;
                case DOUBLE_STAR:
                    at++;
                    out.add(Piece.note("(this point is marked **)"));
                    break;
                case OPEN:
                    group(out, end, null);
                    break;
                case CLOSE:
                    at++;
                    structure(out, t.text, "There is a closing bracket without an opening one.");
                    break;
                case SYMBOL:
                    if (isDash(at)) {
                        at++;
                        break;
                    }
                    clause(out, end);
                    break;
                default:
                    clause(out, end);
                    break;
            }
            if (at == before) {
                throw new IllegalStateException("No progress at " + t.text + " in " + line);
            }
        }
        named(out);
        return Piece.compress(out);
    }

    private List<Piece> sequence(int from, int end) {
        int back = at;
        at = from;
        List<Piece> out = sequence(end);
        at = back;
        return out;
    }

    private void star(List<Piece> out, int end) {
        int open = at;
        int close = -1;
        for (int i = open + 1, depth = 0; i < end && close < 0; i++) {
            depth += type(i) == Type.OPEN ? 1 : type(i) == Type.CLOSE ? -1 : 0;
            if (depth < 0) {
                break;
            }
            close = type(i) == Type.STAR ? i : -1;
        }
        if (close < 0) {
            at++;
            structure(out, "*", "This * marks the start of a repeat, but there is no \u201Crepeat from *\u201D after it.");
            return;
        }
        int bodyEnd = close;
        boolean from = close - 1 > open && tokens.get(close - 1).isAny("from", "between");
        // "repeat * to * 6 times" leaves out "from".
        boolean bare = !from && close - 1 > open + 1 && isRepeatWord(close - 1);
        if (from || bare) {
            int rep = bare ? close - 1 : close - 2;
            if (rep <= open || !isRepeatWord(rep)) {
                at++;
                structure(out, "*", "The repeat after this * could not be read.");
                return;
            }
            useAt(rep);
            bodyEnd = rep;
            at = close + 1;
            skipEndOfRange(end);
        } else {
            at = close + 1;
            skipSeparators(end);
            if (at < end && isRepeatWord(at)) {
                useAt(at);
                at++;
                if (at < end && tokens.get(at).isAny("from", "between")) {
                    at++;
                    if (at < end && type(at) == Type.STAR) {
                        at++;
                        skipEndOfRange(end);
                    }
                } else if (at + 2 < end && type(at) == Type.STAR && tokens.get(at + 1).is("to") && type(at + 2) == Type.STAR) {
                    at += 3;
                }
            }
        }
        List<Piece> body = sequence(open + 1, bodyEnd);
        String times = times(end);
        out.add(Piece.repeat(body, times));
    }

    /** Skips the end of "from * to *", "from * to **" and "between *s". */
    private void skipEndOfRange(int end) {
        if (at + 1 < end && tokens.get(at).isAny("to", "and")
                && (type(at + 1) == Type.STAR || type(at + 1) == Type.DOUBLE_STAR)) {
            at += 2;
        } else if (at < end && tokens.get(at).is("s")) {
            at++;
        }
    }

    /** Reads how often to repeat: "around", "6 times", "x 6", "to last 2 sts". Empty if not stated. */
    private String times(int end) {
        int back = at;
        while (at < end && tokens.get(at).text.equals(",")) {
            at++;
        }
        if (at < end && isRepeatWord(at)) {
            at++;
        }
        if (at >= end) {
            return "";
        }
        if (type(at) == Type.TIMES && at + 1 < end && type(at + 1) == Type.NUMBER) {
            at += 2;
            return timesText(at - 1);
        }
        if (type(at) == Type.NUMBER && at + 1 < end) {
            int count = at;
            boolean more = tokens.get(at + 1).is("more");
            int word = at + (more ? 2 : 1);
            if (word < end && (tokens.get(word).isAny("times", "time") || type(word) == Type.TIMES)) {
                at = word + 1;
                skipTotal(end);
                return sized(count) + (more ? " more" : "") + (number(count).equals("1") ? " time" : " times");
            }
        }
        if (type(at) == Type.NUMBER && at == back && (at + 1 >= end || type(at + 1) == Type.SEPARATOR)) {
            // "*sc 2, inc* 6"
            return timesText(at++);
        }
        if (tokens.get(at).isAny("once", "twice")) {
            String text = tokens.get(at++).text.toLowerCase();
            if (at < end && tokens.get(at).is("more")) {
                at++;
                text += " more";
            }
            return text;
        }
        if (tokens.get(at).isAny("around", "across", "to", "until", "till", "along", "in", "for", "ending", "end", "all")) {
            int from = at;
            while (at < end && type(at) != Type.SEPARATOR && type(at) != Type.OPEN && type(at) != Type.STAR) {
                at++;
            }
            return Wording.polish(inlineText(from, at));
        }
        at = back;
        return "";
    }

    private String timesText(int number) {
        return sized(number) + (number(number).equals("1") ? " time" : " times");
    }

    private void skipTotal(int end) {
        if (at < end && tokens.get(at).is("total")) {
            at++;
        } else if (at + 1 < end && tokens.get(at).is("in") && tokens.get(at + 1).is("total")) {
            at += 2;
        }
    }

    // ---- Brackets ----------------------------------------------------------------

    /** Works out which of the meanings of brackets applies. {@code place} is set after "in next st, (". */
    private void group(List<Piece> out, int end, Place place) {
        int open = at;
        int close = closing(open);
        if (close < 0 || close >= end) {
            at++;
            structure(out, tokens.get(open).text, "This bracket is never closed.");
            return;
        }
        if (place == null && isPicture(open, close)) {
            at = close + 1;
            String name = "(" + line.substring(tokens.get(open).start + 1, tokens.get(close).end - 1).trim() + ")";
            boolean first = open == 0 || isSeparator(open - 1);
            if (first && startsAction(at, end)) {
                // "(A) Sc in next st, (B) ch 2" names what comes after it.
                label = name;
                labelled = out;
                labelAt = out.size();
            } else {
                out.add(Piece.note(name));
            }
            return;
        }
        boolean stitches = false;
        boolean numbers = true;
        for (int i = open + 1; i < close; i++) {
            stitches |= isActionAt(i);
            numbers &= type(i) == Type.NUMBER || type(i) == Type.SEPARATOR;
        }
        String original = line.substring(tokens.get(open).start, tokens.get(close).end);
        at = close + 1;

        if (place == null && bracketRepeat(out, open, close, end)) {
            return;
        }

        // "(sc) x 3" is just 3 single crochet.
        if (place == null && close == open + 2 && type(open + 1) == Type.WORD && single(out, open + 1, end)) {
            return;
        }
        boolean note = isNote(open + 1, close);
        if (stitches && !note) {
            if (place == null && at < end && tokens.get(at).isAny("in", "into", "all")) {
                int back = at;
                if (tokens.get(at).is("all")) {
                    at++;
                }
                place = at < end && tokens.get(at).isAny("in", "into") ? place(end) : null;
                if (place == null) {
                    at = back;
                }
            }
            if (place != null) {
                List<Piece> body = sequence(open + 1, close);
                out.add(Piece.phrase("work (" + bare(open + 1, close, body) + ") " + place.text(this, false)));
                return;
            }
            String times = times(end);
            if (!times.isEmpty()) {
                // "(dc, ch 1) 3 times in next sp"
                Place shared = at < end && tokens.get(at).isAny("in", "into") ? place(end) : null;
                if (shared != null) {
                    out.add(Piece.phrase("work (" + bare(open + 1, close, sequence(open + 1, close)) + ") " + times
                            + ", all " + shared.text(this, false)));
                    return;
                }
                repeat(out, sequence(open + 1, close), times);
                return;
            }
            if (place == null && tokens.get(open + 1).is("in") && open > 0 && !isSeparator(open - 1) && known(open + 1, close)) {
                // "chain 30 (in 4th chain from hook dc) dc in every chain"
                out.addAll(sequence(open + 1, close));
                return;
            }
            if (close == open + 2 && at >= end && open > 1 && isRepeatWord(0) && known(open + 1, close)) {
                // "Repeat row 7. (Hdc)" only says which stitch that row has.
                out.add(Piece.note("(" + inlineText(open + 1, close) + ")"));
                return;
            }
            if (open + 2 < close && tokens.get(open + 1).isAny("the", "after", "before", "when", "if", "because") && type(close - 1) != Type.NUMBER) {
                // "Sk the 1st st (the st attached to the ch)" only points it out.
                out.add(Piece.note("(" + inlineText(open + 1, close) + ")"));
                return;
            }
            String key = "group:" + original.toLowerCase();
            if (options.decisions.containsKey(key) || !known(open + 1, close)) {
                sequence(open + 1, close);
            }
            decide(out, key, original, "It is not clear what these brackets mean. "
                    + "There is no repeat count or stitch placement next to them.");
            return;
        }
        if (numbers && close > open + 1) {
            if (close == open + 2 && hasWords(out) && isRunningCount(at)) {
                String count = number(open + 1);
                out.add(Piece.note("(" + count + (count.equals("1") ? " stitch)" : " stitches)")));
                return;
            }
            String key = "group:" + original;
            decide(out, key, original, "This number in brackets is not at the end of the row, "
                    + "so it might be a stitch count, a size or a note.");
            return;
        }
        String text = inlineText(open + 1, close);
        if (!text.isEmpty()) {
            out.add(Piece.note("(" + Wording.polish(text) + ")"));
        }
    }

    /** "(b)" is the name of a picture, unless the pattern says what "b" means. */
    private boolean isPicture(int open, int close) {
        if (!Labels.isBare(line.substring(tokens.get(open).start, tokens.get(close).end))) {
            return false;
        }
        for (int i = open + 1; i < close; i++) {
            Entry e = type(i) == Type.WORD && tokens.get(i).text.length() == 1 ? glossary.find(tokens.get(i).text) : null;
            if (e != null && e.source != Entry.Source.BUILT_IN) {
                return false;
            }
        }
        return true;
    }

    /** Puts the name of a picture in front of the step it stood before. */
    private void named(List<Piece> out) {
        if (label != null && labelled == out && out.size() > labelAt) {
            Piece step = out.get(labelAt);
            if (step.type == Piece.Type.PHRASE) {
                out.set(labelAt, Piece.phrase(label + " " + Piece.capital(step.text)));
            } else {
                out.add(labelAt, Piece.note(label));
            }
            label = null;
        }
    }

    /** "[sc, skip next st.] Repeat [ ] for entire row", with empty brackets standing for the full ones. */
    private boolean bracketRepeat(List<Piece> out, int open, int close, int end) {
        int back = at;
        skipSeparators(end);
        boolean empty = at + 2 < end && isRepeatWord(at) && type(at + 1) == Type.OPEN && type(at + 2) == Type.CLOSE;
        if (!empty) {
            at = back;
            return false;
        }
        at += 3;
        String times = times(end);
        repeat(out, sequence(open + 1, close), times);
        return true;
    }

    /** Reads "(sc) x 3" and "(MB) 3" after the bracket. Returns false, without moving, if that is not what follows. */
    private boolean single(List<Piece> out, int word, int end) {
        Entry e = entryAt(word);
        if (e == null || e.kind == Kind.CHAIN || e.kind == Kind.SKIP || e.kind == Kind.LOOP
                || e.kind == Kind.PLAIN && e.source == Entry.Source.BUILT_IN) {
            return false;
        }
        int back = at;
        while (at < end && tokens.get(at).text.equals(",")) {
            at++;
        }
        String count = null;
        if (at + 1 < end && type(at) == Type.TIMES && type(at + 1) == Type.NUMBER) {
            count = sized(at + 1);
            at += 2;
        } else if (at < end && type(at) == Type.NUMBER && at == back && !startsAction(at, end)) {
            boolean times = isTimes(at, end) && !tokens.get(at + 1).is("more");
            if (times || at + 1 >= end || type(at + 1) == Type.SEPARATOR || type(at + 1) == Type.OPEN) {
                count = sized(at);
                at += times ? 2 : 1;
            }
        }
        if (count == null || at < end && tokens.get(at).isAny("in", "into")) {
            at = back;
            return false;
        }
        useAt(word);
        // A meaning the app does not recognize as a stitch must be one, since it is counted like one.
        Entry stitch = e.kind == Kind.PLAIN ? new Entry(e.key, e.text, Kind.NOUN, e.source) : e;
        out.add(counted(stitch, count, stitch(stitch, "", null, -1, count, null, "")));
        return true;
    }

    /** True if only finishing steps follow, as in "sc 8 (9), ch 1 and turn". */
    private boolean isRunningCount(int from) {
        for (int i = from; i < tokens.size(); i++) {
            Entry e = entryAt(i);
            boolean finishing = e != null && (e.kind == Kind.CHAIN || e.text.equals("slip stitch"));
            if (type(i) == Type.CLOSE && matching(i) < from || isActionAt(i) && !finishing
                    || tokens.get(i).isAny("inc", "dec")) {
                return false;
            }
        }
        return true;
    }

    private boolean known(int from, int to) {
        for (int i = from; i < to; i++) {
            if (type(i) == Type.WORD && !tokens.get(i).text.matches("(?i)\\d+(st|nd|rd|th)") && glossary.find(tokens.get(i).text) == null && !BuiltIn.isEnglish(tokens.get(i).text)) {
                return false;
            }
        }
        return true;
    }

    /** Remarks such as "counts as first dc" mention stitches without asking for them. */
    private boolean isNote(int from, int to) {
        for (int i = from; i < to; i++) {
            if (tokens.get(i).isAny("counts", "count", "counted", "not", "is", "are", "optional", "made", "if", "see",
                    "note", "should", "will", "you", "called", "instead", "means", "here", "now", "aka", "reverse", "created", "formed")) {
                return true;
            }
        }
        return false;
    }

    /** Stitches worked into one place read best as a plain list: "2 double crochet, chain 2". */
    private String bare(int from, int to, List<Piece> fallback) {
        List<String> parts = new ArrayList<>();
        int i = from;
        while (i < to) {
            if (type(i) == Type.SEPARATOR || tokens.get(i).isAny("and", "then")) {
                i++;
                continue;
            }
            int number = -1;
            if (type(i) == Type.NUMBER) {
                number = i++;
            }
            Entry e = i < to ? entryAt(i) : null;
            if (e == null || !(e.kind == Kind.STITCH || e.kind == Kind.NOUN || e.kind == Kind.POST || e.kind == Kind.CHAIN)) {
                return Piece.inline(fallback);
            }
            String name = useAt(i++).text;
            if (number < 0 && i < to && type(i) == Type.NUMBER) {
                number = i++;
            }
            String count = number < 0 ? "1" : sized(number);
            if (e.kind == Kind.CHAIN) {
                parts.add(name + " " + count);
            } else {
                parts.add(count + " " + (e.kind == Kind.NOUN && !count.equals("1") ? Wording.plural(name) : name));
            }
            if (i < to && type(i) != Type.SEPARATOR && !tokens.get(i).isAny("and", "then")) {
                return Piece.inline(fallback);
            }
        }
        return String.join(", ", parts);
    }

    private static void repeat(List<Piece> out, List<Piece> body, String times) {
        out.add(Piece.repeat(body, times));
    }

    // ---- Single instructions -----------------------------------------------------

    private void clause(List<Piece> out, int end) {
        if (tokens.get(at).isAny("and", "then") && at + 1 < end) {
            at++;
            if (type(at) != Type.WORD && type(at) != Type.NUMBER) {
                return;
            }
        }
        if (tokens.get(at).isAny("work", "make") && at + 1 < end
                && (type(at + 1) == Type.OPEN || startsAction(at + 1, end))) {
            at++;
            if (type(at) == Type.OPEN) {
                return;
            }
        }
        if (tokens.get(at).isAny("mr", "magic ring", "magic circle", "magic loop") && at + 1 < end && type(at + 1) == Type.NUMBER
                && (at + 2 >= end || type(at + 2) == Type.SEPARATOR)) {
            // "Magic ring 6"
            String ring = inlineText(at, at + 1);
            String count = sized(at + 1);
            at += 2;
            out.add(Piece.phrase("make a " + ring + " and work " + count + (count.equals("1") ? " stitch" : " stitches") + " into it"));
            return;
        }
        // "6 x (sc, inc)"
        if (type(at) == Type.NUMBER && at + 2 < end && type(at + 1) == Type.TIMES && type(at + 2) == Type.OPEN) {
            int close = closing(at + 2);
            if (close > 0 && close < end) {
                String times = timesText(at);
                List<Piece> body = sequence(at + 3, close);
                at = close + 1;
                repeat(out, body, times);
                return;
            }
        }
        if (at + 2 < end && at > 0 && tokens.get(at).is("making") && tokens.get(at - 1).text.equals(",") && type(at + 1) == Type.NUMBER && !out.isEmpty()) {
            // "Sc around, making 3 sc in each corner" is one step.
            int from = at;
            while (at < end && type(at) != Type.SEPARATOR && type(at) != Type.STAR && type(at) != Type.OPEN && type(at) != Type.CLOSE) {
                at++;
            }
            out.add(Piece.note("while " + inlineText(from, at)));
            return;
        }
        if (at + 2 < end && (tokens.get(at).is("for") && tokens.get(at + 1).isAny("size", "sizes")
                || tokens.get(at).is("size") && Sizes.isName(tokens.get(at + 1).text)
                || tokens.get(at).is("note") && tokens.get(at + 1).text.equals(":")
                || tokens.get(at).is("by") && at > 0 && type(at - 1) == Type.SEPARATOR && !tokens.get(at - 1).text.equals(","))) {
            // "For sizes XXS, L and XXL work one more dc" is a condition, and "By working in the side, it gets
            // neater" a remark, so each stays in one piece.
            int from = at;
            while (at < end && !tokens.get(at).text.matches("[.;]")) {
                at++;
            }
            out.add(Piece.phrase(inlineText(from, at)));
            return;
        }
        boolean fresh = at == 0 || tokens.get(at - 1).text.matches("[.;:]");
        if (fresh && at + 2 < end && tokens.get(at).isAny("when", "once") && tokens.get(at + 1).is("you") && condition(out, end)) {
            return;
        }
        if (fresh && at + 2 < end && (tokens.get(at).is("take") && tokens.get(at + 1).is("care")
                || Piece.REASON.matcher(tokens.get(at).text + " " + tokens.get(at + 1).text).matches())) {
            // Advice mentions stitches without asking for them.
            int from = at;
            while (at < end && !tokens.get(at).text.matches("[.;]") && type(at) != Type.STAR) {
                at++;
            }
            out.add(Piece.phrase(inlineText(from, at)));
            return;
        }
        if (at + 2 < end && at > 0 && (tokens.get(at - 1).text.equals(",") || type(at - 1) == Type.CLOSE) && !out.isEmpty() && (tokens.get(at).is("at") && tokens.get(at + 1).is("the")
                || tokens.get(at).is("leaving") && tokens.get(at + 1).isAny("a", "an"))) {
            // "Sl st into the seam, at the neckline" and "Tie off, leaving a tail" are one step.
            int from = at;
            while (at < end && type(at) != Type.SEPARATOR && type(at) != Type.STAR && type(at) != Type.OPEN && type(at) != Type.CLOSE) {
                at++;
            }
            out.add(Piece.note(inlineText(from, at)));
            return;
        }
        if (tokens.get(at).isAny("in", "into") && placeFirst(out, end)) {
            return;
        }
        if (isRepeatWord(at) && at + 2 < end && tokens.get(at + 1).is("from") && type(at + 2) == Type.STAR) {
            at += 3;
            skipEndOfRange(end);
            String times = times(end);
            structure(out, "rep from *", "There is no * before this to repeat from.", "repeat from * " + times);
            return;
        }
        if (sharedPlace(out, end)) {
            return;
        }
        String loop = takeLoop(end, true);
        if (startsAction(at, end)) {
            int first = at;
            Entry stitch = entryAt(type(first) == Type.NUMBER ? first + 1 : first);
            String text = action(end, null, loop);
            // "5 sc" and "sc 5", with no place, loop or repeat, can be written as a plain count.
            boolean bare = at - first <= 2 && loop == null && stitch != null && !text.contains(",")
                    && (stitch.kind == Kind.STITCH || stitch.kind == Kind.NOUN);
            if (bare && at - first == 1 && stitch.kind == Kind.STITCH && at < end && type(at) == Type.NUMBER && isTimes(at, end) && ring() == null) {
                // "hdc 38 times"
                String many = sized(at);
                times(end);
                out.add(counted(stitch, many, stitch.text + " in each of the next " + many + " stitches"));
                return;
            }
            text += alsoEach(end);
            String again = repeated(end);
            String count = !bare || !again.isEmpty() ? null : at - first == 1 ? "1"
                    : type(first) == Type.NUMBER ? sized(first) : type(at - 1) == Type.NUMBER ? sized(at - 1) : null;
            if (count != null && type(first) == Type.NUMBER && increases(first, count, end)) {
                out.add(Piece.phrase("work " + count + " " + stitch.text + " in the next stitch"));
                return;
            }
            if (at - first <= 3 && stitch != null && stitch.kind == Kind.STITCH && at < end && tokens.get(at).is("until")) {
                // "Ss 2 stitches until you reach a corner"
                int from = at;
                while (at < end && type(at) != Type.SEPARATOR && type(at) != Type.STAR && type(at) != Type.OPEN && type(at) != Type.CLOSE) {
                    at++;
                }
                out.add(Piece.phrase(text + again + " " + inlineText(from, at)));
                return;
            }
            out.add(count == null ? Piece.phrase(text + again) : counted(stitch, count, text));
            return;
        }
        text(out, end, loop);
    }

    /** Reads the end of "hdc into the side of each row, and each stitch". */
    private String alsoEach(int end) {
        int i = at < end && tokens.get(at).text.equals(",") ? at + 1 : at;
        if (i + 2 < end && at > 1 && type(at - 1) == Type.WORD && tokens.get(at - 2).is("each") && tokens.get(i).is("and")
                && tokens.get(i + 1).is("each") && type(i + 2) == Type.WORD && (i + 3 >= end || type(i + 3) == Type.SEPARATOR)) {
            at = i + 3;
            return " and " + inlineText(i + 1, at);
        }
        return "";
    }

    /** "When you get back to the start, sl st to join" is one step. Returns false, without moving, if it is not that. */
    private boolean condition(List<Piece> out, int end) {
        int comma = at;
        while (comma < end && type(comma) == Type.WORD) {
            comma++;
        }
        if (comma + 1 >= end || !tokens.get(comma).text.equals(",") || !startsAction(comma + 1, end)
                && !tokens.get(comma + 1).isAny("slip", "chain", "turn", "join", "fasten", "tie", "cut")) {
            return false;
        }
        String when = inlineText(at, comma);
        at = comma + 1;
        List<Piece> then = new ArrayList<>();
        clause(then, end);
        if (!then.isEmpty() && then.get(0).type == Piece.Type.PHRASE) {
            String text = then.get(0).text;
            then.set(0, Piece.phrase(when + ", " + text.substring(0, 1).toLowerCase() + text.substring(1)));
        } else {
            then.add(0, Piece.phrase(when));
        }
        out.addAll(then);
        return true;
    }

    /** "1 sc, 1 hdc, and 1 dc in next st" puts them all in the same stitch. */
    private boolean sharedPlace(List<Piece> out, int end) {
        int i = at;
        int stitches = 0;
        boolean and = false;
        while (i + 1 < end && type(i) == Type.NUMBER && (isKind(i + 1, Kind.STITCH) || isKind(i + 1, Kind.NOUN))
                && !tokens.get(i + 1).isAny("st", "sts")) {
            stitches++;
            i += 2;
            boolean more = false;
            while (i < end && (tokens.get(i).text.equals(",") || tokens.get(i).is("and"))) {
                and |= tokens.get(i).is("and");
                more = true;
                i++;
            }
            if (!more) {
                break;
            }
        }
        if (stitches < 2 || !and || i >= end || !tokens.get(i).isAny("in", "into") || type(i - 1) == Type.SEPARATOR) {
            return false;
        }
        int from = at;
        int to = i;
        at = i;
        Place place = place(end);
        if (place == null || place.isMany() || place.each || place.loop != null) {
            at = from;
            return false;
        }
        out.add(Piece.phrase("work (" + bare(from, to, new ArrayList<>()) + ") " + place.text(this, false)));
        return true;
    }

    /** "*2 dc, dc in next st*" can mean an increase. Asks, and returns true if it does. */
    private boolean increases(int first, String count, int end) {
        String name = tokens.get(first + 1).text;
        if (!count.matches("[2-5]") || ring() != null || !(placed(first + 3, name, end) && type(first + 2) == Type.SEPARATOR
                || first > 1 && type(first - 1) == Type.SEPARATOR && placed(start(first - 1), name, first - 1))) {
            return false;
        }
        String key = "increase:" + count + " " + name.toLowerCase();
        String answer = options.decisions.get(key);
        if (answer == null) {
            issue(new Issue(key, count + " " + name, line, "This could mean " + count + " stitches in the same stitch (an increase), or one in each of the next "
                    + count + ".", false)
                    .answer("All " + count + " in the same stitch", Issue.ALL_EACH)
                    .answer("One in each of the next " + count, Issue.ONE_EACH));
        }
        return Issue.ALL_EACH.equals(answer);
    }

    /** True if {@code name} at {@code from} says where it goes: "dc in next st". */
    private boolean placed(int from, String name, int end) {
        return from >= 0 && from + 2 < end && tokens.get(from).is(name) && tokens.get(from + 1).isAny("in", "into")
                && (tokens.get(from + 2).isAny("next", "each") || tokens.get(from + 2).is("the") && from + 3 < end
                && tokens.get(from + 3).is("next"));
    }

    /** True if the instruction that ends at {@code at} has a chain next to it that is not for turning or for a gap. */
    private boolean besideChain() {
        int last = tokens.size();
        if (at < last && type(at) == Type.SEPARATOR) {
            int after = chainEnd(at + 1);
            if (after > 0 && after < last && type(after) != Type.CLOSE && !(type(after) == Type.SEPARATOR
                    && (after + 1 >= last || tokens.get(after + 1).isAny("turn", "sk", "skip", "miss")))) {
                return true;
            }
        }
        int from = start(at);
        int before = from > 1 && type(from - 1) == Type.SEPARATOR ? start(from - 1) : -1;
        return before > 1 && chainEnd(before) == from - 1 && type(before - 1) == Type.SEPARATOR && !tokens.get(before - 2).is("turn");
    }

    /** Where "ch 2", "2 ch" or "ch" at {@code from} ends, or -1. */
    private int chainEnd(int from) {
        int i = from;
        if (i < tokens.size() && tokens.get(i).text.toLowerCase().matches("ch-?\\d+")) {
            return i + 1;
        }
        if (i < tokens.size() && type(i) == Type.NUMBER) {
            i++;
        }
        if (i >= tokens.size() || !tokens.get(i).isAny("ch", "chain")) {
            return -1;
        }
        i++;
        return i == from + 1 && i < tokens.size() && type(i) == Type.NUMBER ? i + 1 : i;
    }

    /** Where the instruction that ends before {@code end} starts. */
    private int start(int end) {
        int from = end;
        while (from > 0 && type(from - 1) != Type.SEPARATOR && type(from - 1) != Type.STAR && type(from - 1) != Type.OPEN) {
            from--;
        }
        return from;
    }

    private static Piece counted(Entry stitch, String count, String text) {
        boolean many = !count.equals("1") && (stitch.kind == Kind.NOUN || stitch.text.endsWith("stitch"));
        return Piece.counted(text, tie(count + " " + (many ? Wording.plural(stitch.text) : stitch.text)));
    }

    /** Reads "twice", "3 times" or "x 3" straight after an instruction. */
    private String repeated(int end) {
        if (at < end && (tokens.get(at).isAny("once", "twice") || type(at) == Type.TIMES
                || type(at) == Type.NUMBER && isTimes(at, end))) {
            String times = times(end);
            return times.isEmpty() ? "" : " (" + times + ")";
        }
        return "";
    }

    /** "In next st, work 2 sc" and "in corner sp (2 dc, ch 2, 2 dc)". */
    private boolean placeFirst(List<Piece> out, int end) {
        int back = at;
        String loop = takeLoop(end, true);
        if (loop != null) {
            while (at < end && tokens.get(at).text.equals(",")) {
                at++;
            }
            if (startsAction(at, end)) {
                out.add(Piece.phrase(action(end, null, loop)));
                return true;
            }
            at = back;
            return false;
        }
        Place place = place(end);
        if (place != null) {
            while (at < end && (tokens.get(at).text.matches("[,:]") || tokens.get(at).isAny("work", "make"))) {
                at++;
            }
            if (at < end && type(at) == Type.OPEN) {
                group(out, end, place);
                return true;
            }
            if (startsAction(at, end) && !isKind(at, Kind.CHAIN) && !isKind(at, Kind.SKIP)) {
                out.add(Piece.phrase(action(end, place, null)));
                // "In the next ch, make 2 dc in the same ch" names the place twice.
                int after = at;
                Place again = at < end && tokens.get(at).isAny("in", "into") ? place(end) : null;
                if (again == null || !again.adjective.equals("same") || !again.rest.isEmpty()) {
                    at = after;
                }
                return true;
            }
        }
        at = back;
        return false;
    }

    private boolean isKind(int index, Kind kind) {
        Entry e = entryAt(index);
        return e != null && e.kind == kind;
    }

    /** Reads one stitch instruction. {@code place} is set if it was given first. */
    private String action(int end, Place place, String loop) {
        int from = at;
        String count = null;
        int countAt = -1;
        if (type(at) == Type.NUMBER) {
            countAt = at;
            count = sized(at++);
            if (type(at) == Type.TIMES) {
                // "6x sc"
                at++;
            }
        }
        String size = "";
        if (tokens.get(at).text.matches("\\d+-[A-Za-z]+")) {
            size = compound(at++) + " ";
        }
        Entry e = useAt(at);
        int word = at++;
        if (e.kind == Kind.CHAIN) {
            return chain(end, word, count);
        }
        if (e.kind == Kind.SKIP) {
            return skip(end, e, count);
        }
        String after = null;
        if (at < end && type(at) == Type.NUMBER && !startsAction(at, end) && !isTimes(at, end)) {
            after = sized(at++);
            if (at < end && tokens.get(at).isAny("st", "sts", "stitches") && (at + 1 >= end || type(at + 1) == Type.SEPARATOR)) {
                // "sc 54 sts"
                at++;
            }
        } else if (e.kind == Kind.STITCH && count == null && at + 1 < end && Token.numberOf(tokens.get(at).text) > 1
                && tokens.get(at + 1).isAny("st", "sts", "stitches")) {
            // "ss two stitches until..."
            after = String.valueOf(Token.numberOf(tokens.get(at).text));
            at += 2;
        } else if (at + 1 < end && type(at) == Type.TIMES && type(at + 1) == Type.NUMBER) {
            after = sized(at + 1);
            at += 2;
        }
        if (loop == null) {
            loop = takeLoop(end, false);
        }
        String together = together(end, e);
        if (together != null) {
            return together + working(loop);
        }
        if (place == null) {
            place = placeAfter(end);
        }
        if (place == null && after != null && count == null && e.text.startsWith("foundation ")) {
            // "fhdc 81" makes its own stitches, so there are none to work into.
            return "work " + after + " " + e.text;
        }
        if (loop == null) {
            loop = takeLoop(end, false);
        }
        if (place != null && place.loop != null && loop == null) {
            loop = place.loop;
        }
        String source = line.substring(tokens.get(from).start, tokens.get(at - 1).end);
        return stitch(e, size, count, countAt, after, place, source) + working(loop);
    }

    private static String working(String loop) {
        return loop == null ? "" : ", working in the " + loop;
    }

    /** The magic ring that stitches go into while there is nothing else to work into yet: "Magic circle, ch 2, 11 dc". */
    private String ring() {
        String ring = null;
        for (int i = 0; i < at && i < tokens.size(); i++) {
            Token t = tokens.get(i);
            if (t.isAny("mr", "magic ring", "magic circle", "magic loop")) {
                ring = t.is("mr") ? "magic ring" : t.text.toLowerCase();
            } else if (t.isAny("next", "each", "ea", "every", "around", "across", "turn")) {
                ring = null;
            }
        }
        return ring;
    }

    private String stitch(Entry e, String size, String count, int countAt, String after, Place place, String source) {
        String many = after != null ? after : count;
        boolean one = many == null || many.equals("1");
        boolean noun = e.kind == Kind.NOUN;
        switch (e.kind) {
            case INCREASE: {
                String verb = "work " + e.amount() + " " + e.stitch() + " ";
                if (place == null || place.isBareStitch()) {
                    return verb + (one ? "in the next stitch" : "in each of the next " + many + " stitches");
                }
                return verb + place.text(this, true) + (one ? "" : " (" + many + " times)");
            }
            case DECREASE: {
                String verb = e.stitch() + " the next " + e.amount() + " stitches together";
                if (place != null && place.isAll()) {
                    return verb + ", repeating " + place.text(this, false).replaceFirst("^in each stitch ", "");
                }
                boolean covered = place == null || place.isBareStitch() || e.amount().equals(place.number);
                return (covered ? verb : e.stitch() + " " + e.amount() + " stitches together " + place.text(this, false))
                        + (one ? "" : " (" + many + " times)");
            }
            case PHRASE: {
                String verb = "work " + Wording.article(e.text) + " " + e.text;
                boolean covered = place == null || place.isBareStitch() || e.text.contains(" over ");
                return verb + (covered ? "" : " " + place.text(this, false)) + (one ? "" : " (" + many + " times)");
            }
            default:
                break;
        }
        String in = e.kind == Kind.POST ? "around" : "in";
        String name = size + e.text;
        String single = noun ? "work " + Wording.article(name) + " " + name : name;
        if (place == null && ring() != null) {
            return (one ? single : "work " + many + " " + (noun ? Wording.plural(name) : name)) + " in the " + ring();
        }
        if (place == null && e.text.matches(".*\\b(decrease|together)\\b.*")) {
            // A decrease uses more than the next stitch.
            return single + (one ? "" : " (" + many + " times)");
        }
        if (place == null && !one && e.kind == Kind.STITCH && besideChain()) {
            // "3 dc, ch 2, 3 dc" is often a corner in one space, so this doesn't say where they go.
            return "work " + many + " " + name;
        }
        if (place == null) {
            return single + " " + in + (one ? " the next stitch" : " each of the next " + many + " stitches");
        }
        if (one) {
            return single + " " + place.text(this, true);
        }
        String several = "work " + many + " " + (noun ? Wording.plural(name) : name) + " ";
        if (place.number != null && !place.each && place.isNext()) {
            boolean sameNumber = many.equals(place.number);
            if (!sameNumber) {
                return several + place.text(this, true);
            }
            String key = "each:" + source.toLowerCase();
            String decision = options.decisions.get(key);
            if (Issue.ONE_EACH.equals(decision)) {
                return single + " " + place.text(this, true);
            }
            if (Issue.ALL_EACH.equals(decision)) {
                return several + place.text(this, true);
            }
            if (decision == null) {
                issue(new Issue(key, source, line, "This could mean one stitch in each, or " + many + " in every one.", false)
                        .answer("1 in each of the " + many, Issue.ONE_EACH)
                        .answer(many + " in every one", Issue.ALL_EACH)
                        .answer("Keep as written", Issue.VERBATIM));
            }
            return Issue.IGNORE.equals(decision) ? "" : Marks.mark(source);
        }
        return several + place.text(this, false);
    }

    /** "sc next 2 sts tog" */
    private String together(int end, Entry e) {
        int i = at;
        if (i < end && tokens.get(i).isAny("in", "over")) {
            i++;
        }
        if (i < end && tokens.get(i).is("the")) {
            i++;
        }
        if (i < end && tokens.get(i).is("next")) {
            i++;
        }
        boolean counted = i < end && type(i) == Type.NUMBER;
        if (counted && i + 2 < end && tokens.get(i + 1).isAny("st", "sts", "stitches")
                && tokens.get(i + 2).isAny("tog", "together")) {
            useAt(i + 1);
            useAt(i + 2);
            at = i + 3;
            return e.text + " the next " + sized(i) + " stitches together";
        }
        return null;
    }

    private String chain(int end, int word, String count) {
        String fixed = tokens.get(word).text.replaceAll("\\D", "");
        if (!fixed.isEmpty()) {
            count = fixed;
        } else if (count == null && at < end && type(at) == Type.NUMBER) {
            count = sized(at++);
        }
        String text = useAt(word).text + " " + (count == null ? "1" : count);
        return text + tail(end);
    }

    private String skip(int end, Entry e, String count) {
        Place place = null;
        int back = at;
        if (at + 6 < end && type(at) == Type.NUMBER && tokens.get(at + 1).is("and") && tokens.get(at + 3).is("in")
                && tokens.get(at + 5).isAny("ch", "chain") && tokens.get(at + 6).is("from")) {
            // "Skip 2 and dc in 3rd ch from the hook" skips chains.
            String chains = sized(at++);
            return e.text + (chains.equals("1") ? " the next chain" : " the next " + chains + " chains");
        }
        if (at < end && !startsAction(at, end) || at < end && type(at) == Type.NUMBER) {
            place = noun(end, "");
        }
        if (place == null) {
            at = back;
            return e.text + (count == null ? " the next stitch" : " the next " + count + " stitches");
        }
        if (place.adjective.isEmpty() && !place.each && place.thing.matches("(stitch(es)?)?") && !place.rest.matches("(that|which|behind|right)\\b.*")) {
            place.adjective = "next";
        }
        return e.text + " " + place.object(this);
    }

    /** Words that belong to the instruction before them, as in "ch 24 loosely". */
    private String tail(int end) {
        int from = at;
        while (at < end && isPlainAt(at) && !tokens.get(at).isAny("and", "then", "turn", "join", "do", "in")) {
            at++;
        }
        return at == from ? "" : " " + Wording.polish(inlineText(from, at));
    }

    /** Anything that is not a stitch instruction: abbreviations are spelled out, the rest stays. */
    private void text(List<Piece> out, int end, String loop) {
        int from = at;
        while (at < end) {
            Type t = type(at);
            if (t == Type.SEPARATOR || t == Type.OPEN || t == Type.CLOSE || t == Type.STAR
                    || at > from && isDash(at) || t == Type.DOUBLE_STAR && !tokens.get(at - 1).isAny("at", "to", "from")) {
                break;
            }
            if (at > from && tokens.get(at).isAny("and", "then") && startsAction(at + 1, end)) {
                break;
            }
            // "turn sc in each st" has no comma, but "join with sl st" is one instruction.
            if (at > from && tokens.get(at - 1).is("turn") && startsAction(at, end)) {
                break;
            }
            at++;
        }
        String text = Wording.polish(inlineText(from, at));
        if (loop != null) {
            text = ("work in the " + loop + " " + text).trim();
        }
        if (!text.trim().isEmpty()) {
            out.add(Piece.phrase(text));
        }
    }

    // ---- Where a stitch goes -----------------------------------------------------

    /** Where stitches go, as in "in each of the next 3 stitches". */
    private static final class Place {
        String preposition = "in";
        boolean each;
        String adjective = "";
        /** How many, or null. */
        String number;
        /** The thing worked into, already spelled out. Empty if not stated. */
        String thing = "";
        String rest = "";
        String loop;
        /** Complete wording that needs no further work, or null. */
        String fixed;
        /** "around" or "across" with nothing else: every stitch. */
        boolean all;

        boolean isAll() {
            return all;
        }

        boolean isNext() {
            return adjective.isEmpty() || adjective.matches("next|last|final|first|following|remaining");
        }

        /** Just "in next st", which adds nothing to an increase. */
        boolean isBareStitch() {
            return !all && !each && number == null && adjective.equals("next") && rest.isEmpty()
                    && thing.matches("(stitch)?");
        }

        String text(RowParser parser, boolean spread) {
            if (fixed != null) {
                return fixed;
            }
            if (all) {
                return "in each stitch " + rest;
            }
            return preposition + " " + (spread && isMany() && !each && isNext() ? "each of " : "") + object(parser);
        }

        boolean isMany() {
            return number != null && !number.equals("1");
        }

        String object(RowParser parser) {
            String what = thing;
            if (isMany()) {
                what = what.isEmpty() ? "stitches" : Wording.countable(what);
            } else if (what.isEmpty()) {
                what = "stitch";
            }
            StringBuilder out = new StringBuilder();
            if (each) {
                out.append(isMany() || !adjective.isEmpty() && !adjective.equals("other") ? "each of the " : "each ");
                what = !isMany() && out.toString().endsWith("the ") ? Wording.countable(what) : what;
            } else if (!what.matches("(?i)(the|a|an|same|between|top|any|every|both|each|this|that|one|it|them|back|front)\\b.*")) {
                out.append(isMany() || !adjective.isEmpty() || !what.matches("(?i).*[a-z]s( .*)?") ? "the " : "");
            } else if (what.matches("(?i)(same|top|back|front)\\b.*")) {
                out.append("the ");
            }
            if (!adjective.isEmpty()) {
                out.append(adjective).append(' ');
            }
            if (isMany()) {
                out.append(number).append(' ');
            }
            out.append(what);
            if (!rest.isEmpty()) {
                out.append(' ').append(rest);
            }
            return Wording.polish(out.toString());
        }
    }

    /** Reads an optional place after a stitch. Accepts "sc in next st", "sc next 3 sts" and "sc around". */
    private Place placeAfter(int end) {
        if (at >= end) {
            return null;
        }
        Token t = tokens.get(at);
        if (t.is("to") && at + 1 < end && tokens.get(at + 1).is("join")) {
            int from = at++;
            while (at < end && (type(at) == Type.WORD || type(at) == Type.NUMBER) && !tokens.get(at).isAny("and", "then", "turn")) {
                at++;
            }
            return words(Wording.polish(inlineText(from, at)));
        }
        if (t.is("both") && at + 1 < end && tokens.get(at + 1).is("through") || t.is("through") && at + 1 < end && tokens.get(at + 1).is("both")) {
            // "4 sc both through leg and body"
            int from = at;
            while (at < end && type(at) == Type.WORD) {
                at++;
            }
            return words(inlineText(from, at));
        }
        if (t.isAny("in", "into", "on", "over", "to", "through")) {
            return place(end);
        }
        if (t.isAny("around", "across", "along", "evenly", "between")) {
            // "FPdc around next dc" is a place. "sc around" means every stitch.
            if (at + 1 < end && t.is("around") && type(at + 1) == Type.WORD && !tokens.get(at + 1).isAny("and", "then", "join", "turn", "to", "until", "in", "working")) {
                return place(end);
            }
            Place place = new Place();
            place.all = !t.isAny("evenly", "between", "along");
            place.preposition = "";
            int from = at++;
            while (at < end && !tokens.get(at).isAny("and", "then", "join", "turn")
                    && (isPlainAt(at) || endsRange(at, end))) {
                at++;
            }
            String text = Wording.polish(inlineText(from, at));
            if (place.all) {
                place.rest = text;
            } else {
                return words(text);
            }
            return place;
        }
        if (t.isAny("next", "each", "ea", "every", "first", "last", "same")) {
            return noun(end, "in");
        }
        return null;
    }

    /** The number and stitch in "around to last 3 sc" belong to the place. */
    private boolean endsRange(int index, int end) {
        Token before = tokens.get(index - 1);
        if (before.isAny("last", "next", "first", "until")) {
            return type(index) == Type.NUMBER || type(index) == Type.WORD;
        }
        return before.type == Type.NUMBER && isNounAt(index) && !startsAction(index + 1, end);
    }

    /** A place that is already good English, such as "evenly around the edge". */
    private static Place words(String text) {
        Place place = new Place();
        place.fixed = text;
        return place;
    }

    private Place place(int end) {
        int back = at;
        String preposition = tokens.get(at++).text.toLowerCase();
        Place place = noun(end, preposition);
        if (place == null) {
            at = back;
        }
        return place;
    }

    /** Reads "each of next 3 sts", "same sp", "2nd ch from hook", "corner ch-2 sp". */
    private Place noun(int end, String preposition) {
        Place place = new Place();
        place.preposition = preposition;
        if (preposition.equals("in") || preposition.equals("into")) {
            place.loop = takeLoopOf(end);
        }
        if (at < end && (tokens.get(at).isAny("each", "ea", "every")
                || tokens.get(at).is("all") && at + 1 < end && type(at + 1) == Type.NUMBER)) {
            place.each = true;
            at++;
        }
        while (at < end && tokens.get(at).isAny("of", "the")) {
            at++;
        }
        while (at < end && (tokens.get(at).isAny("next", "first", "second", "third", "fourth", "fifth", "last", "final", "same", "previous", "prev", "rem", "remaining",
                "foll", "following", "other", "corner", "center", "centre", "beginning", "beg")
                || tokens.get(at).text.matches("(?i)\\d+(st|nd|rd|th)"))) {
            // "in corner" on its own names the place.
            boolean namesPlace = tokens.get(at).isAny("corner", "center", "centre", "beginning")
                    && (at + 1 >= end || type(at + 1) != Type.WORD || startsAction(at + 1, end) && !isNounAt(at + 1));
            if (namesPlace) {
                break;
            }
            Entry e = entryAt(at);
            String word = e == null ? tokens.get(at).text.toLowerCase() : useAt(at).text;
            place.adjective = (place.adjective + " " + word).trim();
            at++;
        }
        if (at < end && type(at) == Type.NUMBER) {
            place.number = sized(at++);
        }
        int from = at;
        boolean named = false;
        while (at < end) {
            Token t = tokens.get(at);
            if (t.text.matches("(?i)\\d+(st|nd|rd|th)") && at > from && tokens.get(at - 1).isAny("of", "the", "to")) {
                // "into the top of the 1st sc made"
                named = true;
                at++;
                continue;
            }
            if (t.type == Type.NUMBER) {
                // "in next st 2 dc in next" starts a new instruction at the number.
                if (startsAction(at, end) || !named) {
                    break;
                }
            } else if (t.type != Type.WORD) {
                break;
            } else if (t.is("join") && tokens.get(at - 1).isAny("to", "as")) {
                named = true;
            } else if (t.isAny("and", "then", "work", "turn", "join")) {
                if (!tokens.get(at).is("and") || startsAction(at + 1, end) || at + 1 >= end
                        || tokens.get(at + 1).isAny("turn", "join", "then", "in", "into", "each")) {
                    break;
                }
            } else if (isActionAt(at)) {
                boolean noun = !named || tokens.get(at - 1).isAny("of", "to", "between", "from", "the", "first", "last", "next", "prev",
                        "same", "beg", "beginning", "starting", "initial", "as", "and", "each", "turning", "corner", "into", "top")
                        || tokens.get(at - 1).text.matches("(?i)\\d+(st|nd|rd|th)");
                if (!noun) {
                    break;
                }
                named = true;
            } else if (!t.isAny("of", "the", "top", "same", "back", "front", "between", "both")) {
                named = true;
            }
            at++;
        }
        if (at > from) {
            // Split "st around" into the thing and what follows, so the thing can be made plural.
            place.thing = inlineText(from, from + 1);
            int next = from + 1;
            if (next < at && tokens.get(next).isAny("sp", "sps", "lp", "loop", "loops", "space", "spaces", "ring", "st", "sts")) {
                place.thing += " " + inlineText(next, next + 1);
                next++;
            }
            place.rest = inlineText(next, at);
        } else if (place.adjective.isEmpty() && place.number == null && !place.each) {
            return place.loop == null ? null : noun(place);
        }
        // "in 2nd ch from hook and in each ch across"
        if (at + 1 < end && tokens.get(at).is("and") && tokens.get(at + 1).isAny("in", "into", "each")) {
            int back = at++;
            Place also = tokens.get(at).is("each") ? noun(end, preposition) : place(end);
            if (also == null || also.loop != null) {
                at = back;
            } else {
                place.rest = (place.rest + " and " + also.text(this, true)).trim();
            }
        }
        return place;
    }

    private static Place noun(Place place) {
        place.adjective = "next";
        return place;
    }

    private boolean isNounAt(int index) {
        Entry e = entryAt(index);
        return e != null && e.kind != Kind.SKIP;
    }

    // ---- Front and back loops ----------------------------------------------------

    /** Reads "BLO", "in BLO" or "in back loop only". Returns "back loop only", or null. */
    private String takeLoop(int end, boolean leading) {
        int back = at;
        if (at < end && tokens.get(at).isAny("in", "through", "into")) {
            at++;
        }
        while (at < end && tokens.get(at).isAny("the", "working")) {
            at++;
        }
        String loop = loopName(end);
        if (loop == null || at < end && tokens.get(at).is("of")) {
            at = back;
            return null;
        }
        return loop;
    }

    /** Reads the start of "in BLO of each st". */
    private String takeLoopOf(int end) {
        int back = at;
        while (at < end && tokens.get(at).is("the")) {
            at++;
        }
        String loop = loopName(end);
        if (loop == null) {
            at = back;
            return null;
        }
        while (at < end && tokens.get(at).isAny("of", "in")) {
            at++;
        }
        return loop;
    }

    private String loopName(int end) {
        if (at >= end) {
            return null;
        }
        if (isKind(at, Kind.LOOP)) {
            return useAt(at++).text;
        }
        if (tokens.get(at).isAny("bl", "fl")) {
            return useAt(at++).text + " only";
        }
        if (at + 1 < end && tokens.get(at).isAny("back", "front") && tokens.get(at + 1).isAny("loop", "loops", "lp", "lps")) {
            String name = tokens.get(at).text.toLowerCase() + " loop";
            at += 2;
            if (at < end && tokens.get(at).is("only")) {
                at++;
            }
            return name + " only";
        }
        return null;
    }

    // ---- Words -------------------------------------------------------------------

    /** Spells out a run of tokens in place, keeping the pattern's own spacing. */
    private String inlineText(int from, int to) {
        StringBuilder out = new StringBuilder();
        for (int i = from; i < to; i++) {
            Token t = tokens.get(i);
            String word;
            if (t.type == Type.NUMBER) {
                word = sized(i);
            } else if (t.type == Type.TIMES) {
                word = i + 1 < to && type(i + 1) == Type.NUMBER ? "times" : "x";
            } else if (t.type == Type.SYMBOL) {
                word = symbol(t);
            } else if (t.type == Type.WORD) {
                word = word(i);
            } else {
                word = t.text;
            }
            boolean gap = out.length() > 0 && t.start > tokens.get(i - 1).end && !word.isEmpty();
            out.append(gap ? " " : "").append(word);
        }
        return out.toString();
    }

    private String word(int index) {
        Token t = tokens.get(index);
        if (t.text.matches("(?i)ch-\\d+")) {
            return useAt(index).text + "-" + t.text.substring(3);
        }
        if (t.text.matches("\\d+-[A-Za-z]+")) {
            return compound(index);
        }
        Entry e = entryAt(index);
        if (e != null) {
            String text = useAt(index).text;
            if (e.kind == Kind.INCREASE || e.kind == Kind.DECREASE) {
                return e.kind == Kind.INCREASE ? "increase" : "decrease";
            }
            boolean plural = !t.text.equalsIgnoreCase(e.key) && t.text.toLowerCase().endsWith("s");
            return plural && e.kind == Kind.NOUN ? Wording.plural(text) : text;
        }
        return unknown(index);
    }

    /** "5-dc" in "5-dc shell". */
    private String compound(int index) {
        String[] parts = tokens.get(index).text.split("-", 2);
        Entry e = glossary.find(parts[1]);
        if (e == null) {
            return unknown(index);
        }
        use(parts[1], e);
        return parts[0] + "-" + e.text.replace(' ', '-');
    }

    /** Handles a word that has no meaning yet. Ordinary English is returned unchanged. */
    private String unknown(int index) {
        Token t = tokens.get(index);
        String key = t.text.toLowerCase();
        String decision = options.decisions.get(key);
        if (Issue.IGNORE.equals(decision)) {
            return "";
        }
        if (Issue.VERBATIM.equals(decision)) {
            return Marks.mark(t.text);
        }
        if (Labels.isReference(t.text)) {
            return t.text;
        }
        if (t.text.matches("\\d+(st|nd|rd|th)|\\d+-\\d+") || isLabel(index)) {
            return t.text;
        }
        Issue issue = null;
        if (key.equals("mc")) {
            issue = new Issue(key, t.text, line, "MC can mean two different things.", true)
                    .means("Main color", "main color").means("Magic circle", "magic circle");
        } else if (key.equals("inc") || key.equals("dec")) {
            issue = new Issue(key, t.text, line, "This pattern uses more than one kind of stitch, so \u201C" + key
                    + "\u201D could be made of any of them.", true);
            for (String basic : BuiltIn.BASIC.get(options.terms)) {
                String name = BuiltIn.get(options.terms, basic).text;
                String meaning = key.equals("inc") ? "2 " + name + " in the same stitch" : name + " 2 stitches together";
                issue.means(Piece.capital(meaning), meaning);
            }
        } else if (key.matches("5c|h?d0|5ts?|5l|5p|hclc")) {
            String likely = key.equals("5c") ? "sc" : key.equals("d0") ? "dc" : key.equals("5t") ? "st"
                    : key.equals("5ts") ? "sts" : key.equals("5l") ? "sl" : key.equals("5p") ? "sp" : "hdc";
            issue = new Issue(key, t.text, line, "This looks like a scanning mistake for \u201C" + likely + "\u201D.", true);
            if (BuiltIn.get(options.terms, likely) != null) {
                issue.means("Read it as " + likely, Options.SAME_AS + likely);
            }
        } else if (!BuiltIn.isEnglish(t.text) && !(result.sizes.size() > 1 && Sizes.isName(t.text))) {
            Terms other = options.terms == Terms.US ? Terms.UK : Terms.US;
            boolean foreign = BuiltIn.get(other, key) != null;
            issue = new Issue(key, t.text, line, foreign
                    ? "This is a " + other + " term, but the pattern is set to " + options.terms + " terms."
                    : "This abbreviation is not in the pattern\u2019s guide or the glossary.", true);
        }
        if (issue == null) {
            return t.text;
        }
        issue(issue.answer("Keep as written", Issue.VERBATIM).answer("Leave it out", Issue.IGNORE));
        return Marks.mark(t.text);
    }

    /** Single letters name colors, sizes and parts: "with A", "color B", "size H". */
    private boolean isLabel(int index) {
        String text = tokens.get(index).text;
        if (!text.matches("[A-Z]") || index == 0) {
            return false;
        }
        return tokens.get(index - 1).isAny("color", "colour", "col", "yarn", "with", "size", "to", "using", "hook",
                "fig", "figs", "figure", "photo", "part", "piece", "square", "motif", "chart", "and", "or", "in", "join", "attach", "drop");
    }

    private String symbol(Token t) {
        if (t.text.matches("[-/'\"!?&+=%#\u00B0.\u2026\u00BD\u00BC\u00BE_|~]")) {
            return t.text;
        }
        String decision = options.decisions.get(t.text);
        if (Issue.IGNORE.equals(decision)) {
            return "";
        }
        if (decision == null) {
            issue(new Issue(t.text, t.text, line, "This symbol has no known meaning.", false)
                    .answer("Keep as written", Issue.VERBATIM).answer("Leave it out", Issue.IGNORE));
        }
        return Marks.mark(t.text);
    }

    /** Reports broken structure. The user keeps it, drops it, or goes back to edit the text. */
    private void structure(List<Piece> out, String token, String reason) {
        structure(out, token, reason, token);
    }

    private void structure(List<Piece> out, String token, String reason, String shown) {
        decide(out, "structure:" + token + ":" + line.toLowerCase(), token, reason, shown.trim());
    }

    private void decide(List<Piece> out, String key, String token, String reason) {
        decide(out, key, token, reason, token);
    }

    private void decide(List<Piece> out, String key, String token, String reason, String shown) {
        String decision = options.decisions.get(key);
        if (decision == null) {
            issue(new Issue(key, token, line, reason, false)
                    .answer("Keep as written", Issue.VERBATIM).answer("Leave it out", Issue.IGNORE));
        }
        if (!Issue.IGNORE.equals(decision)) {
            out.add(Piece.note(Marks.mark(shown)));
        }
    }

    private void issue(Issue issue) {
        issues.putIfAbsent(issue.key, issue);
    }

    // ---- Token helpers -----------------------------------------------------------

    private Type type(int index) {
        return tokens.get(index).type;
    }

    /** A dash between two steps, not one inside a word. */
    private boolean isDash(int index) {
        Token t = tokens.get(index);
        return t.type == Type.SYMBOL && t.text.equals("-") && index > 0 && tokens.get(index - 1).end < t.start
                && index + 1 < tokens.size() && tokens.get(index + 1).start > t.end;
    }

    private boolean isSeparator(int index) {
        return type(index) == Type.SEPARATOR;
    }

    private void skipSeparators(int end) {
        while (at < end && isSeparator(at)) {
            at++;
        }
    }

    private static boolean hasWords(List<Piece> pieces) {
        for (Piece piece : pieces) {
            if (piece.type != Piece.Type.BREAK) {
                return true;
            }
        }
        return false;
    }

    private Entry entryAt(int index) {
        if (index < 0 || index >= tokens.size() || type(index) != Type.WORD) {
            return null;
        }
        String text = tokens.get(index).text;
        // "A dc" is an article, not an abbreviation.
        return text.matches("(?i)ch-\\d+") ? glossary.find("ch") : glossary.find(text);
    }

    private Entry useAt(int index) {
        Entry e = entryAt(index);
        if (e == null) {
            // "repeat" and "together" written out in full.
            return new Entry("", tokens.get(index).text, Kind.PLAIN, Entry.Source.BUILT_IN);
        }
        String text = tokens.get(index).text;
        use(text.matches("(?i)ch-\\d+") ? "ch" : text, e);
        return e;
    }

    private void use(String written, Entry entry) {
        // Words such as "skip" and "shell" explain themselves.
        if (!entry.key.equals(entry.text)) {
            result.glossary.putIfAbsent(entry.key, entry);
        }
    }

    private boolean isActionAt(int index) {
        Entry e = entryAt(index);
        // "ch-1 sp" is a place, not an instruction to chain.
        if (e != null && e.kind == Kind.CHAIN && index + 1 < tokens.size()
                && tokens.get(index).text.contains("-") && tokens.get(index + 1).isAny("sp", "sps", "space", "spaces", "lp", "loop", "loops")) {
            return false;
        }
        return e != null && e.isAction() || index < tokens.size() && tokens.get(index).isAny("inc", "dec") && e != null;
    }

    private boolean isPlainAt(int index) {
        return type(index) == Type.WORD && !isActionAt(index);
    }

    /** True at "sc", "2 dc", "5-dc shell" and "BLO sc". */
    private boolean startsAction(int index, int end) {
        if (index >= end) {
            return false;
        }
        if (type(index) == Type.NUMBER) {
            if (index + 2 < end && type(index + 1) == Type.TIMES && isActionAt(index + 2)) {
                return true;
            }
            return index + 1 < end && (isActionAt(index + 1) || isSizedStitch(index + 1, end)) && !isTimes(index, end);
        }
        return isActionAt(index) || isSizedStitch(index, end);
    }

    private boolean isSizedStitch(int index, int end) {
        return index + 1 < end && tokens.get(index).text.matches("\\d+-[A-Za-z]+") && isKind(index + 1, Kind.NOUN);
    }

    private boolean isTimes(int index, int end) {
        return index + 1 < end && (tokens.get(index + 1).isAny("times", "time", "more") || type(index + 1) == Type.TIMES);
    }

    private int closing(int open) {
        int depth = 0;
        for (int i = open; i < tokens.size(); i++) {
            depth += type(i) == Type.OPEN ? 1 : type(i) == Type.CLOSE ? -1 : 0;
            if (depth == 0) {
                return i;
            }
        }
        return -1;
    }

    private int matching(int close) {
        int depth = 0;
        for (int i = close; i >= 0; i--) {
            depth += type(i) == Type.CLOSE ? 1 : type(i) == Type.OPEN ? -1 : 0;
            if (depth == 0) {
                return i;
            }
        }
        return -1;
    }

    /** True for "24" and "24, 28, 32". */
    private boolean sizeList(int from, int to) {
        for (int i = from; i < to; i++) {
            boolean wanted = (i - from) % 2 == 0 ? type(i) == Type.NUMBER : tokens.get(i).text.equals(",");
            if (!wanted) {
                return false;
            }
        }
        return (to - from) % 2 == 1;
    }

    private String number(int index) {
        return tokens.get(index).text;
    }

    private String sized(int index) {
        return sized(tokens.get(index).sizes);
    }

    private String sized(String[] sizes) {
        return Sizes.show(sizes, sizes.length == 1 ? 0 : pick.applyAsInt(sizes.length));
    }
}
