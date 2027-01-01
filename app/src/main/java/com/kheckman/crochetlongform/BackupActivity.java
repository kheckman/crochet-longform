package com.kheckman.crochetlongform;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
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
    private TextView heading;
    private Button main;
    private LinearLayout links;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_backup);
        Screen.keepClearOfSystemBars(findViewById(R.id.root));
        state = findViewById(R.id.state);
        result = findViewById(R.id.result);
        heading = findViewById(R.id.heading);
        main = findViewById(R.id.main);
        links = findViewById(R.id.links);
        findViewById(R.id.back).setOnClickListener(view -> finish());
        show();
        if (savedInstanceState == null && getIntent().getBooleanExtra(CHOOSE, false)) {
            create(KEEP);
        }
    }

    private void show() {
        boolean on = Backup.isOn(this);
        boolean failed = on && Backup.hasFailed(this);
        long last = Backup.last(this);
        long now = System.currentTimeMillis();
        heading.setText(!on ? R.string.backup_row : failed ? R.string.backup_title_failed : R.string.backup_title_on);
        CharSequence when = now - last < DateUtils.MINUTE_IN_MILLIS ? getString(R.string.just_now)
                : DateUtils.getRelativeTimeSpanString(last, now, DateUtils.MINUTE_IN_MILLIS);
        state.setText(!on ? getString(R.string.backup_off) : failed ? getString(R.string.backup_failed)
                : last == 0 ? getString(R.string.backup_on) : getString(R.string.backup_on_since, when));
        main.setText(!on ? R.string.backup_keep : failed ? R.string.try_again : R.string.backup_now);
        main.setOnClickListener(view -> {
            if (Backup.isOn(this)) {
                work(R.string.backup_working, () -> getString(Backup.now(this) ? R.string.backup_done : R.string.backup_failed));
            } else {
                create(KEEP);
            }
        });
        findViewById(R.id.help).setVisibility(on ? View.GONE : View.VISIBLE);

        links.removeAllViews();
        if (on) {
            TextView where = link(R.string.backup_move, 0, () -> create(KEEP));
            new Thread(() -> {
                String place = Backup.where(getApplicationContext());
                runOnUiThread(() -> {
                    where.setText(place);
                    where.setVisibility(place.isEmpty() ? View.GONE : View.VISIBLE);
                });
            }).start();
            link(R.string.backup_stop, 0, () -> ask(R.string.backup_stop, R.string.backup_stop_ask, R.string.turn_off, () -> {
                Backup.turnOff(this);
                say(R.string.backup_stopped);
                show();
            }));
        }
        link(R.string.backup_save, R.string.backup_save_help, () -> create(SAVE));
        link(R.string.backup_restore, R.string.backup_restore_help, () -> pick(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), RESTORE));
    }

    private TextView link(int text, int detail, Runnable action) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_link, links, false);
        ((TextView) row.findViewById(R.id.name)).setText(text);
        TextView small = row.findViewById(R.id.state);
        small.setVisibility(detail == 0 ? View.GONE : View.VISIBLE);
        if (detail != 0) {
            small.setText(detail);
        }
        row.setOnClickListener(view -> action.run());
        links.addView(row);
        return small;
    }

    private void ask(int title, int question, int yes, Runnable then) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(question)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(yes, (dialog, which) -> then.run()).show();
    }

    private void create(int request) {
        pick(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE, Backup.FILE_NAME), request);
    }

    private void pick(Intent intent, int request) {
        try {
            startActivityForResult(intent, request);
        } catch (ActivityNotFoundException e) {
            say(R.string.no_picker);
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

    private void say(int message) {
        result.setText(message);
        result.setVisibility(View.VISIBLE);
    }

    private void work(int message, Task task) {
        say(message);
        new Thread(() -> {
            String text = task.run();
            runOnUiThread(() -> {
                result.setText(text);
                result.setVisibility(View.VISIBLE);
                show();
            });
        }).start();
    }
}
