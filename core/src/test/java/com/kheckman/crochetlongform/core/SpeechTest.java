package com.kheckman.crochetlongform.core;

import java.util.List;

public final class SpeechTest {
    private static final List<Translation.Line> LINES = Translator.translate("Rnd 1: 6 sc in MR (6)\n"
            + "Rnd 2: [sc, inc] x 3 (9)\nRnds 3-4: sc around\n\nStuff the ball.\n\nRnd 5: dec around", new Options()).lines;

    private static String say(int finished, int row, String step, String counts, boolean fresh, boolean written) {
        Place place = row < 0 ? null : Place.of(LINES.get(row), step, counts);
        return Speech.arrive(LINES, finished, row, place, fresh, written, "");
    }

    public void testNewRow() {
        Check.equal("Round 1 done, 6 stitches. Round 2. Do this 3 times: Single crochet in the next stitch.", say(0, 1, null, null, true, false));
    }

    public void testStepsAndRepeats() {
        Check.equal("Work 2 single crochet in the next stitch.", say(-1, 1, "2", null, false, false));
        Check.equal("Repeat 2 of 3. Single crochet in the next stitch.", say(-1, 1, "1", "1", false, false));
        Check.equal("Round 2 of 2. Single crochet in each stitch around.", say(-1, 2, "0", "1", false, false));
    }

    public void testNotesAboveARowAreSaid() {
        Check.equal(true, say(2, 4, null, null, true, false).startsWith("Rounds 3 to 4 done. Stuff the ball. Round 5. "));
        Check.equal("Round 5 done. All done.", say(4, -1, null, null, false, false));
        Check.equal(true, Speech.arrive(LINES, -1, 0, Place.of(LINES.get(0), null, null), true, false, "small hook")
                .endsWith(" Your note: small hook."));
    }

    public void testLastInstructionsAreSaid() {
        List<Translation.Line> lines = Translator.translate("Rnd 1: 6 sc in MR (6)\n\nFasten off.", new Options()).lines;
        Check.equal("Round 1 done, 6 stitches. Fasten off. All done.", Speech.arrive(lines, 0, -1, null, false, false, ""));
    }

    public void testShorthandIsSaidInPlainWords() {
        Check.equal("Round 2. Do this 3 times: Single crochet in the next stitch. Work 2 single crochet in the next stitch. 9 stitches.",
                say(-1, 1, null, null, true, true));
        Check.equal("1 of 3 repeats done.", say(-1, 1, null, "1", false, true));
    }
}
