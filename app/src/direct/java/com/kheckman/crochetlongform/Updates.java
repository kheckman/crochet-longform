package com.kheckman.crochetlongform;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.widget.TextView;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The version label of the build that is downloaded directly. Tapping it checks for an update. */
final class Updates {
    private static final int ALLOW_INSTALLS = 2;
    private static final int MAX_NOTES = 600;
    /** Updates run apart from other work, so a slow download never holds up a pattern. */
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private interface Work {
        void run() throws IOException;
    }

    private final Activity activity;
    private final TextView label;
    /** The update waiting for permission to install, or null. */
    private Updater.Release waiting;
    private boolean updating;

    Updates(Activity activity, TextView label) {
        this.activity = activity;
        this.label = label;
        label.setText(activity.getString(R.string.version_check, AppVersion.label(activity)));
        label.setOnClickListener(view -> check());
    }

    /** Returns true if the result was for this class. */
    boolean onResult(int requestCode) {
        if (requestCode != ALLOW_INSTALLS) {
            return false;
        }
        if (waiting != null) {
            if (activity.getPackageManager().canRequestPackageInstalls()) {
                install(waiting);
            } else {
                status(activity.getString(R.string.update_available, waiting.name));
            }
        }
        return true;
    }

    private void status(String status) {
        label.setText(activity.getString(R.string.version_status, AppVersion.label(activity), status));
    }

    /** Runs work in the background, with {@code problem} shown if it fails. */
    private void start(int problem, Work work) {
        updating = true;
        WORK.execute(() -> {
            try {
                work.run();
            } catch (IOException | RuntimeException e) {
                Log.w("Crochet", "Update problem", e);
                onScreen(() -> {
                    updating = false;
                    status(activity.getString(problem));
                });
            }
        });
    }

    private void onScreen(Runnable action) {
        MAIN.post(() -> {
            if (!activity.isDestroyed()) {
                action.run();
            }
        });
    }

    private void check() {
        if (updating) {
            return;
        }
        if (activity.getPackageName().endsWith(".debug")) {
            status(activity.getString(R.string.update_debug));
            return;
        }
        status(activity.getString(R.string.update_checking));
        start(R.string.update_offline, () -> {
            Updater.Release latest = Updater.latest();
            onScreen(() -> {
                updating = false;
                if (latest.code > AppVersion.code(activity)) {
                    offer(latest);
                } else {
                    status(activity.getString(R.string.update_none));
                }
            });
        });
    }

    private void offer(Updater.Release release) {
        String title = activity.getString(R.string.update_available, release.name);
        status(title);
        String notes = release.notes.length() <= MAX_NOTES
                ? release.notes : release.notes.substring(0, MAX_NOTES) + "\u2026";
        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setMessage(notes)
                .setPositiveButton(R.string.update_now, (dialog, which) -> install(release))
                .setNegativeButton(R.string.update_later, null)
                .show();
    }

    private void install(Updater.Release release) {
        if (updating) {
            return;
        }
        if (!activity.getPackageManager().canRequestPackageInstalls()) {
            waiting = release;
            new AlertDialog.Builder(activity)
                    .setMessage(R.string.update_permission)
                    .setPositiveButton(R.string.open_settings, (dialog, which) -> activity.startActivityForResult(
                            new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + activity.getPackageName())), ALLOW_INSTALLS))
                    .setNegativeButton(R.string.update_later, null)
                    .show();
            return;
        }
        waiting = null;
        Context app = activity.getApplicationContext();
        status(activity.getString(R.string.update_downloading, 0));
        start(R.string.update_failed, () -> {
            Updater.install(app, release, percent ->
                    onScreen(() -> status(activity.getString(R.string.update_downloading, percent))));
            onScreen(() -> {
                updating = false;
                status(activity.getString(R.string.update_confirm));
            });
        });
    }
}
