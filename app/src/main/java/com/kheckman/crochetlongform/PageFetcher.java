package com.kheckman.crochetlongform;

import android.content.Context;
import android.webkit.WebSettings;

import com.kheckman.crochetlongform.core.WebPage;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Downloads a web page. Call from a background thread. */
final class PageFetcher {
    private static final int MAX_PAGE = 12 * 1024 * 1024;
    private static final int MAX_REDIRECTS = 6;

    /** The site answered, but not with a page this app can read. */
    static final class NotAPageException extends IOException {
        private static final long serialVersionUID = 1L;
        final boolean pdf;

        NotAPageException(boolean pdf) {
            super(pdf ? "PDF" : "Not a web page");
            this.pdf = pdf;
        }
    }

    /** The site refused a plain download. A real browser may still be let in. */
    static final class RefusedException extends IOException {
        private static final long serialVersionUID = 1L;

        RefusedException(int status) {
            super("HTTP " + status);
        }
    }

    private PageFetcher() {
    }

    /** Plain http is not allowed on Android 9 and later, and nearly every site has https. */
    static String secure(String address) {
        return address.regionMatches(true, 0, "http://", 0, 7) ? "https://" + address.substring(7) : address;
    }

    static WebPage fetch(Context context, String address) throws IOException {
        HttpURLConnection connection = open(context, address);
        try {
            String type = connection.getContentType();
            String kind = type == null ? "" : type.toLowerCase();
            if (!kind.isEmpty() && !kind.contains("html") && !kind.startsWith("text/")) {
                throw new NotAPageException(kind.contains("pdf"));
            }
            return WebPage.read(WebPage.decode(read(connection), type));
        } finally {
            connection.disconnect();
        }
    }

    /** Opens the address, following redirects. The caller has to disconnect. */
    static HttpURLConnection open(Context context, String address) throws IOException {
        URL url = new URL(secure(address));
        String agent = WebSettings.getDefaultUserAgent(context);
        for (int i = 0; i < MAX_REDIRECTS; i++) {
            if (!"https".equals(url.getProtocol())) {
                throw new NotAPageException(false);
            }
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            boolean ready = false;
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(30000);
                connection.setRequestProperty("User-Agent", agent);
                connection.setRequestProperty("Accept", "text/html,application/xhtml+xml;q=0.9,application/pdf;q=0.8,*/*;q=0.5");
                connection.setRequestProperty("Accept-Language", "en-US,en;q=0.8");
                int status = connection.getResponseCode();
                String next = connection.getHeaderField("Location");
                if (status >= 300 && status < 400 && next != null) {
                    url = new URL(secure(new URL(url, next).toString()));
                    continue;
                }
                if (status != HttpURLConnection.HTTP_OK) {
                    throw new RefusedException(status);
                }
                ready = true;
                return connection;
            } finally {
                if (!ready) {
                    connection.disconnect();
                }
            }
        }
        throw new RefusedException(310);
    }

    private static byte[] read(HttpURLConnection connection) throws IOException {
        try (InputStream in = connection.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
                if (out.size() > MAX_PAGE) {
                    throw new NotAPageException(false);
                }
            }
            return out.toByteArray();
        }
    }
}
