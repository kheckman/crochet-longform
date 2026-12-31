package com.kheckman.crochetlongform;

import android.content.Context;
import android.content.SharedPreferences;

import com.kheckman.crochetlongform.core.Terms;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** The user's permanent abbreviations. US and UK meanings are kept apart. */
final class SavedGlossary {
    private SavedGlossary() {
    }

    private static SharedPreferences store(Context context) {
        return context.getSharedPreferences("glossary", Context.MODE_PRIVATE);
    }

    static Map<String, String> load(Context context, Terms terms) {
        Map<String, String> meanings = new HashMap<>();
        String prefix = terms + ":";
        for (Map.Entry<String, ?> entry : store(context).getAll().entrySet()) {
            if (entry.getKey().startsWith(prefix) && entry.getValue() instanceof String) {
                meanings.put(entry.getKey().substring(prefix.length()), (String) entry.getValue());
            }
        }
        return meanings;
    }

    /** As the website keeps them: a map for each of US and UK. */
    static JSONObject toJson(Context context) throws JSONException {
        JSONObject json = new JSONObject();
        for (Terms terms : Terms.values()) {
            json.put(terms.name(), new JSONObject(load(context, terms)));
        }
        return json;
    }

    /** Adds meanings from a backup. Those already here are kept. */
    static void add(Context context, JSONObject json) {
        for (Terms terms : Terms.values()) {
            JSONObject meanings = json == null ? null : json.optJSONObject(terms.name());
            if (meanings == null) {
                continue;
            }
            Map<String, String> here = load(context, terms);
            for (Iterator<String> keys = meanings.keys(); keys.hasNext();) {
                String key = keys.next();
                String meaning = meanings.optString(key);
                if (!here.containsKey(key) && !meaning.isEmpty()) {
                    put(context, terms, key, meaning);
                }
            }
        }
    }

    static void put(Context context, Terms terms, String key, String meaning) {
        store(context).edit().putString(terms + ":" + key, meaning).apply();
    }

    static void remove(Context context, Terms terms, String key) {
        store(context).edit().remove(terms + ":" + key).apply();
    }
}
