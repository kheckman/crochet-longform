package com.kheckman.crochetlongform;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Log;

import com.kheckman.crochetlongform.core.Options;
import com.kheckman.crochetlongform.core.PatternText;
import com.kheckman.crochetlongform.core.PdfText;
import com.kheckman.crochetlongform.core.Terms;
import com.kheckman.crochetlongform.core.Translation;
import com.kheckman.crochetlongform.core.Translator;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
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
    /** True once the pattern has been written out. */
    boolean generated;
    final Map<String, String> edits = new TreeMap<>();
    final Map<String, String> decisions = new TreeMap<>();
    /** Finished steps in reading mode, and the text they belong to. */
    final Set<Integer> done = new TreeSet<>();
    int doneFor;
    /** Counts of the repeats in each row, by line number. See Repeat. */
    final Map<String, String> repeats = new TreeMap<>();
    /** The step reached in each unfinished row, by line number. See Place. */
    final Map<String, String> places = new TreeMap<>();
    /** The row the user chose to work on, or -1 for the next open one. */
    int working = -1;

    static Session start(String text) {
        Session session = new Session();
        session.original = text;
        session.picked = text;
        session.isolate();
        return session;
    }

    static Session start(PdfText pdf) {
        Session session = new Session();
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

    Translation translate(Context context) {
        Options options = new Options();
        options.terms = terms == null ? Terms.US : terms;
        options.size = size;
        options.patternEdits.putAll(edits);
        options.decisions.putAll(decisions);
        options.saved.putAll(SavedGlossary.load(context, options.terms));
        return Translator.translate(source, options);
    }

    // ---- Storage ---------------------------------------------------------------

    private static AtomicFile file(Context context) {
        return new AtomicFile(new File(context.getNoBackupFilesDir(), "session.json"));
    }

    /** The saved session, or null. */
    static Session load(Context context) {
        try {
            JSONObject json = new JSONObject(new String(file(context).readFully(), StandardCharsets.UTF_8));
            Session s = new Session();
            s.original = json.getString("original");
            s.picked = json.optString("picked", s.original);
            s.note = json.optString("note");
            s.source = json.getString("source");
            s.removed = json.getInt("removed");
            s.terms = json.has("terms") ? Terms.valueOf(json.getString("terms")) : null;
            s.size = json.getInt("size");
            s.step = json.getInt("step");
            s.generated = json.getBoolean("generated");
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
            s.working = json.optInt("working", -1);
            s.doneFor = json.getInt("doneFor");
            return s;
        } catch (IOException | JSONException | IllegalArgumentException e) {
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
        AtomicFile file = file(context);
        FileOutputStream out = null;
        try {
            JSONObject json = new JSONObject()
                    .put("original", original).put("picked", picked).put("note", note).put("source", source).put("removed", removed)
                    .put("size", size).put("step", step).put("generated", generated)
                    .put("edits", new JSONObject(edits)).put("decisions", new JSONObject(decisions))
                    .put("done", new JSONArray(done)).put("doneFor", doneFor)
                    .put("repeats", new JSONObject(repeats))
                    .put("places", new JSONObject(places)).put("working", working);
            if (terms != null) {
                json.put("terms", terms.name());
            }
            out = file.startWrite();
            out.write(json.toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
        } catch (IOException | JSONException e) {
            // The previous save stays intact. The screen keeps working from memory.
            Log.w("Crochet", "Could not save the session", e);
            file.failWrite(out);
        }
    }
}
