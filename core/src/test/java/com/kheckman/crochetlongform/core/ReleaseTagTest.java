package com.kheckman.crochetlongform.core;

public final class ReleaseTagTest {
    public void testVersionFromTag() {
        Check.equal(12, ReleaseTag.versionCode("v0.3.12"));
        Check.equal("0.3.12", ReleaseTag.versionName("v0.3.12"));
    }

    public void testOtherTagsAreNotUpdates() {
        Check.equal(-1, ReleaseTag.versionCode("v0.3.5-test"));
        Check.equal(-1, ReleaseTag.versionCode("latest"));
        Check.equal(-1, ReleaseTag.versionCode("v0.3.99999999999"));
    }

    public void testChecksumFile() {
        String hash = "8307767137f92690d38c46d57aef10bb86748a4aeb7e8bc8ad0618f699d67a3d";
        Check.equal(hash, ReleaseTag.checksum(hash + "  CrochetLongform-0.3.5.apk\n"));
        Check.equal(null, ReleaseTag.checksum("Not Found"));
    }
}
