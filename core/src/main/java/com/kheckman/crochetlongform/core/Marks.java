package com.kheckman.crochetlongform.core;

import java.util.ArrayList;
import java.util.List;

/** Tracks words kept as written, using private characters that are removed at the end. */
final class Marks {
    static final char START = '\uE000';
    static final char END = '\uE001';

    private Marks() {
    }

    static String mark(String text) {
        return START + text + END;
    }

    static String strip(String text) {
        return text.replace(String.valueOf(START), "").replace(String.valueOf(END), "");
    }

    static Translation.Step step(int depth, boolean header, String marked) {
        StringBuilder text = new StringBuilder();
        List<int[]> spans = new ArrayList<>();
        int open = -1;
        for (char c : marked.toCharArray()) {
            if (c == START) {
                open = open < 0 ? text.length() : open;
            } else if (c == END) {
                if (open >= 0 && open < text.length()) {
                    spans.add(new int[] {open, text.length()});
                }
                open = -1;
            } else {
                text.append(c);
            }
        }
        return new Translation.Step(depth, header, text.toString(), spans);
    }

    /** A heading or paragraph. */
    static Translation.Line line(Translation.LineType type, String marked) {
        List<Translation.Step> steps = new ArrayList<>();
        steps.add(step(0, false, marked));
        return new Translation.Line(type, "", steps, "");
    }
}
