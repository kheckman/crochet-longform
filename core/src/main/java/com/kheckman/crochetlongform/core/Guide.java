package com.kheckman.crochetlongform.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the pattern's own list of abbreviations. */
final class Guide {
    private static final int LONGEST_SHORT_MEANING = 60;
    private static final Pattern NEW_ITEM = Pattern.compile("[,;]\\s*(?=[A-Za-z][\\w -]{0,12}(?:\\(s\\))?\\s*(?:=|:|\\s-\\s|-(?=[a-z]{4})))");
    private static final Pattern ITEM = Pattern.compile(
            "^(?<key>[A-Za-z][\\w /-]{0,24}?|[A-Za-z][\\w /-]{25,39}(?=\\s*\\())\\s*(?:\\((?<alias>[^)]{1,12})\\))?\\s*(?:=|:|\\s-\\s|-(?=[a-z]{4})|(?<=\\))-)\\s*(?<text>\\S.*)$");
    /** "chain (ch)" and nothing else. */
    private static final Pattern NAMED = Pattern.compile("^(?<text>[A-Za-z][A-Za-z -]{2,40}) \\((?<key>[A-Za-z][A-Za-z ]{0,7})\\)$");
    private static final Pattern BRACKETS = Pattern.compile("^(?<key>[A-Za-z][\\w-]{0,8})\\s*\\((?<text>[a-z][a-z -]{3,})\\)$");

    /** Two columns: "MB    bobble stitch". */
    private static final Pattern COLUMNS = Pattern.compile("^(?<key>sl ?sts?|\\S{1,8})\\s+(?<text>[A-Za-z][^=:]{2,80})$", Pattern.CASE_INSENSITIVE);
    /** How the pattern uses stars and brackets, which the translator already knows. */
    private static final Pattern SYMBOL = Pattern.compile("^(?:\\*\\s?\\*?|\\(\\s?\\)|\\[\\s?\\])(?:\\s+[A-Za-z].*)?$");
    private static final String SYMBOL_KEY = "*";

    /** Short names of the stitches in {@link #descriptions}. */
    final Set<String> stitches = new HashSet<>();
    /** Abbreviations whose meanings are still to come, when a table arrives column by column. */
    private final Deque<String> waiting = new ArrayDeque<>();
    private String lastDescription;
    /** Extra words after a dash, such as "main colour". */
    private final Map<String, String> details = new LinkedHashMap<>();
    private final Map<String, String> shown = new LinkedHashMap<>();
    private final Map<String, String> clear = new LinkedHashMap<>();

    /** Short meanings, by lower-case abbreviation. */
    final Map<String, String> meanings = new LinkedHashMap<>();
    /** Step-by-step stitch descriptions, by the stitch's name. */
    final Map<String, String> descriptions = new LinkedHashMap<>();

    /** Reads one line of the guide. Returns false if it does not look like part of one. */
    boolean read(String line, boolean afterGap) {
        if (SYMBOL.matcher(line).matches()) {
            if (!line.matches(".*[A-Za-z].*")) {
                waiting.add(SYMBOL_KEY);
            }
            return true;
        }
        Matcher named = NAMED.matcher(line);
        if (named.matches() && isAbbreviation(named.group("key")) && !isAbbreviation(named.group("text")) && isMeaning(named.group("text"))) {
            put(named.group("key"), named.group("text").toLowerCase());
            lastDescription = null;
            return true;
        }
        if (isAbbreviation(line)) {
            waiting.add(line);
            return true;
        }
        Matcher columns = COLUMNS.matcher(line);
        if (columns.matches() && isAbbreviation(columns.group("key")) && isMeaning(columns.group("text"))) {
            put(columns.group("key"), columns.group("text"));
            lastDescription = null;
            return true;
        }
        if (!waiting.isEmpty() && isMeaning(line)) {
            String key = waiting.remove();
            if (!key.equals(SYMBOL_KEY)) {
                put(key, line);
            }
            return true;
        }
        if (line.matches(".*[=:(-].*") && split(line)) {
            return true;
        }
        if (lastDescription != null && !afterGap) {
            descriptions.put(lastDescription, descriptions.get(lastDescription) + " " + line);
            return true;
        }
        return !afterGap;
    }

    /**
     * Reads a definition found outside the guide, such as "Bobble Stitch (MB) - yarn over...".
     * It counts only if the short form is one the rows use.
     */
    boolean readLoose(String line, Set<String> used) {
        Matcher m = ITEM.matcher(line);
        if (!m.find() || isSizeNote(m.group("key").trim(), m.group("text"))) {
            return false;
        }
        String alias = m.group("alias");
        String key = m.group("key").trim();
        boolean named = alias != null && isAbbreviation(alias) && used.contains(alias.toLowerCase());
        boolean plain = alias == null && isAbbreviation(key) && used.contains(key.toLowerCase()) && isMeaning(m.group("text").replaceAll("^\\d+ ", ""));
        if (!named && !plain) {
            return false;
        }
        add(line);
        return true;
    }

    /** "XS: end on row 48" is an instruction for one size, not what XS means. */
    private static boolean isSizeNote(String key, String text) {
        return Sizes.isName(key) && text.matches(".*\\d.*");
    }

