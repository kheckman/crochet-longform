package com.kheckman.crochetlongform.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Handles numbers given for several sizes, as in "24 (28, 32)". */
final class Sizes {
    private static final Pattern NAMES = Pattern.compile(
            "(?i)^sizes?\\b[^:]*:\\s*(.+)$");

    private static final Pattern COUNTED = Pattern.compile(
            "(?i)sts?|stitch(es)?|times?|x|chs?|chains?|sps?|sc|hdc|dc|htr|tr|rows?|rounds?|rnds?|inch(es)?|in|cm|yards?|yds?");

    private Sizes() {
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

    /** Combines "24 (28, 32)" and "(24, 28, 32)" into one number. */
    static void merge(List<Token> tokens) {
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
            Token merged = new Token(Token.Type.NUMBER, values.get(0), tokens.get(from).start, tokens.get(close).end);
            merged.sizes = values.toArray(new String[0]);
            tokens.subList(from, close + 1).clear();
            tokens.add(from, merged);
            i = from;
        }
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
                for (String name : m.group(1).split("[(),/]+")) {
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
