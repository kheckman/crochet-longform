package com.kheckman.crochetlongform;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;

import com.kheckman.crochetlongform.core.Pictures;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * The pictures of one pattern. They are kept apart from the pattern's own file and out of Android's backup, which
 * stops working for the whole app if there is too much to copy.
 */
final class Album {
    private static final String FOLDER = "pictures";
    private static final String LIST = "list.json";

    final List<Pictures.Picture> pictures = new ArrayList<>();
    private final File folder;
    private final Bitmap[] small;

    private Album(File folder, List<Pictures.Picture> pictures) {
        this.folder = folder;
        this.pictures.addAll(pictures);
        small = new Bitmap[pictures.size()];
    }

    private static File folder(Context context, String id) {
        return new File(new File(context.getNoBackupFilesDir(), FOLDER), id);
    }

    /** The pattern's pictures. Empty if it has none. */
    static Album load(Context context, String id) {
        File folder = folder(context, id);
        List<Pictures.Picture> pictures = new ArrayList<>();
        File list = new File(folder, LIST);
        if (!id.isEmpty() && list.exists()) {
            try {
                JSONArray json = new JSONArray(new String(Files.readAllBytes(list.toPath()), StandardCharsets.UTF_8));
                for (int i = 0; i < json.length(); i++) {
                    JSONObject picture = json.getJSONObject(i);
                    pictures.add(new Pictures.Picture(picture.optString("label"), picture.optString("caption"), picture.optString("near")));
                }
            } catch (IOException | JSONException e) {
                Log.w("Crochet", "Could not read the pictures", e);
                pictures.clear();
            }
        }
        return new Album(folder, pictures);
    }

    /** True once a PDF has been searched, even if it held no pictures. */
    static boolean exists(Context context, String id) {
        return new File(folder(context, id), LIST).exists();
    }

    static void delete(Context context, String id) {
        if (!id.isEmpty()) {
            empty(folder(context, id));
        }
    }

    private static void empty(File folder) {
        File[] files = folder.listFiles();
        for (File file : files == null ? new File[0] : files) {
            file.delete();
        }
        folder.delete();
    }

    /** The picture at about {@code height} pixels, or null if its file is gone. */
    Bitmap small(int index, int height) {
        if (small[index] == null) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            String path = path(index);
            BitmapFactory.decodeFile(path, options);
            options.inSampleSize = 1;
            while (options.outHeight / (options.inSampleSize * 2) >= height) {
                options.inSampleSize *= 2;
            }
            options.inJustDecodeBounds = false;
            small[index] = BitmapFactory.decodeFile(path, options);
        }
        return small[index];
    }

    Bitmap large(int index) {
        return BitmapFactory.decodeFile(path(index));
    }

    private String path(int index) {
        return new File(folder, index + ".jpg").getPath();
    }

    /** Collects new pictures, and replaces the old ones only once all of them are there. */
    static final class Maker {
        private final File target;
        private final File draft;
        private final JSONArray list = new JSONArray();

        Maker(Context context, String id, String source) {
            target = folder(context, id);
            draft = new File(target.getPath() + "-" + source);
            empty(draft);
            draft.mkdirs();
        }

        void add(byte[] jpeg, Pictures.Picture picture) throws IOException, JSONException {
            try (FileOutputStream out = new FileOutputStream(new File(draft, list.length() + ".jpg"))) {
                out.write(jpeg);
            }
            list.put(new JSONObject().put("label", picture.label).put("caption", picture.caption).put("near", picture.near));
        }

        int finish() throws IOException {
            Files.write(new File(draft, LIST).toPath(), list.toString().getBytes(StandardCharsets.UTF_8));
            empty(target);
            if (!draft.renameTo(target)) {
                throw new IOException("Could not store the pictures");
            }
            return list.length();
        }

        void cancel() {
            empty(draft);
        }
    }
}
