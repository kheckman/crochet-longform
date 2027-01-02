package com.kheckman.crochetlongform.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Part of a row's wording, before it is joined into sentences. */
final class Piece {
    enum Type { PHRASE, SENTENCES, NOTE, BREAK }

    /** Counted stitches in a row before it is written with counts. */
    private static final int LONG = 5;
    private static final Pattern REMARK = Pattern.compile("(reading|working|starting|following)\\b.*", Pattern.CASE_INSENSITIVE);
    /** "This will make it too wide" explains the step before it. */
    static final Pattern REASON = Pattern.compile("(this|that|it|we|these|they) (will|would|is|are|makes?|helps?|keeps?|gives?|want|should|creates?)\\b.*", Pattern.CASE_INSENSITIVE);
    private static final Pattern NO_STITCHES = Pattern.compile("(chain \\d+|turn|join|fasten off)\\b.*", Pattern.CASE_INSENSITIVE);
    private static final Pattern TIMES = Pattern.compile("Do this (\\d{1,4}) times?:");
    private static final Pattern LEADING = Pattern.compile("(\\d{1,5})\\u00A0[^(]*");
    private static final Pattern FINISHING = Pattern.compile("(do not |don't )?turn( .*)?", Pattern.CASE_INSENSITIVE);

    final Type type;
    final String text;
    /** Wording for use inside brackets. */
    final String inline;
    /** For a repeat: "Do this 3 times:" and the steps it covers. Otherwise null. */
    final String header;
    final List<Piece> body;
    /** "5 single crochet", for stitches worked one after another. Otherwise null. */
    final String brief;

    private Piece(Type type, String text, String inline, String header, List<Piece> body, String brief) {
        this.type = type;
        this.text = text;
        this.inline = inline;
        this.header = header;
        this.body = body;
        this.brief = brief;
    }

    private Piece(Type type, String text, String inline) {
        this(type, text, inline, null, null, null);
    }

    static Piece phrase(String text) {
        return new Piece(Type.PHRASE, text, text);
    }

    static Piece counted(String text, String brief) {
        return new Piece(Type.PHRASE, text, text, null, null, brief);
    }

    /** A repeated part. {@code times} is "3 times", "5 more times", "around", "to the last 2 stitches" or empty. */
    static Piece repeat(List<Piece> body, String times) {
        String header;
        if (times.isEmpty()) {
            header = "Repeat this sequence:";
        } else if (times.contains("more")) {
            header = "Do this once, then " + times + ":";
        } else if (times.matches("[\\d(].*|once.*|twice.*")) {
            header = "Do this " + times + ":";
        } else {
            header = "Repeat " + times + ":";
        }
        String inside = inline(body);
        String how = header.substring(0, header.length() - 1);
        return new Piece(Type.SENTENCES, header + " " + capital(inside) + ".",
                Character.toLowerCase(how.charAt(0)) + how.substring(1) + " [" + inside + "]", header, body, null);
    }

    /** True if a row is mostly a string of counted stitches, as in picture patterns. */
    static boolean isLong(List<Piece> pieces) {
        return briefs(pieces) >= LONG;
    }

    private static int briefs(List<Piece> pieces) {
        int count = 0;
        for (Piece piece : pieces) {
            count += piece.body != null ? briefs(piece.body) : piece.brief != null ? 1 : 0;
        }
        return count;
    }

    /**
     * One step for each instruction, with repeated steps one level deeper. With {@code counts}, stitches are
     * written as "3 single crochet", two to a line, and the steps are numbered. {@code expected} is the
     * pattern's own stitch count, or -1. Running totals are shown only if they add up to it.
     */
    static List<Translation.Step> steps(List<Piece> pieces, boolean counts, int expected) {
        List<Translation.Step> out = new ArrayList<>();
        boolean brief = counts && briefs(pieces) >= 2;
        int total = steps(pieces, 0, brief, 0, out);
        if (brief) {
            int number = 0;
            boolean known = total == expected;
            // The total after a repeat is a remark of its own.
            out.removeIf(step -> step.remark && step.soFar > 0 && !known);
            for (Translation.Step step : out) {
                step.number = step.depth == 0 && !step.remark ? ++number : 0;
                step.soFar = known && !step.remark ? step.soFar : 0;
            }
        }
        return out;
    }

