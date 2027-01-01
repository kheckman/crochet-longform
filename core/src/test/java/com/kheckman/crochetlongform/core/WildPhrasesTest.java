package com.kheckman.crochetlongform.core;

/** Ways of writing that were found in patterns on real websites. The patterns here are made up. */
public final class WildPhrasesTest {
    private static Translation read(String text) {
        return Translator.translate(text, new Options());
    }

    private static String only(String row) {
        Translation result = read(row);
        Check.equal(0, result.issues.size());
        return result.plainText();
    }

    public void testBorderRounds() {
        Translation result = read("Border\nBorder Round 1: Sc around.\nBorder Rounds 2 & 3: Repeat Round 1.\nBorder Rnd 4: Sl st into the top of the 1st sc made to join.");
        Check.equal("Border round 1:\n- Single crochet in each stitch around", result.lines.get(1).plainText());
        Check.equal(true, result.lines.get(2).plainText().endsWith("Single crochet in each stitch around"));
        Check.equal("Border round 4:\n- Slip stitch into the top of the 1st single crochet made to join", result.lines.get(3).plainText());
        Check.equal(4, new Progress(result.lines, new java.util.TreeSet<>()).total);
    }

    public void testNumbersInWords() {
        Translation result = read("Square (UK terms)\n\nRound One:\n\nCh4 and ss into the first ch to form a ring.\n\nCh2 and work 2tr into the ring.\n\nRound Two:\n\nSs into the next space.");
        Check.equal("Round 1:\n- Chain 4\n- Slip stitch into the first chain to form a ring\n- Chain 2\n- Work 2 treble crochet into the ring", result.lines.get(1).plainText());
        Check.equal("Round 2", result.lines.get(2).label);
    }

    public void testRowsWithNoEnd() {
        Translation.Line row = read("Row 1: Sc across.\nRow 2 and on: Repeat Row 1 until it measures 40 inches (approx. 90 rows).").lines.get(1);
        Check.equal("Row 2", row.label);
        Check.equal(true, row.steps.get(0).header);
        Check.equal(0, Repeat.in(row).get(0).times);
    }

    public void testRowsRepeatedANumberOfTimes() {
        Translation result = read("Row 1: Sc across.\nRow 2: Dc across.\nRepeat rows 1-2 twelve times (13 stripes).");
        Check.equal(12, Repeat.in(result.lines.get(2)).get(0).times);
    }

    public void testRowInAnotherColor() {
        Check.equal("Round 2:\nWith color B, repeat Round 1\n- With color B\n- Single crochet in each stitch around\n- Join",
                read("Round 1: With color A, sc around; join.\nRound 2: With color B, repeat Round 1.").lines.get(1).plainText());
    }

    public void testAdviceIsNotARow() {
        Translation result = read("Magic ring\n1. Loop the yarn twice\n2. Put the hook under both loops\n3. Pull through. The first stitch is ready!\n\n1. 6 sc in MR\n2. inc around");
        Check.equal(2, new Progress(result.lines, new java.util.TreeSet<>()).total);
    }

    public void testStitchesGoIntoTheRing() {
        Check.equal("Round 1:\n- Magic circle\n- Chain 2\n- Work 11 double crochet in the magic circle\n- Join\n(11 stitches)",
                only("Rnd 1: Magic circle, ch 2, 11 dc, join (11 stitches)"));
        Check.equal(true, only("Rnd 1: 6 sc in MR, sc in next 2 sts, 3 sc").endsWith("- Single crochet in each of the next 3 stitches"));
    }

    public void testSmallThings() {
        Check.equal("Row 1:\n- Work 41 foundation half double crochet", only("Row 1: fhdc 41"));
        Check.equal("Row 1:\n- Chain 20\n- Double crochet in the 4th chain from the hook\n- Double crochet in each chain across", only("Row 1: chain 20 (in 4th chain from hook double crochet) double crochet in every chain across"));
        Check.equal("Row 1:\n- Work 2 double crochet in the next chain\n- Chain 1", only("Row 1: In the next ch, make 2 dc in the same ch. Ch 1."));
        Check.equal("Round 1:\n- Work 4 single crochet both through arm and body\n- Bind off", only("Round 1: 4 sc both through arm and body. Bind off."));
        Check.equal("Row 1:\n- Work 4 single crochet into the next stitch (shell created)", only("Row 1: Make 4 sc into the next st (shell created)."));
    }

    public void testStartsAtThePatternsOwnMaterials() {
        String text = PatternText.isolate("Hook: 5 mm\n\nThis other yarn is lovely too.\n\nMaterials\nYarn\n\nRow 1: sc across").text;
        Check.equal(true, text.startsWith("Materials"));
        Check.equal(true, PatternText.isolate("Gauge: 9 sts\n\nAbbreviations\nsc = single crochet\n\nRow 1: sc").text.startsWith("Gauge"));
    }

    public void testUntidyPages() {
        String rows = "<p>Rnd 1: 6 sc in MR (6)</p><p>Rnd 2: inc around (12)</p><p>Rnd 3: sc around (12)</p>";
        Check.equal(true, WebPage.read("<html><head><title>x</title><meta name=a><body><div>" + rows + "</div></body></html>").hasPattern);
        Check.equal(true, WebPage.read("<body><svg class=i /><p>Hi</p>" + rows + "</body>").hasPattern);
        Check.equal(true, WebPage.read("<p>Round One:</p><p>Ch4 and ss into the first ch.</p><p>Round Two:</p><p>Ch2, 2tr into the next space.</p>").hasPattern);
        Check.equal(false, WebPage.read("<p>Round 1:</p><p>Ann beat Bob.</p><p>Round 2:</p><p>Bob beat Ann.</p>").hasPattern);
    }

    public void testPatternInsideClutter() {
        String rows = "<p>Rnd 1: 6 sc in MR (6)</p><p>Rnd 2: inc around (12)</p><p>Rnd 3: sc around (12)</p>";
        Check.equal(true, WebPage.read("<body><div class='comments-open'>" + rows + "</div></body>").hasPattern);
        Check.equal(true, WebPage.read("<body><div class='post print comments'>" + rows + "</div></body>").hasPattern);
        Check.equal(true, WebPage.read("<div class='elementor-widget-text-editor'><p>Rnd 1: 6 sc &rarr; (6)</p></div><div class='elementor-widget-text-editor'><p>Rnd 2: inc (12)</p></div>").text.contains("\u2192"));
    }
}
