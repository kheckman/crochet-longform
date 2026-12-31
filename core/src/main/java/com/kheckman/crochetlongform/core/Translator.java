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
    private static final Pattern R_ROUND = Pattern.compile(
            "\\b(rounds?|rnds?|rds?|around|magic|mr)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern R_ROW = Pattern.compile("\\b(rows?|turn|across)\\b", Pattern.CASE_INSENSITIVE);

    private final Options options;
    private final Translation result = new Translation();
    private final Map<String, Issue> issues = new LinkedHashMap<>();
    private final Guide guide = new Guide();
    private Glossary glossary;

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
        String text;

        SourceLine(Section section, String text) {
            this.section = section;
            this.text = text;
        }
    }

    private Translation run(String source) {
        List<SourceLine> lines = read(source);
        readLooseDefinitions(lines);
        guide.finish();
        String rows = rowText(lines);
        glossary = new Glossary(options, guide.meanings, guide.stitches, baseStitch(rows));
        findSizes(source, lines);
        if (CHART.matcher(source).find()) {
            result.notices.add("This pattern mentions a chart, graph or diagram. "
                    + "Charts can\u2019t be read yet, so check it for steps the text leaves out.");
        }

        String letterR = letterR(rows, lines);
        for (SourceLine line : lines) {
            translate(line, letterR);
        }
        List<Translation.Line> special = new ArrayList<>();
        for (Map.Entry<String, String> stitch : guide.descriptions.entrySet()) {
            special.add(Marks.line(LineType.TEXT, Piece.capital(stitch.getKey()) + ": " + ended(prose(stitch.getValue()))));
        }
        if (!special.isEmpty()) {
            special.add(0, Marks.line(LineType.HEADING, "Stitch notes from the pattern"));
            result.lines.addAll(0, special);
        }
        result.issues.addAll(issues.values());
        return result;
    }

    // ---- Reading -----------------------------------------------------------------

    private List<SourceLine> read(String source) {
        List<SourceLine> lines = new ArrayList<>();
        Section section = Section.PATTERN;
        boolean gap = true;
        String[] raw = source.split("\\r?\\n|\\r");
        for (int i = 0; i < raw.length; i++) {
            String text = Token.normalize(raw[i]);
            if (text.isEmpty()) {
                gap = true;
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
                    lines.add(new SourceLine(section, text));
                }
                gap = true;
                continue;
            }
            boolean row = PatternText.isRow(text);
            if (row) {
                section = Section.PATTERN;
            }
            if (section == Section.GUIDE) {
                // A line without "=" or ":" after a blank line or above a row is the next part of the pattern.
                boolean aboveRow = i + 1 < raw.length && PatternText.isRow(Token.normalize(raw[i + 1]));
                if (!(aboveRow && !text.matches(".*[=:(-].*")) && guide.read(text, gap)) {
                    gap = false;
                    continue;
                }
                section = Section.PATTERN;
            }
            SourceLine last = lines.isEmpty() ? null : lines.get(lines.size() - 1);
            // Some pages put "Row 1" on a line of its own, above the instructions.
            boolean bare = last != null && !row && section == Section.PATTERN && last.section == section && isBareHeader(last.text);
            if (bare) {
                last.text = last.text.replaceAll("[.:)\\s-]+$", "") + ": " + text;
            } else if (!gap && !row && last != null && last.section == section && section == Section.PATTERN && continues(last.text, text)) {
                last.text += " " + text;
            } else {
                lines.add(new SourceLine(section, text));
            }
            gap = false;
        }
        return lines;
    }

    private static boolean isBareHeader(String text) {
        Matcher header = PatternText.ROW.matcher(text);
        return header.find() && header.end() == text.length() && header.group("item") == null;
    }

    /** True if a line was wrapped in the middle of an instruction. */
    private static boolean continues(String before, String text) {
        if (!PatternText.isRow(before)) {
            return false;
        }
        if (before.matches(".*[,;*\\[(-]") || before.matches("(?i).*\\b(in|into|and|then|next|from|to|of|the|x|rep)")) {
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
            if (PatternText.isRow(line.text)) {
                for (Token token : Token.read(line.text)) {
                    used.add(token.text.toLowerCase());
                }
            }
        }
        lines.removeIf(line -> line.section != Section.MATERIALS && !PatternText.isRow(line.text)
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
        if (line.section == Section.MATERIALS) {
            result.lines.add(Marks.line(PatternText.sectionOf(line.text) != null && line.text.matches(".*[A-Za-z]:?")
                    && line.text.length() < 40 ? LineType.HEADING : LineType.TEXT, line.text));
            return;
        }
        Matcher header = PatternText.ROW.matcher(line.text);
        if (PatternText.isRow(line.text) && header.find()) {
            String label = label(header, letterR);
            String body = sentences(line.text.substring(header.end()));
            result.lines.add(Marks.line(LineType.ROW, body.isEmpty() ? label : label + ": " + body));
            return;
        }
        if (isHeading(line.text)) {
            result.lines.add(Marks.line(LineType.HEADING, line.text));
            return;
        }
        boolean instruction = line.section == Section.PATTERN && isInstruction(line.text);
        result.lines.add(Marks.line(LineType.TEXT, instruction ? sentences(line.text) : prose(line.text)));
    }

    private static String ended(String text) {
        return text.matches("(?s).*[.!?)]") ? text : text + ".";
    }

    private String sentences(String text) {
        List<Token> tokens = Token.read(text);
        tokens.removeIf(t -> (t.type == Token.Type.WORD || t.type == Token.Type.SYMBOL)
                && Issue.IGNORE.equals(options.decisions.get(t.text.toLowerCase())));
        Sizes.merge(tokens);
        return new RowParser(text, tokens, glossary, options, result, issues).sentences();
    }

    /** Ordinary sentences keep their wording, with known abbreviations spelled out. */
    private String prose(String text) {
        StringBuilder out = new StringBuilder();
        int from = 0;
        for (Token token : Token.read(text)) {
            Entry entry = token.type == Token.Type.WORD ? glossary.find(token.text) : null;
            boolean spelledOut = entry == null || BuiltIn.isEnglish(token.text) || entry.key.equals(entry.text);
            if (!spelledOut) {
                result.glossary.putIfAbsent(entry.key, entry);
                out.append(text, from, token.start).append(entry.text);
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
        String name = word.equals("r") ? letterR : word.startsWith("ro") && word.contains("w") ? "row" : "round";
        String numbers = header.group("nums").toLowerCase().replaceAll("rows?|rounds?|rnds?|rds?|r(?=\\s*\\d)", "")
                .replaceAll("\\s*(-|\\bto\\b|\\bthrough\\b|\\bthru\\b)\\s*", " to ")
                .replaceAll("\\s*(&|\\band\\b)\\s*", " and ").replaceAll("\\s+", " ").trim();
        boolean several = !numbers.matches("\\d+");
        return Piece.capital(name) + (several ? "s " : " ") + numbers + side;
    }

    private boolean isHeading(String text) {
        if (text.length() > 50 || text.matches(".*[.,;*\\[].*")) {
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
