package com.kheckman.crochetlongform.core;

import com.kheckman.crochetlongform.core.Html.Node;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
    /** What to call the pattern. */
    public final String name;
    /** The page's text, narrowed to the part with the pattern. */
    public final String text;
    /** True if the text has crochet rows in it. */
    public final boolean hasPattern;
    /** The pictures that go with the pattern, and the address of each as the page gives it. */
    public final List<Pictures.Picture> pictures = new ArrayList<>();
    public final List<String> addresses = new ArrayList<>();
    /** The page's own address, if it says so, for completing those of the pictures. */
    public final String address;

    private WebPage(Node page, String title, String text) {
        this.title = title;
        this.name = PatternName.ofPage(title, text);
        this.text = text;
        this.address = address(page);
        this.hasPattern = PatternText.score(text) >= ENOUGH;
    }

    public static WebPage read(String html) {
        Node page = Html.parse(html);
        WebPage read = read(page, clean());
        // Some pages give the pattern itself a name that looks like clutter or comments.
        read = read.hasPattern ? read : read(page, WebPage::isForm);
        if (read.hasPattern) {
            read.addPictures(page);
        }
        return read;
    }

    private static WebPage read(Node page, Html.Filter clean) {
        String title = "";
        Node named = find(page, "title");
        if (named != null) {
            title = Html.decode(raw(named)).replaceAll("\\s+", " ").trim();
        }

        String best = article(page, clean);
        int score = PatternText.score(best);
        String data = structured(page);
        // A card or data block holds only the pattern, so prefer it unless it is missing a good part.
        for (String text : new String[] {card(page), data}) {
            int own = PatternText.score(text);
            if (own >= ENOUGH && own >= score * 0.6) {
                return new WebPage(page, title, text);
            }
        }
        return new WebPage(page, title, best);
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

    // ---- Pictures ----------------------------------------------------------------

    private static final int MOST = 60;
    private static final int SMALL = 100;
    private static final Pattern NOT_A_PHOTO = Pattern.compile("(?i)data:.*|.*\\.(svg|gif|ico)([?#].*)?|.*(gravatar\\.com|/emoji/|/smilies/|pixel|spacer|blank\\.|logo|avatar|badge|button|favicon|doubleclick|amazon-adsystem).*");
    private static final Pattern WIDTH = Pattern.compile("(\\S+)\\s+(\\d{2,5})w");

    /** Keeps the pictures that follow a line of the pattern or have a name, and the first one of the page. */
    private void addPictures(Node page) {
        Html.Images found = new Html.Images();
        Html.Filter clean = clean();
        String marked = Html.text(page, clean, found);
        String pattern = letters(PatternText.isolate(text).text);
        Set<String> seen = new HashSet<>();
        String near = "";
        String earlier = "";
        for (String line : marked.split("\n")) {
            Matcher mark = Pattern.compile(Html.Images.START + "(\\d+)" + Html.Images.END).matcher(line);
            int from = 0;
            while (mark.find()) {
                String before = Html.Images.without(line.substring(from, mark.start())).trim();
                if (before.length() > 2) {
                    earlier = near;
                    near = before;
                }
                from = mark.end();
                int i = Integer.parseInt(mark.group(1));
                String source = source(found.images.get(i));
                if (source.isEmpty() || pictures.size() >= MOST || !seen.add(source.replaceAll("[?#].*", "").replaceAll("-\\d+x\\d+(?=\\.\\w+$)", ""))) {
                    continue;
                }
                Node caption = found.figures.get(i) == null ? null : find(found.figures.get(i), "figcaption");
                String words = caption == null ? "" : Token.normalize(Html.text(caption, clean).replace('\n', ' '));
                String alt = Token.normalize(found.images.get(i).attribute("alt"));
                String name = Labels.nameOf(words);
                String rest = name.isEmpty() ? words : Labels.restOf(words);
                if (name.isEmpty() && Labels.isReference(Labels.nameOf(alt))) {
                    name = Labels.nameOf(alt);
                }
                String place = letters(near);
                if (pictures.isEmpty() || !name.isEmpty() || place.length() > 3 && pattern.contains(place)) {
                    pictures.add(new Pictures.Picture(name, rest.length() > 200 ? "" : rest, earlier + "\n" + near));
                    addresses.add(source);
                }
            }
            String after = Html.Images.without(line.substring(from)).trim();
            if (after.length() > 2) {
                earlier = near;
                near = after;
            }
        }
    }

    private static String letters(String text) {
        return Token.normalize(text).toLowerCase().replaceAll("[^a-z0-9]", "");
    }

    /** The address of an image at a sensible size, wherever the page keeps it until it is scrolled into view. */
    private static String source(Node image) {
        if ((image.attribute("class") + " " + image.attribute("alt")).toLowerCase().matches("(?s).*\\b(logo|avatar|emoji|icon)\\b.*")) {
            return "";
        }
        for (String side : new String[] {"width", "height"}) {
            String size = image.attribute(side).replaceAll("px$", "");
            if (size.matches("\\d{1,4}") && Integer.parseInt(size) < SMALL) {
                return "";
            }
        }
        for (String list : new String[] {"data-lazy-srcset", "data-srcset", "srcset"}) {
            Matcher m = WIDTH.matcher(image.attribute(list));
            String best = "";
            int width = 0;
            while (m.find()) {
                int w = Integer.parseInt(m.group(2));
                boolean better = width == 0 || (w <= 1200 ? w > width || width > 1200 : width > 1200 && w < width);
                if (better) {
                    best = m.group(1);
                    width = w;
                }
            }
            if (width >= SMALL * 2 && !NOT_A_PHOTO.matcher(best).matches()) {
                return best.replaceAll("^,+", "");
            }
        }
        for (String name : new String[] {"data-lazy-src", "data-src", "data-original", "src"}) {
            String source = image.attribute(name).trim();
            if (!source.isEmpty() && !NOT_A_PHOTO.matcher(source).matches()) {
                return source;
            }
        }
        return "";
    }

    private static String address(Node node) {
        for (Object child : node.children) {
            if (child instanceof Node) {
                Node inner = (Node) child;
                String own = inner.tag.equals("link") && inner.attribute("rel").equalsIgnoreCase("canonical") ? inner.attribute("href")
                        : inner.tag.equals("meta") && inner.attribute("property").equals("og:url") ? inner.attribute("content") : "";
                own = own.startsWith("http") ? own : inner.tag.matches("html|head|body") ? address(inner) : "";
                if (!own.isEmpty()) {
                    return own;
                }
            }
        }
        return "";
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
    private static String article(Node page, Html.Filter clean) {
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

    /** Leaves out comments, and clutter unless the pattern is in it. */
    private static Html.Filter clean() {
        // Each element is judged once, however often its text is needed.
        Map<Node, Boolean> judged = new IdentityHashMap<>();
        return node -> {
            Boolean skip = judged.get(node);
            if (skip == null) {
                skip = isComments(node) || isClutter(node) && PatternText.score(Html.text(node, WebPage::isComments)) < ENOUGH;
                judged.put(node, skip);
            }
            return skip;
        };
    }

    private static boolean isForm(Node node) {
        return node.tag.equals("footer") || node.tag.equals("form") || node.attribute("class").contains("comment-list");
    }

    private static boolean isComments(Node node) {
        return isPart(node) && !node.attribute("class").matches("(?s).*\\b(no-comments|comments-(open|closed|off)|has-comments)\\b.*") && (COMMENTS.matcher(node.attribute("class")).find() || COMMENTS.matcher(node.attribute("id")).find());
    }

    private static boolean isClutter(Node node) {
        if (node.tag.equals("footer") || node.tag.equals("aside") || node.tag.equals("form")) {
            return true;
        }
        return isPart(node) && !node.attribute("class").matches("(?s).*\\belementor-(widget-(text-editor|heading|image|accordion|toggle|tabs)|element)\\b.*") && (CLUTTER.matcher(node.attribute("class")).find() || CLUTTER.matcher(node.attribute("id")).find()
                || "none".equals(node.attribute("style").replaceAll("(?s).*display\\s*:\\s*(\\w+).*", "$1")));
    }

    /** Page-wide elements carry classes about layout, such as "no-sidebar". */
    private static boolean isPart(Node node) {
        return !node.tag.matches("html|body|main|article");
    }
}
