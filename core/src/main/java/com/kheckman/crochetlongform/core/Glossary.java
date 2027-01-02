package com.kheckman.crochetlongform.core;

import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Looks up abbreviations: this pattern's edits, then its own guide, then saved meanings, then the built-in list. */
final class Glossary {
    private static final Pattern TOGETHER = Pattern.compile("([a-z]+)(\\d+)tog");

    private static final String MANY = "(two|three|2|3) ((?:single|double|half double|half treble|treble)(?: crochet)?)s?(?: stitches)?";
    private static final Pattern INTO_ONE = Pattern.compile("(?i)(?:increase(?: stitch)?[ (:-]+)?(?:work )?" + MANY
            + " (?:in|into) (?:one|1|the same|same|the next|next) stitch\\)?\\.?");
    private static final Pattern TWO_TOGETHER = Pattern.compile("(?i)(?:decrease(?: stitch)?[ (:-]+)?(?:work )?" + MANY + " together\\)?\\.?");

    private final Options options;
    private final Map<String, String> guide;
    /** Abbreviations the guide describes step by step, so they must be stitches. */
    private final Set<String> stitches;
    /** The stitch that "inc" and "dec" are made of, or null if unclear. */
    private final String base;

    Glossary(Options options, Map<String, String> guide, Set<String> stitches, String base) {
        this.stitches = stitches;
        this.options = options;
        this.guide = guide;
        this.base = base;
    }

    /** The meaning of a word, or null. Plurals such as "shells" find their singular. */
    Entry find(String word) {
        String key = word.toLowerCase();
        Entry entry = exact(key);
        if (entry == null && key.length() > 2 && key.endsWith("s")) {
            entry = exact(key.substring(0, key.length() - 1));
        }
        return entry;
    }

    Entry exact(String key) {
        Entry builtIn = builtIn(key);
        Entry edited = custom(key, options.patternEdits.get(key), builtIn, Entry.Source.PATTERN_EDIT);
        if (edited == null) {
            edited = custom(key, guide.get(key), builtIn, Entry.Source.PATTERN_GUIDE);
        }
        if (edited == null) {
            edited = custom(key, options.saved.get(key), builtIn, Entry.Source.SAVED);
        }
        return edited == null ? builtIn : edited;
    }

    private Entry custom(String key, String meaning, Entry builtIn, Entry.Source source) {
        if (meaning == null) {
            return null;
        }
        if (meaning.startsWith(Options.SAME_AS)) {
            Entry same = builtIn(meaning.substring(1));
            return same == null ? null : new Entry(key, same.text, same.kind, source);
        }
        String text = source == Entry.Source.PATTERN_GUIDE ? plain(expand(meaning)) : meaning;
        Entry entry = Entry.custom(key, text, builtIn, source);
        boolean stitch = source == Entry.Source.PATTERN_GUIDE && stitches.contains(key) && entry.kind == Entry.Kind.PLAIN;
        return stitch ? new Entry(key, text, Entry.Kind.NOUN, source) : entry;
    }

    /** "Increase stitch (two single crochets into one stitch)" is "2 single crochet in the same stitch". */
    private static String plain(String meaning) {
        Matcher into = INTO_ONE.matcher(meaning.trim());
        if (into.matches()) {
            return Token.numberOf(into.group(1)) + " " + into.group(2).toLowerCase() + " in the same stitch";
        }
        Matcher together = TWO_TOGETHER.matcher(meaning.trim());
        return together.matches() ? together.group(2).toLowerCase() + " " + Token.numberOf(together.group(1)) + " stitches together" : meaning;
    }

    /** Spells out abbreviations inside a definition, as in "inc: 2 sc in same st". */
    String expand(String meaning) {
        StringBuilder out = new StringBuilder();
        String text = Token.normalize(meaning);
        int from = 0;
        for (Token token : Token.read(text)) {
            Entry entry = token.type == Token.Type.WORD ? builtIn(token.text.toLowerCase()) : null;
            // "bobble stitch" already says what "bobble" stands for.
            if (entry != null && !(entry.kind == Entry.Kind.NOUN && entry.text.startsWith(entry.key))) {
                out.append(text, from, token.start).append(entry.text);
                from = token.end;
            }
        }
        return out.append(text.substring(from)).toString();
    }

    private Entry builtIn(String key) {
        Entry entry = BuiltIn.get(options.terms, key);
        if (entry != null) {
            return entry;
        }
        if (key.matches("[a-z]+ (inc|dec)")) {
            Entry stitch = BuiltIn.get(options.terms, key.substring(0, key.indexOf(' ')));
            if (stitch != null) {
                String text = key.endsWith("inc") ? "2 " + stitch.text + " in the same stitch" : stitch.text + " 2 stitches together";
                return Entry.custom(key, text, null, Entry.Source.BUILT_IN);
            }
        }
        if (key.equals("inc") && base != null) {
            return Entry.custom(key, "2 " + base + " in the same stitch", null, Entry.Source.BUILT_IN);
        }
        if (key.equals("dec") && base != null) {
            return Entry.custom(key, base + " 2 stitches together", null, Entry.Source.BUILT_IN);
        }
        Matcher m = TOGETHER.matcher(key);
        if (m.matches()) {
            Entry stitch = BuiltIn.get(options.terms, m.group(1));
            if (stitch != null && stitch.kind == Entry.Kind.STITCH) {
                return Entry.custom(key, stitch.text + " " + m.group(2) + " stitches together", null, Entry.Source.BUILT_IN);
            }
        }
        return null;
    }
}