    /** Adds the steps and returns the stitches worked so far, or -1 if they cannot be counted. */
    private static int steps(List<Piece> pieces, int depth, boolean brief, int worked, List<Translation.Step> out) {
        Translation.Step last = null;
        String waiting = null;
        for (int i = 0; i < pieces.size(); i++) {
            Piece piece = pieces.get(i);
            if (piece.type == Type.BREAK) {
                continue;
            }
            boolean joins = waiting != null && (piece.type == Type.NOTE || piece.type == Type.PHRASE && FINISHING.matcher(piece.text).matches());
            if (joins) {
                // "Chain 1, then turn" is one movement, and a note belongs with its step.
                out.remove(out.size() - 1);
                waiting += piece.type == Type.NOTE ? " " + piece.text : (piece.text.toLowerCase().startsWith("do not") ? ", but " : ", then ") + piece.text.substring(0, 1).toLowerCase() + piece.text.substring(1);
                last = add(out, depth, false, waiting, last);
                continue;
            }
            if (piece.type == Type.SENTENCES) {
                waiting = null;
                last = add(out, depth, true, piece.header, null);
                int inside = stitches(piece);
                steps(piece.body, depth + 1, brief, -1, out);
                worked = worked < 0 || inside < 0 ? -1 : worked + inside;
                if (brief && depth == 0 && worked > 0) {
                    // Placed after the repeat, so that it does not look like stitches already worked.
                    Matcher times = TIMES.matcher(piece.header);
                    String when = times.matches() ? ", after all " + times.group(1) + " times" : "";
                    Translation.Step after = add(out, depth + 1, false, worked + " so far" + when, null);
                    after.soFar = worked;
                    after.remark = true;
                }
                continue;
            }
            int inside = stitches(piece);
            waiting = piece.text;
            if (brief && piece.brief != null) {
                waiting = piece.brief;
                boolean pair = depth == 0 && i + 1 < pieces.size() && pieces.get(i + 1).brief != null;
                if (pair) {
                    Piece next = pieces.get(++i);
                    waiting += ", then " + next.brief;
                    inside = inside < 0 || stitches(next) < 0 ? -1 : inside + stitches(next);
                }
            }
            worked = worked < 0 || inside < 0 ? -1 : worked + inside;
            boolean first = out.isEmpty() && depth == 0;
            last = add(out, depth, false, waiting, null);
            last.remark = first && REMARK.matcher(waiting).matches() || REASON.matcher(waiting).matches();
            last.soFar = brief && depth == 0 && inside > 0 ? Math.max(0, worked) : 0;
        }
        return worked;
    }

    private static Translation.Step add(List<Translation.Step> out, int depth, boolean header, String text, Translation.Step replaced) {
        Translation.Step step = Marks.step(depth, header, capital(text));
        if (replaced != null) {
            step.soFar = replaced.soFar;
            step.remark = replaced.remark;
        }
        out.add(step);
        return step;
    }

    /** Stitches this adds to the row: 0 for chains, turns and remarks, or -1 if that is not certain. */
    private static int stitches(Piece piece) {
        if (piece.type == Type.NOTE || piece.type == Type.BREAK) {
            return 0;
        }
        if (piece.body != null) {
            Matcher times = TIMES.matcher(piece.header);
            if (!times.matches()) {
                return -1;
            }
            int once = 0;
            for (Piece inner : piece.body) {
                int count = stitches(inner);
                if (count < 0) {
                    return -1;
                }
                once += count;
            }
            return once * Integer.parseInt(times.group(1));
        }
        if (piece.brief != null) {
            Matcher count = LEADING.matcher(piece.brief);
            return count.matches() ? Integer.parseInt(count.group(1)) : -1;
        }
        return NO_STITCHES.matcher(piece.text).matches() || REMARK.matcher(piece.text).matches() ? 0 : -1;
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
            out.add(repeat(new ArrayList<>(pieces.subList(at, at + best)), times + " times"));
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
