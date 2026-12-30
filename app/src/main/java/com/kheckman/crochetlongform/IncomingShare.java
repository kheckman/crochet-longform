package com.kheckman.crochetlongform;

import android.content.ClipData;
import android.content.ContentResolver;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The text and files carried by a share, open or file-picker intent. */
final class IncomingShare {
    final String text;
    final List<Uri> files;

    private IncomingShare(String text, Set<Uri> files) {
        this.text = text;
        this.files = new ArrayList<>(files);
    }

    boolean isEmpty() {
        return files.isEmpty() && !hasContent(text);
    }

    static boolean isShare(Intent intent) {
        String action = intent == null ? null : intent.getAction();
        return Intent.ACTION_SEND.equals(action)
                || Intent.ACTION_SEND_MULTIPLE.equals(action)
                || Intent.ACTION_VIEW.equals(action);
    }

    static IncomingShare from(Intent intent) {
        Set<Uri> files = new LinkedHashSet<>();
        if (Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction())) {
            List<Uri> streams = streams(intent);
            if (streams != null) {
                for (Uri uri : streams) {
                    addFile(files, uri);
                }
            }
        } else if (Intent.ACTION_SEND.equals(intent.getAction())) {
            addFile(files, stream(intent));
        } else {
            addFile(files, intent.getData());
        }

        CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        ClipData clip = intent.getClipData();
        // Some apps fill in only ClipData. It can also repeat EXTRA_STREAM, so use it as a fallback.
        boolean needFiles = files.isEmpty();
        for (int i = 0; clip != null && i < clip.getItemCount(); i++) {
            ClipData.Item item = clip.getItemAt(i);
            if (needFiles) {
                addFile(files, item.getUri());
            }
            if (text == null) {
                text = item.getText();
            }
        }
        // Chrome shares a link as text and attaches the site's icon as a preview. The text is the item.
        if (hasContent(text) && intent.getType() != null && intent.getType().startsWith("text/")) {
            files.clear();
        }
        return new IncomingShare(text == null ? null : text.toString(), files);
    }

    private static boolean hasContent(CharSequence text) {
        return text != null && !text.toString().trim().isEmpty();
    }

    /** Only content:// is accepted. A file:// address could point at this app's own private files. */
    private static void addFile(Set<Uri> files, Uri uri) {
        if (uri != null && ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            files.add(uri);
        }
    }

    @SuppressWarnings("deprecation")
    private static Uri stream(Intent intent) {
        return Build.VERSION.SDK_INT >= 33
                ? intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class)
                : (Uri) intent.getParcelableExtra(Intent.EXTRA_STREAM);
    }

    @SuppressWarnings("deprecation")
    private static List<Uri> streams(Intent intent) {
        return Build.VERSION.SDK_INT >= 33
                ? intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri.class)
                : intent.<Uri>getParcelableArrayListExtra(Intent.EXTRA_STREAM);
    }
}
