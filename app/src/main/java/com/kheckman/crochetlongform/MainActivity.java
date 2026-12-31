package com.kheckman.crochetlongform;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.kheckman.crochetlongform.core.PdfText;
import com.kheckman.crochetlongform.core.VersionLabel;
import com.kheckman.crochetlongform.core.WebPage;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Home screen: receives shared items and offers the same inputs inside the app. */
public final class MainActivity extends Activity {
    private static final int PICK_FILES = 1;
    private static final int ALLOW_INSTALLS = 2;
    private static final int TAKE_PHOTO = 3;
    private static final int MAX_NOTES = 600;
    private static final int PREVIEW_TEXT = 1500;
    private static final String HANDLED = "handled";

    /** One thread for the whole app, so two shares can never write the inbox at once. */
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    /** Updates run apart from the inbox, so a slow download never holds up a pattern. */
    private static final ExecutorService UPDATES = Executors.newSingleThreadExecutor();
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
    private Button resume;
    private TextView heading;
    private TextView detail;
    private TextView note;
    private LinearLayout previews;
    private EditText input;
    private TextView version;
    /** The update waiting for permission to install, or null. */
    private Updater.Release waiting;
    private boolean updating;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        root = findViewById(R.id.root);
        card = findViewById(R.id.card);
        progress = findViewById(R.id.progress);
        clear = findViewById(R.id.clear);
        review = findViewById(R.id.review);
        resume = findViewById(R.id.resume);
        heading = findViewById(R.id.heading);
        detail = findViewById(R.id.detail);
        note = findViewById(R.id.note);
        previews = findViewById(R.id.previews);
        input = findViewById(R.id.input);
        Screen.keepClearOfSystemBars(root);

        inbox = new Inbox(this);
        clear.setOnClickListener(view -> clearInbox());
        findViewById(R.id.use_text).setOnClickListener(view -> useTypedText());
        findViewById(R.id.pick_pdf).setOnClickListener(view -> pick("application/pdf", false));
        findViewById(R.id.take_photo).setOnClickListener(view -> {
            CameraFiles.clear(this);
            takePhoto();
        });
        findViewById(R.id.backup).setOnClickListener(view -> startActivity(new Intent(this, BackupActivity.class)));
        findViewById(R.id.backup_warning).setOnClickListener(view -> startActivity(new Intent(this, BackupActivity.class)));
        findViewById(R.id.pick_images).setOnClickListener(view -> pick("image/*", true));
        resume.setOnClickListener(view -> openSession());
        findViewById(R.id.patterns).setOnClickListener(view -> startActivity(new Intent(this, PatternsActivity.class)));
        version = findViewById(R.id.version);
        version.setText(getString(R.string.version_check, readVersion()));
        version.setOnClickListener(view -> checkForUpdate());

        intentHandled = savedInstanceState != null && savedInstanceState.getBoolean(HANDLED);
        boolean fromRecents = (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0;
        if (!intentHandled && !fromRecents && IncomingShare.isShare(getIntent())) {
            receive(getIntent());
        } else {
            intentHandled = true;
            showLast();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Session session = Session.load(this);
        resume.setVisibility(session == null ? View.GONE : View.VISIBLE);
        if (session != null) {
            resume.setText(getString(R.string.resume, session.title(this)));
        }
        findViewById(R.id.patterns).setVisibility(!Session.any(this) ? View.GONE : View.VISIBLE);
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
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == TAKE_PHOTO) {
            photoTaken();
        } else if (requestCode == PICK_FILES && resultCode == RESULT_OK && data != null) {
            receive(data);
        } else if (requestCode == ALLOW_INSTALLS && waiting != null) {
            if (getPackageManager().canRequestPackageInstalls()) {
                install(waiting);
            } else {
                updateStatus(getString(R.string.update_available, waiting.name));
            }
        }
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

    /** Offers to keep a copy, once, after the first pattern has been written out. */
    private void suggestBackup() {
        TextView warning = findViewById(R.id.backup_warning);
        warning.setVisibility(Backup.hasFailed(this) ? View.VISIBLE : View.GONE);
        Session session = Session.load(this);
        if (session == null || !session.generated || Backup.isOn(this) || Backup.wasAsked(this) || !intentHandled) {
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
                        review(Session.start(pdf, name));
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

    /** Downloads the page and looks for the pattern. Pages that refuse are opened in a browser view. */
    private void readPage(String address) {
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
                        review(page.text);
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

    // ---- Updates ---------------------------------------------------------------

    private void updateStatus(String status) {
        version.setText(getString(R.string.version_status, readVersion(), status));
    }

    /** Runs update work in the background, with {@code problem} shown if it fails. */
    private void update(int problem, UpdateWork work) {
        updating = true;
        UPDATES.execute(() -> {
            try {
                work.run();
            } catch (IOException | RuntimeException e) {
                Log.w("Crochet", "Update problem", e);
                onScreen(() -> {
                    updating = false;
                    updateStatus(getString(problem));
                });
            }
        });
    }

    private interface UpdateWork {
        void run() throws IOException;
    }

    private void onScreen(Runnable action) {
        MAIN.post(() -> {
            if (!isDestroyed()) {
                action.run();
            }
        });
    }

    private void checkForUpdate() {
        if (updating) {
            return;
        }
        if (getPackageName().endsWith(".debug")) {
            updateStatus(getString(R.string.update_debug));
            return;
        }
        updateStatus(getString(R.string.update_checking));
        update(R.string.update_offline, () -> {
            Updater.Release latest = Updater.latest();
            onScreen(() -> {
                updating = false;
                if (latest.code > versionCode(ownPackage())) {
                    offer(latest);
                } else {
                    updateStatus(getString(R.string.update_none));
                }
            });
        });
    }

    private void offer(Updater.Release release) {
        String title = getString(R.string.update_available, release.name);
        updateStatus(title);
        String notes = release.notes.length() <= MAX_NOTES
                ? release.notes : release.notes.substring(0, MAX_NOTES) + "\u2026";
        new AlertDialog.Builder(this)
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
        if (!getPackageManager().canRequestPackageInstalls()) {
            waiting = release;
            new AlertDialog.Builder(this)
                    .setMessage(R.string.update_permission)
                    .setPositiveButton(R.string.open_settings, (dialog, which) -> startActivityForResult(
                            new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())),
                            ALLOW_INSTALLS))
                    .setNegativeButton(R.string.update_later, null)
                    .show();
            return;
        }
        waiting = null;
        Context app = getApplicationContext();
        updateStatus(getString(R.string.update_downloading, 0));
        update(R.string.update_failed, () -> {
            Updater.install(app, release, percent ->
                    onScreen(() -> updateStatus(getString(R.string.update_downloading, percent))));
            onScreen(() -> {
                updating = false;
                updateStatus(getString(R.string.update_confirm));
            });
        });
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

    private String readVersion() {
        PackageInfo info = ownPackage();
        return VersionLabel.format(info.versionName, versionCode(info));
    }

    private PackageInfo ownPackage() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException("Own package not found", e);
        }
    }

    @SuppressWarnings("deprecation")
    private static long versionCode(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }
}
