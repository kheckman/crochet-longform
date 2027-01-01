package com.kheckman.crochetlongform;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;

import com.kheckman.crochetlongform.core.VersionLabel;

/** The version of the installed app. */
final class AppVersion {
    private AppVersion() {
    }

    static String label(Context context) {
        return VersionLabel.format(info(context).versionName, code(context));
    }

    @SuppressWarnings("deprecation")
    static long code(Context context) {
        PackageInfo info = info(context);
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }

    private static PackageInfo info(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException("Own package not found", e);
        }
    }
}
