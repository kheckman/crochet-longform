package com.kheckman.crochetlongform.core;

import java.util.Objects;

/** Minimal assertions, so the tests need no third-party library. */
final class Check {
    private Check() {
    }

    static void equal(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("\n  expected: " + expected + "\n  actual:   " + actual);
        }
    }
}
