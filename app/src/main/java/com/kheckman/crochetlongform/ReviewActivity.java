package com.kheckman.crochetlongform;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.kheckman.crochetlongform.core.Entry;
import com.kheckman.crochetlongform.core.Issue;
import com.kheckman.crochetlongform.core.Options;
import com.kheckman.crochetlongform.core.Terms;
import com.kheckman.crochetlongform.core.Translation;
import com.kheckman.crochetlongform.core.Translator;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The checks between receiving a pattern and following it. */
public final class ReviewActivity extends Activity {
    /** The position of a row. Only its questions are shown, and the screen closes once they are answered. */
    static final String ROW = "row";

    private int answering = -1;
    private Session session;
    private TextView title;
    private ScrollView scroll;
    private LinearLayout content;
    private Button next;
    /** The pattern text box, only on the first step. */
    private EditText sourceBox;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = Session.load(this);
        if (session == null) {
            finish();
            return;
        }
        setContentView(R.layout.activity_review);
        Screen.keepClearOfSystemBars(findViewById(R.id.root));
        title = findViewById(R.id.title);
        scroll = findViewById(R.id.scroll);
        content = findViewById(R.id.content);
        next = findViewById(R.id.next);
        next.setOnClickListener(view -> next());
        findViewById(R.id.back).setOnClickListener(view -> back());
        answering = getIntent().getIntExtra(ROW, -1);
        if (answering >= 0) {
            refresh();
        } else {
            boolean misplaced = session.written ? session.step != Session.STEP_ROWS : session.step == Session.STEP_ROWS;
            show(misplaced ? Session.STEP_SOURCE : session.step);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        Backup.later(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (session != null) {
            keepSource();
            session.save(this);
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        back();
    }

    // ---- Moving between steps --------------------------------------------------

    private void back() {
        keepSource();
        if (answering >= 0 || session.step == Session.STEP_SOURCE) {
            finish();
        } else {
            show(session.step == Session.STEP_ROWS ? Session.STEP_SOURCE : session.step - 1);
        }
    }

    private void next() {
        if (answering >= 0) {
            finish();
            return;
        }
        keepSource();
        switch (session.step) {
            case Session.STEP_SOURCE:
                if (session.source.trim().isEmpty()) {
                    sourceBox.setError(getString(R.string.source_empty));
                    return;
                }
                if (session.written) {
                    show(Session.STEP_ROWS);
                    return;
                }
                break;
            case Session.STEP_ROWS:
                break;
            case Session.STEP_TERMS:
                if (session.terms == null) {
                    toast(R.string.terms_missing);
                    return;
                }
                break;
            default:
                if (!session.translate(this).issues.isEmpty()) {
                    // A changed meaning can raise a new question.
                    if (session.step != Session.STEP_CHECK) {
                        show(Session.STEP_CHECK);
                    }
                    toast(R.string.check_first);
                    return;
                }
                break;
        }
        if (session.step < Session.STEP_GLOSSARY) {
            show(session.step + 1);
            return;
        }
        session.generated = true;
        session.save(this);
        startActivity(new Intent(this, OutputActivity.class));
        finish();
    }

    private void toast(int text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private void keepSource() {
        if (sourceBox != null) {
            session.source = sourceBox.getText().toString();
        }
    }

    private void show(int step) {
        session.step = step;
        session.save(this);
        refresh();
        scroll.scrollTo(0, 0);
    }

    private void refresh() {
        content.removeAllViews();
        sourceBox = null;
        if (answering >= 0) {
            showQuestions();
            return;
        }
        next.setText(session.step == Session.STEP_GLOSSARY ? R.string.generate
                : session.step == Session.STEP_ROWS ? R.string.start_pattern : R.string.next);
        next.setAlpha(1f);
        switch (session.step) {
            case Session.STEP_SOURCE:
                showSource();
                break;
            case Session.STEP_TERMS:
                showTerms();
                break;
            case Session.STEP_CHECK:
                showChecks();
                break;
            case Session.STEP_ROWS:
                showRows();
                break;
            default:
                showGlossary();
                break;
        }
    }

    // ---- 1: Pattern text -------------------------------------------------------

    private void showSource() {
        title.setText(session.written ? R.string.step_source_written : R.string.step_source);
        Screen.addText(content, getString(R.string.follow_title), 20, R.color.text, 8);
        RadioGroup follow = group();
        option(follow, getString(R.string.follow_written_out) + "\n" + getString(R.string.follow_written_out_help),
                !session.written, () -> follow(false));
        option(follow, getString(R.string.follow_as_written) + "\n" + getString(R.string.follow_as_written_help),
                session.written, () -> follow(true));
        Screen.addText(content, getString(R.string.source_title), 20, R.color.text, 24);
        help(R.string.source_help);
        if (!session.note.isEmpty()) {
            Screen.addText(content, session.note, 16, R.color.text, 12);
        }
        boolean shortened = !session.source.equals(session.original);
        if (session.removed > 0 || shortened && !session.note.isEmpty()) {
            if (session.removed > 0) {
                Screen.addText(content, getResources().getQuantityString(R.plurals.removed, session.removed, session.removed),
                        16, R.color.text, 12);
            }
            button(R.string.show_all, () -> {
                session.source = session.original;
                session.removed = 0;
                refreshSource();
            });
        } else if (session.source.equals(session.original)) {
            button(R.string.find_again, () -> {
                session.isolate();
                refreshSource();
            });
        }
        sourceBox = (EditText) LayoutInflater.from(this).inflate(R.layout.item_source, content, false);
        // The session keeps the text. Restoring it twice would undo "Show all the text".
        sourceBox.setSaveEnabled(false);
        sourceBox.setText(session.source);
        content.addView(sourceBox);
    }

    private void follow(boolean asWritten) {
        session.follow(this, asWritten);
        title.setText(asWritten ? R.string.step_source_written : R.string.step_source);
    }

    // ---- Checking the rows of a pattern followed as written ----------------------

    private void showRows() {
        title.setText(R.string.step_rows);
        List<Translation.Line> lines = session.translate(this).lines;
        int rows = 0;
        for (Translation.Line line : lines) {
            rows += line.rows;
        }
        Screen.addText(content, rows == 0 ? getString(R.string.rows_none)
                : getResources().getQuantityString(R.plurals.rows_found, rows, rows), 17, R.color.text, 4);
        help(R.string.rows_help);
        boolean changes = false;
        for (Map.Entry<String, String> choice : session.decisions.entrySet()) {
            if (choice.getKey().startsWith(Translation.ROW_CHOICE)) {
                if (!changes) {
                    Screen.addText(content, getString(R.string.rows_changes), 20, R.color.text, 20);
                    changes = true;
                }
                row(rowChoice(choice), null, getString(R.string.rows_undo), () -> {
                    session.decisions.remove(choice.getKey());
                    changed();
                });
            }
        }
        if (changes) {
            Screen.addText(content, getString(R.string.rows_all), 20, R.color.text, 28);
        }
        for (Translation.Line line : lines) {
            if (line.key.isEmpty()) {
                continue;
            }
            String name = line.rows + line.covers == 0 ? getString(line.otherSize ? R.string.rows_other_size : R.string.rows_not) : line.mark.isEmpty() ? line.label : line.mark;
            row(name, line.written, null, () -> askRow(line));
        }
    }

    private void askRow(Translation.Line line) {
        boolean counted = line.rows + line.covers > 0;
        String[] labels = {getString(counted ? R.string.rows_leave_out : R.string.rows_count), getString(R.string.rows_join)};
        new AlertDialog.Builder(this)
                .setTitle(line.written.length() > 80 ? line.written.substring(0, 80) + "\u2026" : line.written)
                .setItems(labels, (dialog, which) -> {
                    session.decisions.put(line.key, which == 1 ? Translation.JOINED
                            : counted ? Translation.NOT_A_ROW : Translation.IS_ROW);
                    changed();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private String rowChoice(Map.Entry<String, String> choice) {
        int text = choice.getValue().equals(Translation.IS_ROW) ? R.string.rows_is_row
                : choice.getValue().equals(Translation.JOINED) ? R.string.rows_joined : R.string.rows_left_out;
        String line = choice.getKey().substring(Translation.ROW_CHOICE.length());
        return getString(text, line.substring(0, 1).toUpperCase() + line.substring(1));
    }

    // ---- Answering one row's questions -------------------------------------------

    private void showQuestions() {
        List<Translation.Line> lines = session.translate(this).lines;
        List<Issue> left = answering < lines.size() ? lines.get(answering).unclear : new ArrayList<>();
        if (left.isEmpty()) {
            finish();
            return;
        }
        title.setText(lines.get(answering).label);
        next.setVisibility(View.GONE);
        Screen.addText(content, getResources().getQuantityString(R.plurals.check_left, left.size(), left.size()),
                17, R.color.text, 4);
        for (Issue issue : left) {
            row(issue.token, issue.reason, getString(R.string.in_line, issue.line), () -> ask(issue));
        }
    }

    private void refreshSource() {
        // Drop the old box first, so its text does not replace the new source.
        sourceBox = null;
        refresh();
    }

    // ---- 2: Terms and size -----------------------------------------------------

    private void showTerms() {
        title.setText(R.string.step_terms);
        Terms.Hint hint = Terms.detect(session.source);
        Screen.addText(content, hint.reason, 17, R.color.text, 4);
        if (hint.terms == null) {
            help(R.string.terms_default);
        } else if (session.terms == null) {
            session.terms = hint.terms;
        }
        RadioGroup group = group();
        for (Terms terms : Terms.values()) {
            boolean us = terms == Terms.US;
            option(group, getString(us ? R.string.terms_us : R.string.terms_uk) + "\n"
                    + getString(us ? R.string.terms_us_help : R.string.terms_uk_help),
                    session.terms == terms, () -> session.terms = terms);
        }

        List<String> sizes = session.translate(this).sizes;
        if (sizes.isEmpty()) {
            session.size = -1;
            return;
        }
        if (session.size >= sizes.size()) {
            session.size = -1;
        }
        Screen.addText(content, getString(R.string.size_title), 20, R.color.text, 28);
        RadioGroup sizeGroup = group();
        option(sizeGroup, getString(R.string.size_all), session.size < 0, () -> session.size = -1);
        for (int i = 0; i < sizes.size(); i++) {
            int size = i;
            option(sizeGroup, sizes.get(i), session.size == i, () -> session.size = size);
        }
    }

    private RadioGroup group() {
        RadioGroup group = new RadioGroup(this);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = Screen.dp(this, 12);
        content.addView(group, params);
        return group;
    }

    private void option(RadioGroup group, String label, boolean checked, Runnable onChosen) {
        RadioButton button = new RadioButton(this);
        button.setId(View.generateViewId());
        button.setText(label);
        button.setTextSize(17);
        button.setTextColor(getColor(R.color.text));
        button.setMinHeight(Screen.dp(this, 52));
        button.setPadding(Screen.dp(this, 8), Screen.dp(this, 6), 0, Screen.dp(this, 6));
        group.addView(button, new RadioGroup.LayoutParams(
                RadioGroup.LayoutParams.MATCH_PARENT, RadioGroup.LayoutParams.WRAP_CONTENT));
        if (checked) {
            group.check(button.getId());
        }
        button.setOnClickListener(view -> onChosen.run());
    }

    // ---- 3: Things to check ----------------------------------------------------

    private void showChecks() {
        title.setText(R.string.step_check);
        Translation result = session.translate(this);
        for (String notice : result.notices) {
            Screen.addText(content, notice, 17, R.color.text, 4);
        }
        int left = result.issues.size();
        Screen.addText(content, left == 0 ? getString(R.string.check_none)
                : getResources().getQuantityString(R.plurals.check_left, left, left), 17, R.color.text, 12);
        next.setAlpha(left == 0 ? 1f : 0.5f);
        for (Issue issue : result.issues) {
            row(issue.token, issue.reason, getString(R.string.in_line, issue.line), () -> ask(issue));
        }

        if (session.decisions.isEmpty() && session.edits.isEmpty()) {
            return;
        }
        Screen.addText(content, getString(R.string.your_answers), 20, R.color.text, 28);
        help(R.string.undo_help);
        for (Map.Entry<String, String> answer : session.decisions.entrySet()) {
            if (answer.getKey().startsWith(Translation.ROW_CHOICE)) {
                row(rowChoice(answer), null, null, () -> {
                    session.decisions.remove(answer.getKey());
                    changed();
                });
                continue;
            }
            String token = answer.getKey().replaceFirst("^(group|each|increase):", "").replaceFirst("^structure:(.*?):.*$", "$1");
            int text = answer.getValue().equals(Issue.VERBATIM) ? R.string.kept
                    : answer.getValue().equals(Issue.IGNORE) ? R.string.left_out
                    : answer.getValue().equals(Issue.ALL_EACH) ? R.string.same_stitch
                    : answer.getValue().equals(Issue.ONE_EACH) ? R.string.one_in_each : R.string.answered;
            row(getString(text, token), null, null, () -> {
                session.decisions.remove(answer.getKey());
                changed();
            });
        }
        for (Map.Entry<String, String> edit : session.edits.entrySet()) {
            row(edit.getKey() + ": " + edit.getValue().replaceFirst("^=", "same as "), null, null, () -> {
                session.edits.remove(edit.getKey());
                changed();
            });
        }
    }

    private void changed() {
        session.save(this);
        refresh();
    }

    private void ask(Issue issue) {
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        for (Issue.Choice choice : issue.choices) {
            labels.add(choice.label);
            actions.add(() -> {
                if (choice.definition != null) {
                    session.edits.put(issue.key, choice.definition);
                } else {
                    session.decisions.put(issue.key, choice.decision);
                }
                changed();
            });
        }
        if (issue.definable) {
            labels.add(0, getString(R.string.define));
            actions.add(0, () -> define(issue.key, issue.token, "", false));
            labels.add(1, getString(R.string.same_as));
            actions.add(1, () -> pickKnown(issue));
        }
        new AlertDialog.Builder(this)
                .setTitle(issue.token)
                .setItems(labels.toArray(new String[0]), (dialog, which) -> actions.get(which).run())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void pickKnown(Issue issue) {
        Map<String, String> known = Translator.known(session.likelyTerms());
        List<String> keys = new ArrayList<>(known.keySet());
        String[] labels = new String[keys.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = keys.get(i) + ": " + known.get(keys.get(i));
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.same_as)
                .setItems(labels, (dialog, which) -> {
                    session.edits.put(issue.key, Options.SAME_AS + keys.get(which));
                    changed();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ---- 4: Abbreviations ------------------------------------------------------

    private void showGlossary() {
        title.setText(R.string.step_glossary);
        Map<String, Entry> glossary = session.translate(this).glossary;
        help(glossary.isEmpty() ? R.string.glossary_empty : R.string.glossary_help);
        for (Entry entry : glossary.values()) {
            int source;
            switch (entry.source) {
                case PATTERN_EDIT:
                    source = R.string.from_edit;
                    break;
                case PATTERN_GUIDE:
                    source = R.string.from_guide;
                    break;
                case SAVED:
                    source = R.string.from_saved;
                    break;
                default:
                    source = R.string.from_built_in;
                    break;
            }
            row(entry.key, entry.text, getString(source),
                    () -> define(entry.key, entry.key, entry.text, entry.source == Entry.Source.PATTERN_GUIDE));
        }
    }

    /** Asks for a meaning. {@code inGuide} is true if the pattern's own guide defines the word. */
    private void define(String key, String shown, String meaning, boolean inGuide) {
        Terms terms = session.likelyTerms();
        View form = LayoutInflater.from(this).inflate(R.layout.dialog_meaning, null);
        EditText box = form.findViewById(R.id.meaning);
        CheckBox always = form.findViewById(R.id.always);
        box.setText(meaning);
        box.setSelection(box.length());
        // "R" is read from each pattern, so it has no permanent meaning.
        always.setVisibility(key.equals("r") ? View.GONE : View.VISIBLE);
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                .setTitle(getString(R.string.meaning_of, shown))
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (d, which) -> {
                    String text = box.getText().toString().replaceAll("\\s+", " ").trim();
                    if (text.isEmpty()) {
                        return;
                    }
                    if (always.isChecked()) {
                        SavedGlossary.put(this, terms, key, text);
                    }
                    // The pattern's guide outranks saved meanings, so this pattern needs its own edit too.
                    if (always.isChecked() && !inGuide) {
                        session.edits.remove(key);
                    } else {
                        session.edits.put(key, text);
                    }
                    session.decisions.remove(key);
                    changed();
                });
        if (!meaning.isEmpty()) {
            dialog.setNeutralButton(R.string.reset, (d, which) -> {
                session.edits.remove(key);
                SavedGlossary.remove(this, terms, key);
                changed();
            });
        }
        dialog.show();
    }

    // ---- Views -----------------------------------------------------------------

    private void help(int text) {
        Screen.addText(content, getString(text), 16, R.color.text_secondary, 4);
    }

    private void button(int text, Runnable action) {
        Button button = (Button) LayoutInflater.from(this).inflate(R.layout.item_button, content, false);
        button.setText(text);
        button.setOnClickListener(view -> action.run());
        content.addView(button);
    }

    private void row(String heading, String detail, String small, Runnable action) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_row, content, false);
        fill(row.findViewById(R.id.heading), heading);
        fill(row.findViewById(R.id.detail), detail);
        fill(row.findViewById(R.id.small), small);
        row.setOnClickListener(view -> action.run());
        content.addView(row);
    }

    private static void fill(TextView view, String text) {
        view.setText(text);
        view.setVisibility(text == null ? View.GONE : View.VISIBLE);
    }
}
