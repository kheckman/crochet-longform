package com.kheckman.crochetlongform;

import java.io.File;
import java.util.Collections;
import java.util.List;

/** Something the user shared, picked or pasted, already copied into the app. */
final class Received {
    enum Type { LINK, TEXT, PDF, IMAGES }

    final Type type;
    /** The address for LINK, the content for TEXT, otherwise empty. */
    final String text;
    /** The document's name for PDF, otherwise empty. */
    final String name;
    final List<File> files;
    /** Shared files that could not be used. */
    final int skipped;

    Received(Type type, String text, String name, List<File> files, int skipped) {
        this.type = type;
        this.text = text;
        this.name = name;
        this.files = Collections.unmodifiableList(files);
        this.skipped = skipped;
    }
}
