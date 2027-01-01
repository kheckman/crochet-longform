package com.kheckman.crochetlongform.core;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Rows that point back to others are written out, and progress survives that. */
public final class ReferencesTest {
    private static final String TOP = "Row 1: Ch 11, sc in 2nd ch from hook and in each ch across. Ch 1, turn. (10)\n"
            + "Row 2: Sc in each st across. Ch 2, turn.\nRow 3: Dc in each st across. Ch 1, turn. (10)\n";

    private static List<Translation.Line> lines(String text) {
        return Translator.translate(TOP + text, new Options()).lines;
    }

    private static String last(List<Translation.Line> lines) {
        return lines.get(lines.size() - 1).plainText();
    }

    public void testOneRow() {
        Check.equal("Row 4:\nSame as row 3\n- Double crochet in each stitch across\n- Chain 1, then turn\n(10 stitches)", last(lines("Row 4: Same as row 3.")));
        Translation.Line added = lines("Row 4: Same as row 3. Fasten off.").get(3);
        Check.equal("Row 4:\nSame as row 3\n- Double crochet in each stitch across\n- Chain 1, then turn\n- Fasten off", added.plainText());
        Check.equal("Row 3: Dc in each st across. Ch 1, turn. (10)", added.behind);
    }

    public void testChangedRow() {
        Check.equal("Row 4:\nSame as row 2, except chain 1 at the end of the row rather than 2 and turn\n- Single crochet in each stitch across\n- Chain 1, then turn",
                last(lines("Row 4: Same as row 2, except ch 1 at end of row rather than 2 and turn.")));
        // The row has chain 2, so "rather than 3" is about something else and is kept as its own step.
        String other = last(lines("Row 4: Same as row 2, except ch 1 at end of row rather than 3 and turn."));
        Check.equal(true, other.contains("- Chain 2, then turn\n- Except chain 1"));
    }

    public void testSeveralRowsAreWrittenOut() {
        List<Translation.Line> lines = lines("Change to blue.\nRow 4: Sc across.\nRows 5-10: Repeat rows 3-4, 3 times.");
        Check.equal("Rows 5 to 10: Repeat rows 3-4, 3 times.", lines.get(5).plainText());
        Check.equal(6, lines.get(5).covers);
        StringBuilder names = new StringBuilder();
        for (Translation.Line line : lines.subList(6, lines.size())) {
            names.append(line.type == Translation.LineType.ROW ? line.label + "=" + line.steps.get(0).text.replaceAll("\\..*", "") : line.plainText()).append('|');
        }
        Check.equal("Row 5=Same as row 3|Change to blue.|Row 6=Same as row 4|Row 7=Same as row 3|Change to blue.|Row 8=Same as row 4|"
                + "Row 9=Same as row 3|Change to blue.|Row 10=Same as row 4|", names.toString());
        Check.equal(10, new Progress(lines, new TreeSet<>()).total);
    }

    public void testRowsOfRowsThatPointBack() {
        List<Translation.Line> lines = lines("Row 4: Same as row 2.\nRows 5-7: Same as rows 2-4.\nRows 8-13: Continue to repeat rows 2-7. At the end of row 13, fasten off.");
        Check.equal("Row 7:\nSame as row 4\n- Single crochet in each stitch across\n- Chain 2, then turn", lines.get(7).plainText());
        Check.equal("Row 13:\nSame as row 7\n- Single crochet in each stitch across\n- Chain 2, then turn\n- At the end of row 13\n- Fasten off", last(lines));
    }

    public void testSectionsComeAlong() {
        List<Translation.Line> lines = lines("Lace section:\nRow 4: Ch 3, sk 2, sc.\nPlain section:\nRow 5: Sc across.\nRows 6-9: Repeat rows 4-5.");
        Check.equal("Lace section", RowNotes.nameOf(lines.get(9)).split(": ")[0]);
        Check.equal("Row 6", lines.get(9).label);
        Check.equal("Plain section", RowNotes.nameOf(lines.get(11)).split(": ")[0]);
    }

    public void testRepeatWithNoNumberIsCounted() {
        List<Translation.Line> lines = lines("Repeat rows 2-3 until it measures 20 inches.\nFasten off.");
        Translation.Line row = lines.get(3);
        Check.equal(1, row.rows);
        Check.equal("Repeat rows 2-3 until it measures 20 inches:", row.steps.get(0).text);
        List<Repeat> repeats = Repeat.in(row);
        Check.equal(1, repeats.size());
        Check.equal(0, repeats.get(0).times);
    }

