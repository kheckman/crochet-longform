package com.kheckman.crochetlongform.core;

import com.kheckman.crochetlongform.core.PatternText.Section;
import com.kheckman.crochetlongform.core.Translation.LineType;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Translates a whole pattern. The same text and options always give the same result. */
public final class Translator {
    private static final Pattern CHART = Pattern.compile(
            "\\b(stitch |symbol |crochet )?(charts?|diagrams?|graphs?)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern ITEM = Pattern.compile("^(\\d{1,3})[.):]\\s");
    private static final Pattern MORE_OF_ROW = Pattern.compile("^(ch|ss|sl st|sc|dc|tr|htr|hdc|\\d+\\s?(sc|dc|tr|htr|hdc|ch)|chain|turn|join|repeat|skip|work|in(to)? (the|next|each)|\\*)(\\b|\\d)", Pattern.CASE_INSENSITIVE);
    /** "Ch - chain", outside a list with a heading. */
    private static final Pattern MEANING = Pattern.compile("([A-Za-z]{1,5}|[Ss]l [Ss]t)\\s*(?:-|=|:)\\s*([A-Za-z -]{4,30})\\.?");
    private static final Pattern R_ROUND = Pattern.compile(
            "\\b(rounds?|rnds?|rds?|around|magic|mr)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern GLUED = Pattern.compile("(.*[.!)]) ([^.,;:*()\\[\\]]{2,40} (?:section|part|border|panel|stripe):)", Pattern.CASE_INSENSITIVE);
    /** "...on hook. front post double crochet (fpdc): Yarn over" is where the next stitch begins. */
    private static final Pattern NEXT_STITCH = Pattern.compile("(?<=[.)]) (?=[a-z][a-z ]{2,40} \\([a-z ]{1,30}\\): ?[A-Z])");
    /** A line that can only go on with the row above it. */
    private static final Pattern GOES_ON = Pattern.compile("(last|final) (st|sts|stitch|stitches|sc|hdc|dc|tr)\\b.*", Pattern.CASE_INSENSITIVE);
    private static final Pattern R_ROW = Pattern.compile("\\b(rows?|turn|across)\\b", Pattern.CASE_INSENSITIVE);

    private final Options options;
    private final Translation result = new Translation();
    private final Map<String, Issue> issues = new LinkedHashMap<>();
    private final Guide guide = new Guide();
    /** How many sizes the rows being read are for, and which of them was chosen. */
    private int sectionSizes;
    private int sectionSize = -1;
    /** True below a heading such as "S (M, L)" that leaves out the chosen size, up to the next heading. */
    private boolean otherSizes;
    private int otherLast;
    private final Set<Integer> forOthers = new HashSet<>();
    /** "BACK BODICE - make one" starts a new part, although it is no heading. */
    private static final Pattern NEW_PART = Pattern.compile("[A-Z]{4}[A-Z ]* ?[-\u2013\u2014(].{0,60}");
    private static final Pattern MAKE = Pattern.compile("(?i).{0,40}\\b(make|work) (one|two|\\d+)( for each.{0,30}| of these| pieces?)?[.:)]?");
    private static final Pattern REMINDER = Pattern.compile("(NOTE|TIP|STOP|IMPORTANT)\\b.*");
    private Glossary glossary;
    private final Map<Integer, RowParser.Draft> drafts = new LinkedHashMap<>();
    /** Lines with steps but no row number. */
    private final Set<Integer> unnumbered = new HashSet<>();
    /** The questions that each row raises, by its position. */
    private final Map<Integer, Map<String, Issue>> unclear = new LinkedHashMap<>();

    private Translator(Options options) {
        this.options = options;
    }

    public static Translation translate(String source, Options options) {
        return new Translator(options).run(source);
    }

    /** Built-in abbreviations and their meanings, in alphabetical order. */
    public static Map<String, String> known(Terms terms) {
        Map<String, String> known = new TreeMap<>();
        for (Entry entry : BuiltIn.all(terms).values()) {
            if (!entry.key.equals(entry.text) && !entry.key.startsWith("ext ")) {
                known.put(entry.key, entry.text);
            }
        }
        return known;
    }

    private static final class SourceLine {
        final Section section;
        /** True for an entry in a bulleted list. */
        final boolean item;
        String text;
        /** The first line of the text it came from, which names it in the user's decisions. */
        final String key;
        /** What the user said this line is, or null. */
        String choice;
        /** True if the row's name stood on a line of its own, so that its instructions can fill several. */
        boolean open;
        /** True for "3. Pull the thread" in a list of advice whose earlier numbers are no rows. */
        boolean advice;

