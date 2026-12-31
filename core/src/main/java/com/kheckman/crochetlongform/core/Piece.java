package com.kheckman.crochetlongform.core;

import java.util.ArrayList;
import java.util.List;

/** Part of a row's wording, before it is joined into sentences. */
final class Piece {
    enum Type { PHRASE, SENTENCES, NOTE, BREAK }

    /** The most steps that still read well as one sentence. */
    private static final int LONGEST = 6;

    final Type type;
    final String text;
    /** Wording for use inside brackets. */
    final String inline;

    private Piece(Type type, String text, String inline) {
        this.type = type;
        this.text = text;
        this.inline = inline;
    }

    static Piece phrase(String text) {
        return new Piece(Type.PHRASE, text, text);
    }

    static Piece sentences(String text, String inline) {
        return new Piece(Type.SENTENCES, text, inline);
    }

    static Piece note(String text) {
        return new Piece(Type.NOTE, text, text);
    }

    static Piece sentenceBreak() {
        return new Piece(Type.BREAK, "", "");
    }

    /**
     * Shortens runs that repeat, such as "3 sc, 1 bobble, 3 sc, 1 bobble, 3 sc, 1 bobble".
     * The stitches and their order stay exactly the same.
     */
    static List<Piece> compress(List<Piece> pieces) {
        List<Piece> out = new ArrayList<>();
        int at = 0;
        while (at < pieces.size()) {
            int best = 0;
            int times = 0;
            for (int size = 1; size <= 8 && at + size * 2 <= pieces.size(); size++) {
                int count = 1;
                while (matches(pieces, at, at + count * size, size)) {
                    count++;
                }
                boolean worth = count >= 3 || count == 2 && size >= 4;
                if (worth && count * size > best * times) {
                    best = size;
                    times = count;
                }
            }
            if (best == 0) {
                out.add(pieces.get(at++));
                continue;
            }
            String body = inline(pieces.subList(at, at + best));
            out.add(sentences("Work the following " + times + " times: " + capital(body) + ".", "work [" + body + "] " + times + " times"));
            at += best * times;
        }
        return out;
    }

    private static boolean matches(List<Piece> pieces, int first, int second, int size) {
        if (second + size > pieces.size()) {
            return false;
        }
        for (int i = 0; i < size; i++) {
            Piece a = pieces.get(first + i);
            Piece b = pieces.get(second + i);
            if (a.type != Type.PHRASE || b.type != Type.PHRASE || !a.text.equals(b.text)) {
                return false;
            }
        }
        return true;
    }

    /** "a, b, then c" on one line. */
    static String inline(List<Piece> pieces) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < pieces.size(); i++) {
            Piece piece = pieces.get(i);
            if (piece.type != Type.BREAK) {
                append(out, piece, isLast(pieces, i, false));
            }
        }
        return out.toString();
    }

    /** Full sentences with capitals and full stops. */
    static String sentences(List<Piece> pieces) {
        StringBuilder all = new StringBuilder();
        StringBuilder sentence = new StringBuilder();
        for (int i = 0; i < pieces.size(); i++) {
            Piece piece = pieces.get(i);
            if (piece.type == Type.BREAK || piece.type == Type.SENTENCES) {
                finish(all, sentence);
                if (piece.type == Type.SENTENCES) {
                    space(all).append(piece.text);
                }
            } else if (sentence.length() == 0 && phrases(pieces, i) > LONGEST) {
                // A long run is easier to follow as a list.
                space(all).append("Work these steps in order:");
                int step = 0;
                for (; i < pieces.size() && pieces.get(i).type != Type.BREAK && pieces.get(i).type != Type.SENTENCES; i++) {
                    if (pieces.get(i).type == Type.NOTE) {
                        all.append(' ').append(pieces.get(i).text);
                    } else {
                        all.append("\n").append(++step).append(". ").append(capital(pieces.get(i).text));
                    }
                }
                i--;
                all.append('\n');
            } else {
                append(sentence, piece, isLast(pieces, i, true));
            }
        }
        finish(all, sentence);
        return all.toString();
    }

    private static int phrases(List<Piece> pieces, int from) {
        int count = 0;
        for (int i = from; i < pieces.size() && pieces.get(i).type != Type.BREAK && pieces.get(i).type != Type.SENTENCES; i++) {
            count += pieces.get(i).type == Type.PHRASE ? 1 : 0;
        }
        return count;
    }

    private static void append(StringBuilder out, Piece piece, boolean last) {
        if (piece.type == Type.NOTE) {
            out.append(out.length() == 0 ? "" : " ").append(piece.text);
            return;
        }
        if (out.length() > 0) {
            boolean then = last && !Marks.strip(piece.inline).matches(
                    "(?i)([a-z]+ing|with|without|using|do not|don't|by|for|until|leaving|but|so|if|when|as|then|counts?|to|this|starting|through|from|while|except)\\b.*");
            out.append(then ? ", then " : ", ");
        }
        out.append(piece.inline);
    }

    private static boolean isLast(List<Piece> pieces, int index, boolean stopAtBreaks) {
        for (int i = index + 1; i < pieces.size(); i++) {
            Type type = pieces.get(i).type;
            if (stopAtBreaks && (type == Type.BREAK || type == Type.SENTENCES)) {
                return true;
            }
            if (type == Type.PHRASE || type == Type.SENTENCES) {
                return false;
            }
        }
        return true;
    }

    private static void finish(StringBuilder all, StringBuilder sentence) {
        if (sentence.length() > 0) {
            space(all).append(capital(sentence.toString()));
            if (!Marks.strip(sentence.toString()).matches("(?s).*[.!?]")) {
                all.append('.');
            }
            sentence.setLength(0);
        }
    }

    private static StringBuilder space(StringBuilder out) {
        return out.length() == 0 || out.charAt(out.length() - 1) == '\n' ? out : out.append(' ');
    }

    static String capital(String text) {
        // Skips a mark at the start. Marked words themselves stay exactly as written.
        if (text.isEmpty() || text.charAt(0) == Marks.START) {
            return text;
        }
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
