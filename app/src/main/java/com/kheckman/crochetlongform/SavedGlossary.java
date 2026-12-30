package com.kheckman.crochetlongform;

import android.content.Context;
import android.content.SharedPreferences;

import com.kheckman.crochetlongform.core.Terms;

import java.util.HashMap;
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

    static void put(Context context, Terms terms, String key, String meaning) {
        store(context).edit().putString(terms + ":" + key, meaning).apply();
    }

    static void remove(Context context, Terms terms, String key) {
        store(context).edit().remove(terms + ":" + key).apply();
    }
}
