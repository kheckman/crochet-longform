package com.kheckman.crochetlongform;

import android.app.Activity;
import android.widget.TextView;

/** Google Play updates this build, so the label only shows the version. */
final class Updates {
    Updates(Activity activity, TextView label) {
        label.setText(AppVersion.label(activity));
    }

    boolean onResult(int requestCode) {
        return false;
    }
}
