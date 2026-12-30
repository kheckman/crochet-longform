package com.kheckman.crochetlongform.core;

/** Small grammar fixes for the finished sentences. */
final class Wording {
    private static final String ORDER = "first|next|last|final|same|top|previous|following|remaining|beginning|center|centre|corner|"
            + "turning|magic|base|front loop|back loop|right side|wrong side|hook|\\d+(?:st|nd|rd|th)";

    private Wording() {
    }

    static String polish(String text) {
        return text.replaceAll("\\s+", " ").trim()
                .replaceAll("(?i)\\b(in|into|to|of|at|from|on|until|between|across|around|for|skip) (" + ORDER + ")\\b", "$1 the $2")
                .replaceAll("(?i)\\b(to|until|before|at) end\\b", "$1 the end")
                .replaceAll("(?i)\\bof (round|row|chain|chain-\\d+|stitch|ring)\\b(?! \\d)", "of the $1")
                .replaceAll("(?i)\\bwith slip stitch\\b", "with a slip stitch")
                .replaceAll("(?i)\\bplace marker\\b", "place a marker")
                .replaceAll("(?i)\\bplace a marker (stitch )?marker\\b", "place a marker")
                .replaceAll("(?i)\\bchain-(\\d+) (chain )?space\\b", "chain-$1 space")
                .replaceAll("(?i)\\bthe the\\b", "the");
    }

    static String article(String noun) {
        return Marks.strip(noun).matches("(?i)([aeio]|8).*") ? "an" : "a";
    }

    static String plural(String noun) {
        if (noun.endsWith("stitch")) {
            return noun + "es";
        }
        return noun.endsWith("s") ? noun : noun + "s";
    }

    /** "3 stitches", "3 chain spaces", "3 double crochet stitches". */
    static String countable(String noun) {
        if (noun.matches(".*(crochet|treble|slip stitch)")) {
            return noun.endsWith("stitch") ? noun + "es" : noun + " stitches";
        }
        return plural(noun);
    }
}
