package com.kheckman.crochetlongform;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * One file with every pattern and saved abbreviation. The website reads and writes the same format. The file can be
 * kept up to date wherever the user put it, such as Google Drive, through Android's own file access.
 */
final class Backup {
    static final String FILE_NAME = "crochet-longform-backup.json";
    private static final String FORMAT = "crochet-longform-backup";
    private static final int MOST = 60 * 1024 * 1024;
    private static final String FILE = "file";
    private static final String LAST = "last";
    private static final String FAILED = "failed";
    private static final String ASKED = "asked";
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();

    private Backup() {
    }

    private static SharedPreferences store(Context context) {
        return context.getSharedPreferences("backup", Context.MODE_PRIVATE);
    }

    // ---- The automatic copy --------------------------------------------------------

    static boolean isOn(Context context) {
        return store(context).contains(FILE);
    }

    /** When the automatic copy was last written, or 0. */
    static long last(Context context) {
        return store(context).getLong(LAST, 0);
    }

    static boolean hasFailed(Context context) {
        return isOn(context) && store(context).getBoolean(FAILED, false);
    }

    static boolean wasAsked(Context context) {
        return store(context).getBoolean(ASKED, false);
    }

    static void setAsked(Context context) {
        store(context).edit().putBoolean(ASKED, true).apply();
    }

    static void turnOn(Context context, Uri file) {
        store(context).edit().putString(FILE, file.toString()).putBoolean(ASKED, true).remove(LAST).remove(FAILED).apply();
    }

    static void turnOff(Context context) {
        store(context).edit().remove(FILE).remove(LAST).remove(FAILED).apply();
    }

    /**
     * Where the automatic copy is, such as "Google Drive: crochet-longform-backup.json", or empty if Android doesn't
     * say. Call from a background thread, because Drive may take a moment.
     */
    static String where(Context context) {
        String kept = store(context).getString(FILE, null);
        if (kept == null) {
            return "";
        }
        Uri file = Uri.parse(kept);
        String name = "";
        try (Cursor found = context.getContentResolver().query(file, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            name = found != null && found.moveToFirst() && found.getString(0) != null ? found.getString(0) : "";
        } catch (RuntimeException e) {
            Log.w("Crochet", "No name for the backup", e);
        }
        String from = String.valueOf(file.getAuthority());
        String place = from.startsWith("com.google.android.apps.docs") ? context.getString(R.string.place_drive)
                : from.startsWith("com.android.externalstorage") || from.startsWith("com.android.providers.downloads")
                ? context.getString(R.string.place_phone) : "";
        return place.isEmpty() || name.isEmpty() ? place + name : place + ": " + name;
    }

    /** Writes the automatic copy if anything has changed since the last one. */
    static void later(Context any) {
        Context context = any.getApplicationContext();
        if (isOn(context)) {
            WORK.execute(() -> {
                if (Session.newest(context) > last(context)) {
                    now(context);
                }
            });
        }
    }

    /** Writes the automatic copy. Call from a background thread. Returns false if that failed. */
    static synchronized boolean now(Context context) {
        String file = store(context).getString(FILE, null);
        if (file == null) {
            return false;
        }
        long time = System.currentTimeMillis();
        try {
            write(context, Uri.parse(file));
            store(context).edit().putLong(LAST, time).putBoolean(FAILED, false).apply();
            return true;
        } catch (IOException | JSONException | RuntimeException e) {
            // The file was moved or deleted, or its app was removed.
            Log.w("Crochet", "Could not write the backup", e);
            store(context).edit().putBoolean(FAILED, true).apply();
            return false;
        }
    }

    // ---- Writing and reading ---------------------------------------------------------

    static void write(Context context, Uri file) throws IOException, JSONException {
        JSONArray patterns = new JSONArray();
        for (Session session : Session.all(context)) {
            patterns.put(session.toJson());
        }
        byte[] data = new JSONObject().put("format", FORMAT).put("version", 1).put("patterns", patterns)
                .put("saved", SavedGlossary.toJson(context)).toString().getBytes(StandardCharsets.UTF_8);
        try (OutputStream out = open(context, file)) {
            out.write(data);
        }
    }

    private static OutputStream open(Context context, Uri file) throws IOException {
        OutputStream out;
        try {
            out = context.getContentResolver().openOutputStream(file, "wt");
        } catch (FileNotFoundException | IllegalArgumentException | UnsupportedOperationException e) {
            // Some apps only know the longer way to ask for an emptied file.
            out = context.getContentResolver().openOutputStream(file, "rwt");
        }
        if (out == null) {
            throw new IOException("Cannot open " + file);
        }
        return out;
    }

    /**
     * Adds the patterns from a file. Where both have a pattern, the one used last is kept. Returns how many came
     * from the file. Throws JSONException if it is not a backup.
     */
    static int restore(Context context, Uri file) throws IOException, JSONException {
        Object read = new JSONTokener(text(context, file)).nextValue();
        if (!(read instanceof JSONObject) || !FORMAT.equals(((JSONObject) read).optString("format"))) {
            throw new JSONException("Not a backup");
        }
        JSONObject backup = (JSONObject) read;
        JSONArray patterns = backup.getJSONArray("patterns");
        List<Session> here = Session.all(context);
        int added = 0;
        for (int i = 0; i < patterns.length(); i++) {
            Session session = Session.from(patterns.optJSONObject(i));
            if (session == null) {
                continue;
            }
            Session same = null;
            for (Session other : here) {
                same = other.isSame(session) ? other : same;
            }
            if (same == null || session.updated > same.updated) {
                if (same != null) {
                    session.replace(same);
                }
                session.write(context);
                added++;
            }
        }
        SavedGlossary.add(context, backup.optJSONObject("saved"));
        return added;
    }

    private static String text(Context context, Uri file) throws IOException {
        try (InputStream in = context.getContentResolver().openInputStream(file)) {
            if (in == null) {
                throw new IOException("Cannot open " + file);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[65536];
            for (int n = in.read(buffer); n >= 0; n = in.read(buffer)) {
                out.write(buffer, 0, n);
                if (out.size() > MOST) {
                    throw new IOException("Too large to be a backup");
                }
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
