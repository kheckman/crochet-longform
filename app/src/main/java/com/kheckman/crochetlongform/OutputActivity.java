package com.kheckman.crochetlongform;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.text.InputFilter;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.Log;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.kheckman.crochetlongform.core.Issue;
import com.kheckman.crochetlongform.core.Pictures;
import com.kheckman.crochetlongform.core.Place;
import com.kheckman.crochetlongform.core.PrintPage;
import com.kheckman.crochetlongform.core.Progress;
import com.kheckman.crochetlongform.core.Repeat;
import com.kheckman.crochetlongform.core.RowNotes;
import com.kheckman.crochetlongform.core.Speech;
import com.kheckman.crochetlongform.core.Terms;
import com.kheckman.crochetlongform.core.Translation;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The pattern, written out or as the designer wrote it, with a large-text mode for following along while crocheting. */
public final class OutputActivity extends Activity {
    /** Opens the screen at the row being worked. Closing it then goes back to where it was opened. */
    static final String READING = "reading";
    private static final String DISPLAY = "display";
    private static final String BY_ROW = "counter_by_row";

    private static final String LIGHT = "reading_light";
    private static final String EXPLAIN = "explain";
    private static final String VOLUME = "volume_steps";
    private static final String ALOUD = "read_aloud";
    private static final int ANSWER = 1;
    private static final int PICK_PDF = 2;
    private static final int PICTURES = 3;

    /** The colors of reading mode. Light is cream with dark brown, which is gentler than black on white. */
    private enum Look {
        DARK(0xFF000000, 0xFFFFFFFF, 0xFFD0D0D0, 0xFF8C8C8C, 0xFF1A1A1A, 0xFF4A4A4A, 0xFF6B5200),
        LIGHT(0xFFF6EFE2, 0xFF2E2622, 0xFF5A4E45, 0xFF6E6257, 0xFFECE2D0, 0xFFD8C6A8, 0xFFFFD97A);

        final int paper;
        final int ink;
        final int soft;
        final int dim;
        final int card;
        final int current;
        final int highlight;

        Look(int paper, int ink, int soft, int dim, int card, int current, int highlight) {
            this.paper = paper;
            this.ink = ink;
            this.soft = soft;
            this.dim = dim;
            this.card = card;
            this.current = current;
            this.highlight = highlight;
        }
    }

    private Look look = Look.DARK;
    /** The pattern's pictures, and the lines they belong to. */
    private Album album;
    private Pictures.Shown shown;
    /** Draws the pattern again once its pictures have been downloaded. */
    private final Runnable arrived = this::recreate;
    private Session session;
    private Translation result;
    private boolean reading;
    /** The row to explain once its questions are answered, or -1. */
    private int explaining = -1;
    /** True once another screen has changed the saved pattern, so this copy must not replace it. */
    private boolean outdated;
    private View root;
    private ScrollView scroll;
    private LinearLayout lines;
    private TextView counter;
    private TextView here;
    private View myRow;
    private boolean direct;
    private ProgressBar bar;
    private Progress progress;
    private boolean byRow;
    private Button forward;
    private Button undo;
    /** The highlighted step, or null. */
    private View currentStep;
    /** What each tap changed, newest last, so that a mistake can be taken back. */
    /** The page being printed, or null. */
    private WebView paper;
    /** The voice, once it has been needed. */
    private Speaker speaker;
    private final ArrayDeque<Before> history = new ArrayDeque<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = Session.load(this);
        result = session == null ? null : session.translate(this);
        if (result == null || !session.written && !result.issues.isEmpty()) {
            if (result != null) {
                openReview(Session.STEP_CHECK);
            }
            finish();
            return;
        }
        session.fit(result);
        album = Album.load(this, session.id());
        shown = Pictures.arrange(album.pictures, result);
        WebPictures.watch(session.id(), arrived);
        WebPictures.resume(this, session.id());