        SourceLine(Section section, String text, boolean item) {
            this.item = item;
            this.section = section;
            this.text = text;
            this.key = Translation.ROW_CHOICE + text.toLowerCase();
        }

        /** True if the user said that this is a row, and it has a name to show for it. */
        boolean confirmed() {
            return Translation.IS_ROW.equals(choice) && PatternText.isRow(text);
        }

        boolean isRow() {
            return choice == null ? !advice && PatternText.isRow(text) : choice.equals(Translation.IS_ROW);
        }
    }

    private Translation run(String source) {
        List<SourceLine> lines = read(source);
        readLooseDefinitions(lines);
        guide.finish();
        String rows = rowText(lines);
        glossary = new Glossary(options, guide.meanings, guide.stitches, baseStitch(rows));
        joinParagraphs(lines);
        findSizes(source, lines);
        if (CHART.matcher(source.replaceAll("(?i)(siz(e|ing)|conversion) charts?", "")).find()) {
            result.notices.add("This pattern mentions a chart, graph or diagram. "
                    + "Charts can\u2019t be read yet, so check it for steps the text leaves out.");
        }

        String letterR = letterR(rows, lines);
        for (SourceLine line : lines) {
            translate(line, letterR);
            if (line.confirmed()) {
                forOthers.remove(result.lines.size() - 1);
            }
        }
        boolean counts = false;
        for (Map.Entry<Integer, RowParser.Draft> draft : drafts.entrySet()) {
            counts |= !unnumbered.contains(draft.getKey()) && draft.getValue().isLong();
        }
        for (Map.Entry<Integer, RowParser.Draft> draft : drafts.entrySet()) {
            Translation.Line row = draft.getValue().line(counts);
            row.unnumbered = unnumbered.contains(draft.getKey());
            row.otherSize = forOthers.contains(draft.getKey());
            row.rows = row.unnumbered ? 1 : rowCount(row.label);
            row.unclear.addAll(unclear.get(draft.getKey()).values());
            result.lines.set(draft.getKey(), row);
        }
        // Each line of the source became one line of the result.
        for (int i = 0; i < lines.size(); i++) {
            keepWritten(lines.get(i), result.lines.get(i));
        }
        List<Translation.Line> special = new ArrayList<>();
        for (Map.Entry<String, String> stitch : guide.descriptions.entrySet()) {
            if (stitch.getValue().length() <= 60) {
                special.add(Marks.line(LineType.ITEM, Piece.capital(stitch.getKey()) + ": " + prose(stitch.getValue()).toLowerCase()));
                special.get(special.size() - 1).written = Piece.capital(stitch.getKey()) + ": " + stitch.getValue();
                continue;
            }
            List<Translation.Step> steps = new ArrayList<>();
            // Long stitch descriptions are easier to follow one sentence at a time.
            for (String sentence : ended(prose(stitch.getValue())).split("(?<=[.!?])\\s+(?=[A-Z*])")) {
                steps.add(Marks.step(0, false, sentence));
            }
            Translation.Line notes = new Translation.Line(LineType.ROW, Piece.capital(stitch.getKey()), steps, "");
            notes.mark = notes.label;
            notes.written = stitch.getValue();
            special.add(notes);
        }
        if (!special.isEmpty()) {
            special.add(0, Marks.line(LineType.HEADING, "Stitch notes from the pattern"));
            special.get(0).written = special.get(0).steps.get(0).text;
            result.lines.addAll(0, special);
        }
        nameParts();
        References.writeOut(result, options.size < 0 || options.size >= result.sizes.size() ? "" : result.sizes.get(options.size));
        nameParts();
        for (Translation.Line line : result.lines) {
            line.rows = line.otherSize ? 0 : line.rows;
        }
        result.issues.addAll(issues.values());
        return result;
    }

    /** Keeps the designer's own words beside the written-out line. */
    private static void keepWritten(SourceLine from, Translation.Line to) {
        to.key = from.key;
        to.written = from.text;
        to.chosen = from.choice != null;
        if (to.unnumbered) {
            Matcher name = NAMED_STEPS.matcher(from.text);
            if (name.find()) {
                to.mark = name.group(1);
                to.written = from.text.substring(name.end()).trim();
            }
            return;
        }
        Matcher header = PatternText.ROW.matcher(from.text);
        if (to.rows > 0 && (from.choice == null || from.confirmed()) && header.find()) {
            to.mark = header.group().trim().replaceAll("[.:\\s-]+$", "");
            to.mark = to.mark.contains("(") ? to.mark : to.mark.replaceAll("[).:\\s-]+$", "");
            to.written = from.text.substring(header.end()).trim();
        }
    }

