package com.kheckman.crochetlongform;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.kheckman.crochetlongform.core.Pictures;
import com.kheckman.crochetlongform.core.WebPage;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Downloads the pictures of a pattern from a web page, in the background. What to get is written down first, so that
 * it is tried again the next time the pattern is opened if the app is closed or the phone is offline.
 */
final class WebPictures {
    private static final int MAX_FILE = 12 * 1024 * 1024;
    private static final int SIDE = 900;
    private static final int SMALL = 100;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();

    /** The screen to tell when pictures have arrived, with the pattern it shows. Main thread only. */
    private static String watched = "";
    private static Runnable watcher;
    /** The pattern being worked on. Main thread only. */
    private static String busy = "";

    private WebPictures() {
    }

    static void watch(String pattern, Runnable then) {
        watched = pattern;
        watcher = then;
    }

    static void unwatch(Runnable then) {
        if (watcher == then) {
            watcher = null;
        }
    }

    private static File list(Context context, String pattern) {
        return new File(new File(context.getNoBackupFilesDir(), "pictures-to-get"), pattern + ".json");
    }

    static void forget(Context context, String pattern) {
        list(context, pattern).delete();
    }

    /** Writes down the pictures of a page and starts on them. Does nothing if the pattern has pictures already. */
    static void start(Context context, String pattern, WebPage page, String address) {
        if (page.pictures.isEmpty() || Album.exists(context, pattern)) {
            return;
        }
        JSONArray wanted = new JSONArray();
        for (int i = 0; i < page.pictures.size(); i++) {
            Pictures.Picture picture = page.pictures.get(i);
            try {
                URL url = new URL(new URL(page.address.isEmpty() ? address : page.address), page.addresses.get(i));
                wanted.put(new JSONObject().put("url", PageFetcher.secure(url.toString())).put("label", picture.label)
                        .put("caption", picture.caption).put("near", picture.near));
            } catch (IOException | JSONException e) {
                Log.w("Crochet", "Left out a picture", e);
            }
        }
        File file = list(context, pattern);
        File folder = file.getParentFile();
        if (folder == null || !folder.isDirectory() && !folder.mkdirs()) {
            return;
        }
        try {
            Files.write(file.toPath(), wanted.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            Log.w("Crochet", "Could not note the pictures", e);
            return;
        }
        resume(context, pattern);
    }

    /** Gets any pictures that are still wanted for a pattern. Call on the main thread. */
    static void resume(Context context, String pattern) {
        Context app = context.getApplicationContext();
        if (pattern.isEmpty() || busy.equals(pattern) || !list(app, pattern).exists()) {
            return;
        }
        busy = pattern;
        WORK.execute(() -> {
            boolean arrived = false;
            try {
                arrived = get(app, pattern);
            } catch (IOException | JSONException | RuntimeException e) {
                Log.w("Crochet", "Could not get the pictures", e);
            }
            boolean show = arrived;
            new Handler(Looper.getMainLooper()).post(() -> {
                busy = busy.equals(pattern) ? "" : busy;
                if (show && watcher != null && watched.equals(pattern)) {
                    watcher.run();
                }
            });
        });
    }

    private static boolean get(Context context, String pattern) throws IOException, JSONException {
        File file = list(context, pattern);
        JSONArray wanted = new JSONArray(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        Album.Maker maker = new Album.Maker(context, pattern, "web");
        int kept = 0;
        boolean reached = false;
        for (int i = 0; i < wanted.length(); i++) {
            JSONObject picture = wanted.getJSONObject(i);
            try {
                byte[] jpeg = shrink(download(context, picture.getString("url")));
                reached = true;
                if (jpeg != null) {
                    maker.add(jpeg, new Pictures.Picture(picture.optString("label"), picture.optString("caption"), picture.optString("near")));
                    kept++;
                }
            } catch (PageFetcher.RefusedException e) {
                // The site is there, but does not give this one.
                reached = true;
            } catch (IOException e) {
                Log.w("Crochet", "Could not get a picture", e);
            }
        }
        // The pattern may have been deleted, or given pictures from a PDF, in the meantime.
        if (!reached || !file.exists()) {
            maker.cancel();
            return false;
        }
        if (kept > 0 && !Album.exists(context, pattern)) {
            maker.finish();
        } else {
            maker.cancel();
            kept = 0;
        }
        file.delete();
        return kept > 0;
    }

    private static byte[] download(Context context, String address) throws IOException {
        HttpURLConnection connection = PageFetcher.open(context, address);
        try (InputStream in = connection.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
                if (out.size() > MAX_FILE) {
                    return new byte[0];
                }
            }
            return out.toByteArray();
        } finally {
            connection.disconnect();
        }
    }

    /** A JPEG of a sensible size, or null if this is not a picture worth keeping. */
    private static byte[] shrink(byte[] file) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(file, 0, file.length, options);
        int longest = Math.max(options.outWidth, options.outHeight);
        if (Math.min(options.outWidth, options.outHeight) < SMALL) {
            return null;
        }
        options.inSampleSize = 1;
        while (longest / (options.inSampleSize * 2) >= SIDE) {
            options.inSampleSize *= 2;
        }
        options.inJustDecodeBounds = false;
        Bitmap large = BitmapFactory.decodeByteArray(file, 0, file.length, options);
        if (large == null) {
            return null;
        }
        float scale = Math.min(1f, (float) SIDE / Math.max(large.getWidth(), large.getHeight()));
        // On white, because a JPEG has no see-through parts.
        Bitmap small = Bitmap.createBitmap(Math.max(1, Math.round(large.getWidth() * scale)),
                Math.max(1, Math.round(large.getHeight() * scale)), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(small);
        canvas.drawColor(Color.WHITE);
        canvas.scale(scale, scale);
        canvas.drawBitmap(large, 0, 0, new Paint(Paint.FILTER_BITMAP_FLAG));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        small.compress(Bitmap.CompressFormat.JPEG, 85, out);
        large.recycle();
        small.recycle();
        return out.toByteArray();
    }
}