        setContentView(R.layout.activity_output);
        ((TextView) findViewById(R.id.title)).setText(session.title(this));
        root = findViewById(R.id.root);
        scroll = findViewById(R.id.scroll);
        lines = findViewById(R.id.lines);
        counter = findViewById(R.id.counter);
        here = findViewById(R.id.here);
        bar = findViewById(R.id.bar);
        byRow = getSharedPreferences(DISPLAY, MODE_PRIVATE).getBoolean(BY_ROW, true);
        look = getSharedPreferences(DISPLAY, MODE_PRIVATE).getBoolean(LIGHT, !isNight()) ? Look.LIGHT : Look.DARK;
        direct = getIntent().getBooleanExtra(READING, false);
        findViewById(R.id.look).setOnClickListener(view -> {
            look = look == Look.DARK ? Look.LIGHT : Look.DARK;
            getSharedPreferences(DISPLAY, MODE_PRIVATE).edit().putBoolean(LIGHT, look == Look.LIGHT).apply();
            int place = scroll.getScrollY();
            showLook();
            showProgress();
            for (int i = 0; i < result.lines.size(); i++) {
                if (result.lines.get(i).rows == 0) {
                    LinearLayout box = (LinearLayout) viewOf(i);
                    box.removeAllViews();
                    fillText(box, result.lines.get(i));
                    if (!result.lines.get(i).otherSize) {
                        addPictures(box, shown.lines.get(i));
                    }
                }
            }
            scroll.post(() -> scroll.scrollTo(0, place));
        });
        counter.setOnClickListener(view -> {
            byRow = !byRow;
            getSharedPreferences(DISPLAY, MODE_PRIVATE).edit().putBoolean(BY_ROW, byRow).apply();
            counter.setText(byRow ? progress.byRow : progress.byCount);
        });
        myRow = findViewById(R.id.my_row);
        myRow.setOnClickListener(view -> goToNext(true));
        forward = findViewById(R.id.forward);
        undo = findViewById(R.id.undo);
        forward.setOnClickListener(view -> {
            int row = progress.next;
            if (row >= 0) {
                move(row, after(row));
            }
        });
        undo.setOnClickListener(view -> undo());
        scroll.setOnScrollChangeListener((view, x, y, oldX, oldY) -> showHere());
        Screen.keepClearOfSystemBars(root);
        findViewById(R.id.back).setOnClickListener(view -> finish());
        findViewById(R.id.read).setOnClickListener(view -> setReading(true));
        findViewById(R.id.leave).setOnClickListener(view -> close());
        View whole = findViewById(R.id.whole);
        whole.setVisibility(direct ? View.VISIBLE : View.GONE);
        whole.setOnClickListener(view -> setReading(false));
        Button change = findViewById(R.id.change_view);
        change.setText(session.written ? R.string.show_written_out : R.string.show_as_written);
        change.setOnClickListener(view -> changeView());
        findViewById(R.id.more).setOnClickListener(view -> more());
        findViewById(R.id.details).setOnClickListener(view -> editDetails());
        showDetails();
        ((TextView) findViewById(R.id.reading_help)).setText(session.written ? R.string.reading_help_written : R.string.reading_help);
        setReading(savedInstanceState == null ? direct : savedInstanceState.getBoolean(READING));
        int row = savedInstanceState == null ? -1 : savedInstanceState.getInt(EXPLAIN, -1);
        if (row >= 0 && row < result.lines.size()) {
            explain(row);
        }
    }

    /** Changes between the designer's shorthand and the written-out pattern. Finished rows stay finished. */
    private void changeView() {
        session.follow(this, !session.written);
        if (!session.written && session.terms == null) {
            openReview(Session.STEP_TERMS);
            finish();
        } else if (!session.written && !result.issues.isEmpty()) {
            openReview(Session.STEP_CHECK);
            finish();
        } else {
            recreate();
        }
    }

    // ---- Explaining one row ------------------------------------------------------

    private void explain(int row) {
        explaining = -1;
        Translation.Line line = result.lines.get(row);
        if (session.terms == null && Terms.detect(session.source).terms == null) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.explain_terms)
                    .setItems(new String[] {getString(R.string.terms_us), getString(R.string.terms_uk)}, (dialog, which) -> {
                        session.terms = which == 0 ? Terms.US : Terms.UK;
                        explaining = row;
                        recreate();
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return;
        }
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle(line.mark.isEmpty() ? line.label : line.mark);
        if (line.unclear.isEmpty()) {
            // Dialogs use the colors of the other screens, not those of reading mode.
            boolean was = reading;
            reading = false;
            SpannableStringBuilder text = new SpannableStringBuilder(styled(line, 0, line.steps.size(), false, true));
            reading = was;
            text.append("\n\n").append(getString(session.likelyTerms() == Terms.US ? R.string.us_note : R.string.uk_note));
            AlertDialog shown = dialog.setMessage(text).setPositiveButton(R.string.close, null)
                    .setNeutralButton(R.string.listen, null).show();
            // Set here, so that listening does not close the explanation.
            shown.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view -> say(-1, row, true, true));
            return;
        }
        StringBuilder reasons = new StringBuilder(getString(R.string.explain_unclear));
        for (Issue issue : line.unclear) {
            reasons.append("\n\n").append(issue.token).append(": ").append(issue.reason);
        }
        dialog.setMessage(reasons)
                .setPositiveButton(R.string.explain_answer, (view, which) -> {
                    session.save(this);
                    explaining = row;
                    outdated = true;
                    startActivityForResult(new Intent(this, ReviewActivity.class).putExtra(ReviewActivity.ROW, row), ANSWER);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == ANSWER) {
            // Backing out with questions left would only ask the same thing again.
            Session now = Session.load(this);
            Translation latest = now == null ? null : now.translate(this);
            if (latest == null || explaining >= latest.lines.size() || explaining >= 0 && !latest.lines.get(explaining).unclear.isEmpty()) {
                explaining = -1;
            }
            recreate();
        } else if (requestCode == PICK_PDF && resultCode == RESULT_OK && data != null && data.getData() != null) {
            getPictures(data.getData());
        } else if (requestCode == PICTURES && resultCode == RESULT_OK) {
            recreate();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        WebPictures.unwatch(arrived);
        if (speaker != null) {
            speaker.close();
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
        if (speaker != null) {
            speaker.stop();
        }
        if (progress != null && session.generated && !outdated) {
            session.save(this);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(READING, reading);
        outState.putInt(EXPLAIN, explaining);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (reading) {
            close();
        } else {
            super.onBackPressed();
        }
    }

    /** Leaves reading mode for wherever it was opened from. */
    private void close() {
        if (direct) {
            finish();
        } else {
            setReading(false);
        }
    }

    private void more() {
        int[] labels = {R.string.review, R.string.print, R.string.copy_all, R.string.share,
                album.pictures.isEmpty() ? R.string.pictures_add : R.string.pictures_replace,
                isAloud() ? R.string.aloud_stop : R.string.aloud_use, usesVolume() ? R.string.volume_stop : R.string.volume_use};
        Runnable[] actions = {
                () -> {
                    openReview(Session.STEP_SOURCE);
                    finish();
                },
                this::askPrint, this::copy, this::share, this::pickPdf,
                () -> choose(ALOUD, !isAloud(), R.string.aloud_on, R.string.aloud_off),
                () -> choose(VOLUME, !usesVolume(), R.string.volume_on, R.string.volume_off)};
        String[] names = new String[labels.length];
        for (int i = 0; i < labels.length; i++) {
            names[i] = getString(labels[i]);
        }
        new AlertDialog.Builder(this).setTitle(session.title(this))
                .setItems(names, (dialog, which) -> actions[which].run())
                .setNegativeButton(R.string.cancel, null).show();
    }

    // ---- Printing ----------------------------------------------------------------

    private void askPrint() {
        new AlertDialog.Builder(this).setTitle(R.string.print_size)
                .setItems(new String[] {getString(R.string.print_normal), getString(R.string.print_large)},
                        (dialog, which) -> print(which == 1))
                .setNegativeButton(R.string.cancel, null).show();
    }

    /** Opens Android's own print screen, which can also save a PDF. */
    private void print(boolean large) {
        String top = detailsText();
        if (!session.written && session.terms == Terms.UK) {
            top = top.isEmpty() ? getString(R.string.uk_note) : top + "\n" + getString(R.string.uk_note);
        }
        String title = session.title(this);
        // Kept until the screen closes, because the print screen asks it for pages.
        paper = new WebView(this);
        paper.getSettings().setBlockNetworkLoads(true);
        paper.setWebViewClient(new WebViewClient() {
            private boolean sent;

            @Override
            public void onPageFinished(WebView view, String url) {
                if (!sent && !isFinishing()) {
                    sent = true;
                    getSystemService(PrintManager.class).print(title, view.createPrintDocumentAdapter(title),
                            new PrintAttributes.Builder().build());
                }
            }
        });
        paper.loadDataWithBaseURL(null, PrintPage.html(title, result, session.written, session.rowNotes, top, large),
                "text/html", "utf-8", null);
    }

    private void choose(String setting, boolean use, int on, int off) {
        getSharedPreferences(DISPLAY, MODE_PRIVATE).edit().putBoolean(setting, use).apply();
        new AlertDialog.Builder(this).setMessage(use ? on : off).setPositiveButton(R.string.close, null).show();
    }

    private boolean usesVolume() {
        return getSharedPreferences(DISPLAY, MODE_PRIVATE).getBoolean(VOLUME, false);
    }

    /** If the user asked for it, volume down is the big button and volume up is Undo, for hands full of yarn. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        boolean down = event.getKeyCode() == KeyEvent.KEYCODE_VOLUME_DOWN;
        boolean up = event.getKeyCode() == KeyEvent.KEYCODE_VOLUME_UP;
        if (!reading || !down && !up || !usesVolume()) {
            return super.dispatchKeyEvent(event);
        }
        // Holding the button must not run through the pattern.
        Button button = down ? forward : undo;
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0 && button.isEnabled()) {
            button.performClick();
        }
        return true;
    }

    // ---- The user's own notes ----------------------------------------------------

    private static final String[] DETAILS = {Session.HOOK, Session.YARN, Session.COLORS, Session.NOTES};
    private static final int[] DETAIL_NAMES = {R.string.detail_hook, R.string.detail_yarn, R.string.detail_colors, R.string.detail_notes};

    private String detailsText() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < DETAILS.length; i++) {
            String value = session.details.get(DETAILS[i]);
            if (value != null) {
                text.append(text.length() == 0 ? "" : "\n").append(getString(DETAIL_NAMES[i])).append(": ").append(value);
            }
        }
        return text.toString();
    }

    private void showDetails() {
        String text = detailsText();
        ((TextView) findViewById(R.id.details)).setText(text.isEmpty() ? getString(R.string.details_add) : text);
    }

    private void editDetails() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int side = Screen.dp(this, 24);
        form.setPadding(side, Screen.dp(this, 8), side, 0);
        EditText[] boxes = new EditText[DETAILS.length];
        for (int i = 0; i < DETAILS.length; i++) {
            TextView label = Screen.addText(form, getString(DETAIL_NAMES[i]), 16, R.color.text, i == 0 ? 0 : 12);
            boxes[i] = noteBox(session.details.get(DETAILS[i]), DETAILS[i].equals(Session.NOTES));
            boxes[i].setId(View.generateViewId());
            label.setLabelFor(boxes[i].getId());
            form.addView(boxes[i]);
        }
        ScrollView page = new ScrollView(this);
        page.addView(form);
        new AlertDialog.Builder(this).setTitle(R.string.details_title).setView(page)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    for (int i = 0; i < DETAILS.length; i++) {
                        put(session.details, DETAILS[i], boxes[i].getText().toString().trim());
                    }
                    session.save(this);
                    showDetails();
                }).setNegativeButton(R.string.cancel, null).show();
    }

    private void editNote(int row) {
        Translation.Line line = result.lines.get(row);
        String key = String.valueOf(row);
        EditText box = noteBox(RowNotes.text(session.rowNotes.get(key)), true);
        box.setHint(R.string.note_hint);
        FrameLayout frame = new FrameLayout(this);
        int side = Screen.dp(this, 24);
        frame.setPadding(side, Screen.dp(this, 8), side, 0);
        frame.addView(box);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(getString(R.string.note_title, nameOf(line))).setView(frame)
                .setPositiveButton(R.string.save, (view, which) -> {
                    String text = box.getText().toString().trim();
                    put(session.rowNotes, key, text.isEmpty() ? "" : RowNotes.keep(line, text));
                    session.save(this);
                    redraw(row);
                }).setNegativeButton(R.string.cancel, null).create();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        dialog.show();
        box.requestFocus();
    }

    private EditText noteBox(String text, boolean large) {
        EditText box = new EditText(this);
        box.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | (large ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        box.setMaxLines(large ? 6 : 1);
        box.setFilters(new InputFilter[] {new InputFilter.LengthFilter(large ? 2000 : 200)});
        box.setText(text == null ? "" : text);
        box.setSelection(box.length());
        return box;
    }

    /** Draws one row again after its note has changed. */
    private void redraw(int row) {
        if (reading) {
            showProgress(row, row);
        } else {
            LinearLayout box = (LinearLayout) viewOf(row);
            box.removeAllViews();
            fillText(box, result.lines.get(row));
            addNote(box, row);
        }
    }

    /** Shows the note on a row, if there is one. */
    private void addNote(LinearLayout box, int row) {
        String note = RowNotes.text(session.rowNotes.get(String.valueOf(row)));
        if (note.isEmpty()) {
            return;
        }
        TextView view = new TextView(this);
        view.setText(getString(R.string.note_shown, note));
        view.setTextColor(reading ? look.ink : getColor(R.color.text));
        view.setTextSize(reading ? 20 : 17);
        GradientDrawable paper = new GradientDrawable();
        paper.setColor(reading ? look.paper : getColor(R.color.background));
        paper.setCornerRadius(Screen.dp(this, 8));
        view.setBackground(paper);
        int pad = Screen.dp(this, 12);
        view.setPadding(pad, pad, pad, pad);
        // In another row of reading mode, a tap goes to that row, as it does everywhere else on it.
        if (!reading || row == progress.next) {
            view.setOnClickListener(tapped -> editNote(row));
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = Screen.dp(this, 10);
        box.addView(view, params);
    }

    private TextView quietLink(CharSequence text, Runnable action) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(look.soft);
        view.setTextSize(18);
        view.setPaintFlags(view.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setMinHeight(Screen.dp(this, 52));
        view.setOnClickListener(tapped -> action.run());
        return view;
    }

    private boolean isNight() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private void openReview(int step) {
        session.step = step;
        session.generated = false;
        session.save(this);
        startActivity(new Intent(this, ReviewActivity.class));
    }

    // ---- Sharing ---------------------------------------------------------------

    private String fullText() {
        if (session.written) {
            return session.source;
        }
        String text = result.plainText();
        return session.terms == Terms.UK ? getString(R.string.uk_note) + "\n\n" + text : text;
    }

    private void copy() {
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.output_title), fullText()));
        // Android 13+ shows its own confirmation.
        if (Build.VERSION.SDK_INT < 33) {
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
        }
    }

    private void share() {
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, fullText());
        startActivity(Intent.createChooser(send, getString(R.string.share)));
    }

    // ---- Display ---------------------------------------------------------------

    /** Colors everything that is not part of the pattern's own lines. */
    private void showLook() {
        root.setBackgroundColor(reading ? look.paper : getColor(R.color.background));
        for (int id : new int[] {R.id.leave, R.id.whole, R.id.look}) {
            ((TextView) findViewById(id)).setTextColor(look.ink);
        }
        for (int id : new int[] {R.id.my_row, R.id.undo, R.id.forward}) {
            Button button = findViewById(id);
            boolean filled = id == R.id.forward;
            button.setTextColor(filled ? look.paper : look.ink);
            button.setBackground(new RippleDrawable(ColorStateList.valueOf(look.current), outline(filled ? look.ink : look.paper), null));
        }
        ((TextView) findViewById(R.id.look)).setText(look == Look.DARK ? R.string.look_light : R.string.look_dark);
        ((TextView) findViewById(R.id.reading_help)).setTextColor(look.soft);
        counter.setTextColor(look.ink);
        here.setTextColor(look.ink);
        here.setBackgroundColor(look.paper);
        bar.setProgressTintList(ColorStateList.valueOf(look.ink));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(look.dim));
        if (Build.VERSION.SDK_INT >= 30) {
            // Dark icons would vanish on a black background.
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.setSystemBarsAppearance((reading ? look == Look.DARK : isNight()) ? 0 : light, light);
            }
        }
    }

    private void setReading(boolean on) {
        reading = on;
        if (!on && speaker != null) {
            speaker.stop();
        }
        showLook();
        findViewById(R.id.normal_header).setVisibility(on ? View.GONE : View.VISIBLE);
        findViewById(R.id.reading_header).setVisibility(on ? View.VISIBLE : View.GONE);
        findViewById(R.id.reading_footer).setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        lines.removeAllViews();
        if (hasUkNote()) {
            Screen.addText(lines, getString(R.string.uk_note), 16, R.color.text_secondary, 12);
        }
        if (!on && !shown.rest.isEmpty()) {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            lines.addView(box);
            addPictures(box, shown.rest);
        }
        boolean marked = false;
        for (int i = 0; i < result.lines.size(); i++) {
            Translation.Line line = result.lines.get(i);
            addLine(line, i);
            if (i == 0 && line.type != Translation.LineType.ROW && !line.steps.isEmpty()
                    && line.steps.get(0).text.trim().equalsIgnoreCase(session.title(this))) {
                // The name is already at the top.
                viewOf(0).setVisibility(View.GONE);
            }
            if (shown.hidden.contains(i)) {
                // These captions are under their pictures.
                viewOf(i).setVisibility(View.GONE);
            }
            marked |= line.hasMarks();
        }
        if (!on && marked && !session.written) {
            Screen.addText(lines, getString(R.string.kept_help), 16, R.color.text_secondary, 20);
        }
        showProgress();
        // Return to the row being worked.
        scroll.post(() -> {
            if (reading && (progress.done > 0 || session.working >= 0 || !session.places.isEmpty())) {
                goToNext(false);
            } else {
                scroll.scrollTo(0, 0);
            }
            showHere();
            if (reading && isAloud()) {
                sayAgain();
            }
        });
    }

    /** Adds one line. In reading mode, a row with repeats is split up to make room for their counters. */
    private void addLine(Translation.Line line, int index) {
        boolean heading = line.type == Translation.LineType.HEADING;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = Screen.dp(this, heading ? 28 : 14);
        lines.addView(box, params);
        if (line.type == Translation.LineType.ROW) {
            int pad = Screen.dp(this, 12);
            box.setPadding(pad, pad, pad, pad);
            box.setBackground(card(false));
        }

        if (reading && line.rows > 0) {
            // Filled in by showProgress, which knows which row is being worked.
            return;
        }
        fillText(box, line);
        if (reading && line.otherSize) {
            return;
        }
        addPictures(box, shown.lines.get(index));
        if (line.rows > 0) {
            addNote(box, index);
        }
    }

    /** A line that is not a row to follow. */
    private void fillText(LinearLayout box, Translation.Line line) {
        if (line.type == Translation.LineType.ROW) {
            box.setBackground(card(false));
        }
        if (reading && line.otherSize) {
            // The steps for other sizes are on the screen with the whole pattern.
            SpannableStringBuilder name = new SpannableStringBuilder(session.written && !line.mark.isEmpty() ? line.mark : line.label);
            notYours(name, line);
            Screen.addText(box, name, 20, R.color.text, 0).setTextColor(look.soft);
            return;
        }
        addText(box, line, 0, line.steps.size(), true, true);
    }

    /** Draws a row in reading mode. Only the row being worked is split into steps to follow. */
    private void fillRow(int index) {
        LinearLayout box = (LinearLayout) viewOf(index);
        Translation.Line line = result.lines.get(index);
        boolean active = index == progress.next;
        box.removeAllViews();
        box.setBackground(card(active));
        if (!active) {
            boolean done = session.done.contains(index);
            TextView text = addText(box, line, 0, line.steps.size(), true, true);
            if (done) {
                text.setTextColor(look.dim);
                text.setPaintFlags(text.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            }
            addNote(box, index);
            box.setSelected(done);
            box.setOnClickListener(view -> workOn(index));
            return;
        }
        box.setOnClickListener(null);
        box.setClickable(false);
        box.setSelected(false);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = new TextView(this);
        name.setText(nameOf(line));
        name.setTextColor(look.ink);
        name.setTextSize(27);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        // The explanation of shorthand has its own Listen button.
        Button help = counterButton();
        help.setText(session.written ? R.string.explain : R.string.listen);
        help.setTextSize(17);
        help.setPadding(Screen.dp(this, 14), 0, Screen.dp(this, 14), 0);
        help.setContentDescription(getString(session.written ? R.string.explain_label : R.string.listen_label, line.label));
        help.setOnClickListener(view -> {
            if (session.written) {
                explain(index);
            } else {
                sayAgain();
            }
        });
        top.addView(help, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Screen.dp(this, 48)));
        box.addView(top);

        List<Repeat> repeats = Repeat.in(line);
        if (session.written) {
            // The button below finishes the row, and the counters keep track inside it.
            currentStep = addText(box, line, 0, 0, false, false);
            currentStep.setPadding(0, Screen.dp(this, 8), 0, Screen.dp(this, 8));
            for (int i = 0; i < repeats.size(); i++) {
                String caption = repeats.get(i).caption(repeats);
                if (!caption.isEmpty()) {
                    Screen.addText(box, caption, 17, R.color.text, 8).setTextColor(look.soft);
                }
                addCounter(box, index, repeats, i);
            }
            addPictures(box, shown.lines.get(index));
            addFinish(box, index);
            return;
        }
        Place place = place(index);
        // The pictures for the step being worked are beside it. The others wait at the end of the row.
        List<Integer> beside = new ArrayList<>();
        for (int i = 0; i < line.steps.size(); i++) {
            Translation.Step step = line.steps.get(i);
            TextView view = addText(box, line, i, i + 1, false, false);
            int pad = Screen.dp(this, 5);
            view.setPadding(0, pad, pad, pad);
            if (i == place.step) {
                GradientDrawable here = new GradientDrawable();
                here.setColor(look.current);
                here.setCornerRadius(Screen.dp(this, 8));
                view.setBackground(here);
                view.setSelected(true);
                view.setContentDescription(getString(R.string.step_current, step.text));
                currentStep = view;
                beside = shown.steps.get(index).isEmpty() ? beside : shown.steps.get(index).get(i);
                addPictures(box, beside);
            } else if (place.isPassed(i)) {
                view.setTextColor(look.dim);
            }
            if (!step.header && !step.remark) {
                int target = i;
                view.setOnClickListener(tapped -> {
                    Place now = place(index);
                    move(index, now.step == target ? now.next() : now.to(target));
                });
            }
            for (int j = 0; j < repeats.size(); j++) {
                if (repeats.get(j).last == i) {
                    addCounter(box, index, repeats, j);
                }
            }
        }
        if (!line.count.isEmpty()) {
            addText(box, line, line.steps.size(), line.steps.size(), false, true);
        }
        List<Integer> others = new ArrayList<>(shown.lines.get(index));
        others.removeAll(beside);
        addPictures(box, others);
        addFinish(box, index);
    }

    /** What the big button will do. */
    private Place after(int row) {
        return session.written ? place(row).nextAsWritten() : place(row).next();
    }

    /** The row's note, and a quiet way to skip the rest of it. Left out when the big button does the same. */
    private void addFinish(LinearLayout box, int row) {
        addNote(box, row);
        if (!session.rowNotes.containsKey(String.valueOf(row))) {
            box.addView(quietLink(getString(R.string.note_add), () -> editNote(row)));
        }
        if (!after(row).isFinished()) {
            box.addView(quietLink(getString(R.string.mark_done, place(row).rowName()), () -> finishRow(row)));
        }
    }

    // ---- Pictures ----------------------------------------------------------------

    /** Adds small pictures side by side. Tapping one opens it larger. */
    private void addPictures(LinearLayout box, List<Integer> numbers) {
        if (numbers.isEmpty()) {
            return;
        }
        LinearLayout row = new LinearLayout(this);
        int height = Screen.dp(this, reading ? 150 : 120);
        for (int number : numbers) {
            Bitmap bitmap = album.small(number, height);
            if (bitmap == null) {
                continue;
            }
            Pictures.Picture picture = album.pictures.get(number);
            String name = (picture.label + " " + picture.caption).trim();
            int width = Math.min(Screen.dp(this, 260), Math.max(Screen.dp(this, 72), bitmap.getWidth() * height / Math.max(1, bitmap.getHeight())));
            LinearLayout one = new LinearLayout(this);
            one.setOrientation(LinearLayout.VERTICAL);
            one.setContentDescription(getString(R.string.picture_open, name.isEmpty() ? getString(R.string.picture_plain) : name));
            one.setOnClickListener(view -> showPicture(number, name));
            ImageView image = new ImageView(this);
            image.setImageBitmap(bitmap);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            one.addView(image, new LinearLayout.LayoutParams(width, height));
            if (!name.isEmpty()) {
                TextView caption = Screen.addText(one, name, 16, R.color.text, 4);
                caption.setLayoutParams(new LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT));
                if (reading) {
                    caption.setTextColor(look.soft);
                }
            }
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.setMarginEnd(Screen.dp(this, 12));
            row.addView(one, params);
        }
        HorizontalScrollView strip = new HorizontalScrollView(this);
        strip.addView(row);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = Screen.dp(this, 12);
        box.addView(strip, params);
    }

    private void showPicture(int number, String name) {
        ImageView image = new ImageView(this);
        image.setImageBitmap(album.large(number));
        image.setAdjustViewBounds(true);
        image.setContentDescription(name);
        int pad = Screen.dp(this, 12);
        image.setPadding(pad, pad, pad, 0);
        new AlertDialog.Builder(this).setTitle(name.isEmpty() ? null : name).setView(image).setPositiveButton(R.string.close, null).show();
    }

    private void pickPdf() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/pdf"), PICK_PDF);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.no_picker, Toast.LENGTH_LONG).show();
        }
    }

    /** Copies the PDF first, because access to it ends with this screen. */
    private void getPictures(Uri source) {
        File copy = new File(getCacheDir(), "pictures.pdf");
        new Thread(() -> {
            boolean copied = false;
            try (InputStream in = getContentResolver().openInputStream(source)) {
                copied = in != null && Files.copy(in, copy.toPath(), StandardCopyOption.REPLACE_EXISTING) > 0;
            } catch (IOException | RuntimeException e) {
                Log.w("Crochet", "Could not copy the PDF", e);
            }
            boolean ready = copied;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (ready) {
                    startActivityForResult(PicturesActivity.open(this, copy, session.id(), true), PICTURES);
                } else {
                    Toast.makeText(this, R.string.pictures_failed, Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    private TextView addText(LinearLayout box, Translation.Line line, int from, int to, boolean named, boolean counted) {
        boolean heading = line.type == Translation.LineType.HEADING;
        float size = reading ? 24 : 18;
        CharSequence text = session.written ? written(line, named) : styled(line, from, to, named, counted);
        TextView view = Screen.addText(box, text, heading ? size + 3 : size,
                heading ? R.color.accent : R.color.text, 0);
        view.setLineSpacing(0, 1.15f);
        if (reading) {
            view.setTextColor(look.ink);
        } else {
            view.setTextIsSelectable(true);
        }
        return view;
    }

    /** How many of a repeat are done, with buttons to correct it. */
    private void addCounter(LinearLayout box, int line, List<Repeat> repeats, int which) {
        Repeat repeat = repeats.get(which);
        int count = Repeat.counts(repeats, session.repeats.get(String.valueOf(line)))[which];
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        // A near miss must not do anything else.
        bar.setClickable(true);
        TextView status = new TextView(this);
        status.setText(repeat.status(count));
        status.setTextColor(look.ink);
        status.setTextSize(19);
        status.setTypeface(Typeface.DEFAULT_BOLD);
        bar.addView(status, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        for (int by : new int[] {-1, 1}) {
            boolean usable = by < 0 ? count > 0 : !repeat.isFull(count);
            Button button = counterButton();
            button.setText(by < 0 ? R.string.repeat_undo : R.string.repeat_add);
            button.setContentDescription(by < 0 ? getString(R.string.repeat_undo_label) : getString(R.string.repeat_add_label, repeat.status(count)));
            button.setEnabled(usable);
            button.setAlpha(usable ? 1f : 0.4f);
            button.setOnClickListener(view -> move(line, place(line).count(which, by)));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(Screen.dp(this, 56), Screen.dp(this, 52));
            size.setMarginStart(Screen.dp(this, 8));
            bar.addView(button, size);
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, Screen.dp(this, 8), 0, Screen.dp(this, 10));
        params.setMarginStart(session.written ? 0 : indent(result.lines.get(line)) * (repeat.depth + 1));
        box.addView(bar, params);
    }

    /** Room in front of each step. Numbered steps need more than bullets. */
    private int indent(Translation.Line line) {
        boolean numbered = false;
        for (Translation.Step step : line.steps) {
            numbered |= step.number > 0;
        }
        return Screen.dp(this, reading ? numbered ? 38 : 24 : numbered ? 30 : 22);
    }

    private Button counterButton() {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setTextSize(20);
        button.setTextColor(look.ink);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setStateListAnimator(null);
        button.setPadding(0, 0, 0, 0);
        button.setBackground(outline(look.paper));
        return button;
    }

    private GradientDrawable outline(int fill) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(Screen.dp(this, 12));
        shape.setStroke(Screen.dp(this, 2), look.ink);
        return shape;
    }

    private GradientDrawable card(boolean next) {
        GradientDrawable card = new GradientDrawable();
        card.setColor(reading ? look.card : getColor(R.color.card));
        card.setCornerRadius(Screen.dp(this, 14));
        if (next) {
            card.setStroke(Screen.dp(this, 3), look.ink);
        }
        return card;
    }

    /** The line as the designer wrote it, with a row's name on top. */
    private CharSequence written(Translation.Line line, boolean named) {
        SpannableStringBuilder text = new SpannableStringBuilder();
        if (named && !line.mark.isEmpty()) {
            text.append(line.mark);
            span(text, new StyleSpan(Typeface.BOLD), 0);
            span(text, new RelativeSizeSpan(1.15f), 0);
            notYours(text, line);
            text.append(line.written.isEmpty() ? "" : "\n");
        }
        text.append(line.type == Translation.LineType.ITEM ? "\u2022 " : "").append(line.written);
        if (!line.behind.isEmpty()) {
            // The rows this one points back to, so that nobody has to look for them.
            int start = text.length();
            text.append('\n').append(line.behind);
            span(text, new StyleSpan(Typeface.ITALIC), start);
        }
        return text;
    }

    private void notYours(SpannableStringBuilder text, Translation.Line line) {
        if (line.otherSize) {
            int start = text.length();
            text.append(getString(R.string.not_your_size));
            span(text, new ForegroundColorSpan(reading ? look.soft : getColor(R.color.text_secondary)), start);
        }
    }

    /** The row's name, then one step to a line, then its stitch count. */
    private CharSequence styled(Translation.Line line, int from, int to, boolean named, boolean counted) {
        SpannableStringBuilder text = new SpannableStringBuilder();
        int soft = reading ? look.soft : getColor(R.color.text_secondary);
        int highlight = reading ? look.highlight : getColor(R.color.highlight);
        boolean listed = line.type == Translation.LineType.ROW || line.type == Translation.LineType.ITEM;
        if (named && !line.label.isEmpty()) {
            text.append(line.label);
            span(text, new StyleSpan(Typeface.BOLD), 0);
            span(text, new RelativeSizeSpan(1.15f), 0);
            notYours(text, line);
        }
        for (Translation.Step step : line.steps.subList(from, to)) {
            if (text.length() > 0) {
                text.append('\n');
            }
            int start = text.length();
            text.append(step.text);
            for (int[] mark : step.marks) {
                text.setSpan(new BackgroundColorSpan(highlight), start + mark[0], start + mark[1],
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (step.header || line.type == Translation.LineType.HEADING) {
                span(text, new StyleSpan(Typeface.BOLD), start);
            }
            if (step.remark) {
                span(text, new StyleSpan(Typeface.ITALIC), start);
                span(text, new ForegroundColorSpan(soft), start);
                if (step.depth > 0) {
                    span(text, new RelativeSizeSpan(0.72f), start);
                    span(text, new StepMargin("", indent(line), step.depth), start);
                }
            }
            if (step.soFar > 0) {
                int total = text.length();
                text.append("  ").append(getString(R.string.so_far, step.soFar).replace(' ', '\u00A0'));
                span(text, new RelativeSizeSpan(0.72f), total);
                span(text, new ForegroundColorSpan(soft), total);
            }
            if (listed && !step.remark) {
                String mark = step.number > 0 ? step.number + "." : "\u2022";
                span(text, new StepMargin(mark, indent(line), step.depth), start);
            }
        }
        if (counted && !line.count.isEmpty()) {
            int start = text.length();
            text.append(start == 0 ? "(" : "\n(").append(line.count).append(')');
            span(text, new RelativeSizeSpan(0.85f), start);
            span(text, new ForegroundColorSpan(soft), start);
        }
        return text;
    }

    private static void span(SpannableStringBuilder text, Object style, int start) {
        text.setSpan(style, start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    // ---- Keeping your place ----------------------------------------------------

    /** One row and the choice of row as they were before a tap. */
    private static final class Before {
        int row;
        boolean done;
        String counts;
        String step;
        int working;
    }

    // ---- Reading aloud -----------------------------------------------------------

    private boolean isAloud() {
        return getSharedPreferences(DISPLAY, MODE_PRIVATE).getBoolean(ALOUD, false);
    }

    /** Says the row or step that the user is on. */
    private void say(int finished, int row, boolean fresh, boolean asWritten) {
        if (speaker == null) {
            // The terms decide the accent, not the words.
            speaker = new Speaker(this, session.likelyTerms() == Terms.UK ? Locale.UK : Locale.US,
                    () -> {
                        // Said once, not at every step.
                        getSharedPreferences(DISPLAY, MODE_PRIVATE).edit().putBoolean(ALOUD, false).apply();
                        Toast.makeText(this, R.string.no_voice, Toast.LENGTH_LONG).show();
                    });
        }
        speaker.say(Speech.arrive(result.lines, finished, row, row < 0 ? null : place(row), fresh, asWritten,
                row < 0 ? "" : RowNotes.text(session.rowNotes.get(String.valueOf(row)))));
    }

    /** Says the current step again, with the start of the row if nothing in it has been done. */
    private void sayAgain() {
        if (progress.next >= 0) {
            String key = String.valueOf(progress.next);
            boolean fresh = session.written || !session.places.containsKey(key) && !session.repeats.containsKey(key);
            say(-1, progress.next, fresh, session.written);
        }
    }

    private Place place(int row) {
        String key = String.valueOf(row);
        return Place.of(result.lines.get(row), session.places.get(key), session.repeats.get(key));
    }

    private void remember(int row) {
        String key = String.valueOf(row);
        Before before = new Before();
        before.row = row;
        before.done = session.done.contains(row);
        before.counts = session.repeats.get(key);
        before.step = session.places.get(key);
        before.working = session.working;
        history.addLast(before);
        if (history.size() > 200) {
            history.removeFirst();
        }
    }

    private void move(int row, Place place) {
        remember(row);
        String key = String.valueOf(row);
        put(session.repeats, key, place.counts);
        if (place.isFinished()) {
            session.places.remove(key);
            session.done.add(row);
            session.working = -1;
        } else {
            session.places.put(key, String.valueOf(place.step));
            session.working = row;
        }
        changed(row);
    }

    private void finishRow(int row) {
        remember(row);
        session.places.remove(String.valueOf(row));
        session.done.add(row);
        session.working = -1;
        changed(row);
    }

    /** Makes a row the one being worked. A finished row is opened again. */
    private void workOn(int row) {
        remember(row);
        if (session.done.remove(row)) {
            session.repeats.remove(String.valueOf(row));
        }
        session.working = row;
        changed(row);
    }

    private void undo() {
        Before before = history.pollLast();
        if (before == null) {
            return;
        }
        String key = String.valueOf(before.row);
        if (before.done) {
            session.done.add(before.row);
        } else {
            session.done.remove(before.row);
        }
        put(session.repeats, key, before.counts);
        put(session.places, key, before.step);
        session.working = before.working;
        changed(before.row);
    }

    private static void put(Map<String, String> map, String key, String value) {
        if (value == null || value.isEmpty()) {
            map.remove(key);
        } else {
            map.put(key, value);
        }
    }

    private void changed(int row) {
        session.save(this);
        // Felt without looking up from the yarn.
        root.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        int last = progress.next;
        showProgress(row, last);
        if (isAloud()) {
            boolean finished = row == last && progress.next != last && session.done.contains(row);
            say(finished ? row : -1, progress.next, progress.next != last, session.written);
        }
        // The new views have no position until they are laid out.
        scroll.post(this::follow);
    }

    /** Scrolls only if the current step is out of view, or the row has just changed. */
    private void follow() {
        if (currentStep == null || progress.next < 0) {
            return;
        }
        View box = viewOf(progress.next);
        int step = lines.getTop() + box.getTop() + currentStep.getTop();
        int top = scroll.getScrollY();
        // With its pictures, if there are any.
        View after = ((LinearLayout) box).getChildAt(((LinearLayout) box).indexOfChild(currentStep) + 1);
        int height = after instanceof HorizontalScrollView ? after.getBottom() - currentStep.getTop() : currentStep.getHeight();
        boolean seen = step > top + Screen.dp(this, 56) && step + height < top + scroll.getHeight() - Screen.dp(this, 24);
        if (!seen) {
            int start = lines.getTop() + topOf(progress.next) - Screen.dp(this, 8);
            boolean fits = step + height - start < scroll.getHeight() - Screen.dp(this, 24);
            scroll.smoothScrollTo(0, Math.max(0, fits ? start : step - Screen.dp(this, 90)));
        }
    }

    private View viewOf(int index) {
        // The note about British terms is only shown outside reading mode.
        return lines.getChildAt(index + (hasUkNote() ? 1 : 0));
    }

    private boolean hasUkNote() {
        return !reading && !session.written && session.terms == Terms.UK;
    }

    private String nameOf(Translation.Line line) {
        return session.written && !line.mark.isEmpty() ? line.mark : line.label;
    }

    private void showProgress() {
        showProgress(-1, -1);
    }

    /** Updates the counter and redraws the rows that changed, or every row if none is given. */
    private void showProgress(int changed, int last) {
        progress = new Progress(result.lines, session.done, session.working);
        session.summary = progress.total == 0 ? "" : progress.byCount;
        session.here = progress.total == 0 ? "" : progress.here;
        session.doneRows = progress.done;
        session.totalRows = progress.total;
        counter.setText(byRow ? progress.byRow : progress.byCount);
        ((TextView) findViewById(R.id.place)).setText(session.here);
        ((Button) findViewById(R.id.read)).setText(progress.next < 0 ? R.string.look_again
                : session.isStarted() ? R.string.keep_going : R.string.start_pattern);
        bar.setMax(Math.max(1, progress.total));
        bar.setProgress(progress.done);
        findViewById(R.id.reading_help).setVisibility(progress.done > 0 ? View.GONE : View.VISIBLE);
        findViewById(R.id.tracker).setVisibility(progress.total == 0 ? View.GONE : View.VISIBLE);
        if (!reading) {
            return;
        }
        currentStep = null;
        for (int i = 0; i < result.lines.size(); i++) {
            if (result.lines.get(i).rows > 0 && (changed < 0 || i == changed || i == last || i == progress.next)) {
                fillRow(i);
            }
        }
        boolean open = progress.next >= 0;
        forward.setEnabled(open);
        forward.setAlpha(open ? 1f : 0.4f);
        forward.setText(open ? place(progress.next).action(after(progress.next)) : getString(R.string.all_done));
        undo.setEnabled(!history.isEmpty());
        undo.setAlpha(history.isEmpty() ? 0.4f : 1f);
        if (progress.total == 0) {
            findViewById(R.id.reading_footer).setVisibility(View.GONE);
        }
    }

    /** Where to scroll for a row: to the notes above it, unless they would push the row itself away. */
    private int topOf(int row) {
        int first = row;
        while (first > 0 && result.lines.get(first - 1).rows == 0 && !result.lines.get(first - 1).otherSize) {
            first--;
        }
        int top = viewOf(row).getTop();
        return top - viewOf(first).getTop() < scroll.getHeight() / 3 ? viewOf(first).getTop() : top;
    }

    private void goToNext(boolean smooth) {
        if (progress.next < 0) {
            return;
        }
        int top = Math.max(0, lines.getTop() + topOf(progress.next) - Screen.dp(this, 8));
        if (smooth) {
            scroll.smoothScrollTo(0, top);
        } else {
            scroll.scrollTo(0, top);
        }
    }

    /** Keeps a long row's name in view after its first line has scrolled away. */
    private void showHere() {
        View row = reading && progress != null && progress.next >= 0 ? viewOf(progress.next) : null;
        int seen = scroll.getScrollY() - lines.getTop();
        boolean away = row != null && row.getHeight() > 0 && (row.getBottom() < seen || row.getTop() > seen + scroll.getHeight());
        myRow.setVisibility(away ? View.VISIBLE : View.GONE);
        String name = "";
        int top = scroll.getScrollY() - lines.getTop();
        for (int i = 0; reading && i < result.lines.size(); i++) {
            View view = viewOf(i);
            if (view != null && result.lines.get(i).rows > 0
                    && view.getTop() + Screen.dp(this, 30) < top && view.getBottom() > top) {
                name = nameOf(result.lines.get(i));
                break;
            }
        }
        if (!name.contentEquals(here.getText())) {
            here.setText(name);
            // Laid over the text, so that showing it does not move the page.
            here.setVisibility(name.isEmpty() ? View.GONE : View.VISIBLE);
        }
    }
}