    // ---- Reading -----------------------------------------------------------------

    private List<SourceLine> read(String source) {
        List<SourceLine> lines = new ArrayList<>();
        Section section = Section.PATTERN;
        boolean gap = true;
        // The last number of a list that is not made of rows, or 0.
        int listed = 0;
        String[] raw = apart(source).split("\\r?\\n|\\r");
        for (int i = 0; i < raw.length; i++) {
            String text = Token.normalize(raw[i]);
            if (text.isEmpty()) {
                gap = true;
                continue;
            }
            String choice = options.decisions.get(Translation.ROW_CHOICE + text.toLowerCase());
            if (choice != null && !(choice.equals(Translation.JOINED) && lines.isEmpty())) {
                if (choice.equals(Translation.JOINED)) {
                    lines.get(lines.size() - 1).text += " " + text;
                } else {
                    section = choice.equals(Translation.IS_ROW) ? Section.PATTERN : section;
                    lines.add(new SourceLine(section, text, false));
                    lines.get(lines.size() - 1).choice = choice;
                }
                gap = false;
                continue;
            }
            Section named = PatternText.sectionOf(text);
            if (named != null) {
                section = named;
                String inline = text.contains(":") ? text.substring(text.indexOf(':') + 1).trim() : "";
                if (section == Section.GUIDE && !inline.isEmpty()) {
                    guide.read(inline, true);
                }
                if (section != Section.GUIDE) {
                    lines.add(new SourceLine(section, text, false));
                }
                gap = true;
                continue;
            }
            // "(Sc) x" above "1. Ch 1, turn" is one instruction that was broken across two lines.
            boolean broken = !gap && !lines.isEmpty() && text.matches("\\d.*") && PatternText.isRow(lines.get(lines.size() - 1).text)
                    && PatternText.unfinished(lines.get(lines.size() - 1).text);
            boolean row = !broken && PatternText.isRow(text);
            if (row) {
                section = Section.PATTERN;
            }
            if (section == Section.GUIDE) {
                // A line without "=" or ":" after a blank line or above a row is the next part of the pattern.
                boolean aboveRow = i + 1 < raw.length && PatternText.isRow(Token.normalize(raw[i + 1]));
                if (!isPart(text) && !(aboveRow && !text.matches(".*[=:(-].*")) && guide.read(text, gap)) {
                    gap = false;
                    continue;
                }
                section = Section.PATTERN;
            }
            if (!row && section == Section.PATTERN && isMeaning(text) && guide.read(text, false)) {
                gap = false;
                continue;
            }
            SourceLine last = lines.isEmpty() ? null : lines.get(lines.size() - 1);
            // Some pages put "Row 1" on a line of its own, above the instructions.
            boolean bare = last != null && last.choice == null && !row && section == Section.PATTERN && last.section == section && isBareHeader(last.text);
            boolean more = last != null && last.open && last.choice == null && !row && section == Section.PATTERN && last.section == section
                    && MORE_OF_ROW.matcher(text).find() && !text.endsWith(":") && text.length() < 400;
            if (bare) {
                last.open = true;
                last.text = last.text.replaceAll("[.:)\\s-]+$", "") + ": " + text;
            } else if (more) {
                last.text += (last.text.matches(".*[.!?]") ? " " : ". ") + text;
            } else if (!gap && !row && last != null && last.section == section && section == Section.PATTERN && continues(last.text, text)) {
                last.text += " " + text;
            } else {
                lines.add(new SourceLine(section, text, raw[i].trim().matches("(?s)[\\u2022\\u25CF\\u25AA\\u25E6\\u2023-]\\s.*")));
            }
            Matcher item = ITEM.matcher(text);
            if (item.find()) {
                int number = Integer.parseInt(item.group(1));
                SourceLine added = lines.get(lines.size() - 1);
                added.advice = row && number > 1 && number == listed + 1;
                listed = row && !added.advice ? 0 : number;
            }
            gap = false;
        }
        return lines;
    }

