package com.kheckman.crochetlongform;

import android.content.Context;
import android.graphics.Insets;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small helpers shared by the screens. */
final class Screen {
    private Screen() {
    }

    /** Android 15+ draws apps edge to edge, so pad the content past the bars, any cutout and the keyboard. */
    static void keepClearOfSystemBars(View root) {
        if (Build.VERSION.SDK_INT < 30) {
            return;
        }
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        });
    }

    static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    /** Adds text below what is already in the group. */
    static TextView addText(ViewGroup parent, CharSequence text, float size, int color, int topMargin) {
        Context context = parent.getContext();
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(context.getColor(color));
        view.setLineSpacing(0, 1.2f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(context, topMargin);
        parent.addView(view, params);
        return view;
    }
}
