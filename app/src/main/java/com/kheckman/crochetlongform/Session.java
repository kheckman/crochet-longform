package com.kheckman.crochetlongform;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.AtomicFile;
import android.util.Log;

import com.kheckman.crochetlongform.core.Carry;
import com.kheckman.crochetlongform.core.Options;
import com.kheckman.crochetlongform.core.PatternName;
import com.kheckman.crochetlongform.core.PatternText;
import com.kheckman.crochetlongform.core.PdfText;
import com.kheckman.crochetlongform.core.RowNotes;
import com.kheckman.crochetlongform.core.Sample;
import com.kheckman.crochetlongform.core.Terms;
import com.kheckman.crochetlongform.core.Translation;
import com.kheckman.crochetlongform.core.Translator;
import com.kheckman.crochetlongform.core.WebPage;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** The pattern being worked on, with every answer given so far. Survives closing the app. */
final class Session {
    static final int STEP_SOURCE = 0;
    static final int STEP_TERMS = 1;
    static final int STEP_CHECK = 2;
    static final int STEP_GLOSSARY = 3;
    /** Checking which lines are rows, for a pattern followed as written. */
    static final int STEP_ROWS = 4;

    /** The folder with one file for each pattern. Android's own backup includes it. */
    private static final String FOLDER = "patterns";
    private static final String CURRENT = "current";
    private static final String WRITTEN = "as_written";

    /** The name of this pattern's file. */
    private String id = "";
    /** Chosen by the user or suggested from the pattern. Empty if there was nothing to go on. */
    String name = "";
    long updated;
    /** "3 of 16 rounds done", or empty before the pattern is written out. */
    String summary = "";
    /** "Head: round 12 of 34", or empty before the pattern has been followed. */
    String here = "";
    int doneRows;
    int totalRows;
    String original = "";
    /** The part of the original worth searching. For a PDF, this leaves out covers and ads. */
    private String picked = "";
    /** Anything the user should know about where the text came from. */
    String note = "";
    String source = "";
    /** Lines left out when the pattern was picked out of the original text. */
    int removed;
    /** Null until confirmed. */
    Terms terms;
    int size = -1;
    int step;
    /** True once the pattern is ready to follow. */
    boolean generated;
    /** True to follow the designer's own shorthand, false to have it written out. */
    boolean written;
    final Map<String, String> edits = new TreeMap<>();
    final Map<String, String> decisions = new TreeMap<>();
    /** Finished steps in reading mode, and the text they belong to. */
    final Set<Integer> done = new TreeSet<>();
    int doneFor;
    /** The rows that the ticks belong to. See Translation.outline. */
    int doneRowsFor;
    /** Counts of the repeats in each row, by line number. See Repeat. */
    final Map<String, String> repeats = new TreeMap<>();
    /** The step reached in each unfinished row, by line number. See Place. */
    final Map<String, String> places = new TreeMap<>();
    /** The user's own notes on rows. See RowNotes. */
    final Map<String, String> rowNotes = new TreeMap<>();
    /** The user's own record of the project, under the names below. Starting over keeps it. */
    final Map<String, String> details = new TreeMap<>();
    static final String HOOK = "hook";
    static final String YARN = "yarn";
    static final String COLORS = "colors";
    static final String NOTES = "notes";
    /** The row the user chose to work on, or -1 for the next open one. */
    int working = -1;

    static Session start(String text, String file) {
        Session session = new Session();
        session.name = PatternName.suggest(text, file);
        session.original = text;
        session.picked = text;
        session.isolate();
        return session;
    }

    static Session start(WebPage page) {
        Session session = start(page.text, "");
        session.name = page.name;
        return session;
    }

    static Session start(PdfText pdf, String file) {
        Session session = new Session();
        session.name = PatternName.suggest(pdf.text, file);
        session.original = pdf.full;
        session.picked = pdf.text;
        session.note = pdf.note();
        session.isolate();
        return session;
    }

    void isolate() {
        PatternText.Isolated isolated = PatternText.isolate(picked);
        source = isolated.text;
        removed = isolated.removed;
    }

    /** Forgets all progress, to make the pattern again. */
    void restart() {
        done.clear();
        repeats.clear();
        places.clear();
        working = -1;
        doneRows = 0;
        summary = "";
        here = "";
    }