    /**
     * Some designers write a long row as several paragraphs and end with its stitch count. Everything from the row
     * to that count is the row. Without a count it is not certain where the row ends, so nothing is joined.
     */
    private void joinParagraphs(List<SourceLine> lines) {
        for (int i = 0; i < lines.size(); i++) {
            SourceLine row = lines.get(i);
            if (row.choice != null || row.advice || row.section != Section.PATTERN || !PatternText.isRow(row.text) || row.text.endsWith(":")
                    || TOTAL.matcher(row.text).find() || ENDS_IN_COUNT.matcher(row.text).find()) {
                continue;
            }
            int last = 0;
            for (int j = i + 1; j < lines.size() && j <= i + 5 && last == 0; j++) {
                SourceLine next = lines.get(j);
                if (next.choice != null || next.item || next.section != Section.PATTERN || PatternText.isRow(next.text) || next.text.length() > 600) {
                    break;
                }
                if (ONLY_COUNT.matcher(next.text).matches()) {
                    last = j;
                } else if (isHeading(next.text) || NEW_PART.matcher(next.text).matches() || MAKE.matcher(next.text).matches()
                        || NAMED_STEPS.matcher(next.text).find() || !Sizes.section(next.text).isEmpty()) {
                    break;
                }
            }
            for (int j = i + 1; j <= last; j++) {
                row.text += (row.text.matches(".*[.!?]") ? " " : ". ") + lines.remove(i + 1).text;
            }
        }
    }

    /** True for "Ch - chain" if that is what ch means anyway. */
    private static boolean isMeaning(String text) {
        Matcher m = MEANING.matcher(text);
        if (!m.matches()) {
            return false;
        }
        for (Terms terms : Terms.values()) {
            Entry entry = BuiltIn.get(terms, m.group(1).toLowerCase());
            if (entry != null && m.group(2).trim().toLowerCase().startsWith(entry.text.split(" ")[0])) {
                return true;
            }
        }
        return false;
    }

    /** Gives "Lace section:" its own line again where a PDF left it at the end of a row. */
    private String apart(String source) {
        StringBuilder out = new StringBuilder();
        for (String line : source.split("\\r?\\n|\\r", -1)) {
            String text = Token.normalize(line);
            Matcher title = GLUED.matcher(text);
            boolean glued = title.matches() && PatternText.isRow(text)
                    && !options.decisions.containsKey(Translation.ROW_CHOICE + text.toLowerCase());
            out.append(out.length() == 0 ? "" : "\n").append(glued ? title.group(1) + "\n" + title.group(2)
                    : PatternText.isRow(text) ? line : NEXT_STITCH.matcher(line).replaceAll("\n"));
        }
        return out.toString();
    }

    private static boolean isBareHeader(String text) {
        Matcher header = PatternText.ROW.matcher(text);
        return header.find() && header.end() == text.length() && header.group("item") == null;
    }

    /** True if a line was wrapped in the middle of an instruction. */
    private static boolean continues(String before, String text) {
        if (!PatternText.isRow(before) || PatternText.isTitle(before, text)) {
            return false;
        }
        if (PatternText.unfinished(before) || GOES_ON.matcher(text).matches()
                || before.matches("(?i).*\\b(ch|chain|sk|skip)") && text.matches("\\d.*")) {
            return true;
        }
        int open = 0;
        for (char c : before.toCharArray()) {
            open += "([".indexOf(c) >= 0 ? 1 : ")]".indexOf(c) >= 0 ? -1 : 0;
        }
        boolean ended = before.matches(".*([.!]|\\(\\d[^)]*\\)|\\[\\d[^\\]]*\\])");
        return open > 0 || !ended && text.matches("[a-z(*\\[].*")
                || text.matches("\\((\\d+[^)]{0,20})\\)\\.?") && !ended;
    }

    /** Finds definitions anywhere else on the page, for abbreviations that the rows use. */
    private void readLooseDefinitions(List<SourceLine> lines) {
        Set<String> used = new HashSet<>();
        for (SourceLine line : lines) {
            if (line.isRow()) {
                for (Token token : Token.read(line.text)) {
                    used.add(token.text.toLowerCase());
                }
            }
        }
        lines.removeIf(line -> line.section != Section.MATERIALS && line.choice == null && !PatternText.isRow(line.text)
                && guide.readLoose(line.text, used));
    }

    /** Only instruction lines, so prose does not affect decisions about stitches. */
    private String rowText(List<SourceLine> lines) {
        StringBuilder out = new StringBuilder();
        for (SourceLine line : lines) {
            if (line.section == Section.PATTERN) {
                out.append(line.text).append('\n');
            }
        }
        return out.toString();
    }

    /** The one plain stitch the pattern uses, or null if there are none or several. */
    private String baseStitch(String rows) {
        Set<String> found = new LinkedHashSet<>();
        for (Token token : Token.read(rows)) {
            String key = token.text.toLowerCase();
            if (token.type == Token.Type.WORD && BuiltIn.BASIC.get(options.terms).contains(key)) {
                found.add(key);
            }
        }
        return found.size() == 1 ? BuiltIn.get(options.terms, found.iterator().next()).text : null;
    }

