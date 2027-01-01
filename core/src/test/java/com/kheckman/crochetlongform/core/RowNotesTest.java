package com.kheckman.crochetlongform.core;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class RowNotesTest {
    private static List<Translation.Line> lines(String text) {
        return Translator.translate(text, new Options()).lines;
    }

    private static Map<String, String> note(List<Translation.Line> lines, int row, String text) {
        Map<String, String> notes = new TreeMap<>();
        notes.put(String.valueOf(row), RowNotes.keep(lines.get(row), text));
        return notes;
    }

    public void testStaysOnItsRow() {
        List<Translation.Line> lines = lines("Row 1: ch 10\nRow 2: sc across");
        Map<String, String> notes = note(lines, 1, " 3.5 mm hook\nlooser ");
        Check.equal("", RowNotes.fit(notes, lines));
        Check.equal("3.5 mm hook\nlooser", RowNotes.text(notes.get("1")));
    }

    public void testFollowsItsRow() {
        Map<String, String> notes = note(lines("Row 2: sc across\nRow 3: sc across"), 1, "loose");
        Check.equal("", RowNotes.fit(notes, lines("Row 1: ch 10\nRow 2: sc across\nRow 3: sc across")));
        Check.equal("loose", RowNotes.text(notes.get("2")));
        Check.equal(1, notes.size());
    }

    public void testNothingIsLost() {
        Map<String, String> notes = note(lines("Row 1: ch 10\nRow 2: sc across"), 1, "loose");
        Check.equal("Row 2: loose", RowNotes.fit(notes, lines("Row 1: ch 10")));
        Check.equal(0, notes.size());
    }

    public void testPartsAreToldApart() {
        String ears = "HEAD\nRnd 1: 6 sc in MR\nRnd 2: sc around\n\nEARS\nRnd 1: 5 sc in MR\nRnd 2: sc around";
        List<Translation.Line> lines = lines(ears);
        Map<String, String> notes = note(lines, 5, "darker brown");
        Check.equal("", RowNotes.fit(notes, lines("Cute Bear\n\n" + ears)));
        Check.equal("darker brown", RowNotes.text(notes.get("6")));
    }
}