    /** True for "MB" and "sl st", but not for words such as "shell" that explain themselves. */
    private static boolean isAbbreviation(String text) {
        String key = text.toLowerCase();
        if (key.matches("sl ?sts?")) {
            return true;
        }
        if (!key.matches("[a-z][a-z0-9-]{0,7}") || BuiltIn.isEnglish(key)) {
            return false;
        }
        for (Terms terms : Terms.values()) {
            Entry entry = BuiltIn.get(terms, key);
            if (entry != null && entry.text.toLowerCase().startsWith(key) && key.length() > 3) {
                return false;
            }
        }
        return true;
    }

    /** True if the text starts with an ordinary word, as "single crochet" does and "inc = 2 dc" does not. */
    private static boolean isMeaning(String text) {
        Matcher word = Pattern.compile("^[A-Za-z-]+").matcher(text);
        return word.find() && text.length() <= 80 && BuiltIn.isEnglish(word.group()) && !PatternText.isRow(text);
    }

    private boolean split(String line) {
        int before = meanings.size() + descriptions.size();
        String text = line.replaceAll("^[-*\\s]+", "").replaceAll("[.\\s]+$", "");
        List<String> items = new ArrayList<>();
        for (String part : text.split(";")) {
            int from = 0;
            Matcher m = NEW_ITEM.matcher(part);
            while (m.find()) {
                items.add(part.substring(from, m.start()));
                from = m.end();
            }
            items.add(part.substring(from));
        }
        // A description can hold commas and semicolons of its own, so only split real lists.
        for (String item : items) {
            if (!ITEM.matcher(item.trim()).find() && !BRACKETS.matcher(item.trim()).find()) {
                add(text);
                return meanings.size() + descriptions.size() > before || ITEM.matcher(text).find();
            }
        }
        for (String item : items) {
            add(item.trim());
        }
        return true;
    }

    private void add(String item) {
        Matcher m = BRACKETS.matcher(item);
        String alias = null;
        if (!m.find()) {
            m = ITEM.matcher(item);
            if (!m.find()) {
                return;
            }
            alias = m.group("alias");
        }
        String key = m.group("key").trim();
        String text = m.group("text").trim();
        if ("s".equals(alias)) {
            put(key, text.replaceAll("\\((?:s|es)\\)", ""));
            put(key + "s", text.replaceAll("[()]", ""));
            return;
        }
        // "Cluster (cl)" names the short form second. "sc (US)" does not.
        boolean hasAlias = alias != null && alias.matches("[A-Za-z0-9 -]{1,12}") && !alias.matches("(?i)us|uk");
        if (text.length() > LONGEST_SHORT_MEANING || text.contains(". ")) {
            descriptions.put(key, text);
            lastDescription = key;
            if (hasAlias) {
                put(alias, key.toLowerCase());
                stitches.add(alias.toLowerCase());
            }
            return;
        }
        lastDescription = null;
        put(key, text);
        if (hasAlias) {
            put(alias, text);
        }
    }

    /** Adds a detail to a meaning only where two abbreviations would otherwise read the same. */
    void finish() {
        for (Map.Entry<String, String> detail : details.entrySet()) {
            String meaning = meanings.get(detail.getKey());
            if (meaning == null) {
                meaning = builtInText(detail.getKey());
            }
            boolean shared = false;
            for (Map.Entry<String, String> other : meanings.entrySet()) {
                shared |= !other.getKey().equals(detail.getKey()) && other.getValue().equalsIgnoreCase(meaning)
                        && !detail.getValue().equalsIgnoreCase(details.get(other.getKey()));
            }
            if (shared) {
                clear.put(detail.getKey(), meaning + " (" + detail.getValue() + ")");
            } else {
                descriptions.put(shown.get(detail.getKey()), meaning + ", " + detail.getValue());
            }
        }
        meanings.putAll(clear);
    }

    private static String builtInText(String key) {
        Entry entry = BuiltIn.get(Terms.US, key) != null ? BuiltIn.get(Terms.US, key) : BuiltIn.get(Terms.UK, key);
        return entry == null ? key : entry.text;
    }

    private void put(String key, String text) {
        String k = key.toLowerCase();
        if (isSizeNote(key, text)) {
            return;
        }
        // "dc = double crochet stitch" would read badly in "work 2 double crochet stitch".
        text = text.replaceFirst("(?i)( crochet) stitch$", "$1");
        // "inc = increase" says nothing about how to work it, so the full meaning is kept.
        boolean empty = text.matches("(?i)(increases?|decreases?|increasing|decreasing)");
        String detail = "";
        int dash = text.indexOf(" - ");
        if (dash > 2) {
            // "single crochet - main colour": the extra words would clutter every sentence.
            detail = text.substring(dash + 3).trim();
            text = text.substring(0, dash).trim();
        }
        if (!detail.isEmpty()) {
            details.put(k, detail);
            shown.put(k, key);
        }
        if (!empty && !k.equalsIgnoreCase(text)) {
            meanings.put(k.matches("sl ?-?sts?|ss") ? "sl st" : k, text);
        }
    }
}