    /** Drops progress that no longer fits the written-out pattern. Notes are never dropped. */
    void fit(Translation result) {
        if (doneFor != result.plainText().hashCode() && doneRowsFor == result.listed.hashCode()) {
            // Kept before rows that repeat others were written out one by one.
            working = Carry.over(result, done, repeats, rowNotes, working);
            places.clear();
            doneFor = result.plainText().hashCode();
            doneRowsFor = result.outline().hashCode();
        }
        String left = RowNotes.fit(rowNotes, result.lines);
        if (!left.isEmpty()) {
            String notes = details.get(NOTES);
            details.put(NOTES, notes == null ? left : notes + "\n" + left);
        }
        int text = result.plainText().hashCode();
        int rows = result.outline().hashCode();
        if (doneFor != text) {
            // The same rows in new words, after an update or an edit: only the place inside a row is lost.
            repeats.clear();
            places.clear();
            if (doneRowsFor != rows) {
                Carry.resume(result, done, doneRows, totalRows, here);
                working = -1;
            }
        }
        doneFor = text;
        doneRowsFor = rows;
    }

    boolean isFinished() {
        return totalRows > 0 && doneRows >= totalRows;
    }

    boolean isStarted() {
        return doneRows > 0 || working >= 0 || !places.isEmpty();
    }

    /** Changes whenever this pattern is saved or another becomes the current one. */
    String stamp() {
        return id + "-" + updated;
    }

    String id() {
        return id;
    }

    /** The built-in sample, ready to follow. */
    static Session sample() {
        Session session = start(Sample.TEXT, "");
        session.terms = Terms.US;
        session.generated = true;
        return session;
    }

    boolean isSample() {
        return original.equals(Sample.TEXT);
    }

    String title(Context context) {
        return name.isEmpty() ? context.getString(R.string.pattern_unnamed) : name;
    }

    /** The chosen terms, or those the pattern shows, or US. */
    Terms likelyTerms() {
        Terms shown = terms == null ? Terms.detect(source).terms : terms;
        return shown == null ? Terms.US : shown;
    }

    /** Chooses how to follow this pattern, and the next new one. */
    void follow(Context context, boolean asWritten) {
        written = asWritten;
        store(context).edit().putBoolean(WRITTEN, asWritten).apply();
    }

    Translation translate(Context context) {
        Options options = new Options();
        options.terms = likelyTerms();
        options.size = size;
        options.patternEdits.putAll(edits);
        options.decisions.putAll(decisions);
        options.saved.putAll(SavedGlossary.load(context, options.terms));
        return Translator.translate(source, options);
    }

    // ---- Storage ---------------------------------------------------------------

    private static File folder(Context context) {
        File folder = new File(context.getFilesDir(), FOLDER);
        // The only pattern of versions before 0.7.
        File old = new File(context.getNoBackupFilesDir(), "session.json");
        if (!folder.isDirectory() && folder.mkdirs() && old.exists()) {
            Session session = read(old);
            if (session != null) {
                session.name = PatternName.suggest(session.picked, "");
                session.save(context);
                session.makeCurrent(context);
                if (new File(folder, session.id + ".json").exists()) {
                    old.delete();
                }
            }
        }
        return folder;
    }

    private static AtomicFile file(Context context, String id) {
        return new AtomicFile(new File(folder(context), id + ".json"));
    }

    private static SharedPreferences store(Context context) {
        return context.getSharedPreferences(FOLDER, Context.MODE_PRIVATE);
    }

    /** The pattern being worked on, or null. */
    static Session load(Context context) {
        File folder = folder(context);
        String id = store(context).getString(CURRENT, "");
        return id.isEmpty() ? null : read(new File(folder, id + ".json"));
    }

    /** When any pattern was last changed, added or deleted. */
    static long newest(Context context) {
        File folder = folder(context);
        long newest = folder.lastModified();
        File[] files = folder.listFiles();
        for (File file : files == null ? new File[0] : files) {
            newest = Math.max(newest, file.lastModified());
        }
        return newest;
    }

    static boolean any(Context context) {
        String[] files = folder(context).list();
        return files != null && files.length > 0;
    }

    /** Every saved pattern, latest first. */
    static List<Session> all(Context context) {
        List<Session> sessions = new ArrayList<>();
        File[] files = folder(context).listFiles((dir, name) -> name.endsWith(".json"));
        for (File file : files == null ? new File[0] : files) {
            Session session = read(file);
            if (session != null) {
                sessions.add(session);
            }
        }
        sessions.sort((a, b) -> Long.compare(b.updated, a.updated));
        return sessions;
    }

    /** Saves a new pattern and makes it the current one. If the same text was added before, that one is used again. */
    static Session open(Context context, Session fresh) {
        for (Session session : all(context)) {
            if (session.original.equals(fresh.original)) {
                session.makeCurrent(context);
                return session;
            }
        }
        fresh.written = !fresh.isSample() && store(context).getBoolean(WRITTEN, false);
        fresh.save(context);
        fresh.makeCurrent(context);
        return fresh;
    }

