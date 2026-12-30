package com.kheckman.crochetlongform.core;

import java.nio.charset.StandardCharsets;

public final class FileKindTest {
    private static FileKind detect(String head) {
        byte[] bytes = head.getBytes(StandardCharsets.ISO_8859_1);
        return FileKind.detect(bytes, bytes.length);
    }

    public void testPdf() {
        Check.equal(FileKind.PDF, detect("%PDF-1.7\n"));
        Check.equal(FileKind.PDF, detect("\n\njunk%PDF-1.4"));
    }

    public void testImages() {
        Check.equal(FileKind.IMAGE, detect("\u00FF\u00D8\u00FF\u00E0"));
        Check.equal(FileKind.IMAGE, detect("\u0089PNG\r\n\u001A\n"));
        Check.equal(FileKind.IMAGE, detect("RIFF1234WEBPVP8 "));
        Check.equal(FileKind.IMAGE, detect("\0\0\0\u0018ftypheic"));
    }

    public void testOther() {
        Check.equal(FileKind.OTHER, detect("Round 1: 6 sc"));
        Check.equal(FileKind.OTHER, detect("\0\0\0\u0018ftypmp42"));
        Check.equal(FileKind.OTHER, detect(""));
    }
}
