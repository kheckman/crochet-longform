package com.kheckman.crochetlongform.core;

import java.util.Arrays;

public final class PdfTextTest {
    private static final String HEAD = "Bramble the Bear\n";

    private static String foot(int page) {
        return "\n\u00A9 Someone 2026\n" + page;
    }

    private static PdfText bear() {
        return PdfText.read(Arrays.asList(
                "Bramble the Bear\r\nA cuddly friend\r\nby Someone",
                "",
                HEAD + "Materials\nWorsted yarn in brown, about 100 yards, and a small amount of black yarn for the\nface\n5 mm hook" + foot(3),
                HEAD + "Head\nRnd 1: 6 sc in MR (6)\nRnd 2: inc around (12)\nRnd 3: *sc in next 2 sts, inc in next st, sc in next st, ch 1, sk next st; rep from *\n"
                        + "around, join with sl st in the first sc of the round, changing to color\nB at the end (18)\nStuff firmly." + foot(4),
                HEAD + "Visit my shop for many more patterns!" + foot(5),
                HEAD + "Rnd 4: sc in each st around (18)\nRnd 5: dec around (9)" + foot(6),
                HEAD + "Finishing\nSew the ears to the head and weave in ends." + foot(7),
                HEAD + "Thank you! Tag me in your photos." + foot(8)));
    }

    public void testKeepsPatternPagesInOrder() {
        PdfText pdf = bear();
        Check.equal(true, pdf.hasPattern);
        Check.equal("[1, 5, 8]", pdf.skipped.toString());
        Check.equal("[2]", pdf.pictures.toString());
        Check.equal("Pages 1, 5 and 8 didn\u2019t look like part of the pattern and were left out. "
                + "Page 2 has no text to read. Check for photos, charts or scanned steps there.", pdf.note());
        Check.equal("Materials\nWorsted yarn in brown, about 100 yards, and a small amount of black yarn for the face\n5 mm hook\n"
                + "Head\nRnd 1: 6 sc in MR (6)\nRnd 2: inc around (12)\nRnd 3: *sc in next 2 sts, inc in next st, sc in next st, ch 1, sk next st; "
                + "rep from * around, join with sl st in the first sc of the round, changing to color B at the end (18)\nStuff firmly.\n"
                + "Rnd 4: sc in each st around (18)\nRnd 5: dec around (9)\nFinishing\nSew the ears to the head and weave in ends.", pdf.text);
    }

    public void testFullTextKeepsEverythingButPageFurniture() {
        String full = bear().full;
        Check.equal(true, full.contains("A cuddly friend"));
        Check.equal(true, full.contains("Visit my shop"));
        Check.equal(false, full.contains("\u00A9"));
    }

    public void testScannedPdf() {
        PdfText pdf = PdfText.read(Arrays.asList("", " \n ", "1"));
        Check.equal(false, pdf.hasPattern);
        Check.equal("", pdf.full);
        Check.equal("[1, 2, 3]", pdf.pictures.toString());
    }

    public void testRepeatedRowsAreNotPageFurniture() {
        PdfText pdf = PdfText.read(Arrays.asList("Row 1: sc across (20)\nHat", "Row 1: sc across (20)\nHat", "Row 1: sc across (20)\nHat"));
        Check.equal("Row 1: sc across (20)\nRow 1: sc across (20)\nRow 1: sc across (20)", pdf.text);
    }

    public void testBrokenCountIsNotANewRow() {
        PdfText pdf = PdfText.read(Arrays.asList("Row 1: (Sc) x 1, (MB) x 1, (Sc) x 127, (MB) x 1, (Sc) x\n1.  Ch1, turn (2 MB, 129 Sc)\n\nRow 2: Sc in each st across"));
        Check.equal("Row 1: (Sc) x 1, (MB) x 1, (Sc) x 127, (MB) x 1, (Sc) x 1.  Ch1, turn (2 MB, 129 Sc)\n\nRow 2: Sc in each st across", pdf.text);
        String pasted = "Row 1: (Sc) x 1, (Sc) x\n1. Ch1, turn (2 Sc)";
        Check.equal("Row 1:\n- Single crochet in the next stitch\n- Single crochet in the next stitch\n- Chain 1, then turn\n(2 single crochet)",
                Translator.translate(pasted, new Options()).plainText());
    }

    public void testHyphens() {
        String filler = "This line is here to set the usual width of the page for the test.\n";
        PdfText pdf = PdfText.read(Arrays.asList(filler + "Row 1: work a half double cro\u0002\r\nchet in each stitch across the row, then ch-\n3 and turn\n"
                + "Row 2: sc in next st, dc in ch-\nsp"));
        Check.equal(true, pdf.full.contains("Row 1: work a half double crochet in each stitch across the row, then ch-3 and turn\nRow 2: sc in next st, dc in ch-sp"));
    }
}
