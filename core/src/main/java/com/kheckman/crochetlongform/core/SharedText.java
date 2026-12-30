package com.kheckman.crochetlongform.core;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Decides whether shared or pasted text is a link to a pattern or the pattern itself. */
public final class SharedText {
    /** Page titles are short. Longer text around a link is treated as pattern text. */
    private static final int MAX_TITLE = 200;

    private static final Pattern URL =
            Pattern.compile("\\bhttps?://[^\\s<>\"\\u201C\\u201D]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern PATTERN_LINE = Pattern.compile(
            "(?im)^\\s*(row|round|rnd|r)s?\\.?\\s*\\d+\\s*([-\\u2013:.)(]|\\s\\S)");

    private SharedText() {
    }

    /** The first web address in the text, or null. */
    public static String findUrl(String text) {
        if (text == null) {
            return null;
        }
        Matcher matcher = URL.matcher(text);
        while (matcher.find()) {
            String url = trimEnd(matcher.group());
            if (url.length() > url.indexOf("://") + 3) {
                return url;
            }
        }
        return null;
    }

    /** The link if the text is just a link, possibly with a page title. Null if it is pattern text. */
    public static String asLink(String text) {
        String url = findUrl(text);
        if (url == null) {
            return null;
        }
        String rest = text.replace(url, " ").trim();
        if (rest.length() > MAX_TITLE || PATTERN_LINE.matcher(rest).find()) {
            return null;
        }
        return url;
    }

    /** Drops punctuation that belongs to the sentence, keeping brackets that are part of the address. */
    private static String trimEnd(String url) {
        int end = url.length();
        while (end > 0) {
            char last = url.charAt(end - 1);
            boolean strayBracket = last == ')' && count(url, end, ')') > count(url, end, '(')
                    || last == ']' && count(url, end, ']') > count(url, end, '[');
            if (".,;:!?'\u2019*".indexOf(last) < 0 && !strayBracket) {
                break;
            }
            end--;
        }
        return url.substring(0, end);
    }

    private static int count(String text, int end, char wanted) {
        int total = 0;
        for (int i = 0; i < end; i++) {
            if (text.charAt(i) == wanted) {
                total++;
            }
        }
        return total;
    }
}
