package com.kheckman.crochetlongform.core;

import java.util.List;

public final class PhotoCheckTest {
    private static String fixed(String text) {
        return PhotoCheck.apply(text, PhotoCheck.check(text));
    }

    public void testCleanTextHasNoDoubts() {
        String text = "Ball\nRnd 1: 6 sc in the magic loop (6)\nRnd 2: inc * 6 (12)\nRnd 3: [sc, inc] * 6 (18)\nRnd 4: 18 sc (18)\n"
                + "Rnd 5: 3 sc, [sc, dec] x 4, 3 sc (14)\nRnds 6-7: sc in each st around (14)\nStuff the ball.\nRnd 8: dec * 7 (7)";
        Check.equal(0, PhotoCheck.check(text).size());
    }

    public void testNumbersAreWorkedOutFromTheStitches() {
        Check.equal("R1. MAGIC RING 6 (6)\nR2. INC IN EACH AROUND (12)\nR3. *SC, INC* REP 6 TIMES (18)\nR4. *SC 2, INC* REP 6 TIMES (24)",
                fixed("R1. MAGIC RING \u00A7 (5)\nR2. INC IN EACH AROUND (12)\nR3. *SC, INC* REP \u00A9 TIMES (16)\nR4. *SC 2, INC* REPS TIMES (2%)"));
    }

    public void testWordsAndStars() {
        Check.equal("R1. MAGIC RING 5 (5)\nR2. INC IN EACH AROUND (10)\nR3. *SC, INC* REP 5 TIMES (15)\nR4. *SC, INC, SC* REP 5 TIMES (20)",
                fixed("RI. MGIC RING 5 (5)\nRZ. TNC IN EACH AROUND (10)\nR3. *S0, THC\u2122 REP 5 TINES (15)\nRy. \u201CSC, IAC, SE REP 5 TIRES (20)"));
        Check.equal("Row 1: 5 sc, 2 dc", fixed("Row 1: 5 5c, 2 dc"));
    }

    public void testNoSuggestionThatContradictsTheRowBefore() {
        // 4 and 7 would also make 42, but would use 35 of the 36 stitches.
        String text = "R1. MR 6 (6)\nR2. INC IN EACH AROUND (12)\nR3. *SC, INC* REP 6 TIMES (18)\nR4. *SC 2, INC* REP 6 TIMES (24)\n"
                + "R5. *SC 3, INC* REP 6 TIMES (30)\nR6. *SC 4, INC* REP 6 TIMES (36)\nR7. *SC 9, INC* REP \u00A7 TIMES (42)";
        Check.equal(true, fixed(text).endsWith("R7. *SC 5, INC* REP 6 TIMES (42)"));
    }

    public void testRowThatDoesNotAddUpIsShownButNotChanged() {
        String text = "Row 1: 20 sc (20)\nRow 2: 20 sc (31)";
        List<PhotoCheck.Item> items = PhotoCheck.check(text);
        Check.equal(1, items.size());
        Check.equal("31", items.get(0).read);
        Check.equal("", items.get(0).suggestion);
        Check.equal(text, PhotoCheck.apply(text, items));
    }

    public void testRowNumberOutOfOrder() {
        Check.equal("Row 4: sc across\nRow 5: sc across\nRow 6: sc across", fixed("Row 4: sc across\nRow 8: sc across\nRow 6: sc across"));
    }

    // ---- Lines -----------------------------------------------------------------------

    private static String words(int line, int x, String text) {
        StringBuilder out = new StringBuilder();
        for (String word : text.split(" ")) {
            int right = x + word.length() * 10;
            out.append(line).append('\t').append(x).append('\t').append(line * 30).append('\t').append(right).append('\t')
                    .append(line * 30 + 20).append("\t90\t").append(word).append('\n');
            x = right + 8;
        }
        return out.toString();
    }

    public void testSideBySidePatterns() {
        StringBuilder in = new StringBuilder();
        for (int i = 1; i <= 4; i++) {
            in.append(words(i, 10, "R" + i + ". sc around"));
            in.append(words(i, 400, "R" + i + ". dc around"));
        }
        Check.equal("Left side\n\nR1. sc around\nR2. sc around\nR3. sc around\nR4. sc around\n\n"
                + "Right side\n\nR1. dc around\nR2. dc around\nR3. dc around\nR4. dc around", PhotoText.read(in.toString()).text);
    }

    public void testWrappedNoteIsJoinedAndRowsAreNot() {
        String in = words(1, 10, "Use a stitch marker to mark the start and the") + words(2, 10, "end of each round.")
                + words(3, 10, "Rnd 1: 6 sc in the magic loop and pull it shut") + words(4, 10, "Rnd 2: inc around");
        Check.equal("Use a stitch marker to mark the start and the end of each round.\nRnd 1: 6 sc in the magic loop and pull it shut\n"
                + "Rnd 2: inc around", PhotoText.read(in).text);
    }

    public void testPictureScrapsAreListed() {
        PhotoText photo = PhotoText.read(words(1, 10, "Rnd 1: 6 sc in MR") + words(2, 10, "e% Ff ,").replace("\t90\t", "\t20\t"));
        Check.equal("Rnd 1: 6 sc in MR", photo.text);
        Check.equal("e% Ff ,", photo.left);
    }
}
