package com.kheckman.crochetlongform;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Base64;
import android.util.Log;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ProgressBar;
import android.widget.Toast;

import com.kheckman.crochetlongform.core.Pictures;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

/**
 * Cuts the pictures out of a PDF and keeps them with a pattern. The website's code does the work, in a page that has
 * no access to the internet: every request is answered here. Any trouble only means that there are no pictures.
 */
public final class PicturesActivity extends Activity {
    private static final String FILE = "file";
    private static final String PATTERN = "pattern";
    /** True if the user asked for the pictures, and so wants to hear how it went. */
    private static final String ASKED = "asked";
    private static final String HOST = "pictures.invalid";

    private File file;
    private Album.Maker maker;
    private boolean broken;
    private WebView web;

    static Intent open(Context context, File file, String pattern, boolean asked) {
        return new Intent(context, PicturesActivity.class).putExtra(FILE, file.getPath()).putExtra(PATTERN, pattern).putExtra(ASKED, asked);
    }

    @Override
    @SuppressLint("SetJavaScriptEnabled")
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String path = getIntent().getStringExtra(FILE);
        String pattern = getIntent().getStringExtra(PATTERN);
        if (path == null || pattern == null || pattern.isEmpty()) {
            finish();
            return;
        }
        file = new File(path);
        setContentView(R.layout.activity_pictures);
        Screen.keepClearOfSystemBars(findViewById(R.id.root));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        findViewById(R.id.skip).setOnClickListener(view -> finish());
        maker = new Album.Maker(this, pattern, "pdf");
        web = findViewById(R.id.web);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        web.setWebViewClient(new Client());
        web.addJavascriptInterface(new Phone(), "Phone");
        web.loadUrl("https://" + HOST + "/pictures.html");
    }

    private boolean isAsked() {
        return getIntent().getBooleanExtra(ASKED, false);
    }

    /** Closes this screen, and says how it went if the user is waiting for that. */
    private void end(int message, Object... values) {
        if (isFinishing()) {
            return;
        }
        if (isAsked()) {
            Toast.makeText(this, getString(message, values), Toast.LENGTH_LONG).show();
        }
        finish();
    }

    /** What the page can ask of the app. Called on a background thread, one call at a time. */
    private final class Phone {
        @JavascriptInterface
        public String describe(String layout) throws JSONException {
            JSONArray out = new JSONArray();
            for (Pictures.Picture picture : Pictures.describe(layout)) {
                out.put(new JSONObject().put("label", picture.label).put("caption", picture.caption).put("near", picture.near));
            }
            return out.toString();
        }

        @JavascriptInterface
        public void progress(int now, int all) {
            runOnUiThread(() -> {
                ProgressBar bar = findViewById(R.id.bar);
                bar.setMax(all);
                bar.setProgress(now);
            });
        }

        @JavascriptInterface
        public void keep(String jpeg, String label, String caption, String near) {
            try {
                maker.add(Base64.decode(jpeg, Base64.DEFAULT), new Pictures.Picture(label, caption, near));
            } catch (IOException | JSONException | RuntimeException e) {
                Log.w("Crochet", "Could not keep a picture", e);
                broken = true;
            }
        }

        @JavascriptInterface
        public void done() {
            runOnUiThread(() -> {
                if (isFinishing()) {
                    return;
                }
                try {
                    if (broken) {
                        throw new IOException("Some pictures were not stored");
                    }
                    int count = maker.finish();
                    WebPictures.forget(PicturesActivity.this, getIntent().getStringExtra(PATTERN));
                    setResult(RESULT_OK);
                    if (count == 0) {
                        end(R.string.pictures_none);
                    } else {
                        end(R.string.pictures_added, count);
                    }
                } catch (IOException e) {
                    Log.w("Crochet", "Could not store the pictures", e);
                    end(R.string.pictures_failed);
                }
            });
        }

        @JavascriptInterface
        public void failed(String reason) {
            Log.w("Crochet", "Could not get the pictures: " + reason);
            runOnUiThread(() -> end(R.string.pictures_failed));
        }
    }

    private final class Client extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return true;
        }

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            String scheme = request.getUrl().getScheme();
            if ("blob".equals(scheme) || "data".equals(scheme)) {
                return null;
            }
            String path = request.getUrl().getPath();
            if (HOST.equals(request.getUrl().getHost()) && path != null) {
                try {
                    return PhotoActivity.answer(200, PhotoActivity.type(path),
                            path.equals("/pdf") ? new FileInputStream(file) : getAssets().open("photo" + path));
                } catch (IOException e) {
                    Log.w("Crochet", "Could not load " + path, e);
                }
            }
            return PhotoActivity.answer(404, "text/plain", new ByteArrayInputStream(new byte[0]));
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            // Out of memory, most likely.
            end(R.string.pictures_failed);
            return true;
        }
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            ((ViewGroup) web.getParent()).removeView(web);
            web.destroy();
            maker.cancel();
        }
        super.onDestroy();
    }
}
