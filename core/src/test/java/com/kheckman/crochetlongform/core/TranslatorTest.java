package com.kheckman.crochetlongform.core;

import java.util.Random;

public final class TranslatorTest {
    private static String row(String text) {
        return Translator.translate(text, new Options()).plainText();
    }

    public void testExampleFromTheBrief() {
        Check.equal("Round 3:\n- Repeat around:\n    - Single crochet in each of the next 2 stitches\n"
                + "    - Work 2 single crochet in the next stitch\n(24 stitches)", row("R3: *sc in next 2 sts, inc; rep from * around (24)"));
    }

    public void testRangeEndingInAStitch() {
        Check.equal("Row 1:\n- Single crochet in each stitch across to the last 3 single crochet, then turn",
                row("Row 1: sc across to last 3 sc, turn"));
    }

    public void testMeaningsAreUsedInOrder() {
        Options options = new Options();
        options.saved.put("bs", "saved stitch");
        String withGuide = "Abbreviations\nbs = guide stitch\n\nRow 1: bs in next st";
        Check.equal(Entry.Source.SAVED, Translator.translate("Row 1: bs in next st", options).glossary.get("bs").source);
        Check.equal(Entry.Source.PATTERN_GUIDE, Translator.translate(withGuide, options).glossary.get("bs").source);
        options.patternEdits.put("bs", "edited stitch");
        Check.equal("edited stitch", Translator.translate(withGuide, options).glossary.get("bs").text);
    }

    public void testPartNameRightAfterTheGuide() {
        Check.equal("HEAD\n\nRound 1:\n- Work 6 single crochet in the magic ring", row("Abbreviations\nsc = single crochet\nHEAD\nRnd 1: 6 sc in MR"));
    }

    public void testEmptyText() {
        Check.equal("", row(""));
        Check.equal("", PatternText.isolate("").text);
    }

    public void testTextWithoutRowsIsKeptWhole() {
        Check.equal("ch 4, 11 dc in ring", PatternText.isolate("ch 4, 11 dc in ring").text);
    }

    /** Scanned and badly copied text can contain anything. It must never crash or hang. */
    public void testGarbledTextNeverFails() {
        String[] parts = ("sc hdc dc inc dec ch ch-3 ch-sp sl_st st sts sk blo flo fpdc shell puff inv_dec 5-dc mr ring in into next each last first same "
                + "around across to end from rep repeat * ** ( ) [ ] , ; . : x 1 2 3 24 (24) (24,_28) and then turn join work the of 2nd "
                + "tog together twice times more loop back only corner with color A zz 5c - = § until hook even Row Rnd_4: R5 not counts as sc2tog").split(" ");
        Random random = new Random(7);
        for (int i = 0; i < 40000; i++) {
            StringBuilder text = new StringBuilder(i % 2 == 0 ? "Rnd 1: " : "");
            int length = 1 + random.nextInt(14);
            for (int j = 0; j < length; j++) {
                text.append(parts[random.nextInt(parts.length)].replace('_', ' ')).append(random.nextInt(8) == 0 ? "" : " ");
            }
            Options options = new Options();
            options.size = random.nextInt(4) - 1;
            options.terms = random.nextBoolean() ? Terms.US : Terms.UK;
            try {
                Translation result = Translator.translate(text.toString(), options);
                for (Issue issue : result.issues) {
                    Issue.Choice choice = issue.choices.get(random.nextInt(issue.choices.size()));
                    if (choice.definition != null) {
                        options.patternEdits.put(issue.key, choice.definition);
                    } else {
                        options.decisions.put(issue.key, choice.decision);
                    }
                }
                Translator.translate(text.toString(), options);
            } catch (RuntimeException e) {
                throw new AssertionError("Failed on: " + text, e);
            }
        }
    }

    public void testAnswersClearIssues() {
        String text = "Rnd 1: zst in next st, 3 dc in next 3 sts, (sc, ch 1), sc in next st, § inc\nRnd 2: *sc";
        Options options = new Options();
        for (Issue issue : Translator.translate(text, options).issues) {
            Issue.Choice choice = issue.choices.get(0);
            if (choice.definition != null) {
                options.patternEdits.put(issue.key, choice.definition);
            } else {
                options.decisions.put(issue.key, choice.decision);
            }
        }
        Check.equal(0, Translator.translate(text, options).issues.size());
    }
}
