package com.kheckman.crochetlongform.core;

public final class SharedTextTest {
    public void testChromeTitleThenLink() {
        Check.equal("https://example.com/cozy-hat/?a=1&b=2",
                SharedText.asLink("Cozy Hat - Free Pattern https://example.com/cozy-hat/?a=1&b=2"));
    }

    public void testBareLink() {
        Check.equal("http://example.com", SharedText.asLink("  http://example.com\n"));
    }

    public void testTrailingPunctuation() {
        Check.equal("https://example.com/hat", SharedText.asLink("See (https://example.com/hat)."));
        Check.equal("https://example.com/hat_(v2)", SharedText.asLink("https://example.com/hat_(v2)"));
    }

    public void testQuotedSelection() {
        Check.equal("https://example.com/a", SharedText.asLink("\u201CCozy hat\u201D\n https://example.com/a"));
    }

    public void testPatternTextWithLinkIsNotALink() {
        Check.equal(null, SharedText.asLink("Round 1: 6 sc in MR (6)\nRnd 2: inc around (12)\nhttps://example.com"));
        Check.equal(null, SharedText.asLink("R3: sc around https://example.com"));
    }

    public void testRowCountInTitleIsStillALink() {
        Check.equal("https://example.com/x", SharedText.asLink("Easy 4 Row Repeat Blanket https://example.com/x"));
    }

    public void testLongTextWithLinkIsNotALink() {
        StringBuilder text = new StringBuilder("https://example.com ");
        for (int i = 0; i < 60; i++) {
            text.append("words ");
        }
        Check.equal(null, SharedText.asLink(text.toString()));
    }

    public void testNoLink() {
        Check.equal(null, SharedText.findUrl("sc in next 2 sts"));
        Check.equal(null, SharedText.findUrl("https://"));
        Check.equal(null, SharedText.findUrl(null));
    }

    public void testSitesThatNeedInstructions() {
        Check.equal(ImportSite.RAVELRY, ImportSite.of("https://www.ravelry.com/patterns/library/cozy-hat"));
        Check.equal(ImportSite.ETSY, ImportSite.of("https://WWW.Etsy.com/listing/1/hat?ref=a"));
        Check.equal(ImportSite.RIBBLR, ImportSite.of("https://ribblr.com/pattern/hat"));
        Check.equal(null, ImportSite.of("https://www.ravelry.com/files/hat.PDF"));
        Check.equal(null, ImportSite.of("https://notribblr.com/hat"));
        Check.equal(null, ImportSite.of("https://example.com/a b|c"));
        Check.equal(null, ImportSite.of("https://example.com/?from=etsy.com"));
    }
}
