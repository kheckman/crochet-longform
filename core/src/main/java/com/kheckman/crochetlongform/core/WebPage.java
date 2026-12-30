package com.kheckman.crochetlongform.core;

import com.kheckman.crochetlongform.core.Html.Node;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds the crochet pattern in a web page. */
public final class WebPage {
    /** Lowest score that counts as a pattern: two rows, or several lines of stitches. */
    private static final int ENOUGH = 6;

    /** Boxes made by recipe plugins that craft blogs use for patterns. */
    private static final String[] CARDS = {"wprm-recipe-container", "wprm-recipe", "tasty-recipes", "mv-create-card",
            "mv-create-wrapper", "wp-block-wpzoom-recipe-card-block-recipe-card", "wp-block-recipe-card", "recipe-card",
            "zrdn-recipe", "easyrecipe", "penci-recipe", "simmer-recipe"};

    private static final Pattern COMMENTS = Pattern.compile(
            "(^|[\\s_-])(comments?|comment-?list|respond|disqus\\w*|wpdiscuz\\w*|reviews?)($|[\\s_-])", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLUTTER = Pattern.compile(
            "(^|[\\s_-])(sidebar|widget\\w*|related\\w*|share\\w*|sharing|social\\w*|newsletter|subscribe\\w*|signup|optin|popup|modal|"
            + "cookie\\w*|consent|gdpr|advert\\w*|ads?|adthrive\\w*|mediavine\\w*|sponsor\\w*|promo\\w*|breadcrumbs?|toc|navigation|"
            + "navbar|menu|footer|masthead|author-?box|byline|pagination|jump|print|rating|pinterest|pinit|skip-link|screen-reader-text)($|[\\s_-])",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CHARSET = Pattern.compile("charset\\s*=\\s*[\"']?([\\w-]+)", Pattern.CASE_INSENSITIVE);

    public final String title;
    /** The page's text, narrowed to the part with the pattern. */
    public final String text;
    /** True if the text has crochet rows in it. */
    public final boolean hasPattern;

    private WebPage(String title, String text) {
        this.title = title;
        this.text = text;
        this.hasPattern = PatternText.score(text) >= ENOUGH;
    }

    public static WebPage read(String html) {
        Node page = Html.parse(html);
        String title = "";
        Node named = find(page, "title");
        if (named != null) {
            title = Html.decode(raw(named)).replaceAll("\\s+", " ").trim();
        }

        String best = article(page);
        int score = PatternText.score(best);
        String data = structured(page);
        // A card or data block holds only the pattern, so prefer it unless it is missing a good part.
        for (String text : new String[] {card(page), data}) {
            int own = PatternText.score(text);
            if (own >= ENOUGH && own >= score * 0.6) {
                return new WebPage(title, text);
            }
        }
        return new WebPage(title, best);
    }

    /** Decodes a page using its own charset, or UTF-8. */
    public static String decode(byte[] bytes, String contentType) {
        String head = new String(bytes, 0, Math.min(bytes.length, 2048), StandardCharsets.ISO_8859_1);
        for (String source : new String[] {contentType == null ? "" : contentType, head}) {
            Matcher m = CHARSET.matcher(source);
            if (m.find()) {
                try {
                    return new String(bytes, Charset.forName(m.group(1)));
                } catch (IllegalArgumentException e) {
                    // An unknown name. Try the next source.
                }
            }
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    // ---- Recipe cards ------------------------------------------------------------

    private static String card(Node page) {
        for (String name : CARDS) {
            String best = "";
            // Pages can hold several cards. Take the one that is a pattern.
            for (Node card : all(page, name, new ArrayList<>())) {
                String text = Html.text(card, WebPage::isClutter);
                best = PatternText.score(text) > PatternText.score(best) ? text : best;
            }
            if (PatternText.score(best) >= ENOUGH) {
                return best;
            }
        }
        return "";
    }

    private static List<Node> all(Node node, String className, List<Node> found) {
        if (node.hasClass(className)) {
            found.add(node);
            return found;
        }
        for (Object child : node.children) {
            if (child instanceof Node) {
                all((Node) child, className, found);
            }
        }
        return found;
    }

    private static Node find(Node node, String tag) {
        for (Object child : node.children) {
            if (child instanceof Node) {
                Node inner = (Node) child;
                Node found = inner.tag.equals(tag) ? inner : inner.tag.equals("svg") ? null : find(inner, tag);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static String raw(Node node) {
        StringBuilder out = new StringBuilder();
        for (Object child : node.children) {
            if (child instanceof String) {
                out.append((String) child);
            }
        }
        return out.toString();
    }

    // ---- JSON-LD -----------------------------------------------------------------

    private static String structured(Node node) {
        String best = "";
        for (Object child : node.children) {
            if (!(child instanceof Node)) {
                continue;
            }
            Node inner = (Node) child;
            String text;
            if (inner.tag.equals("script")) {
                text = inner.attribute("type").toLowerCase().contains("ld+json") ? steps(Json.parse(raw(inner).trim())) : "";
            } else {
                text = structured(inner);
            }
            best = PatternText.score(text) > PatternText.score(best) ? text : best;
        }
        return best;
    }

    /** Finds the first object with instructions, at any depth. */
    private static String steps(Object json) {
        if (json instanceof List) {
            for (Object item : (List<?>) json) {
                String text = steps(item);
                if (!text.isEmpty()) {
                    return text;
                }
            }
        }
        if (!(json instanceof Map)) {
            return "";
        }
        Map<?, ?> map = (Map<?, ?>) json;
        Object instructions = map.get("recipeInstructions") != null ? map.get("recipeInstructions") : map.get("step");
        if (instructions == null) {
            for (Object value : map.values()) {
                String text = steps(value);
                if (!text.isEmpty()) {
                    return text;
                }
            }
            return "";
        }
        StringBuilder out = new StringBuilder();
        Object materials = map.get("recipeIngredient") != null ? map.get("recipeIngredient") : map.get("supply");
        if (materials != null) {
            out.append("Materials\n");
            add(materials, out);
            out.append('\n');
        }
        out.append("Pattern\n");
        add(instructions, out);
        return out.toString().trim();
    }

    private static void add(Object value, StringBuilder out) {
        if (value instanceof String) {
            String text = Html.text(Html.parse((String) value), node -> false);
            // Data blocks often escape their markup twice.
            text = text.contains("</") || text.contains("<br") ? Html.text(Html.parse(text), node -> false) : text;
            out.append(text).append('\n');
        } else if (value instanceof List) {
            for (Object item : (List<?>) value) {
                add(item, out);
            }
        } else if (value instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) value;
            Object items = map.get("itemListElement");
            Object text = map.get("text");
            Object name = map.get("name");
            if (items != null) {
                if (name instanceof String) {
                    out.append('\n').append(name).append('\n');
                }
                add(items, out);
            } else if (text != null) {
                // Keep a step's name only when it adds something, such as "Round 1".
                if (name instanceof String && !text.toString().startsWith(name.toString().replaceAll("(\\.\\.\\.|\u2026)$", ""))) {
                    out.append(name).append(PatternText.isRow(name.toString()) ? ": " : "\n");
                }
                add(text, out);
            } else if (name != null) {
                add(name, out);
            }
        }
    }

    // ---- Article text ------------------------------------------------------------

    /** Narrows the page to the smallest element that still holds the whole pattern. */
    private static String article(Node page) {
        // Each element is judged once, however often its text is needed.
        Map<Node, Boolean> judged = new IdentityHashMap<>();
        Html.Filter clean = node -> {
            Boolean skip = judged.get(node);
            if (skip == null) {
                skip = isComments(node) || isClutter(node) && PatternText.score(Html.text(node, WebPage::isComments)) < ENOUGH;
                judged.put(node, skip);
            }
            return skip;
        };
        Node node = page;
        String text = Html.text(node, clean);
        int score = PatternText.score(text);
        int sections = PatternText.sections(text);
        boolean narrowed = score >= ENOUGH;
        while (narrowed) {
            narrowed = false;
            for (Object child : node.children) {
                if (!(child instanceof Node) || clean.skip((Node) child)) {
                    continue;
                }
                String inner = Html.text((Node) child, clean);
                if (inner.length() < score) {
                    continue;
                }
                // Stop before materials or abbreviations would be cut off.
                if (inner.length() < text.length() && PatternText.score(inner) >= score * 0.95
                        && PatternText.sections(inner) == sections || inner.equals(text)) {
                    node = (Node) child;
                    text = inner;
                    narrowed = true;
                    break;
                }
            }
        }
        return text;
    }

    private static boolean isComments(Node node) {
        return isPart(node) && (COMMENTS.matcher(node.attribute("class")).find() || COMMENTS.matcher(node.attribute("id")).find());
    }

    private static boolean isClutter(Node node) {
        if (node.tag.equals("footer") || node.tag.equals("aside") || node.tag.equals("form")) {
            return true;
        }
        return isPart(node) && (CLUTTER.matcher(node.attribute("class")).find() || CLUTTER.matcher(node.attribute("id")).find()
                || "none".equals(node.attribute("style").replaceAll("(?s).*display\\s*:\\s*(\\w+).*", "$1")));
    }

    /** Page-wide elements carry classes about layout, such as "no-sidebar". */
    private static boolean isPart(Node node) {
        return !node.tag.matches("html|body|main|article");
    }
}
