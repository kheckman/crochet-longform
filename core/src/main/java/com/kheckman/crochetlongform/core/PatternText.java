package com.kheckman.crochetlongform.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds the pattern inside a longer text, and sorts its lines into sections. */
public final class PatternText {
    enum Section { PATTERN, GUIDE, MATERIALS, NOTES }

    static final Pattern ROW = Pattern.compile(
            "^(?:(?:(?<zone>border|edging|trim|body|brim|band|sleeve|hem|crown|cuff|ribbing) )?(?<word>rows?|rounds?|rnds?|rds?|r)\\.?\\s*#?(?<nums>\\d+(?:\\s*(?:-|,|&|to|and|through|thru)\\s*(?:rows?|rounds?|rnds?|rds?|r)?\\s*\\d+\\b"
            // "Rnd 1 - 6 sc" is round 1 with 6 stitches, not rounds 1 to 6.
            + "(?!\\s*(?:sc|hdc|dc|tr|htr|dtr|ch|sl|inc|dec|sts?|x)\\b))*)(?:\\s+(?:and on(?:wards?)?|and up|onwards?)\\b)?"
            + "|(?<other>(?:next|foundation|set-?up|first|last|joining|border|edging) (?:rows?|rounds?|rnds?))"
            + "|(?<item>\\d{1,3})(?=[.):]\\s))"
            + "\\s*(?<side>\\((?:rs|ws|right side|wrong side)\\))?\\s*(?:[.):-]+\\s*|(?=[\\s(\\[*])|$)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern GUIDE = heading("(crochet )?abbreviations?( used| key| list)?|(crochet )?(terms|stitches) (and|&) abbreviations|abbreviations,? (and|&|stitches|terms).{0,30}|(terms|stitches) used|legend|definitions|stitch (guide|key|abbreviations)|special stitch(es)?( used)?|stitches( used| required| needed)?\\.?|key|glossary");
    private static final Pattern MATERIALS = heading("materials?( needed| list)?|supplies|you will need|what you.ll need|yarn|hook|gauge|tension|sizes?|finished (sizes?|measurements)|measurements|skill level");
    private static final Pattern NOTES = heading("(pattern |general )?notes?|tips|terminology");
    private static final Pattern START = heading("(free )?(crochet )?pattern|(pattern )?instructions|directions|(the )?pattern");
    private static final Pattern STOP = Pattern.compile(
            "^(\\d+ )?(comments?|responses|thoughts on|leave a (reply|comment)|related (posts|patterns)|you (may|might) also (like|enjoy)|"
            + "more (free )?patterns|share this|reader interactions|about the author|did you make this|post navigation|"
            + "previous post|next post|filed under|tagged|primary sidebar|footer|privacy policy|sign up|subscribe|join (my|our) (newsletter|mailing)|copyright|\u00A9)\\b.*",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern NOISE = Pattern.compile(
            "^(advertisements?|ads?|sponsored|report this ad|jump to (recipe|pattern)|print( (recipe|pattern))?|pin( it| recipe| this)?|save|share|tweet|"
            + "facebook|pinterest|instagram|email|menu|search|skip to content|home|continue reading|read more|"
            + "accept( all)?( cookies)?|reject( all)?|manage (cookies|preferences)|scroll (down )?(to|for).*|click here.*|"
            + ".*\\b(affiliate links?|we use cookies|cookie (policy|settings)|ad-free|purchase the pdf|buy the pdf)\\b.*)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern FINISH = Pattern.compile(
            "\\b(fasten off|weave in|finish off|sew|stuff|fo|(desired|preferred) (size|length|width|height))\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern ALONE = Pattern.compile("(?i)(rows?|rounds?|rnds?) \\d{1,3}\\s*[:.-]?");
    private static final Pattern MATERIALS_ALONE = Pattern.compile("(?i)(materials|supplies|you will need|what you need|materials needed):?");
    private static final Pattern STITCHES = Pattern.compile(
            "\\b\\d*(sc|hdc|dc|htr|tr|ch|sl st|inc|dec|sts?|rep|mr|ch\\d+|sc\\d+tog|(?:single|double|treble) crochet|stitch(?:es)?|chain)\\b", Pattern.CASE_INSENSITIVE);

    private static final Pattern UNFINISHED = Pattern.compile(
            "(?i).*([,;*\\[(]|[^-]-|\\b(in|into|and|then|next|from|to|of|the|x|rep|each|with))");

    /** The part of the text that looks like the pattern, and how many lines were left out. */
    public static final class Isolated {
        public final String text;
        public final int removed;

        Isolated(String text, int removed) {
            this.text = text;
            this.removed = removed;
        }
    }

    private PatternText() {
    }

    private static Pattern heading(String names) {
        return Pattern.compile("(?:" + names + ")\\s*(?:\\([^)]*\\)\\s*)?(?::.*|)", Pattern.CASE_INSENSITIVE);
    }

    static Section sectionOf(String line) {
        String text = line.replaceAll("^[#*_\\s]+|[#*_\\s]+$", "");
        if (GUIDE.matcher(text).matches()) {
            return Section.GUIDE;
        }
        if (MATERIALS.matcher(text).matches()) {
            return Section.MATERIALS;
        }
        if (NOTES.matcher(text).matches()) {
            return Section.NOTES;
        }
        return START.matcher(text).matches() ? Section.PATTERN : null;
    }

    /** True if a line stops in the middle of an instruction, as in "(sc) x". */
    /** "sc/hdc section:" after a finished sentence is a heading, even in small letters. */
    static boolean isTitle(String before, String text) {
        return before.matches(".*[.!?)]") && text.matches("[^.,;*()\\[\\]]{2,50}:");
    }

    static boolean unfinished(String line) {
        return UNFINISHED.matcher(line).matches();
    }

    static boolean isRow(String line) {
        Matcher m = ROW.matcher(line);
        if (!m.find()) {
            return false;
        }
        // "1. Buy yarn" is a list. "1. 6 sc in MR" is a round.
        return m.group("item") == null || STITCHES.matcher(line.substring(m.end())).find();
    }

    /** How much a text looks like a pattern: three points for each row, one for each other line of stitches. */
    static int score(String text) {
        int score = 0;
        // "Round 1:" can be on a line of its own, above its instructions.
        boolean named = false;
        for (String raw : text.split("\n")) {
            if (raw.length() < 24 && !raw.trim().isEmpty() && !STITCHES.matcher(raw).find()) {
                named = ALONE.matcher(Token.normalize(raw)).matches();
                continue;
            }
            // Most lines of a page have no stitches, so check that before anything slower.
            Matcher stitch = STITCHES.matcher(raw);
            if (stitch.find()) {
                String line = Token.normalize(raw);
                score += named || isRow(line) ? 3 : line.length() < 300 && stitch.find() ? 1 : 0;
            }
            named &= raw.trim().isEmpty();
        }
        return score;
    }

    /** True if the text has making-up steps, such as sewing parts together. */
    static boolean finishes(String text) {
        return FINISH.matcher(text).find();
    }

    /** The number of section headings, such as "Materials" and "Abbreviations". */
    static int sections(String text) {
        int sections = 0;
        for (String line : text.split("\n")) {
            boolean possible = !line.isEmpty() && (line.length() < 40 || line.indexOf(':') >= 0);
            sections += possible && sectionOf(Token.normalize(line)) != null ? 1 : 0;
        }
        return sections;
    }

    public static Isolated isolate(String source) {
        String[] raw = source.replace("\r\n", "\n").replace('\r', '\n').split("\n");
        int firstRow = -1;
        int lastRow = -1;
        int stop = raw.length;
        for (int i = 0; i < raw.length; i++) {
            String line = Token.normalize(raw[i]);
            if (firstRow >= 0 && STOP.matcher(line).matches()) {
                stop = i;
                break;
            }
            if (isRow(line)) {
                firstRow = firstRow < 0 ? i : firstRow;
                lastRow = i;
            }
        }
        if (firstRow < 0) {
            return new Isolated(source.trim(), 0);
        }

        int start = firstRow;
        for (int i = 0; i < firstRow; i++) {
            // Blogs list yarns with their own "Hook: 5 mm" long before the pattern's "Materials".
            if (start < firstRow && MATERIALS_ALONE.matcher(Token.normalize(raw[i])).matches()) {
                start = i;
                break;
            }
            if (start < firstRow) {
                if (sectionOf(Token.normalize(raw[i])) == Section.GUIDE) {
                    break;
                }
                continue;
            }
            if (sectionOf(Token.normalize(raw[i])) != null) {
                start = i;
                if (sectionOf(Token.normalize(raw[i])) == Section.GUIDE || MATERIALS_ALONE.matcher(Token.normalize(raw[i])).matches()) {
                    break;
                }
            }
        }
        // Without a heading, keep a part name or foundation chain just above the first row.
        for (int i = start - 1; start == firstRow && i >= Math.max(0, firstRow - 4); i--) {
            String line = Token.normalize(raw[i]);
            if (line.length() > 80 && !STITCHES.matcher(line).find()) {
                break;
            }
            if (!line.isEmpty() && !NOISE.matcher(line).matches()) {
                start = i;
                firstRow = i;
            }
        }
        // After the last row, keep the finishing steps and drop what follows them.
        int end = lastRow + 1;
        for (int i = lastRow + 1; i < stop; i++) {
            String line = Token.normalize(raw[i]);
            if (FINISH.matcher(line).find() || STITCHES.matcher(line).find()) {
                end = i + 1;
            } else if (i - end > 6) {
                break;
            }
        }

        // Some patterns list their abbreviations at the back.
        for (int i = lastRow + 1; i < stop && end < stop; i++) {
            if (sectionOf(Token.normalize(raw[i])) == Section.GUIDE) {
                end = stop;
            }
        }

        List<String> kept = new ArrayList<>();
        int removed = 0;
        for (int i = 0; i < raw.length; i++) {
            String line = raw[i].trim();
            if (i < start || i >= end || NOISE.matcher(line).matches()) {
                removed += line.isEmpty() ? 0 : 1;
            } else if (!line.isEmpty() || !kept.isEmpty() && !kept.get(kept.size() - 1).isEmpty()) {
                kept.add(line);
            }
        }
        String text = String.join("\n", kept).trim();
        if (Terms.detect(text).terms == null && !Terms.states(text)) {
            // "This guide is in UK terms" is often in the introduction, and the stitches depend on it.
            for (String line : raw) {
                for (String sentence : Token.normalize(line).split("(?<=[.!?])\\s+")) {
                    if (sentence.length() < 200 && Terms.states(sentence) && Terms.detect(sentence).terms != null) {
                        return new Isolated(sentence + "\n\n" + text, removed);
                    }
                }
            }
        }
        return new Isolated(text, removed);
    }
}
