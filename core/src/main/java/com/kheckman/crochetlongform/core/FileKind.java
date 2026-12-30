package com.kheckman.crochetlongform.core;

import java.nio.charset.StandardCharsets;

/** Identifies a file by its first bytes, because sharing apps often mislabel files. */
public enum FileKind {
    PDF, IMAGE, OTHER;

    /** How many leading bytes {@link #detect} needs. PDF allows junk before its header. */
    public static final int HEAD_BYTES = 1024;

    public static FileKind detect(byte[] head, int length) {
        String text = new String(head, 0, Math.min(length, head.length), StandardCharsets.ISO_8859_1);
        if (text.startsWith("\u00FF\u00D8\u00FF")
                || text.startsWith("\u0089PNG\r\n\u001A\n")
                || text.startsWith("GIF8")
                || text.startsWith("BM") && text.length() > 14 && text.startsWith("\0\0\0\0", 6)
                || text.startsWith("RIFF") && text.startsWith("WEBP", 8)
                || isHeif(text)) {
            return IMAGE;
        }
        return text.contains("%PDF-") ? PDF : OTHER;
    }

    private static boolean isHeif(String text) {
        if (!text.startsWith("ftyp", 4) || text.length() < 12) {
            return false;
        }
        switch (text.substring(8, 12)) {
            case "heic":
            case "heix":
            case "hevc":
            case "mif1":
            case "msf1":
            case "avif":
                return true;
            default:
                return false;
        }
    }
}
