package com.kheckman.crochetlongform.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Android refuses some regular expressions that desktop Java accepts, and crashes when they load. */
public final class AndroidRegexTest {
    /** A repeated word boundary, such as \b? or \b*, as written in Java source. */
    private static final Pattern REPEATED_BOUNDARY = Pattern.compile("\\\\\\\\[bB][?*+{]");

    public void testNoRepeatedWordBoundaries() throws IOException {
        Path sources = Paths.get(System.getProperty("golden.dir"), "..", "..", "main").normalize();
        List<Path> files;
        try (Stream<Path> walk = Files.walk(sources)) {
            files = walk.filter(f -> f.toString().endsWith(".java")).collect(Collectors.toList());
        }
        Check.equal(false, files.isEmpty());
        for (Path file : files) {
            String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            if (REPEATED_BOUNDARY.matcher(text).find()) {
                throw new AssertionError(file + " repeats a word boundary, which crashes on Android");
            }
        }
    }
}