    private static final Pattern TOTAL = Pattern.compile("(?i)[.,;]?\\s*\\btotal (?:stitch count|stitches|sts)(?<before> including [^=:.]{3,80}?)?\\s*[=:]\\s*"
            + "(?<count>\\d[\\d(), ]*)(?<after>,? ?(?:including|includes|counting) [^.]{3,100})?(?=\\s*(?:\\.|$))");
    private static final Pattern ONLY_COUNT = Pattern.compile("(?i)total (stitch count|stitches|sts)[^=:.]{0,80}[=:] *\\d[^.]{0,120}\\.?|[(<\\[]?\\d[\\d(), ]*(sts|stitches)( total)?[)>\\]]?\\.?");
    private static final Pattern ENDS_IN_COUNT = Pattern.compile("[(<\\[=-] ?\\d[\\d(), ]*[A-Za-z ]*[)>\\]]*\\.?$");
    private static final Pattern ROW_SIZES = Pattern.compile("\\(\\d[\\d(), ]*\\)\\s*(?:[.:-]+\\s*|$)");
    private static final Pattern PART = Pattern.compile("[A-Z][a-z]+( [A-Za-z]+)? [Ss]ize|[A-Z][A-Za-z ]{0,40} ([Pp]attern )?[Ii]nstructions");
    private static final Pattern NAMED_STEPS = Pattern.compile("^([A-Za-z][A-Za-z ]{1,48}?): +");
    private static final Pattern NOT_STEPS = Pattern.compile("(?i).*\\b(note|notes|tip|tips|hint|gauge|size|sizes|option|optional|example|video|tutorial|stitch|abbreviations?|reminder|important|edit|variation|alternative)\\b.*");
    private static final Pattern REMARK = Pattern.compile("(?i)\\b(i|i'm|i've|you'll|you've|recommend|video|tutorial|for example|remember|if you|you can|you may|you should)\\b");
    private static final Pattern REPEATED = Pattern.compile("\\s*\\(([A-Za-z][A-Za-z -]{0,7})\\)");
    private static final Pattern SIZE_LIST = Pattern.compile("\\b\\d{1,4} ?\\(\\d[\\d, ]*\\)(?: ?\\(\\d[\\d, ]*\\))?");

    private void findSizes(String source, List<SourceLine> lines) {
        int most = 1;
        for (SourceLine line : lines) {
            if (line.section == Section.PATTERN) {
                List<Token> tokens = Token.read(line.text);
                Sizes.merge(tokens);
                most = Math.max(most, Sizes.count(tokens));
            }
        }
        if (most > 1) {
            result.sizes.addAll(Sizes.names(source.split("\\r?\\n|\\r"), most));
        }
    }

    /** What "R" stands for in "R3". Asks if the pattern does not show it. */
    private String letterR(String rows, List<SourceLine> lines) {
        SourceLine example = null;
        for (SourceLine line : lines) {
            if (example == null && line.text.matches("(?i)r\\s?\\d+.*") && PatternText.isRow(line.text)) {
                example = line;
            }
        }
        if (example == null) {
            return "";
        }
        String chosen = options.patternEdits.get("r");
        Entry.Source source = Entry.Source.PATTERN_EDIT;
        if (chosen == null) {
            chosen = guide.meanings.get("r");
            source = Entry.Source.PATTERN_GUIDE;
        }
        if (chosen == null) {
            boolean round = R_ROUND.matcher(rows).find();
            boolean row = R_ROW.matcher(rows).find();
            source = Entry.Source.BUILT_IN;
            chosen = round == row ? null : round ? "round" : "row";
        }
        if (chosen == null) {
            issues.put("r", new Issue("r", "R", example.text, "R can mean row or round, and this pattern doesn\u2019t show which.", false)
                    .means("Round", "round").means("Row", "row"));
            return Marks.mark("R");
        }
        result.glossary.put("r", new Entry("r", chosen, Entry.Kind.PLAIN, source));
        return chosen;
    }

    // ---- Writing -----------------------------------------------------------------

