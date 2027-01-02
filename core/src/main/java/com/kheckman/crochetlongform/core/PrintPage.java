package com.kheckman.crochetlongform.core;

import java.util.List;
import java.util.Map;

/** The pattern as a page for paper, with boxes to tick by hand. */
public final class PrintPage {
    /** More boxes than this would be harder to follow than a tally. */
    private static final int MOST_BOXES = 30;

    private static final String STYLE = "@page{margin:15mm}"
            + "body{margin:0;color:#000;background:#fff;font-family:sans-serif;line-height:1.4}"
            + "h1{font-size:1.6em;margin:0 0 .4em}h2{font-size:1.25em;margin:1.2em 0 .3em;break-after:avoid}"
            + "p{margin:.5em 0}.row{margin:.45em 0;padding-top:.4em;border-top:1px solid #999;break-inside:avoid}"
            + ".name{font-weight:bold;font-size:1.1em}.box{display:inline-block;width:.8em;height:.8em;"
            + "border:1.5px solid #000;margin:0 .35em 0 0;vertical-align:-.08em}"
            + ".boxes{display:block;margin:.25em 0}.boxes .box{width:.7em;height:.7em;margin:.1em .5em .1em 0}"
            + ".behind{font-style:italic;white-space:pre-wrap}.step{margin:.15em 0;text-indent:-1em}.soft{font-size:.9em}"
            + ".note{border:1px solid #000;padding:.4em .6em;margin:.5em 0;white-space:pre-wrap}";

    private PrintPage() {
    }

    /**
     * @param written true for the designer's shorthand, false for plain words
     * @param notes   the user's notes on rows, see RowNotes
     * @param top     lines to print under the title, such as the hook size
     */
    public static String html(String title, Translation result, boolean written, Map<String, String> notes,
                              String top, boolean large) {
        StringBuilder out = new StringBuilder("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\"><title>")
                .append(escape(title)).append("</title><style>").append(STYLE).append("body{font-size:")
                .append(large ? 18 : 12).append("pt}</style></head><body><h1>").append(escape(title)).append("</h1>");
        if (!top.isEmpty()) {
            out.append("<div class=\"note\">").append(escape(top)).append("</div>");
        }
        List<Translation.Line> lines = result.lines;
        for (int i = 0; i < lines.size(); i++) {
            Translation.Line line = lines.get(i);
            String plain = line.steps.isEmpty() ? "" : line.steps.get(0).text;
            if (i == 0 && line.type != Translation.LineType.ROW && plain.trim().equalsIgnoreCase(title.trim())) {
                continue;
            }
            if (line.type == Translation.LineType.ROW) {
                row(out, line, written, RowNotes.text(notes.get(String.valueOf(i))));
            } else if (written) {
                String tag = line.type == Translation.LineType.HEADING ? "h2" : "p";
                out.append('<').append(tag).append('>').append(line.type == Translation.LineType.ITEM ? "\u2022 " : "")
                        .append(escape(line.written)).append("</").append(tag).append('>');
            } else if (line.type == Translation.LineType.HEADING) {
                out.append("<h2>").append(escape(plain)).append("</h2>");
            } else {
                for (Translation.Step step : line.steps) {
                    out.append("<p>").append(line.type == Translation.LineType.ITEM ? "\u2022 " : "").append(text(step)).append("</p>");
                }
            }
        }
        return out.append("</body></html>").toString();
    }

    private static void row(StringBuilder out, Translation.Line line, boolean written, String note) {
        List<Repeat> repeats = Repeat.in(line);
        out.append("<div class=\"row\"><div class=\"name\">");
        if (line.rows > 0) {
            out.append("<span class=\"box\"></span>");
        }
        out.append(escape(written && !line.mark.isEmpty() ? line.mark : line.label)).append(line.otherSize ? " \u00B7 not your size" : "").append("</div>");
        if (written) {
            out.append("<p>").append(escape(line.written)).append("</p>");
            if (!line.behind.isEmpty()) {
                out.append("<p class=\"behind\">").append(escape(line.behind)).append("</p>");
            }
            for (Repeat repeat : repeats) {
                String caption = repeat.caption(repeats);
                if (!caption.isEmpty() && boxed(repeat)) {
                    out.append("<span class=\"soft\">").append(escape(caption)).append("</span>");
                }
                boxes(out, repeat, 0);
            }
        } else {
            for (Repeat repeat : repeats) {
                if (repeat.step < 0) {
                    boxes(out, repeat, 0);
                }
            }
            for (int i = 0; i < line.steps.size(); i++) {
                Translation.Step step = line.steps.get(i);
                int indent = 2 + 2 * step.depth;
                out.append("<div class=\"step").append(step.remark ? " soft" : "").append("\" style=\"margin-left:").append(indent)
                        .append("em\">").append(step.remark ? "" : step.number > 0 ? step.number + ". " : "\u2022 ")
                        .append(step.header ? "<b>" + text(step) + "</b>" : text(step));
                if (step.soFar > 0) {
                    out.append(" <span class=\"soft\">(").append(step.soFar).append(" so far)</span>");
                }
                out.append("</div>");
                for (Repeat repeat : repeats) {
                    if (repeat.step == i) {
                        boxes(out, repeat, indent);
                    }
                }
            }
            if (!line.count.isEmpty()) {
                out.append("<div class=\"soft\">").append(escape(line.count)).append("</div>");
            }
        }
        if (!note.isEmpty()) {
            out.append("<div class=\"note\">Note: ").append(escape(note)).append("</div>");
        }
        out.append("</div>");
    }

    private static boolean boxed(Repeat repeat) {
        return repeat.times > 1 && repeat.times <= MOST_BOXES;
    }

    /** One box for each time a repeat is worked. */
    private static void boxes(StringBuilder out, Repeat repeat, int indent) {
        // Boxes for a repeat inside another one would be used up the first time round.
        if (!boxed(repeat) || repeat.depth > 0) {
            return;
        }
        out.append("<span class=\"boxes\" style=\"margin-left:").append(indent).append("em\">");
        for (int i = 0; i < repeat.times; i++) {
            out.append("<span class=\"box\"></span>");
        }
        out.append("</span>");
    }

    /** Words kept as written are underlined, as highlighting does not print well. */
    private static String text(Translation.Step step) {
        StringBuilder out = new StringBuilder();
        int at = 0;
        for (int[] mark : step.marks) {
            out.append(escape(step.text.substring(at, mark[0]))).append("<u>")
                    .append(escape(step.text.substring(mark[0], mark[1]))).append("</u>");
            at = mark[1];
        }
        return out.append(escape(step.text.substring(at))).toString();
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
