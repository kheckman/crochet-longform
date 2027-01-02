package com.kheckman.crochetlongform.web;

import com.kheckman.crochetlongform.core.Carry;
import com.kheckman.crochetlongform.core.Entry;
import com.kheckman.crochetlongform.core.ImportSite;
import com.kheckman.crochetlongform.core.Issue;
import com.kheckman.crochetlongform.core.Options;
import com.kheckman.crochetlongform.core.PatternName;
import com.kheckman.crochetlongform.core.PatternText;
import com.kheckman.crochetlongform.core.PdfText;
import com.kheckman.crochetlongform.core.PhotoCheck;
import com.kheckman.crochetlongform.core.PhotoText;
import com.kheckman.crochetlongform.core.Place;
import com.kheckman.crochetlongform.core.Pictures;
import com.kheckman.crochetlongform.core.PrintPage;
import com.kheckman.crochetlongform.core.Progress;
import com.kheckman.crochetlongform.core.Repeat;
import com.kheckman.crochetlongform.core.RowNotes;
import com.kheckman.crochetlongform.core.Sample;
import com.kheckman.crochetlongform.core.SharedText;
import com.kheckman.crochetlongform.core.Speech;
import com.kheckman.crochetlongform.core.Terms;
import com.kheckman.crochetlongform.core.Translation;
import com.kheckman.crochetlongform.core.Translator;
import com.kheckman.crochetlongform.core.WebPage;

import org.teavm.jso.JSExport;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** The translator as seen from the web page. Every function takes plain strings and returns JSON. */
public final class WebApi {
    private WebApi() {
    }

    /** The built-in sample pattern. */
    @JSExport
    public static String sample() {
        return Sample.TEXT;
    }

    @JSExport
    public static String isolate(String text) {
        PatternText.Isolated isolated = PatternText.isolate(text);
        return "{\"text\":" + quote(isolated.text) + ",\"removed\":" + isolated.removed + "}";
    }

    /** A name for a saved pattern, from its text or its file. Empty if neither helps. */
    @JSExport
    public static String title(String text, String file) {
        return PatternName.suggest(text, file);
    }

    /** The web address if the text is just a link, or an empty string. */
    @JSExport
    public static String link(String text) {
        String link = SharedText.asLink(text);
        return link == null ? "" : link;
    }

    /** The name of a site whose links lead to instructions, or an empty string. */
    @JSExport
    public static String site(String address) {
        ImportSite site = ImportSite.of(address);
        return site == null ? "" : site.name();
    }

