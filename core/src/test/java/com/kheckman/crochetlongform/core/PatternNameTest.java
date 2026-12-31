package com.kheckman.crochetlongform.core;

public final class PatternNameTest {
    public void testTitleComesFirst() {
        Check.equal("Sunny Day Blanket", PatternName.suggest("www.example.com\n\n# Sunny Day Blanket\nBy A. Maker\nRow 1: sc across", "x.pdf"));
        Check.equal("Body & Head", PatternName.suggest("Materials\nHook: 5 mm\nBody & Head\nRnd 1: 6 sc in MR", ""));
    }

    public void testFileNameIsTheFallback() {
        Check.equal("Sunny Day Blanket", PatternName.suggest("Row 1: sc across", "SunnyDay_Blanket.pdf"));
        Check.equal("", PatternName.suggest("Row 1: sc across", "20261230.pdf"));
        Check.equal("", PatternName.suggest("Row 1: sc across\nEdging", ""));
    }
}
