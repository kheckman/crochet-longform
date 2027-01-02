package com.kheckman.crochetlongform.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Translates each golden/NAME.in.txt and compares the result with NAME.out.txt.
 * Leading "#" lines set options. Run with -Dgolden.update=true to rewrite the expected files.
 */
public final class GoldenTest {
    public void testGoldenFiles() throws IOException {
        Path dir = Paths.get(System.getProperty("golden.dir"));
        List<Path> inputs;
        try (Stream<Path> files = Files.list(dir)) {
            inputs = files.filter(f -> f.toString().endsWith(".in.txt")).sorted().collect(Collectors.toList());
        }
        if (inputs.isEmpty()) {
            throw new AssertionError("No golden files in " + dir);
        }
        StringBuilder failures = new StringBuilder();
        for (Path input : inputs) {
            String actual = describe(read(input));
            Path expected = dir.resolve(input.getFileName().toString().replace(".in.txt", ".out.txt"));
            if (Boolean.getBoolean("golden.update")) {
                Files.write(expected, actual.getBytes(StandardCharsets.UTF_8));
            } else if (!read(expected).equals(actual)) {
                failures.append("\n--- ").append(input.getFileName()).append(" gave ---\n").append(actual);
            }
        }
        if (failures.length() > 0) {
            throw new AssertionError(failures.toString());
        }
    }

    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static String describe(String input) {
        Options options = new Options();
        boolean isolate = false;
        while (input.startsWith("#")) {
            String[] option = input.substring(1, input.indexOf('\n')).trim().split("\\s+", 3);
            input = input.substring(input.indexOf('\n') + 1);
            switch (option[0]) {
                case "terms":
                    options.terms = Terms.valueOf(option[1]);
                    break;
                case "size":
                    options.size = Integer.parseInt(option[1]);
                    break;
                case "define":
                    options.patternEdits.put(option[1], option[2]);
                    break;
                case "saved":
                    options.saved.put(option[1], option[2]);
                    break;
                case "decide":
                    options.decisions.put(option[2], option[1]);
                    break;
                case "isolate":
                    isolate = true;
                    break;
                default:
                    throw new AssertionError("Unknown option " + option[0]);
            }
        }
        StringBuilder out = new StringBuilder();
        if (isolate) {
            PatternText.Isolated isolated = PatternText.isolate(input);
            input = isolated.text;
            out.append("== Removed ").append(isolated.removed).append(" lines ==\n");
        }
        Terms.Hint hint = Terms.detect(input);
        Translation t = Translator.translate(input, options);
        out.append("== Terms: ").append(hint.terms == null ? "ask" : hint.terms).append(" ==\n");
        if (!t.sizes.isEmpty()) {
            out.append("== Sizes: ").append(t.sizes).append(" ==\n");
        }
        for (String notice : t.notices) {
            out.append("! ").append(notice).append('\n');
        }
        out.append("== Issues ==\n");
        for (Issue issue : t.issues) {
            out.append(issue.token).append(" | ").append(issue.reason).append('\n');
            for (Issue.Choice choice : issue.choices) {
                out.append("    ").append(choice.label).append('\n');
            }
        }
        out.append("== Glossary ==\n");
        for (Map.Entry<String, Entry> e : t.glossary.entrySet()) {
            out.append(e.getKey()).append(" = ").append(e.getValue().text)
                    .append(" [").append(e.getValue().source).append("]\n");
        }
        out.append("== Output ==\n");
        for (Translation.Line line : t.lines) {
            boolean row = line.type == Translation.LineType.ROW;
            out.append(line.type == Translation.LineType.HEADING ? "## " : row ? line.label + (line.otherSize ? " (not your size)" : "") + "\n" : line.type == Translation.LineType.ITEM ? "* " : "");
            for (Translation.Step step : line.steps) {
                StringBuilder text = new StringBuilder(step.text);
                for (int i = step.marks.size() - 1; i >= 0; i--) {
                    text.insert(step.marks.get(i)[1], "}").insert(step.marks.get(i)[0], "{");
                }
                for (int i = 0; row && i <= step.depth; i++) {
                    out.append("  ");
                }
                out.append(!row || step.remark ? "" : step.number > 0 ? step.number + ". " : "- ").append(text)
                        .append(step.soFar > 0 ? " [" + step.soFar + "]" : "").append('\n');
            }
            out.append(line.count.isEmpty() ? "" : "  = " + line.count + "\n");
        }
        return out.toString().replace('\u00A0', ' ');
    }
}