    private void translate(SourceLine line, String letterR) {
        if (line.choice != null && !line.confirmed()) {
            String text = isInstruction(line.text) ? sentences(line.text) : prose(line.text);
            Translation.Line plain = Marks.line(LineType.TEXT, text);
            if (line.isRow()) {
                plain = new Translation.Line(LineType.ROW, "Added row", plain.steps, "");
                plain.rows = 1;
            }
            result.lines.add(plain);
            return;
        }
        if (line.section == Section.MATERIALS) {
            result.lines.add(Marks.line(PatternText.sectionOf(line.text) != null && line.text.matches(".*[A-Za-z]:?")
                    && line.text.length() < 40 ? LineType.HEADING : LineType.ITEM, line.text));
            return;
        }
        List<String> section = result.sizes.size() > 1 ? Sizes.section(line.text) : new ArrayList<>();
        if (!section.isEmpty()) {
            sectionSizes = section.size();
            sectionSize = options.size < 0 ? -1 : section.indexOf(result.sizes.get(options.size).toUpperCase());
            otherSizes = options.size >= 0 && sectionSize < 0;
            otherLast = 0;
            result.lines.add(Marks.line(LineType.HEADING, otherSizes ? line.text + " - not your size" : line.text));
            return;
        }
        otherSizes &= PatternText.isRow(line.text) || REMINDER.matcher(line.text).matches()
                || !NEW_PART.matcher(line.text).matches() && !MAKE.matcher(line.text).matches();
        Matcher header = PatternText.ROW.matcher(line.text);
        if (!line.advice && PatternText.isRow(line.text) && header.find()) {
            String label = label(header, letterR);
            int from = header.end();
            Matcher sizes = ROW_SIZES.matcher(line.text).region(from, line.text.length());
            if (label.contains(" to ") && header.group("side") == null && sizes.lookingAt()) {
                // "Rows 4-20 (22, 24): " ends at a different row for each size.
                String[] last = sizes.group().replaceAll("\\D+", " ").trim().split(" ");
                int cut = label.lastIndexOf(' ') + 1;
                String[] all = new String[last.length + 1];
                all[0] = label.substring(cut);
                System.arraycopy(last, 0, all, 1, last.length);
                label = label.substring(0, cut) + Sizes.show(all, pick(all.length));
                from = sizes.end();
            }
            addRow(line.text.substring(from), label);
            return;
        }
        if (isHeading(line.text)) {
            otherSizes = false;
            result.lines.add(Marks.line(LineType.HEADING, line.text));
            return;
        }
        Matcher named = NAMED_STEPS.matcher(line.text);
        boolean advice = REMARK.matcher(line.text).find() || named.find() && NOT_STEPS.matcher(named.group(1)).matches();
        // In "Ch 20 (24)" the second number is for another size.
        boolean sized = result.sizes.size() > 1 && line.text.matches("(?i)(ch|chain) \\d+ ?\\(\\d[\\d, ]*\\)\\.?");
        boolean instruction = line.section == Section.PATTERN && !advice && !sized && isInstruction(line.text);
        String steps = line.section == Section.PATTERN && !advice && !sized && !line.item && !line.advice ? stepsName(line.text, instruction) : null;
        if (steps != null) {
            unnumbered.add(result.lines.size());
            Matcher name = NAMED_STEPS.matcher(line.text);
            addRow(name.find() ? line.text.substring(name.end()) : line.text, steps);
            return;
        }
        result.lines.add(Marks.line(line.item ? LineType.ITEM : LineType.TEXT, instruction ? sentences(line.text) : prose(line.text)));
    }

    /**
     * What to call a paragraph of steps that has no row number: "Top" for "TOP: sc across...", "Steps" for
     * "Chain 14, sl st in the next ch...". Returns null for advice and anything that is not a list of steps.
     */
    private String stepsName(String text, boolean instruction) {
        Matcher name = NAMED_STEPS.matcher(text);
        boolean named = name.find();
        String body = named ? text.substring(name.end()) : text;
        if (text.length() > 900) {
            return null;
        }
        int actions = 0;
        boolean starts = false;
        int words = 0;
        for (Token token : Token.read(body)) {
            Entry entry = token.type == Token.Type.WORD ? glossary.find(token.text) : null;
            boolean action = entry != null && (entry.kind == Entry.Kind.STITCH || entry.kind == Entry.Kind.INCREASE || entry.kind == Entry.Kind.DECREASE
                    || entry.kind == Entry.Kind.CHAIN || entry.kind == Entry.Kind.POST || entry.kind == Entry.Kind.SKIP);
            action |= token.isAny("chain", "slip") && words == 0;
            actions += action ? 1 : 0;
            starts |= action && words == 0;
            words += token.type == Token.Type.WORD ? 1 : 0;
        }
        // "SIDE: Working down the side, sc evenly..." can be wordy, because its name already sets it apart.
        if (named ? actions < 2 || words > 15 * actions : actions < (instruction ? 3 : 5) || words > 12 * actions || !starts) {
            return null;
        }
        String label = named ? prose(name.group(1)) : "Steps";
        return label.equals(label.toUpperCase()) ? Piece.capital(label.toLowerCase()) : label;
    }

