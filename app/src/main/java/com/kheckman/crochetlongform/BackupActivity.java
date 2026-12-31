package com.kheckman.crochetlongform;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import org.json.JSONException;

import java.io.IOException;

/** Keeping a copy of every pattern, and bringing one back. */
public final class BackupActivity extends Activity {
    /** Opens the file picker for the automatic copy at once. */
    static final String CHOOSE = "choose";
    private static final int KEEP = 1;
    private static final int SAVE = 2;
    private static final int RESTORE = 3;

    private TextView state;
    private TextView result;
    private Button keep;
    private Button now;
    private Button stop;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_backup);
        Screen.keepClearOfSystemBars(findViewById(R.id.root));
        state = findViewById(R.id.state);
        result = findViewById(R.id.result);
        keep = findViewById(R.id.keep);
        now = findViewById(R.id.now);
        stop = findViewById(R.id.stop);
        keep.setOnClickListener(view -> create(KEEP));
        now.setOnClickListener(view -> work(R.string.backup_working, () -> getString(
                Backup.now(this) ? R.string.backup_done : R.string.backup_failed)));
        stop.setOnClickListener(view -> {
            Backup.turnOff(this);
            result.setText(R.string.backup_stopped);
            show();
        });
        findViewById(R.id.save).setOnClickListener(view -> create(SAVE));
        findViewById(R.id.restore).setOnClickListener(view -> pick(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), RESTORE));
        findViewById(R.id.back).setOnClickListener(view -> finish());
        show();
        if (savedInstanceState == null && getIntent().getBooleanExtra(CHOOSE, false)) {
            create(KEEP);
        }
    }

    private void show() {
        boolean on = Backup.isOn(this);
        long last = Backup.last(this);
        state.setText(!on ? getString(R.string.backup_off) : Backup.hasFailed(this) ? getString(R.string.backup_failed)
                : last == 0 ? getString(R.string.backup_on) : getString(R.string.backup_on_since,
                DateUtils.getRelativeTimeSpanString(last, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)));
        keep.setText(on ? R.string.backup_move : R.string.backup_keep);
        now.setVisibility(on ? View.VISIBLE : View.GONE);
        stop.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private void create(int request) {
        pick(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE, Backup.FILE_NAME), request);
    }

    private void pick(Intent intent, int request) {
        try {
            startActivityForResult(intent, request);
        } catch (ActivityNotFoundException e) {
            result.setText(R.string.no_picker);
        }
    }

    @Override
    protected void onActivityResult(int request, int code, Intent data) {
        super.onActivityResult(request, code, data);
        Uri file = data == null ? null : data.getData();
        if (code != RESULT_OK || file == null) {
            return;
        }
        Context app = getApplicationContext();
        if (request == KEEP) {
            try {
                getContentResolver().takePersistableUriPermission(file,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (SecurityException e) {
                // That place only allows a single save.
                Log.w("Crochet", "No lasting access", e);
                saveOnce(app, file, R.string.backup_once_only);
                return;
            }
            Backup.turnOn(this, file);
            work(R.string.backup_working, () -> getString(Backup.now(app) ? R.string.backup_done : R.string.backup_failed));
        } else if (request == SAVE) {
            saveOnce(app, file, R.string.backup_done);
        } else {
            work(R.string.restore_working, () -> {
                try {
                    int added = Backup.restore(app, file);
                    return added == 0 ? getString(R.string.restore_nothing)
                            : getResources().getQuantityString(R.plurals.restored, added, added);
                } catch (JSONException e) {
                    return getString(R.string.restore_not_backup);
                } catch (IOException | RuntimeException e) {
                    Log.w("Crochet", "Could not restore", e);
                    return getString(R.string.read_failed);
                }
            });
        }
    }

    private void saveOnce(Context app, Uri file, int done) {
        work(R.string.backup_working, () -> {
            try {
                Backup.write(app, file);
                return getString(done);
            } catch (IOException | JSONException | RuntimeException e) {
                Log.w("Crochet", "Could not save the backup", e);
                return getString(R.string.backup_failed);
            }
        });
    }

    private interface Task {
        String run();
    }

    private void work(int message, Task task) {
        result.setText(message);
        new Thread(() -> {
            String text = task.run();
            runOnUiThread(() -> {
                result.setText(text);
                show();
            });
        }).start();
    }
}
