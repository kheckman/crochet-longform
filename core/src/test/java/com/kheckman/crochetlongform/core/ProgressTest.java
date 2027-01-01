package com.kheckman.crochetlongform.core;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

public final class ProgressTest {
    private static Progress at(String text, Integer... ticked) {
        List<Translation.Line> lines = Translator.translate(text, new Options()).lines;
        return new Progress(lines, new HashSet<>(Arrays.asList(ticked)));
    }

    public void testRows() {
        String text = "Row 1: sc across\nRow 2: sc across\nRows 3-6: sc across\nFasten off.";
        Check.equal("0 of 6 rows done", at(text).byCount);
        Check.equal("Row 1 of 6", at(text).byRow);
        Check.equal("5 of 6 rows done", at(text, 0, 2).byCount);
        // Row 2 was skipped, so it is what is left.
        Check.equal("Row 2 of 6", at(text, 0, 2).byRow);
        Check.equal("All 6 rows done", at(text, 0, 1, 2).byRow);
        Check.equal(-1, at(text, 0, 1, 2).next);
    }

    public void testStartingPartWayThrough() {
        Check.equal("Row 3 of 3", at("Row 1: sc across\nRow 2: sc across\nRow 3: sc across", 1).byRow);
    }

    public void testParts() {
        String text = "HEAD\nRnd 1: 6 sc in MR\nRnd 2: sc around\n\nEARS\nRnd 1: 5 sc in MR\nRnd 2: sc around\nRnd 3: sc around";
        Check.equal("Round 2 of 2 \u00B7 HEAD", at(text, 1).byRow);
        Check.equal("Round 1 of 3 \u00B7 EARS", at(text, 1, 2).byRow);
        Check.equal("2 of 5 rounds done", at(text, 1, 2).byCount);
    }

    public void testFriendlyPlace() {
        String text = "HEAD\nRnd 1: 6 sc in MR\nRnd 2: sc around\n\nEars\nRnd 1: 5 sc in MR";
        Check.equal("Head: round 2 of 2", at(text, 1).here);
        Check.equal("Ears: round 1 of 1", at(text, 1, 2).here);
        Check.equal("Row 2 of 2", at("Row 1: sc across\nRow 2: sc across", 0).here);
        Check.equal("Finished", at("Row 1: sc across", 0).here);
    }

    public void testSampleNeedsNoAnswers() {
        Translation sample = Translator.translate(Sample.TEXT, new Options());
        Check.equal(0, sample.issues.size());
        Check.equal(8, new Progress(sample.lines, new HashSet<>()).total);
        Check.equal(Terms.US, Terms.detect(Sample.TEXT).terms);
        Check.equal(Sample.TEXT, PatternText.isolate(Sample.TEXT).text);
    }
}