    /** Adds a row, which is laid out once every row has been read, so that they all use the same wording. */
    private void addRow(String source, String label) {
        Map<String, Issue> found = new LinkedHashMap<>();
        // Quotes around a word, as in: the last "stitch." only get in the way.
        String text = untangle(source).replaceAll("([!?])(?=\\s)", ".").replaceAll("\"(\\w+)([.,]?)\"", "$1$2")
                .replaceAll("(?i)(\\(approx[^)]*\\)) (or (?:until )?your desired (?:height|length|size|width))", "$2 $1")
                .replaceFirst("(?i)^\\s*(rows?|rounds?|rnds?) (\\d+)\\.(?=\\s|$)", "Repeat $1 $2.");
        String note = null;
        Matcher total = TOTAL.matcher(text);
        if (total.find()) {
            // "Total stitch count = 27 (30), including ch 2 as one stitch" is the row's count, wherever it stands.
            note = total.group("before") != null ? total.group("before") : total.group("after");
            text = text.substring(0, total.start()) + ". " + text.substring(total.end()).replaceFirst("^\\s*\\.", "") + " (" + total.group("count").replaceAll("\\D+", " ").trim().replace(" ", ", ") + ")";
        }
        RowParser.Draft draft = parser(text, found).row(Marks.strip(label));
        if (note != null) {
            draft.note(prose(note.trim().replaceFirst("(?i)^,?\\s*(including|includes|counting)", "The count includes")));
        }
        drafts.put(result.lines.size(), draft);
        int number = firstNumber(label);
        // Numbers that start again belong to the next part, even if nothing else says so.
        otherSizes &= number == 0 || number > otherLast;
        otherLast = number == 0 ? otherLast : number;
        if (otherSizes) {
            forOthers.add(result.lines.size());
        }
        if (!Marks.strip(label).equals(label)) {
            found.put("r", issues.get("r"));
        }
        unclear.put(result.lines.size(), found);
        found.forEach(issues::putIfAbsent);
        result.lines.add(null);
    }

    /** Gives each row the heading above it, and starts a new part when the numbers start again. */
    private void nameParts() {
        String heading = "";
        int part = 1;
        int last = 0;
        for (Translation.Line line : result.lines) {
            if (line.type == LineType.HEADING) {
                heading = line.steps.get(0).text.replaceAll(":$", "");
            } else if (line.rows > 0) {
                int number = firstNumber(line.label);
                part += number > 0 && number <= last ? 1 : 0;
                last = number > 0 ? number : last;
                line.part = part + "\n" + heading;
            }
        }
    }

    private static int firstNumber(String label) {
        Matcher number = Pattern.compile("\\d{1,6}").matcher(label);
        return number.find() ? Integer.parseInt(number.group()) : 0;
    }

    /** 4 for "Rows 5 to 8", 3 for "Rows 2, 4 and 6", otherwise 1. */
    private static int rowCount(String label) {
        Matcher range = Pattern.compile("(\\d{1,6}) to (\\d{1,6})").matcher(label);
        int count = 0;
        String rest = label.replaceAll(" \\(.*", "");
        while (range.find()) {
            count += Math.max(1, Integer.parseInt(range.group(2)) - Integer.parseInt(range.group(1)) + 1);
            rest = rest.replace(range.group(), "");
        }
        Matcher single = Pattern.compile("\\d+").matcher(rest);
        while (single.find()) {
            count++;
        }
        return Math.max(1, count);
    }

    private static String ended(String text) {
        return text.matches("(?s).*[.!?)]") ? text : text + ".";
    }

    private String sentences(String text) {
        return parser(text, issues).sentences();
    }

    private RowParser parser(String text, Map<String, Issue> issues) {
        List<Token> tokens = Token.read(text);
        tokens.removeIf(t -> (t.type == Token.Type.WORD || t.type == Token.Type.SYMBOL)
                && Issue.IGNORE.equals(options.decisions.get(t.text.toLowerCase())));
        Sizes.merge(tokens);
        return new RowParser(text, tokens, glossary, options, result, issues, this::pick);
    }

    /** Which of {@code count} numbers is for the chosen size, or -1 to show them all. */
    private int pick(int count) {
        return count == result.sizes.size() ? options.size : count == sectionSizes ? sectionSize : -1;
    }

    /** Takes out "(ch)" in "chain (ch) 4", which only repeats the word before it. */
    private String untangle(String text) {
        Matcher m = REPEATED.matcher(text);
        StringBuilder out = new StringBuilder();
        int from = 0;
        while (m.find()) {
            Entry entry = glossary.find(m.group(1));
            if (entry != null && text.substring(0, m.start()).toLowerCase().matches("(?s)(.*\\W)?" + Pattern.quote(entry.text.toLowerCase()) + "(s|es)?")) {
                out.append(text, from, m.start());
                from = m.end();
            }
        }
        return out.append(text.substring(from)).toString();
    }

