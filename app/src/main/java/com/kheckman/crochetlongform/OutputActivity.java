package com.kheckman.crochetlongform;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.kheckman.crochetlongform.core.Progress;
import com.kheckman.crochetlongform.core.Repeat;
import com.kheckman.crochetlongform.core.Terms;
import com.kheckman.crochetlongform.core.Translation;

import java.util.Collections;
import java.util.List;

/** The finished pattern, with a large-text mode for following along while crocheting. */
public final class OutputActivity extends Activity {
    private static final String READING = "reading";
    private static final int DIM = 0xFF8C8C8C;
    private static final int SOFT = 0xFFD0D0D0;
    private static final int DISPLAY_CARD = 0xFF1A1A1A;
    private static final String DISPLAY = "display";
    private static final String BY_ROW = "counter_by_row";
    private static final int READING_HIGHLIGHT = 0xFF6B5200;

    private Session session;
    private Translation result;
    private boolean reading;
    private View root;
    private ScrollView scroll;
    private LinearLayout lines;
    private TextView counter;
    private TextView here;
    private ProgressBar bar;
    private Progress progress;
    private boolean byRow;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = Session.load(this);
        result = session == null ? null : session.translate(this);
        if (result == null || !result.issues.isEmpty()) {
            if (result != null) {
                openReview(Session.STEP_CHECK);
            }
            finish();
            return;
        }
        int text = result.plainText().hashCode();
        if (session.doneFor != text) {
            session.done.clear();
            session.repeats.clear();
            session.doneFor = text;
        }

