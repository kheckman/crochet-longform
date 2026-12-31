package com.kheckman.crochetlongform.core;

import java.util.List;

public final class RepeatTest {
    private static List<Repeat> in(String row) {
        return Repeat.in(Translator.translate(row, new Options()).lines.get(0));
    }

    public void testCounting() {
        List<Repeat> repeats = in("Rnd 4: [inc, 2 sc] * 6 (24)");
        Check.equal(1, repeats.size());
        Check.equal(6, repeats.get(0).times);
        Check.equal(2, repeats.get(0).last);
        String saved = Repeat.change(repeats, "", 0, 1);
        saved = Repeat.change(repeats, saved, 0, 1);
        Check.equal("2 of 6 done", repeats.get(0).text(Repeat.counts(repeats, saved)[0]));
        Check.equal("1", Repeat.change(repeats, saved, 0, -1));
        Check.equal("6", Repeat.change(repeats, "6", 0, 1));
        Check.equal("0", Repeat.change(repeats, "0", 0, -1));
        Check.equal("All 6 done", repeats.get(0).text(6));
    }

    public void testSeveralInOneRow() {
        List<Repeat> repeats = in("Rnd 11: dec, [2 sc, dec] x 2, 3 dec, [2 sc, dec] x 4 (16)");
        Check.equal(3, repeats.size());
        Check.equal(2, repeats.get(0).times);
        Check.equal(3, repeats.get(1).times);
        Check.equal(4, repeats.get(2).times);
        Check.equal("0,0,1", Repeat.change(repeats, "", 2, 1));
    }

    public void testInnerRepeatStartsAgain() {
        List<Repeat> repeats = in("Row 1: *sc 2, (dc, ch 1) 3 times, sc 2* rep 5 times");
        Check.equal(3, repeats.get(0).times);
        Check.equal(5, repeats.get(1).times);
        Check.equal("0,2", Repeat.change(repeats, "3,1", 1, 1));
        Check.equal("3,5", Repeat.change(repeats, "3,4", 1, 1));
    }

    public void testNoNumberAndExtraTimes() {
        List<Repeat> around = in("Rnd 2: *sc, inc* rep around");
        Check.equal(0, around.get(0).times);
        Check.equal("7 done", around.get(0).text(7));
        Check.equal(6, in("Rnd 2: *sc, inc, rep from * 5 more times").get(0).times);
        Check.equal(0, in("Rnd 2: sc in next 6 sts").size());
    }
}
