package com.kheckman.crochetlongform;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Layout;
import android.text.Spanned;
import android.text.style.LeadingMarginSpan;

/** Indents a step and draws its number or bullet in the margin. */
final class StepMargin implements LeadingMarginSpan {
    private final String mark;
    private final int width;
    private final int depth;

    StepMargin(String mark, int width, int depth) {
        this.mark = mark;
        this.width = width;
        this.depth = depth;
    }

    @Override
    public int getLeadingMargin(boolean first) {
        return width * (depth + 1);
    }

    @Override
    public void drawLeadingMargin(Canvas canvas, Paint paint, int x, int direction, int top, int baseline, int bottom,
                                  CharSequence text, int start, int end, boolean first, Layout layout) {
        if (!first || ((Spanned) text).getSpanStart(this) != start) {
            return;
        }
        float edge = x + direction * (width * (depth + 1) - width * 0.2f);
        canvas.drawText(mark, direction > 0 ? edge - paint.measureText(mark) : edge, baseline, paint);
    }
}