    @JSExport
    public static String page(String html) {
        WebPage page = WebPage.read(html);
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < page.pictures.size(); i++) {
            comma(out).append("{\"src\":").append(quote(page.addresses.get(i))).append(',').append(picture(page.pictures.get(i)));
        }
        return "{\"title\":" + quote(page.title) + ",\"name\":" + quote(page.name) + ",\"text\":" + quote(page.text) + ",\"hasPattern\":" + page.hasPattern + ",\"address\":" + quote(page.address)
                + ",\"pictures\":" + out + "]}";
    }

    /** Lines from the words read in photos. See PhotoText for the format. */
    @JSExport
    public static String photo(String words) {
        PhotoText photo = PhotoText.read(words);
        return "{\"text\":" + quote(photo.text) + ",\"left\":" + quote(photo.left) + "}";
    }

    /** Likely misreadings in text from a photo. */
    @JSExport
    public static String doubts(String text) {
        StringBuilder out = new StringBuilder("[");
        for (PhotoCheck.Item item : PhotoCheck.check(text)) {
            out.append(out.length() > 1 ? "," : "").append("{\"start\":").append(item.start).append(",\"end\":").append(item.end)
                    .append(",\"read\":").append(quote(item.read)).append(",\"suggestion\":").append(quote(item.suggestion))
                    .append(",\"reason\":").append(quote(item.reason)).append('}');
        }
        return out.append(']').toString();
    }

    /** Reads the text of a PDF's pages, with each page ended by a form feed. */
    @JSExport
    public static String pdf(String pages) {
        List<String> list = new ArrayList<>();
        int at = 0;
        for (int end = pages.indexOf('\f'); end >= 0; end = pages.indexOf('\f', at)) {
            list.add(pages.substring(at, end));
            at = end + 1;
        }
        PdfText pdf = PdfText.read(list);
        return "{\"text\":" + quote(pdf.text) + ",\"full\":" + quote(pdf.full) + ",\"note\":" + quote(pdf.note())
                + ",\"hasPattern\":" + pdf.hasPattern + "}";
    }

    @JSExport
    public static String hint(String text) {
        Terms.Hint hint = Terms.detect(text);
        return "{\"terms\":" + (hint.terms == null ? "null" : quote(hint.terms.name()))
                + ",\"reason\":" + quote(hint.reason) + "}";
    }

    @JSExport
    public static String known(String terms) {
        StringBuilder out = new StringBuilder("{");
        for (Map.Entry<String, String> entry : Translator.known(Terms.valueOf(terms)).entrySet()) {
            comma(out).append(quote(entry.getKey())).append(':').append(quote(entry.getValue()));
        }
        return out.append('}').toString();
    }

    /** The latest translation, so the row counter does not have to repeat it. */
    private static Translation last;

    /** How far along the latest translation is. {@code ticked} lists finished lines, as "3,4,7". {@code working} is a line or -1. */
    @JSExport
    public static String progress(String ticked, int working) {
        Set<Integer> done = new HashSet<>();
        for (String number : ticked.split(",")) {
            if (!number.isEmpty()) {
                done.add(Integer.parseInt(number));
            }
        }
        Progress progress = new Progress(last.lines, done, working);
        return "{\"byCount\":" + quote(progress.byCount) + ",\"byRow\":" + quote(progress.byRow) + ",\"here\":" + quote(progress.here) + ",\"next\":" + progress.next
                + ",\"done\":" + progress.done + ",\"total\":" + progress.total + "}";
    }

    /** Names the pictures of a PDF. See Pictures. */
    @JSExport
    public static String describe(String layout) {
        StringBuilder out = new StringBuilder("[");
        for (Pictures.Picture picture : Pictures.describe(layout)) {
            comma(out).append('{').append(picture(picture));
        }
        return out.append(']').toString();
    }

    private static String picture(Pictures.Picture picture) {
        return "\"label\":" + quote(picture.label) + ",\"caption\":" + quote(picture.caption) + ",\"near\":" + quote(picture.near) + "}";
    }

    /** Where the pictures go in the last pattern translated. */
    @JSExport
    public static String arrange(String pictures) {
        Pictures.Shown shown = Pictures.arrange(Pictures.read(pictures), last);
        return "{\"lines\":" + shown.lines + ",\"hidden\":" + shown.hidden + ",\"rest\":" + shown.rest + ",\"steps\":" + shown.steps + "}";
    }

    /** Moves progress kept before repeated rows were written out one by one. See Carry. */
    @JSExport
    public static String carry(String ticked, String repeats, String notes, int working) {
        Set<Integer> done = numbers(ticked);
        Map<String, String> counts = new TreeMap<>();
        read(repeats, counts);
        Map<String, String> kept = new TreeMap<>();
        read(notes, kept);
        int now = Carry.over(last, done, counts, kept, working);
        return "{\"done\":" + done + ",\"repeats\":" + map(counts) + ",\"notes\":" + map(kept) + ",\"working\":" + now + "}";
    }

    /** The lines that are done, as "1,2", if the place shown to the user can be found again. See Carry. */
    @JSExport
    public static String resume(String before, int done, int total, String here) {
        Set<Integer> ticked = numbers(before);
        Carry.resume(last, ticked, done, total, here);
        return ticked.toString().replaceAll("[\\[\\] ]", "");
    }

    private static Set<Integer> numbers(String list) {
        Set<Integer> out = new TreeSet<>();
        for (String number : list.split(",")) {
            if (!number.isEmpty()) {
                out.add(Integer.parseInt(number));
            }
        }
        return out;
    }

    private static String map(Map<String, String> values) {
        StringBuilder out = new StringBuilder("{");
        for (Map.Entry<String, String> value : values.entrySet()) {
            comma(out).append(quote(value.getKey())).append(':').append(quote(value.getValue()));
        }
        return out.append('}').toString();
    }

    /** What to say on getting to a step. See Speech. */
    @JSExport
    public static String speak(int finished, int row, String step, String counts, boolean fresh, boolean written, String note) {
        return Speech.arrive(last.lines, finished, row, row < 0 ? null : Place.of(last.lines.get(row), step, counts), fresh, written, note);
    }

    /** The pattern as a page for paper. */
    @JSExport
    public static String paper(String title, boolean written, String notes, String top, boolean large) {
        Map<String, String> kept = new TreeMap<>();
        read(notes, kept);
        return PrintPage.html(title, last, written, kept, top, large);
    }

    /** Moves the user's notes to where their rows are now. Takes and returns them as line numbers and kept notes. */
    @JSExport
    public static String notes(String flat) {
        Map<String, String> notes = new TreeMap<>();
        read(flat, notes);
        String left = RowNotes.fit(notes, last.lines);
        StringBuilder out = new StringBuilder("{\"left\":").append(quote(left)).append(",\"notes\":{");
        boolean first = true;
        for (Map.Entry<String, String> note : notes.entrySet()) {
            out.append(first ? "" : ",").append(quote(note.getKey())).append(':').append(quote(note.getValue()));
            first = false;
        }
        return out.append("}}").toString();
    }

    /**
     * The place in a line of the latest translation, after an action: "next", "to" a step, or "add" or "take" one
     * of a repeat. Anything else only looks.
     */
    @JSExport
    public static String place(int line, String step, String counts, String action, int which) {
        Translation.Line row = last.lines.get(line);
        Place place = Place.of(row, step, counts);
        place = action.equals("next") ? place.next() : action.equals("written") ? place.nextAsWritten() : action.equals("to") ? place.to(which)
                : action.equals("add") ? place.count(which, 1) : action.equals("take") ? place.count(which, -1) : place;
        List<Repeat> repeats = Repeat.in(row);
        int[] numbers = Repeat.counts(repeats, place.counts);
        StringBuilder out = new StringBuilder("{\"step\":" + place.step + ",\"counts\":" + quote(place.counts) + ",\"name\":" + quote(place.rowName())
                + ",\"next\":" + quote(place.isFinished() ? "" : place.action(place.next()))
                + ",\"written\":" + quote(place.isFinished() ? "" : place.action(place.nextAsWritten())) + ",\"passed\":[");
        for (int i = 0; i < row.steps.size(); i++) {
            out.append(i > 0 ? "," : "").append(place.isPassed(i));
        }
        out.append("],\"repeats\":[");
        for (int i = 0; i < numbers.length; i++) {
            Repeat repeat = repeats.get(i);
            out.append(i > 0 ? "," : "").append("{\"last\":").append(repeat.last).append(",\"depth\":").append(repeat.depth)
                    .append(",\"text\":").append(quote(repeat.status(numbers[i]))).append(",\"full\":").append(repeat.isFull(numbers[i]))
                    .append(",\"caption\":").append(quote(repeat.caption(repeats)))
                    .append(",\"none\":").append(numbers[i] == 0).append('}');
        }
        return out.append("]}").toString();
    }

    /** Maps arrive as key, value, key, value, with each part ended by the character U+0000. */
    @JSExport
    public static String translate(String source, String terms, String size, String edits, String saved, String decisions) {
        Options options = new Options();
        options.terms = Terms.valueOf(terms);
        options.size = Integer.parseInt(size);
        read(edits, options.patternEdits);
        read(saved, options.saved);
        read(decisions, options.decisions);
        Translation result = Translator.translate(source, options);
        last = result;

        StringBuilder out = new StringBuilder("{\"plain\":").append(quote(result.plainText())).append(",\"outline\":")
                .append(quote(result.outline())).append(",\"listed\":").append(quote(result.listed)).append(",\"lines\":[");
        for (Translation.Line line : result.lines) {
            comma(out).append("{\"type\":").append(quote(line.type.name())).append(",\"label\":").append(quote(line.label))
                    .append(",\"count\":").append(quote(line.count)).append(",\"rows\":").append(line.rows).append(",\"otherSize\":").append(line.otherSize)
                    .append(",\"part\":").append(quote(line.part)).append(",\"name\":").append(quote(RowNotes.nameOf(line))).append(",\"mark\":").append(quote(line.mark))
                    .append(",\"written\":").append(quote(line.written)).append(",\"key\":").append(quote(line.key))
                    .append(",\"behind\":").append(quote(line.behind)).append(",\"covers\":").append(line.covers)
                    .append(",\"unclear\":[");
            for (Issue issue : line.unclear) {
                comma(out).append(quote(issue.key));
            }
            out.append("],\"steps\":[");
            for (Translation.Step step : line.steps) {
                comma(out).append("{\"depth\":").append(step.depth).append(",\"header\":").append(step.header)
                        .append(",\"number\":").append(step.number).append(",\"soFar\":").append(step.soFar)
                        .append(",\"remark\":").append(step.remark).append(",\"text\":").append(quote(step.text)).append(",\"marks\":[");
                for (int[] mark : step.marks) {
                    comma(out).append('[').append(mark[0]).append(',').append(mark[1]).append(']');
                }
                out.append("]}");
            }
            out.append("]}");
        }
        out.append("],\"issues\":[");
        for (Issue issue : result.issues) {
            comma(out).append("{\"key\":").append(quote(issue.key)).append(",\"token\":").append(quote(issue.token))
                    .append(",\"line\":").append(quote(issue.line)).append(",\"reason\":").append(quote(issue.reason))
                    .append(",\"definable\":").append(issue.definable).append(",\"choices\":[");
            for (Issue.Choice choice : issue.choices) {
                comma(out).append("{\"label\":").append(quote(choice.label)).append(",\"definition\":")
                        .append(choice.definition == null ? "null" : quote(choice.definition)).append(",\"decision\":")
                        .append(choice.decision == null ? "null" : quote(choice.decision)).append('}');
            }
            out.append("]}");
        }
        out.append("],\"glossary\":[");
        for (Entry entry : result.glossary.values()) {
            comma(out).append("{\"key\":").append(quote(entry.key)).append(",\"text\":").append(quote(entry.text))
                    .append(",\"source\":").append(quote(entry.source.name())).append('}');
        }
        out.append("],\"notices\":").append(list(result.notices));
        return out.append(",\"sizes\":").append(list(result.sizes)).append('}').toString();
    }

    private static void read(String flat, Map<String, String> into) {
        int at = 0;
        while (at < flat.length()) {
            int key = flat.indexOf('\0', at);
            int value = flat.indexOf('\0', key + 1);
            into.put(flat.substring(at, key), flat.substring(key + 1, value));
            at = value + 1;
        }
    }

    private static String list(Iterable<String> items) {
        StringBuilder out = new StringBuilder("[");
        for (String item : items) {
            comma(out).append(quote(item));
        }
        return out.append(']').toString();
    }

    private static StringBuilder comma(StringBuilder out) {
        char last = out.charAt(out.length() - 1);
        return last == '[' || last == '{' ? out : out.append(',');
    }

    private static String quote(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"' || c == '\\') {
                out.append('\\').append(c);
            } else if (c < ' ') {
                String hex = Integer.toHexString(c);
                out.append("\\u").append("0000", 0, 4 - hex.length()).append(hex);
            } else {
                out.append(c);
            }
        }
        return out.append('"').toString();
    }
}
