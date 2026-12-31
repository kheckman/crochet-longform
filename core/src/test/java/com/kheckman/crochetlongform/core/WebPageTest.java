package com.kheckman.crochetlongform.core;

import java.nio.charset.StandardCharsets;

public final class WebPageTest {
    private static final String ROWS = "<p><strong>Rnd 1:</strong> 6 sc in MR (6)</p><p>Rnd 2: inc around (12)<br>Rnd 3: *sc, inc*; rep from * around (18)</p>";

    private static String isolated(String html) {
        WebPage page = WebPage.read(html);
        Check.equal(true, page.hasPattern);
        return PatternText.isolate(page.text).text;
    }

    public void testBlogArticle() {
        String html = "<!DOCTYPE html><html><head><title>Bear &amp; Friends</title><style>p{}</style></head><body class='no-sidebar'>"
                + "<nav><a>Home</a><a>Free crochet patterns</a></nav><div id=content><article><h1>Bear</h1>"
                + "<div class='share-buttons'>Pin it</div><div class=entry-content><p>Long ago my grandma taught me to crochet.</p>"
                + "<h2>Materials</h2><ul><li>Yarn</li><li>5 mm hook</li></ul><div class='adthrive-ad'>Buy now</div><h2>HEAD</h2>" + ROWS
                + "<p>Fasten off.</p></div></article></div><div id='comments'><p>Row 3: I got lost in Rnd 9: help</p></div>"
                + "<footer>Copyright</footer><script>var a = '<p>Rnd 9: sc</p>';</script></body></html>";
        Check.equal("Bear & Friends", WebPage.read(html).title);
        Check.equal("Materials\n\nYarn\n5 mm hook\n\nHEAD\n\nRnd 1: 6 sc in MR (6)\n\nRnd 2: inc around (12)\n"
                + "Rnd 3: *sc, inc*; rep from * around (18)\n\nFasten off.", isolated(html));
    }

    public void testRecipeCardIsPreferred() {
        String html = "<div class=post><p>I love this hat. Rnd 1: is easy!</p><div class='wprm-recipe-container'><div class='wprm-recipe wprm-x'>"
                + "<div class=wprm-recipe-rating>5 stars</div><h3>Materials</h3><ul><li>Yarn</li></ul><h3>Instructions</h3><ul>"
                + "<li><div>Rnd 1: 6 sc in MR (6)</div></li><li>Rnd 2: inc around (12)</li><li>Rnd 3: sc around (12)</li></ul></div></div>"
                + "<p>Tell me what you think!</p></div>";
        Check.equal("Materials\n\nYarn\n\nInstructions\n\nRnd 1: 6 sc in MR (6)\nRnd 2: inc around (12)\nRnd 3: sc around (12)",
                WebPage.read(html).text);
    }

    public void testCardWithoutThePatternIsNotUsed() {
        String html = "<body><div class=tasty-recipes><h3>Materials</h3><p>Yarn</p></div><div>" + ROWS + "</div></body>";
        Check.equal(true, WebPage.read(html).text.contains("Rnd 2: inc around (12)"));
    }

    public void testStructuredData() {
        String html = "<script type='application/ld+json'>{\"@graph\":[{\"@type\":\"WebPage\"},{\"@type\":\"Recipe\",\"recipeIngredient\":[\"Yarn\"],"
                + "\"recipeInstructions\":[{\"@type\":\"HowToSection\",\"name\":\"Head\",\"itemListElement\":["
                + "{\"@type\":\"HowToStep\",\"name\":\"Rnd 1: 6 sc...\",\"text\":\"Rnd 1: 6 sc in MR (6)\"},"
                + "{\"@type\":\"HowToStep\",\"name\":\"Rnd 2\",\"text\":\"inc around &#40;12&#41;\"}]}]}]}</script><p>Enable JavaScript</p>";
        Check.equal("Materials\nYarn\n\nPattern\n\nHead\nRnd 1: 6 sc in MR (6)\nRnd 2: inc around (12)", WebPage.read(html).text);
    }

    public void testNumberedListsKeepTheirNumbers() {
        String html = "<ol><li>6 sc in MR (6)<li>inc around (12)<li>sc around (12)</ol>";
        Check.equal("1. 6 sc in MR (6)\n2. inc around (12)\n3. sc around (12)", WebPage.read(html).text);
        Check.equal(true, WebPage.read(html).hasPattern);
        Check.equal("Row 1: ch 1\nRow 2: sc", WebPage.read("<ol><li>Row 1: ch 1</li><li>Row 2: sc</li></ol>").text);
    }

    public void testPagesWithoutAPattern() {
        Check.equal(false, WebPage.read("<title>Just a moment...</title><p>Checking your browser</p>").hasPattern);
        Check.equal(false, WebPage.read("").hasPattern);
        Check.equal(false, WebPage.read("<p>Row 1 of our garden is <b>carrots").hasPattern);
    }

    public void testBrokenMarkup() {
        Check.equal("a < b & c \u00BD &nope; <", Html.text(Html.parse("a < b &amp; c &frac12; &nope; <"), n -> false));
        for (String html : new String[] {"<", "<a", "<a href", "<a href=", "<a href='x", "</", "<!--", "<!", "<script>", "</p></div>", "<p><b></p></b>x", "&#x110000;&#;"}) {
            WebPage.read(html);
        }
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < 20000; i++) {
            deep.append("<div>");
        }
        Check.equal("x", WebPage.read(deep + "x").text);
    }

    public void testCharset() {
        Check.equal("\u00E9", WebPage.decode("\u00E9".getBytes(StandardCharsets.ISO_8859_1), "text/html; charset=ISO-8859-1"));
        Check.equal("\u00E9", WebPage.decode("\u00E9".getBytes(StandardCharsets.UTF_8), "text/html"));
        Check.equal("\u00E9", WebPage.decode("\u00E9".getBytes(StandardCharsets.UTF_8), "text/html; charset=nonsense"));
    }

    public void testRowNameOnItsOwnLine() {
        Check.equal("Row 1:\n- Single crochet in each stitch across\n\nRow 2:\n- Double crochet in the next stitch",
                Translator.translate("Row 1\n\nSc in each st across.\nRow 2:\nDc in next st.", new Options()).plainText());
    }
}
