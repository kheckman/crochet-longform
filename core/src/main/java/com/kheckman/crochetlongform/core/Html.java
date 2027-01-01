package com.kheckman.crochetlongform.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** A small, forgiving HTML reader: enough structure to find a pattern, and never an error on bad markup. */
final class Html {
    private static final int DEEPEST = 400;
    private static final Set<String> VOID = set("area base br col embed hr img input link meta param source track wbr");
    /** Their content is not markup. */
    private static final Set<String> RAW = set("script style textarea title noscript iframe template");
    /** What a page's head can hold. Anything else starts the body, even if the head was never closed. */
    private static final Set<String> IN_HEAD = set("title meta link script style base noscript template");
    private static final Set<String> HIDDEN = set("script style textarea title noscript iframe template svg head select button nav video audio canvas object");
    private static final Set<String> BLOCK = set("address article aside blockquote body center dd details div dl dt fieldset figcaption figure "
            + "footer form h1 h2 h3 h4 h5 h6 header hr li main ol p pre section summary table tbody tfoot thead tr ul");
    /** Blocks with a blank line around them. */
    private static final Set<String> APART = set("p h1 h2 h3 h4 h5 h6 table ul ol hr section article");
    private static final Set<String> CLOSES_P = set("address article aside blockquote center details div dl fieldset figure footer form "
            + "h1 h2 h3 h4 h5 h6 header hr main ol p pre section table ul");
    private static final Map<String, String> ENTITIES = new HashMap<>();

    static {
        String[] names = ("amp & lt < gt > quot \" apos ' nbsp \u00A0 ndash \u2013 mdash \u2014 lsquo \u2018 rsquo \u2019 ldquo \u201C rdquo \u201D "
                + "rarr \u2192 larr \u2190 uarr \u2191 darr \u2193 hearts \u2665 check \u2713 frac13 \u2153 frac23 \u2154 frac18 \u215B times \u00D7 hellip \u2026 bull \u2022 middot \u00B7 deg \u00B0 frac12 \u00BD frac14 \u00BC frac34 \u00BE copy \u00A9 reg \u00AE trade \u2122 "
                + "ast * lpar ( rpar ) lsqb [ rsqb ] lbrack [ rbrack ] num # comma , period . colon : semi ; plus + equals = minus \u2212 "
                + "sbquo \u201A bdquo \u201E prime \u2032 Prime \u2033 eacute \u00E9 egrave \u00E8 uuml \u00FC ouml \u00F6 auml \u00E4 shy \u00AD zwnj \u200C zwj \u200D").split(" ");
        for (int i = 0; i + 1 < names.length; i += 2) {
            ENTITIES.put(names[i], names[i + 1]);
        }
        ENTITIES.put("ensp", " ");
        ENTITIES.put("emsp", " ");
        ENTITIES.put("thinsp", " ");
    }

    static final class Node {
        final String tag;
        final Map<String, String> attributes = new HashMap<>();
        /** Nodes, or Strings for text. */
        final List<Object> children = new ArrayList<>();

        Node(String tag) {
            this.tag = tag;
        }

        String attribute(String name) {
            String value = attributes.get(name);
            return value == null ? "" : value;
        }

        /** True if the class list has this exact name. */
        boolean hasClass(String name) {
            String names = attribute("class");
            return names.contains(name) && (" " + names.replaceAll("\\s+", " ") + " ").contains(" " + name + " ");
        }
    }

    /** Decides which parts of a page to leave out of its text. */
    interface Filter {
        boolean skip(Node node);
    }

    /** Images met while writing text. Each leaves a mark in the text with its number. */
    static final class Images {
        static final char START = '\uE000';
        static final char END = '\uE001';
        final List<Node> images = new ArrayList<>();
        /** The figure around each image, or null. */
        final List<Node> figures = new ArrayList<>();
        private Node figure;

        static String without(String text) {
            return text.indexOf(START) < 0 ? text : text.replaceAll(START + "\\d+" + END, "");
        }
    }

    private Html() {
    }

    private static Set<String> set(String words) {
        return new HashSet<>(Arrays.asList(words.split(" ")));
    }

    // ---- Reading -----------------------------------------------------------------

