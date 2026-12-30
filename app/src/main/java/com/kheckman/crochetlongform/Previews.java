package com.kheckman.crochetlongform;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.pdf.PdfRenderer;
import android.os.Build;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Small pictures of a received item. Call from a background thread. */
final class Previews {
    private static final int MAX_IMAGES = 6;

    final List<Bitmap> bitmaps = new ArrayList<>();
    /** Pages in a PDF, or -1 if it is locked or damaged. */
    int pages = -1;

    static Previews of(Received item, int width) {
        Previews previews = new Previews();
        if (item.type == Received.Type.PDF) {
            previews.addPdf(item.files.get(0), width);
        } else if (item.type == Received.Type.IMAGES) {
            for (int i = 0; i < Math.min(MAX_IMAGES, item.files.size()); i++) {
                previews.addImage(item.files.get(i), width);
            }
        }
        return previews;
    }

    private void addPdf(File file, int width) {
        try (ParcelFileDescriptor source = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
                PdfRenderer renderer = new PdfRenderer(source)) {
            pages = renderer.getPageCount();
            if (pages == 0) {
                return;
            }
            try (PdfRenderer.Page page = renderer.openPage(0)) {
                int height = Math.round((float) width * page.getHeight() / Math.max(1, page.getWidth()));
                Bitmap bitmap = Bitmap.createBitmap(width, Math.max(1, Math.min(height, width * 3)),
                        Bitmap.Config.ARGB_8888);
                bitmap.eraseColor(Color.WHITE);
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                bitmaps.add(bitmap);
            }
        } catch (IOException | RuntimeException e) {
            // SecurityException means password-protected. No preview either way.
        }
    }

    private void addImage(File file, int width) {
        try {
            Bitmap bitmap = Build.VERSION.SDK_INT >= 28 ? decode(file, width) : decodeOld(file, width);
            if (bitmap != null) {
                bitmaps.add(bitmap);
            }
        } catch (IOException | RuntimeException e) {
            // The image is still kept. Only its preview is missing.
        }
    }

    private static Bitmap decode(File file, int width) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file), (decoder, info, source) -> {
            decoder.setTargetSampleSize(sample(info.getSize().getWidth(), info.getSize().getHeight(), width));
        });
    }

    private static Bitmap decodeOld(File file, int width) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), options);
        options.inSampleSize = sample(options.outWidth, options.outHeight, width);
        options.inJustDecodeBounds = false;
        return BitmapFactory.decodeFile(file.getPath(), options);
    }

    private static int sample(int width, int height, int target) {
        int sample = 1;
        while (Math.max(width, height) / (sample * 2) >= target) {
            sample *= 2;
        }
        return sample;
    }
}
