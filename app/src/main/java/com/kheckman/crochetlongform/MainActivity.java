package com.kheckman.crochetlongform;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.format.DateUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.kheckman.crochetlongform.core.ImportSite;
import com.kheckman.crochetlongform.core.PdfText;
import com.kheckman.crochetlongform.core.SharedText;
import com.kheckman.crochetlongform.core.WebPage;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Home screen: receives shared items and offers the same inputs inside the app. */
public final class MainActivity extends Activity {
    private static final int PICK_FILES = 1;
    private static final int IMPORT = 4;
    private static final int PICTURES = 5;
    private static final int TAKE_PHOTO = 3;
    private static final int PREVIEW_TEXT = 1500;
    private static final String HANDLED = "handled";
    private static final String PAGE = "page";
    private static final String CARD = "card";
    private static final String STAMP = "stamp";
    /** Patterns shown on the home page. The rest are under My patterns. */
    private static final int MOST_SHOWN = 5;

    /** What the screen shows. Everything about adding a pattern stays off the home page. */
    private enum Page { HOME, ADD, WEBSITE, TEXT }

    /** One thread for the whole app, so two shares can never write the inbox at once. */
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private interface Loader {
        Received load() throws IOException, Inbox.UnusableException;
    }

    private Inbox inbox;
    private boolean intentHandled;
    /** Goes up with each request, so a slow old result cannot replace a newer one. */
    private int request;

    private ScrollView root;
    private View card;
    private View progress;
    private View clear;
    private Button review;
    private TextView heading;
    private TextView detail;
    private TextView note;
    private LinearLayout previews;
    private EditText input;
    private EditText address;
    private LinearLayout home;
    private LinearLayout choices;
    private Page page = Page.HOME;
    /** The current pattern when this screen was last seen, to notice that one has been added. */
    private String stamp = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        root = findViewById(R.id.root);
        card = findViewById(R.id.card);
        progress = findViewById(R.id.progress);
        clear = findViewById(R.id.clear);
        review = findViewById(R.id.review);
        heading = findViewById(R.id.heading);
        detail = findViewById(R.id.detail);
        note = findViewById(R.id.note);
        previews = findViewById(R.id.previews);
        input = findViewById(R.id.input);
        Screen.keepClearOfSystemBars(root);

        inbox = new Inbox(this);
        clear.setOnClickListener(view -> clearInbox());
        home = findViewById(R.id.home);
        choices = findViewById(R.id.choices);
        address = findViewById(R.id.address);
        findViewById(R.id.back).setOnClickListener(view -> back());
        findViewById(R.id.use_text).setOnClickListener(view -> useTypedText());
        findViewById(R.id.paste_text).setOnClickListener(view -> paste(input));
        findViewById(R.id.paste_link).setOnClickListener(view -> paste(address));
        findViewById(R.id.open_link).setOnClickListener(view -> useAddress());
        findViewById(R.id.from_site).setOnClickListener(view -> showImport(null));
        addChoices();

