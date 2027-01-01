package com.kheckman.crochetlongform.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Turns the raw text of a PDF's pages into one pattern: no covers, ads, page numbers or broken lines. */
public final class PdfText {
    private static final int ENOUGH = 6;
    /** Running titles and page numbers sit in the first or last few lines. */
    private static final int EDGE = 3;
    /** A line this close to full width was probably wrapped. */
    private static final double WRAPPED = 0.72;

    private static final Pattern PAGE_NUMBER = Pattern.compile(
            "(page )?\\d{1,3}( ?(of|/) ?\\d{1,3})?|- ?\\d{1,3} ?-|page \\d{1,3}.{0,3}", Pattern.CASE_INSENSITIVE);
    private static final Pattern COUNT_AT_END = Pattern.compile(".*(\\(\\d[^)]*\\)|\\[\\d[^\\]]*\\])\\.?");
    private static final Pattern BULLET = Pattern.compile("^([\\u2022\\u25CF\\u25AA\\u25E6\\u2023\\u2043]|- ).*");

    /** The pages with the pattern on them, in order. */
    public final String text;
    /** Every page with text, for when the user wants it all. */
    public final String full;
    /** Pages with text that was left out, counted from 1. */
    public final List<Integer> skipped = new ArrayList<>();
    /** Pages with no text at all, which are photos, charts or scans. */
    public final List<Integer> pictures = new ArrayList<>();
    public final boolean hasPattern;

    private PdfText(List<List<String>> pages) {
        dropRunningLines(pages);
        List<String> all = new ArrayList<>();
        for (int i = 0; i < pages.size(); i++) {
            if (pages.get(i).isEmpty()) {
                pictures.add(i + 1);
            }
            all.addAll(pages.get(i));
        }
        int width = width(all);
        full = join(all, width);

        int first = -1;
        int last = -1;
        for (int i = 0; i < pages.size(); i++) {
            if (hasRow(pages.get(i))) {
                first = first < 0 ? i : first;
                last = i;
            }
        }
        List<String> kept = new ArrayList<>();
        for (int i = 0; i < pages.size(); i++) {
            List<String> page = pages.get(i);
            if (page.isEmpty()) {
                continue;
            }
            String text = String.join("\n", page);
            boolean useful = hasRow(page) || PatternText.sections(text) > 0
                    || first >= 0 && i > first && (PatternText.finishes(text) || i < last && PatternText.score(text) > 0);
            if (useful) {
                kept.addAll(page);
            } else {
                skipped.add(i + 1);
            }
        }
        text = join(kept, width);
        hasPattern = PatternText.score(text) >= ENOUGH;
    }