    void makeCurrent(Context context) {
        store(context).edit().putString(CURRENT, id).apply();
    }

    void delete(Context context) {
        file(context, id).delete();
        Album.delete(context, id);
        WebPictures.forget(context, id);
        if (store(context).getString(CURRENT, "").equals(id)) {
            store(context).edit().remove(CURRENT).apply();
        }
    }

    private static Session read(File file) {
        try {
            return from(new JSONObject(new String(new AtomicFile(file).readFully(), StandardCharsets.UTF_8)));
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    /** Reads a saved pattern, or returns null if it is not one. */
    static Session from(JSONObject json) {
        if (json == null) {
            return null;
        }
        try {
            Session s = new Session();
            s.id = json.optString("id");
            if (!s.id.matches("[a-z0-9]{0,20}")) {
                // The ID becomes a file name, and a backup can come from anywhere.
                return null;
            }
            s.name = json.optString("name");
            s.updated = json.optLong("updated");
            s.summary = json.optString("summary");
            s.here = json.optString("here");
            s.doneRows = json.optInt("doneRows");
            s.totalRows = json.optInt("totalRows");
            s.doneRowsFor = json.optInt("doneRowsFor");
            s.original = json.getString("original");
            s.picked = json.optString("picked", s.original);
            s.note = json.optString("note");
            s.source = json.getString("source");
            s.removed = json.getInt("removed");
            s.terms = json.has("terms") && !json.isNull("terms") ? Terms.valueOf(json.getString("terms")) : null;
            s.size = json.getInt("size");
            s.step = json.getInt("step");
            s.generated = json.getBoolean("generated");
            s.written = json.optBoolean("written");
            read(json.getJSONObject("edits"), s.edits);
            read(json.getJSONObject("decisions"), s.decisions);
            JSONArray done = json.getJSONArray("done");
            for (int i = 0; i < done.length(); i++) {
                s.done.add(done.getInt(i));
            }
            if (json.has("repeats")) {
                read(json.getJSONObject("repeats"), s.repeats);
            }
            if (json.has("places")) {
                read(json.getJSONObject("places"), s.places);
            }
            if (json.has("rowNotes")) {
                read(json.getJSONObject("rowNotes"), s.rowNotes);
            }
            if (json.has("details")) {
                read(json.getJSONObject("details"), s.details);
            }
            s.working = json.optInt("working", -1);
            s.doneFor = json.getInt("doneFor");
            return s;
        } catch (JSONException | IllegalArgumentException e) {
            return null;
        }
    }

    private static void read(JSONObject json, Map<String, String> into) throws JSONException {
        for (Iterator<String> keys = json.keys(); keys.hasNext();) {
            String key = keys.next();
            into.put(key, json.getString(key));
        }
    }

    void save(Context context) {
        updated = System.currentTimeMillis();
        write(context);
    }

    /** True if this is the same pattern, perhaps on another device. */
    boolean isSame(Session other) {
        return !id.isEmpty() && id.equals(other.id) || original.equals(other.original);
    }

    /** Takes over the file of an older copy. */
    void replace(Session older) {
        id = older.id;
    }

    JSONObject toJson() throws JSONException {
        JSONObject json = new JSONObject().put("id", id).put("name", name).put("updated", updated)
                .put("summary", summary).put("here", here).put("doneRows", doneRows).put("totalRows", totalRows).put("doneRowsFor", doneRowsFor)
                .put("original", original).put("picked", picked).put("note", note).put("source", source).put("removed", removed)
                .put("size", size).put("step", step).put("generated", generated).put("written", written)
                .put("edits", new JSONObject(edits)).put("decisions", new JSONObject(decisions))
                .put("done", new JSONArray(done)).put("doneFor", doneFor)
                .put("repeats", new JSONObject(repeats))
                .put("rowNotes", new JSONObject(rowNotes)).put("details", new JSONObject(details))
                .put("places", new JSONObject(places)).put("working", working);
        return terms == null ? json : json.put("terms", terms.name());
    }

    /** Saves without changing when the pattern was last used. */
    void write(Context context) {
        if (id.isEmpty()) {
            id = Long.toString(System.currentTimeMillis(), 36);
        }
        AtomicFile file = file(context, id);
        FileOutputStream out = null;
        try {
            byte[] data = toJson().toString().getBytes(StandardCharsets.UTF_8);
            out = file.startWrite();
            out.write(data);
            file.finishWrite(out);
        } catch (IOException | JSONException e) {
            // The previous save stays intact. The screen keeps working from memory.
            Log.w("Crochet", "Could not save the session", e);
            file.failWrite(out);
        }
    }
}
