package com.kheckman.crochetlongform.core;

import java.util.List;

/** Names of pictures in the text, and finding the rows they belong to. */
public final class PicturesTest {
    private static String row(String text) {
        Translation result = Translator.translate("Rnd 1: " + text, new Options());
        Check.equal(0, result.issues.size());
        return result.plainText().replace("Round 1:\n", "");
    }

    public void testNamesAreNotStitches() {
        Check.equal("- Single crochet in each of the next 2 stitches (a)\n- Chain 1 (b)\n- Skip the next stitch (c)", row("Sc in next 2 sts (a), ch 1 (b), sk 1 st (c)."));
        Check.equal("- (A) Single crochet in the next stitch\n- (B) Chain 2\n- (C) Double crochet in the next stitch", row("(A) Sc in next st, (B) ch 2, (C) dc in next st."));
        Check.equal("- Single crochet in the next stitch (Image (a))", row("Sc in next st (Image (a))."));
        Check.equal("- Single crochet in the next stitch (pic. 3)\n- Double crochet in the next stitch (photos 6-8)", row("Sc in next st (pic. 3), dc in next st (photos 6-8)."));
        Check.equal("- Single crochet in each stitch around\n- See Fig. 2", row("Sc around, see Fig. 2."));
        Check.equal("- Single crochet in each stitch around\n- See images (c) and (d)", row("Sc around. See images (c) and (d)."));
        Check.equal("- Single crochet in each stitch around (b, c and d)", row("Sc around (b, c and d)."));
    }

    public void testLettersThePatternDefinesKeepTheirMeaning() {
        Translation result = Translator.translate("Abbreviations\nB = bobble stitch\n\nRnd 1: sc 3, (B) x 2", new Options());
        Check.equal(true, result.plainText().contains("bobble"));
    }

    public void testFindsNames() {
        Check.equal("[a, b]", Labels.in("(Fig A) and fig. B").toString());
        Check.equal("[6, 7, 8]", Labels.in("photos 6-8").toString());
        Check.equal("[a, b, c, 4a]", Labels.in("images (a) to (c), Figure 4a").toString());
        Check.equal("[1]", Labels.in("see Fig 1, 2 dc in next st").toString());
        Check.equal("[]", Labels.in("Take a photo a day (6) (ch 2) (2x) pictures I took").toString());
        Check.equal("Fig 1", Labels.nameOf("Fig 1: insert hook"));
        Check.equal("insert hook", Labels.restOf("(a) insert hook"));
        Check.equal("", Labels.nameOf("a photo of the hat"));
    }

    public void testReadsCaptions() {
        List<Pictures.Picture> pictures = Pictures.describe("P\t1\t50\t100\t150\t200\nP\t1\t200\t100\t300\t200\nP\t1\t350\t100\t450\t200\n"
                + "T\t1\t50\t60\t100\t72\tRow 1: \nT\t1\t101\t60\t300\t72\tsc across (Fig A).\nT\t1\t85\t204\t115\t216\tFig A\n"
                + "T\t1\t235\t204\t265\t216\tFig B\nT\t1\t210\t218\t290\t230\t(skip this st)\nT\t1\t355\t105\t362\t117\tc\n"
                + "T\t1\t50\t250\t300\t262\tRow 2: dc across.");
        Check.equal("Fig A||Row 1: sc across (Fig A).", show(pictures.get(0)));
        Check.equal("Fig B|(skip this st)|Row 1: sc across (Fig A).", show(pictures.get(1)));
        Check.equal("c||Row 1: sc across (Fig A).", show(pictures.get(2)));
    }

    private static String show(Pictures.Picture picture) {
        return picture.label + "|" + picture.caption + "|" + picture.near;
    }

    public void testPicturesFollowTheirRows() {
        Translation result = Translator.translate("Row 1: Ch 5.\nRow 2: Sc across (Fig A), ch 1 (Fig B).\nFig A Fig B\n(sc here)\nRow 3: Dc across.\n"
                + "Rows 4-7: Repeat rows 2-3.\nEdging\nRow 8: Hdc (Fig A).\nFig A", new Options());
        Pictures.Shown shown = Pictures.arrange(Pictures.read("Fig A\0(sc here)\0Row 2: Sc across (Fig A), ch 1\0Fig B\0\0Row 2: Sc across\0"
                + "\0\0Row 3: Dc across.\0Fig A\0\0Row 8: Hdc (Fig A).\0\0\0Cozy Blanket\0"), result);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < result.lines.size(); i++) {
            if (!shown.lines.get(i).isEmpty()) {
                out.append(result.lines.get(i).label).append(shown.lines.get(i));
            }
        }
        // The third belongs only beside row 3. "Fig A" of row 8 is another picture.
        Check.equal("Row 2[0, 1]Row 3[2]Row 4[0, 1]Row 6[0, 1]Row 8[3]", out.toString());
        Check.equal("[[0], [1]]", shown.steps.get(1).toString());
        Check.equal("[4]", shown.rest.toString());
        Check.equal(3, shown.hidden.size());
    }
}