        if (savedInstanceState != null) {
            stamp = savedInstanceState.getString(STAMP, "");
        }
        intentHandled = savedInstanceState != null && savedInstanceState.getBoolean(HANDLED);
        boolean fromRecents = (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0;
        if (!intentHandled && !fromRecents && IncomingShare.isShare(getIntent())) {
            receive(getIntent());
        } else {
            intentHandled = true;
            go(savedInstanceState == null ? Page.HOME : Page.valueOf(savedInstanceState.getString(PAGE, Page.HOME.name())));
            if (savedInstanceState != null && savedInstanceState.getBoolean(CARD)) {
                showLast();
            }
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (page == Page.HOME) {
            super.onBackPressed();
        } else {
            back();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Session session = Session.load(this);
        String now = session == null ? "" : session.stamp();
        if (!now.equals(stamp) && intentHandled) {
            // A pattern was added or worked on, so the page for adding one has done its job.
            page = Page.HOME;
            card.setVisibility(View.GONE);
        }
        stamp = now;
        go(page);
        suggestBackup();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (IncomingShare.isShare(intent)) {
            setIntent(intent);
            intentHandled = false;
            receive(intent);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(HANDLED, intentHandled);
        outState.putString(PAGE, page.name());
        outState.putString(STAMP, stamp);
        outState.putBoolean(CARD, card.getVisibility() == View.VISIBLE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == TAKE_PHOTO) {
            photoTaken();
        } else if (requestCode == PICK_FILES && resultCode == RESULT_OK && data != null) {
            receive(data);
        } else if (requestCode == IMPORT && resultCode == RESULT_OK) {
            pick("application/pdf", false);
        } else if (requestCode == PICTURES) {
            // With or without pictures, go on to the pattern.
            openSession();
        }
    }

    // ---- Pages -----------------------------------------------------------------

    private void go(Page next) {
        boolean moved = next != page;
        page = next;
        findViewById(R.id.app_name).setVisibility(page == Page.HOME ? View.VISIBLE : View.GONE);
        findViewById(R.id.back).setVisibility(page == Page.HOME ? View.GONE : View.VISIBLE);
        home.setVisibility(page == Page.HOME ? View.VISIBLE : View.GONE);
        findViewById(R.id.add_page).setVisibility(page == Page.ADD ? View.VISIBLE : View.GONE);
        findViewById(R.id.website_page).setVisibility(page == Page.WEBSITE ? View.VISIBLE : View.GONE);
        findViewById(R.id.text_page).setVisibility(page == Page.TEXT ? View.VISIBLE : View.GONE);
        if (page == Page.HOME) {
            showHome();
        }
        if (moved) {
            root.scrollTo(0, 0);
        }
    }

    private void back() {
        if (page == Page.ADD) {
            // Stops anything still loading from opening later.
            request++;
            card.setVisibility(View.GONE);
        }
        input.clearFocus();
        address.clearFocus();
        go(page == Page.ADD ? Page.HOME : Page.ADD);
    }

    /** Continue something, pick something saved, or add something new. */
    private void showHome() {
        home.removeAllViews();
        List<Session> all = Session.all(this);
        TextView title = Screen.addText(home, getString(all.isEmpty() ? R.string.welcome : R.string.welcome_back), 30, R.color.accent, 0);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        if (all.isEmpty()) {
            Screen.addText(home, getString(R.string.welcome_text), 18, R.color.text, 8);
            button(R.style.Button_Primary, R.string.add_pattern, 24, () -> go(Page.ADD));
            Screen.addText(home, getString(R.string.add_from), 16, R.color.text, 8).setGravity(Gravity.CENTER_HORIZONTAL);
            button(R.style.Button_Secondary, R.string.try_sample, 16, () -> review(Session.sample()));
            Screen.addText(home, getString(R.string.promise), 16, R.color.text, 28);
        } else {
            List<Session> open = new ArrayList<>(all);
            open.removeIf(Session::isFinished);
            if (open.isEmpty()) {
                Screen.addText(home, getString(R.string.none_open), 18, R.color.text, 8);
            }
            for (int i = 0; i < Math.min(MOST_SHOWN, open.size()); i++) {
                addPattern(open.get(i), i == 0);
            }
            button(open.isEmpty() ? R.style.Button_Primary : R.style.Button_Secondary, R.string.add_new, 20, () -> go(Page.ADD));
            addLink(all.size() == 1 ? getString(R.string.patterns_title) : getString(R.string.see_all, all.size()), null, 16,
                    () -> startActivity(new Intent(this, PatternsActivity.class)));
            addLink(getString(R.string.backup_row), backupState(), 0, () -> startActivity(new Intent(this, BackupActivity.class)));
        }
        addLink(getString(R.string.about_title), null, all.isEmpty() ? 16 : 0, () -> startActivity(new Intent(this, AboutActivity.class)));
    }

    /** A pattern to go on with. The latest one gets a button. */
    private void addPattern(Session session, boolean latest) {
        View card = LayoutInflater.from(this).inflate(latest ? R.layout.item_continue : R.layout.item_open, home, false);
        String where = !session.generated ? getString(R.string.pattern_started)
                : !session.here.isEmpty() ? session.here : session.summary.isEmpty() ? getString(R.string.pattern_ready) : session.summary;
        String state = getString(R.string.pattern_state, where, day(session.updated));
        String hook = session.details.get(Session.HOOK);
        if (hook != null) {
            state += "\n" + getString(R.string.detail_hook) + ": " + hook;
        }
        ((TextView) card.findViewById(R.id.name)).setText(session.title(this));
        ((TextView) card.findViewById(R.id.state)).setText(state);
        Runnable open = () -> {
            session.makeCurrent(this);
            if (session.generated && session.isStarted()) {
                startActivity(new Intent(this, OutputActivity.class).putExtra(OutputActivity.READING, true));
            } else {
                openSession();
            }
        };
        card.setOnClickListener(view -> open.run());
        if (latest) {
            Button button = card.findViewById(R.id.open);
            button.setText(!session.generated ? R.string.check_pattern : session.isStarted() ? R.string.keep_going : R.string.open_pattern);
            button.setContentDescription(button.getText() + ": " + session.title(this));
            button.setOnClickListener(view -> open.run());
        } else {
            card.setContentDescription(session.title(this) + ". " + state);
        }
        home.addView(card);
    }

    private CharSequence day(long time) {
        return DateUtils.getRelativeTimeSpanString(time, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS);
    }

    private String backupState() {
        long last = Backup.last(this);
        if (Backup.hasFailed(this)) {
            String problem = "\u26A0 " + getString(R.string.backup_row_failed);
            return last == 0 ? problem : problem + "\n" + getString(R.string.backup_row_last, day(last));
        }
        return last == 0 ? getString(R.string.backup_row_none) : getString(R.string.backup_row_last, day(last));
    }

    private void button(int style, int text, int top, Runnable action) {
        Button button = new Button(this, null, 0, style);
        button.setText(text);
        button.setOnClickListener(view -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = Screen.dp(this, top);
        home.addView(button, params);
    }

    /** A quiet full-width line that leads somewhere. */
    private void addLink(String text, String detail, int top, Runnable action) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_link, home, false);
        ((TextView) row.findViewById(R.id.name)).setText(text);
        setOrHide(row.findViewById(R.id.state), detail == null ? "" : detail);
        row.setOnClickListener(view -> action.run());
        ((LinearLayout.LayoutParams) row.getLayoutParams()).topMargin = Screen.dp(this, top);
        home.addView(row);
    }

    private void addChoices() {
        addChoice(R.drawable.ic_camera, R.string.from_book, R.string.from_book_help, () -> {
            CameraFiles.clear(this);
            takePhoto();
        });
        addChoice(R.drawable.ic_web, R.string.from_website, R.string.from_website_help, () -> go(Page.WEBSITE));
        addChoice(R.drawable.ic_file, R.string.from_pdf, R.string.from_pdf_help, () -> pick("application/pdf", false));
        addChoice(R.drawable.ic_picture, R.string.from_photos, R.string.from_photos_help, () -> pick("image/*", true));
        addChoice(R.drawable.ic_text, R.string.from_text, R.string.from_text_help, () -> go(Page.TEXT));
    }

    private void addChoice(int icon, int name, int help, Runnable action) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_choice, choices, false);
        ((ImageView) row.findViewById(R.id.icon)).setImageResource(icon);
        ((TextView) row.findViewById(R.id.name)).setText(name);
        ((TextView) row.findViewById(R.id.state)).setText(help);
        row.setOnClickListener(view -> action.run());
        choices.addView(row);
    }