    static Node parse(String html) {
        Node root = new Node("html");
        List<Node> open = new ArrayList<>();
        open.add(root);
        int at = 0;
        int length = html.length();
        while (at < length) {
            int tag = html.indexOf('<', at);
            if (tag < 0) {
                tag = length;
            }
            if (tag > at) {
                top(open).children.add(decode(html.substring(at, tag)));
            }
            if (tag == length) {
                break;
            }
            if (html.startsWith("<!--", tag)) {
                int end = html.indexOf("-->", tag + 4);
                at = end < 0 ? length : end + 3;
                continue;
            }
            char next = tag + 1 < length ? html.charAt(tag + 1) : ' ';
            if (next == '!' || next == '?') {
                int end = html.indexOf('>', tag);
                at = end < 0 ? length : end + 1;
            } else if (next == '/') {
                int end = html.indexOf('>', tag);
                end = end < 0 ? length : end;
                close(open, html.substring(tag + 2, end).trim().toLowerCase(Locale.ROOT));
                at = Math.min(length, end + 1);
            } else if (isLetter(next)) {
                at = open(html, tag + 1, open);
            } else {
                // A bare "<" in the text.
                top(open).children.add("<");
                at = tag + 1;
            }
        }
        return root;
    }

    private static Node top(List<Node> open) {
        return open.get(open.size() - 1);
    }

    private static boolean isLetter(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
    }

    private static int open(String html, int from, List<Node> open) {
        int length = html.length();
        int at = from;
        while (at < length && " \t\r\n\f/>".indexOf(html.charAt(at)) < 0) {
            at++;
        }
        Node node = new Node(html.substring(from, at).toLowerCase(Locale.ROOT));
        while (at < length && html.charAt(at) != '>') {
            char c = html.charAt(at);
            if (" \t\r\n\f/".indexOf(c) >= 0) {
                at++;
                continue;
            }
            int name = at;
            at++;
            while (at < length && " \t\r\n\f/>=".indexOf(html.charAt(at)) < 0) {
                at++;
            }
            String key = html.substring(name, at).toLowerCase(Locale.ROOT);
            int value = at;
            while (value < length && " \t\r\n\f".indexOf(html.charAt(value)) >= 0) {
                value++;
            }
            String text = "";
            if (value < length && html.charAt(value) == '=') {
                at = value + 1;
                while (at < length && " \t\r\n\f".indexOf(html.charAt(at)) >= 0) {
                    at++;
                }
                char quote = at < length ? html.charAt(at) : ' ';
                int start = at;
                if (quote == '"' || quote == '\'') {
                    start++;
                    int end = html.indexOf(quote, start);
                    end = end < 0 ? length : end;
                    text = html.substring(start, end);
                    at = Math.min(length, end + 1);
                } else {
                    while (at < length && " \t\r\n\f>".indexOf(html.charAt(at)) < 0) {
                        at++;
                    }
                    text = html.substring(start, at);
                }
            }
            if (!node.attributes.containsKey(key)) {
                node.attributes.put(key, decode(text));
            }
        }
        boolean closed = at > 0 && at < length && html.charAt(at - 1) == '/';
        at = Math.min(length, at + 1);

        if (!IN_HEAD.contains(node.tag)) {
            close(open, "head");
        }
        impliedClose(open, node.tag);
        top(open).children.add(node);
        // Only drawings can be closed with "/>".
        if (VOID.contains(node.tag) || closed && node.tag.equals("svg")) {
            return at;
        }
        if (RAW.contains(node.tag)) {
            int end = at;
            String closing = "</" + node.tag;
            while (end < length && !html.regionMatches(true, end, closing, 0, closing.length())) {
                int next = html.indexOf('<', end + 1);
                end = next < 0 ? length : next;
            }
            node.children.add(html.substring(at, end));
            int close = html.indexOf('>', end);
            return close < 0 ? length : close + 1;
        }
        // Absurdly deep pages are flattened rather than risking a stack overflow later.
        if (open.size() < DEEPEST) {
            open.add(node);
        }
        return at;
    }

    /** Ends elements whose closing tags are optional. */
    private static void impliedClose(List<Node> open, String tag) {
        String current = top(open).tag;
        if (current.equals("p") && CLOSES_P.contains(tag)
                || (tag.equals("li") && current.equals("li"))
                || (tag.equals("tr") && current.equals("tr"))
                || ((tag.equals("dt") || tag.equals("dd")) && (current.equals("dt") || current.equals("dd")))
                || ((tag.equals("td") || tag.equals("th") || tag.equals("tr")) && (current.equals("td") || current.equals("th")))) {
            open.remove(open.size() - 1);
            impliedClose(open, tag);
        } else if (current.equals("p") && (tag.equals("li") || tag.equals("td") || tag.equals("tr"))) {
            open.remove(open.size() - 1);
            impliedClose(open, tag);
        }
    }

    private static void close(List<Node> open, String tag) {
        for (int i = open.size() - 1; i > 0; i--) {
            if (open.get(i).tag.equals(tag)) {
                open.subList(i, open.size()).clear();
                return;
            }
        }
    }

