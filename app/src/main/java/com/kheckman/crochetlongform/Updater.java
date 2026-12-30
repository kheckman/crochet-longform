package com.kheckman.crochetlongform;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;

import com.kheckman.crochetlongform.core.ReleaseTag;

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
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Finds, downloads and installs new versions from GitHub Releases. Call from a background thread.
 * Android itself refuses an update that is not signed with the same key as the installed app.
 */
final class Updater {
    private static final String REPO = "kheckman/crochet-longform";
    private static final String LATEST = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final String DOWNLOADS = "https://github.com/" + REPO + "/releases/download/";
    private static final int MAX_TEXT = 1024 * 1024;
    private static final long MAX_APK = 200L * 1024 * 1024;

    static final class Release {
        final int code;
        final String name;
        final String notes;
        private final String apk;
        private final String checksum;

        private Release(int code, String name, String notes, String apk, String checksum) {
            this.code = code;
            this.name = name;
            this.notes = notes;
            this.apk = apk;
            this.checksum = checksum;
        }
    }

    interface Progress {
        void percent(int done);
    }

    private Updater() {
    }

    static Release latest() throws IOException {
        try {
            JSONObject json = new JSONObject(text(LATEST));
            String tag = json.getString("tag_name");
            String apk = null;
            String checksum = null;
            JSONArray assets = json.getJSONArray("assets");
            for (int i = 0; i < assets.length(); i++) {
                String url = assets.getJSONObject(i).getString("browser_download_url");
                if (url.startsWith(DOWNLOADS) && url.endsWith(".apk")) {
                    apk = url;
                } else if (url.startsWith(DOWNLOADS) && url.endsWith(".apk.sha256")) {
                    checksum = url;
                }
            }
            int code = ReleaseTag.versionCode(tag);
            if (code < 0 || apk == null || checksum == null) {
                throw new IOException("Release " + tag + " is incomplete");
            }
            String notes = json.isNull("body") ? "" : json.optString("body").trim();
            return new Release(code, ReleaseTag.versionName(tag), notes, apk, checksum);
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    /** Downloads and checks the update, then hands it to Android, which asks the user to confirm. */
    static void install(Context context, Release release, Progress progress) throws IOException {
        String expected = ReleaseTag.checksum(text(release.checksum));
        if (expected == null) {
            throw new IOException("Bad checksum file");
        }
        File apk = new File(context.getCacheDir(), "update.apk");
        try {
            String actual = download(release.apk, apk, progress);
            if (!expected.equals(actual)) {
                throw new IOException("Checksum does not match");
            }
            hand(context, apk);
        } finally {
            apk.delete();
        }
    }

    private static void hand(Context context, File apk) throws IOException {
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(context.getPackageName());
        params.setSize(apk.length());
        int id = installer.createSession(params);
        boolean committed = false;
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(apk);
                    OutputStream out = session.openWrite("app.apk", 0, apk.length())) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
                session.fsync(out);
            }
            // Android adds the result to this intent, so it has to be mutable. It names its receiver.
            int flags = PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent result = PendingIntent.getBroadcast(context, id,
                    new Intent(context, InstallReceiver.class), flags);
            session.commit(result.getIntentSender());
            committed = true;
        } finally {
            if (!committed) {
                installer.abandonSession(id);
            }
        }
    }

    // ---- Network ---------------------------------------------------------------

    private static HttpURLConnection open(String address) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        connection.setUseCaches(false);
        connection.setRequestProperty("User-Agent", "CrochetLongform");
        int status = connection.getResponseCode();
        if (status != HttpURLConnection.HTTP_OK) {
            connection.disconnect();
            throw new IOException("HTTP " + status + " from " + address);
        }
        return connection;
    }

    private static String text(String address) throws IOException {
        HttpURLConnection connection = open(address);
        try (InputStream in = connection.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
                if (out.size() > MAX_TEXT) {
                    throw new IOException("Reply too large");
                }
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            connection.disconnect();
        }
    }

    /** Saves the file and returns its SHA-256. */
    private static String download(String address, File target, Progress progress) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        HttpURLConnection connection = open(address);
        try (InputStream in = connection.getInputStream(); OutputStream out = new FileOutputStream(target)) {
            long size = connection.getContentLengthLong();
            long total = 0;
            int shown = -1;
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > MAX_APK) {
                    throw new IOException("Update too large");
                }
                out.write(buffer, 0, read);
                digest.update(buffer, 0, read);
                int percent = size > 0 ? (int) (total * 100 / size) : 0;
                if (percent != shown) {
                    shown = percent;
                    progress.percent(percent);
                }
            }
        } finally {
            connection.disconnect();
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) {
            hex.append(Character.forDigit(b >> 4 & 15, 16)).append(Character.forDigit(b & 15, 16));
        }
        return hex.toString();
    }
}
