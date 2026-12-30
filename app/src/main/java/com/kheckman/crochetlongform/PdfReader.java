package com.kheckman.crochetlongform;

import android.annotation.TargetApi;
import android.graphics.pdf.PdfRenderer;
import android.graphics.pdf.PdfRendererPreV;
import android.graphics.pdf.content.PdfPageTextContent;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.os.ext.SdkExtensions;

import com.kheckman.crochetlongform.core.PdfText;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Reads the text of a PDF with Android's own PDF engine. Call from a background thread. */
final class PdfReader {
    private static final int MAX_PAGES = 400;

    private PdfReader() {
    }

    /** Android 15 has the text reader. Android 12 to 14 have it once system updates have added it. */
    static boolean isSupported() {
        return Build.VERSION.SDK_INT >= 35 || Build.VERSION.SDK_INT >= 31
                && SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 13;
    }

    /** Throws SecurityException if the file needs a password. */
    static PdfText read(File file) throws IOException {
        try (ParcelFileDescriptor source = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)) {
            return PdfText.read(Build.VERSION.SDK_INT >= 35 ? Current.pages(source) : Earlier.pages(source));
        }
    }

    // Separate classes, so older phones never load types they do not have.

    @TargetApi(35)
    private static final class Current {
        static List<String> pages(ParcelFileDescriptor source) throws IOException {
            List<String> pages = new ArrayList<>();
            try (PdfRenderer pdf = new PdfRenderer(source)) {
                for (int i = 0; i < Math.min(MAX_PAGES, pdf.getPageCount()); i++) {
                    try (PdfRenderer.Page page = pdf.openPage(i)) {
                        pages.add(join(page.getTextContents()));
                    }
                }
            }
            return pages;
        }
    }

    @TargetApi(31)
    private static final class Earlier {
        static List<String> pages(ParcelFileDescriptor source) throws IOException {
            List<String> pages = new ArrayList<>();
            try (PdfRendererPreV pdf = new PdfRendererPreV(source)) {
                for (int i = 0; i < Math.min(MAX_PAGES, pdf.getPageCount()); i++) {
                    try (PdfRendererPreV.Page page = pdf.openPage(i)) {
                        pages.add(join(page.getTextContents()));
                    }
                }
            }
            return pages;
        }
    }

    @TargetApi(31)
    private static String join(List<PdfPageTextContent> parts) {
        StringBuilder out = new StringBuilder();
        for (PdfPageTextContent part : parts) {
            out.append(part.getText()).append('\n');
        }
        return out.toString();
    }
}