    static String decode(String text) {
        int amp = text.indexOf('&');
        if (amp < 0) {
            return text;
        }
        StringBuilder out = new StringBuilder();
        int from = 0;
        while (amp >= 0) {
            int end = text.indexOf(';', amp);
            String found = end > amp && end - amp <= 12 ? entity(text.substring(amp + 1, end)) : null;
            if (found != null) {
                out.append(text, from, amp).append(found);
                from = end + 1;
            }
            amp = text.indexOf('&', amp + 1);
            if (amp >= 0 && amp < from) {
                amp = text.indexOf('&', from);
            }
        }
        return out.append(text.substring(from)).toString();
    }

    private static String entity(String name) {
        if (!name.startsWith("#")) {
            return ENTITIES.get(name);
        }
        try {
            int code = name.startsWith("#x") || name.startsWith("#X")
                    ? Integer.parseInt(name.substring(2), 16) : Integer.parseInt(name.substring(1));
            return code > 0 && code <= 0x10FFFF ? new String(Character.toChars(code)) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ---- Text --------------------------------------------------------------------

    /** The visible text, one line per block, with a blank line around paragraphs and headings. */
    static String text(Node node, Filter filter) {
        StringBuilder out = new StringBuilder();
        write(node, filter, out, false, null);
        return out.toString().replaceAll(" *\n *", "\n").replaceAll("\n{3,}", "\n\n").trim();
    }

    /** As {@link #text}, with a mark wherever there is an image. */
    static String text(Node node, Filter filter, Images images) {
        StringBuilder out = new StringBuilder();
        write(node, filter, out, false, images);
        return out.toString();
    }

    private static void write(Node node, Filter filter, StringBuilder out, boolean pre, Images images) {
        int number = number(node.attribute("start"));
        for (Object child : node.children) {
            if (child instanceof String) {
                write((String) child, out, pre);
                continue;
            }
            Node inner = (Node) child;
            if (HIDDEN.contains(inner.tag) || inner.attributes.containsKey("hidden") || filter.skip(inner)) {
                continue;
            }
            if (inner.tag.equals("br")) {
                out.append('\n');
                continue;
            }
            if (inner.tag.equals("img") && images != null) {
                out.append(Images.START).append(images.images.size()).append(Images.END);
                images.images.add(inner);
                images.figures.add(images.figure);
                continue;
            }
            boolean block = BLOCK.contains(inner.tag);
            boolean apart = APART.contains(inner.tag);
            if (block) {
                line(out, apart);
            }
            if (inner.tag.equals("li") && node.tag.equals("ol")) {
                // The browser draws these numbers. In a pattern they can be the row numbers.
                StringBuilder item = new StringBuilder();
                write(inner, filter, item, pre, images);
                String text = item.toString().trim();
                String words = Images.without(text).trim();
                if (words.isEmpty()) {
                    out.append(text);
                } else {
                    boolean named = PatternText.isRow(Token.normalize(words.split("\n", 2)[0]));
                    out.append(named ? "" : number + ". ").append(text);
                    number++;
                }
            } else {
                Node around = images == null ? null : images.figure;
                if (images != null && inner.tag.equals("figure")) {
                    images.figure = inner;
                }
                write(inner, filter, out, pre || inner.tag.equals("pre"), images);
                if (images != null) {
                    images.figure = around;
                }
            }
            if (block) {
                line(out, apart);
            } else if (inner.tag.equals("td") || inner.tag.equals("th")) {
                out.append(' ');
            }
        }
    }

    private static int number(String start) {
        return start.matches("\\d{1,4}") ? Integer.parseInt(start) : 1;
    }

    private static void write(String text, StringBuilder out, boolean pre) {
        if (pre) {
            out.append(text);
            return;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == ' ' || c == '\n' || c == '\t' || c == '\r' || c == '\f' || c == '\u00A0') {
                char last = out.length() == 0 ? '\n' : out.charAt(out.length() - 1);
                if (last != ' ' && last != '\n') {
                    out.append(' ');
                }
            } else {
                out.append(c);
            }
        }
    }

    private static void line(StringBuilder out, boolean apart) {
        int end = out.length();
        while (end > 0 && out.charAt(end - 1) == ' ') {
            end--;
        }
        out.setLength(end);
        if (end == 0) {
            return;
        }
        if (out.charAt(end - 1) != '\n') {
            out.append('\n');
        }
        if (apart && !(out.length() >= 2 && out.charAt(out.length() - 2) == '\n')) {
            out.append('\n');
        }
    }
}
