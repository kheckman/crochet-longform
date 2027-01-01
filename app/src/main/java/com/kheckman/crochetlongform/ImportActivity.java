package com.kheckman.crochetlongform;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.kheckman.crochetlongform.core.ImportSite;

/** How to bring in a pattern from each kind of site. Finishes with RESULT_OK when the user wants to choose a PDF. */
public final class ImportActivity extends Activity {
    /** The name of an {@link ImportSite} whose link was opened, so its steps come first. */
    static final String SITE = "site";

    private LinearLayout guides;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_import);
        ScrollView root = findViewById(R.id.root);
        Screen.keepClearOfSystemBars(root);
        guides = findViewById(R.id.guides);
        findViewById(R.id.pick_pdf).setOnClickListener(view -> {
            setResult(RESULT_OK);
            finish();
        });
        findViewById(R.id.back).setOnClickListener(view -> finish());

        String opened = getIntent().getStringExtra(SITE);
        if (opened != null) {
            ImportSite first = ImportSite.valueOf(opened);
            ((TextView) findViewById(R.id.intro)).setText(R.string.import_link);
            add(first);
            for (ImportSite site : ImportSite.values()) {
                if (site != first) {
                    add(site);
                }
            }
            addBlogs();
        } else {
            addBlogs();
            for (ImportSite site : ImportSite.values()) {
                add(site);
            }
        }
    }

    private void add(ImportSite site) {
        switch (site) {
            case RAVELRY:
                add(R.string.import_ravelry, R.string.import_ravelry_note, R.string.import_ravelry_1,
                        R.string.import_ravelry_2, R.string.import_ravelry_3, R.string.import_choose);
                break;
            case ETSY:
                add(R.string.import_etsy, R.string.import_etsy_note, R.string.import_etsy_1,
                        R.string.import_etsy_2, R.string.import_etsy_3, R.string.import_choose);
                break;
            case RIBBLR:
                add(R.string.import_ribblr, R.string.import_ribblr_note);
                break;
        }
    }

    private void addBlogs() {
        add(R.string.import_blog, R.string.import_blog_note, R.string.import_blog_1, R.string.import_blog_2);
    }

    private void add(int title, int note, int... steps) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.card);
        int space = Screen.dp(this, 20);
        card.setPadding(space, space, space, space);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = Screen.dp(this, 16);
        guides.addView(card, params);

        TextView heading = Screen.addText(card, getString(title), 20, R.color.text, 0);
        heading.setTypeface(heading.getTypeface(), android.graphics.Typeface.BOLD);
        for (int i = 0; i < steps.length; i++) {
            String number = (i + 1) + ".  ";
            Screen.addText(card, number + getString(steps[i]), 17, R.color.text, 10);
        }
        Screen.addText(card, getString(note), 16, steps.length == 0 ? R.color.text : R.color.text_secondary, 10);
    }
}
