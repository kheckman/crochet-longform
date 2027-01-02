package com.kheckman.crochetlongform.core;

import com.kheckman.crochetlongform.core.Translation.Line;
import com.kheckman.crochetlongform.core.Translation.LineType;
import com.kheckman.crochetlongform.core.Translation.Step;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Writes out rows that only point back to earlier ones, such as "Same as row 3" or "Rows 30-41: Same as rows 2-13", so
 * that nobody has to scroll back. Anything that does not point at certain rows stays as it was.
 */
final class References {
    /** More rows than this from one line would be a misread number. */
    private static final int MOST = 400;
    private static final String ROWS = "(?:rows?|rounds?|rnds?|rds?|r(?=\\s?\\d))";
    private static final Pattern POINTER = Pattern.compile("^(?:(?:then )?(?:continue|cont|keep)(?: on)?(?: to| by| in pattern,?(?: by)?)? )?"
            + "(?:(?<same>(?:the )?same as|(?:work |worked )?(?:as(?: for| in)?|like))|(?<again>rep(?:eat(?:ing)?)?)(?: of)?)"
            + "(?: the)? (?:(?<last>last|previous|prev|preceding)(?: (?<many>\\d{1,2}|two|three|four))? " + ROWS
            + "|" + ROWS + "\\s?(?<from>\\d{1,4})(?:\\s*(?:-|to|through|thru)\\s*(?:" + ROWS + "\\s?)?(?<to>\\d{1,4})"
            + "|(?<list>(?:(?:\\s*,|\\s*&|\\s+and)+\\s*(?:" + ROWS + "\\s?)?\\d{1,4})+))?)(?![\\w-])", Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMBERS = Pattern.compile("(\\d{1,6})(?: to (\\d{1,6}))?");
    /** "Repeat rounds 2-5 of body" points somewhere else. */
    private static final Pattern ELSEWHERE = Pattern.compile("^\\s*(?:of|from|on|in|for) (?!pattern|the pattern|a total|\\d).*",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ENDING = Pattern.compile("(?i)((at|after|on) (the )?end of|(in|on|for) the last (row|round)|fasten off|cut (the )?yarn).*");
    private static final Pattern CHAIN_AT_END = Pattern.compile("(?i)(?:except|but)(?: that you)? chain (\\d+)(?: at (?:the )?end(?: of (?:the )?(?:row|round))?)?"
            + "(?: (?:rather than|instead of) (?:chain )?(\\d+))?(?: and turn|, then turn)?\\.?");
    private static final Pattern CHAIN_TURN = Pattern.compile("(?i)chain (\\d+)(,? (?:then|and) turn.*)?");
    private static final Pattern COLOR = Pattern.compile("(?i)(with|using|in) (colou?r|yarn|main|contrast)\\b.{0,25}|(with|using) [A-Z]{1,2}");
    private static final Pattern PICTURE = Pattern.compile("(?i)\\(.*\\)\\.?|.*\\b(fig(ure)?s?|photos?|pictures?)\\b.*");

    private static final Pattern IN_TURN = Pattern.compile("(?i)\\balternat(?:e|es|ing)\\b.{0,40}?\\b" + ROWS + "\\s?(\\d{1,4}) (?:and|&|with) (?:" + ROWS + "\\s?)?(\\d{1,4})\\b");
    /** Only wordings that include the last row. "Until row 42" could mean 41. */
    private static final Pattern LAST_ROW = Pattern.compile("(?i)(?:= ?|\\b(?:through|ending (?:on|with|after)|end (?:on|with|after)|(?:finished|completed|worked|including) )(?:the )? ?)"
            + ROWS + "\\s?(\\d{1,4})(?! ?\\()\\b");
    private static final Pattern SIZE_END = Pattern.compile("(?i)([a-z0-9 ,/&]{1,40}?)\\s*[:-]\\s*(?:end (?:on|with|after) )?" + ROWS + "\\s?(\\d{1,4})\\b.*");

    private final List<Line> out = new ArrayList<>();
    private final List<int[]> moves = new ArrayList<>();

    private References() {
    }

    /** {@code size} is the name of the chosen size, or empty. */
    static void writeOut(Translation result, String size) {
        result.listed = result.outline(false);
        References references = new References();
        Turns turns = null;
        for (int i = 0; i < result.lines.size(); i++) {
            Line line = result.lines.get(i);
            int at = references.out.size();
            Turns started = turns == null ? references.turns(result.lines, i, size) : null;
            turns = started == null ? turns : started;
            if (started != null && started.last == 0) {
                references.out.add(references.openRepeat(line, "Repeat", started.sources));
                turns = null;
            } else {
                references.add(line);
            }
            if (turns != null && turns.after == i) {
                references.takeTurns(turns);
                turns = null;
            }
            // The new position, and how many rows the line became.
            int rows = 0;
            int first = -1;
            for (int j = at; j < references.out.size(); j++) {
                if (references.out.get(j).rows > 0) {
                    first = first < 0 ? j : first;
                    rows++;
                }
            }
            references.moves.add(new int[] {first < 0 ? at : first, Math.max(1, rows)});
        }
        result.lines.clear();
        result.lines.addAll(references.out);
        result.moves.addAll(references.moves);
    }

    // ---- Two rows in turn --------------------------------------------------------

    /** "Alternate rows 6 and 7 until row 42." */
    private static final class Turns {
        /** The two rows, starting with the one that comes next. */
        List<Integer> sources;
        int[] names;
        int first;
        /** The last row to work, or 0 if the pattern doesn't say for certain. */
        int last;
        /** The line after which the rows belong. */
        int after;
        String part;
    }

    private Turns turns(List<Line> lines, int index, String size) {
        Line line = lines.get(index);
        if (line.type != LineType.TEXT || line.chosen || line.steps.isEmpty()) {
            return null;
        }
        String text = line.steps.get(0).text.replace('\u00A0', ' ');
        Matcher pair = IN_TURN.matcher(text);
        int last = 0;
        String part = "";
        for (Line row : out) {
            for (int number : row.rows > 0 ? numbers(row.label) : new ArrayList<Integer>()) {
                last = number;
                part = row.part;
            }
        }
        if (!pair.find() || last == 0) {
            return null;
        }
        int a = Integer.parseInt(pair.group(1));
        int b = Integer.parseInt(pair.group(2));
        int atA = find(a, part);
        int atB = find(b, part);
        if (atA < 0 || atB < 0 || a == b) {
            return null;
        }
        // After row 9, which repeats row 7, comes row 6.
        boolean swap = origin(last, part) == a;
        Turns turns = new Turns();
        turns.sources = new ArrayList<>();
        turns.sources.add(swap ? atB : atA);
        turns.sources.add(swap ? atA : atB);
        turns.names = swap ? new int[] {b, a} : new int[] {a, b};
        turns.first = last + 1;
        turns.part = part;
        turns.after = index;
        Matcher end = LAST_ROW.matcher(text.substring(pair.end()));
        if (end.find()) {
            turns.last = Integer.parseInt(end.group(1));
        } else {
            // "L, XL: End on ROW 42" in a list below.
            for (int i = index + 1; i < lines.size(); i++) {
                Matcher own = SIZE_END.matcher(lines.get(i).written);
                if (lines.get(i).type != LineType.TEXT || !own.matches() || Sizes.section(own.group(1).replace("&", ",").replace(" and ", ",")).isEmpty()) {
                    break;
                }
                turns.after = i;
                for (String name : own.group(1).split("[,/&\\s]+|\\band\\b")) {
                    turns.last = !size.isEmpty() && name.equalsIgnoreCase(size) ? Integer.parseInt(own.group(2)) : turns.last;
                }
            }
        }
        if (turns.last <= last || turns.last - last > MOST) {
            turns.last = 0;
        }
        return turns;
    }

    /** The row whose steps row {@code number} has: 7 if row 9 is "Repeat row 7". */
    private int origin(int number, String part) {
        int now = number;
        for (int i = 0; i < 10; i++) {
            int at = find(now, part);
            Matcher pointer = at < 0 ? null : POINTER.matcher(out.get(at).written);
            if (pointer == null || !pointer.find() || pointer.group("from") == null || pointer.group("to") != null || pointer.group("list") != null) {
                return now;
            }
            now = Integer.parseInt(pointer.group("from"));
        }
        return now;
    }

    private void takeTurns(Turns turns) {
        boolean rounds = out.get(turns.sources.get(0)).label.toLowerCase().contains("round");
        String word = rounds ? "Round" : "Row";
        List<Integer> numbers = new ArrayList<>();
        for (int i = turns.first; i <= turns.last; i++) {
            numbers.add(i);
        }
        List<Step> steps = new ArrayList<>();
        steps.add(new Step(0, false, "Repeat " + word.toLowerCase() + "s " + turns.names[0] + " and " + turns.names[1] + " in turn", new ArrayList<>()));
        boolean one = numbers.size() == 1;
        Line line = new Line(LineType.ROW, word + (one ? " " + turns.first : "s " + turns.first + " to " + turns.last), steps, "");
        line.rows = numbers.size();
        line.mark = word + (one ? " " + turns.first : "s " + turns.first + "-" + turns.last);
        line.written = steps.get(0).text;
        line.part = turns.part;
        expand(line, numbers, turns.sources, "");
    }

    private void add(Line line) {
        if (afterColor(line)) {
            return;
        }
        String text = line.steps.isEmpty() ? "" : line.steps.get(0).text.replace('\u00A0', ' ');
        Matcher pointer = POINTER.matcher(text);
        boolean loose = line.type == LineType.TEXT && line.rows == 0;
        if (line.chosen || line.rows == 0 && !loose || !pointer.find() || loose && pointer.group("again") == null
                || ELSEWHERE.matcher(text.substring(pointer.end())).matches()) {
            out.add(line);
            return;
        }
        List<Integer> sources = sources(pointer, line.part);
        if (sources.isEmpty()) {
            out.add(line);
            return;
        }
        String rest = text.substring(pointer.end()).replaceAll("^[\\s.,;]+|[\\s.]+$", "");
        boolean again = pointer.group("again") != null;
        List<Integer> numbers = numbers(line.label);
        if (loose) {
            out.add(openRepeat(line, "Repeat", sources));
        } else if (sources.size() > 1 && line.rows > 1 && line.rows <= MOST && numbers.size() == line.rows
                && (again || sources.size() == line.rows)) {
            expand(line, numbers, sources, rest);
        } else if (sources.size() > 1 || again && line.rows == 1 && !rest.isEmpty()) {
            out.add(openRepeat(line, line.label, sources));
        } else {
            out.add(single(line, sources.get(0), rest));
        }
    }

    /** "With color C, repeat Rnd 2": the steps of round 2 in another color. */
    private boolean afterColor(Line line) {
        if (line.chosen || line.rows == 0 || line.steps.size() != 2 || !COLOR.matcher(line.steps.get(0).text).matches()) {
            return false;
        }
        Matcher pointer = POINTER.matcher(line.steps.get(1).text.replace('\u00A0', ' '));
        List<Integer> sources = pointer.matches() ? sources(pointer, line.part) : new ArrayList<>();
        if (sources.size() != 1) {
            return false;
        }
        Line source = out.get(sources.get(0));
        List<Step> steps = new ArrayList<>();
        steps.add(remark(line.steps, 0, 2));
        steps.add(copy(line.steps.get(0), 0, true));
        for (Step step : source.steps.subList(source.lead, source.steps.size())) {
            if (step.depth > 0 || !COLOR.matcher(step.text).matches()) {
                steps.add(copy(step, 0, false));
            }
        }
        number(steps);
        Line written = line.with(line.label, steps, line.count.isEmpty() ? source.count : line.count);
        written.lead = 1;
        written.behind = behind(source);
        written.unclear.addAll(source.unclear);
        out.add(written);
        return true;
    }

    // ---- Finding the rows --------------------------------------------------------

    /** Positions in {@link #out} of the rows pointed at, or none if any of them can't be found. */
    private List<Integer> sources(Matcher pointer, String part) {
        List<Integer> wanted = new ArrayList<>();
        if (pointer.group("last") != null) {
            String many = pointer.group("many");
            int count = many == null ? 1 : many.equalsIgnoreCase("two") ? 2 : many.equalsIgnoreCase("three") ? 3
                    : many.equalsIgnoreCase("four") ? 4 : Integer.parseInt(many);
            int last = 0;
            for (Line line : out) {
                if (line.rows > 0) {
                    for (int number : numbers(line.label)) {
                        last = part.isEmpty() || samePart(line.part, part) ? Math.max(last, number) : last;
                    }
                }
            }
            for (int number = last - count + 1; number <= last; number++) {
                wanted.add(number);
            }
        } else {
            int from = Integer.parseInt(pointer.group("from"));
            wanted.add(from);
            if (pointer.group("to") != null) {
                int to = Integer.parseInt(pointer.group("to"));
                if (to <= from || to - from > MOST) {
                    return new ArrayList<>();
                }
                for (int number = from + 1; number <= to; number++) {
                    wanted.add(number);
                }
            } else if (pointer.group("list") != null) {
                Matcher more = NUMBERS.matcher(pointer.group("list"));
                while (more.find()) {
                    wanted.add(Integer.parseInt(more.group(1)));
                }
            }
        }
        List<Integer> found = new ArrayList<>();
        for (int number : wanted) {
            int at = find(number, part);
            if (at < 0) {
                return new ArrayList<>();
            }
            found.add(at);
        }
        return found;
    }

    private int find(int number, String part) {
        String latest = part;
        for (int i = out.size() - 1; i >= 0; i--) {
            Line line = out.get(i);
            if (line.rows == 0) {
                continue;
            }
            latest = latest.isEmpty() ? line.part : latest;
            if (!samePart(line.part, latest)) {
                return -1;
            }
            if (numbers(line.label).contains(number)) {
                return i;
            }
        }
        return -1;
    }

    /** Row numbers start again in each numbered part, which can have several headings. */
    private static boolean samePart(String a, String b) {
        return a.substring(0, a.indexOf('\n') + 1).equals(b.substring(0, b.indexOf('\n') + 1));
    }

    private static List<Integer> numbers(String label) {
        List<Integer> out = new ArrayList<>();
        if (!label.matches("(?i)([a-z]+ )?(rows?|rounds?|.?R.?) ?\\d.*|\\d+.*")) {
            return out;
        }
        Matcher number = NUMBERS.matcher(label);
        while (number.find()) {
            int from = Integer.parseInt(number.group(1));
            int to = number.group(2) == null ? from : Integer.parseInt(number.group(2));
            for (int i = from; i <= to && out.size() <= MOST; i++) {
                out.add(i);
            }
        }
        return out;
    }

    // ---- Writing them out --------------------------------------------------------

    /** "Same as row 3", with anything the designer changed or added. */
    private Line single(Line line, int at, String rest) {
        Line source = out.get(at);
        List<Step> own = line.steps;
        String after = line.written.replaceFirst("(?i)^.*?\\d{1,4}(\\s*(-|to|&|and|,)\\s*\\d{1,4})?", "").trim();
        boolean changed = !rest.isEmpty() && !rest.startsWith("(")
                || own.size() > 1 && own.get(1).text.matches("(?i)(except|but|with|without|changing|using|working|ending|omit|omitting|only|skipping|starting)\\b.*")
                || after.startsWith(",");
        List<Step> steps = new ArrayList<>();
        List<Step> base = source.steps.subList(source.lead, source.steps.size());
        Step chain = null;
        int chainAt = -1;
        if (changed && own.size() == 2 && rest.isEmpty()) {
            chainAt = lastChain(base);
            chain = chainAt < 0 ? null : otherChain(base.get(chainAt), own.get(1).text);
        }
        if (changed) {
            steps.add(remark(own, 0, own.size()));
        } else {
            steps.add(remark(own, 0, 1));
        }
        for (int i = 0; i < base.size(); i++) {
            steps.add(chain != null && i == chainAt ? chain : copy(base.get(i), 0, changed));
        }
        if (chain == null) {
            for (int i = 1; i < own.size(); i++) {
                // A change is said before the steps and again where they end, so that it is not missed.
                Step step = copy(own.get(i), 0, true);
                step.number = 0;
                steps.add(step);
            }
            if (changed && !rest.isEmpty()) {
                Step step = copy(own.get(0), 0, true);
                step.remark = true;
                steps.add(step);
            }
        }
        number(steps);
        boolean plain = !changed && own.size() == 1;
        Line written = line.with(line.label, steps, line.count.isEmpty() && plain ? source.count : line.count);
        // A change that could not be worked into the steps must not be dropped when another row points here.
        written.lead = changed && chain == null ? 0 : 1;
        written.behind = behind(source);
        written.unclear.addAll(source.unclear);
        return written;
    }

    /** One line for each row of "Rows 30 to 41: same as rows 2 to 13", under the designer's own words. */
    private void expand(Line line, List<Integer> numbers, List<Integer> sources, String rest) {
        StringBuilder own = new StringBuilder(line.label).append(": ");
        for (int i = 0; i < line.steps.size(); i++) {
            String text = line.steps.get(i).text;
            own.append(i == 0 ? "" : ", ").append(i == 0 ? text : lower(text));
        }
        Line heading = Marks.line(LineType.TEXT, Marks.strip(own.toString()) + ".");
        heading.written = line.mark + ": " + line.written;
        heading.mark = line.mark;
        heading.key = line.key;
        heading.covers = line.rows;
        List<Line> rows = new ArrayList<>();
        rows.add(heading);
        boolean more = !rest.isEmpty() || line.steps.size() > 1;
        String current = heading(line.part);
        String word = line.label.replaceAll("s? \\d.*", "");
        String mark = line.mark.replaceAll("(?i)s?\\.?\\s*\\d.*", "");
        for (int i = 0; i < numbers.size(); i++) {
            int at = sources.get(i % sources.size());
            Line source = out.get(at);
            int before = i % sources.size() == 0 ? -1 : sources.get(i % sources.size() - 1);
            if (!heading(source.part).equals(current) && !heading(source.part).isEmpty()) {
                current = heading(source.part);
                Line part = Marks.line(LineType.HEADING, current);
                part.written = current;
                rows.add(part);
            }
            // "Change to color B" between two rows belongs to the repeat as well.
            for (int j = before + 1; before >= 0 && j < at; j++) {
                Line between = out.get(j);
                if (between.type == LineType.TEXT && between.covers == 0 && !between.steps.isEmpty()
                        && !PICTURE.matcher(between.written).matches()) {
                    Line copy = between.with("", between.steps, "");
                    copy.key = "";
                    rows.add(copy);
                }
            }
            List<Step> steps = new ArrayList<>();
            String from = source.rows == 1 ? lower(source.label) : lower(word) + " " + sourceNumber(line, i, sources.size());
            steps.add(note("Same as " + from + (more && i == 0 ? ". See the note above this row too" : "")));
            for (Step step : source.steps.subList(source.lead, source.steps.size())) {
                steps.add(copy(step, 0, false));
            }
            String count = source.count;
            if (i == numbers.size() - 1) {
                count = end(line, steps) ? "" : count;
            }
            number(steps);
            Line row = new Line(LineType.ROW, word + " " + numbers.get(i), steps, count);
            row.rows = 1;
            row.mark = mark + " " + numbers.get(i);
            row.written = source.written;
            row.behind = source.behind;
            row.from = source.from == null ? source : source.from;
            row.lead = 1;
            row.part = line.part.substring(0, line.part.indexOf('\n') + 1) + current;
            row.unclear.addAll(source.unclear);
            rows.add(row);
        }
        rows.get(1).unclear.addAll(line.unclear);
        out.addAll(rows);
    }

    private String sourceNumber(Line line, int index, int size) {
        Matcher pointer = POINTER.matcher(line.steps.get(0).text.replace('\u00A0', ' '));
        return pointer.find() && pointer.group("from") != null ? String.valueOf(Integer.parseInt(pointer.group("from")) + index % size) : "above";
    }

    /** Adds what the designer says about the end of the last row, unless its steps say so already. */
    private static boolean end(Line line, List<Step> steps) {
        int from = 1;
        while (from < line.steps.size() && !ENDING.matcher(line.steps.get(from).text).matches()) {
            from++;
        }
        if (from >= line.steps.size()) {
            return false;
        }
        String last = line.steps.get(line.steps.size() - 1).text;
        if (last.equals(steps.get(steps.size() - 1).text)) {
            return false;
        }
        for (Step step : line.steps.subList(from, line.steps.size())) {
            steps.add(copy(step, 0, true));
        }
        return true;
    }

    /** "Repeat rows 2-3 until 20 inches", which is counted for as long as it takes. */
    private Line openRepeat(Line line, String label, List<Integer> sources) {
        List<Step> steps = new ArrayList<>();
        Step top = line.steps.get(0);
        steps.add(new Step(0, true, top.text.replaceAll("[.:\\s]+$", "") + ":", top.marks));
        Line written = null;
        StringBuilder behind = new StringBuilder();
        List<Issue> unclear = new ArrayList<>();
        for (int at : sources) {
            Line source = out.get(at);
            Step name = note(source.label);
            steps.add(new Step(1, false, name.text, name.marks));
            steps.get(steps.size() - 1).remark = true;
            for (Step step : source.steps.subList(source.lead, source.steps.size())) {
                Step copy = copy(step, 1, true);
                copy.number = 0;
                steps.add(copy);
            }
            if (!source.count.isEmpty()) {
                steps.add(new Step(1, false, "(" + source.count + ")", new ArrayList<>()));
                steps.get(steps.size() - 1).remark = true;
            }
            behind.append(behind.length() == 0 ? "" : "\n").append(behind(source));
            unclear.addAll(source.unclear);
        }
        for (Step step : line.steps.subList(1, line.steps.size())) {
            steps.add(copy(step, 0, true));
        }
        written = line.with(label, steps, line.count);
        written.type(LineType.ROW);
        written.part = line.part.isEmpty() ? out.get(sources.get(sources.size() - 1)).part : line.part;
        written.rows = Math.max(1, line.rows);
        written.mark = line.mark.isEmpty() ? label : line.mark;
        written.behind = behind.toString();
        written.unclear.addAll(unclear);
        return written;
    }

    // ---- Steps -------------------------------------------------------------------

    private static int lastChain(List<Step> steps) {
        int last = steps.size() - 1;
        return last >= 0 && steps.get(last).depth == 0 && !steps.get(last).header
                && CHAIN_TURN.matcher(steps.get(last).text.replace('\u00A0', ' ')).matches() ? last : -1;
    }

    /** "Chain 2, then turn" with the number from "except chain 1 at the end of the row rather than 2", or null. */
    private static Step otherChain(Step step, String change) {
        Matcher now = CHAIN_AT_END.matcher(change.replace('\u00A0', ' '));
        Matcher before = CHAIN_TURN.matcher(step.text.replace('\u00A0', ' '));
        if (!now.matches() || !before.matches() || now.group(2) != null && !now.group(2).equals(before.group(1))) {
            return null;
        }
        Step other = new Step(step.depth, false, step.text.replaceFirst("\\d+", now.group(1)), new ArrayList<>());
        other.number = step.number;
        return other;
    }

    private static Step remark(List<Step> own, int from, int to) {
        StringBuilder text = new StringBuilder();
        for (int i = from; i < to; i++) {
            String step = own.get(i).text;
            text.append(i == from ? step : ", " + lower(step));
        }
        return note(text.toString().replaceAll("[.\\s]+$", ""));
    }

    private static Step note(String text) {
        Step step = new Step(0, false, text, new ArrayList<>());
        step.remark = true;
        return step;
    }

    private static Step copy(Step step, int deeper, boolean uncounted) {
        Step copy = new Step(step.depth + deeper, step.header, step.text, step.marks);
        copy.number = step.number;
        copy.soFar = uncounted ? 0 : step.soFar;
        copy.remark = step.remark;
        return copy;
    }

    /** Steps added to a numbered row carry on its numbers. */
    private static void number(List<Step> steps) {
        boolean numbered = false;
        int number = 0;
        for (Step step : steps) {
            numbered |= step.number > 0;
            if (numbered && step.depth == 0 && !step.remark) {
                step.number = ++number;
            }
        }
    }

    private static String behind(Line source) {
        return source.mark + ": " + source.written + (source.behind.isEmpty() ? "" : "\n" + source.behind);
    }

    private static String heading(String part) {
        return part.substring(part.indexOf('\n') + 1);
    }

    private static String lower(String text) {
        return text.isEmpty() ? text : text.substring(0, 1).toLowerCase() + text.substring(1);
    }
}