    /** Leaves only the chosen size in "Chain 66 (74, 82)". */
    private String chosen(String text) {
        if (options.size < 0) {
            return text;
        }
        Matcher list = SIZE_LIST.matcher(text);
        StringBuilder out = new StringBuilder();
        int from = 0;
        while (list.find()) {
            String[] numbers = list.group().replaceAll("\\D+", " ").trim().split(" ");
            int size = pick(numbers.length);
            if (size >= 0 && numbers.length > 1) {
                out.append(text, from, list.start()).append(numbers[size]);
                from = list.end();
            }
        }
        return out.append(text.substring(from)).toString();
    }

    /** Ordinary sentences keep their wording, with known abbreviations spelled out. */
    private String prose(String source) {
        String text = chosen(untangle(source));
        StringBuilder out = new StringBuilder();
        int from = 0;
        for (Token token : Token.read(text)) {
            Entry entry = token.type == Token.Type.WORD ? glossary.find(token.text) : null;
            boolean spelledOut = entry == null || BuiltIn.isEnglish(token.text) || entry.key.equals(entry.text);
            if (!spelledOut) {
                result.glossary.putIfAbsent(entry.key, entry);
                boolean first = token.start == 0 || text.substring(0, token.start).matches("(?s).*[.!?:]\\s+");
                // "2tr" has no space of its own.
                String space = token.start > 0 && Character.isDigit(text.charAt(token.start - 1)) ? " " : "";
                out.append(text, from, token.start).append(space).append(first ? Piece.capital(entry.text) : entry.text);
                from = token.end;
            }
        }
        return Piece.capital(out.append(text.substring(from)).toString());
    }

    private static String label(Matcher header, String letterR) {
        String side = header.group("side") == null ? "" : " (" + (header.group("side").toLowerCase().matches("\\((rs|right side)\\)")
                ? "right side" : "wrong side") + ")";
        if (header.group("item") != null) {
            return header.group("item") + side;
        }
        if (header.group("other") != null) {
            String text = header.group("other").toLowerCase().replaceAll("rnd", "round");
            return Piece.capital(text) + side;
        }
        String word = header.group("word").toLowerCase();
        String zone = header.group("zone") == null ? "" : header.group("zone").toLowerCase() + " ";
        String name = word.equals("r") ? letterR : word.startsWith("ro") && word.contains("w") ? "row" : "round";
        String numbers = header.group("nums").toLowerCase().replaceAll("rows?|rounds?|rnds?|rds?|r(?=\\s*\\d)", "")
                .replaceAll("\\s*(-|\\bto\\b|\\bthrough\\b|\\bthru\\b)\\s*", " to ")
                .replaceAll("\\s*(&|\\band\\b)\\s*", " and ").replaceAll("\\s+", " ").trim();
        boolean several = !numbers.matches("\\d+");
        return Piece.capital(zone + name) + (several ? "s " : " ") + numbers + side;
    }

    /** True for "S (M, L)", "Baby size" and "Hat instructions", which start a part of the pattern. */
    private static boolean isPart(String text) {
        return Sizes.isNames(text) || PART.matcher(text).matches();
    }

    private boolean isHeading(String text) {
        if (isPart(text)) {
            return true;
        }
        if (text.length() > 50 || text.matches(".*[.,;*\\[].*|(?i)fig(ure)?s? .*")) {
            return false;
        }
        if (PatternText.sectionOf(text) != null || text.endsWith(":")) {
            return true;
        }
        for (Token token : Token.read(text)) {
            Entry entry = token.type == Token.Type.WORD ? glossary.find(token.text) : null;
            if (entry != null && !entry.key.equals(entry.text) || token.type == Token.Type.WORD
                    && !Character.isUpperCase(token.text.charAt(0)) && !token.isAny("make", "and", "of", "the", "with", "for", "in", "x")) {
                return false;
            }
        }
        return Character.isUpperCase(text.charAt(0));
    }

    /** True if the line gives stitches to work, rather than describing something. */
    private boolean isInstruction(String text) {
        List<Token> tokens = Token.read(text);
        int stitches = 0;
        int words = 0;
        for (Token token : tokens) {
            if (token.type == Token.Type.WORD) {
                words++;
                Entry entry = glossary.find(token.text);
                boolean scan = token.text.matches("(?i)5c|h?d0|5ts?");
                stitches += scan || entry != null && !BuiltIn.isEnglish(token.text) ? 1 : 0;
            }
        }
        return stitches > 0 && stitches * 5 >= words;
    }
}
