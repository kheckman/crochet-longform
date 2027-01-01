package com.kheckman.crochetlongform;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;

import com.kheckman.crochetlongform.core.WebPage;

import org.json.JSONException;
import org.json.JSONTokener;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Shows a page that could not be read directly. It is read as soon as the pattern appears, and the
 * user can first accept cookies, sign in or pass a check, then ask for it to be read.
 */
public final class PageActivity extends Activity {
    static final String ADDRESS = "address";

    private static final int LOOK_EVERY = 2500;
    private static final int LOOKS = 5;
    private static final String READ_PAGE = "document.documentElement.outerHTML.slice(0, 12000000)";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private WebView web;
    private TextView status;
    private int looksLeft;
    private boolean reading;
    private boolean finished;

    @Override
    @SuppressLint("SetJavaScriptEnabled")
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_page);
        Screen.keepClearOfSystemBars(findViewById(R.id.root));
        status = findViewById(R.id.status);
        web = findViewById(R.id.web);
        findViewById(R.id.cancel).setOnClickListener(view -> finish());
        findViewById(R.id.read).setOnClickListener(view -> look(true));

        WebSettings settings = web.getSettings();
        // Pages that refuse a plain download usually build themselves with scripts.
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setGeolocationEnabled(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.setWebViewClient(new Client());

        String address = getIntent().getStringExtra(ADDRESS);
        if (savedInstanceState != null) {
            web.restoreState(savedInstanceState);
        }
        if (web.getUrl() == null && address != null) {
            web.loadUrl(PageFetcher.secure(address));
        }
    }

    private final class Client extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            // Stay on the web: no jumping to app stores or other apps.
            return !"https".equals(request.getUrl().getScheme());
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap icon) {
            main.removeCallbacksAndMessages(null);
            status.setText(R.string.page_loading);
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            looksLeft = LOOKS;
            schedule(500);
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            // The page crashed or used too much memory. Close this screen rather than the app.
            finish();
            return true;
        }
    }

    private void schedule(int delay) {
        main.removeCallbacksAndMessages(null);
        main.postDelayed(() -> look(false), delay);
    }

    /** Reads the page as it is now. {@code asked} is true when the user tapped the button. */
    private void look(boolean asked) {
        if (reading || finished) {
            return;
        }
        reading = true;
        status.setText(R.string.page_looking);
        web.evaluateJavascript(READ_PAGE, json -> {
            if (work.isShutdown()) {
                return;
            }
            work.execute(() -> {
                WebPage page = WebPage.read(unquote(json));
                main.post(() -> found(page, asked));
            });
        });
    }

    private static String unquote(String json) {
        try {
            Object value = new JSONTokener(json).nextValue();
            return value instanceof String ? (String) value : "";
        } catch (JSONException e) {
            return "";
        }
    }

    private void found(WebPage page, boolean asked) {
        reading = false;
        if (finished || isDestroyed()) {
            return;
        }
        if (page.hasPattern) {
            finished = true;
            Session session = Session.open(this, Session.start(page.text, ""));
            String shown = web.getUrl();
            WebPictures.start(this, session.id(), page, shown == null ? "" : shown);
            startActivity(new Intent(this, session.generated ? OutputActivity.class : ReviewActivity.class));
            finish();
            return;
        }
        looksLeft--;
        if (!asked && looksLeft > 0) {
            schedule(LOOK_EVERY);
        } else {
            status.setText(asked ? R.string.page_nothing : R.string.page_help);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        web.saveState(outState);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        finished = true;
        main.removeCallbacksAndMessages(null);
        work.shutdown();
        ((ViewGroup) web.getParent()).removeView(web);
        web.destroy();
        super.onDestroy();
    }
}
