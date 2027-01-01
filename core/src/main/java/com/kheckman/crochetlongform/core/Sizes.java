package com.kheckman.crochetlongform.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Handles numbers given for several sizes, as in "24 (28, 32)". */
final class Sizes {
    private static final Pattern NAMES = Pattern.compile(
            "(?i)^(?:sizes?\\b[^:]*:\\s*(.+)|((?:x{0,4}[sl]|m|\\dxl?)\\s*\\((?:[\\s(),/]|x{0,4}[sl]\\b|m\\b|\\dxl?\\b)+))$");

    private static final Pattern COUNTED = Pattern.compile(
            "(?i)sts?|stitch(es)?|times?|x|chs?|chains?|sps?|sc|hdc|dc|htr|tr|rows?|rounds?|rnds?|inch(es)?|in|cm|yards?|yds?");

    private static final Pattern NAME = Pattern.compile("(?i)x{0,4}[sl]|m|\\dxl?");

    private Sizes() {
    }

    /** The sizes that the rows below a line such as "S (M, L)" or "XXL" are for, or an empty list. */
    static List<String> section(String line) {
        List<String> names = new ArrayList<>();
        for (String name : Token.normalize(line).trim().replaceAll(":$", "").split("[(),/\\s]+")) {
            if (!isName(name)) {
                return new ArrayList<>();
            }
            names.add(name.toUpperCase());
        }
        return names;
    }

    static boolean isName(String word) {
        return NAME.matcher(word).matches();
    }

    /** True for a line such as "S (M, L)", which says which sizes the rows below are for. */
    static boolean isNames(String line) {
        Matcher m = NAMES.matcher(Token.normalize(line));
        return m.find() && m.group(2) != null;
    }

    static String show(String[] sizes, int size) {
        if (sizes.length == 1) {
            return sizes[0];
        }
        if (size >= 0 && size < sizes.length) {
            return sizes[size];
        }
        return sizes[0] + " (" + String.join(", ", Arrays.copyOfRange(sizes, 1, sizes.length)) + ")";
    }

    /** Combines "24 (28, 32)", "24 (28, 32) (36, 40)", "24 (28) 32 (36) 40" and "(24, 28, 32)" into one number. */
    static void merge(List<Token> tokens) {
        for (int i = 0; i < tokens.size(); i++) {
            alternating(tokens, i);
        }
        for (int i = 0; i < tokens.size(); i++) {
            if (tokens.get(i).type != Token.Type.OPEN) {
                continue;
            }
            int close = i + 1;
            List<String> values = new ArrayList<>();
            while (close < tokens.size() && tokens.get(close).type != Token.Type.CLOSE) {
                Token t = tokens.get(close);
                boolean number = t.type == Token.Type.NUMBER;
                if (number != ((close - i) % 2 == 1) || !number && !t.text.equals(",")) {
                    break;
                }
                if (number) {
                    values.add(t.text);
                }
                close++;
            }
            if (values.isEmpty() || close >= tokens.size() || tokens.get(close).type != Token.Type.CLOSE) {
                continue;
            }
            boolean last = true;
            for (int j = close + 1; j < tokens.size(); j++) {
                last &= tokens.get(j).type == Token.Type.SEPARATOR;
            }
            boolean follows = i > 0 && tokens.get(i - 1).type == Token.Type.NUMBER;
            // "24 (28) sts" gives two sizes. "sc 8 (9), ch 1" gives a stitch count in the middle of a row.
            if (values.size() == 1 && (close + 1 >= tokens.size() || !COUNTED.matcher(tokens.get(close + 1).text).matches())) {
                continue;
            }
            // A lone number at the end of a row is its stitch count.
            if (!follows && (last || values.size() == 1)) {
                continue;
            }
            int from = follows ? i - 1 : i;
            if (follows) {
                values.add(0, tokens.get(i - 1).text);
            }
            // The larger sizes can have brackets of their own.
            for (int next = group(tokens, close + 1, values); next > 0; next = group(tokens, close + 1, values)) {
                close = next;
            }
            Token merged = new Token(Token.Type.NUMBER, values.get(0), tokens.get(from).start, tokens.get(close).end);
            merged.sizes = values.toArray(new String[0]);
            tokens.subList(from, close + 1).clear();
            tokens.add(from, merged);
            i = from;
        }
    }

    /** Adds the numbers of "(36, 40)" at {@code open}, and returns where it closes, or -1 if it is something else. */
    private static int group(List<Token> tokens, int open, List<String> values) {
        if (open >= tokens.size() || tokens.get(open).type != Token.Type.OPEN) {
            return -1;
        }
        List<String> more = new ArrayList<>();
        for (int i = open + 1; i < tokens.size(); i++) {
            Token t = tokens.get(i);
            if (t.type == Token.Type.CLOSE) {
                values.addAll(more);
                return more.isEmpty() ? -1 : i;
            }
            if (t.type == Token.Type.NUMBER) {
                more.add(t.text);
            } else if (!t.text.equals(",")) {
                return -1;
            }
        }
        return -1;
    }

    /** "54 (60) 68 (74) 82" puts every second size in brackets. Sizes never get smaller. */
    private static void alternating(List<Token> tokens, int from) {
        List<String> values = new ArrayList<>();
        int i = from;
        boolean bare = true;
        while (i < tokens.size()) {
            Token t = tokens.get(bare ? i : Math.min(i + 1, tokens.size() - 1));
            boolean fits = t.type == Token.Type.NUMBER && t.text.matches("\\d{1,6}") && (bare || tokens.get(i).type == Token.Type.OPEN
                    && i + 2 < tokens.size() && tokens.get(i + 2).type == Token.Type.CLOSE);
            if (!fits || !values.isEmpty() && Integer.parseInt(t.text) < Integer.parseInt(values.get(values.size() - 1))) {
                break;
            }
            values.add(t.text);
            i += bare ? 1 : 3;
            bare = !bare;
        }
        if (values.size() < 4) {
            return;
        }
        Token merged = new Token(Token.Type.NUMBER, values.get(0), tokens.get(from).start, tokens.get(i - 1).end);
        merged.sizes = values.toArray(new String[0]);
        tokens.subList(from, i).clear();
        tokens.add(from, merged);
    }

    /** The number of sizes used on a line, or 1. */
    static int count(List<Token> tokens) {
        int most = 1;
        for (Token t : tokens) {
            most = t.sizes == null ? most : Math.max(most, t.sizes.length);
        }
        // A final "(24, 28, 32)" is left alone by merge.
        int numbers = 0;
        for (int i = tokens.size() - 1; i >= 0; i--) {
            Token.Type type = tokens.get(i).type;
            if (type == Token.Type.OPEN) {
                return Math.max(most, numbers);
            }
            if (type == Token.Type.NUMBER) {
                numbers++;
            } else if (type != Token.Type.SEPARATOR && type != Token.Type.CLOSE) {
                break;
            }
        }
        return most;
    }

    /** Names from a line like "Sizes: S (M, L)", if there are exactly {@code count}. */
    static List<String> names(String[] lines, int count) {
        for (String line : lines) {
            Matcher m = NAMES.matcher(Token.normalize(line));
            if (m.find()) {
                List<String> names = new ArrayList<>();
                for (String name : (m.group(1) == null ? m.group(2) : m.group(1)).split("[(),/]+")) {
                    if (!name.trim().isEmpty()) {
                        names.add(name.trim());
                    }
                }
                if (names.size() == count) {
                    return names;
                }
            }
        }
        List<String> names = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            names.add("Size " + i);
        }
        return names;
    }
}