    private void paste(EditText box) {
        ClipData copied = getSystemService(ClipboardManager.class).getPrimaryClip();
        CharSequence text = copied == null || copied.getItemCount() == 0 ? null : copied.getItemAt(0).coerceToText(this);
        if (text == null || text.toString().trim().isEmpty()) {
            box.setError(getString(R.string.nothing_copied));
            return;
        }
        box.setError(null);
        box.setText(text.toString().trim());
    }

    private void useAddress() {
        String text = address.getText().toString().trim();
        if (text.matches("[\\w-]+(\\.[\\w-]+)+(/\\S*)?")) {
            text = "https://" + text;
        }
        String link = SharedText.asLink(text);
        if (link == null) {
            address.setError(getString(R.string.not_a_link));
            return;
        }
        address.setText("");
        address.clearFocus();
        start(() -> inbox.receiveText(link));
    }

    // ---- Inputs ----------------------------------------------------------------

    private void receive(Intent intent) {
        IncomingShare share = IncomingShare.from(intent);
        if (share.isEmpty()) {
            intentHandled = true;
            request++;
            showProblem(R.string.nothing_usable);
            return;
        }
        start(() -> inbox.receive(share));
    }

    private void useTypedText() {
        String text = input.getText().toString();
        if (text.trim().isEmpty()) {
            input.setError(getString(R.string.input_empty));
            return;
        }
        input.setText("");
        input.clearFocus();
        start(() -> inbox.receiveText(text));
    }

