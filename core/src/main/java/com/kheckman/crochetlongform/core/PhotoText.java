package com.kheckman.crochetlongform.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Puts the words that were read from a photo back into lines, in reading order. */
public final class PhotoText {
    static final Pattern LABEL = Pattern.compile("(?i)(r|rnds?|rows?|rounds?)\\.?\\s*(\\d{1,3})(\\s*[-\u2013&]\\s*\\d{1,3})?\\s*[.:)]?");
    private static final Pattern FIRST = Pattern.compile("(?i)(r|b|f|k|l|[^\\w\\s])[^\\s,]{1,2}[.:)]|rnds?|rows?|rounds?");
    private static final Pattern STARTS_NEW = Pattern.compile("[*\u2022\\[(+-].*|(?i:rnds?|rows?|rounds?|r\\d)\\b.*");

    public final String text;
    /** Lines left out because they looked like part of a picture, one per line. */
    public final String left;

    private PhotoText(String text, String left) {
        this.text = text;
        this.left = left;
    }

    private static final class Word {
        int left;
        int top;
        int right;
        int bottom;
        int sure;
        String text;
    }

    /**
     * One word per line, as "line, left, top, right, bottom, confidence, text" with tabs between.
     * A form feed starts the next photo.
     */
    public static PhotoText read(String words) {
        StringBuilder out = new StringBuilder();
        StringBuilder left = new StringBuilder();
        for (String photo : words.split("\f", -1)) {
            String text = photo(photo, left);
            if (!text.isEmpty()) {
                out.append(out.length() == 0 ? "" : "\n\n").append(text);
            }
        }
        return new PhotoText(out.toString(), left.toString().trim());
    }

    private static String photo(String words, StringBuilder left) {
        List<List<Word>> lines = new ArrayList<>();
        String current = null;
        for (String row : words.split("\n")) {
            String[] parts = row.split("\t", 7);
            if (parts.length < 7 || parts[6].trim().isEmpty()) {
                continue;
            }
            Word word = new Word();
            word.left = Integer.parseInt(parts[1]);
            word.top = Integer.parseInt(parts[2]);
            word.right = Integer.parseInt(parts[3]);
            word.bottom = Integer.parseInt(parts[4]);
            word.sure = Integer.parseInt(parts[5]);
            word.text = parts[6].trim();
            if (!parts[0].equals(current)) {
                lines.add(new ArrayList<>());
                current = parts[0];
            }
            lines.get(lines.size() - 1).add(word);
        }
        lines.removeIf(line -> {
            boolean picture = isPicture(line);
            if (picture) {
                left.append(text(line)).append('\n');
            }
            return picture;
        });
        int middle = secondColumn(lines);
        if (middle < 0) {
            return column(lines);
        }
        List<List<Word>> first = new ArrayList<>();
        List<List<Word>> second = new ArrayList<>();
        for (List<Word> line : lines) {
            List<Word> a = new ArrayList<>();
            List<Word> b = new ArrayList<>();
            for (Word word : line) {
                (word.left + word.right < 2 * middle ? a : b).add(word);
            }
            if (!a.isEmpty()) {
                first.add(a);
            }
            if (!b.isEmpty()) {
                second.add(b);
            }
        }
        return "Left side\n\n" + column(first) + "\n\nRight side\n\n" + column(second);
    }

    /** Specks and yarn texture come back as short, doubtful words. */
    private static boolean isPicture(List<Word> line) {
        int letters = 0;
        int sure = 0;
        int real = 0;
        for (Word word : line) {
            letters += word.text.length();
            sure += word.sure * word.text.length();
            String bare = word.text.replaceAll("[^A-Za-z]", "").toLowerCase();
            real += bare.length() > 1 && (PhotoCheck.isWord(bare)) ? 1 : 0;
        }
        boolean label = FIRST.matcher(line.get(0).text).matches() && line.size() > 2;
        int average = sure / letters;
        boolean row = LABEL.matcher(text(line)).lookingAt() || PhotoCheck.isRow(text(line));
        return !row && !(label && average >= 40)
                && (real == 0 ? average < 80 || letters < 4 : average < 70 && real * 2 <= line.size());
    }

    private static String text(List<Word> line) {
        StringBuilder text = new StringBuilder();
        for (Word word : line) {
            text.append(text.length() == 0 ? "" : " ").append(word.text);
        }
        return text.toString();
    }

    /** Where the second of two side-by-side patterns starts, or -1. */
    private static int secondColumn(List<List<Word>> lines) {
        List<Integer> starts = new ArrayList<>();
        int width = 0;
        for (List<Word> line : lines) {
            for (int i = 0; i < line.size(); i++) {
                Word word = line.get(i);
                width = Math.max(width, word.right);
                boolean gap = i > 1 && word.left - line.get(i - 1).right > (word.bottom - word.top) * 1.2;
                if (gap && FIRST.matcher(word.text).matches()) {
                    starts.add(word.left);
                }
            }
        }
        for (int start : starts) {
            int same = 0;
            for (int other : starts) {
                same += Math.abs(start - other) < width / 12 ? 1 : 0;
            }
            if (same >= 3 && same * 2 >= lines.size() / 2) {
                int first = start;
                for (int other : starts) {
                    first = Math.abs(start - other) < width / 12 ? Math.min(first, other) : first;
                }
                return first - width / 60;
            }
        }
        return -1;
    }

    private static String column(List<List<Word>> lines) {
        int left = Integer.MAX_VALUE;
        int right = 0;
        for (List<Word> line : lines) {
            trim(line);
            left = Math.min(left, line.get(0).left);
            right = Math.max(right, line.get(line.size() - 1).right);
        }
        StringBuilder out = new StringBuilder();
        boolean full = false;
        int bottom = 0;
        for (List<Word> line : lines) {
            String text = text(line);
            Word first = line.get(0);
            int height = first.bottom - first.top;
            boolean row = LABEL.matcher(text).lookingAt() || PhotoCheck.isRow(text);
            boolean joins = full && !row && !STARTS_NEW.matcher(text).matches() && first.top - bottom < height * 1.5;
            out.append(out.length() == 0 ? "" : joins ? " " : first.top - bottom > height * 1.5 ? "\n\n" : "\n").append(text);
            // A line of plain text that reaches the right edge carries on below.
            full = (joins || !row) && line.get(line.size() - 1).right > left + (right - left) * 0.8
                    && !text.matches(".*[.:!?]");
            bottom = first.bottom;
        }
        return out.toString();
    }

    /** Drops scraps from the edge of the page or the next one along. */
    private static void trim(List<Word> line) {
        while (line.size() > 2) {
            Word last = line.get(line.size() - 1);
            Word before = line.get(line.size() - 2);
            boolean far = last.left - before.right > (before.bottom - before.top) * 0.8;
            boolean scrap = last.text.length() < 4 && last.sure < 80 && !last.text.matches("[(\\[]?\\d+[)\\]]?")
                    && !PhotoCheck.isWord(last.text.toLowerCase());
            if (!scrap || !far && last.sure > 60) {
                return;
            }
            line.remove(line.size() - 1);
        }
    }
}
