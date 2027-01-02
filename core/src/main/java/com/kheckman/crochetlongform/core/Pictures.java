package com.kheckman.crochetlongform.core;

import com.kheckman.crochetlongform.core.Translation.Line;
import com.kheckman.crochetlongform.core.Translation.LineType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * The pictures of a PDF. {@link #describe} works out what each one is called from the words around it, and
 * {@link #arrange} puts them beside the rows that mention them.
 */
public final class Pictures {
    /** One picture, without the image itself. */
    public static final class Picture {
        /** "Fig A", or empty. */
        public final String label;
        /** The designer's words under the picture, without the label. */
        public final String caption;
        /** The line of the page beside or above it. On a web page, the line before that comes first. */
        public final String near;

        public Picture(String label, String caption, String near) {
            this.label = label;
            this.caption = caption;
            this.near = near;
        }
    }

    /** Where the pictures go. They are numbered in the order given. */
    public static final class Shown {
        /** For each line of the pattern, its pictures. */
        public final List<List<Integer>> lines = new ArrayList<>();
        /** For each step of each line, those of its pictures that the step mentions. Empty for a line without any. */
        public final List<List<List<Integer>>> steps = new ArrayList<>();
        /** Lines that only repeat the captions of pictures shown elsewhere. */
        public final Set<Integer> hidden = new TreeSet<>();
        /** Pictures that belong to no line, such as the cover. */
        public final List<Integer> rest = new ArrayList<>();
    }

    private static final class Box {
        final int page;
        final double left;
        final double top;
        final double right;
        final double bottom;
        String text;

        Box(String[] parts) {
            page = Integer.parseInt(parts[1]);
            left = Double.parseDouble(parts[2]);
            top = Double.parseDouble(parts[3]);
            right = Double.parseDouble(parts[4]);
            bottom = Double.parseDouble(parts[5]);
            text = parts.length > 6 ? parts[6] : "";
        }

        Box(Box a, Box b, String text) {
            page = a.page;
            left = Math.min(a.left, b.left);
            top = Math.min(a.top, b.top);
            right = Math.max(a.right, b.right);
            bottom = Math.max(a.bottom, b.bottom);
            this.text = text;
        }

        double height() {
            return bottom - top;
        }

        double middle() {
            return (left + right) / 2;
        }
    }

    private Pictures() {
    }

    // ---- What a picture is called --------------------------------------------------

    /**
     * Reads one line for each picture ("P", page, left, top, right, bottom) and each run of text ("T", the same, text),
     * with tabs between, measured in points from the top left. Returns the pictures in the same order.
     */
    public static List<Picture> describe(String layout) {
        List<Box> pictures = new ArrayList<>();
        List<Box> runs = new ArrayList<>();
        for (String line : layout.split("\n")) {
            String[] parts = line.split("\t", 7);
            if (parts.length >= 6) {
                (parts[0].equals("P") ? pictures : runs).add(new Box(parts));
            }
        }
        List<Box> cells = cells(runs);
        List<List<Box>> captions = new ArrayList<>();
        for (int i = 0; i < pictures.size(); i++) {
            captions.add(new ArrayList<>());
        }
        Set<Box> used = new HashSet<>();
        for (Box cell : cells) {
            int best = -1;
            double least = Double.MAX_VALUE;
            for (int i = 0; i < pictures.size(); i++) {
                double distance = under(pictures.get(i), captions.get(i), cell);
                if (distance >= 0 && distance < least) {
                    least = distance;
                    best = i;
                }
            }
            if (best >= 0) {
                captions.get(best).add(cell);
                used.add(cell);
            }
        }
        List<Picture> out = new ArrayList<>();
        for (int i = 0; i < pictures.size(); i++) {
            Box picture = pictures.get(i);
            StringBuilder words = new StringBuilder();
            for (Box cell : captions.get(i)) {
                words.append(words.length() == 0 ? "" : " ").append(cell.text);
            }
            String name = Labels.nameOf(words.toString());
            String caption = name.isEmpty() ? words.toString() : Labels.restOf(words.toString());
            for (Box cell : cells) {
                // Some designers put the name on top of the picture, or just above it.
                boolean above = cell.bottom <= picture.top + 3 && picture.top - cell.bottom < cell.height() * 1.2
                        && Math.abs(cell.middle() - picture.middle()) < (picture.right - picture.left) * 0.6;
                if (name.isEmpty() && !used.contains(cell) && cell.page == picture.page && (inside(picture, cell) || above)
                        && !Labels.nameOf(cell.text).isEmpty() && Labels.restOf(cell.text).isEmpty()) {
                    name = Labels.nameOf(cell.text);
                    used.add(cell);
                }
            }
            out.add(new Picture(name, caption, ""));
        }
        for (int i = 0; i < pictures.size(); i++) {
            out.set(i, new Picture(out.get(i).label, out.get(i).caption, near(pictures.get(i), cells, used)));
        }
        return out;
    }

    /** Joins the runs of a line, and keeps captions that stand side by side apart. */
    private static List<Box> cells(List<Box> runs) {
        List<Box> sorted = new ArrayList<>();
        for (Box run : runs) {
            if (!run.text.trim().isEmpty()) {
                sorted.add(run);
            }
        }
        List<Box> cells = new ArrayList<>();
        while (!sorted.isEmpty()) {
            // The highest run left, and everything on the same line as it.
            Box top = sorted.get(0);
            for (Box run : sorted) {
                if (run.page < top.page || run.page == top.page && run.top < top.top) {
                    top = run;
                }
            }
            List<Box> row = new ArrayList<>();
            for (Box run : sorted) {
                double middle = (run.top + run.bottom) / 2;
                if (run.page == top.page && middle > top.top && middle < top.bottom || run == top) {
                    row.add(run);
                }
            }
            sorted.removeAll(row);
            row.sort((a, b) -> Double.compare(a.left, b.left));
            Box cell = null;
            for (Box run : row) {
                double gap = cell == null ? 0 : run.left - cell.right;
                if (cell == null || gap > run.height() * 0.6) {
                    if (cell != null) {
                        cells.add(cell);
                    }
                    cell = run;
                } else {
                    cell = new Box(cell, run, cell.text + (gap > run.height() * 0.12 ? " " : "") + run.text);
                }
            }
            cells.add(cell);
        }
        for (Box cell : cells) {
            cell.text = Token.normalize(cell.text);
        }
        return cells;
    }

    /** How far a caption is from the middle of the picture above it, or -1 if it is not its caption. */
    private static double under(Box picture, List<Box> captions, Box cell) {
        double width = picture.right - picture.left;
        double bottom = captions.isEmpty() ? picture.bottom : captions.get(captions.size() - 1).bottom;
        double gap = cell.top - bottom;
        double aside = Math.abs(cell.middle() - picture.middle());
        boolean close = gap > -cell.height() * 0.6 && gap < cell.height() * (captions.isEmpty() ? 1.6 : 0.8);
        return cell.page == picture.page && close && aside < width * 0.5 && cell.right - cell.left < width * 1.9
                && captions.size() < 4 && !PatternText.isRow(cell.text) && PatternText.sectionOf(cell.text) == null ? aside : -1;
    }

    private static boolean inside(Box picture, Box cell) {
        return cell.left >= picture.left - 2 && cell.right <= picture.right + 2 && cell.top >= picture.top - 2 && cell.bottom <= picture.bottom + 2;
    }

    private static String near(Box picture, List<Box> cells, Set<Box> captions) {
        Box best = null;
        double least = Double.MAX_VALUE;
        for (Box cell : cells) {
            if (cell.page != picture.page || captions.contains(cell) || inside(picture, cell)) {
                continue;
            }
            double middle = (cell.top + cell.bottom) / 2;
            boolean beside = middle >= picture.top && middle <= picture.bottom;
            // Text beside the picture comes first, then text above it, then text below.
            double distance = beside ? middle - picture.top : middle < picture.top ? 10000 + picture.top - middle : 20000 + middle - picture.bottom;
            if (distance < least) {
                least = distance;
                best = cell;
            }
        }
        return best == null ? "" : best.text;
    }

    // ---- Where it goes -------------------------------------------------------------

    public static Shown arrange(List<Picture> pictures, Translation result) {
        List<Line> lines = result.lines;
        Shown out = new Shown();
        String[] plain = new String[lines.size()];
        for (int i = 0; i < lines.size(); i++) {
            out.lines.add(new ArrayList<>());
            plain[i] = letters(lines.get(i).mark + lines.get(i).written);
        }
        int[] home = new int[pictures.size()];
        int last = 0;
        for (int i = 0; i < home.length; i++) {
            // Pictures come in the pattern's order. "Rnd 1: 6 sc in MR" can be in every part, so look onward first.
            String near = pictures.get(i).near;
            int cut = near.indexOf('\n');
            String before = cut < 0 ? "" : letters(near.substring(0, cut));
            near = letters(near.substring(cut + 1));
            home[i] = before.isEmpty() ? -1 : find(plain, lines, near, before, last);
            home[i] = home[i] < 0 ? find(plain, lines, near, "", last) : home[i];
            home[i] = home[i] < 0 ? find(plain, lines, near, "", 0) : home[i];
            last = Math.max(last, home[i]);
        }
        boolean[] placed = new boolean[home.length];
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            if (line.covers > 0 || isCaption(line, pictures)) {
                continue;
            }
            int from = line.from == null ? i : lines.indexOf(line.from);
            for (String id : Labels.in(line.written + "\n" + line.behind)) {
                int best = -1;
                for (int j = 0; j < home.length; j++) {
                    // Letters can start again in every section, so the closest one is meant.
                    if (Labels.id(pictures.get(j).label).equals(id) && (best < 0 || away(home[j], from) < away(home[best], from))) {
                        best = j;
                    }
                }
                if (best >= 0 && !out.lines.get(i).contains(best)) {
                    out.lines.get(i).add(best);
                    placed[best] = true;
                }
            }
        }
        for (int i = 0; i < lines.size(); i++) {
            if (isCaption(lines.get(i), pictures)) {
                out.hidden.add(i);
            }
        }
        for (int j = 0; j < home.length; j++) {
            // The first line is often the pattern's name, which the screens leave out.
            boolean title = home[j] == 0 && lines.get(0).type != LineType.ROW;
            if (!placed[j] && home[j] >= 0 && !title && !out.hidden.contains(home[j])) {
                out.lines.get(home[j]).add(j);
            } else if (!placed[j]) {
                out.rest.add(j);
            }
        }
        for (int i = 0; i < lines.size(); i++) {
            Collections.sort(out.lines.get(i));
            List<List<Integer>> steps = new ArrayList<>();
            if (!out.lines.get(i).isEmpty()) {
                for (Translation.Step step : lines.get(i).steps) {
                    List<Integer> mentioned = new ArrayList<>();
                    Set<String> ids = Labels.in(step.text);
                    for (int j : out.lines.get(i)) {
                        if (ids.contains(Labels.id(pictures.get(j).label))) {
                            mentioned.add(j);
                        }
                    }
                    steps.add(mentioned);
                }
            }
            out.steps.add(steps);
        }
        return out;
    }

    private static int away(int home, int line) {
        return home < 0 ? Integer.MAX_VALUE : Math.abs(home - line);
    }

    private static int find(String[] plain, List<Line> lines, String near, String before, int from) {
        if (near.length() < 4) {
            return -1;
        }
        for (int i = from; i < plain.length; i++) {
            // Rows that were written out repeat the words of the line they come from.
            if (lines.get(i).from == null && (before.isEmpty() || i > 0 && plain[i - 1].contains(before) || plain[i].contains(before)) && (plain[i].contains(near) || plain[i].length() > 8 && near.startsWith(plain[i]))) {
                return i;
            }
        }
        return -1;
    }

    /** True if a line holds nothing but names and captions of pictures. */
    private static boolean isCaption(Line line, List<Picture> pictures) {
        if (line.rows > 0 || line.covers > 0 || line.type == LineType.ROW || line.written.isEmpty() || pictures.isEmpty()) {
            return false;
        }
        String left = letters(line.written);
        List<String> parts = new ArrayList<>();
        for (Picture picture : pictures) {
            parts.addAll(Arrays.asList(letters(picture.label), letters(picture.caption)));
        }
        parts.sort((a, b) -> b.length() - a.length());
        for (String part : parts) {
            left = part.isEmpty() ? left : left.replaceFirst(java.util.regex.Pattern.quote(part), "");
        }
        return left.isEmpty();
    }

    private static String letters(String text) {
        return Token.normalize(text).toLowerCase().replaceAll("[^a-z0-9]", "");
    }

    /** For storage: label, caption and words nearby of every picture, each ended by a null character. */
    public static List<Picture> read(String stored) {
        List<Picture> out = new ArrayList<>();
        String[] parts = stored.split("\0", -1);
        for (int i = 0; i + 3 < parts.length; i += 3) {
            out.add(new Picture(parts[i], parts[i + 1], parts[i + 2]));
        }
        return out;
    }
}
