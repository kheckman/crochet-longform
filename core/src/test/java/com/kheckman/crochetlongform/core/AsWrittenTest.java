package com.kheckman.crochetlongform.core;

import java.util.HashSet;
import java.util.List;

/** Following a pattern in the designer's own shorthand. */
public final class AsWrittenTest {
    private static final String TEXT = "Cozy Hat\nRnd 1: 6 sc in MR (6)\nRnd 2 (RS) - [sc, inc] x 3\n"
            + "Repeat the last round until it measures 4 inches.\n3) sc around\nNow zzt the brim.";

    private static Translation read(Options options) {
        return Translator.translate(TEXT, options);
    }

    private static int rows(Translation result) {
        return new Progress(result.lines, new HashSet<>()).total;
    }

    public void testKeepsTheDesignersWords() {
        List<Translation.Line> lines = read(new Options()).lines;
        Check.equal("Cozy Hat", lines.get(0).written);
        Check.equal("Rnd 1", lines.get(1).mark);
        Check.equal("6 sc in MR (6)", lines.get(1).written);
        Check.equal("Rnd 2 (RS)", lines.get(2).mark);
        Check.equal("[sc, inc] x 3", lines.get(2).written);
        Check.equal("3", lines.get(4).mark);
        Check.equal("sc around", lines.get(4).written);
        Check.equal(3, Repeat.in(lines.get(2)).get(0).times);
    }

    public void testCountsALineAsARow() {
        Check.equal(3, rows(read(new Options())));
        Options options = new Options();
        Translation.Line line = read(options).lines.get(3);
        options.decisions.put(line.key, Translation.IS_ROW);
        Translation result = read(options);
        Check.equal(4, rows(result));
        Check.equal(line.written, result.lines.get(3).written);
        Check.equal(line.key, result.lines.get(3).key);
        Check.equal("", result.lines.get(3).mark);
    }

    public void testLeavesARowOut() {
        Options options = new Options();
        options.decisions.put(read(options).lines.get(4).key, Translation.NOT_A_ROW);
        Translation result = read(options);
        Check.equal(2, rows(result));
        Check.equal("3) sc around", result.lines.get(4).written);
    }

    public void testJoinsTheLineAbove() {
        Options options = new Options();
        options.decisions.put(read(options).lines.get(3).key, Translation.JOINED);
        Translation result = read(options);
        Check.equal(3, rows(result));
        Check.equal("[sc, inc] x 3 Repeat the last round until it measures 4 inches.", result.lines.get(2).written);
        Check.equal(5, result.lines.size());
    }

    public void testEveryRowHasItsOwnQuestions() {
        Translation result = Translator.translate("Rnd 1: 6 sc in MR\nRnd 2: qzt 3\nRnd 3: sc 2, qzt 4", new Options());
        Check.equal(0, result.lines.get(0).unclear.size());
        Check.equal(1, result.issues.size());
        Check.equal(result.issues.get(0).key, result.lines.get(1).unclear.get(0).key);
        Check.equal(result.issues.get(0).key, result.lines.get(2).unclear.get(0).key);
    }

    public void testAnswersKeepFinishedRows() {
        String text = "R1: ch 7\nR2: sc 6";
        Options options = new Options();
        String before = Translator.translate(text, options).outline();
        Check.equal(1, Translator.translate(text, options).lines.get(0).unclear.size());
        options.patternEdits.put("r", "round");
        Check.equal(before, Translator.translate(text, options).outline());
    }

    public void testRepeatsAreToldApart() {
        List<Repeat> repeats = Repeat.in(Translator.translate("Rnd 4: [sc 2, inc] x 3, [sc, ch 1] x 2", new Options()).lines.get(0));
        Check.equal("1st repeat", repeats.get(0).caption(repeats));
        Check.equal("2nd repeat", repeats.get(1).caption(repeats));
        Check.equal("", repeats.get(0).caption(repeats.subList(0, 1)));
        repeats = Repeat.in(Translator.translate("Rnd 4: [sc 2, (ch 1, sc) x 2] x 3", new Options()).lines.get(0));
        Check.equal("2nd repeat, inside the 1st", repeats.get(0).caption(repeats));
    }
}
