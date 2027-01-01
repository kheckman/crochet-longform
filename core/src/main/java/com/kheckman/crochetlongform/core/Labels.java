package com.kheckman.crochetlongform.core;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The names that patterns give their pictures: "Fig A", "see photos 6-8", "image (b)" or just "(c)". */
final class Labels {
    private static final String KIND = "(?:figs?|figures?|images?|imgs?|photos?|pics?|pictures?|diagrams?|illustrations?)\\.?";
    /** Not the "a" of "a photo a day". */
    private static final String ID = "(?:\\(\\s*(?:\\d{1,3}[a-z]?|[a-z])\\s*\\)|\\d{1,3}[a-z]?(?![\\w'])|(?![ai]\\s+[a-z]{2})[a-z](?![\\w']))";
    private static final String BARE_ID = "(?:[a-wyz]|\\d{1,2}[a-h])";
    private static final String MORE = "\\s*(?:,|&|\\band\\b|\\bto\\b|-)\\s*";
    /** In "see Fig 1, 2 dc in next st" the 2 is not a picture. */
    static final String NAMED = "\\b" + KIND + "\\s*#?\\s*" + ID + "(?:" + MORE + ID + "(?!\\s+[a-z]{2}))*";
    private static final Pattern REFERENCE = Pattern.compile(NAMED, Pattern.CASE_INSENSITIVE);
    private static final Pattern BARE = Pattern.compile("[\\[(]\\s*" + BARE_ID + "(?:" + MORE + BARE_ID + ")*\\s*[\\])]", Pattern.CASE_INSENSITIVE);
    private static final Pattern START = Pattern.compile("(?:" + KIND + "\\s*#?\\s*)", Pattern.CASE_INSENSITIVE);
    private static final Pattern ONE = Pattern.compile("(?<![a-z\\d])(\\d{1,3}[a-z]?|[a-z])(?![a-z\\d])(?:(\\)?\\s*(?:-|\\bto\\b)\\s*)(?=\\(?(\\d{1,3}[a-z]?|[a-z])(?![a-z\\d])))?");
    /** A caption: its name, then anything said about it. */
    private static final Pattern CAPTION = Pattern.compile("(?<name>" + KIND + "\\s*#?\\s*\\(?(?:\\d{1,3}[a-z]?|[a-z])(?![\\w'])\\)?|\\((?:[a-z]|\\d{1,2}[a-z]?)\\)|(?:[a-z]|\\d{1,2}[a-z]?)(?=\\s*[.:)]|$))"
            + "\\s*[.:)-]*\\s*(?<rest>.*)", Pattern.CASE_INSENSITIVE);

    private Labels() {
    }

    /** True for "Fig A" or "photos 6-8" and nothing else. */
    static boolean isReference(String text) {
        return REFERENCE.matcher(text).matches();
    }

    /** True for "(a)", "[B]" or "(a, b and c)". */
    static boolean isBare(String text) {
        return BARE.matcher(text).matches();
    }

    /** The pictures a text mentions, such as "a" and "4b", in order. */
    static Set<String> in(String text) {
        Set<String> out = new LinkedHashSet<>();
        for (Pattern pattern : new Pattern[] {REFERENCE, BARE}) {
            Matcher reference = pattern.matcher(text);
            while (reference.find()) {
                add(out, START.matcher(reference.group()).replaceFirst("").toLowerCase());
            }
        }
        return out;
    }

    private static void add(Set<String> out, String ids) {
        Matcher id = ONE.matcher(ids);
        while (id.find()) {
            String from = id.group(1);
            out.add(from);
            String to = id.group(3);
            if (to == null) {
                continue;
            }
            if (from.matches("\\d+") && to.matches("\\d+")) {
                for (int i = Integer.parseInt(from) + 1; i < Integer.parseInt(to) && i - Integer.parseInt(from) < 40; i++) {
                    out.add(String.valueOf(i));
                }
            } else if (from.matches("[a-z]") && to.matches("[a-z]")) {
                for (char c = (char) (from.charAt(0) + 1); c < to.charAt(0); c++) {
                    out.add(String.valueOf(c));
                }
            }
        }
    }

    /** The name at the start of a caption, as typed, or an empty string. */
    static String nameOf(String caption) {
        Matcher m = CAPTION.matcher(caption.trim());
        return m.matches() ? m.group("name").trim() : "";
    }

    static String restOf(String caption) {
        Matcher m = CAPTION.matcher(caption.trim());
        return m.matches() ? m.group("rest").trim() : caption.trim();
    }

    /** "a" from "Fig A" or "(a)". */
    static String id(String name) {
        return START.matcher(name).replaceFirst("").replaceAll("[^A-Za-z0-9]", "").toLowerCase();
    }
}
