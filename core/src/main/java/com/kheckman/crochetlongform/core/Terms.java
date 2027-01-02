package com.kheckman.crochetlongform.core;

import java.util.regex.Pattern;

/** US or UK stitch names, and how confidently a pattern shows which it uses. */
public enum Terms {
    US, UK;

    /** What the text says about its terms. {@code terms} is null when the user has to choose. */
    public static final class Hint {
        public final Terms terms;
        public final String reason;

        Hint(Terms terms, String reason) {
            this.terms = terms;
            this.reason = reason;
        }
    }

    private static final Pattern SAYS_US = find("\\b(us|u\\.s\\.|usa|american)\\b[^.\\n]{0,20}\\b(terms?|terminology|crochet terms|abbreviations)\\b");
    private static final Pattern SAYS_UK = find("\\b(uk|u\\.k\\.|british)\\b[^.\\n]{0,20}\\b(terms?|terminology|crochet terms|abbreviations)\\b");
    /** "Written using US terminology", but not "if you know UK terminology". */
    private static final Pattern WRITTEN_US = find("\\b(written|uses?|using)\\b[^.\\n]{0,60}\\b(us|u\\.s\\.|usa|american)\\b[^.\\n]{0,20}\\b(terms?|terminology|abbreviations)\\b");
    private static final Pattern WRITTEN_UK = find("\\b(written|uses?|using)\\b[^.\\n]{0,60}\\b(uk|u\\.k\\.|british)\\b[^.\\n]{0,20}\\b(terms?|terminology|abbreviations)\\b");
    private static final Pattern US_ONLY = find("\\b\\d*(sc|hdc|sc\\d+tog|hdc\\d+tog|[fb]psc|[fb]phdc)\\b|\\b(single|half double) crochet\\b");
    private static final Pattern UK_ONLY = find("\\b\\d*(htr|htr\\d+tog|[fb]phtr)\\b|\\bhalf treble\\b|\\bmiss (\\d+|next|the next|one) ");

    private static Pattern find(String regex) {
        return Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
    }

    /** True if the text says which terms it uses, rather than only showing it. */
    static boolean states(String text) {
        return SAYS_US.matcher(text).find() || SAYS_UK.matcher(text).find();
    }

    public static Hint detect(String text) {
        boolean saysUs = SAYS_US.matcher(text).find();
        boolean saysUk = SAYS_UK.matcher(text).find();
        boolean us = US_ONLY.matcher(text).find();
        boolean uk = UK_ONLY.matcher(text).find();
        if (saysUs && saysUk) {
            boolean writtenUs = WRITTEN_US.matcher(text).find();
            boolean writtenUk = WRITTEN_UK.matcher(text).find();
            saysUs = writtenUs || !writtenUk;
            saysUk = writtenUk || !writtenUs;
        }
        if (saysUs && !saysUk && !uk) {
            return new Hint(US, "The pattern says it uses US terms.");
        }
        if (saysUk && !saysUs && !us) {
            return new Hint(UK, "The pattern says it uses UK terms.");
        }
        if (saysUs || saysUk || us && uk) {
            return new Hint(null, "The pattern has signs of both US and UK terms.");
        }
        if (us) {
            return new Hint(US, "It uses single crochet (sc) or half double crochet (hdc), which are US names.");
        }
        if (uk) {
            return new Hint(UK, "It uses half treble (htr) or \u201Cmiss\u201D, which are UK terms.");
        }
        return new Hint(null, "Nothing in the pattern shows which terms it uses. "
                + "A \u201Cdc\u201D is a different stitch in each.");
    }
}
