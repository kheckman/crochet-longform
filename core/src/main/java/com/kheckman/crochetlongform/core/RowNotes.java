package com.kheckman.crochetlongform.core;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The user's own notes on rows, by line number. Each is kept as the row's name, a new line, then the note, so that it
 * can find its row again after the pattern has been edited.
 */
public final class RowNotes {
    private RowNotes() {
    }

    /** "Ears: Round 2", or only the row's name if the pattern has one part. */
    public static String nameOf(Translation.Line line) {
        // A part is its number, a new line and its heading, which can be empty.
        String part = line.part.substring(line.part.indexOf('\n') + 1);
        return part.isEmpty() ? line.label : part + ": " + line.label;
    }

    public static String keep(Translation.Line line, String note) {
        return nameOf(line) + "\n" + note.trim();
    }

    public static String text(String kept) {
        return kept == null ? "" : kept.substring(kept.indexOf('\n') + 1);
    }

    /**
     * Moves notes whose row has a new position. Returns the notes that no longer have one certain row, as text to keep
     * with the whole pattern, so that nothing the user wrote is lost.
     */
    public static String fit(Map<String, String> notes, List<Translation.Line> lines) {
        Map<String, String> old = new TreeMap<>(notes);
        StringBuilder left = new StringBuilder();
        notes.clear();
        for (Map.Entry<String, String> note : old.entrySet()) {
            String kept = note.getValue();
            String name = kept.substring(0, Math.max(0, kept.indexOf('\n')));
            int row = find(name, note.getKey(), lines);
            if (row < 0) {
                left.append(left.length() == 0 ? "" : "\n").append(name.isEmpty() ? "" : name + ": ").append(text(kept));
            } else {
                String key = String.valueOf(row);
                String there = notes.get(key);
                notes.put(key, keep(lines.get(row), there == null ? text(kept) : text(there) + "\n" + text(kept)));
            }
        }
        return left.toString();
    }

    private static int find(String name, String key, List<Translation.Line> lines) {
        int before = key.matches("\\d{1,6}") ? Integer.parseInt(key) : -1;
        if (before >= 0 && before < lines.size() && matches(lines.get(before), name)) {
            return before;
        }
        int found = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (matches(lines.get(i), name)) {
                if (found >= 0) {
                    return -1;
                }
                found = i;
            }
        }
        return found;
    }

    /** "Row" and "Round" count as the same, because an answer about "R" can turn one into the other. */
    private static boolean matches(Translation.Line line, String name) {
        return line.rows > 0 && plain(nameOf(line)).equals(plain(name));
    }

    private static String plain(String name) {
        return name.replaceAll("(^|: )(Rows?|Rounds?|R) (?=\\d)", "$1");
    }
}
