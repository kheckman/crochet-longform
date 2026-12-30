package com.kheckman.crochetlongform;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.StyleSpan;
import android.view.View;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.kheckman.crochetlongform.core.Terms;
import com.kheckman.crochetlongform.core.Translation;

/** The finished pattern, with a large-text mode for following along while crocheting. */
public final class OutputActivity extends Activity {
    private static final String READING = "reading";
    private static final int DIM = 0xFF8C8C8C;
    private static final int READING_HIGHLIGHT = 0xFF6B5200;

    private Session session;
    private Translation result;
    private boolean reading;
    private View root;
    private ScrollView scroll;
    private LinearLayout lines;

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
            session.doneFor = text;
        }

        setContentView(R.layout.activity_output);
        root = findViewById(R.id.root);
        scroll = findViewById(R.id.scroll);
        lines = findViewById(R.id.lines);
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
        View current = null;
        for (int i = 0; i < result.lines.size(); i++) {
            Translation.Line line = result.lines.get(i);
            TextView view = addLine(line, i);
            marked |= !line.marks.isEmpty();
            if (on && current == null && line.type != Translation.LineType.HEADING && !session.done.contains(i)) {
                current = view;
            }
        }
        if (!on && marked) {
            Screen.addText(lines, getString(R.string.kept_help), 16, R.color.text_secondary, 20);
        }
        // Return to the first unfinished step.
        View target = session.done.isEmpty() ? null : current;
        scroll.post(() -> scroll.scrollTo(0, target == null ? 0
                : Math.max(0, lines.getTop() + target.getTop() - Screen.dp(this, 80))));
    }

    private TextView addLine(Translation.Line line, int index) {
        boolean heading = line.type == Translation.LineType.HEADING;
        float size = reading ? 26 : 18;
        TextView view = Screen.addText(lines, styled(line), heading ? size + 3 : size,
                heading ? R.color.accent : R.color.text, heading ? 28 : reading ? 10 : 16);
        if (reading) {
            view.setTextColor(Color.WHITE);
            int pad = Screen.dp(this, 10);
            view.setPadding(0, pad, 0, pad);
            if (!heading) {
                view.setOnClickListener(clicked -> toggle(view, index));
                showDone(view, index);
            }
        } else {
            view.setTextIsSelectable(true);
        }
        return view;
    }

    private CharSequence styled(Translation.Line line) {
        SpannableString text = new SpannableString(line.text);
        if (line.type == Translation.LineType.HEADING) {
            text.setSpan(new StyleSpan(Typeface.BOLD), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        } else if (line.type == Translation.LineType.ROW) {
            int label = line.text.indexOf(':');
            text.setSpan(new StyleSpan(Typeface.BOLD), 0, label < 0 ? text.length() : label + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        int highlight = reading ? READING_HIGHLIGHT : getColor(R.color.highlight);
        for (int[] mark : line.marks) {
            text.setSpan(new BackgroundColorSpan(highlight), mark[0], mark[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return text;
    }

    private void toggle(TextView view, int index) {
        if (!session.done.remove(index)) {
            session.done.add(index);
        }
        session.save(this);
        showDone(view, index);
    }

    private void showDone(TextView view, int index) {
        boolean done = session.done.contains(index);
        view.setTextColor(done ? DIM : Color.WHITE);
        view.setPaintFlags(done ? view.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG
                : view.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);
        view.setSelected(done);
    }
}
