package com.kheckman.crochetlongform;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import com.kheckman.crochetlongform.core.PhotoCheck;
import com.kheckman.crochetlongform.core.PhotoText;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads photos and scanned PDFs. The screen is the website's photo page, kept in the app's assets, so both read
 * photos in the same way. The page has no access to the internet: every request is answered here.
 */
public final class PhotoActivity extends Activity {
    private static final String FILES = "files";
    private static final String SCANNED = "scanned";
    private static final String HOST = "photo.invalid";
    private static final int MAX_PAGES = 60;
    private static final int MAX_SIDE = 3200;
    private static final int PAGE_SIDE = 2200;

    private final Object lock = new Object();
    private List<File> files;
    private boolean scanned;
    private int count;
    private WebView web;

    /** {@code scanned} means the only file is a PDF whose pages are pictures. */
    static Intent open(Context context, List<File> files, boolean scanned) {
        ArrayList<String> paths = new ArrayList<>();
        for (File file : files) {
            paths.add(file.getPath());
        }
        return new Intent(context, PhotoActivity.class).putExtra(FILES, paths).putExtra(SCANNED, scanned);
    }

    @Override
    @SuppressLint("SetJavaScriptEnabled")
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        files = new ArrayList<>();
        ArrayList<String> paths = getIntent().getStringArrayListExtra(FILES);
        if (paths != null) {
            for (String path : paths) {
                files.add(new File(path));
            }
        }
        scanned = getIntent().getBooleanExtra(SCANNED, false);
        count = scanned ? pages() : files.size();
        if (count == 0) {
            finish();
            return;
        }
        setContentView(R.layout.activity_photo);
        Screen.keepClearOfSystemBars(findViewById(R.id.root));
        web = findViewById(R.id.web);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        web.setWebViewClient(new Client());
        web.addJavascriptInterface(new Phone(), "Phone");
        web.loadUrl("https://" + HOST + "/index.html");
    }

    /** What the page can ask of the app. Called on a background thread. */
    private final class Phone {
        @JavascriptInterface
        public int count() {
            return count;
        }

        @JavascriptInterface
        public boolean isScanned() {
            return scanned;
        }

        @JavascriptInterface
        public String read(String words) throws JSONException {
            PhotoText photo = PhotoText.read(words);
            return new JSONObject().put("text", photo.text).put("left", photo.left).toString();
        }

        @JavascriptInterface
        public String check(String text) throws JSONException {
            JSONArray out = new JSONArray();
            for (PhotoCheck.Item item : PhotoCheck.check(text)) {
                out.put(new JSONObject().put("start", item.start).put("end", item.end).put("read", item.read)
                        .put("suggestion", item.suggestion).put("reason", item.reason));
            }
            return out.toString();
        }

        @JavascriptInterface
        public void done(String text) {
            runOnUiThread(() -> {
                if (isFinishing()) {
                    return;
                }
                Session session = Session.open(PhotoActivity.this, Session.start(text, ""));
                startActivity(new Intent(PhotoActivity.this, session.generated ? OutputActivity.class : ReviewActivity.class));
                finish();
            });
        }

        @JavascriptInterface
        public void cancel() {
            runOnUiThread(PhotoActivity.this::finish);
        }
    }

    private final class Client extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return true;
        }

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            Uri url = request.getUrl();
            if ("blob".equals(url.getScheme()) || "data".equals(url.getScheme())) {
                return null;
            }
            String path = url.getPath();
            if (HOST.equals(url.getHost()) && path != null) {
                try {
                    if (path.startsWith("/photo/")) {
                        return answer(200, "image/jpeg", picture(Integer.parseInt(path.substring(7))));
                    }
                    return answer(200, type(path), getAssets().open("photo" + path));
                } catch (IOException | RuntimeException e) {
                    Log.w("Crochet", "Could not load " + path, e);
                }
            }
            return answer(404, "text/plain", new ByteArrayInputStream(new byte[0]));
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            // Out of memory, most likely. Close this screen rather than the app.
            finish();
            return true;
        }
    }

    static WebResourceResponse answer(int status, String type, InputStream body) {
        WebResourceResponse response = new WebResourceResponse(type, type.startsWith("text/") ? "utf-8" : null, body);
        response.setStatusCodeAndReasonPhrase(status, status == 200 ? "OK" : "Not Found");
        return response;
    }

    static String type(String path) {
        return path.endsWith(".html") ? "text/html" : path.endsWith(".js") || path.endsWith(".mjs") ? "text/javascript"
                : path.endsWith(".css") ? "text/css" : "application/octet-stream";
    }

    // ---- Pictures ------------------------------------------------------------------

    private InputStream picture(int index) throws IOException {
        if (!scanned && Build.VERSION.SDK_INT < 28) {
            return new FileInputStream(files.get(index));
        }
        Bitmap bitmap;
        // One at a time: large pictures need a lot of memory, and PdfRenderer allows only one open file.
        synchronized (lock) {
            bitmap = scanned ? page(index) : Decoder.read(files.get(index));
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out);
        bitmap.recycle();
        return new ByteArrayInputStream(out.toByteArray());
    }

    /** Turns the photo upright and reads formats the web view cannot, such as HEIC. */
    @TargetApi(28)
    private static final class Decoder {
        static Bitmap read(File file) throws IOException {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file), (decoder, info, source) -> {
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                int longest = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                if (longest > MAX_SIDE) {
                    decoder.setTargetSize(Math.max(1, info.getSize().getWidth() * MAX_SIDE / longest),
                            Math.max(1, info.getSize().getHeight() * MAX_SIDE / longest));
                }
            });
        }
    }

    private int pages() {
        try (ParcelFileDescriptor source = ParcelFileDescriptor.open(files.get(0), ParcelFileDescriptor.MODE_READ_ONLY);
                PdfRenderer pdf = new PdfRenderer(source)) {
            return Math.min(MAX_PAGES, pdf.getPageCount());
        } catch (IOException | RuntimeException e) {
            Log.w("Crochet", "Could not open the PDF", e);
            return 0;
        }
    }

    private Bitmap page(int index) throws IOException {
        try (ParcelFileDescriptor source = ParcelFileDescriptor.open(files.get(0), ParcelFileDescriptor.MODE_READ_ONLY);
                PdfRenderer pdf = new PdfRenderer(source);
                PdfRenderer.Page page = pdf.openPage(index)) {
            float scale = (float) PAGE_SIDE / Math.max(page.getWidth(), page.getHeight());
            Bitmap bitmap = Bitmap.createBitmap(Math.max(1, Math.round(page.getWidth() * scale)),
                    Math.max(1, Math.round(page.getHeight() * scale)), Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(Color.WHITE);
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            return bitmap;
        }
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            ((ViewGroup) web.getParent()).removeView(web);
            web.destroy();
        }
        super.onDestroy();
    }
}
