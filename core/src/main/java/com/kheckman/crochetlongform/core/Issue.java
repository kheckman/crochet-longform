package com.kheckman.crochetlongform.core;

import java.util.ArrayList;
import java.util.List;

/** Something the user has to decide before the pattern can be translated. */
public final class Issue {
    /** One possible answer. */
    public static final class Choice {
        public final String label;
        /** Meaning to give the abbreviation, or null when {@link #decision} applies. */
        public final String definition;
        public final String decision;

        Choice(String label, String definition, String decision) {
            this.label = label;
            this.definition = definition;
            this.decision = decision;
        }
    }

    public static final String VERBATIM = "verbatim";
    public static final String IGNORE = "ignore";
    public static final String ONE_EACH = "one-each";
    public static final String ALL_EACH = "all-each";

    /** Identifies the same problem wherever it appears in the pattern. */
    public final String key;
    public final String token;
    public final String line;
    public final String reason;
    /** True if the user can also type a meaning or pick a known abbreviation. */
    public final boolean definable;
    public final List<Choice> choices = new ArrayList<>();

    Issue(String key, String token, String line, String reason, boolean definable) {
        this.key = key;
        this.token = token;
        this.line = line;
        this.reason = reason;
        this.definable = definable;
    }

    Issue means(String label, String definition) {
        choices.add(new Choice(label, definition, null));
        return this;
    }

    Issue answer(String label, String decision) {
        choices.add(new Choice(label, null, decision));
        return this;
    }
}
