package com.kheckman.crochetlongform;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.List;

/** Every saved pattern, with the one used last at the top. */
public final class PatternsActivity extends Activity {
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_patterns);
        Screen.keepClearOfSystemBars(findViewById(R.id.root));
        list = findViewById(R.id.list);
        findViewById(R.id.back).setOnClickListener(view -> finish());
    }

    @Override
    protected void onStop() {
        super.onStop();
        Backup.later(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        show();
    }

    private void show() {
        list.removeAllViews();
        List<Session> sessions = Session.all(this);
        if (sessions.isEmpty()) {
            Screen.addText(list, getString(R.string.patterns_empty), 17, R.color.text, 16);
        }
        for (Session session : sessions) {
            View card = LayoutInflater.from(this).inflate(R.layout.item_pattern, list, false);
            ((TextView) card.findViewById(R.id.name)).setText(session.title(this));
            CharSequence used = DateUtils.getRelativeTimeSpanString(session.updated, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS);
            String state = session.summary.isEmpty() ? getString(session.generated ? R.string.pattern_ready : R.string.pattern_started)
                    : session.summary;
            ((TextView) card.findViewById(R.id.state)).setText(getString(R.string.pattern_state, state, used));
            ProgressBar bar = card.findViewById(R.id.bar);
            bar.setVisibility(session.totalRows > 0 ? View.VISIBLE : View.GONE);
            bar.setMax(Math.max(1, session.totalRows));
            bar.setProgress(session.doneRows);
            Button open = card.findViewById(R.id.open);
            open.setContentDescription(getString(R.string.pattern_open_label, session.title(this)));
            open.setOnClickListener(view -> open(session));
            card.setOnClickListener(view -> open(session));
            Button more = card.findViewById(R.id.more);
            more.setContentDescription(getString(R.string.pattern_more_label, session.title(this)));
            more.setOnClickListener(view -> more(session));
            list.addView(card);
        }
    }

    private void open(Session session) {
        session.makeCurrent(this);
        startActivity(new Intent(this, session.generated ? OutputActivity.class : ReviewActivity.class));
    }

    private void more(Session session) {
        String[] actions = {getString(R.string.pattern_rename), getString(R.string.pattern_restart), getString(R.string.pattern_delete)};
        new AlertDialog.Builder(this).setTitle(session.title(this)).setItems(actions, (dialog, which) -> {
            if (which == 0) {
                rename(session);
            } else if (which == 1) {
                confirm(session, R.string.pattern_restart_ask, R.string.pattern_restart, () -> {
                    session.restart();
                    session.save(this);
                });
            } else {
                confirm(session, R.string.pattern_delete_ask, R.string.pattern_delete, () -> session.delete(this));
            }
        }).setNegativeButton(R.string.cancel, null).show();
    }

    private void confirm(Session session, int question, int action, Runnable then) {
        new AlertDialog.Builder(this).setTitle(session.title(this)).setMessage(question)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(action, (dialog, which) -> {
                    then.run();
                    show();
                }).show();
    }

    private void rename(Session session) {
        EditText box = new EditText(this);
        box.setSingleLine();
        box.setInputType(EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_FLAG_CAP_WORDS);
        box.setText(session.title(this));
        box.setSelectAllOnFocus(true);
        box.setTextSize(18);
        FrameLayout holder = new FrameLayout(this);
        int side = Screen.dp(this, 20);
        holder.setPadding(side, Screen.dp(this, 12), side, 0);
        holder.addView(box);
        new AlertDialog.Builder(this).setTitle(R.string.pattern_rename).setView(holder)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    String name = box.getText().toString().replaceAll("\\s+", " ").trim();
                    if (!name.isEmpty()) {
                        session.name = name;
                        session.save(this);
                        show();
                    }
                }).show();
    }
}