    public void testUncertainRowsAreLeftAlone() {
        for (String text : Arrays.asList("Row 4: Same as row 9.", "Rows 4-5: Repeat rounds 2-3 of body.", "Row 4: Repeat row 5.")) {
            List<Translation.Line> lines = lines(text);
            Check.equal(4, lines.size());
            Check.equal("", lines.get(3).behind);
        }
        // Three rows can't be the same as two.
        Check.equal(4, lines("Rows 4-6: Same as rows 2-3.").size());
    }

    public void testNumbersStartAgainInEachPart() {
        List<Translation.Line> lines = lines("Border\nRnd 1: Hdc around.\nRnd 2: Same as rnd 1.");
        Check.equal(true, last(lines).contains("Half double crochet in each stitch around"));
        Check.equal("", lines("Border\nRnd 1: Hdc around.\nRnd 2: Same as row 3.").get(5).behind);
    }

    public void testKeepsProgress() {
        Translation result = Translator.translate(TOP + "Rows 4-9: Repeat rows 2-3.\nRows 10-12: Repeat row 2.\nRow 13: Sc.", new Options());
        Set<Integer> done = new TreeSet<>(Arrays.asList(0, 1, 2));
        Map<String, String> repeats = new HashMap<>();
        repeats.put("3", "4");
        repeats.put("4", "2");
        Map<String, String> notes = new HashMap<>();
        notes.put("3", "Rows 4 to 9\nLooser");
        notes.put("5", "Row 13\nEnd");
        int working = Carry.over(result, done, repeats, notes, 3);
        // Line 3 became the designer's line and rows 4 to 9, of which four were done.
        Check.equal("[0, 1, 2, 4, 5, 6, 7]", done.toString());
        Check.equal("Row 8", result.lines.get(working).label);
        Check.equal("{10=2}", repeats.toString());
        Check.equal("Row 4\nLooser", notes.get("4"));
        Check.equal("Row 13\nEnd", notes.get("11"));
        RowNotes.fit(notes, result.lines);
        Check.equal(2, notes.size());
    }

    public void testFindsThePlaceAgain() {
        Translation result = Translator.translate("Lace section:\n" + TOP + "Rows 4-9: Repeat rows 2-3.", new Options());
        Set<Integer> done = new TreeSet<>();
        Check.equal(true, Carry.resume(result, done, 3, 9, "Rows 4 to 9 of 9"));
        Check.equal("[1, 2, 3]", done.toString());
        done.clear();
        Check.equal(false, Carry.resume(result, done, 2, 9, "Rows 4 to 9 of 9"));
        Check.equal(false, Carry.resume(result, done, 3, 12, "Rows 4 to 9 of 12"));
        Check.equal(0, done.size());
        // Rows done out of order are found when lines were added above them.
        done.addAll(Arrays.asList(4, 5, 8));
        Check.equal(true, Carry.resume(result, done, 3, 9, "Row 5 of 9"));
        Check.equal("[1, 2, 5]", done.toString());
    }

    public void testLongStitchNamesInTheGuide() {
        String text = Translator.translate("Abbreviations\nslip stitch (sl st): Insert hook, yarn over and pull the loop through everything that is there on the hook.\n"
                + "half double crochet slip stitch (hdc sl st): Yarn over and insert hook, yarn over and pull the loop through everything on the hook. "
                + "front post double crochet (fpdc): Yarn over and insert hook around the post, then finish it like any other double crochet.\n\nRow 1: Hdc sl st, fpdc, sl st.", new Options()).plainText();
        Check.equal(true, text.contains("Half double crochet slip stitch:\n"));
        Check.equal(true, text.contains("Front post double crochet:\n"));
    }

    public void testWordsFromARealBlanket() {
        String text = Translator.translate("Row 1: Sc in second ch from hook and in every ch across. Ch 1 and turn.\n"
                + "Row 2: Hdc sl st in first st. 1 hdc and 1 dc in next st. [1 sc, 1 hdc, and 1 dc in next st. Skip next 2 sts.] Repeat [ ] for entire row.\n"
                + "sc/hdc section:\nRow 3: Skip the st that is behind the dc you just made. Sl st to join to first st.", new Options()).plainText();
        Check.equal("Row 1:\n- Single crochet in the second chain from the hook and in each chain across\n- Chain 1, then turn\n\n"
                + "Row 2:\n- Half double crochet slip stitch in the first stitch\n- Work (1 half double crochet, 1 double crochet) in the next stitch\n"
                + "- Repeat for entire row:\n    - Work (1 single crochet, 1 half double crochet, 1 double crochet) in the next stitch\n    - Skip the next 2 stitches\n\n"
                + "sc/hdc section:\n\nRow 3:\n- Skip the stitch that is behind the double crochet you just made\n- Slip stitch to join to the first stitch", text);
    }
}
