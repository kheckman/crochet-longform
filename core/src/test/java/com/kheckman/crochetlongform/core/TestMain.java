package com.kheckman.crochetlongform.core;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Runs every public test* method of every *Test class under the given class folder. */
public final class TestMain {
    private TestMain() {
    }

    public static void main(String[] args) throws IOException, ReflectiveOperationException {
        int passed = 0;
        int failed = 0;
        for (String name : findTests(Paths.get(args[0]))) {
            Class<?> type = Class.forName(name);
            for (Method method : type.getMethods()) {
                if (!method.getName().startsWith("test")) {
                    continue;
                }
                try {
                    method.invoke(type.getDeclaredConstructor().newInstance());
                    passed++;
                } catch (InvocationTargetException e) {
                    failed++;
                    System.out.println("FAIL " + type.getSimpleName() + "." + method.getName());
                    e.getCause().printStackTrace(System.out);
                }
            }
        }
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0 || passed == 0) {
            System.exit(1);
        }
    }

    private static List<String> findTests(Path root) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            return files.map(file -> root.relativize(file).toString())
                    .filter(file -> file.endsWith("Test.class"))
                    .map(file -> file.substring(0, file.length() - ".class".length())
                            .replace('\\', '.').replace('/', '.'))
                    .sorted()
                    .collect(Collectors.toList());
        }
    }
}
