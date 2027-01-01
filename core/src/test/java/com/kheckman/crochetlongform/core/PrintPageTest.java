package com.kheckman.crochetlongform.core;

import java.util.Map;
import java.util.TreeMap;

public final class PrintPageTest {
    private static final String TEXT = "Cozy Hat\nRnd 1: 6 sc in MR (6)\nRnd 2: [sc, inc] x 3 (9)\nRnds 3-4: sc around\n\nStuff <b>gently</b>.";

    private static String page(boolean written, Map<String, String> notes) {
        return PrintPage.html("Cozy Hat", Translator.translate(TEXT, new Options()), written, notes, "Hook: 3 & 4 mm", false);
    }

    private static int count(String text, String part) {
        return (text.length() - text.replace(part, "").length()) / part.length();
    }

    public void testBoxesToTick() {
        String page = page(false, new TreeMap<>());
        // One for each of three rows, three repeats, and two rounds.
        Check.equal(8, count(page, "<span class=\"box\">"));
        Check.equal(8, count(page(true, new TreeMap<>()), "<span class=\"box\">"));
        Check.equal(1, count(page, "<h1>Cozy Hat</h1>"));
        Check.equal(0, count(page, "<h2>Cozy Hat</h2>"));
    }

    public void testWordsAreSafeAndComplete() {
        Map<String, String> notes = new TreeMap<>();
        notes.put("2", "Round 2\nuse <brown>");
        String page = page(false, notes);
        Check.equal(true, page.contains("Note: use &lt;brown&gt;"));
        Check.equal(true, page.contains("Hook: 3 &amp; 4 mm"));
        Check.equal(false, page.contains("<b>gently"));
        Check.equal(true, page(true, notes).contains("[sc, inc] x 3 (9)"));
        Check.equal(false, page.contains("[sc, inc]"));
    }
}
