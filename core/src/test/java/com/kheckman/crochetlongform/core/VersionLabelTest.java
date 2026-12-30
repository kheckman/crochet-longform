package com.kheckman.crochetlongform.core;

public final class VersionLabelTest {
    public void testShowsNameAndBuild() {
        Check.equal("Version 0.1.7 (build 7)", VersionLabel.format("0.1.7", 7));
    }

    public void testMissingName() {
        Check.equal("Version unknown (build 3)", VersionLabel.format(null, 3));
    }
}
