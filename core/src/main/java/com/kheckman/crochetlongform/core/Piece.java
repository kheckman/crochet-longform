package com.kheckman.crochetlongform.core;

import java.util.List;

/** Part of a row's wording, before it is joined into sentences. */
final class Piece {
    enum Type { PHRASE, SENTENCES, NOTE, BREAK }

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
            } else {
                append(sentence, piece, isLast(pieces, i, true));
            }
        }
        finish(all, sentence);
        return all.toString();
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
        return out.length() == 0 ? out : out.append(' ');
    }

    static String capital(String text) {
        // Skips a mark at the start. Marked words themselves stay exactly as written.
        if (text.isEmpty() || text.charAt(0) == Marks.START) {
            return text;
        }
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
