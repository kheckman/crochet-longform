package com.kheckman.crochetlongform;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.ArrayList;
import java.util.List;

/** Lets the phone's camera app put a photo straight into this app, so it never reaches the gallery. */
public final class CameraFiles extends ContentProvider {
    private static File file(Context context, int number) {
        return new File(new File(context.getCacheDir(), "camera"), number + ".jpg");
    }

    /** Removes earlier photos. */
    static void clear(Context context) {
        for (int i = 0; file(context, i).exists(); i++) {
            file(context, i).delete();
        }
    }

    /** Where the next photo goes. */
    static Uri next(Context context) {
        File file = file(context, taken(context).size());
        file.getParentFile().mkdirs();
        file.delete();
        return address(context, Integer.parseInt(file.getName().replace(".jpg", "")));
    }

    /** The photos taken so far. */
    static List<Uri> taken(Context context) {
        List<Uri> photos = new ArrayList<>();
        for (int i = 0; file(context, i).length() > 0; i++) {
            photos.add(address(context, i));
        }
        return photos;
    }

    private static Uri address(Context context, int number) {
        // The build script gives each app id its own address.
        return new Uri.Builder().scheme("content").authority(context.getPackageName() + ".camera").appendPath(String.valueOf(number)).build();
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        String number = uri.getLastPathSegment();
        if (number == null || !number.matches("\\d{1,3}")) {
            throw new FileNotFoundException(String.valueOf(uri));
        }
        return ParcelFileDescriptor.open(file(getContext(), Integer.parseInt(number)), ParcelFileDescriptor.parseMode(mode));
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        return "image/jpeg";
    }

    @Override
    public Cursor query(Uri uri, String[] columns, String selection, String[] arguments, String order) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] arguments) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] arguments) {
        return 0;
    }
}
