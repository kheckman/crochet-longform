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
        Check.equal(true, only("Rnd 1: 6 sc in MR, sc in next 2 sts, 3 hdc").endsWith("- Half double crochet in each of the next 3 stitches"));
    }

    private static final String SECTIONS = "Sizes: S (M, L)\n\nRow 1: Ch 20 (22, 24).\nRow 2: Sc across.\n\nS (L)\nRow 3: Dc across.\nRow 4: Repeat Row 3.\n\nM\nRow 3: Hdc across.\n\nEdging\nRow 5: Sl st across.";

    public void testRowsForOtherSizesAreNotCounted() {
        Options options = new Options();
        options.size = 1;
        Translation result = Translator.translate(SECTIONS, options);
        java.util.Set<Integer> done = new java.util.TreeSet<>();
        Progress progress = new Progress(result.lines, done);
        Check.equal(4, progress.total);
        StringBuilder order = new StringBuilder();
        while (progress.next >= 0) {
            order.append(result.lines.get(progress.next).plainText().replaceAll("(?s)\n- ", "/")).append(';');
            done.add(progress.next);
            progress = new Progress(result.lines, done);
        }
        Check.equal("Row 1:/Chain 22;Row 2:/Single crochet in each stitch across;Row 3:/Half double crochet in each stitch across;Row 5:/Slip stitch in each stitch across;", order.toString());
        // Every size counts until one is chosen, and the rows keep their places, so older ticks still fit.
        Translation all = Translator.translate(SECTIONS, new Options());
        Check.equal(6, new Progress(all.lines, new java.util.TreeSet<>()).total);
        Check.equal(all.outline(), result.outline());
    }

    public void testNextPartAfterAnotherSizeCounts() {
        Options options = new Options();
        options.size = 0;
        String start = "Sizes: S (M, L)\n\nRow 1: Ch 20 (22, 24).\n\nS\nRow 2: Dc across.\n\nM (L)\nRow 2: Hdc across.\nNote: keep it loose.\nRow 3: Sc across.\n\n";
        for (String next : new String[] {"BACK PANEL - make one\nRow 4: Sc across.", "Pocket, make 2\nRow 4: Sc across.", "Row 1: Ch 9.", "Sleeve\nRow 4: Sc across."}) {
            Check.equal(3, new Progress(Translator.translate(start + next, options).lines, new java.util.TreeSet<>()).total);
        }
        Check.equal(2, new Progress(Translator.translate(start, options).lines, new java.util.TreeSet<>()).total);
    }

    public void testRowForAnotherSizeCanBeCounted() {
        Options options = new Options();
        options.size = 1;
        Translation result = Translator.translate(SECTIONS, options);
        for (Translation.Line line : result.lines) {
            if (line.label.equals("Row 4")) {
                Check.equal(true, line.otherSize);
                options.decisions.put(line.key, Translation.IS_ROW);
            }
        }
        result = Translator.translate(SECTIONS, options);
        Check.equal(5, new Progress(result.lines, new java.util.TreeSet<>()).total);
        Check.equal(true, result.plainText().contains("Row 4:"));
    }

    public void testSizesInSeveralBrackets() {
        String text = "Sizes: XS(S, M, L)(XL, 2XL)\n\nRow 1: Fhdc 54(58, 62, 70)(74, 82), turn.\nRow 2: Hdc across, turn. <54(58, 62, 70)(74, 82)>\nRows 3-20 (22, 24, 26) (28, 30): Repeat row 2.";
        Translation all = read(text);
        Check.equal(java.util.Arrays.asList("XS", "S", "M", "L", "XL", "2XL"), all.sizes);
        Check.equal("Row 1:\n- Work 54 (58, 62, 70, 74, 82) foundation half double crochet, then turn", all.lines.get(1).plainText());
        Check.equal("Rows 3 to 20 (22, 24, 26, 28, 30)", all.lines.get(3).label);
        Check.equal(18, all.lines.get(3).rows);
        Options chosen = new Options();
        chosen.size = 4;
        Translation one = Translator.translate(text, chosen);
        Check.equal("Row 1:\n- Work 74 foundation half double crochet, then turn", one.lines.get(1).plainText());
        Check.equal("Row 2:\n- Half double crochet in each stitch across, then turn\n(74 stitches)", one.lines.get(2).plainText());
        Check.equal(28, new Progress(one.lines, new java.util.TreeSet<>()).total);
    }

    public void testSizesInEverySecondBracket() {
        Options chosen = new Options();
        chosen.size = 3;
        Check.equal("Row 1:\n- Chain 74\n- Single crochet in each chain across",
                Translator.translate("XS (S) M (L) XL\n\nRow 1: Ch 54 (60) 68 (74) 82, sc in each ch across.", chosen).lines.get(1).plainText());
        Check.equal(1, read("Row 1: Sc 8 (8) 10 dc, turn.").issues.size());
    }

    public void testCountsWithATitle() {
        Check.equal("Row 1:\n- Half double crochet in each of the next 24 stitches\n(24 stitches)", only("Row 1: Hdc 24 sts. Total stitch count = 24"));
    }

    public void testIncreaseWithoutAPlace() {
        String row = "Rnd 3: *2 dc, dc in next st*, join (33 sts)";
        Issue issue = read(row).issues.get(0);
        Options chosen = new Options();
        chosen.decisions.put(issue.key, Issue.ALL_EACH);
        Translation increase = Translator.translate(row, chosen);
        Check.equal(0, increase.issues.size());
        Check.equal(true, increase.plainText().contains("Work 2 double crochet in the next stitch\n"));
        chosen.decisions.put(issue.key, Issue.ONE_EACH);
        Check.equal(true, Translator.translate(row, chosen).plainText().contains("Double crochet in each of the next 2 stitches\n"));
        Check.equal(1, read("Rnd 3: *dc in next st, 2 dc*, join (33 sts)").issues.size());
        only("Rnd 3: *2 sc, inc*, join. Ch 1, 2 sc, turn.");
    }

    public void testCountsWithANote() {
        Check.equal("Row 1:\n- Turn\n- Chain 2\n- Half double crochet in each stitch\n- The count includes chain 2 as one stitch\n(27 (30) stitches)",
                only("Row 1: Turn, ch 2, hdc in each stitch. Total stitch count = 27 (30), including ch 2 as one stitch"));
        Check.equal(true, only("Round 2: Hdc in each st. Total stitch count = 56. Then tie off.").endsWith("(56 stitches)"));
        Check.equal(true, only("Row 1: Dc in each ch. Total stitch count including 2 skipped ch as one dc stitch = 65 (73, 81)").endsWith("(65 (73, 81) stitches)"));
    }

    public void testRepeatStarToStar() {
        String expected = "Row 1:\n- Do this 15 (16) times:\n    - Single crochet in the next stitch\n    - Double crochet in the next stitch";
        Check.equal(expected, only("Row 1: *Sc, dc.* Repeat * to * 15 (16) times."));
        Check.equal(expected, only("Row 1: *Sc, dc, repeat * to * 15 (16) times."));
    }

    public void testSizesInSentences() {
        Translation result = read("XXS (XS, S, M, L)\n\nRow 1: Ch 10 (12, 14, 16, 18). For sizes XXS, S, and L work one more regular dc.\nRow 2: Hdc across.\nRow 3: Repeat row 2. (Hdc)");
        Check.equal(0, result.issues.size());
        Check.equal(Translation.LineType.HEADING, result.lines.get(0).type);
        Check.equal("For sizes XXS, S, and L work one more regular double crochet", result.lines.get(1).steps.get(1).text);
    }

    public void testSectionsForSomeSizes() {
        String text = "XS (S, M, L)\n\nChain 20 (24, 28, 32).\nRow 1: Skip 2 and dc in 3rd ch from the hook.\n\nXS: End on ROW 17 (should be a hdc row)\nS, M: End on ROW 19\n\n"
                + "XS (S)\n\nRow 2: Hdc 18 (22) times, then stop.\n\nM (L)\n\nRow 2: Hdc 26 (30) times. Size L, stop here, and tie off.\n\nL\n\nRow 3: Sc across. By working loosely, it gets wider.";
        Translation all = read(text);
        Check.equal(0, all.issues.size());
        Check.equal(null, all.glossary.get("xs"));
        Check.equal("XS: End on ROW 17 (should be a half double crochet row)", all.lines.get(3).plainText());
        Options chosen = new Options();
        chosen.size = 3;
        Translation one = Translator.translate(text, chosen);
        Check.equal("Chain 32.", one.lines.get(1).plainText());
        Check.equal("Row 1:\n- Skip the next 2 chains\n- Double crochet in the 3rd chain from the hook", one.lines.get(2).plainText());
        Check.equal("XS (S) - not your size", one.lines.get(5).plainText());
        Check.equal("Row 2:\n- Half double crochet in each of the next 18 (22) stitches\n- Stop", one.lines.get(6).plainText());
        Check.equal("M (L)", one.lines.get(7).plainText());
        Check.equal("Row 2:\n- Half double crochet in each of the next 30 stitches\n- Size L, stop here, and tie off", one.lines.get(8).plainText());
        Check.equal("Row 3:\n- Single crochet in each stitch across\n- By working loosely, it gets wider", one.lines.get(10).plainText());
    }

    public void testHatInSeparateSizes() {
        String text = "See my size charts.\n\nCrochet abbreviations\n\ndc = double crochet stitch\nch/chs = chain/chains\n\nBaby size\n\nRnd 1: Magic circle, 11 dc, join (11 sts)";
        Translation result = read(text);
        Check.equal(0, result.notices.size());
        Check.equal(Translation.LineType.HEADING, result.lines.get(1).type);
        Check.equal("Round 1:\n- Magic circle\n- Work 11 double crochet in the magic circle\n- Join\n(11 stitches)", result.lines.get(2).plainText());
        Check.equal("Sunny Hat Pattern", WebPage.read("<title>Sunny Hat Pattern \u2013 4 Sizes + Video | My Blog</title><h2>Quick answer</h2><p>" + text + "</p>").name);
    }

    public void testClustersAreNotSpreadOut() {
        Check.equal("Row 1:\n- Chain 2\n- Work 2 double crochet\n- Chain 2\n- Work 3 double crochet", only("Row 1: Ch2, 2dc, ch2, 3dc"));
        Check.equal("Row 1:\n- Chain 1\n- Single crochet in each of the next 5 stitches\n- Chain 1, then turn", only("Row 1: Ch 1, 5 sc, ch 1, turn"));
        Check.equal("Row 1:\n- Double crochet in each of the next 3 stitches\n- Chain 2\n- Skip the next 2 stitches", only("Row 1: 3 dc, ch 2, sk 2"));
    }

    public void testStatedTermsSurvive() {
        String page = "We love squares. This guide is written in UK terms.\n\nMore chat.\n\nMaterials\nYarn\n\nRound 1: Ch 4, 3 tr in ring\n\nThen continue until you have your desired size.\n\nBye!";
        String kept = PatternText.isolate(page).text;
        Check.equal(Terms.UK, Terms.detect(kept).terms);
        Check.equal(true, kept.contains("desired size"));
        Check.equal(Terms.US, Terms.detect("Written in English using US terminology. If you know UK terminology, see my chart. Row 1: sc").terms);
        Check.equal(null, Terms.detect("US terms and UK terms. Row 1: dc").terms);
    }

    public void testProgressSurvivesUnnumberedSteps() {
        // Versions before 0.19 counted only numbered rows.
        Translation now = read("Row 1: Sc 6\n\nRow 2: Dc 6\n\nTOP: Sc across, ch 1, sl st to join.\n\nAlternate rows 1 and 2, ending with row 5.\n\nRow 6: Hdc 6");
        Check.equal("1.\n2.\n\n\n6.\n", now.listed);
        java.util.Set<Integer> done = new java.util.TreeSet<>(java.util.Arrays.asList(0, 1, 4));
        Carry.over(now, done, new java.util.HashMap<>(), new java.util.HashMap<>(), -1);
        StringBuilder labels = new StringBuilder();
        for (int line : done) {
            labels.append(now.lines.get(line).label).append(',');
        }
        Check.equal("Row 1,Row 2,Row 6,", labels.toString());
        Check.equal(7, new Progress(now.lines, done).total);
        // "Until row 5" could stop at row 4, so nothing is written out.
        Check.equal(3, new Progress(read("Row 1: Sc 6\n\nRow 2: Dc 6\n\nAlternate rows 1 and 2 until row 5.").lines, new java.util.TreeSet<>()).total);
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