        setContentView(R.layout.activity_output);
        root = findViewById(R.id.root);
        scroll = findViewById(R.id.scroll);
        lines = findViewById(R.id.lines);
        counter = findViewById(R.id.counter);
        here = findViewById(R.id.here);
        bar = findViewById(R.id.bar);
        byRow = getSharedPreferences(DISPLAY, MODE_PRIVATE).getBoolean(BY_ROW, false);
        counter.setOnClickListener(view -> {
            byRow = !byRow;
            getSharedPreferences(DISPLAY, MODE_PRIVATE).edit().putBoolean(BY_ROW, byRow).apply();
            showProgress();
        });
        findViewById(R.id.my_row).setOnClickListener(view -> goToNext(true));
        scroll.setOnScrollChangeListener((view, x, y, oldX, oldY) -> showHere());
        Screen.keepClearOfSystemBars(root);
        findViewById(R.id.copy).setOnClickListener(view -> copy());
        findViewById(R.id.share).setOnClickListener(view -> share());
        findViewById(R.id.review).setOnClickListener(view -> {
            openReview(Session.STEP_SOURCE);
            finish();
        });
        findViewById(R.id.read).setOnClickListener(view -> setReading(true));
        findViewById(R.id.leave).setOnClickListener(view -> setReading(false));
        setReading(savedInstanceState != null && savedInstanceState.getBoolean(READING));
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(READING, reading);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (reading) {
            setReading(false);
        } else {
            super.onBackPressed();
        }
    }

    private void openReview(int step) {
        session.step = step;
        session.generated = false;
        session.save(this);
        startActivity(new Intent(this, ReviewActivity.class));
    }

    // ---- Sharing ---------------------------------------------------------------

    private String fullText() {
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

    private void setReading(boolean on) {
        reading = on;
        root.setBackgroundColor(on ? Color.BLACK : getColor(R.color.background));
        findViewById(R.id.normal_header).setVisibility(on ? View.GONE : View.VISIBLE);
        findViewById(R.id.reading_header).setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            // Dark icons would vanish on the black background.
            boolean night = (getResources().getConfiguration().uiMode
                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.setSystemBarsAppearance(on || night ? 0 : light, light);
            }
        }

        lines.removeAllViews();
        if (!on && session.terms == Terms.UK) {
            Screen.addText(lines, getString(R.string.uk_note), 16, R.color.text_secondary, 12);
        }
        boolean marked = false;
        for (int i = 0; i < result.lines.size(); i++) {
            Translation.Line line = result.lines.get(i);
            addLine(line, i);
            marked |= line.hasMarks();
        }
        if (!on && marked) {
            Screen.addText(lines, getString(R.string.kept_help), 16, R.color.text_secondary, 20);
        }
        showProgress();
        // Return to the row being worked.
        scroll.post(() -> {
            if (reading && progress.done > 0) {
                goToNext(false);
            } else {
                scroll.scrollTo(0, 0);
            }
            showHere();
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

        List<Repeat> repeats = reading ? Repeat.in(line) : Collections.emptyList();
        int from = 0;
        for (int i = 0; i < repeats.size(); i++) {
            Repeat repeat = repeats.get(i);
            if (repeat.last >= from) {
                addText(box, line, from, repeat.last + 1);
                from = repeat.last + 1;
            }
            addCounter(box, index, repeats, i);
        }
        if (from == 0 || from < line.steps.size() || !line.count.isEmpty()) {
            addText(box, line, from, line.steps.size());
        }
        if (reading && line.rows > 0) {
            box.setOnClickListener(clicked -> toggle(index));
        }
    }

    private void addText(LinearLayout box, Translation.Line line, int from, int to) {
        boolean heading = line.type == Translation.LineType.HEADING;
        float size = reading ? 24 : 18;
        boolean last = to == line.steps.size();
        TextView view = Screen.addText(box, styled(line, from, to, last), heading ? size + 3 : size,
                heading ? R.color.accent : R.color.text, 0);
        view.setLineSpacing(0, 1.15f);
        if (reading) {
            view.setTextColor(Color.WHITE);
        } else {
            view.setTextIsSelectable(true);
        }
    }

    /** A wide button that counts one repeat, with a small one to take it back. */
    private void addCounter(LinearLayout box, int line, List<Repeat> repeats, int which) {
        LinearLayout bar = new LinearLayout(this);
        bar.setBaselineAligned(false);
        // A near miss must not tick off the row.
        bar.setClickable(true);
        Button add = counterButton();
        Button undo = counterButton();
        undo.setText(R.string.repeat_undo);
        undo.setContentDescription(getString(R.string.repeat_undo_label));
        int height = Screen.dp(this, 56);
        bar.addView(add, new LinearLayout.LayoutParams(0, height, 1));
        LinearLayout.LayoutParams small = new LinearLayout.LayoutParams(Screen.dp(this, 60), height);
        small.setMarginStart(Screen.dp(this, 10));
        bar.addView(undo, small);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, Screen.dp(this, 8), 0, Screen.dp(this, 10));
        params.setMarginStart(Screen.dp(this, 38) * (repeats.get(which).depth + 1));
        box.addView(bar, params);

        Runnable show = () -> {
            int count = Repeat.counts(repeats, session.repeats.get(String.valueOf(line)))[which];
            Repeat repeat = repeats.get(which);
            boolean full = repeat.isFull(count);
            add.setText(full ? "\u2713  " + repeat.text(count) : "+1    " + repeat.text(count));
            add.setContentDescription(full ? repeat.text(count) : getString(R.string.repeat_add_label, repeat.text(count)));
            add.setBackground(outline(full ? Color.WHITE : Color.BLACK));
            add.setTextColor(full ? Color.BLACK : Color.WHITE);
            undo.setAlpha(count == 0 ? 0.4f : 1f);
        };
        bar.setTag(show);
        show.run();
        add.setOnClickListener(view -> count(box, line, repeats, which, 1));
        undo.setOnClickListener(view -> count(box, line, repeats, which, -1));
    }

    private Button counterButton() {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setTextSize(20);
        button.setTextColor(Color.WHITE);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setStateListAnimator(null);
        button.setPadding(0, 0, 0, 0);
        button.setBackground(outline(Color.BLACK));
        return button;
    }

    private GradientDrawable outline(int fill) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(Screen.dp(this, 12));
        shape.setStroke(Screen.dp(this, 2), Color.WHITE);
        return shape;
    }

    private void count(LinearLayout box, int line, List<Repeat> repeats, int which, int by) {
        String key = String.valueOf(line);
        session.repeats.put(key, Repeat.change(repeats, session.repeats.get(key), which, by));
        session.save(this);
        // Felt without looking up from the yarn.
        box.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        for (int i = 0; i < box.getChildCount(); i++) {
            Object show = box.getChildAt(i).getTag();
            if (show instanceof Runnable) {
                ((Runnable) show).run();
            }
        }
    }

    private GradientDrawable card(boolean next) {
        GradientDrawable card = new GradientDrawable();
        card.setColor(reading ? DISPLAY_CARD : getColor(R.color.card));
        card.setCornerRadius(Screen.dp(this, 14));
        if (next) {
            card.setStroke(Screen.dp(this, 3), Color.WHITE);
        }
        return card;
    }

    /** The row's name, then one step to a line, then its stitch count. */
    private CharSequence styled(Translation.Line line, int from, int to, boolean last) {
        SpannableStringBuilder text = new SpannableStringBuilder();
        int soft = reading ? SOFT : getColor(R.color.text_secondary);
        int highlight = reading ? READING_HIGHLIGHT : getColor(R.color.highlight);
        boolean listed = line.type == Translation.LineType.ROW || line.type == Translation.LineType.ITEM;
        if (from == 0 && !line.label.isEmpty()) {
            text.append(line.label);
            span(text, new StyleSpan(Typeface.BOLD), 0);
            span(text, new RelativeSizeSpan(1.15f), 0);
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
                    span(text, new StepMargin("", Screen.dp(this, reading ? 38 : 30), step.depth), start);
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
                span(text, new StepMargin(mark, Screen.dp(this, reading ? 38 : 30), step.depth), start);
            }
        }
        if (last && !line.count.isEmpty()) {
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

    private void toggle(int index) {
        boolean added = !session.done.remove(index);
        if (added) {
            session.done.add(index);
        }
        session.save(this);
        showProgress();
        if (added) {
            goToNext(true);
        }
    }

    private View viewOf(int index) {
        // The note about British terms is only shown outside reading mode.
        return lines.getChildAt(index + (!reading && session.terms == Terms.UK ? 1 : 0));
    }

    private void showProgress() {
        progress = new Progress(result.lines, session.done);
        counter.setText(byRow ? progress.byRow : progress.byCount);
        bar.setMax(Math.max(1, progress.total));
        bar.setProgress(progress.done);
        findViewById(R.id.reading_help).setVisibility(progress.done > 0 ? View.GONE : View.VISIBLE);
        findViewById(R.id.tracker).setVisibility(progress.total == 0 ? View.GONE : View.VISIBLE);
        if (!reading) {
            return;
        }
        for (int i = 0; i < result.lines.size(); i++) {
            if (result.lines.get(i).rows == 0) {
                continue;
            }
            LinearLayout box = (LinearLayout) viewOf(i);
            boolean done = session.done.contains(i);
            for (int j = 0; j < box.getChildCount(); j++) {
                View child = box.getChildAt(j);
                if (child instanceof TextView) {
                    TextView view = (TextView) child;
                    view.setTextColor(done ? DIM : Color.WHITE);
                    view.setPaintFlags(done ? view.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG
                            : view.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);
                } else {
                    // A finished row needs no counters.
                    child.setVisibility(done ? View.GONE : View.VISIBLE);
                }
            }
            box.setSelected(done);
            box.setBackground(card(i == progress.next));
        }
    }

    private void goToNext(boolean smooth) {
        if (progress.next < 0) {
            return;
        }
        int top = Math.max(0, lines.getTop() + viewOf(progress.next).getTop() - Screen.dp(this, 8));
        if (smooth) {
            scroll.smoothScrollTo(0, top);
        } else {
            scroll.scrollTo(0, top);
        }
    }

    /** Keeps a long row's name in view after its first line has scrolled away. */
    private void showHere() {
        String name = "";
        int top = scroll.getScrollY() - lines.getTop();
        for (int i = 0; reading && i < result.lines.size(); i++) {
            View view = viewOf(i);
            if (view != null && result.lines.get(i).rows > 0
                    && view.getTop() + Screen.dp(this, 30) < top && view.getBottom() > top) {
                name = result.lines.get(i).label;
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
