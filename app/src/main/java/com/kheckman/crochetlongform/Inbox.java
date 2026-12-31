package com.kheckman.crochetlongform;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import com.kheckman.crochetlongform.core.FileKind;
import com.kheckman.crochetlongform.core.SharedText;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Keeps a private copy of the latest received item. Access to shared files ends when the
 * activity goes away, so they are copied straight away. Call from a background thread.
 */
final class Inbox {
    private static final long MAX_FILE = 100L * 1024 * 1024;
    private static final int MAX_TEXT = 2 * 1024 * 1024;
    private static final int MAX_IMAGES = 30;

    /** Nothing usable was received. */
    static final class UnusableException extends Exception {
        private static final long serialVersionUID = 1L;
    }

    private final Context context;
    private final ContentResolver resolver;
    private final File current;
    private final File incoming;

    Inbox(Context context) {
        this.context = context.getApplicationContext();
        resolver = context.getContentResolver();
        File base = context.getNoBackupFilesDir();
        current = new File(base, "inbox");
        incoming = new File(base, "inbox-new");
    }

    Received receive(IncomingShare share) throws IOException, UnusableException {
        return share.files.isEmpty() ? receiveText(share.text) : receiveFiles(share.files);
    }

    Received receiveText(String text) throws IOException, UnusableException {
        if (text == null || text.trim().isEmpty()) {
            throw new UnusableException();
        }
        startIncoming();
        return save(fromText(text, 0));
    }

    Received receivePhotos(List<Uri> photos) throws IOException, UnusableException {
        return receiveFiles(photos);
    }

    /** Saves a PDF that a link leads to. */
    Received receivePdf(String address) throws IOException, UnusableException {
        startIncoming();
        File copy = new File(incoming, "item-0");
        HttpURLConnection connection = PageFetcher.open(context, address);
        try (InputStream in = connection.getInputStream()) {
            copy(in, copy);
        } finally {
            connection.disconnect();
        }
        if (kindOf(copy) != FileKind.PDF) {
            delete(incoming);
            throw new UnusableException();
        }
        String name = Uri.parse(address).getLastPathSegment();
        return save(new Received(Received.Type.PDF, "", name == null ? "" : name, Collections.singletonList(copy), 0));
    }

    private static Received fromText(String text, int skipped) {
        String link = SharedText.asLink(text);
        return link != null
                ? new Received(Received.Type.LINK, link, "", Collections.<File>emptyList(), skipped)
                : new Received(Received.Type.TEXT, text, "", Collections.<File>emptyList(), skipped);
    }

    private Received receiveFiles(List<Uri> uris) throws IOException, UnusableException {
        startIncoming();
        List<File> images = new ArrayList<>();
        File pdf = null;
        String pdfName = "";
        String text = null;
        int skipped = 0;
        for (int i = 0; i < uris.size(); i++) {
            Uri uri = uris.get(i);
            if (i >= MAX_IMAGES) {
                skipped += uris.size() - i;
                break;
            }
            File copy = new File(incoming, "item-" + i);
            FileKind kind;
            try {
                copy(uri, copy);
                kind = kindOf(copy);
            } catch (IOException | RuntimeException e) {
                // The sharing app's provider can fail in any way it likes.
                delete(copy);
                skipped++;
                continue;
            }
            if (kind == FileKind.IMAGE) {
                images.add(copy);
            } else if (kind == FileKind.PDF && pdf == null) {
                pdf = copy;
                pdfName = nameOf(uri);
            } else if (kind == FileKind.OTHER && text == null && isText(uri) && copy.length() <= MAX_TEXT) {
                text = readText(copy);
                delete(copy);
            } else {
                delete(copy);
                skipped++;
            }
        }
        if (pdf != null) {
            return save(new Received(Received.Type.PDF, "", pdfName,
                    Collections.singletonList(pdf), skipped + images.size() + (text == null ? 0 : 1)));
        }
        if (!images.isEmpty()) {
            return save(new Received(Received.Type.IMAGES, "", "", images, skipped + (text == null ? 0 : 1)));
        }
        if (text != null && !text.trim().isEmpty()) {
            return save(fromText(text, skipped));
        }
        delete(incoming);
        throw new UnusableException();
    }

    /** The last received item, or null. */
    Received load() {
        try {
            JSONObject json = new JSONObject(readText(new File(current, "item.json")));
            List<File> files = new ArrayList<>();
            JSONArray names = json.getJSONArray("files");
            for (int i = 0; i < names.length(); i++) {
                files.add(new File(current, names.getString(i)));
            }
            return new Received(Received.Type.valueOf(json.getString("type")),
                    json.getString("text"), json.getString("name"), files, json.getInt("skipped"));
        } catch (IOException | JSONException | IllegalArgumentException e) {
            return null;
        }
    }

    void clear() {
        delete(current);
    }

    private void startIncoming() throws IOException {
        delete(incoming);
        if (!incoming.mkdirs()) {
            throw new IOException("Cannot create " + incoming);
        }
    }

    /** Replaces the old item only once the new one is complete. */
    private Received save(Received item) throws IOException {
        try {
            JSONArray files = new JSONArray();
            for (File file : item.files) {
                files.put(file.getName());
            }
            JSONObject json = new JSONObject()
                    .put("type", item.type.name())
                    .put("text", item.text)
                    .put("name", item.name)
                    .put("files", files)
                    .put("skipped", item.skipped);
            try (OutputStream out = new FileOutputStream(new File(incoming, "item.json"))) {
                out.write(json.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (JSONException e) {
            throw new IOException(e);
        }
        delete(current);
        if (!incoming.renameTo(current)) {
            throw new IOException("Cannot save the received item");
        }
        Received saved = load();
        if (saved == null) {
            throw new IOException("Cannot read back the received item");
        }
        return saved;
    }

    private void copy(Uri uri, File target) throws IOException {
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) {
                throw new IOException("No data");
            }
            copy(in, target);
        }
    }

    private static void copy(InputStream in, File target) throws IOException {
        try (OutputStream out = new FileOutputStream(target)) {
            byte[] buffer = new byte[64 * 1024];
            long total = 0;
            int read;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > MAX_FILE) {
                    throw new IOException("File too large");
                }
                out.write(buffer, 0, read);
            }
        }
    }

    private static FileKind kindOf(File file) throws IOException {
        byte[] head = new byte[FileKind.HEAD_BYTES];
        int length = 0;
        try (InputStream in = new FileInputStream(file)) {
            int read;
            while (length < head.length && (read = in.read(head, length, head.length - length)) != -1) {
                length += read;
            }
        }
        return FileKind.detect(head, length);
    }

    private boolean isText(Uri uri) {
        try {
            String type = resolver.getType(uri);
            return type != null && type.startsWith("text/");
        } catch (RuntimeException e) {
            return false;
        }
    }

    private String nameOf(Uri uri) {
        String[] columns = {OpenableColumns.DISPLAY_NAME};
        try (Cursor cursor = resolver.query(uri, columns, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && cursor.getString(0) != null) {
                return cursor.getString(0);
            }
        } catch (RuntimeException e) {
            // The name is only for display.
        }
        return "";
    }

    private static String readText(File file) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[16 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                bytes.write(buffer, 0, read);
            }
        }
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void delete(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                delete(child);
            }
        }
        file.delete();
    }
}
