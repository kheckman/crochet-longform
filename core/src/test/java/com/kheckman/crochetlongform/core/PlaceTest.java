package com.kheckman.crochetlongform.core;

public final class PlaceTest {
    private static Place start(String row) {
        return Place.of(Translator.translate(row, new Options()).lines.get(0), null, null);
    }

    /** Every place on the way through a row, as "step:counts". */
    private static String walk(String row) {
        StringBuilder out = new StringBuilder();
        Place place = start(row);
        for (int i = 0; i < 60 && !place.isFinished(); i++, place = place.next()) {
            out.append(place.step).append(':').append(place.counts).append(' ');
        }
        return out.append(place.isFinished() ? "end " + place.counts : "...").toString();
    }

    public void testPlainList() {
        Check.equal("0: 1: 2: end ", walk("Rnd 5: 4 sc, inc, 4 sc (10)"));
    }

    public void testRepeatGoesBackUntilDone() {
        // 0 is before the repeat, 1 its heading, 2 and 3 its steps, 4 after it.
        Check.equal("0: 2: 3: 2:1 3:1 4:2 end 2", walk("Rnd 6: 10 sc, [sc, inc] x 2, 10 sc (26)"));
    }

    public void testStepsWithTheirOwnCount() {
        Check.equal("0: 1: 1:1 1:2 2:3 end 3", walk("Rnd 10: 9 sc, 3 dec, 9 sc (21)"));
    }

    public void testNestedRepeats() {
        Check.equal("1: 3: 3:1,0 1:0,1 3:0,1 3:1,1 end 2,2", walk("Row 1: *sc 2, (sc) twice, rep from * once more").replace("...", ""));
    }

    public void testLineForSeveralRounds() {
        Check.equal("0: 0:1 0:2 end 3", walk("Rnds 7-9: 38 sc (38)"));
        Check.equal("1 of 3 rounds done", Repeat.in(Translator.translate("Rnds 7-9: 38 sc (38)", new Options()).lines.get(0)).get(0).text(1));
    }

    public void testJumping() {
        Place place = start("Rnd 6: 10 sc, [sc, inc] x 6, 10 sc (38)");
        Place later = place.to(4);
        Check.equal("6", later.counts);
        Check.equal(4, later.step);
        Check.equal(true, later.isPassed(1));
        Place back = later.to(2);
        Check.equal("5", back.counts);
        Check.equal(false, back.isPassed(1));
        Check.equal(true, back.isPassed(0));
        Check.equal("0", back.to(0).counts);
        // The heading is not a stop.
        Check.equal(2, place.to(1).step);
    }

    public void testCountingAWholeRepeat() {
        Place place = start("Rnd 6: 10 sc, [sc, inc] x 2, 10 sc (26)").to(3).count(0, 1);
        Check.equal(2, place.step);
        Check.equal("1", place.counts);
        Check.equal(4, place.count(0, 1).step);
        Check.equal("0", place.count(0, -1).counts);
        Check.equal(true, start("Rnd 3: [sc, inc] x 2 (6)").count(0, 1).count(0, 1).isFinished());
    }

    public void testRepeatWithoutANumberGoesOn() {
        Place place = start("Rnd 2: *sc, inc* rep around").next().next().next().next();
        Check.equal(1, place.step);
        Check.equal("2", place.counts);
    }

    public void testSavedPlace() {
        Translation.Line line = Translator.translate("Rnd 5: 4 sc, inc, 4 sc (10)", new Options()).lines.get(0);
        Check.equal(2, Place.of(line, "2", "").step);
        Check.equal(0, Place.of(line, "99", "x").step);
        Check.equal(0, Place.of(line, null, null).step);
    }

    private static String walk(String text, boolean written, int most) {
        Translation.Line line = Translator.translate(text, new Options()).lines.get(0);
        Place place = Place.of(line, null, null);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < most && !place.isFinished(); i++) {
            Place next = written ? place.nextAsWritten() : place.next();
            out.append(out.length() == 0 ? "" : " | ").append(place.action(next));
            place = next;
        }
        return out.toString();
    }

    public void testSaysWhatTheButtonWillDo() {
        Check.equal("Next step | Count repeat 1 of 2 | Next step | Finish round 4", walk("Rnd 4: [sc, inc] x 2", false, 9));
        Check.equal("Count repeat 1 of 2 | Count repeat 2 of 2 | Finish row 4", walk("Row 4: [sc, inc] x 2, sc 3", true, 9));
        Check.equal("Count repeat 1 of 2 | Finish round 4", walk("Rnd 4: [sc, inc] x 2", true, 9));
        Check.equal("Count round 1 of 2 | Finish rounds 5 to 6", walk("Rnds 5-6: sc around", false, 9));
        Check.equal("Finish row 1", walk("Row 1 (RS): sc around", true, 9));
    }
}
