package com.kheckman.crochetlongform.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Moves progress that was kept before lines such as "Rows 30-41: Same as rows 2-13" were written out row by row.
 * Use it only if the progress belongs to {@link Translation#listed}.
 */
public final class Carry {
    private Carry() {
    }

    /**
     * Finds the same place from what was shown to the user, such as "Lace: rows 30 to 41 of 153" with 29 rows done, for
     * progress whose lines no longer match. Ticks the rows and returns true only if everything agrees.
     */
    public static boolean resume(Translation result, Set<Integer> done, int doneRows, int totalRows, String here) {
        Set<Integer> ticked = new TreeSet<>();
        int count = 0;
        for (int i = 0; i < result.lines.size() && count < doneRows; i++) {
            if (result.lines.get(i).rows > 0) {
                ticked.add(i);
                count += result.lines.get(i).rows;
            }
        }
        Progress now = new Progress(result.lines, ticked);
        if (doneRows <= 0 || count != doneRows || now.total != totalRows || !place(now.here).equals(place(here))) {
            return false;
        }
        done.clear();
        done.addAll(ticked);
        return true;
    }

    /** "lace 30 153" from "Lace: rows 30 to 41 of 153" and from "Lace: row 30 of 153". */
    private static String place(String here) {
        return here.toLowerCase().replaceAll("\\b(rows?|rounds?)\\b", "").replaceAll("(\\d+) to \\d+", "$1").replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** Changes the collections in place, and returns where the row being worked is now, or -1. */
    public static int over(Translation result, Set<Integer> done, Map<String, String> repeats, Map<String, String> notes, int working) {
        Set<Integer> ticked = new TreeSet<>();
        Map<String, String> counts = new TreeMap<>();
        int now = -1;
        for (int i = 0; i < result.moves.size(); i++) {
            int[] move = result.moves.get(i);
            List<Integer> rows = new ArrayList<>();
            for (int at = move[0]; at < result.lines.size() && rows.size() < move[1]; at++) {
                if (result.lines.get(at).rows > 0) {
                    rows.add(at);
                }
            }
            if (rows.isEmpty()) {
                continue;
            }
            String kept = repeats.get(String.valueOf(i));
            String last = kept == null ? "" : kept.substring(kept.lastIndexOf(',') + 1);
            int count = last.matches("\\d{1,3}") ? Integer.parseInt(last) : 0;
            if (done.contains(i)) {
                ticked.addAll(rows);
            } else if (move[1] > 1) {
                ticked.addAll(rows.subList(0, Math.min(count, rows.size())));
            } else if (count > 0 && result.lines.get(rows.get(0)).rows > 1) {
                // The count of rows comes after any repeats inside them, which start again.
                int[] fresh = new int[Repeat.in(result.lines.get(rows.get(0))).size()];
                fresh[fresh.length - 1] = count;
                counts.put(String.valueOf(rows.get(0)), Repeat.join(fresh));
            }
            if (working == i && !done.contains(i)) {
                now = rows.get(move[1] > 1 ? Math.min(count, rows.size() - 1) : 0);
            }
        }
        Map<String, String> moved = new TreeMap<>();
        for (Map.Entry<String, String> note : notes.entrySet()) {
            int i = note.getKey().matches("\\d{1,6}") ? Integer.parseInt(note.getKey()) : -1;
            if (i < 0 || i >= result.moves.size()) {
                moved.put(note.getKey(), note.getValue());
                continue;
            }
            int[] move = result.moves.get(i);
            Translation.Line row = result.lines.get(move[0]);
            moved.put(String.valueOf(move[0]), move[1] > 1 ? RowNotes.keep(row, RowNotes.text(note.getValue())) : note.getValue());
        }
        done.clear();
        done.addAll(ticked);
        repeats.clear();
        repeats.putAll(counts);
        notes.clear();
        notes.putAll(moved);
        return now;
    }
}
