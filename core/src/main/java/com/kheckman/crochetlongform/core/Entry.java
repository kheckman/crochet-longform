package com.kheckman.crochetlongform.core;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What one abbreviation means and how it behaves in a sentence. */
public final class Entry {
    public enum Source { PATTERN_EDIT, PATTERN_GUIDE, SAVED, BUILT_IN }

    enum Kind {
        /** Works as a verb: "single crochet in the next stitch". */
        STITCH,
        /** Works around a post: "front post double crochet around the next stitch". */
        POST,
        /** Needs "work a": "work a puff stitch in the next stitch". */
        NOUN,
        /** Complete on its own: "work an invisible decrease over the next 2 stitches". */
        PHRASE,
        INCREASE, DECREASE, CHAIN, SKIP, LOOP,
        /** Swapped in place, like "stitches" or "previous". */
        PLAIN
    }

    private static final Pattern INCREASE = Pattern.compile(
            "(?:work )?(\\d+) (.+?) (?:in|into) (?:the |one )?(?:same |next |one )?(?:stitch|space)", Pattern.CASE_INSENSITIVE);
    private static final Pattern DECREASE = Pattern.compile(
            "(.+?) (?:the )?(?:next )?(\\d+) stitches together", Pattern.CASE_INSENSITIVE);

    public final String key;
    public final String text;
    public final Source source;
    final Kind kind;

    Entry(String key, String text, Kind kind, Source source) {
        this.key = key;
        this.text = text;
        this.kind = kind;
        this.source = source;
    }

    /** An entry the user or the pattern defined. {@code builtIn} is null for new abbreviations. */
    static Entry custom(String key, String text, Entry builtIn, Source source) {
        Kind kind = kindOf(text, builtIn);
        // "make bobble" would otherwise read "work a make bobble".
        String name = kind == Kind.NOUN ? text.replaceFirst("(?i)^(make|work) (an? )?", "") : text;
        return new Entry(key, name, kind, source);
    }

    private static Kind kindOf(String text, Entry builtIn) {
        if (INCREASE.matcher(text).matches()) {
            return Kind.INCREASE;
        }
        if (DECREASE.matcher(text).matches()) {
            return Kind.DECREASE;
        }
        if (builtIn != null) {
            return builtIn.kind == Kind.INCREASE || builtIn.kind == Kind.DECREASE ? Kind.PHRASE : builtIn.kind;
        }
        String t = text.toLowerCase().replaceFirst(" \\([^)]*\\)$", "");
        if (t.matches("(front|back) post .+")) {
            return Kind.POST;
        }
        if (t.matches("(.* )?(crochet|treble|slip stitch)")) {
            return Kind.STITCH;
        }
        if (t.matches("(.*[ -])?(stitch|stich|shell|cluster|popcorn|bobble|picot|puff|fan)")) {
            return Kind.NOUN;
        }
        return t.matches(".*\\b(decrease|increase)\\b.*") ? Kind.PHRASE : Kind.PLAIN;
    }

    /** For increases and decreases: the number of stitches involved. */
    String amount() {
        Matcher m = match();
        return kind == Kind.INCREASE ? m.group(1) : m.group(2);
    }

    /** For increases and decreases: the stitch being worked. */
    String stitch() {
        Matcher m = match();
        return kind == Kind.INCREASE ? m.group(2) : m.group(1);
    }

    private Matcher match() {
        Matcher m = (kind == Kind.INCREASE ? INCREASE : DECREASE).matcher(text);
        if (!m.matches()) {
            throw new IllegalStateException(text);
        }
        return m;
    }

    /** True if this can start a new instruction. */
    boolean isAction() {
        return kind != Kind.PLAIN && kind != Kind.LOOP;
    }
}
