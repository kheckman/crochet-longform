package com.kheckman.crochetlongform.core;

import java.util.HashMap;
import java.util.Map;

/** The user's answers from the review screens. */
public final class Options {
    /** Prefix for a definition that points at another abbreviation, as in "=sc". */
    public static final String SAME_AS = "=";

    public Terms terms = Terms.US;
    /** Which size to show, or -1 to keep all. */
    public int size = -1;
    /** Abbreviation meanings for this pattern only. */
    public final Map<String, String> patternEdits = new HashMap<>();
    /** The user's permanent glossary. */
    public final Map<String, String> saved = new HashMap<>();
    /** Answers to issues, by issue key. */
    public final Map<String, String> decisions = new HashMap<>();
}