    private void pick(String type, boolean multiple) {
        // The system picker grants access to just the chosen files, so no storage permission is needed.
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(type)
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple);
        try {
            startActivityForResult(intent, PICK_FILES);
        } catch (ActivityNotFoundException e) {
            request++;
            showProblem(R.string.no_picker);
        }
    }

    // ---- Camera ----------------------------------------------------------------

    private void takePhoto() {
        Uri target = CameraFiles.next(this);
        Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, target)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri("", target));
        try {
            startActivityForResult(intent, TAKE_PHOTO);
        } catch (ActivityNotFoundException | SecurityException e) {
            request++;
            showProblem(R.string.no_camera);
        }
    }

    /** Asks for more pages after each photo. */
    private void photoTaken() {
        List<Uri> photos = CameraFiles.taken(this);
        if (photos.isEmpty()) {
            return;
        }
        int count = photos.size();
        new AlertDialog.Builder(this).setTitle(getResources().getQuantityString(R.plurals.photos_taken, count, count))
                .setMessage(R.string.photo_more)
                .setPositiveButton(R.string.photo_use, (dialog, which) -> start(() -> inbox.receivePhotos(photos)))
                .setNeutralButton(R.string.photo_another, (dialog, which) -> takePhoto())
                .setNegativeButton(R.string.cancel, null).show();
    }

    // ---- Backup ----------------------------------------------------------------

    /** Offers to keep a copy, once, when there is progress to lose. */
    private void suggestBackup() {
        Session session = Session.load(this);
        if (session == null || session.doneRows == 0 || session.isSample() || page != Page.HOME || Backup.isOn(this) || Backup.wasAsked(this) || !intentHandled) {
            return;
        }
        Backup.setAsked(this);
        new AlertDialog.Builder(this).setTitle(R.string.backup_offer_title).setMessage(R.string.backup_offer)
                .setPositiveButton(R.string.backup_offer_yes, (dialog, which) ->
                        startActivity(new Intent(this, BackupActivity.class).putExtra(BackupActivity.CHOOSE, true)))
                .setNegativeButton(R.string.backup_offer_no, null).show();
    }

    private void clearInbox() {
        request++;
        card.setVisibility(View.GONE);
        previews.removeAllViews();
        WORK.execute(inbox::clear);
    }

    // ---- Loading ---------------------------------------------------------------

    private void showLast() {
        int id = ++request;
        int width = previewWidth();
        WORK.execute(() -> {
            Received item = inbox.load();
            if (item != null) {
                Previews pictures = Previews.of(item, width);
                post(id, () -> show(item, pictures));
            }
        });
    }

    private void start(Loader loader) {
        int id = ++request;
        int width = previewWidth();
        go(Page.ADD);
        showCard(R.string.reading);
        progress.setVisibility(View.VISIBLE);
        clear.setVisibility(View.GONE);
        root.smoothScrollTo(0, 0);
        WORK.execute(() -> {
            try {
                Received item = loader.load();
                Previews pictures = Previews.of(item, width);
                post(id, () -> {
                    show(item, pictures);
                    if (item.type == Received.Type.TEXT) {
                        review(item.text);
                    } else if (item.type == Received.Type.LINK) {
                        readPage(item.text);
                    } else if (item.type == Received.Type.PDF) {
                        readPdf(item.files.get(0), item.name);
                    } else {
                        startActivity(PhotoActivity.open(this, item.files, false));
                    }
                });
            } catch (Inbox.UnusableException e) {
                post(id, () -> showProblem(R.string.nothing_usable));
            } catch (IOException | RuntimeException e) {
                post(id, () -> showProblem(R.string.read_failed));
            }
        });
    }

    private void post(int id, Runnable action) {
        MAIN.post(() -> {
            if (id == request && !isDestroyed()) {
                action.run();
            }
        });
    }

    private int previewWidth() {
        return Math.min(900, getResources().getDisplayMetrics().widthPixels);
    }

    // ---- Review ----------------------------------------------------------------

    /** Opens the review. The same text picks up where it was left. */
    private void review(String text) {
        review(Session.start(text, ""));
    }

    private void review(Session fresh) {
        Session.open(this, fresh);
        openSession();
    }

    private void readPdf(File file, String name) {
        if (!PdfReader.isSupported()) {
            // Without a text reader, the pages can still be read as pictures.
            startActivity(PhotoActivity.open(this, Collections.singletonList(file), true));
            return;
        }
        int id = ++request;
        progress.setVisibility(View.VISIBLE);
        review.setVisibility(View.GONE);
        setOrHide(note, getString(R.string.pdf_reading));
        WORK.execute(() -> {
            try {
                PdfText pdf = PdfReader.read(file);
                post(id, () -> {
                    if (pdf.hasPattern) {
                        pageDone("");
                        Session session = Session.open(this, Session.start(pdf, name));
                        if (Album.exists(this, session.id())) {
                            openSession();
                        } else {
                            startActivityForResult(PicturesActivity.open(this, file, session.id(), false), PICTURES);
                        }
                    } else if (pdf.full.trim().length() < 200) {
                        // Scanned pages hold no text, or only a stray line or two.
                        pageDone("");
                        startActivity(PhotoActivity.open(this, Collections.singletonList(file), true));
                    } else {
                        pageDone(getString(R.string.pdf_no_rows));
                    }
                });
            } catch (IOException | RuntimeException e) {
                // SecurityException means it needs a password.
                Log.w("Crochet", "Could not read the PDF", e);
                post(id, () -> pageDone(getString(R.string.pdf_unreadable)));
            }
        });
    }

    /** Shows how to bring in a pattern from other sites, starting with {@code site} if there is one. */
    private void showImport(ImportSite site) {
        startActivityForResult(new Intent(this, ImportActivity.class)
                .putExtra(ImportActivity.SITE, site == null ? null : site.name()), IMPORT);
    }

    /** Downloads the page and looks for the pattern. Pages that refuse are opened in a browser view. */
    private void readPage(String address) {
        ImportSite site = ImportSite.of(address);
        if (site != null) {
            showImport(site);
            return;
        }
        int id = ++request;
        progress.setVisibility(View.VISIBLE);
        review.setVisibility(View.GONE);
        setOrHide(note, getString(R.string.page_fetching));
        Context app = getApplicationContext();
        WORK.execute(() -> {
            try {
                WebPage page = PageFetcher.fetch(app, address);
                post(id, () -> {
                    pageDone("");
                    if (page.hasPattern) {
                        Session session = Session.open(this, Session.start(page.text, ""));
                        WebPictures.start(this, session.id(), page, address);
                        openSession();
                    } else {
                        browse(address);
                    }
                });
            } catch (PageFetcher.NotAPageException e) {
                post(id, () -> {
                    if (e.pdf) {
                        start(() -> inbox.receivePdf(address));
                    } else {
                        pageDone(getString(R.string.page_is_other));
                    }
                });
            } catch (PageFetcher.RefusedException e) {
                post(id, () -> {
                    pageDone("");
                    browse(address);
                });
            } catch (IOException | RuntimeException e) {
                Log.w("Crochet", "Could not read the page", e);
                post(id, () -> pageDone(getString(R.string.page_offline)));
            }
        });
    }

    private void pageDone(String message) {
        progress.setVisibility(View.GONE);
        review.setVisibility(View.VISIBLE);
        setOrHide(note, message);
    }

    private void browse(String address) {
        startActivity(new Intent(this, PageActivity.class).putExtra(PageActivity.ADDRESS, address));
    }

    private void openSession() {
        Session session = Session.load(this);
        if (session != null) {
            startActivity(new Intent(this, session.generated ? OutputActivity.class : ReviewActivity.class));
        }
    }

    // ---- Display ---------------------------------------------------------------

    private void showCard(int title) {
        card.setVisibility(View.VISIBLE);
        heading.setText(title);
        setOrHide(detail, "");
        setOrHide(note, "");
        previews.removeAllViews();
        progress.setVisibility(View.GONE);
        clear.setVisibility(View.VISIBLE);
        review.setVisibility(View.GONE);
    }

    private void showProblem(int message) {
        intentHandled = true;
        go(Page.ADD);
        showCard(R.string.problem);
        setOrHide(detail, getString(message));
    }

    private void show(Received item, Previews pictures) {
        intentHandled = true;
        switch (item.type) {
            case LINK:
                showCard(R.string.got_link);
                setOrHide(detail, item.text);
                review.setVisibility(View.VISIBLE);
                review.setText(R.string.page_open);
                review.setOnClickListener(view -> readPage(item.text));
                break;
            case TEXT:
                showCard(R.string.got_text);
                setOrHide(detail, item.text.length() <= PREVIEW_TEXT
                        ? item.text : item.text.substring(0, PREVIEW_TEXT) + "\u2026");
                review.setVisibility(View.VISIBLE);
                review.setText(R.string.review);
                review.setOnClickListener(view -> review(item.text));
                break;
            case PDF:
                showCard(R.string.got_pdf);
                String pages = pictures.pages < 0 ? getString(R.string.pdf_unreadable)
                        : getResources().getQuantityString(R.plurals.pages, pictures.pages, pictures.pages);
                setOrHide(detail, item.name.isEmpty() ? pages : item.name + "\n" + pages);
                if (pictures.pages > 0) {
                    review.setVisibility(View.VISIBLE);
                    review.setText(R.string.pdf_open);
                    review.setOnClickListener(view -> readPdf(item.files.get(0), item.name));
                }
                break;
            default:
                showCard(R.string.got_images);
                setOrHide(detail, getResources().getQuantityString(
                        R.plurals.images, item.files.size(), item.files.size()));
                review.setVisibility(View.VISIBLE);
                review.setText(R.string.photo_open);
                review.setOnClickListener(view -> startActivity(PhotoActivity.open(this, item.files, false)));
                break;
        }
        String notes = "";
        if (item.skipped > 0) {
            notes = (getResources().getQuantityString(R.plurals.skipped, item.skipped, item.skipped) + " " + notes).trim();
        }
        setOrHide(note, notes);
        for (Bitmap bitmap : pictures.bitmaps) {
            addPreview(bitmap);
        }
    }

    private void addPreview(Bitmap bitmap) {
        ImageView view = new ImageView(this);
        view.setImageBitmap(bitmap);
        view.setAdjustViewBounds(true);
        view.setMaxHeight(Math.round(320 * getResources().getDisplayMetrics().density));
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = Math.round(12 * getResources().getDisplayMetrics().density);
        previews.addView(view, params);
    }

    private static void setOrHide(TextView view, String text) {
        view.setText(text);
        view.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }
}
