package com.kheckman.crochetlongform.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One piece of an instruction line. */
final class Token {
    enum Type { WORD, NUMBER, SEPARATOR, OPEN, CLOSE, STAR, DOUBLE_STAR, TIMES, SYMBOL }

    private static final int WORDS = Pattern.CASE_INSENSITIVE;
    private static final Pattern LEXER = Pattern.compile(
            "(?<dstar>\\*\\*)|(?<star>\\*)|(?<open>[\\[({])|(?<close>[\\])}])"
            // Likely scanning mistakes stay whole, so they can be flagged.
            + "|(?<scan>\\b(?:5c|5t|5ts|5p|h?d0|hclc|5l)\\b)"
            + "|(?<picture>" + Labels.NAMED + ")"
            + "|(?<hdcslst>\\bhdc[ -]sl\\.?[ -]?sts?\\b)"
            + "|(?<slst>\\bsl\\.?[ -]?sts?\\b\\.?)"
            + "|(?<full>\\b(?:half double|half treble|double treble|single|double|treble) crochets?\\b(?! (?:st|stitch)))"
            + "|(?<made>\\b(?:hdc|htr|dtr|sc|dc|tr)[ -](?:inc|dec)\\b)"
            + "|(?<invdec>\\binv(?:isible|\\.)?[ -]?dec\\b)"
            + "|(?<post>\\b[fb]p[ -]?(?:hdc|htr|dtr|sc|dc|tr)\\b)"
            + "|(?<chsp>\\bch[ -]?sps?\\b)"
            + "|(?<chain>\\bch-?\\d+\\b)"
            + "|(?<magic>\\bmagic (?:ring|circle|loop)\\b)"
            + "|(?<ordinal>\\d+(?:st|nd|rd|th)\\b)"
            + "|(?<sized>\\d+-[a-z]+\\b)"
            + "|(?<range>\\d+-\\d+\\b)"
            + "|(?<number>\\d+(?:\\.\\d+)?(?:/\\d+)?)"
            + "|(?<times>x(?=\\s*\\d)|x\\b)"
            + "|(?<word>[a-z][a-z']*(?:\\d+tog)?(?:-[a-z0-9]+)*)"
            + "|(?<sep>[,;:]|\\.)"
            + "|(?<symbol>\\S)", WORDS);

    private static final Pattern ANGLE_COUNT = Pattern.compile("<(\\d[^<>]{0,30})>");
    private static final Pattern APPROX = Pattern.compile("(?i)\\b(approx)\\.(?= )");
    private static final String NUMBERS = "one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty";
    private static final Pattern SPELLED = Pattern.compile("^\\s*(?:border |edging )?(?:rows?|rounds?|rnds?) (" + NUMBERS.replace(' ', '|') + ")\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern SPACES = Pattern.compile(" {2,}");

    final Type type;
    final String text;
    final int start;
    final int end;
    /** For numbers: one value per size, or a single value. */
    String[] sizes;

    Token(Type type, String text, int start, int end) {
        this.type = type;
        this.text = text;
        this.start = start;
        this.end = end;
        if (type == Type.NUMBER) {
            sizes = new String[] {text};
        }
    }

    boolean is(String word) {
        return type == Type.WORD && text.equalsIgnoreCase(word);
    }

    boolean isAny(String... words) {
        for (String word : words) {
            if (is(word)) {
                return true;
            }
        }
        return false;
    }

    /** Straightens quotes, dashes and spaces so later rules see one spelling. */
    static String normalize(String text) {
        String plain = text.replace('\u00A0', ' ').replace('\u2009', ' ').replace('\t', ' ')
                .replace('\u2018', '\'').replace('\u2019', '\'')
                .replace('\u201C', '"').replace('\u201D', '"')
                .replace('\u2013', '-').replace('\u2014', '-').replace('\u2212', '-')
                .replace('\u00D7', 'x').replace('\u2217', '*').replace('\u2022', ' ')
                .replace("\u200B", "").replace("\u200C", "").replace("\u200D", "")
                .replace("\uFEFF", "").replace("\u00AD", "");
        plain = APPROX.matcher(plain).replaceAll("$1");
        Matcher spelled = SPELLED.matcher(plain);
        if (spelled.find()) {
            // "Round One:" is round 1.
            plain = plain.substring(0, spelled.start(1)) + numberOf(spelled.group(1)) + plain.substring(spelled.end(1));
        }
        if (plain.indexOf('<') >= 0) {
            plain = ANGLE_COUNT.matcher(plain).replaceAll("($1)");
        }
        return plain.contains("  ") ? SPACES.matcher(plain).replaceAll(" ").trim() : plain.trim();
    }

    /** 3 from "three" or "3", or 0. */
    static int numberOf(String word) {
        int at = Arrays.asList(NUMBERS.split(" ")).indexOf(word.toLowerCase());
        return at >= 0 ? at + 1 : word.matches("\\d{1,4}") ? Integer.parseInt(word) : 0;
    }

    static List<Token> read(String line) {
        List<Token> tokens = new ArrayList<>();
        Matcher m = LEXER.matcher(line);
        while (m.find()) {
            String text = m.group();
            Type type = Type.WORD;
            if (m.group("dstar") != null) {
                type = Type.DOUBLE_STAR;
            } else if (m.group("star") != null) {
                type = Type.STAR;
            } else if (m.group("open") != null) {
                type = Type.OPEN;
            } else if (m.group("close") != null) {
                type = Type.CLOSE;
            } else if (m.group("hdcslst") != null) {
                text = "hdc sl st";
            } else if (m.group("slst") != null) {
                text = text.toLowerCase().replace(".", "").endsWith("ts") ? "sl sts" : "sl st";
            } else if (m.group("invdec") != null) {
                text = "inv dec";
            } else if (m.group("full") != null) {
                text = shortName(text.toLowerCase());
            } else if (m.group("magic") != null) {
                text = text.toLowerCase();
            } else if (m.group("made") != null) {
                text = text.replace('-', ' ');
            } else if (m.group("post") != null) {
                text = text.replaceAll("[ -]", "");
            } else if (m.group("chsp") != null) {
                text = text.toLowerCase().endsWith("s") ? "ch-sps" : "ch-sp";
            } else if (m.group("chain") != null) {
                text = "ch-" + text.replaceAll("\\D", "");
            } else if (m.group("number") != null) {
                type = Type.NUMBER;
            } else if (m.group("times") != null) {
                type = Type.TIMES;
            } else if (m.group("sep") != null) {
                if (text.equals(".") && !endsSentence(line, m.end())) {
                    continue;
                }
                type = Type.SEPARATOR;
            } else if (m.group("symbol") != null) {
                type = text.equals("&") ? Type.WORD : Type.SYMBOL;
                text = text.equals("&") ? "and" : text;
            }
            tokens.add(new Token(type, text, m.start(), m.end()));
        }
        return tokens;
    }

    /** Names written in full follow the same rules as their abbreviations. */
    private static String shortName(String name) {
        switch (name.substring(0, name.lastIndexOf(' '))) {
            case "single":
                return "sc";
            case "half double":
                return "hdc";
            case "double":
                return "dc";
            case "half treble":
                return "htr";
            case "double treble":
                return "dtr";
            default:
                return "tr";
        }
    }

    /** "sts. in" is an abbreviation. "around. Turn" ends a sentence. */
    private static boolean endsSentence(String line, int after) {
        String rest = line.substring(after).trim();
        return rest.isEmpty() || !Character.isLowerCase(rest.charAt(0));
    }
}
