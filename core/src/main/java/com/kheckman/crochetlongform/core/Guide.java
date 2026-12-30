package com.kheckman.crochetlongform.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the pattern's own list of abbreviations. */
final class Guide {
    private static final int LONGEST_SHORT_MEANING = 60;
    private static final Pattern NEW_ITEM = Pattern.compile("[,;]\\s*(?=[A-Za-z][\\w -]{0,12}(?:\\(s\\))?\\s*(?:=|:|\\s-\\s|-(?=[a-z]{4})))");
    private static final Pattern ITEM = Pattern.compile(
            "^(?<key>[A-Za-z][\\w /-]{0,24}?)\\s*(?:\\((?<alias>[^)]{1,12})\\))?\\s*(?:=|:|\\s-\\s|-(?=[a-z]{4}))\\s*(?<text>\\S.*)$");
    private static final Pattern BRACKETS = Pattern.compile("^(?<key>[A-Za-z][\\w-]{0,8})\\s*\\((?<text>[a-z][a-z -]{3,})\\)$");

    /** Short meanings, by lower-case abbreviation. */
    final Map<String, String> meanings = new LinkedHashMap<>();
    /** Step-by-step stitch descriptions, by the stitch's name. */
    final Map<String, String> descriptions = new LinkedHashMap<>();

    void read(String line) {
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
                return;
            }
        }
        for (String item : items) {
            add(item.trim());
        }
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
        boolean hasAlias = alias != null && alias.matches("[A-Za-z0-9 -]{1,8}") && !alias.matches("(?i)us|uk");
        if (text.length() > LONGEST_SHORT_MEANING || text.contains(". ")) {
            descriptions.put(key, text);
            if (hasAlias) {
                put(alias, key.toLowerCase());
            }
            return;
        }
        put(key, text);
        if (hasAlias) {
            put(alias, text);
        }
    }

    private void put(String key, String text) {
        String k = key.toLowerCase();
        // "inc = increase" says nothing about how to work it, so the full meaning is kept.
        boolean empty = text.matches("(?i)(increases?|decreases?|increasing|decreasing)");
        if (!empty && !k.equalsIgnoreCase(text)) {
            meanings.put(k.matches("sl ?-?sts?|ss") ? "sl st" : k, text);
        }
    }
}