    public static PdfText read(List<String> pages) {
        List<List<String>> lines = new ArrayList<>();
        for (String page : pages) {
            List<String> found = new ArrayList<>();
            // Some readers mark a hyphen at a line break with these two characters.
            String text = page.replace("\r\n", "\n").replace('\r', '\n').replace('\u0002', '-').replace('\uFFFE', '-')
                    .replace("\uFB00", "ff").replace("\uFB01", "fi").replace("\uFB02", "fl")
                    .replace("\uFB03", "ffi").replace("\uFB04", "ffl").replace('\u00A0', ' ');
            boolean gap = false;
            for (String line : text.split("\n")) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty()) {
                    if (gap && !found.isEmpty()) {
                        found.add("");
                    }
                    found.add(trimmed);
                }
                gap = trimmed.isEmpty();
            }
            lines.add(found);
        }
        return new PdfText(lines);
    }

    /** Tells the user which pages were left out. Empty if none were. */
    public String note() {
        String left = skipped.isEmpty() ? "" : pages(skipped) + " didn\u2019t look like part of the pattern and "
                + (skipped.size() == 1 ? "was" : "were") + " left out.";
        String photos = pictures.isEmpty() ? "" : pages(pictures) + (pictures.size() == 1 ? " has" : " have")
                + " no text to read. Check for photos, charts or scanned steps there.";
        return (left + " " + photos).trim();
    }

    private static String pages(List<Integer> numbers) {
        StringBuilder out = new StringBuilder(numbers.size() == 1 ? "Page " : "Pages ");
        for (int i = 0; i < numbers.size(); i++) {
            out.append(i == 0 ? "" : i == numbers.size() - 1 ? " and " : ", ").append(numbers.get(i));
        }
        return out.toString();
    }

    private static boolean hasRow(List<String> page) {
        for (String line : page) {
            if (PatternText.isRow(Token.normalize(line)) && PatternText.score(line) > 0) {
                return true;
            }
        }
        return false;
    }

    // ---- Page furniture ----------------------------------------------------------

    /** Removes page numbers, and lines that repeat at the top or bottom of most pages. */
    private static void dropRunningLines(List<List<String>> pages) {
        Map<String, Integer> seen = new HashMap<>();
        int withText = 0;
        for (List<String> page : pages) {
            withText += page.isEmpty() ? 0 : 1;
            Set<String> here = new HashSet<>();
            for (int i : edges(page)) {
                here.add(shape(page.get(i)));
            }
            for (String shape : here) {
                Integer count = seen.get(shape);
                seen.put(shape, count == null ? 1 : count + 1);
            }
        }
        int often = Math.max(3, (withText + 1) / 2);
        for (List<String> page : pages) {
            List<Integer> edges = edges(page);
            Collections.sort(edges, Collections.reverseOrder());
            for (int i : edges) {
                String line = page.get(i);
                boolean end = i == 0 || i == page.size() - 1;
                if (end && PAGE_NUMBER.matcher(line).matches()
                        || seen.get(shape(line)) >= often && PatternText.score(line) == 0) {
                    page.remove(i);
                }
            }
            while (!page.isEmpty() && page.get(0).isEmpty()) {
                page.remove(0);
            }
            while (!page.isEmpty() && page.get(page.size() - 1).isEmpty()) {
                page.remove(page.size() - 1);
            }
        }
    }

    /** Positions of the outermost lines that have text. */
    private static List<Integer> edges(List<String> page) {
        List<Integer> found = new ArrayList<>();
        for (int i = 0, taken = 0; i < page.size() && taken < EDGE; i++) {
            if (!page.get(i).isEmpty()) {
                found.add(i);
                taken++;
            }
        }
        for (int i = page.size() - 1, taken = 0; i >= 0 && taken < EDGE; i--) {
            if (!page.get(i).isEmpty() && !found.contains(i)) {
                found.add(i);
                taken++;
            }
        }
        return found;
    }

    /** "Page 3 of 9" and "Page 4 of 9" have the same shape. */
    private static String shape(String line) {
        return line.toLowerCase().replaceAll("\\d+", "#").replaceAll("\\s+", " ");
    }

    // ---- Wrapped lines -----------------------------------------------------------

    /** The usual length of a full line. Ignores the few longest, which may be unusual. */
    private static int width(List<String> lines) {
        List<Integer> lengths = new ArrayList<>();
        for (String line : lines) {
            if (!line.isEmpty()) {
                lengths.add(line.length());
            }
        }
        if (lengths.isEmpty()) {
            return 0;
        }
        Collections.sort(lengths);
        return lengths.get((int) ((lengths.size() - 1) * 0.92));
    }

    private static String join(List<String> lines, int width) {
        StringBuilder out = new StringBuilder();
        String before = "";
        boolean wrapped = false;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (out.length() > 0) {
                boolean was = wrapped;
                wrapped = wraps(before, line, width) || wrapsInColumn(before, line, longest(lines, i), was);
                if (wrapped) {
                    boolean hyphen = before.matches(".*[A-Za-z0-9]-");
                    // "cro-" + "chet" is one word. "ch-" + "3 sp" keeps its hyphen.
                    if (hyphen && Character.isLowerCase(line.charAt(0))
                            && !before.matches("(?i).*\\b(ch|sl|half|front|back|v|t|\\d+)-")) {
                        out.setLength(out.length() - 1);
                    } else if (!hyphen) {
                        out.append(' ');
                    }
                    out.append(line);
                    before = line;
                    continue;
                }
                out.append('\n');
            }
            out.append(line);
            before = line;
        }
        return out.toString().trim();
    }

    /** The longest line of the block around a line. Text beside a photo is narrower than the page. */
    private static int longest(List<String> lines, int at) {
        int longest = 0;
        for (int i = at; i >= 0 && !lines.get(i).isEmpty(); i--) {
            longest = Math.max(longest, lines.get(i).length());
        }
        for (int i = at; i < lines.size() && !lines.get(i).isEmpty(); i++) {
            longest = Math.max(longest, lines.get(i).length());
        }
        return longest;
    }

    /** As {@link #wraps}, for a narrow column. A new sentence must be in a paragraph that has wrapped already. */
    private static boolean wrapsInColumn(String before, String line, int longest, boolean wrapped) {
        if (before.length() < 45 || longest > 75 || before.length() < longest * 0.78 || line.isEmpty()) {
            return false;
        }
        String next = Token.normalize(line);
        boolean apart = PatternText.isRow(next) || PatternText.sectionOf(next) != null || BULLET.matcher(line).matches()
                || COUNT_AT_END.matcher(before).matches() || line.endsWith(":");
        return !apart && (wrapped || PatternText.isRow(Token.normalize(before)))
                && (wrapped || !before.matches(".*[.!?:]"));
    }

    private static boolean wraps(String before, String line, int width) {
        if (before.isEmpty() || line.isEmpty()) {
            return false;
        }
        String next = Token.normalize(line);
        if (PatternText.isTitle(before, line)) {
            return false;
        }
        // "(Sc) x" above "1. Ch 1, turn" is one instruction, not the start of a numbered list.
        if (PatternText.unfinished(before) && !next.matches("(?i)(row|round|rnd|rd)s?\\b.*") && !BULLET.matcher(line).matches()) {
            return true;
        }
        if (width < 30 || PatternText.isRow(next) || PatternText.sectionOf(next) != null || BULLET.matcher(line).matches()) {
            return false;
        }
        if (before.matches(".*[a-z]-") && Character.isLowerCase(line.charAt(0))) {
            return true;
        }
        boolean finished = COUNT_AT_END.matcher(before).matches()
                || before.matches(".*[.!?:]") && !Character.isLowerCase(line.charAt(0));
        return !finished && before.length() >= width * WRAPPED;
    }
}
